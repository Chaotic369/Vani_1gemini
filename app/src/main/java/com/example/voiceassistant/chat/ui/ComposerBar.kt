package com.example.voiceassistant.chat.ui
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
@Composable
fun ComposerBar(
isStreaming: Boolean,
onSend: (String) -> Unit,
onStop: () -> Unit,
modifier: Modifier = Modifier
) {
var draft by rememberSaveable { mutableStateOf("") }
Row(
modifier = modifier
.fillMaxWidth()
.background(Color(0xFF08080A))
.navigationBarsPadding()
.padding(horizontal = 10.dp, vertical = 8.dp),
verticalAlignment = Alignment.CenterVertically
) {
OutlinedTextField(
value = draft,
onValueChange = { draft = it },
modifier = Modifier.weight(1f),
placeholder = { Text("Ask or command...", color = Color(0xFF757575)) },
maxLines = 4,
shape = RoundedCornerShape(12.dp),
colors = OutlinedTextFieldDefaults.colors(
focusedTextColor = Color.White,
unfocusedTextColor = Color.White,
focusedBorderColor = Color(0xFF00FF88),
unfocusedBorderColor = Color(0xFF262932)
)
)
Spacer(modifier = Modifier.width(8.dp))
if (isStreaming) {
IconButton(onClick = onStop) {
Icon(Icons.Default.Stop, contentDescription = "Stop", tint = Color(0xFFFF5252))
}
} else {
IconButton(
onClick = {
val msg = draft.trim()
if (msg.isNotEmpty()) {
draft = ""
onSend(msg)
}
}
) {
Icon(
Icons.AutoMirrored.Filled.Send,
contentDescription = "Send",
tint = Color(0xFF00FF88)
)
}
}
}
}
