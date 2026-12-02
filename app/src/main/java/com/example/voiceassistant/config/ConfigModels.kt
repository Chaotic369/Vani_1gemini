     package com.example.voiceassistant.config
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
@Serializable
data class GlobalConfig(
val engine: EngineConfig = EngineConfig(),
val stt: SttConfig = SttConfig(),
val chat: ChatConfig = ChatConfig(),
val router: RouterConfig = RouterConfig(),
val safety: SafetyConfig = SafetyConfig(),
@SerialName("resolution_order")
val resolutionOrder: List<String> = listOf(
"idSuffix", "text", "desc", "classIndex", "treePath", "ai", "ocr", "xy"
)
)
@Serializable
data class EngineConfig(
val version: String = "1.0.0",
@SerialName("primary_language") val primaryLanguage: String = "en-IN",
@SerialName("secondary_language") val secondaryLanguage: String = "hi",
@SerialName("silence_timeout_ms") val silenceTimeoutMs: Int = 500,
@SerialName("fuzzy_match_threshold") val fuzzyMatchThreshold: Double = 0.75,
@SerialName("max_self_heal_retries") val maxSelfHealRetries: Int = 2,
@SerialName("step_wait_timeout_ms") val stepWaitTimeoutMs: Long = 3000L
)
@Serializable
data class VadConfig(
val engine: String = "silero",
val threshold: Float = 0.5f
)
@Serializable
data class SttConfig(
val engine: String = "sherpa-onnx",
@SerialName("model_path") val modelPath: String = "models/streaming_zipformer_bilingual",
@SerialName("vosk_model_path") val voskModelPath: String = "models/vosk-model-small-hi-en",
@SerialName("sample_rate") val sampleRate: Int = 16000,
@SerialName("frame_ms") val frameMs: Int = 20,
@SerialName("partial_interval_ms") val partialIntervalMs: Long = 100L,
val vad: VadConfig = VadConfig(),
@SerialName("low_confidence_threshold") val lowConfidenceThreshold: Float = 0.40f,
@SerialName("fallback_to_system_speech") val fallbackToSystemSpeech: Boolean = true,
@SerialName("expose_recognition_service") val exposeRecognitionService: Boolean = true
)
@Serializable
data class ChatConfig(
@SerialName("default_mode") val defaultMode: String = "chat",
@SerialName("default_pool") val defaultPool: String = "chat_and_agent",
@SerialName("stream_responses") val streamResponses: Boolean = true,
@SerialName("send_screen_to_ai_default") val sendScreenToAiDefault: String = "on_error_only",
@SerialName("overlay_enabled") val overlayEnabled: Boolean = true,
@SerialName("hide_overlay_on_sensitive_apps") val hideOverlayOnSensitiveApps: Boolean = true,
@SerialName("history_retention_days") val historyRetentionDays: Int = 90
)
@Serializable
data class RouterConfig(
val tiers: List<String> = listOf("commands", "app_actions", "macros", "ai_intent", "ai_agent"),
@SerialName("agent_max_steps") val agentMaxSteps: Int = 12,
@SerialName("agent_step_timeout_ms") val agentStepTimeoutMs: Long = 8000L
)
@Serializable
data class SafetyConfig(
@SerialName("require_confirmation")
val requireConfirmation: List<String> = listOf(
"call", "send", "pay", "delete", "call_emergency", "send_funds", "delete_file", "wipe_data"
),
@SerialName("never_autofill")
val neverAutofill: List<String> = listOf("pin", "password", "otp"),
@SerialName("blocked_input_classes")
val blockedInputClasses: List<String> = listOf("PasswordEditText", "PinEntryView"),
@SerialName("log_every_action")
val logEveryAction: Boolean = true
)
@Serializable
data class AiProvidersConfig(
val version: Int = 1,
val providers: Map<String, ProviderEntry> = emptyMap(),
val pools: Map<String, List<ChainEntry>> = emptyMap(),
@SerialName("model_catalog") val modelCatalog: Map<String, List<String>> = emptyMap(),
@SerialName("failover_policy") val failoverPolicy: FailoverPolicy = FailoverPolicy()
)
@Serializable
data class ProviderEntry(
@SerialName("base_url") val baseUrl: String,
@SerialName("api_key_env") val apiKeyEnv: String? = null,
@SerialName("default_headers") val defaultHeaders: Map<String, String> = emptyMap()
)
@Serializable
data class ChainEntry(
val provider: String,
val model: String,
@SerialName("timeout_ms") val timeoutMs: Long = 5000L
)
@Serializable
data class FailoverPolicy(
@SerialName("failover_on_http") val failoverOnHttp: List<Int> = listOf(429, 500, 502, 503, 504),
@SerialName("failover_on_timeout") val failoverOnTimeout: Boolean = true,
@SerialName("failover_on_connection_error") val failoverOnConnectionError: Boolean = true,
@SerialName("failover_on_bad_json") val failoverOnBadJson: Boolean = true,
@SerialName("max_retries_per_model") val maxRetriesPerModel: Int = 1,
@SerialName("backoff_base_ms") val backoffBaseMs: Long = 250L,
@SerialName("backoff_max_ms") val backoffMaxMs: Long = 2000L,
@SerialName("backoff_jitter") val backoffJitter: Double = 0.3,
@SerialName("circuit_breaker_failure_threshold") val circuitBreakerFailureThreshold: Int = 3,
@SerialName("circuit_breaker_cooldown_seconds") val circuitBreakerCooldownSeconds: Int = 120
)
@Serializable
data class CommandsConfig(
val version: Int = 1,
val commands: List<CommandRule> = emptyList()
)
@Serializable
data class CommandRule(
val id: String,
val match: CommandMatchRule = CommandMatchRule(),
val action: CommandActionSpec = CommandActionSpec(),
val risk: String? = null
)
@Serializable
data class CommandMatchRule(
val exact: List<String> = emptyList(),
val regex: List<String> = emptyList()
)
@Serializable
data class CommandActionSpec(
val type: String = "",
val name: String = "",
val args: Map<String, JsonElement> = emptyMap()
)
@Serializable
data class AppConfig(
val version: Int = 1,
@SerialName("package") val packageName: String = "",
val match: AppMatchConfig = AppMatchConfig(),
val behavior: AppBehaviorConfig = AppBehaviorConfig(),
val voice: AppVoiceConfig = AppVoiceConfig(),
val security: AppSecurityConfig = AppSecurityConfig(),
val ai: AppAiConfig = AppAiConfig(),
val actions: Map<String, AppAction> = emptyMap(),
val selectorCache: Map<String, TargetSpec> = emptyMap(),
val macros: List<String> = emptyList()
)
@Serializable
data class AppMatchConfig(
val packages: List<String> = emptyList(),
val aliases: List<String> = emptyList()
)
@Serializable
data class AppBehaviorConfig(
val launch: String = "package",
val supportsClone: Boolean = false,
val popupDismiss: List<String> = emptyList()
)
@Serializable
data class AppVoiceConfig(
val vocabulary: List<String> = emptyList()
)
@Serializable
data class AppSecurityConfig(
val sendScreenToAI: String = "on_error_only",
val confirm: List<String> = emptyList(),
val hardBarriers: List<String> = emptyList(),
val blockedScreenHints: List<String> = emptyList()
)
@Serializable
data class AppAiConfig(
val allowSelectorHealing: Boolean = true,
val maxTreeNodes: Int = 200
)
@Serializable
data class AppAction(
val description: String = "",
val triggers: List<String> = emptyList(),
val slots: List<String> = emptyList(),
val risk: String? = null,
val steps: List<ActionStep> = emptyList()
)
@Serializable
data class ActionStep(
val step: Int = 0,
val name: String = "",
val action: String = "",
val target: TargetSpec? = null,
val value: String? = null,
val prompt: String? = null,
@SerialName("wait_for") val waitFor: WaitSpec? = null,
val options: Map<String, JsonElement> = emptyMap(),
val optional: Boolean = false,
val timeoutMs: Long? = null
)
@Serializable
data class TargetSpec(
@SerialName("package") val packageName: String? = null,
val idSuffix: String? = null,
val text: String? = null,
val textContains: String? = null,
val desc: String? = null,
val descContains: String? = null,
val classIndex: String? = null,
val treePath: String? = null,
val xy: XySpec? = null
)
@Serializable
data class XySpec(
val xPct: Float? = null,
val yPct: Float? = null,
val x: Float? = null,
val y: Float? = null
)
@Serializable
data class WaitSpec(
val windowChanged: Boolean = false,
val textAppeared: String? = null,
val nodeExists: TargetSpec? = null,
val timeoutMs: Long? = null
)
