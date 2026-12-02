package com.example.voiceassistant.bridge

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import com.example.voiceassistant.App
import com.example.voiceassistant.service.AutomationAccessibilityService
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Captures a screen bitmap via AccessibilityService (API 30+), respecting [com.example.voiceassistant.security.SensitiveScreenPolicy]. */
class ScreenCapture(private val service: AutomationAccessibilityService) {
    suspend fun capture(): Bitmap? {
        val pkg = service.currentPackage
        if (App.instance.sensitiveScreenPolicy.isScreenBlocked(pkg, service.activeRoot())) {
            return null
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return suspendCancellableCoroutine { cont ->
            service.takeScreenshot(
                Display.DEFAULT_DISPLAY,
                service.mainExecutor,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                        val copy = runCatching {
                            val hw = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                            val bmp = hw?.copy(Bitmap.Config.ARGB_8888, false)
                            hw?.recycle()
                            result.hardwareBuffer.close()
                            bmp
                        }.getOrNull()
                        if (cont.isActive) cont.resume(copy)
                    }

                    override fun onFailure(errorCode: Int) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            )
        }
    }
}
