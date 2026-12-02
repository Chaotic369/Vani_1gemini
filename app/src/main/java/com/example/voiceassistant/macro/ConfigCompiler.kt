package com.example.voiceassistant.macro

import com.example.voiceassistant.ai.AiJson
import com.example.voiceassistant.ai.AiMessage
import com.example.voiceassistant.ai.AiOrchestrator
import com.example.voiceassistant.ai.AiPool
import com.example.voiceassistant.ai.AiRequest
import com.example.voiceassistant.config.ConfigManager
import kotlinx.serialization.json.decodeFromJsonElement

class ConfigCompiler(
    private val aiOrchestrator: AiOrchestrator,
    private val configManager: ConfigManager
) {

    suspend fun compileFromDemo(session: RecordedSession, hint: String?): CompileResult {
        if (session.events.isEmpty()) {
            return CompileResult.Failure("No UI interactions were recorded.")
        }
        val transcript = session.events.take(40).mapIndexed { i, ev ->
            "${i + 1}. pkg=${ev.pkg.orEmpty()} type=${ev.type} text=${ev.text.take(60)}"
        }.joinToString("\n")
        val desc = buildString {
            append("Turn this recorded Android screen demonstration into a reusable macro JSON.\n")
            if (!hint.isNullOrBlank()) append("User hint: ").append(hint).append('\n')
            append("Packages touched: ").append(session.packages.joinToString(", ")).append('\n')
            append("Events:\n").append(transcript)
        }
        return compilePrompt(desc)
    }

    suspend fun compileFromDescription(description: String, foregroundPkg: String?): CompileResult {
        if (description.isBlank()) {
            return CompileResult.Question("Tell me what the macro should do.")
        }
        val prompt = buildString {
            append("Convert this user instruction into a deterministic Android automation macro JSON with 3 to 5 Hindi/English/Hinglish trigger phrases.\n")
            if (!foregroundPkg.isNullOrBlank()) append("Current foreground package: ").append(foregroundPkg).append('\n')
            append("Instruction: \"").append(description).append('"')
        }
        return compilePrompt(prompt)
    }

    suspend fun save(patch: ConfigPatch): SaveResult {
        val err = PatchValidator.validate(patch)
        if (err != null) return SaveResult(false, "Validation failed: $err")
        return when (patch) {
            is ConfigPatch.MacroPatch -> {
                val ok = configManager.saveMacro(patch.macro)
                if (ok) SaveResult(true, "Saved macro \"${patch.macro.name.ifBlank { patch.macro.id }}\" with backup.")
                else SaveResult(false, "Failed to save macro to storage.")
            }
            is ConfigPatch.AppActionPatch -> {
                val existing = configManager.apps[patch.appId]
                    ?: return SaveResult(false, "Unknown app config: ${patch.appId}")
                val updated = existing.copy(
                    version = existing.version + 1,
                    actions = existing.actions + (patch.actionName to patch.action)
                )
                val ok = configManager.saveAppConfig(patch.appId, updated)
                if (ok) SaveResult(true, "Saved action \"${patch.appId}.${patch.actionName}\" with backup.")
                else SaveResult(false, "Failed to save app action.")
            }
        }
    }

    fun dryRun(patch: ConfigPatch): DryRunResult {
        val lines = ArrayList<String>()
        when (patch) {
            is ConfigPatch.MacroPatch -> {
                val m = patch.macro
                lines += "Macro: ${m.name} (${m.id})"
                lines += "Triggers: ${m.triggers.joinToString(", ")}"
                m.steps.forEach { s ->
                    val tgt = s.target?.let { it.text ?: it.textContains ?: it.desc ?: it.idSuffix ?: it.packageName }
                    lines += "${s.step}. [${s.action}] ${s.name}" +
                        (tgt?.let { " -> $it" } ?: "") +
                        (s.value?.let { " (\"$it\")" } ?: "")
                }
            }
            is ConfigPatch.AppActionPatch -> {
                lines += "App Action: ${patch.appId}.${patch.actionName}"
                lines += "Triggers: ${patch.action.triggers.joinToString(", ")}"
                patch.action.steps.forEach { s ->
                    lines += "${s.step}. [${s.action}] ${s.name}"
                }
            }
        }
        return DryRunResult(lines)
    }

    private suspend fun compilePrompt(userPrompt: String): CompileResult {
        val resp = try {
            aiOrchestrator.complete(
                pool = AiPool.COMPILER,
                request = AiRequest(
                    messages = listOf(AiMessage("user", userPrompt)),
                    system = SYSTEM_PROMPT,
                    temperature = 0.1f,
                    maxTokens = 800,
                    jsonMode = true
                )
            )
        } catch (t: Throwable) {
            return CompileResult.Failure("Compiler AI error: ${t.message ?: t.javaClass.simpleName}")
        }

        val obj = AiJson.extractObject(resp.text)
            ?: return CompileResult.Failure("Compiler returned invalid JSON.")

        val question = AiJson.str(obj, "question")
        if (!question.isNullOrBlank()) return CompileResult.Question(question)

        val macro = runCatching { configManager.json.decodeFromJsonElement<Macro>(obj) }.getOrNull()
            ?: return CompileResult.Failure("Could not decode macro schema from AI response.")

        val patch = ConfigPatch.MacroPatch(macro)
        val validationError = PatchValidator.validate(patch)
        return if (validationError == null) {
            CompileResult.Patch(patch)
        } else {
            CompileResult.Failure("Compiled macro invalid: $validationError")
        }
    }

    companion object {
        private val SYSTEM_PROMPT = """
You compile voice descriptions or recorded Android demonstrations into deterministic JSON macros.
Return ONLY one JSON object matching this schema:
{
  "version": 1,
  "id": "snake_case_id",
  "name": "Readable Name",
  "description": "Short description",
  "app": "com.package.name",
  "risk": null,
  "triggers": ["english trigger", "hinglish trigger", "hindi trigger"],
  "slots": [],
  "defaultTimeoutMs": 3000,
  "steps": [
    {"step": 1, "name": "step_name", "action": "launch|click|type_text|swipe|confirm|wait|global", "target": {"package": null, "idSuffix": null, "text": null, "textContains": null, "desc": null}, "value": null, "wait_for": {"windowChanged": false, "textAppeared": null}}
  ]
}
If critical details are missing, return {"question": "brief clarifying question"}.
        """.trimIndent()
    }
}
