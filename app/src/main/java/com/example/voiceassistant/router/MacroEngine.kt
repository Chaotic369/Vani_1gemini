package com.example.voiceassistant.router

import com.example.voiceassistant.App
import com.example.voiceassistant.macro.Macro
import com.example.voiceassistant.macro.MacroReplayer
import com.example.voiceassistant.text.NormalizedText

data class MacroMatch(val macro: Macro, val slots: Map<String, String>)

/** Tier 3: saved, parameterised macros with voice triggers. */
class MacroEngine(private val app: App) {

    fun match(original: String, n: NormalizedText): MacroMatch? {
        val variants = (listOf(original.trim()) + n.variants).distinct()
        var best: MacroMatch? = null
        var bestLen = -1
        for (macro in app.configManager.macros.values) {
            for (t in macro.triggers) {
                val c = Triggers.compile(t) ?: continue
                val slots = Triggers.match(t, variants) ?: continue
                if (!macro.slots.all { it in slots }) continue
                if (c.literal.length > bestLen) {
                    best = MacroMatch(macro, slots)
                    bestLen = c.literal.length
                }
            }
        }
        return best
    }

    suspend fun execute(m: MacroMatch, progress: ((String) -> Unit)?): ExecOutcome {
        val macro = m.macro
        val appEntry = app.configManager.appEntryForPackage(macro.app)
        val r = MacroReplayer(app).run(
            label = macro.name.ifBlank { macro.id },
            steps = macro.steps,
            slots = m.slots,
            appId = appEntry?.first ?: macro.id,
            appCfg = appEntry?.second,
            risk = macro.risk,
            defaultTimeoutMs = macro.defaultTimeoutMs,
            progress = progress
        )
        return ExecOutcome(r.success, r.message, macro.app.ifBlank { null })
    }

}
