package com.example.voiceassistant.automation

import com.example.voiceassistant.ai.AiJson
import com.example.voiceassistant.ai.AiMessage
import com.example.voiceassistant.ai.AiOrchestrator
import com.example.voiceassistant.ai.AiPool
import com.example.voiceassistant.ai.AiRequest
import com.example.voiceassistant.config.ConfigManager
import com.example.voiceassistant.config.TargetSpec
import com.example.voiceassistant.config.XySpec
import com.example.voiceassistant.service.AutomationAccessibilityService
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.floatOrNull

data class HealedSelectorResult(
    val healed: Boolean,
    val spec: TargetSpec? = null,
    val explanation: String = ""
)

class SelfHealer(
    private val aiOrchestrator: AiOrchestrator,
    private val configManager: ConfigManager,
    private val maxRetries: Int = 2
) {
    suspend fun heal(
        service: AutomationAccessibilityService,
        appId: String?,
        stepName: String,
        failedSpec: TargetSpec,
        attempt: Int = 1
    ): HealedSelectorResult {
        if (attempt > maxRetries) {
            return HealedSelectorResult(false, explanation = "Max self-heal retries exceeded")
        }
        val compactTree = NodeTreeDumper.format(NodeTreeDumper.snapshot(service, maxNodes = 60), maxItems = 45)
        val prompt = """
A UI automation step failed to locate its target node.
Step: $stepName
Failed selector: idSuffix=${failedSpec.idSuffix}, text=${failedSpec.text}, textContains=${failedSpec.textContains}, desc=${failedSpec.desc}, classIndex=${failedSpec.classIndex}
Current screen nodes (index|class|id|text|desc|flags):
$compactTree
Return ONLY valid JSON:
{"idSuffix": null, "text": null, "desc": null, "x": null, "y": null, "reason": "short"}
        """.trimIndent()

        val resp = try {
            aiOrchestrator.complete(
                pool = AiPool.COMPILER,
                request = AiRequest(
                    messages = listOf(AiMessage("user", prompt)),
                    system = "You repair broken Android UI selectors from screen hierarchies. Output JSON only.",
                    temperature = 0.1f,
                    maxTokens = 256,
                    jsonMode = true
                )
            )
        } catch (t: Throwable) {
            return HealedSelectorResult(false, explanation = t.message ?: "AI heal failed")
        }

        val obj = AiJson.extractObject(resp.text)
            ?: return HealedSelectorResult(false, explanation = "Unparseable AI selector response")
        val x = (obj["x"] as? JsonPrimitive)?.floatOrNull
        val y = (obj["y"] as? JsonPrimitive)?.floatOrNull
        val newSpec = TargetSpec(
            idSuffix = AiJson.str(obj, "idSuffix"),
            text = AiJson.str(obj, "text"),
            desc = AiJson.str(obj, "desc"),
            xy = if (x != null && y != null) XySpec(x = x, y = y) else null
        )
        val reason = AiJson.str(obj, "reason") ?: "AI suggested selector"
        if (!appId.isNullOrBlank() && stepName.isNotBlank()) {
            configManager.updateSelectorCache(appId, stepName, newSpec)
        }
        return HealedSelectorResult(true, spec = newSpec, explanation = reason)
    }
}
