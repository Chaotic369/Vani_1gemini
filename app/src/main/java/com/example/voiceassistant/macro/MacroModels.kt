package com.example.voiceassistant.macro

import com.example.voiceassistant.config.ActionStep
import com.example.voiceassistant.config.AppAction
import com.example.voiceassistant.config.TargetSpec
import kotlinx.serialization.Serializable

@Serializable
data class Macro(
    val version: Int = 1,
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val app: String = "",
    val risk: String? = null,
    val triggers: List<String> = emptyList(),
    val slots: List<String> = emptyList(),
    val defaultTimeoutMs: Long = 3000L,
    val steps: List<ActionStep> = emptyList()
)

sealed class ConfigPatch {
    data class MacroPatch(val macro: Macro) : ConfigPatch()
    data class AppActionPatch(
        val appId: String,
        val actionName: String,
        val action: AppAction
    ) : ConfigPatch()
}

sealed class CompileResult {
    data class Patch(val patch: ConfigPatch) : CompileResult()
    data class Question(val text: String) : CompileResult()
    data class Failure(val message: String) : CompileResult()
}

data class SaveResult(
    val ok: Boolean,
    val message: String
)

data class DryRunResult(
    val lines: List<String>
)

object PatchSummary {
    fun describe(patch: ConfigPatch): String = when (patch) {
        is ConfigPatch.MacroPatch -> {
            val m = patch.macro
            buildString {
                append("Macro: ").append(m.name.ifBlank { m.id }).append('\n')
                append("Triggers: ").append(m.triggers.joinToString(", ")).append('\n')
                append("Steps (").append(m.steps.size).append("): ")
                append(m.steps.joinToString(" → ") { it.name.ifBlank { it.action } })
            }
        }
        is ConfigPatch.AppActionPatch -> {
            val a = patch.action
            buildString {
                append("App Action: ").append(patch.appId).append('.').append(patch.actionName).append('\n')
                append("Triggers: ").append(a.triggers.joinToString(", ")).append('\n')
                append("Steps (").append(a.steps.size).append("): ")
                append(a.steps.joinToString(" → ") { it.name.ifBlank { it.action } })
            }
        }
    }
}

object SlotFiller {
    fun fill(raw: String, slots: Map<String, String>): String {
        if (slots.isEmpty() || !raw.contains('{')) return raw
        var out = raw
        for ((k, v) in slots) {
            out = out.replace("{$k}", v)
        }
        return out
    }

    fun fillTarget(t: TargetSpec?, slots: Map<String, String>): TargetSpec? {
        t ?: return null
        if (slots.isEmpty()) return t
        return t.copy(
            packageName = t.packageName?.let { fill(it, slots) },
            idSuffix = t.idSuffix?.let { fill(it, slots) },
            text = t.text?.let { fill(it, slots) },
            textContains = t.textContains?.let { fill(it, slots) },
            desc = t.desc?.let { fill(it, slots) },
            descContains = t.descContains?.let { fill(it, slots) },
            classIndex = t.classIndex?.let { fill(it, slots) },
            treePath = t.treePath?.let { fill(it, slots) }
        )
    }
}
