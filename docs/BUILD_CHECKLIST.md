# Build Checklist
 * [x] Root & app Gradle build scripts (kotlinx-serialization, Compose, KSP, Room, OkHttp, ML Kit, Shizuku, Vosk)
 * [x] GitHub Actions CI workflow (.github/workflows/build-android.yml) running unit tests and assembling debug APK
 * [x] Android Manifest, Accessibility config XML, RecognitionService XML, and dark theme resources
 * [x] Multi-provider AI engine (AiOrchestrator, CircuitBreaker, AiCallLogger, Anthropic/xAI/Groq/Gemini/OpenAI clients)
 * [x] Audio capture, Silero/Energy VAD, UtteranceSegmenter, Sherpa-ONNX/Vosk/System STT, and VocabularyInjector
 * [x] Devanagari/Latin TextNormalizer and Transliterator
 * [x] Five-tier ExecutionRouter (CommandsEngine, AppActionMatcher, MacroEngine, AiIntentParser, AgentLoop)
 * [x] Accessibility automation (SelectorResolver, NodeTreeDumper, ActionDispatcher, GestureHelper, NumberedOverlay, PopupDismisser, WaitConditions, SelfHealer)
 * [x] Bridges (ShizukuBridge, OcrBridge, ScreenCapture) and Device controllers (AppLauncher, CloneAppLauncher, ContactsResolver, AliasManager, CallController, MediaController, SystemActions)
 * [x] Config hierarchy (ConfigManager, ConfigMerger, AtomicJsonStore, ConfigVersioning) and Macro recorder/replayer/compiler
 * [x] Security guards (SafetyGuard, ConfirmationManager, SensitiveScreenPolicy)
 * [x] Room database (AppDatabase, ChatDao, ActionLogDao, AiLogDao) and Jetpack Compose Chat Console + Overlay Drawer
 * [x] JVM unit tests for AI orchestrator failover, circuit breaker, config merger, router triggers/confirmations, and transliteration
