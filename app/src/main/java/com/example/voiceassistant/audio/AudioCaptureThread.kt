package com.example.voiceassistant.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import kotlin.math.max

/**
 * Dedicated high-priority audio thread. Reads 16 kHz / 16-bit / mono PCM from [AudioRecord]
 * in fixed-size frames (default 20 ms = 320 samples) and hands each frame to [onFrame].
 * A thread instance can only be started once; create a new one to restart capture.
 */
class AudioCaptureThread(
    private val sampleRate: Int = 16_000,
    private val frameMs: Int = 20,
    private val onFrame: (ShortArray) -> Unit,
    private val onError: (Throwable) -> Unit = {}
) : Thread("audio-capture") {

    @Volatile private var running = false

    fun startCapture() {
        running = true
        start()
    }

    fun stopCapture() {
        running = false
        if (currentThread() !== this) {
            runCatching { join(500) }
        }
    }

    @SuppressLint("MissingPermission")
    override fun run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)

        val frameSamples = sampleRate * frameMs / 1000
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) {
            onError(IllegalStateException("AudioRecord unsupported (minBuffer=$minBuffer)"))
            return
        }
        val bufferBytes = max(minBuffer, frameSamples * 2 * 4)

        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferBytes
            )
        } catch (t: Throwable) {
            onError(t)
            return
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            onError(IllegalStateException("AudioRecord failed to initialise"))
            return
        }

        try {
            record.startRecording()
            while (running) {
                val frame = ShortArray(frameSamples)
                var read = 0
                while (read < frameSamples && running) {
                    val n = record.read(frame, read, frameSamples - read, AudioRecord.READ_BLOCKING)
                    if (n < 0) throw IllegalStateException("AudioRecord.read error $n")
                    read += n
                }
                if (read == frameSamples) onFrame(frame)
            }
        } catch (t: Throwable) {
            if (running) onError(t)
        } finally {
            runCatching { record.stop() }
            record.release()
        }
    }
}
