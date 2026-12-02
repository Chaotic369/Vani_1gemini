package com.example.voiceassistant.macro

import android.content.Intent
import android.net.Uri
import com.example.voiceassistant.App
import com.example.voiceassistant.automation.ResolvedTarget
import com.example.voiceassistant.automation.StepOutcome
import com.example.voiceassistant.automation.WaitConditions
import com.example.voiceassistant.config.ActionStep
import com.example.voiceassistant.config.AppConfig
import com.example.voiceassistant.config.TargetSpec
import com.example.voiceassistant.device.AppLauncher
import com.example.voiceassistant.device.MediaController
import com.example.voiceassistant.device.SystemActions
import com.example.voiceassistant.service.AutomationAccessibilityService
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull

data class ReplayResult(
    val success: Boolean,
    val message: String
)

class MacroReplayer(private val app: App) {

    private val launcher by lazy { AppLauncher(app) }
    private val systemActions by lazy { SystemActions(app) }
    private val mediaController by lazy { MediaController(app) }

    suspend fun run(
        label: String,
        steps: List<ActionStep>,
        slots: Map<String, String> = emptyMap(),
        appId: String? = null,
        appCfg: AppConfig? = null,
        risk: String? = null,
        defaultTimeoutMs: Long = 3000L,
        progress: ((String) -> Unit)? = null
    ): ReplayResult {
        if (steps.isEmpty()) return ReplayResult(false, "No steps defined for $label")

        if (risk != null && app.safetyGuard.requiresConfirmation(risk, appCfg)) {
            val ok = app.confirmationManager.confirm("Proceed with \"$label\"?", risk)
            if (!ok) return ReplayResult(false, "Cancelled")
        }

        val lastRead = StringBuilder()

        for (rawStep in steps) {
            val stepName = rawStep.name.ifBlank { "${rawStep.action}_${rawStep.step}" }
            progress?.invoke("Step ${rawStep.step}: $stepName")

            val svc = AutomationAccessibilityService.instance
            val blockedMsg = svc?.let { app.safetyGuard.isBlockedScreen(it.activeRoot(), appCfg) }
            if (blockedMsg != null) {
                return ReplayResult(false, blockedMsg)
            }

            val value = rawStep.value?.let { SlotFiller.fill(it, slots) }
            val prompt = rawStep.prompt?.let { SlotFiller.fill(it, slots) }
            val targetSpec = SlotFiller.fillTarget(rawStep.target, slots)
            val startWinAt = svc?.lastWindowChangeAt ?: 0L
            val timeout = rawStep.timeoutMs ?: defaultTimeoutMs

            val outcome: StepOutcome = when (rawStep.action.lowercase()) {
                "launch" -> {
                    val pkg = targetSpec?.packageName ?: value ?: appCfg?.packageName.orEmpty()
                    if (pkg.isBlank()) {
                        StepOutcome.Failed("Missing package name")
                    } else if (launcher.launchPackage(pkg) || launcher.open(pkg).ok) {
                        StepOutcome.Ok("Launched $pkg")
                    } else {
                        StepOutcome.Failed("Couldn't launch $pkg")
                    }
                }
                "launch_intent" -> {
                    val actionOrUri = value.orEmpty()
                    if (launchIntent(actionOrUri)) StepOutcome.Ok("Opened $actionOrUri")
                    else StepOutcome.Failed("Couldn't open intent $actionOrUri")
                }
                "global" -> {
                    val s = svc ?: return ReplayResult(false, "Accessibility service isn't connected.")
                    val gName = value.orEmpty()
                    if (s.performGlobal(gName)) StepOutcome.Ok(gName) else StepOutcome.Failed("Global action $gName failed")
                }
                "system" -> {
                    val sName = value.orEmpty()
                    if (systemActions.run(sName)) StepOutcome.Ok(sName) else StepOutcome.Failed("System action $sName failed")
                }
                "media_key" -> {
                    val mName = value.orEmpty()
                    if (mediaController.run(mName)) StepOutcome.Ok(mName) else StepOutcome.Failed("Media key $mName failed")
                }
                "confirm" -> {
                    val msg = prompt ?: "Confirm $stepName?"
                    val approved = app.confirmationManager.confirm(msg, risk ?: "confirm")
                    if (approved) StepOutcome.Ok("approved") else StepOutcome.Declined("Cancelled")
                }
                "halt_for_user" -> {
                    val msg = prompt ?: value ?: "Please complete this sensitive step yourself."
                    StepOutcome.Halted(msg)
                }
                "click" -> {
                    val s = svc ?: return ReplayResult(false, "Accessibility service isn't connected.")
                    val spec = targetSpec ?: TargetSpec(text = value)
                    val resolved = s.resolver.resolve(spec, appId, appCfg, stepName)
                    if (resolved.stageUsed == "unresolved") {
                        StepOutcome.Failed("Couldn't find target for $stepName")
                    } else {
                        s.dispatcher.clickTarget(resolved)
                    }
                }
                "double_tap" -> {
                    val s = svc ?: return ReplayResult(false, "Accessibility service isn't connected.")
                    val spec = targetSpec ?: TargetSpec(text = value)
                    val resolved = s.resolver.resolve(spec, appId, appCfg, stepName)
                    if (resolved.stageUsed == "unresolved") {
                        StepOutcome.Failed("Couldn't find target for $stepName")
                    } else {
                        s.dispatcher.doubleTapTarget(resolved)
                    }
                }
                "type_text" -> {
                    val s = svc ?: return ReplayResult(false, "Accessibility service isn't connected.")
                    val resolved = targetSpec?.let { s.resolver.resolve(it, appId, appCfg, stepName) }
                    s.dispatcher.typeInto(resolved?.node, value.orEmpty())
                }
                "ime_enter" -> {
                    val s = svc ?: return ReplayResult(false, "Accessibility service isn't connected.")
                    val resolved = targetSpec?.let { s.resolver.resolve(it, appId, appCfg, stepName) }
                    s.dispatcher.imeEnter(resolved?.node)
                }
                "key_action" -> {
                    val s = svc ?: return ReplayResult(false, "Accessibility service isn't connected.")
                    s.dispatcher.sendKeyAction(value ?: "ENTER")
                }
                "swipe" -> {
                    val s = svc ?: return ReplayResult(false, "Accessibility service isn't connected.")
                    val xy = targetSpec?.xy
                    val toXPct = (rawStep.options["toXPct"] as? JsonPrimitive)?.floatOrNull
                    val toYPct = (rawStep.options["toYPct"] as? JsonPrimitive)?.floatOrNull
                    val ok = if (xy?.xPct != null && xy.yPct != null && toXPct != null && toYPct != null) {
                        s.gestures.swipePct(xy.xPct, xy.yPct, toXPct, toYPct)
                    } else {
                        val dir = (rawStep.options["direction"] as? JsonPrimitive)?.contentOrNull
                            ?: value
                            ?: "down"
                        s.gestures.scroll(dir)
                    }
                    if (ok) StepOutcome.Ok("swiped") else StepOutcome.Failed("Swipe failed")
                }
                "scroll", "scroll_down", "scroll_up" -> {
                    val s = svc ?: return ReplayResult(false, "Accessibility service isn't connected.")
                    val dir = when {
                        rawStep.action.endsWith("up", ignoreCase = true) -> "up"
                        rawStep.action.endsWith("down", ignoreCase = true) -> "down"
                        else -> value ?: "down"
                    }
                    if (s.gestures.scroll(dir)) StepOutcome.Ok("scrolled $dir") else StepOutcome.Failed("Scroll failed")
                }
                "read_text" -> {
                    val s = svc ?: return ReplayResult(false, "Accessibility service isn't connected.")
                    val resolved = targetSpec?.let { s.resolver.resolve(it, appId, appCfg, stepName) }
                        ?: ResolvedTarget(stageUsed = "screen")
                    val res = s.dispatcher.readText(resolved)
                    if (res is StepOutcome.Ok && res.detail.isNotBlank()) {
                        if (lastRead.isNotEmpty()) lastRead.append('\n')
                        lastRead.append(res.detail)
                    }
                    res
                }
                "wait" -> {
                    val ms = value?.toLongOrNull() ?: rawStep.timeoutMs ?: 600L
                    delay(ms.coerceIn(100L, 10_000L))
                    StepOutcome.Ok("waited")
                }
                else -> StepOutcome.Failed("Unsupported step action \"${rawStep.action}\"")
            }

            when (outcome) {
                is StepOutcome.Ok -> {
                    if (svc != null && rawStep.waitFor != null) {
                        WaitConditions.await(svc, rawStep.waitFor, timeout, startWinAt)
                    } else {
                        delay(150L)
                    }
                }
                is StepOutcome.Halted -> return ReplayResult(false, outcome.reason)
                is StepOutcome.Declined -> return ReplayResult(false, outcome.reason)
                is StepOutcome.Failed -> {
                    if (!rawStep.optional) {
                        return ReplayResult(false, "Step \"$stepName\" failed: ${outcome.reason}")
                    }
                }
            }
        }

        val summary = if (lastRead.isNotEmpty()) lastRead.toString() else "Done: $label"
        return ReplayResult(true, summary)
    }

    private fun launchIntent(actionOrUri: String): Boolean {
        if (actionOrUri.isBlank()) return false
        return try {
            val intent = if (actionOrUri.contains("://")) {
                Intent(Intent.ACTION_VIEW, Uri.parse(actionOrUri))
            } else {
                Intent(actionOrUri)
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
