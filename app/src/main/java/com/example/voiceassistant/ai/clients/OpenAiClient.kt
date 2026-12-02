package com.example.voiceassistant.ai.clients

import com.example.voiceassistant.ai.AiClient
import com.example.voiceassistant.ai.AiException
import com.example.voiceassistant.ai.AiJson
import com.example.voiceassistant.ai.AiRequest
import com.example.voiceassistant.ai.Http
import com.example.voiceassistant.ai.JSON_MEDIA
import com.example.voiceassistant.ai.normalizedForChat
import com.example.voiceassistant.config.ProviderEntry
import kotlinx.serialization.json.*
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Shared implementation for OpenAI-style /chat/completions APIs (OpenAI, xAI, Groq). */
open class OpenAiCompatClient(
    override val provider: String,
    private val baseUrl: String,
    private val extraHeaders: Map<String, String>,
    private val keyProvider: () -> String?,
    private val sendTemperature: Boolean = true
) : AiClient {

    private fun build(model: String, req: AiRequest, stream: Boolean): Request {
        val key = keyProvider() ?: throw AiException(AiException.Kind.NO_KEY, null, "No API key set for $provider")
        val body = buildJsonObject {
            put("model", model)
            put("stream", stream)
            put("max_completion_tokens", req.maxTokens)
            if (sendTemperature) put("temperature", req.temperature)
            if (req.jsonMode) put("response_format", buildJsonObject { put("type", "json_object") })
            put("messages", buildJsonArray {
                req.system?.let { sys -> add(buildJsonObject { put("role", "system"); put("content", sys) }) }
                req.messages.normalizedForChat().forEach { m ->
                    add(buildJsonObject { put("role", m.role); put("content", m.content) })
                }
            })
        }.toString()
        return Request.Builder()
            .url(baseUrl.trimEnd('/') + "/chat/completions")
            .header("Authorization", "Bearer $key")
            .apply { extraHeaders.forEach { (k, v) -> header(k, v) } }
            .post(body.toRequestBody(JSON_MEDIA))
            .build()
    }

    override suspend fun complete(model: String, request: AiRequest, timeoutMs: Long): String =
        Http.call(build(model, request, false), timeoutMs, false) { resp ->
            val root = runCatching { AiJson.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject }
                .getOrElse { throw AiException(AiException.Kind.BAD_JSON, null, "Unparseable response", it) }
            val text = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty()
            if (text.isBlank()) throw AiException(AiException.Kind.EMPTY, null, "Empty response")
            text
        }

    override suspend fun stream(
        model: String,
        request: AiRequest,
        timeoutMs: Long,
        onDelta: (String) -> Unit
    ): String = Http.call(build(model, request, true), timeoutMs, true) { resp ->
        val sb = StringBuilder()
        SseParser.forEachData(resp.body!!.source()) { data ->
            val delta = runCatching {
                AiJson.json.parseToJsonElement(data).jsonObject["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("delta")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            if (!delta.isNullOrEmpty()) { sb.append(delta); onDelta(delta) }
        }
        if (sb.isBlank()) throw AiException(AiException.Kind.EMPTY, null, "Empty stream")
        sb.toString()
    }

}

/** ChatGPT via the OpenAI API. Newer OpenAI models reject custom temperatures, so none is sent. */
class OpenAiClient(
    entry: ProviderEntry,
    keyProvider: () -> String?
) : OpenAiCompatClient(
    provider = "openai",
    baseUrl = entry.baseUrl,
    extraHeaders = entry.defaultHeaders,
    keyProvider = keyProvider,
    sendTemperature = false
)
