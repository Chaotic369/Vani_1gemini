package com.example.voiceassistant.router

import android.view.accessibility.AccessibilityNodeInfo
import com.example.voiceassistant.App
import com.example.voiceassistant.ai.AiJson
import com.example.voiceassistant.ai.AiMessage
import com.example.voiceassistant.ai.AiPool
import com.example.voiceassistant.ai.AiRequest
import com.example.voiceassistant.automation.DumpNode
import com.example.voiceassistant.automation.NodeTreeDumper
import com.example.voiceassistant.automation.StepOutcome
import com.example.voiceassistant.config.AppConfig
import com.example.voiceassistant.device.AppLauncher
import com.example.voiceassistant.service.AutomationAccessibilityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * Tier 5: observe -> think -> act -> verify loop for unseen multi-step tasks. Screen content is
 * only sent to AI when [com.example.voiceassistant.security.SensitiveScreenPolicy] allows it.
 */
class AgentLoop(private val app: App) {

    private data class Act(
        val thought: String,
        val done: Boolean,
        val result: String,
        val type: String,
        val index: Int?,
        val text: String,
        val direction: String,
        val appName: String,
        val risk: String
    )

    suspend fun run(goal: String, progress: ((String) -> Unit)?): ExecOutcome {
        val svc = AutomationAccessibilityService.instance
            ?: return ExecOutcome(false, "Accessibility service isn't connected. Enable it in Setup.")
        val cfg = app.configManager.global
        val history = ArrayList<String>()
        var stalls = 0

        for (step in 1..cfg.router.agentMaxSteps) {
            val pkg = svc.currentPackage
            if (!app.sensitiveScreenPolicy.canSendScreenToAi(pkg, isError = true)) {
                return ExecOutcome(
                    false,
                    "I can't look at ${pkg ?: "this screen"} — screen content there is never sent to AI. Please do this part yourself."
                )
            }
            val appCfg = app.configManager.appEntryForPackage(pkg)?.second
            val maxNodes = appCfg?.ai?.maxTreeNodes?.takeIf { it > 0 } ?: 200
            val snap = NodeTreeDumper.snapshot(svc, maxNodes)
            val before = NodeTreeDumper.signature(svc)

            val prompt = buildString {
                append("GOAL: ").append(goal).append('\n')
                append("FOREGROUND: ").append(pkg ?: "unknown").append('\n')
                if (history.isNotEmpty()) append("HISTORY:\n").append(history.takeLast(8).joinToString("\n")).append('\n')
                append("NODES (index|class|id|text|desc|flags):\n").append(NodeTreeDumper.format(snap))
            }

            val resp = try {
                withTimeoutOrNull(cfg.router.agentStepTimeoutMs) {
                    app.aiOrchestrator.complete(
                        pool = AiPool.CHAT,
                        request = AiRequest(listOf(AiMessage("user", prompt)), SYSTEM, 0.1f, 600, true),
                        validate = { parse(it) != null }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                null
            } ?: return ExecOutcome(false, "The AI didn't answer in time, so I stopped.")

            val act = parse(resp.text) ?: return ExecOutcome(false, "The AI returned an unusable plan.")
            progress?.invoke("Step $step: ${act.thought.ifBlank { act.type }}")
            history += "$step. ${act.thought.ifBlank { act.type }} [${act.type}${act.index?.let { " #$it" } ?: ""}]"

            if (act.done) return ExecOutcome(true, act.result.ifBlank { "Done" }, pkg)

            when (val outcome = execute(svc, act, snap, appCfg)) {
                is StepOutcome.Ok -> Unit
                is StepOutcome.Failed -> { history += "   failed: ${outcome.reason}"; stalls++ }
                is StepOutcome.Halted -> return ExecOutcome(false, outcome.reason, pkg)
                is StepOutcome.Declined -> return ExecOutcome(false, "Cancelled", pkg)
            }

            // Verify the UI actually changed.
            var waited = 0
            delay(300)
            while (waited < 1500 && NodeTreeDumper.signature(svc) == before) {
                delay(150); waited += 150
            }
            if (NodeTreeDumper.signature(svc) == before) {
                stalls++
                history += "   (screen did not change)"
            } else {
                stalls = 0
            }
            if (stalls >= 3) return ExecOutcome(false, "I got stuck — the screen stopped responding to my actions.", pkg)
        }
        return ExecOutcome(false, "I ran out of steps before finishing: $goal")
    }

    private suspend fun execute(
        svc: AutomationAccessibilityService,
        a: Act,
        snap: List<DumpNode>,
        appCfg: AppConfig?
    ): StepOutcome {
        val guard = app.safetyGuard
        return when (a.type) {
            "click" -> {
                val n = snap.getOrNull(a.index ?: -1) ?: return StepOutcome.Failed("No node #${a.index}")
                val risk = a.risk.takeIf { it != "none" && it.isNotBlank() } ?: guard.riskFromText(n.label)
                if (risk != null && guard.requiresConfirmation(risk, appCfg)) {
                    if (!app.confirmationManager.confirm("Tap \"${n.label}\"?", risk)) return StepOutcome.Declined("declined")
                }
                svc.dispatcher.clickDump(n)
            }
            "type" -> {
                val n = snap.getOrNull(a.index ?: -1) ?: return StepOutcome.Failed("No node #${a.index}")
                svc.dispatcher.typeInto(n.node, a.text)
            }
            "scroll" -> if (svc.gestures.scroll(a.direction.ifBlank { "down" })) StepOutcome.Ok() else StepOutcome.Failed("Scroll failed")
            "back" -> if (svc.performGlobal("BACK")) StepOutcome.Ok() else StepOutcome.Failed("Back failed")
            "home" -> if (svc.performGlobal("HOME")) StepOutcome.Ok() else StepOutcome.Failed("Home failed")
            "launch" -> {
                val r = AppLauncher(svc).open(a.appName)
                if (r.ok) StepOutcome.Ok() else StepOutcome.Failed("Couldn't open \"${a.appName}\"")
            }
            "wait" -> { delay(800); StepOutcome.Ok() }
            else -> StepOutcome.Failed("Unknown action \"${a.type}\"")
        }
    }

    private fun parse(text: String): Act? {
        val o: JsonObject = AiJson.extractObject(text) ?: return null
        val action = o["action"] as? JsonObject
        val done = (o["done"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
        if (!done && action == null) return null
        fun s(k: String) = action?.let { AiJson.str(it, k) }.orEmpty()
        val type = s("type")
        if (!done && type !in TYPES) return null
        return Act(
            thought = AiJson.str(o, "thought").orEmpty(),
            done = done,
            result = AiJson.str(o, "result").orEmpty(),
            type = type,
            index = (action?.get("index") as? JsonPrimitive)?.intOrNull,
            text = s("text"),
            direction = s("direction"),
            appName = s("app"),
            risk = s("risk").ifBlank { "none" }
        )
    }

    @Suppress("unused")
    private fun unused(n: AccessibilityNodeInfo) = n

    companion object {
        private val TYPES = setOf("click", "type", "scroll", "back", "home", "launch", "wait")
        private val SYSTEM = """
You control an Android phone to achieve a goal, one UI action per turn.
Input: the foreground package and a numbered list of on-screen nodes: index|class|id|text|desc|flags (c=clickable, e=editable, s=scrollable).
Reply with ONE JSON object only:
{"thought":"short reason","done":false,"result":"","action":{"type":"click|type|scroll|back|home|launch|wait","index":0,"text":"","direction":"down","app":"","risk":"none|call|send|pay|delete"}}
Rules: set done=true with a short result when the goal is achieved or impossible. Mark risk as send, pay, call or delete for any action that sends, pays, calls or deletes. Never type PINs, passwords or OTPs; if the screen asks for one, set done=true and tell the user to enter it themselves. Use node indices exactly as listed.
        """.trimIndent()
    }
}
