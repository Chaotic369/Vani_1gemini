package com.example.voiceassistant.router

import android.os.SystemClock
import android.util.Log
import com.example.voiceassistant.App
import com.example.voiceassistant.data.ActionLogEntity
import com.example.voiceassistant.macro.CompileResult
import com.example.voiceassistant.macro.ConfigCompiler
import com.example.voiceassistant.macro.ConfigPatch
import com.example.voiceassistant.macro.MacroRecorder
import com.example.voiceassistant.macro.PatchSummary
import com.example.voiceassistant.macro.SaveResult
import com.example.voiceassistant.service.AutomationAccessibilityService
import com.example.voiceassistant.text.TextNormalizer
import kotlinx.coroutines.CancellationException

enum class InputSource { VOICE, CHAT, OVERLAY }

/** Outcome of routing one utterance / chat command through the five tiers. */
data class RouteResult(
    val handled: Boolean,
    val tier: Int,
    val route: String,
    val success: Boolean,
    val message: String = "",
    val latencyMs: Long = 0,
    val target: String? = null,
    val chatReply: String? = null,
    val patch: ConfigPatch? = null,
    val followUp: String? = null
)

/** Yes / no recognition for voice or chat confirmations. */
object Affirm {
    private val yes = setOf(
        "yes", "yeah", "yep", "yup", "haan", "han", "ha", "haa", "ok", "okay", "confirm", "approve",
        "approved", "sure", "kar do", "kardo", "karo", "theek hai", "thik hai", "go ahead", "do it",
        "हाँ", "हां", "जी", "ठीक है", "कर दो", "करो"
    )
    private val no = setOf(
        "no", "nope", "nahi", "nahin", "na", "cancel", "stop", "deny", "reject", "dont", "mat karo",
        "rehne do", "नहीं", "मत करो", "रहने दो"
    )

    fun parse(text: String): Boolean? {
        val t = TextNormalizer.clean(text)
        return when {
            t in yes -> true
            t in no -> false
            else -> null
        }
    }
}

/** Picks an option from a spoken/typed answer to "which one?" prompts. */
object ChoiceParser {
    private val ordinals = mapOf(
        "1" to 0, "one" to 0, "first" to 0, "ek" to 0, "pehla" to 0, "pahla" to 0,
        "2" to 1, "two" to 1, "second" to 1, "do" to 1, "doosra" to 1, "dusra" to 1,
        "3" to 2, "three" to 2, "third" to 2, "teen" to 2, "teesra" to 2,
        "4" to 3, "four" to 3, "fourth" to 3, "char" to 3, "chautha" to 3,
        "5" to 4, "five" to 4, "fifth" to 4, "paanch" to 4
    )

    fun parse(text: String, options: List<String>): Int? {
        val t = TextNormalizer.clean(text)
        if (t.isEmpty()) return null
        ordinals[t]?.let { if (it < options.size) return it }
        val tokens = t.split(' ')
        if (tokens.size <= 3) {
            tokens.firstNotNullOfOrNull { ordinals[it] }?.let { if (it < options.size) return it }
        }
        if (t.length >= 3) {
            val hits = options.withIndex().filter { TextNormalizer.clean(it.value).contains(t) }
            if (hits.size == 1) return hits[0].index
        }
        return null
    }

}

/**
 * Evaluates every normalised utterance in strict priority order:
 * 1 commands -> 2 per-app actions -> 3 macros -> 4 AI intent parser -> 5 AI agent loop.
 */
class ExecutionRouter(private val app: App) {

    private val commands by lazy { CommandsEngine(app) }
    private val appActions by lazy { AppActionMatcher(app) }
    private val macros by lazy { MacroEngine(app) }
    private val intents by lazy { AiIntentParser(app) }
    private val agent by lazy { AgentLoop(app) }
    private val compiler by lazy { ConfigCompiler(app.aiOrchestrator, app.configManager) }
    private val recorder by lazy { MacroRecorder() }

    @Volatile private var followUp: Followup? = null
    @Volatile private var pendingPatch: ConfigPatch? = null

    suspend fun handle(
        text: String,
        source: InputSource,
        onProgress: ((String) -> Unit)? = null
    ): RouteResult {
        val t0 = SystemClock.elapsedRealtime()
        val raw = try {
            route(text, onProgress)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Routing failed for \"$text\"", t)
            RouteResult(true, 0, "error", false, "Something went wrong: ${t.message ?: t.javaClass.simpleName}")
        }
        val result = raw.copy(latencyMs = SystemClock.elapsedRealtime() - t0)
        logAction(text, source, result)
        return result
    }

    suspend fun savePatch(patch: ConfigPatch): SaveResult {
        val r = compiler.save(patch)
        if (r.ok && pendingPatch == patch) pendingPatch = null
        return r
    }

    fun dismissPatch(patch: ConfigPatch) {
        if (pendingPatch == patch) pendingPatch = null
    }

    fun dryRun(patch: ConfigPatch): List<String> = compiler.dryRun(patch).lines

    // ------------------------------------------------------------------------------------

    private suspend fun route(text: String, progress: ((String) -> Unit)?): RouteResult {
        val input = text.trim()
        if (input.isEmpty()) return RouteResult(false, 0, "empty", false, "Nothing to do")
        val cm = app.confirmationManager

        // 0a. Answers to a pending approval prompt (voice or chat).
        cm.pending.value?.let { req ->
            when (Affirm.parse(input)) {
                true -> {
                    cm.resolve(req.id, true)
                    return RouteResult(true, 0, "confirmation", true, "Approved")
                }
                false -> {
                    cm.resolve(req.id, false)
                    return RouteResult(true, 0, "confirmation", true, "Cancelled")
                }
                null -> Unit
            }
        }

        // 0b. Answer to "which one?".
        followUp?.let { f ->
            val idx = ChoiceParser.parse(input, f.options)
            if (idx != null) {
                followUp = null
                return finish(1, "followup", f.resolve(idx))
            }
            if (Affirm.parse(input) == false) {
                followUp = null
                return RouteResult(true, 0, "followup", true, "Cancelled")
            }
        }

        val clean = TextNormalizer.clean(input)

        // 0c. Explicit save / discard of a compiled macro or config patch.
        pendingPatch?.let { p ->
            if (clean in SAVE_WORDS) {
                val r = savePatch(p)
                return RouteResult(true, 3, "compiler:save", r.ok, r.message)
            }
            if (clean in DISCARD_WORDS || Affirm.parse(input) == false) {
                pendingPatch = null
                return RouteResult(true, 3, "compiler:discard", true, "Discarded")
            }
        }

        // 0d. Teaching: record a demonstration or describe a macro.
        if (clean in START_REC) {
            return if (recorder.start()) {
                RouteResult(true, 3, "macro:record", true, "Recording. Do the task on screen, then say \"stop recording\".")
            } else {
                RouteResult(true, 3, "macro:record", false, "Accessibility service isn't connected. Enable it in Setup.")
            }
        }
        if (clean in STOP_REC && recorder.isRecording) {
            val session = recorder.stop()
            return compiled(compiler.compileFromDemo(session, null))
        }
        TEACH.matchEntire(input)?.let { m ->
            val fgPkg = AutomationAccessibilityService.instance?.currentPackage
            return compiled(compiler.compileFromDescription(m.groupValues[1].trim(), fgPkg))
        }

        // 1..5. Tiers.
        val n = TextNormalizer.normalize(input)
        val fg = AutomationAccessibilityService.instance?.currentPackage
        for (tier in app.configManager.global.router.tiers) {
            when (tier) {
                "commands" -> commands.match(n)?.let { m ->
                    return finish(1, "commands:${m.rule.id}", commands.execute(m))
                }
                "app_actions" -> appActions.match(input, n, fg)?.let { m ->
                    return finish(2, "app:${m.appId}.${m.actionName}", appActions.execute(m, progress))
                }
                "macros" -> macros.match(input, n)?.let { m ->
                    return finish(3, "macro:${m.macro.id}", macros.execute(m, progress))
                }
                "ai_intent" -> tierIntent(input, fg, progress)?.let { return it }
                "ai_agent" -> return tierAgent(input, progress)
            }
        }
        return RouteResult(false, 0, "none", false, "I didn't understand that.")
    }

    private suspend fun tierIntent(input: String, fg: String?, progress: ((String) -> Unit)?): RouteResult? {
        val intent = intents.parse(input, fg) ?: return null
        val cfg = app.configManager
        return when (intent.kind) {
            "command" -> {
                val rule = cfg.commands.commands.firstOrNull { it.id == intent.id } ?: return null
                finish(4, "ai:command:${rule.id}", commands.executeRule(rule, intent.args))
            }
            "app_action" -> {
                val appId = intent.app ?: return null
                val appCfg = cfg.apps[appId] ?: return null
                val name = intent.action ?: return null
                val action = appCfg.actions[name] ?: return null
                finish(4, "ai:app:$appId.$name", appActions.executeAction(appId, appCfg, name, action, intent.slots, progress))
            }
            "macro" -> {
                val m = cfg.macros[intent.id] ?: return null
                finish(4, "ai:macro:${m.id}", macros.execute(MacroMatch(m, intent.slots), progress))
            }
            "agent" -> tierAgent(intent.goal ?: input, progress)
            "chat" -> RouteResult(
                handled = true, tier = 4, route = "ai:chat", success = true,
                message = intent.reply.orEmpty(), chatReply = intent.reply
            )
            else -> null
        }
    }

    private suspend fun tierAgent(goal: String, progress: ((String) -> Unit)?): RouteResult =
        finish(5, "agent", agent.run(goal, progress))

    private fun finish(tier: Int, route: String, o: ExecOutcome): RouteResult {
        followUp = o.followUp
        return RouteResult(
            handled = true, tier = tier, route = route, success = o.success,
            message = o.message, target = o.target, followUp = o.followUp?.prompt
        )
    }

    private fun compiled(r: CompileResult): RouteResult = when (r) {
        is CompileResult.Patch -> {
            pendingPatch = r.patch
            RouteResult(
                handled = true, tier = 3, route = "compiler:preview", success = true,
                message = PatchSummary.describe(r.patch) + "\n\nSay \"save\" to keep it, or \"cancel\".",
                patch = r.patch
            )
        }
        is CompileResult.Question -> RouteResult(true, 3, "compiler:question", true, r.text)
        is CompileResult.Failure -> RouteResult(true, 3, "compiler:error", false, r.message)
    }

    private suspend fun logAction(text: String, source: InputSource, r: RouteResult) {
        if (!app.configManager.global.safety.logEveryAction) return
        runCatching {
            app.database.actionLogDao().insert(
                ActionLogEntity(
                    timestamp = System.currentTimeMillis(),
                    source = source.name,
                    utterance = text.take(500),
                    tier = r.tier,
                    route = r.route,
                    success = r.success,
                    latencyMs = r.latencyMs,
                    detail = r.message.take(500)
                )
            )
        }
    }

    companion object {
        private const val TAG = "ExecutionRouter"
        private val SAVE_WORDS = setOf("save", "save it", "save macro", "save kar do", "save karo", "सेव", "सेव करो")
        private val DISCARD_WORDS = setOf("discard", "cancel", "dismiss", "never mind", "rehne do")
        private val START_REC = setOf("record macro", "start recording", "record a macro", "macro record karo")
        private val STOP_REC = setOf("stop recording", "end recording", "recording band karo", "done recording")
        private val TEACH = Regex(
            "^(?:teach|learn|create macro|add macro|make macro|macro banao)\\b[:,]?\\s*(.+)$",
            RegexOption.IGNORE_CASE
        )
    }
}
