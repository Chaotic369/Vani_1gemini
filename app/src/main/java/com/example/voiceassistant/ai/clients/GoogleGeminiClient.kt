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

/** Gemini via the Generative Language API (generateContent / streamGenerateContent). */
class GoogleGeminiClient(
    private val entry: ProviderEntry,
    private val keyProvider: () -> String?
) : AiClient {

    override val provider = "gemini"

    private fun build(model: String, req: AiRequest, stream: Boolean): Request {
        val key = keyProvider() ?: throw AiException(AiException.Kind.NO_KEY, null, "No API key set for gemini")
        val url = entry.baseUrl.trimEnd('/') + "/models/$model:" +
            if (stream) "streamGenerateContent?alt=sse" else "generateContent"
        val body = buildJsonObject {
            req.system?.let { sys ->
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray { add(buildJsonObject { put("text", sys) }) })
                })
            }
            put("contents", buildJsonArray {
                req.messages.normalizedForChat().forEach { m ->
                    add(buildJsonObject {
                        put("role", if (m.role == "assistant") "model" else "user")
                        put("parts", buildJsonArray { add(buildJsonObject { put("text", m.content) }) })
                    })
                }
            })
            put("generationConfig", buildJsonObject {
                put("temperature", req.temperature)
                put("maxOutputTokens", req.maxTokens)
                if (req.jsonMode) put("responseMimeType", "application/json")
            })
        }.toString()
        return Request.Builder()
            .url(url)
            .header("x-goog-api-key", key)
            .post(body.toRequestBody(JSON_MEDIA))
            .build()
    }

    private fun textOf(root: JsonObject): String =
        root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("content")?.jsonObject?.get("parts")?.jsonArray
            ?.filter { it.jsonObject["thought"]?.jsonPrimitive?.booleanOrNull != true }
            ?.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }
            .orEmpty()

    override suspend fun complete(model: String, request: AiRequest, timeoutMs: Long): String =
        Http.call(build(model, request, false), timeoutMs, false) { resp ->
            val root = runCatching { AiJson.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject }
                .getOrElse { throw AiException(AiException.Kind.BAD_JSON, null, "Unparseable response", it) }
            val text = textOf(root)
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
            val t = textOf(obj)
            if (t.isNotEmpty()) { sb.append(t); onDelta(t) }
        }
        if (sb.isBlank()) throw AiException(AiException.Kind.EMPTY, null, "Empty stream")
        sb.toString()
    }

}
