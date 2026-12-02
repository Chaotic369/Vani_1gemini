package com.example.voiceassistant.ai

/**
 * Per-key (provider) circuit breaker: after [threshold] consecutive failures the key is skipped
 * for the cooldown period. After the cooldown one trial call is allowed (half-open); a single
 * failure re-opens the circuit, a success closes it.
 */
class CircuitBreaker(
    private val threshold: () -> Int,
    private val cooldownMs: () -> Long,
    private val now: () -> Long = System::currentTimeMillis
) {
    constructor(threshold: Int, cooldownMs: Long, now: () -> Long = System::currentTimeMillis) :
        this({ threshold }, { cooldownMs }, now)

    private class State(var failures: Int = 0, var openUntil: Long = 0L)

    private val states = HashMap<String, State>()

    @Synchronized
    fun isOpen(key: String): Boolean {
        val s = states[key] ?: return false
        if (s.openUntil == 0L) return false
        if (now() >= s.openUntil) {
            // Half-open: allow a trial; one more failure re-opens immediately.
            s.openUntil = 0L
            s.failures = (threshold() - 1).coerceAtLeast(0)
            return false
        }
        return true
    }

    @Synchronized
    fun recordSuccess(key: String) {
        states.remove(key)
    }

    @Synchronized
    fun recordFailure(key: String) {
        val s = states.getOrPut(key) { State() }
        s.failures++
        if (s.failures >= threshold()) s.openUntil = now() + cooldownMs()
    }

    @Synchronized
    fun remainingMs(key: String): Long {
        val s = states[key] ?: return 0L
        return (s.openUntil - now()).coerceAtLeast(0L)
    }

    @Synchronized
    fun reset() {
        states.clear()
    }
}
