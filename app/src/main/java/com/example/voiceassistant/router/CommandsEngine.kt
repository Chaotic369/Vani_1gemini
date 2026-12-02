package com.example.voiceassistant.router

import com.example.voiceassistant.App
import com.example.voiceassistant.automation.StepOutcome
import com.example.voiceassistant.config.CommandRule
import com.example.voiceassistant.device.AppLauncher
import com.example.voiceassistant.device.CallController
import com.example.voiceassistant.device.Contact
import com.example.voiceassistant.device.ContactResult
import com.example.voiceassistant.device.ContactsResolver
import com.example.voiceassistant.device.MediaController
import com.example.voiceassistant.device.SystemActions
import com.example.voiceassistant.macro.SlotFiller
import com.example.voiceassistant.service.AutomationAccessibilityService
import com.example.voiceassistant.service.VoiceAssistantService
import com.example.voiceassistant.text.NormalizedText
import com.example.voiceassistant.text.TextNormalizer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.ConcurrentHashMap

/** A clarification the user must answer ("which Rahul?") before execution can finish. */
data class Followup(
    val prompt: String,
    val options: List<String>,
    val resolve: suspend (Int) -> ExecOutcome
)

data class ExecOutcome(
    val success: Boolean,
    val message: String,
    val target: String? = null,
    val followUp: Followup? = null
)

data class CommandMatch(val rule: CommandRule, val groups: Map<String, String>)

/** Tier 1: exact and regex rules from commands.json, executed without any AI. */
class CommandsEngine(private val app: App) {

    private val system by lazy { SystemActions(app) }
    private val launcher by lazy { AppLauncher(app) }
    private val media by lazy { MediaController(app) }
    private val calls by lazy { CallController(app) }
    private val contacts by lazy { ContactsResolver(app, app.aliasManager) }

    fun match(n: NormalizedText): CommandMatch? {
        for (rule in app.configManager.commands.commands) {
            matchRule(rule, n.variants)?.let { return CommandMatch(rule, it) }
        }
        return null
    }

    suspend fun execute(m: CommandMatch): ExecOutcome =
        run(m.rule, interpolate(m.rule.action.args, m.groups))

    /** Used by the AI intent parser: [args] fill the rule's `{placeholders}`. */
    suspend fun executeRule(rule: CommandRule, args: Map<String, String>): ExecOutcome =
        run(rule, interpolate(rule.action.args, args) + args)

    private suspend fun run(rule: CommandRule, a: Map<String, String>): ExecOutcome {
        val act = rule.action
        val svc = AutomationAccessibilityService.instance
        val risk = rule.risk
        if (risk != null && risk != "call" && app.safetyGuard.requiresConfirmation(risk, null)) {
            if (!app.confirmationManager.confirm("Run \"${rule.id.replace('_', ' ')}\"?", risk)) {
                return ExecOutcome(false, "Cancelled")
            }
        }
        return when (act.type) {
            "global" -> {
                val s = svc ?: return noService()
                if (s.performGlobal(act.name)) ok("Done: ${act.name.lowercase()}", act.name) else fail("Couldn't perform ${act.name}")
            }
            "system" -> if (system.run(act.name, a)) ok("Done: ${act.name.replace('_', ' ')}") else fail("Couldn't do ${act.name}")
            "gesture" -> {
                val s = svc ?: return noService()
                val done = when (act.name) {
                    "scroll_top" -> s.gestures.scrollToTop()
                    "scroll" -> s.gestures.scroll(a["direction"] ?: "down")
                    else -> false
                }
                if (done) ok("Done") else fail("Gesture failed")
            }
            "overlay" -> {
                val s = svc ?: return noService()
                when (act.name) {
                    "show_numbers" -> {
                        val n = s.overlay.show()
                        if (n > 0) ok("Showing $n numbers. Say \"tap 3\" for example.") else fail("Nothing tappable on this screen")
                    }
                    "hide_numbers" -> { s.overlay.hide(); ok("Numbers hidden") }
                    "tap_number" -> {
                        val idx = a["index"]?.toIntOrNull() ?: return fail("Which number?")
                        val node = s.overlay.nodeAt(idx) ?: return fail("No badge $idx. Say \"show numbers\" first.")
                        val r = s.dispatcher.clickDump(node)
                        s.overlay.hide()
                        if (r is StepOutcome.Ok) ok("Tapped $idx", node.label) else fail("Couldn't tap $idx")
                    }
                    else -> fail("Unknown overlay command")
                }
            }
            "ui" -> {
                val s = svc ?: return noService()
                val text = a["text"].orEmpty()
                val r = s.dispatcher.clickByText(text)
                if (r is StepOutcome.Ok) ok("Tapped \"$text\"", text)
                else fail((r as? StepOutcome.Failed)?.reason ?: "Couldn't find \"$text\"")
            }
            "app" -> appCommand(act.name, a)
            "call" -> call(a["contact"].orEmpty())
            "browser" -> {
                val q = a["query"].orEmpty()
                if (system.webSearch(q)) ok("Searching for \"$q\"") else fail("No browser available")
            }
            "media" -> if (media.run(act.name)) ok("Done") else fail("Media control failed")
            "alias" -> alias(act.name, a)
            "assistant" -> when (act.name) {
                "stop" -> { VoiceAssistantService.stop(app); ok("Stopped listening") }
                "cancel" -> {
                    app.confirmationManager.cancelAll()
                    svc?.overlay?.hide()
                    ok("Cancelled")
                }
                else -> fail("Unknown assistant command")
            }
            else -> fail("Unsupported command type \"${act.type}\"")
        }
    }

    private suspend fun appCommand(name: String, a: Map<String, String>): ExecOutcome {
        val spoken = a["app"].orEmpty()
        return when (name) {
            "open" -> {
                val r = launcher.open(spoken)
                if (r.ok) ok("Opened ${r.label}", r.pkg) else fail("I couldn't find an app called \"$spoken\"")
            }
            "close" -> {
                val resolved = launcher.resolve(spoken) ?: return fail("I couldn't find an app called \"$spoken\"")
                if (launcher.close(resolved.pkg)) ok("Closed ${resolved.label}", resolved.pkg)
                else fail("Closing apps needs Shizuku access. Open Setup to enable it.")
            }
            else -> fail("Unknown app command")
        }
    }

    private suspend fun call(spoken: String): ExecOutcome {
        if (spoken.isBlank()) return fail("Who should I call?")
        return when (val r = contacts.resolve(spoken)) {
            is ContactResult.None -> fail("I couldn't find a contact matching \"$spoken\"")
            is ContactResult.Digits -> dial(r.number, r.number, whitelisted = false)
            is ContactResult.Single -> dial(r.contact.name, r.contact.number, app.aliasManager.isAlias(spoken))
            is ContactResult.Multiple -> {
                val options = r.contacts.map { "${it.name} (${it.number})" }
                val prompt = "Which one? " + options.withIndex().joinToString("  ") { "${it.index + 1}) ${it.value}" }
                ExecOutcome(
                    success = false,
                    message = prompt,
                    followUp = Followup(prompt, options) { idx -> dialContact(r.contacts[idx]) }
                )
            }
        }
    }

    private suspend fun dialContact(c: Contact): ExecOutcome = dial(c.name, c.number, whitelisted = false)

    private suspend fun dial(name: String, number: String, whitelisted: Boolean): ExecOutcome {
        if (!whitelisted && app.safetyGuard.requiresConfirmation("call", null)) {
            if (!app.confirmationManager.confirm("Call $name?", "call")) return ExecOutcome(false, "Call cancelled")
        }
        return if (calls.call(number)) ok("Calling $name", name) else fail("I couldn't start the call")
    }

    private fun alias(name: String, a: Map<String, String>): ExecOutcome = when (name) {
        "add" -> {
            val alias = a["alias"].orEmpty()
            val target = a["target"].orEmpty()
            if (alias.isBlank() || target.isBlank()) fail("Say: add alias <name> for <contact or number>")
            else { app.aliasManager.add(alias, target); ok("Alias \"$alias\" now points to $target") }
        }
        "remove" -> {
            val alias = a["alias"].orEmpty()
            if (app.aliasManager.remove(alias)) ok("Removed alias \"$alias\"") else fail("No alias called \"$alias\"")
        }
        "list" -> {
            val all = app.aliasManager.allAliases()
            if (all.isEmpty()) ok("You have no aliases yet.")
            else ok(all.entries.joinToString("; ") { "${it.key} → ${it.value}" })
        }
        else -> fail("Unknown alias command")
    }

    private fun interpolate(args: Map<String, JsonElement>, groups: Map<String, String>): Map<String, String> =
        args.mapValues { (_, v) ->
            val raw = (v as? JsonPrimitive)?.content ?: v.toString()
            SlotFiller.fill(raw, groups)
        }

    private fun ok(msg: String, target: String? = null) = ExecOutcome(true, msg, target)
    private fun fail(msg: String) = ExecOutcome(false, msg)
    private fun noService() = ExecOutcome(false, "Accessibility service isn't connected. Enable it in Setup.")

    companion object {
        private val regexCache = ConcurrentHashMap<String, Regex>()
        private val groupNames = ConcurrentHashMap<String, List<String>>()
        private val exactCache = ConcurrentHashMap<String, Set<String>>()
        private val nameRe = Regex("\\(\\?<([A-Za-z][A-Za-z0-9]*)>")

        /** Pure matcher: returns the named capture groups on a hit (empty map for exact hits). */
        fun matchRule(rule: CommandRule, variants: List<String>): Map<String, String>? {
            if (rule.match.exact.isNotEmpty()) {
                val key = rule.id + ":" + rule.match.exact.hashCode()
                val set = exactCache.getOrPut(key) {
                    rule.match.exact.flatMap { TextNormalizer.normalize(it).variants }.toSet()
                }
                if (variants.any { it in set }) return emptyMap()
            }
            for (pattern in rule.match.regex) {
                val re = regexCache.getOrPut(pattern) { Regex(pattern, RegexOption.IGNORE_CASE) }
                val names = groupNames.getOrPut(pattern) { nameRe.findAll(pattern).map { it.groupValues[1] }.toList() }
                for (v in variants) {
                    val m = re.matchEntire(v) ?: continue
                    return names.mapNotNull { n -> m.groups[n]?.value?.let { n to it.trim() } }.toMap()
                }
            }
            return null
        }
    }

}
