package com.example.voiceassistant.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.example.voiceassistant.App
import com.example.voiceassistant.MainActivity
import com.example.voiceassistant.R
import com.example.voiceassistant.audio.AudioCaptureThread
import com.example.voiceassistant.audio.EnergyVad
import com.example.voiceassistant.audio.SileroVad
import com.example.voiceassistant.audio.UtteranceSegmenter
import com.example.voiceassistant.audio.VadEngine
import com.example.voiceassistant.router.InputSource
import com.example.voiceassistant.router.RouteResult
import com.example.voiceassistant.stt.SherpaOnnxEngine
import com.example.voiceassistant.stt.SttEngine
import com.example.voiceassistant.stt.SttListener
import com.example.voiceassistant.stt.SystemSpeechFallback
import com.example.voiceassistant.stt.VocabularyInjector
import com.example.voiceassistant.stt.VoskEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Foreground microphone service: AudioRecord -> VAD -> streaming STT -> normalisation/router.
 * Falls back to the Android SpeechRecognizer when the local engine is missing, faults or is
 * below the configured confidence threshold.
 */
class VoiceAssistantService : LifecycleService() {

    private val app get() = application as App

    private var capture: AudioCaptureThread? = null
    private var vad: VadEngine? = null
    private var stt: SttEngine? = null
    private var segmenter: UtteranceSegmenter? = null
    private var fallback: SystemSpeechFallback? = null

    @Volatile private var running = false
    @Volatile private var starting = false
    @Volatile private var oneShot = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        if (intent?.action == ACTION_STOP) {
            shutdown()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        startInForeground()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "RECORD_AUDIO not granted; stopping")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_DICTATE) {
            dictationMode = true
            oneShot = !running && !starting
        }

        if (!running && !starting) {
            starting = true
            lifecycleScope.launch { startPipeline() }
        }
        return START_STICKY
    }

    private suspend fun startPipeline() {
        val g = app.configManager.global
        fallback = SystemSpeechFallback(this)

        val engine: SttEngine? = withContext(Dispatchers.Default) {
            listOf<SttEngine>(
                SherpaOnnxEngine(this@VoiceAssistantService, g.stt),
                VoskEngine(this@VoiceAssistantService, g.stt)
            ).firstOrNull { runCatching { it.load() }.getOrDefault(false) }
        }

        running = true
        starting = false
        _listening.value = true

        if (engine == null) {
            Log.w(TAG, "No local STT model found; using system SpeechRecognizer only")
            systemOnlyLoop()
            return
        }

        stt = engine
        engine.setVocabulary(runCatching { VocabularyInjector(this).build() }.getOrDefault(emptyList()))
        engine.start(object : SttListener {
            override fun onPartial(text: String) {
                partial.value = text
            }

            override fun onFinal(text: String, confidence: Float) {
                lifecycleScope.launch { handleFinal(text, confidence) }
            }

            override fun onError(t: Throwable) {
                Log.e(TAG, "STT error, switching to system fallback", t)
                lifecycleScope.launch { handleEngineFault() }
            }
        })

        val v = SileroVad.create(this, g.stt.vad.threshold) ?: EnergyVad()
        vad = v
        val seg = UtteranceSegmenter(
            vad = v,
            stt = engine,
            frameMs = g.stt.frameMs,
            silenceTimeoutMs = g.engine.silenceTimeoutMs
        )
        segmenter = seg

        startCapture()
    }

    private fun startCapture() {
        val g = app.configManager.global
        val seg = segmenter ?: return
        capture?.stopCapture()
        capture = AudioCaptureThread(
            sampleRate = g.stt.sampleRate,
            frameMs = g.stt.frameMs,
            onFrame = { frame -> seg.feed(frame) },
            onError = { t ->
                Log.e(TAG, "Audio capture failed", t)
                lifecycleScope.launch { handleEngineFault() }
            }
        ).also { it.startCapture() }
    }

    private fun stopCapture() {
        capture?.stopCapture()
        capture = null
    }

    private suspend fun handleFinal(text: String, confidence: Float) {
        partial.value = ""
        val cfg = app.configManager.global.stt
        val lowConfidence = confidence >= 0f && confidence < cfg.lowConfidenceThreshold
        if (lowConfidence && cfg.fallbackToSystemSpeech) {
            stopCapture()
            val sys = systemRecognize()
            if (running) startCapture()
            deliver(sys?.takeIf { it.isNotBlank() } ?: text)
        } else {
            deliver(text)
        }
    }

    private suspend fun handleEngineFault() {
        if (!running) return
        stopCapture()
        stt?.close()
        stt = null
        segmenter = null
        systemOnlyLoop()
    }

    private suspend fun systemOnlyLoop() {
        while (lifecycleScope.isActive && running) {
            val text = systemRecognize()
            if (!text.isNullOrBlank()) deliver(text) else delay(600)
            if (!running) break
        }
    }

    private suspend fun systemRecognize(): String? {
        val fb = fallback ?: return null
        val lang = app.configManager.global.engine.primaryLanguage
        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                fb.recognize(lang) { result -> if (cont.isActive) cont.resume(result) }
            }
        }
    }

    private fun deliver(text: String) {
        if (text.isBlank()) return

        if (dictationMode) {
            dictationMode = false
            dictation.tryEmit(text)
            if (oneShot) {
                oneShot = false
                shutdown()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return
        }

        lifecycleScope.launch(Dispatchers.Default) {
            runCatching { app.executionRouter.handle(text, InputSource.VOICE) }
                .onSuccess { routed.emit(text to it) }
                .onFailure { Log.e(TAG, "Router failed for \"$text\"", it) }
        }
    }

    private fun startInForeground() {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, VoiceAssistantService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, App.CHANNEL_ASSISTANT)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notification_listening))
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.action_cancel), stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun shutdown() {
        running = false
        starting = false
        stopCapture()
        runCatching { stt?.close() }
        runCatching { vad?.close() }
        stt = null
        vad = null
        segmenter = null
        _listening.value = false
        partial.value = ""
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "VoiceAssistantService"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.example.voiceassistant.action.STOP"
        const val ACTION_DICTATE = "com.example.voiceassistant.action.DICTATE"

        private val _listening = MutableStateFlow(false)
        val listening: StateFlow<Boolean> get() = _listening

        private val _partial = MutableStateFlow("")
        val partial: MutableStateFlow<String> get() = _partial

        private val _dictation = MutableSharedFlow<String>(extraBufferCapacity = 4)
        /** Finalised text captured while in dictation (push-to-talk into the composer) mode. */
        val dictation: MutableSharedFlow<String> get() = _dictation

        private val _routed = MutableSharedFlow<Pair<String, RouteResult>>(extraBufferCapacity = 16)
        /** Every voice utterance that went through the router, with its result. */
        val routed: MutableSharedFlow<Pair<String, RouteResult>> get() = _routed

        @Volatile
        var dictationMode: Boolean = false

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, VoiceAssistantService::class.java))
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, VoiceAssistantService::class.java).setAction(ACTION_STOP)
            )
        }

        /** One utterance of push-to-talk whose text goes to [dictation] instead of the router. */
        fun dictate(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, VoiceAssistantService::class.java).setAction(ACTION_DICTATE)
            )
        }

        @Suppress("unused")
        val routedFlow: SharedFlow<Pair<String, RouteResult>> get() = _routed
    }
}
