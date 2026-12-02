package com.example.voiceassistant.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CircuitBreakerTest {

    @Test
    fun tripsAfterThresholdFailuresAndRecoversAfterCooldown() {
        var now = 10_000L
        val cb = CircuitBreaker(threshold = 3, cooldownMs = 5_000L, now = { now })

        assertFalse(cb.isOpen("groq"))
        cb.recordFailure("groq")
        cb.recordFailure("groq")
        assertFalse(cb.isOpen("groq"))

        cb.recordFailure("groq")
        assertTrue(cb.isOpen("groq"))

        now += 4_999L
        assertTrue(cb.isOpen("groq"))

        now += 2L
        assertFalse(cb.isOpen("groq"))
    }
}
