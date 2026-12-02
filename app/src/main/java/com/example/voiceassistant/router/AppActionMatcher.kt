package com.example.voiceassistant.router

import com.example.voiceassistant.App
import com.example.voiceassistant.config.AppAction
import com.example.voiceassistant.config.AppConfig
import com.example.voiceassistant.macro.MacroReplayer
import com.example.voiceassistant.text.NormalizedText
import com.example.voiceassistant.text.TextNormalizer
import com.example.voiceassistant.text.Transliterator
import java.util.concurrent.ConcurrentHashMap

/**
 * Turns trigger phrases such as "telegram message {contact} {message}" into regular expressions
 * and extracts slot values. Pure and dependency free so it can be unit tested on the JVM.
 */
object Triggers {

    class Compiled(val regex: Regex, val slots: List<String>, val literal: String)

    private val slotToken = Regex("^\\{([A-Za-z_][A-Za-z0-9_]*)}$")
    private val cache = ConcurrentHashMap<String, Compiled>()
    private val none = Compiled(Regex("^$"), emptyList(), "")

    fun compile(trigger: String): Compiled? {
        val c = cache.getOrPut(trigger) { build(trigger) ?: none }
        return if (c === none) null else c
    }

    private fun build(trigger: String): Compiled? {
        val tokens = trigger.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        val lastSlot = tokens.indexOfLast { slotToken.matches(it) }
        val slots = ArrayList<String>()
        val parts = ArrayList<String>()
        val literal = StringBuilder()
        for ((i, tok) in tokens.withIndex()) {
            val sm = slotToken.matchEntire(tok)
            if (sm != null) {
                val group = "s${slots.size}"
                slots += sm.groupValues[1]
                parts += if (i == lastSlot) "(?<$group>.+)" else "(?<$group>.+?)"
            } else {
                val clean = TextNormalizer.clean(tok)
                if (clean.isEmpty()) continue
                literal.append(clean).append(' ')
                val alts = linkedSetOf(clean, Transliterator.alternate(clean)).filter { it.isNotBlank() }
                parts += alts.joinToString("|", "(?:", ")") { Regex.escape(it) }
            }
        }
        if (parts.isEmpty()) return null
        val re = Regex("^" + parts.joinToString("\\s+") + "$", RegexOption.IGNORE_CASE)
        return Compiled(re, slots, literal.toString().trim())
    }

    /** Matches [trigger] against any of [variants]; returns slot -> value, or null. */
    fun match(trigger: String, variants: List<String>): Map<String, String>? {
        val c = compile(trigger) ?: return null
        for (v in variants) {
            val m = c.regex.matchEntire(v.trim()) ?: continue
            val out = LinkedHashMap<String, String>()
            c.slots.forEachIndexed { i, name ->
                out[name] = (m.groups["s$i"]?.value ?: "").trim().trimEnd('.', '?', '!', ',').trim()
            }
            if (out.values.any { it.isEmpty() }) continue
            return out
        }
        return null
    }
}

data class AppActionMatch(
    val appId: String,
    val app: AppConfig,
    val actionName: String,
    val action: AppAction,
    val slots: Map<String, String>,
    val trigger: String
)

/** Tier 2: per-app action sets from apps/<app>.json, foreground app first. */
class AppActionMatcher(private val app: App) {

    fun match(original: String, n: NormalizedText, foregroundPkg: String?): AppActionMatch? {
        val variants = (listOf(original.trim()) + n.variants).distinct()
        var best: AppActionMatch? = null
        var bestScore = -1
        for ((id, cfg) in app.configManager.apps) {
            val fg = foregroundPkg != null &&
                (foregroundPkg in cfg.match.packages || foregroundPkg == cfg.packageName)
            for ((name, action) in cfg.actions) {
                for (t in action.triggers) {
                    val c = Triggers.compile(t) ?: continue
                    if (!fg && !mentionsApp(c.literal, cfg)) continue
                    val slots = Triggers.match(t, variants) ?: continue
                    if (!action.slots.all { it in slots }) continue
                    val score = (if (fg) 1000 else 0) + c.literal.length
                    if (score > bestScore) {
                        best = AppActionMatch(id, cfg, name, action, slots, t)
                        bestScore = score
                    }
                }
            }
        }
        return best
    }

    suspend fun execute(m: AppActionMatch, progress: ((String) -> Unit)?): ExecOutcome =
        executeAction(m.appId, m.app, m.actionName, m.action, m.slots, progress)

    suspend fun executeAction(
        appId: String,
        cfg: AppConfig,
        name: String,
        action: AppAction,
        slots: Map<String, String>,
        progress: ((String) -> Unit)?
    ): ExecOutcome {
        val r = MacroReplayer(app).run(
            label = "$appId.$name",
            steps = action.steps,
            slots = slots,
            appId = appId,
            appCfg = cfg,
            risk = action.risk,
            progress = progress
        )
        return ExecOutcome(r.success, r.message, cfg.packageName.ifBlank { appId })
    }

    private fun mentionsApp(literal: String, cfg: AppConfig): Boolean =
        cfg.match.aliases.any { a ->
            val c = TextNormalizer.clean(a)
            c.isNotEmpty() && (literal.contains(c) || literal.contains(Transliterator.toLatin(c)))
        }

}
