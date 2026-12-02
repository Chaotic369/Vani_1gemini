package com.example.voiceassistant.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.voiceassistant.chat.ChatUiState
import com.example.voiceassistant.macro.ConfigPatch

@Composable
fun ChatScreen(
    state: ChatUiState,
    onSend: (String, Boolean) -> Unit,
    onStopGeneration: () -> Unit,
    onSelectProvider: (String?) -> Unit,
    onApproveConfirmation: () -> Unit,
    onCancelConfirmation: () -> Unit,
    onSavePatch: (ConfigPatch) -> Unit,
    onDismissPatch: (ConfigPatch) -> Unit,
    onSpeakMessage: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF000000))
            .statusBarsPadding()
    ) {
        RowHeader(
            statusLabel = state.statusLabel,
            selectedProvider = state.selectedProviderOverride,
            onSelectProvider = onSelectProvider
        )
        MessageList(
            messages = state.messages,
            onSpeak = onSpeakMessage,
            modifier = Modifier.weight(1f)
        )
        state.pendingConfirmation?.let { conf ->
            ConfirmationCard(
                confirmation = conf,
                onApprove = onApproveConfirmation,
                onCancel = onCancelConfirmation,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
        state.pendingPatch?.let { patch ->
            MacroPatchPreviewCard(
                patch = patch,
                onSave = { onSavePatch(patch) },
                onDismiss = { onDismissPatch(patch) },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
        ComposerBar(
            isStreaming = state.isStreaming,
            onSend = { text -> onSend(text, true) },
            onStop = onStopGeneration,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun RowHeader(
    statusLabel: String,
    selectedProvider: String?,
    onSelectProvider: (String?) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF08080A))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(
            text = "VANI CONSOLE • $statusLabel",
            style = MaterialTheme.typography.labelMedium,
            color = Color(0xFF00FF88)
        )
        ProviderSelectorPill(
            selectedProvider = selectedProvider,
            onSelect = onSelectProvider,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}
