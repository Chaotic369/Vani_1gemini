package com.example.voiceassistant.ai

import com.example.voiceassistant.config.ProviderEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

/** Unified provider abstraction with streaming and non-streaming completion. */
interface AiClient {
    val provider: String

    /** Returns the full response text or throws [AiException]. */
    suspend fun complete(model: String, request: AiRequest, timeoutMs: Long): String

    /** Streams text deltas to [onDelta] and returns the full text, or throws [AiException]. */
    suspend fun stream(model: String, request: AiRequest, timeoutMs: Long, onDelta: (String) -> Unit): String

}

val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

/** Shared OkHttp plumbing: cancellation, timeouts and error classification. */
object Http {
    private val base: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .retryOnConnectionFailure(true)
            .connectTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    suspend fun <T> call(
        request: Request,
        timeoutMs: Long,
        streaming: Boolean,
        block: (Response) -> T
    ): T = withContext(Dispatchers.IO) {
        val client = base.newBuilder().apply {
            if (streaming) {
                readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                callTimeout(0, TimeUnit.MILLISECONDS)
            } else {
                callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            }
        }.build()
        val call = client.newCall(request)
        val handle = coroutineContext[Job]?.invokeOnCompletion { cause -> if (cause != null) call.cancel() }
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val body = runCatching { resp.body?.string().orEmpty().take(300) }.getOrDefault("")
                    throw AiException(AiException.Kind.HTTP, resp.code, "HTTP ${resp.code}: $body")
                }
                block(resp)
            }
        } catch (e: AiException) {
            throw e
        } catch (e: InterruptedIOException) {
            if (!isActive) throw AiException(AiException.Kind.CANCELLED, null, "cancelled", e)
            throw AiException(AiException.Kind.TIMEOUT, null, "timeout after ${timeoutMs}ms", e)
        } catch (e: IOException) {
            if (call.isCanceled() && !isActive) throw AiException(AiException.Kind.CANCELLED, null, "cancelled", e)
            throw AiException(AiException.Kind.CONNECTION, null, e.message ?: "connection error", e)
        } finally {
            handle?.dispose()
        }
    }

}

/** Providers require strictly alternating user/assistant turns starting with "user". */
fun List<AiMessage>.normalizedForChat(): List<AiMessage> {
    val out = ArrayList<AiMessage>()
    for (m in this) {
        if (m.content.isBlank()) continue
        val role = if (m.role == "assistant") "assistant" else "user"
        val last = out.lastOrNull()
        if (last != null && last.role == role) {
            out[out.lastIndex] = last.copy(content = last.content + "\n\n" + m.content)
        } else {
            out += AiMessage(role, m.content)
        }
    }
    while (out.isNotEmpty() && out.first().role == "assistant") out.removeAt(0)
    return out
}

/** Builds the real HTTP clients from ai_providers.json entries and stored API keys. */
object DefaultClients {
    fun create(provider: String, entry: ProviderEntry?): AiClient? {
        entry ?: return null
        val key = { ApiKeyStore.get(provider, entry.apiKeyEnv) }
        return when (provider) {
            "anthropic" -> com.example.voiceassistant.ai.clients.AnthropicClient(entry, key)
            "xai" -> com.example.voiceassistant.ai.clients.XAiClient(entry, key)
            "groq" -> com.example.voiceassistant.ai.clients.GroqClient(entry, key)
            "gemini" -> com.example.voiceassistant.ai.clients.GoogleGeminiClient(entry, key)
            "openai" -> com.example.voiceassistant.ai.clients.OpenAiClient(entry, key)
            else -> null
        }
    }
}
