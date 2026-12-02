package com.example.voiceassistant.chat.ui
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.voiceassistant.chat.ChatMessageItem
@Composable
fun MessageBubble(
message: ChatMessageItem,
onSpeak: (String) -> Unit,
modifier: Modifier = Modifier
) {
val isUser = message.role == "user"
val bgColor = if (isUser) Color(0xFF141A29) else Color(0xFF0D0E12)
val labelColor = if (isUser) Color(0xFF64B5F6) else Color(0xFF00FF88)
Column(
modifier = modifier
.fillMaxWidth()
.background(bgColor, RoundedCornerShape(12.dp))
.clickable { if (!isUser && message.text.isNotBlank()) onSpeak(message.text) }
.padding(12.dp)
) {
Text(
text = if (isUser) "YOU" else "ASSISTANT",
style = MaterialTheme.typography.labelSmall,
color = labelColor
)
Spacer(modifier = Modifier.height(4.dp))
Text(
text = if (message.text.isEmpty() && message.isStreaming) "..." else message.text,
style = MaterialTheme.typography.bodyMedium,
color = Color.White
)
message.trace?.let { trace ->
Spacer(modifier = Modifier.height(8.dp))
ActionTraceCard(trace = trace)
}
}
}
