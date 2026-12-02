package com.example.voiceassistant.ai

import android.content.Context
import com.example.voiceassistant.App
import com.example.voiceassistant.config.AiProvidersConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** Task pools defined in ai_providers.json. */
enum class AiPool(val key: String) {
    FAST("fast_routing_and_parser"),
    CHAT("chat_and_agent"),
    COMPILER("agent_and_config_compiler"),
    FALLBACK("fallback_general")
}

data class AiMessage(val role: String, val content: String)

data class AiRequest(
    val messages: List<AiMessage>,
    val system: String? = null,
    val temperature: Float = 0.2f,
    val maxTokens: Int = 1024,
    val jsonMode: Boolean = false
)

data class AiResponse(
    val text: String,
    val provider: String,
    val model: String,
    val latencyMs: Long,
    val attempts: Int,
    val fallbackCount: Int
)

/** A provider/model chosen by the user in the chat UI; the pool chain remains as failover. */
data class PinnedModel(val provider: String, val model: String)

class AiException(
    val kind: Kind,
    val httpCode: Int? = null,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause) {
    enum class Kind { HTTP, TIMEOUT, CONNECTION, BAD_JSON, NO_KEY, CANCELLED, EMPTY }
}

/** Anything that can supply the AI provider configuration (ConfigManager in the app, a fake in tests). */
interface AiConfigSource {
    val aiProviders: AiProvidersConfig
}

object AiJson {
    val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    /** Extracts the first balanced JSON object from model output, tolerating ``` fences and prose. */
    fun extractObject(text: String): JsonObject? {
        var s = text.trim()
        if (s.startsWith("```")) {
            s = s.removePrefix("```json").removePrefix("```JSON").removePrefix("```").trim().removeSuffix("```").trim()
        }
        val start = s.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inStr = false
        var esc = false
        for (i in start until s.length) {
            val c = s[i]
            if (inStr) {
                if (esc) esc = false
                else if (c == '\\') esc = true
                else if (c == '"') inStr = false
            } else {
                when (c) {
                    '"' -> inStr = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return runCatching { json.parseToJsonElement(s.substring(start, i + 1)).jsonObject }.getOrNull()
                        }
                    }
                }
            }
        }
        return null
    }

    fun str(o: JsonObject, key: String): String? =
        (o[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
}

/**
 * API keys live in app-private storage (never in git or assets). Environment variables named in
 * ai_providers.json are a fallback for tests and CI.
 */
object ApiKeyStore {
    private fun prefs() = App.instance.getSharedPreferences("ai_keys", Context.MODE_PRIVATE)

    fun get(provider: String, envName: String? = null): String? =
        prefs().getString(provider, null)?.takeIf { it.isNotBlank() }
            ?: envName?.let { System.getenv(it) }?.takeIf { it.isNotBlank() }

    fun set(provider: String, key: String) {
        prefs().edit().putString(provider, key.trim()).apply()
    }

    fun clear(provider: String) {
        prefs().edit().remove(provider).apply()
    }

    fun has(provider: String, envName: String? = null): Boolean = get(provider, envName) != null
}
