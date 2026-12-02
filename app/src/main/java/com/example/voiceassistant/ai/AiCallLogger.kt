package com.example.voiceassistant.ai

import com.example.voiceassistant.data.AiLogDao
import com.example.voiceassistant.data.AiLogEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Writes { timestamp, mode, pool, provider, model, latency_ms, status, fallback_count } rows to SQLite. */
class AiCallLogger(
    private val dao: AiLogDao,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    fun log(
        mode: String,
        pool: String,
        provider: String,
        model: String,
        latencyMs: Long,
        status: String,
        fallbackCount: Int
    ) {
        scope.launch {
            runCatching {
                dao.insert(
                    AiLogEntity(
                        timestamp = System.currentTimeMillis(),
                        mode = mode,
                        pool = pool,
                        provider = provider,
                        model = model,
                        latencyMs = latencyMs,
                        status = status,
                        fallbackCount = fallbackCount
                    )
                )
            }
        }
    }
}
