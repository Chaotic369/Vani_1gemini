package com.example.voiceassistant.chat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.voiceassistant.App
import com.example.voiceassistant.ai.AiMessage
import com.example.voiceassistant.ai.AiPool
import com.example.voiceassistant.ai.AiRequest
import com.example.voiceassistant.ai.PinnedModel
import com.example.voiceassistant.macro.ConfigPatch
import com.example.voiceassistant.router.InputSource
import com.example.voiceassistant.security.ConfirmationRequest
import com.example.voiceassistant.service.VoiceAssistantService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChatUiState(
    val threadId: String = "default_thread",
    val messages: List<ChatMessageItem> = emptyList(),
    val isStreaming: Boolean = false,
    val statusLabel: String = "Ready",
    val selectedProviderOverride: String? = null,
    val pendingConfirmation: ConfirmationRequest? = null,
    val pendingPatch: ConfigPatch? = null
)

class ChatConsoleViewModel(application: Application) : AndroidViewModel(application) {

    private val app: App = application as App
    private val chatRepository: ChatRepository = ChatRepository(app.database.chatDao())
    private val ttsPlayer: ChatTtsPlayer = ChatTtsPlayer(app)

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null

    init {
        viewModelScope.launch {
            chatRepository.observeMessages(_uiState.value.threadId).collect { items ->
                _uiState.update { it.copy(messages = items) }
            }
        }
        viewModelScope.launch {
            app.confirmationManager.pending.collect { req ->
                _uiState.update { it.copy(pendingConfirmation = req) }
            }
        }
        viewModelScope.launch {
            VoiceAssistantService.dictation.collect { spoken ->
                if (spoken.isNotBlank()) sendMessage(spoken, agentMode = true)
            }
        }
    }

    fun selectProviderOverride(provider: String?) {
        _uiState.update { it.copy(selectedProviderOverride = provider) }
    }

    fun sendMessage(
        rawText: String,
        agentMode: Boolean = true,
        source: InputSource = InputSource.CHAT
    ) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            val threadId = _uiState.value.threadId
            chatRepository.appendUserMessage(threadId, text)
            _uiState.update { it.copy(isStreaming = true, statusLabel = "Routing...") }

            if (agentMode) {
                val routeResult = app.executionRouter.handle(text, source) { step ->
                    _uiState.update { it.copy(statusLabel = step) }
                }
                if (routeResult.patch != null) {
                    _uiState.update { it.copy(pendingPatch = routeResult.patch) }
                }
                if (routeResult.handled && routeResult.chatReply == null) {
                    chatRepository.appendAssistantMessage(
                        threadId = threadId,
                        text = routeResult.message.ifBlank { if (routeResult.success) "Done" else "Failed" },
                        trace = ActionTraceSummary(
                            tier = routeResult.tier,
                            route = routeResult.route,
                            target = routeResult.target.orEmpty(),
                            latencyMs = routeResult.latencyMs,
                            success = routeResult.success
                        )
                    )
                    _uiState.update { it.copy(isStreaming = false, statusLabel = "Ready") }
                    return@launch
                }
                if (routeResult.chatReply != null) {
                    chatRepository.appendAssistantMessage(
                        threadId = threadId,
                        text = routeResult.chatReply,
                        trace = ActionTraceSummary(
                            tier = routeResult.tier,
                            route = routeResult.route,
                            latencyMs = routeResult.latencyMs,
                            success = true
                        )
                    )
                    _uiState.update { it.copy(isStreaming = false, statusLabel = "Ready") }
                    return@launch
                }
            }

            val assistantMsgId = chatRepository.createStreamingAssistantMessage(threadId)
            val sb = StringBuilder()
            val history = chatRepository.getRecentHistory(threadId, limit = 12)
                .filter { it.id != assistantMsgId && it.text.isNotBlank() }
                .map { AiMessage(it.role, it.text) }
                .ifEmpty { listOf(AiMessage("user", text)) }

            val pool = if (agentMode) AiPool.CHAT else AiPool.FALLBACK
            val pinned = resolvePinnedModel(_uiState.value.selectedProviderOverride, pool)

            try {
                val resp = app.aiOrchestrator.stream(
                    pool = pool,
                    request = AiRequest(
                        messages = history,
                        system = "You are Vani, a concise, helpful bilingual (English/Hindi/Hinglish) voice and Android assistant.",
                        temperature = 0.3f,
                        maxTokens = 1024
                    ),
                    pinned = pinned,
                    onStatus = { status -> _uiState.update { it.copy(statusLabel = status) } },
                    onReset = { sb.setLength(0) },
                    onDelta = { chunk ->
                        sb.append(chunk)
                        viewModelScope.launch {
                            chatRepository.updateStreamingMessage(assistantMsgId, sb.toString())
                        }
                    }
                )
                val finalText = resp.text.ifBlank { sb.toString() }
                chatRepository.finalizeMessage(assistantMsgId, finalText, resp.provider, resp.model)
                _uiState.update {
                    it.copy(
                        isStreaming = false,
                        statusLabel = "${resp.provider} • ${resp.model} (${resp.latencyMs}ms)"
                    )
                }
            } catch (e: CancellationException) {
                val partial = sb.toString().ifBlank { "(Stopped)" }
                chatRepository.finalizeMessage(assistantMsgId, partial)
                _uiState.update { it.copy(isStreaming = false, statusLabel = "Stopped") }
                throw e
            } catch (t: Throwable) {
                val errText = sb.toString().ifBlank { "Error: ${t.message ?: "All AI providers failed"}" }
                chatRepository.finalizeMessage(assistantMsgId, errText)
                _uiState.update { it.copy(isStreaming = false, statusLabel = "Error") }
            }
        }
    }

    fun stopGeneration() {
        activeJob?.cancel()
        activeJob = null
        _uiState.update { it.copy(isStreaming = false, statusLabel = "Stopped") }
    }

    fun approveConfirmation() {
        val pending = _uiState.value.pendingConfirmation ?: return
        app.confirmationManager.resolve(pending.id, true)
        _uiState.update { it.copy(statusLabel = "Approved") }
    }

    fun cancelConfirmation() {
        val pending = _uiState.value.pendingConfirmation ?: return
        app.confirmationManager.resolve(pending.id, false)
        _uiState.update { it.copy(statusLabel = "Cancelled") }
    }

    fun savePatch(patch: ConfigPatch) {
        viewModelScope.launch {
            val res = app.executionRouter.savePatch(patch)
            chatRepository.appendAssistantMessage(_uiState.value.threadId, res.message)
            _uiState.update {
                it.copy(
                    pendingPatch = if (res.ok) null else it.pendingPatch,
                    statusLabel = if (res.ok) "Saved" else "Save failed"
                )
            }
        }
    }

    fun dismissPatch(patch: ConfigPatch) {
        app.executionRouter.dismissPatch(patch)
        _uiState.update { it.copy(pendingPatch = null, statusLabel = "Discarded") }
    }

    fun speakMessage(text: String) {
        ttsPlayer.speak(text)
    }

    override fun onCleared() {
        ttsPlayer.shutdown()
        super.onCleared()
    }

    private fun resolvePinnedModel(provider: String?, pool: AiPool): PinnedModel? {
        if (provider.isNullOrBlank()) return null
        val cfg = app.configManager.aiProviders
        val fromPool = cfg.pools[pool.key].orEmpty().firstOrNull { it.provider == provider }?.model
        val fromAnyPool = cfg.pools.values.flatten().firstOrNull { it.provider == provider }?.model
        val fromCatalog = cfg.modelCatalog[provider]?.firstOrNull()
        val model = fromPool ?: fromAnyPool ?: fromCatalog ?: return null
        return PinnedModel(provider, model)
    }
}
