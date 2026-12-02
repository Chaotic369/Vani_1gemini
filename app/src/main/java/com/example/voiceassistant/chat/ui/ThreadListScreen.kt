package com.example.voiceassistant.chat.ui
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
@Composable
fun ThreadListScreen(
threads: List<String>,
onSelectThread: (String) -> Unit,
modifier: Modifier = Modifier
) {
LazyColumn(modifier = modifier.padding(12.dp)) {
items(threads) { threadId ->
Column(
modifier = Modifier
.fillMaxWidth()
.clickable { onSelectThread(threadId) }
.padding(vertical = 12.dp, horizontal = 8.dp)
) {
Text(
text = threadId,
style = MaterialTheme.typography.bodyLarge,
color = Color.White
)
}
}
}
}
