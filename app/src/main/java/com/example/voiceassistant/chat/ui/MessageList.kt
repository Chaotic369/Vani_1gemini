package com.example.voiceassistant.chat.ui
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.voiceassistant.chat.ChatMessageItem
@Composable
fun MessageList(
messages: List<ChatMessageItem>,
onSpeak: (String) -> Unit,
modifier: Modifier = Modifier
) {
val listState = rememberLazyListState()
LaunchedEffect(messages.size, messages.lastOrNull()?.text?.length) {
if (messages.isNotEmpty()) {
listState.animateScrollToItem(messages.lastIndex)
}
}
LazyColumn(
state = listState,
modifier = modifier.fillMaxSize(),
contentPadding = PaddingValues(12.dp),
verticalArrangement = Arrangement.spacedBy(8.dp)
) {
items(
items = messages,
key = { it.id },
contentType = { it.role }
) { msg ->
MessageBubble(message = msg, onSpeak = onSpeak)
}
}
}
