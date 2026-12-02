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

/** Claude via the Anthropic Messages API (SSE streaming supported). */
class AnthropicClient(
    private val entry: ProviderEntry,
    private val keyProvider: () -> String?
) : AiClient {

    override val provider = "anthropic"

    private fun build(model: String, req: AiRequest, stream: Boolean): Request {
        val key = keyProvider() ?: throw AiException(AiException.Kind.NO_KEY, null, "No API key set for anthropic")
        val body = buildJsonObject {
            put("model", model)
            put("max_tokens", req.maxTokens)
            put("stream", stream)
            req.system?.let { put("system", it) }
            put("messages", buildJsonArray {
                req.messages.normalizedForChat().forEach { m ->
                    add(buildJsonObject { put("role", m.role); put("content", m.content) })
                }
            })
        }.toString()
        return Request.Builder()
            .url(entry.baseUrl.trimEnd('/') + "/messages")
            .header("x-api-key", key)
            .header("anthropic-version", entry.defaultHeaders["anthropic-version"] ?: "2023-06-01")
            .post(body.toRequestBody(JSON_MEDIA))
            .build()
    }

    override suspend fun complete(model: String, request: AiRequest, timeoutMs: Long): String =
        Http.call(build(model, request, false), timeoutMs, false) { resp ->
            val root = runCatching { AiJson.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject }
                .getOrElse { throw AiException(AiException.Kind.BAD_JSON, null, "Unparseable response", it) }
            val text = root["content"]?.jsonArray
                ?.mapNotNull { it.jsonObject.takeIf { b -> b["type"]?.jsonPrimitive?.contentOrNull == "text" } }
                ?.joinToString("") { it["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }
                .orEmpty()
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
            val obj = runCatching { AiJson.json.parseToJsonElement(data).jsonObject }.getOrNull() ?: return@forEachData
            when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                "content_block_delta" -> {
                    val d = obj["delta"]?.jsonObject
                    if (d?.get("type")?.jsonPrimitive?.contentOrNull == "text_delta") {
                        val t = d["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (t.isNotEmpty()) { sb.append(t); onDelta(t) }
                    }
                }
                "error" -> throw AiException(AiException.Kind.HTTP, 529, "Stream error: ${data.take(200)}")
            }
        }
        if (sb.isBlank()) throw AiException(AiException.Kind.EMPTY, null, "Empty stream")
        sb.toString()
    }

}
