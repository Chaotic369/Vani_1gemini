# System Architecture
## 1. Voice & Audio Pipeline
VoiceAssistantService runs a foreground microphone pipeline:
 1. AudioCaptureThread reads 16 kHz 16-bit mono PCM frames (20 ms).
 2. UtteranceSegmenter feeds frames through SileroVad (or EnergyVad fallback) and buffers pre-roll audio.
 3. Speech segments stream into SherpaOnnxEngine (reflective runtime binding when sherpa-onnx AAR is present) or VoskEngine, with VocabularyInjector snapping near-miss contact/app tokens.
 4. Low-confidence results or missing local models fall back to SystemSpeechFallback.
 5. AssistantRecognitionService exposes the local STT pipeline as a standard Android RecognitionService.
## 2. Text Normalization & Five-Tier Router
TextNormalizer + Transliterator generate cleaned Latin and Devanagari variants. ExecutionRouter checks:
 * Pre-flight handlers: pending confirmation approval, disambiguation follow-ups, pending macro patch save/discard, and macro recording/teaching commands.
 * Tier 1: CommandsEngine (commands.json).
 * Tier 2: AppActionMatcher (apps/*.json, prioritizing the foreground package).
 * Tier 3: MacroEngine (macros/*.json with {slot} capture).
 * Tier 4: AiIntentParser (AiPool.FAST).
 * Tier 5: AgentLoop (AiPool.CHAT, gated by SensitiveScreenPolicy).
## 3. Multi-Provider AI Orchestrator
AiOrchestrator iterates ordered chains from ai_providers.json across AnthropicClient, XAiClient, GroqClient, GoogleGeminiClient, and OpenAiClient. It skips providers whose CircuitBreaker is open, retries transient 5xx/connection faults with exponential backoff + jitter, fails over immediately on 429/timeouts/bad JSON, and logs every invocation through AiCallLogger to Room.
## 4. Screen Automation & Safety Invariants
AutomationAccessibilityService hosts NodeTreeDumper, SelectorResolver, ActionDispatcher, GestureHelper, NumberedOverlay, and PopupDismisser.
 * SensitiveScreenPolicy blocks screen transmission and OCR on sendScreenToAI: "never" packages (e.g., PhonePe, Paytm, GPay, System Settings) and password/PIN fields.
 * SafetyGuard and ConfirmationManager enforce explicit user approval for high-risk actions (call, send, pay, delete) and forbid autofilling PINs, passwords, or OTPs.
 * ConfigCompiler + PatchValidator forbid AI edits to security blocks or overrides.json.
