package com.example.voiceassistant.router

import com.example.voiceassistant.App
import com.example.voiceassistant.ai.AiJson
import com.example.voiceassistant.ai.AiMessage
import com.example.voiceassistant.ai.AiPool
import com.example.voiceassistant.ai.AiRequest
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

data class ParsedIntent(
    val kind: String,
    val id: String? = null,
    val app: String? = null,
    val action: String? = null,
    val slots: Map<String, String> = emptyMap(),
    val args: Map<String, String> = emptyMap(),
    val goal: String? = null,
    val reply: String? = null
)

/** Tier 4: maps free-form phrasing to structured action JSON via the fast AI chain. */
class AiIntentParser(private val app: App) {

    suspend fun parse(utterance: String, foregroundPkg: String?): ParsedIntent? {
        val system = SYSTEM + "\n\nCATALOG\n" + catalog() +
            (foregroundPkg?.let { "\nForeground package: $it" } ?: "")
        val resp = try {
            app.aiOrchestrator.complete(
                pool = AiPool.FAST,
                request = AiRequest(
                    messages = listOf(AiMessage("user", utterance)),
                    system = system,
                    temperature = 0f,
                    maxTokens = 300,
                    jsonMode = true
                ),
                validate = { validate(it) }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return null
        }
        return decode(resp.text)
    }

    private fun decode(text: String): ParsedIntent? {
        val o = AiJson.extractObject(text) ?: return null
        val kind = AiJson.str(o, "kind") ?: return null
        fun map(key: String): Map<String, String> =
            (o[key] as? JsonObject)
                ?.mapNotNull { (k, v) ->
                    (v as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.let { k to it }
                }?.toMap().orEmpty()
        return ParsedIntent(
            kind = kind,
            id = AiJson.str(o, "id"),
            app = AiJson.str(o, "app"),
            action = AiJson.str(o, "action"),
            slots = map("slots"),
            args = map("args"),
            goal = AiJson.str(o, "goal"),
            reply = AiJson.str(o, "reply")
        )
    }

    private fun validate(text: String): Boolean {
        val i = decode(text) ?: return false
        val cfg = app.configManager
        return when (i.kind) {
            "command" -> cfg.commands.commands.any { it.id == i.id }
            "app_action" -> cfg.apps[i.app]?.actions?.containsKey(i.action) == true
            "macro" -> cfg.macros.containsKey(i.id)
            "agent" -> !i.goal.isNullOrBlank()
            "chat" -> !i.reply.isNullOrBlank()
            else -> false
        }
    }

    private fun catalog(): String {
        val cfg = app.configManager
        val sb = StringBuilder()
        sb.append("Commands (id(args)):\n")
        cfg.commands.commands.take(60).forEach { c ->
            sb.append("- ").append(c.id).append('(').append(c.action.args.keys.joinToString(",")).append(")\n")
        }
        sb.append("Apps (id: aliases | action(slots)):\n")
        cfg.apps.entries.take(40).forEach { (id, a) ->
            if (a.actions.isEmpty()) return@forEach
            sb.append("- ").append(id).append(": ").append(a.match.aliases.take(3).joinToString(","))
                .append(" | ")
                .append(a.actions.entries.take(24).joinToString(" ") { "${it.key}(${it.value.slots.joinToString(",")})" })
                .append('\n')
        }
        sb.append("Macros (id: name):\n")
        cfg.macros.values.take(40).forEach { sb.append("- ").append(it.id).append(": ").append(it.name).append('\n') }
        return sb.toString()
    }

    companion object {
        private val SYSTEM = """

You convert one spoken or typed phone-assistant request into exactly ONE JSON object. Output JSON only, no prose.
Schemas:
{"kind":"command","id":"<command id>","args":{"<arg>":"<value>"}}
{"kind":"app_action","app":"<app id>","action":"<action name>","slots":{"<slot>":"<value>"}}
{"kind":"macro","id":"<macro id>","slots":{}}
{"kind":"agent","goal":"<what to achieve on screen>"}
{"kind":"chat","reply":"<short answer>"}
Use "agent" when the task needs several screen steps that no catalog entry covers. Use "chat" only for pure questions or conversation.
The request may mix Hindi, English and Hinglish. Use only ids and names from the catalog. Never invent contacts or numbers.
        """.trimIndent()
    }
}
