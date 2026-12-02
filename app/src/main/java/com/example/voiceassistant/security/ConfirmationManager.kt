package com.example.voiceassistant.security

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class ConfirmationRequest(
    val id: String,
    val prompt: String,
    val risk: String
)

/**
 * Coordinates voice or chat UI confirmations for high-risk actions (call, send, pay, delete).
 * [confirm] suspends until [resolve] or [cancelAll] is invoked (or times out safely to false).
 */
class ConfirmationManager {
    private val _pending = MutableStateFlow<ConfirmationRequest?>(null)
    val pending: StateFlow<ConfirmationRequest?> = _pending.asStateFlow()

    private val waiters = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    suspend fun confirm(prompt: String, risk: String, timeoutMs: Long = 30_000L): Boolean {
        val req = ConfirmationRequest(
            id = UUID.randomUUID().toString(),
            prompt = prompt,
            risk = risk
        )
        val deferred = CompletableDeferred<Boolean>()
        waiters[req.id] = deferred
        _pending.value = req
        return try {
            withTimeoutOrNull(timeoutMs) { deferred.await() } ?: false
        } finally {
            waiters.remove(req.id)
            if (_pending.value?.id == req.id) _pending.value = null
        }
    }

    fun resolve(id: String, approved: Boolean) {
        waiters.remove(id)?.complete(approved)
        if (_pending.value?.id == id) _pending.value = null
    }

    fun cancelAll() {
        waiters.values.forEach { it.complete(false) }
        waiters.clear()
        _pending.value = null
    }
}
