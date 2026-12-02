package com.example.voiceassistant.chat.ui
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
@Composable
fun ProviderSelectorPill(
selectedProvider: String?,
onSelect: (String?) -> Unit,
modifier: Modifier = Modifier
) {
val options = listOf(
null to "Auto Chain",
"anthropic" to "Claude",
"xai" to "Grok",
"groq" to "Groq",
"gemini" to "Gemini",
"openai" to "ChatGPT"
)
Row(
modifier = modifier.horizontalScroll(rememberScrollState()),
horizontalArrangement = Arrangement.spacedBy(6.dp)
) {
options.forEach { (key, label) ->
FilterChip(
selected = selectedProvider == key,
onClick = { onSelect(key) },
label = { Text(label) },
colors = FilterChipDefaults.filterChipColors(
selectedContainerColor = Color(0xFF00FF88),
selectedLabelColor = Color.Black,
containerColor = Color(0xFF14161D),
labelColor = Color.White
)
)
}
}
}
