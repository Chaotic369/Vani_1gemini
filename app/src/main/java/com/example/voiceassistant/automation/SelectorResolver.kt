package com.example.voiceassistant.automation

import android.view.accessibility.AccessibilityNodeInfo
import com.example.voiceassistant.App
import com.example.voiceassistant.bridge.OcrBridge
import com.example.voiceassistant.bridge.ScreenCapture
import com.example.voiceassistant.config.AppConfig
import com.example.voiceassistant.config.TargetSpec
import com.example.voiceassistant.service.AutomationAccessibilityService

data class ResolvedTarget(
    val node: AccessibilityNodeInfo? = null,
    val x: Float? = null,
    val y: Float? = null,
    val stageUsed: String,
    val label: String = ""
)

class SelectorResolver(private val service: AutomationAccessibilityService) {

    private val ocrBridge by lazy { OcrBridge() }
    private val screenCapture by lazy { ScreenCapture(service) }

    suspend fun resolve(
        spec: TargetSpec,
        appId: String? = null,
        appCfg: AppConfig? = null,
        stepName: String = ""
    ): ResolvedTarget {
        val app = App.instance
        val order = app.configManager.global.resolutionOrder
        val maxNodes = appCfg?.ai?.maxTreeNodes?.takeIf { it > 0 } ?: 200
        val nodes = NodeTreeDumper.snapshot(service, maxNodes)

        val cachedSpec = if (stepName.isNotBlank()) appCfg?.selectorCache?.get(stepName) else null
        if (cachedSpec != null) {
            resolveDeterministic(nodes, cachedSpec, order)?.let { return it.copy(stageUsed = "cache:${it.stageUsed}") }
        }

        resolveDeterministic(nodes, spec, order)?.let { return it }

        for (stage in order) {
            when (stage) {
                "ai" -> {
                    val pkg = service.currentPackage
                    val allowHeal = appCfg?.ai?.allowSelectorHealing != false
                    if (allowHeal && app.sensitiveScreenPolicy.canSendScreenToAi(pkg, isError = true)) {
                        val healer = SelfHealer(app.aiOrchestrator, app.configManager)
                        val healed = healer.heal(service, appId, stepName, spec)
                        if (healed.healed && healed.spec != null) {
                            resolveDeterministic(nodes, healed.spec, order)?.let {
                                return it.copy(stageUsed = "ai:${it.stageUsed}")
                            }
                            val xy = healed.spec.xy
                            if (xy?.x != null && xy.y != null) {
                                return ResolvedTarget(x = xy.x, y = xy.y, stageUsed = "ai:xy", label = stepName)
                            }
                        }
                    }
                }
                "ocr" -> {
                    val query = spec.text ?: spec.textContains ?: spec.desc ?: spec.descContains
                    if (!query.isNullOrBlank()) {
                        val bmp = screenCapture.capture()
                        if (bmp != null) {
                            val hit = runCatching { ocrBridge.findText(bmp, query) }.getOrNull()
                            bmp.recycle()
                            if (hit != null) {
                                return ResolvedTarget(
                                    x = hit.bounds.exactCenterX(),
                                    y = hit.bounds.exactCenterY(),
                                    stageUsed = "ocr",
                                    label = hit.text
                                )
                            }
                        }
                    }
                }
                "xy" -> {
                    val xy = spec.xy
                    if (xy != null) {
                        val dm = service.displayMetrics()
                        val px = xy.x ?: xy.xPct?.let { it * dm.widthPixels }
                        val py = xy.y ?: xy.yPct?.let { it * dm.heightPixels }
                        if (px != null && py != null) {
                            return ResolvedTarget(x = px, y = py, stageUsed = "xy", label = stepName)
                        }
                    }
                }
            }
        }
        return ResolvedTarget(stageUsed = "unresolved")
    }

    private fun resolveDeterministic(
        nodes: List<DumpNode>,
        spec: TargetSpec,
        order: List<String>
    ): ResolvedTarget? {
        for (stage in order) {
            val hit: DumpNode? = when (stage) {
                "idSuffix" -> {
                    val targetId = spec.idSuffix?.trim()?.lowercase()
                    if (targetId.isNullOrEmpty()) null
                    else nodes.firstOrNull { it.idSuffix?.lowercase() == targetId }
                }
                "text" -> {
                    val exact = spec.text?.trim()?.lowercase()
                    val partial = spec.textContains?.trim()?.lowercase()
                    when {
                        !exact.isNullOrEmpty() -> nodes.firstOrNull { it.text?.lowercase() == exact }
                            ?: nodes.firstOrNull { it.text?.lowercase()?.contains(exact) == true }
                        !partial.isNullOrEmpty() -> nodes.firstOrNull { it.text?.lowercase()?.contains(partial) == true }
                        else -> null
                    }
                }
                "desc" -> {
                    val exact = spec.desc?.trim()?.lowercase()
                    val partial = spec.descContains?.trim()?.lowercase()
                    when {
                        !exact.isNullOrEmpty() -> nodes.firstOrNull { it.desc?.lowercase() == exact }
                            ?: nodes.firstOrNull { it.desc?.lowercase()?.contains(exact) == true }
                        !partial.isNullOrEmpty() -> nodes.firstOrNull { it.desc?.lowercase()?.contains(partial) == true }
                        else -> null
                    }
                }
                "classIndex" -> {
                    val ci = spec.classIndex?.trim()
                    if (ci.isNullOrEmpty()) null
                    else matchClassIndex(nodes, ci)
                }
                "treePath" -> {
                    val tp = spec.treePath?.trim()
                    if (tp.isNullOrEmpty()) null
                    else nodes.firstOrNull { it.treePath.equals(tp, ignoreCase = true) }
                }
                else -> null
            }
            if (hit != null) {
                return ResolvedTarget(
                    node = hit.node,
                    x = hit.bounds.exactCenterX(),
                    y = hit.bounds.exactCenterY(),
                    stageUsed = stage,
                    label = hit.label
                )
            }
        }
        return null
    }

    private fun matchClassIndex(nodes: List<DumpNode>, spec: String): DumpNode? {
        val m = Regex("^(.+)\\[(\\d+)]$").matchEntire(spec) ?: return null
        val wantClass = m.groupValues[1].substringAfterLast('.')
        val wantIdx = m.groupValues[2].toIntOrNull() ?: return null
        val sameClass = nodes.filter { it.className.equals(wantClass, ignoreCase = true) }
        return sameClass.getOrNull(wantIdx)
    }
}
