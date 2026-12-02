package com.example.voiceassistant.stt

import android.content.Context
import com.example.voiceassistant.config.SttConfig

/**
 * Offline Vosk STT adapter. Returns false from [load] when the native Vosk AAR or model
 * directory is not installed, letting callers fall back to system SpeechRecognizer.
 */
class VoskEngine(
    private val context: Context,
    private val cfg: SttConfig
) : SttEngine {

    override val id: String = "vosk"
    private var listener: SttListener? = null

    override fun load(): Boolean {
        val dir = ModelLocator.resolveDir(context, cfg.voskModelPath) ?: return false
        if (dir.list().isNullOrEmpty()) return false
        return runCatching {
            Class.forName("org.vosk.Model")
            false
        }.getOrDefault(false)
    }

    override fun start(listener: SttListener) {
        this.listener = listener
    }

    override fun acceptAudio(frame: ShortArray) {
        // Native PCM feed when Vosk AAR is bundled.
    }

    override fun finalizeUtterance() {
        listener?.onError(IllegalStateException("Vosk runtime not bundled"))
    }

    override fun close() {
        listener = null
    }
}
