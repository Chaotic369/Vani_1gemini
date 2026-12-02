package com.example.voiceassistant.macro

object PatchValidator {
    fun validate(patch: ConfigPatch?): String? {
        patch ?: return "Patch is null"
        return when (patch) {
            is ConfigPatch.MacroPatch -> {
                val m = patch.macro
                when {
                    m.id.isBlank() -> "Macro id is blank"
                    m.triggers.isEmpty() -> "Macro must have at least one trigger"
                    m.steps.isEmpty() -> "Macro must have at least one step"
                    m.steps.any { it.action.isBlank() } -> "Every step must define an action"
                    else -> null
                }
            }
            is ConfigPatch.AppActionPatch -> {
                when {
                    patch.appId.isBlank() || patch.actionName.isBlank() -> "App id and action name are required"
                    patch.action.triggers.isEmpty() -> "Action must have at least one trigger"
                    patch.action.steps.isEmpty() -> "Action must have at least one step"
                    else -> null
                }
            }
        }
    }

    fun isValid(patch: ConfigPatch?): Boolean = validate(patch) == null
}
