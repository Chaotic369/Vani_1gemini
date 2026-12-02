package com.example.voiceassistant.chat
import org.json.JSONArray
import org.json.JSONObject
class ChatExporter {
fun toMarkdown(title: String, messages: List<ChatMessageItem>): String {
return buildString {
append("# ").append(title).append("\n\n")
for (m in messages) {
val roleLabel = if (m.role == "user") "**You**" else "**Assistant**"
append(roleLabel).append(": ").append(m.text).append("\n\n")
m.trace?.let { t ->
append("> Tier ").append(t.tier).append(" | ").append(t.route)
append(" | ").append(t.latencyMs).append("ms | ok=").append(t.success).append("\n\n")
}
}
}.trim()
}
fun toJson(threadId: String, messages: List<ChatMessageItem>): String {
val arr = JSONArray()
for (m in messages) {
arr.put(
JSONObject().apply {
put("id", m.id)
put("role", m.role)
put("text", m.text)
put("timestamp", m.timestamp)
}
)
}
return JSONObject().apply {
put("threadId", threadId)
put("messages", arr)
}.toString(2)
}
}
