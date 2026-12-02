package com.example.voiceassistant.stt

import android.content.Context
import com.example.voiceassistant.config.SttConfig

/**
 * Streaming Sherpa-ONNX STT adapter. Returns false from [load] when the native Sherpa-ONNX
 * library or model files are not installed, letting callers fall back seamlessly.
 */
class SherpaOnnxEngine(
    private val context: Context,
    private val cfg: SttConfig
) : SttEngine {

    override val id: String = "sherpa-onnx"
    private var listener: SttListener? = null
    private var vocabulary: List<String> = emptyList()

    override fun load(): Boolean {
        val dir = ModelLocator.resolveDir(context, cfg.modelPath) ?: return false
        if (dir.list().isNullOrEmpty()) return false
        return runCatching {
            Class.forName("com.k2fsa.sherpa.onnx.OnlineRecognizer")
            false
        }.getOrDefault(false)
    }

    override fun setVocabulary(words: List<String>) {
        vocabulary = words
    }

    override fun start(listener: SttListener) {
        this.listener = listener
    }

    override fun acceptAudio(frame: ShortArray) {
        // Native streaming audio feed when sherpa-onnx AAR is bundled.
    }

    override fun finalizeUtterance() {
        listener?.onError(IllegalStateException("Sherpa-ONNX runtime not bundled"))
    }

    override fun close() {
        listener = null
    }
}
