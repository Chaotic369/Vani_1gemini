package com.example.voiceassistant.ai

import com.example.voiceassistant.config.AiProvidersConfig
import com.example.voiceassistant.config.ChainEntry
import com.example.voiceassistant.config.FailoverPolicy
import com.example.voiceassistant.config.ProviderEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.random.Random

/**
 * Runs a request through an ordered model chain with timeouts, bounded retries with jittered
 * backoff, circuit breakers and automatic failover on 429/5xx/timeouts/connection errors/bad JSON.
 * Every call is audited into SQLite through [AiCallLogger].
 */
class AiOrchestrator(
    private val source: AiConfigSource,
    private val logger: AiCallLogger?,
    private val clientFactory: (String, ProviderEntry?) -> AiClient? = DefaultClients::create,
    private val clock: () -> Long = System::currentTimeMillis,
    val breaker: CircuitBreaker = CircuitBreaker(
        { source.aiProviders.failoverPolicy.circuitBreakerFailureThreshold },
        { source.aiProviders.failoverPolicy.circuitBreakerCooldownSeconds * 1000L },
        clock
    )
) {

    suspend fun complete(
        pool: AiPool,
        request: AiRequest,
        pinned: PinnedModel? = null,
        validate: ((String) -> Boolean)? = null
    ): AiResponse = run(pool, request, pinned, false, null, null, null, validate)

    /**
     * Streams the answer. [onStatus] receives routing notes ("Routing via Groq • ..."), and
     * [onReset] fires when a failover discards a partially streamed answer.
     */
    suspend fun stream(
        pool: AiPool,
        request: AiRequest,
        pinned: PinnedModel? = null,
        onStatus: ((String) -> Unit)? = null,
        onReset: (() -> Unit)? = null,
        onDelta: (String) -> Unit
    ): AiResponse = run(pool, request, pinned, true, onStatus, onReset, onDelta, null)

    private suspend fun run(
        pool: AiPool,
        request: AiRequest,
        pinned: PinnedModel?,
        streaming: Boolean,
        onStatus: ((String) -> Unit)?,
        onReset: (() -> Unit)?,
        onDelta: ((String) -> Unit)?,
        validate: ((String) -> Boolean)?
    ): AiResponse {
        val cfg = source.aiProviders
        val policy = cfg.failoverPolicy
        val chain = buildChain(cfg, pool, pinned)
        if (chain.isEmpty()) throw AiException(AiException.Kind.EMPTY, null, "No models configured for ${pool.key}")

        val mode = if (streaming) "stream" else "complete"
        var attempts = 0
        var last: AiException? = null
        var emitted = false

        for ((hops, entry) in chain.withIndex()) {
            if (breaker.isOpen(entry.provider)) {
                last = last ?: AiException(
                    AiException.Kind.CONNECTION, null,
                    "${entry.provider} is cooling down after repeated failures"
                )
                continue
            }
            val client = clientFactory(entry.provider, cfg.providers[entry.provider]) ?: continue
            onStatus?.invoke(
                if (hops == 0) "Routing via ${entry.provider} • ${entry.model}..."
                else "Failing over to ${entry.provider} • ${entry.model}..."
            )

            var retry = 0
            while (true) {
                attempts++
                val t0 = clock()
                try {
                    if (emitted) { onReset?.invoke(); emitted = false }
                    val text = if (streaming) {
                        client.stream(entry.model, request, entry.timeoutMs) { delta ->
                            emitted = true
                            onDelta?.invoke(delta)
                        }
                    } else {
                        client.complete(entry.model, request, entry.timeoutMs)
                    }
                    if (validate != null && !validate(text)) {
                        throw AiException(AiException.Kind.BAD_JSON, null, "Response failed schema validation")
                    }
                    breaker.recordSuccess(entry.provider)
                    val latency = clock() - t0
                    logger?.log(mode, pool.key, entry.provider, entry.model, latency, "ok", hops)
                    return AiResponse(text, entry.provider, entry.model, latency, attempts, hops)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: AiException) {
                    last = e
                    if (e.kind == AiException.Kind.CANCELLED) throw CancellationException("cancelled")
                    if (e.kind != AiException.Kind.NO_KEY && countsAgainstProvider(e, policy)) {
                        breaker.recordFailure(entry.provider)
                    }
                    if (e.kind != AiException.Kind.NO_KEY) {
                        logger?.log(mode, pool.key, entry.provider, entry.model, clock() - t0, statusOf(e), hops)
                    }
                    if (isTransient(e, policy) && retry < policy.maxRetriesPerModel && !breaker.isOpen(entry.provider)) {
                        retry++
                        delay(backoffMs(retry, policy))
                        continue
                    }
                    break
                } catch (t: Throwable) {
                    last = AiException(AiException.Kind.CONNECTION, null, t.message ?: t.javaClass.simpleName, t)
                    breaker.recordFailure(entry.provider)
                    logger?.log(mode, pool.key, entry.provider, entry.model, clock() - t0, "error", hops)
                    break
                }
            }
        }
        throw last ?: AiException(AiException.Kind.EMPTY, null, "All providers are unavailable")
    }

    private fun buildChain(cfg: AiProvidersConfig, pool: AiPool, pinned: PinnedModel?): List<ChainEntry> {
        val main = cfg.pools[pool.key].orEmpty()
        val fallback = if (pool == AiPool.FALLBACK) emptyList() else cfg.pools[AiPool.FALLBACK.key].orEmpty()
        val merged = (main + fallback).distinctBy { it.provider to it.model }
        if (pinned == null) return merged
        val timeout = main.firstOrNull()?.timeoutMs ?: 8000L
        return listOf(ChainEntry(pinned.provider, pinned.model, timeout)) +
            merged.filterNot { it.provider == pinned.provider && it.model == pinned.model }
    }

    private fun httpFailover(e: AiException, p: FailoverPolicy): Boolean =
        e.kind == AiException.Kind.HTTP && e.httpCode?.let { it in p.failoverOnHttp } == true

    private fun countsAgainstProvider(e: AiException, p: FailoverPolicy): Boolean = when (e.kind) {
        AiException.Kind.HTTP -> httpFailover(e, p)
        AiException.Kind.TIMEOUT -> p.failoverOnTimeout
        AiException.Kind.CONNECTION -> p.failoverOnConnectionError
        AiException.Kind.BAD_JSON -> p.failoverOnBadJson
        AiException.Kind.EMPTY -> true
        else -> false
    }

    /** Only 5xx and connection errors are retried on the same model; 429/timeouts/bad JSON fail over at once. */
    private fun isTransient(e: AiException, p: FailoverPolicy): Boolean =
        (e.kind == AiException.Kind.HTTP && (e.httpCode ?: 0) in 500..599 && httpFailover(e, p)) ||
            (e.kind == AiException.Kind.CONNECTION && p.failoverOnConnectionError)

    private fun backoffMs(retry: Int, p: FailoverPolicy): Long {
        val exp = min(p.backoffBaseMs * (1L shl (retry - 1).coerceAtMost(10)), p.backoffMaxMs)
        val jitter = 1.0 + (Random.nextDouble() * 2 - 1) * p.backoffJitter
        return (exp * jitter).toLong().coerceAtLeast(0)
    }

    private fun statusOf(e: AiException): String = when (e.kind) {
        AiException.Kind.HTTP -> "http_${e.httpCode}"
        AiException.Kind.TIMEOUT -> "timeout"
        AiException.Kind.CONNECTION -> "connection_error"
        AiException.Kind.BAD_JSON -> "bad_json"
        AiException.Kind.NO_KEY -> "no_key"
        AiException.Kind.EMPTY -> "empty"
        AiException.Kind.CANCELLED -> "cancelled"
    }
}
