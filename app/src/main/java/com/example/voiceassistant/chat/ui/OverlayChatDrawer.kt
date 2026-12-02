package com.example.voiceassistant.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.voiceassistant.chat.ChatConsoleViewModel
import com.example.voiceassistant.router.InputSource

@Composable
fun OverlayChatDrawer(
    viewModel: ChatConsoleViewModel,
    expanded: Boolean,
    onToggle: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()

    if (!expanded) {
        Box(
            modifier = modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(0xEE08080A))
                .border(1.5.dp, Color(0xFF00FF88), CircleShape)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onDrag(dragAmount.x, dragAmount.y)
                    }
                }
                .clickable { onToggle() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = "Open Vani Overlay",
                tint = Color(0xFF00FF88),
                modifier = Modifier.size(26.dp)
            )
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xF508080A), RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .border(1.dp, Color(0xFF1F232E), RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .padding(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "VANI OVERLAY • ${state.statusLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF00FF88),
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onToggle, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Minimize",
                    tint = Color.White
                )
            }
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close Overlay",
                    tint = Color(0xFFFF5252)
                )
            }
        }

        MessageList(
            messages = state.messages.takeLast(12),
            onSpeak = viewModel::speakMessage,
            modifier = Modifier.weight(1f)
        )

        state.pendingConfirmation?.let { conf ->
            ConfirmationCard(
                confirmation = conf,
                onApprove = viewModel::approveConfirmation,
                onCancel = viewModel::cancelConfirmation,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }

        state.pendingPatch?.let { patch ->
            MacroPatchPreviewCard(
                patch = patch,
                onSave = { viewModel.savePatch(patch) },
                onDismiss = { viewModel.dismissPatch(patch) },
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }

        ComposerBar(
            isStreaming = state.isStreaming,
            onSend = { text -> viewModel.sendMessage(text, agentMode = true, source = InputSource.OVERLAY) },
            onStop = viewModel::stopGeneration,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
