package com.example.voiceassistant.service

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import com.example.voiceassistant.App
import com.example.voiceassistant.audio.AudioCaptureThread
import com.example.voiceassistant.audio.EnergyVad
import com.example.voiceassistant.audio.SileroVad
import com.example.voiceassistant.audio.UtteranceSegmenter
import com.example.voiceassistant.stt.SherpaOnnxEngine
import com.example.voiceassistant.stt.SttEngine
import com.example.voiceassistant.stt.SttListener
import com.example.voiceassistant.stt.VoskEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Exposes the on-device streaming STT engine to other apps through the standard
 * Android RecognitionService API (usable as a system "voice input" provider).
 */
class AssistantRecognitionService : RecognitionService() {

    private var session: Session? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        listener ?: return
        session?.cancel()
        session = null

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            listener.error(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
            return
        }
        session = Session(listener).also { it.start() }
    }

    override fun onStopListening(listener: Callback?) {
        session?.flush()
    }

    override fun onCancel(listener: Callback?) {
        session?.cancel()
        session = null
    }

    override fun onDestroy() {
        session?.cancel()
        session = null
        super.onDestroy()
    }

    private inner class Session(private val cb: Callback) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private var capture: AudioCaptureThread? = null
        private var engine: SttEngine? = null
        private var segmenter: UtteranceSegmenter? = null
        @Volatile private var finished = false
        @Volatile private var spoke = false

        fun start() {
            scope.launch {
                val g = (application as App).configManager.global
                val e = listOf<SttEngine>(
                    SherpaOnnxEngine(this@AssistantRecognitionService, g.stt),
                    VoskEngine(this@AssistantRecognitionService, g.stt)
                ).firstOrNull { runCatching { it.load() }.getOrDefault(false) }

                if (e == null) {
                    fail(SpeechRecognizer.ERROR_CLIENT)
                    return@launch
                }
                engine = e
                e.start(object : SttListener {
                    override fun onPartial(text: String) {
                        if (finished || text.isBlank()) return
                        main.post {
                            if (!finished) cb.partialResults(
                                bundleOf(SpeechRecognizer.RESULTS_RECOGNITION to arrayListOf(text))
                            )
                        }
                    }

                    override fun onFinal(text: String, confidence: Float) {
                        finish(text, confidence)
                    }

                    override fun onError(t: Throwable) {
                        fail(SpeechRecognizer.ERROR_CLIENT)
                    }
                })

                val vad = SileroVad.create(this@AssistantRecognitionService, g.stt.vad.threshold) ?: EnergyVad()
                val seg = UtteranceSegmenter(
                    vad = vad,
                    stt = e,
                    frameMs = g.stt.frameMs,
                    silenceTimeoutMs = g.engine.silenceTimeoutMs,
                    onSpeechStart = {
                        spoke = true
                        main.post { if (!finished) cb.beginningOfSpeech() }
                    },
                    onEndpoint = { main.post { if (!finished) cb.endOfSpeech() } }
                )
                segmenter = seg

                main.post { if (!finished) cb.readyForSpeech(Bundle()) }
                capture = AudioCaptureThread(
                    sampleRate = g.stt.sampleRate,
                    frameMs = g.stt.frameMs,
                    onFrame = { frame -> if (!finished) seg.feed(frame) },
                    onError = { fail(SpeechRecognizer.ERROR_AUDIO) }
                ).also { it.startCapture() }
            }
        }

        fun flush() {
            segmenter?.flush()
        }

        private fun finish(text: String, confidence: Float) {
            if (finished) return
            finished = true
            val result = if (text.isBlank()) null else text
            main.post {
                if (result == null) {
                    cb.error(if (spoke) SpeechRecognizer.ERROR_NO_MATCH else SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                } else {
                    cb.results(
                        bundleOf(
                            SpeechRecognizer.RESULTS_RECOGNITION to arrayListOf(result),
                            SpeechRecognizer.CONFIDENCE_SCORES to floatArrayOf(if (confidence < 0f) 0.8f else confidence)
                        )
                    )
                }
            }
            teardown()
        }

        private fun fail(code: Int) {
            if (finished) return
            finished = true
            main.post { cb.error(code) }
            teardown()
        }

        fun cancel() {
            finished = true
            teardown()
        }

        private fun teardown() {
            capture?.stopCapture()
            capture = null
            runCatching { engine?.close() }
            engine = null
            segmenter = null
            scope.cancel()
        }
    }
}
