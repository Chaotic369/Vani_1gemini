package com.example.voiceassistant.device

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.voiceassistant.service.AutomationAccessibilityService

class SystemActions(private val context: Context) {
    private var torchEnabled = false

    fun run(actionName: String, args: Map<String, String> = emptyMap()): Boolean {
        val svc = AutomationAccessibilityService.instance
        return when (actionName.lowercase()) {
            "screenshot" -> svc?.performGlobal("TAKE_SCREENSHOT") ?: false
            "screen_off", "lock_screen" -> lockScreen(svc)
            "flashlight" -> when (args["state"]?.lowercase()) {
                "on" -> setFlashlight(true)
                "off" -> setFlashlight(false)
                else -> toggleFlashlight()
            }
            "flashlight_on" -> setFlashlight(true)
            "flashlight_off" -> setFlashlight(false)
            "flashlight_toggle" -> toggleFlashlight()
            "quick_settings" -> openQuickSettings(svc)
            "volume" -> {
                val delta = args["delta"]?.toIntOrNull() ?: 0
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val dir = when {
                    delta > 0 -> AudioManager.ADJUST_RAISE
                    delta < 0 -> AudioManager.ADJUST_LOWER
                    else -> AudioManager.ADJUST_SAME
                }
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
                true
            }
            else -> false
        }
    }

    fun webSearch(query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return false
        val uri = Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun setFlashlight(enabled: Boolean): Boolean {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cm.cameraIdList.firstOrNull() ?: return false
            cm.setTorchMode(cameraId, enabled)
            torchEnabled = enabled
            true
        } catch (_: Exception) {
            false
        }
    }

    fun toggleFlashlight(): Boolean = setFlashlight(!torchEnabled)

    fun performGlobal(service: AccessibilityService?, actionId: Int): Boolean {
        if (service == null) return false
        return try {
            service.performGlobalAction(actionId)
        } catch (_: Exception) {
            false
        }
    }

    fun openQuickSettings(service: AccessibilityService?): Boolean {
        return if (service != null) {
            performGlobal(service, AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
        } else {
            val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    fun lockScreen(service: AccessibilityService?): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && service != null) {
            return performGlobal(service, AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
        }
        return false
    }
}
