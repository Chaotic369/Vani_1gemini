package com.example.voiceassistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.voiceassistant.chat.ChatConsoleActivity
import com.example.voiceassistant.chat.ui.theme.VoiceAssistantTheme
import com.example.voiceassistant.service.AutomationAccessibilityService
import com.example.voiceassistant.service.ChatOverlayService
import com.example.voiceassistant.service.VoiceAssistantService

class MainActivity : ComponentActivity() {

    private var refresh by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Launched as the system assistant: jump straight into the chat console and start listening.
        if (intent?.action == Intent.ACTION_ASSIST) {
            startActivity(
                Intent(this, ChatConsoleActivity::class.java)
                    .putExtra(ChatConsoleActivity.EXTRA_START_LISTENING, true)
            )
            finish()
            return
        }

        setContent {
            VoiceAssistantTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HomeScreen(refresh)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh++
    }

}

@Composable
private fun HomeScreen(tick: Int) {
    val ctx = LocalContext.current
    val listening by VoiceAssistantService.listening.collectAsStateWithLifecycle()
    val accessibilityOn = remember(tick) { SetupActivity.isAccessibilityEnabled(ctx) }
    val micGranted = remember(tick) {
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(20.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Voice Assistant", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Hybrid edge/cloud voice assistant with chat console and screen automation.",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(8.dp))

        StatusLine("Microphone permission", micGranted)
        StatusLine("Accessibility automation", accessibilityOn)
        StatusLine("Listening service", listening)
        Spacer(Modifier.height(8.dp))

        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                if (listening) {
                    VoiceAssistantService.stop(ctx)
                } else if (!micGranted) {
                    ctx.startActivity(Intent(ctx, SetupActivity::class.java))
                } else {
                    VoiceAssistantService.start(ctx)
                }
            }
        ) { Text(if (listening) "Stop listening" else "Start listening") }

        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = { ctx.startActivity(Intent(ctx, ChatConsoleActivity::class.java)) }
        ) { Text("Open chat console") }

        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = { ChatOverlayService.start(ctx) }
        ) { Text("Show floating chat bubble") }

        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = { ctx.startActivity(Intent(ctx, SetupActivity::class.java)) }
        ) { Text("Setup & permissions") }
    }

}

@Composable
private fun StatusLine(label: String, ok: Boolean) {
    Text(
        text = (if (ok) "✓  " else "✗  ") + label,
        style = MaterialTheme.typography.bodyLarge,
        color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    )
}

// Referenced so the accessibility class is linked even when the service is not yet connected.
@Suppress("unused")
private fun accessibilityConnected(): Boolean = AutomationAccessibilityService.instance != null
