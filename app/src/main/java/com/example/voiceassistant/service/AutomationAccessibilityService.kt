package com.example.voiceassistant.service

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.voiceassistant.automation.ActionDispatcher
import com.example.voiceassistant.automation.GestureHelper
import com.example.voiceassistant.automation.NumberedOverlay
import com.example.voiceassistant.automation.PopupDismisser
import com.example.voiceassistant.automation.SelectorResolver
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** Lightweight copy of an accessibility event for wait-conditions and logging. */
data class UiEvent(val type: Int, val pkg: String?, val text: String, val at: Long)

/**
 * Hosts the accessibility tree access, global actions and gesture dispatch. All heavier logic
 * (selector resolution, overlays, dispatching) lives in the automation package and uses this
 * service as its handle onto the system.
 */
class AutomationAccessibilityService : AccessibilityService() {

    val gestures: GestureHelper by lazy { GestureHelper(this) }
    val dispatcher: ActionDispatcher by lazy { ActionDispatcher(this) }
    val overlay: NumberedOverlay by lazy { NumberedOverlay(this) }
    val resolver: SelectorResolver by lazy { SelectorResolver(this) }
    private val popups: PopupDismisser by lazy { PopupDismisser(this) }

    @Volatile var currentPackage: String? = null
        private set

    @Volatile var lastWindowChangeAt: Long = 0L
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString()

        if (pkg != null && pkg != packageName) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                currentPackage = pkg
                lastWindowChangeAt = SystemClock.uptimeMillis()
                runCatching { popups.onWindowChanged(pkg) }
            }
        }

        val text = runCatching { event.text.joinToString(" ") { it?.toString().orEmpty() } }.getOrDefault("")
        _events.tryEmit(UiEvent(event.eventType, pkg, text, SystemClock.uptimeMillis()))
    }

    override fun onInterrupt() {
        // Nothing to clean up; automation is cooperative.
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        runCatching { overlay.hide() }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    /** Root of the active window, or null if unavailable. Callers must not recycle on API 33+. */
    fun activeRoot(): AccessibilityNodeInfo? = rootInActiveWindow

    /** Roots of all interactive windows (dialogs, IME, popups) with the active window first. */
    fun allRoots(): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { roots += it }
        runCatching {
            windows.orEmpty().forEach { w ->
                val r = w.root
                if (r != null && roots.none { it == r }) roots += r
            }
        }
        return roots
    }

    fun displayMetrics(): DisplayMetrics = resources.displayMetrics

    /** Performs a named global action: HOME, BACK, RECENTS, NOTIFICATIONS, QUICK_SETTINGS, POWER_DIALOG, TAKE_SCREENSHOT, LOCK_SCREEN. */
    fun performGlobal(name: String): Boolean = when (name.uppercase()) {
        "HOME" -> performGlobalAction(GLOBAL_ACTION_HOME)
        "BACK" -> performGlobalAction(GLOBAL_ACTION_BACK)
        "RECENTS" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
        "NOTIFICATIONS" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        "QUICK_SETTINGS" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        "POWER_DIALOG" -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
        "TAKE_SCREENSHOT" -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
        "LOCK_SCREEN" -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        else -> false
    }

    companion object {
        @Volatile
        var instance: AutomationAccessibilityService? = null
            internal set

        private val _events = MutableSharedFlow<UiEvent>(
            extraBufferCapacity = 64,
            onBufferOverflow = BufferOverflow.DROP_OLDEST
        )
        val events: SharedFlow<UiEvent> get() = _events
    }
}
