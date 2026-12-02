package com.example.voiceassistant.audio

import android.content.Context
import android.content.res.AssetManager
import com.example.voiceassistant.stt.ModelLocator
import com.example.voiceassistant.stt.toFloats

/**
 * Silero VAD executed through the optional sherpa-onnx runtime via reflection so the project
 * compiles cleanly even when the native sherpa-onnx AAR is not bundled.
 *
 * Returns null from [create] when the model file or native library is unavailable, in which
 * case callers fall back to [EnergyVad].
 */
class SileroVad private constructor(private val vad: Any) : VadEngine {

    private val acceptMethod = vad.javaClass.getMethod("acceptWaveform", FloatArray::class.java)
    private val emptyMethod = vad.javaClass.getMethod("empty")
    private val popMethod = vad.javaClass.getMethod("pop")
    private val isSpeechMethod = vad.javaClass.getMethod("isSpeechDetected")
    private val resetMethod = vad.javaClass.getMethod("reset")
    private val releaseMethod = vad.javaClass.getMethod("release")

    override fun isSpeech(frame: ShortArray): Boolean {
        acceptMethod.invoke(vad, frame.toFloats())
        while (!(emptyMethod.invoke(vad) as Boolean)) {
            popMethod.invoke(vad)
        }
        return isSpeechMethod.invoke(vad) as Boolean
    }

    override fun reset() {
        runCatching { resetMethod.invoke(vad) }
    }

    override fun close() {
        runCatching { releaseMethod.invoke(vad) }
    }

    companion object {
        fun create(context: Context, threshold: Float): VadEngine? {
            val file = ModelLocator.resolveFile(context, "models/silero_vad.onnx") ?: return null
            return try {
                val sileroCls = Class.forName("com.k2fsa.sherpa.onnx.SileroVadModelConfig")
                val vadCfgCls = Class.forName("com.k2fsa.sherpa.onnx.VadModelConfig")
                val vadCls = Class.forName("com.k2fsa.sherpa.onnx.Vad")

                val sileroCfg = sileroCls.getConstructor(
                    String::class.java,
                    Float::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType
                ).newInstance(file.absolutePath, threshold, 0.1f, 0.05f, 512)

                val vadCfg = vadCfgCls.getConstructor(
                    sileroCls,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    String::class.java,
                    Boolean::class.javaPrimitiveType
                ).newInstance(sileroCfg, 16_000, 1, "cpu", false)

                val instance = vadCls.getConstructor(AssetManager::class.java, vadCfgCls)
                    .newInstance(null, vadCfg)
                SileroVad(instance)
            } catch (_: Throwable) {
                null
            }
        }
    }
}
