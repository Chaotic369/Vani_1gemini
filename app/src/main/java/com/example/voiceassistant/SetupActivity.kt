package com.example.voiceassistant

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.voiceassistant.bridge.ShizukuBridge
import com.example.voiceassistant.chat.ui.theme.VoiceAssistantTheme
import com.example.voiceassistant.service.AutomationAccessibilityService

/**
 * Guides the user through runtime permissions, accessibility, overlay, the Android 13+
 * "Allow restricted settings" unlock for sideloaded APKs, and optional Shizuku access.
 */
class SetupActivity : ComponentActivity() {

    private var refresh by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VoiceAssistantTheme {
                Surface(modifier = Modifier.fillMaxSize()) { SetupScreen(refresh) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh++
    }

    @Composable
    private fun SetupScreen(tick: Int) {
        val ctx = this
        val permLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { refresh++ }

        val missing = remember(tick) {
            runtimePermissions().filter {
                ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED
            }
        }
        val overlayOk = remember(tick) { Settings.canDrawOverlays(ctx) }
        val accessibilityOk = remember(tick) { isAccessibilityEnabled(ctx) }
        val accessibilityConnected = remember(tick) { AutomationAccessibilityService.instance != null }
        val shizukuAvailable = remember(tick) { ShizukuBridge.isAvailable() }
        val shizukuGranted = remember(tick) { ShizukuBridge.hasPermission() }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Setup", style = MaterialTheme.typography.headlineMedium)

            StepCard(
                title = "1. Runtime permissions",
                body = "Microphone, contacts, phone, SMS, camera and notifications.",
                done = missing.isEmpty(),
                actionLabel = "Grant permissions"
            ) { permLauncher.launch(missing.toTypedArray()) }

            StepCard(
                title = "2. Allow restricted settings (Android 13+)",
                body = "Sideloaded APKs cannot enable Accessibility until you open App info, tap the ⋮ menu " +
                    "(top right) and choose \"Allow restricted settings\". Do this first, then continue.",
                done = accessibilityOk,
                actionLabel = "Open App info"
            ) {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                )
            }

            StepCard(
                title = "3. Enable Accessibility service",
                body = "Lets the assistant read the screen, tap, type and perform gestures. " +
                    if (accessibilityConnected) "Service is connected." else "Service is not connected yet.",
                done = accessibilityOk && accessibilityConnected,
                actionLabel = "Open Accessibility settings"
            ) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }

            StepCard(
                title = "4. Display over other apps",
                body = "Needed for the floating chat bubble and numbered tap badges.",
                done = overlayOk,
                actionLabel = "Allow overlay"
            ) {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
            }

            StepCard(
                title = "5. Shizuku (optional)",
                body = when {
                    !shizukuAvailable -> "Shizuku is not running. Install and start it to enable privileged touch injection."
                    shizukuGranted -> "Shizuku permission granted."
                    else -> "Shizuku is running. Grant this app permission."
                },
                done = shizukuGranted,
                actionLabel = "Request Shizuku permission"
            ) { ShizukuBridge.requestPermission(1001) }
        }
    }

    @Composable
    private fun StepCard(
        title: String,
        body: String,
        done: Boolean,
        actionLabel: String,
        onClick: () -> Unit
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (done) "✓" else "•",
                        color = if (done) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error
                    )
                }
                Text(body, style = MaterialTheme.typography.bodyMedium)
                if (!done) {
                    Button(onClick = onClick) { Text(actionLabel) }
                }
            }
        }
    }

    companion object {
        fun runtimePermissions(): List<String> {
            val list = mutableListOf(
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.CALL_PHONE,
                Manifest.permission.SEND_SMS,
                Manifest.permission.READ_SMS,
                Manifest.permission.CAMERA
            )
            if (Build.VERSION.SDK_INT >= 33) list += Manifest.permission.POST_NOTIFICATIONS
            return list
        }

        fun isAccessibilityEnabled(ctx: Context): Boolean {
            val enabled = Settings.Secure.getString(
                ctx.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val id = ComponentName(ctx, AutomationAccessibilityService::class.java).flattenToString()
            return enabled.split(':').any { it.equals(id, ignoreCase = true) }
        }
    }
}
