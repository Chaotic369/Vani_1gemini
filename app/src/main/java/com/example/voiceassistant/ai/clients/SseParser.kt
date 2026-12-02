package com.example.voiceassistant.ai.clients

import okio.BufferedSource

/** Minimal Server-Sent-Events reader: calls [forEachData] once per `data:` line until `[DONE]`. */
object SseParser {

    fun forEachData(source: BufferedSource, onData: (String) -> Unit) {
        while (true) {
            val line = source.readUtf8Line() ?: break
            if (!line.startsWith("data:")) continue
            val payload = line.substring(5).trim()
            if (payload.isEmpty()) continue
            if (payload == "[DONE]") break
            onData(payload)
        }
    }

}
