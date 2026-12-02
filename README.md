# Vani — Hybrid Edge/Cloud Android Voice Assistant, Chat Console & UI Automation Engine
Vani is a modular Android voice assistant, conversational AI chat console, and screen automation engine built with Kotlin, Jetpack Compose, Room, AccessibilityService, Shizuku, ML Kit OCR, and multi-provider AI failover.
## Architecture Overview
 * **Audio & On-Device Streaming STT (audio/, stt/, text/)**: 16 kHz mono PCM AudioRecord capture, Silero VAD / adaptive RMS EnergyVad endpointing, UtteranceSegmenter, Sherpa-ONNX & Vosk streaming STT with Android SpeechRecognizer fallback, runtime VocabularyInjector, and bidirectional Devanagari/Latin TextNormalizer + Transliterator.
 * **Five-Tier Execution Router (router/)**:
   1. **Tier 1 (CommandsEngine)** — Exact & regex rules from config/commands.json.
   2. **Tier 2 (AppActionMatcher)** — Foreground and named app schemas from config/apps/*.json.
   3. **Tier 3 (MacroEngine)** — Parameterized {slot} macros from config/macros/*.json.
   4. **Tier 4 (AiIntentParser)** — Fast AI routing pool returning strict JSON intents.
   5. **Tier 5 (AgentLoop)** — Multi-step screen observation, action execution, and verification.
 * **Multi-Provider AI Engine (ai/)**: Unified AiClient supporting **Anthropic (Claude)**, **xAI (Grok)**, **Groq**, **Google (Gemini)**, and **OpenAI (ChatGPT)** with SSE streaming, task pools (fast_routing_and_parser, chat_and_agent, config_compiler, fallback_general), jittered retries, CircuitBreaker, and SQLite call auditing.
 * **UI Automation & Bridges (automation/, bridge/, device/)**: 8-stage SelectorResolver (idSuffix -> text -> desc -> classIndex -> treePath -> ai -> ocr -> xy), ActionDispatcher, GestureHelper, NumberedOverlay, PopupDismisser, SelfHealer, WaitConditions, ML Kit Latin + Devanagari OcrBridge, ScreenCapture, and rootless ShizukuBridge.
 * **Chat Console & Floating Overlay (chat/, service/ChatOverlayService.kt, data/)**: Full-screen Jetpack Compose chat console (ChatConsoleActivity) and draggable floating overlay drawer (ChatOverlayService) with token streaming, provider override chips, inline action trace cards, high-risk confirmation prompts, macro patch previews, and TTS playback.
 * **Config, Macros & Security (config/, macro/, security/)**: Layered JSON config merging (defaults -> global.json -> apps/*.json -> overrides.json), AtomicJsonStore with backups and ConfigVersioning, MacroRecorder, MacroReplayer, ConfigCompiler, SafetyGuard, ConfirmationManager, and SensitiveScreenPolicy.
## Building
GitHub Actions builds automatically via .github/workflows/build-android.yml using Gradle 8.9 and JDK 17:
```bash
gradle testDebugUnitTest --stacktrace
gradle assembleDebug --stacktrace

```
Optional on-device Sherpa-ONNX models and AAR instructions are documented in app/src/main/assets/models/README.md.
See docs/SETUP_RESTRICTED_SETTINGS.md for Android 13+ sideloaded Accessibility setup steps and docs/ARCHITECTURE.md for detailed design notes.
