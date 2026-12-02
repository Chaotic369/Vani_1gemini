package com.example.voiceassistant.audio

import com.example.voiceassistant.stt.SttEngine
import kotlin.math.max
import kotlin.math.sqrt

/** Voice-activity detector working on 16 kHz mono PCM frames of any size. */
interface VadEngine {
    fun isSpeech(frame: ShortArray): Boolean
    fun reset()
    fun close()
}

/** Dependency-free fallback VAD: RMS energy against an adaptive noise floor. */
class EnergyVad(
    private val margin: Float = 3.0f,
    private val minRms: Float = 300f
) : VadEngine {

    private var noiseFloor = 200f
    private var hangoverFrames = 0

    override fun isSpeech(frame: ShortArray): Boolean {
        if (frame.isEmpty()) return false
        var sum = 0.0
        for (s in frame) sum += s.toDouble() * s.toDouble()
        val rms = sqrt(sum / frame.size).toFloat()

        val speech = rms > max(minRms, noiseFloor * margin)
        if (speech) {
            hangoverFrames = 5
        } else {
            noiseFloor = noiseFloor * 0.95f + rms * 0.05f
            if (hangoverFrames > 0) {
                hangoverFrames--
                return true
            }
        }
        return speech
    }

    override fun reset() {
        hangoverFrames = 0
    }

    override fun close() {}

}

/**
 * Turns a continuous stream of frames into utterances. Speech frames (plus a short pre-roll)
 * are fed to the STT engine; after [silenceTimeoutMs] of silence the utterance is finalised.
 */
class UtteranceSegmenter(
    private val vad: VadEngine,
    private val stt: SttEngine,
    private val frameMs: Int,
    private val silenceTimeoutMs: Int,
    private val maxUtteranceMs: Int = 15_000,
    private val preRollFrames: Int = 10,
    private val onSpeechStart: () -> Unit = {},
    private val onEndpoint: () -> Unit = {}
) {
    private val preRoll = java.util.ArrayDeque<ShortArray>()
    private var inSpeech = false
    private var silenceMs = 0
    private var utteranceMs = 0

    val isInSpeech: Boolean get() = inSpeech

    @Synchronized
    fun feed(frame: ShortArray) {
        if (vad.isSpeech(frame)) {
            if (!inSpeech) {
                inSpeech = true
                utteranceMs = 0
                while (preRoll.isNotEmpty()) stt.acceptAudio(preRoll.pollFirst()!!)
                onSpeechStart()
            }
            silenceMs = 0
            utteranceMs += frameMs
            stt.acceptAudio(frame)
        } else if (inSpeech) {
            stt.acceptAudio(frame)
            silenceMs += frameMs
            utteranceMs += frameMs
            if (silenceMs >= silenceTimeoutMs) endNow()
        } else {
            preRoll.addLast(frame)
            if (preRoll.size > preRollFrames) preRoll.pollFirst()
        }
        if (inSpeech && utteranceMs >= maxUtteranceMs) endNow()
    }

    /** Ends the current utterance (if any) and asks the engine for its final result. */
    @Synchronized
    fun endNow() {
        if (!inSpeech) return
        inSpeech = false
        silenceMs = 0
        utteranceMs = 0
        vad.reset()
        stt.finalizeUtterance()
        onEndpoint()
    }

    /** Forces finalisation even if no speech was detected (used on "stop listening"). */
    @Synchronized
    fun flush() {
        inSpeech = false
        silenceMs = 0
        utteranceMs = 0
        vad.reset()
        stt.finalizeUtterance()
    }
}
