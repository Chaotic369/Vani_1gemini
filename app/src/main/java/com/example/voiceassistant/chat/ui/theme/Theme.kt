package com.example.voiceassistant.chat.ui.theme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
private val DarkScheme = darkColorScheme(
primary = Color(0xFF00FF88),
onPrimary = Color(0xFF000000),
secondary = Color(0xFFA855F7),
background = Color(0xFF000000),
onBackground = Color(0xFFFFFFFF),
surface = Color(0xFF08080A),
onSurface = Color(0xFFFFFFFF)
)
@Composable
fun VoiceAssistantTheme(content: @Composable () -> Unit) {
MaterialTheme(
colorScheme = DarkScheme,
typography = Typography(),
content = content
)
}
