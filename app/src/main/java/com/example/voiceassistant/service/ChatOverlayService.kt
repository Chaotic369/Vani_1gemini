package com.example.voiceassistant.service

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.voiceassistant.App
import com.example.voiceassistant.R
import com.example.voiceassistant.chat.ChatConsoleViewModel
import com.example.voiceassistant.chat.ui.OverlayChatDrawer
import com.example.voiceassistant.chat.ui.theme.VoiceAssistantTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Floating chat bubble / bottom sheet drawn with SYSTEM_ALERT_WINDOW. The bubble is draggable;
 * tapping expands it into a focusable chat drawer. The overlay hides itself while a sensitive
 * app (per config) is in the foreground.
 */
class ChatOverlayService : LifecycleService(), SavedStateRegistryOwner, ViewModelStoreOwner {

    private val savedStateController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry
    override val viewModelStore: ViewModelStore = ViewModelStore()

    private lateinit var windowManager: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private var composeView: ComposeView? = null

    private var expanded by mutableStateOf(false)
    private var collapsedX = 24
    private var collapsedY = 320

    override fun onCreate() {
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        if (intent?.action == ACTION_HIDE || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        startInForeground()
        if (composeView == null) addOverlay()
        return START_STICKY
    }

    private fun addOverlay() {
        val viewModel = ViewModelProvider(
            this,
            ViewModelProvider.AndroidViewModelFactory.getInstance(application)
        )[ChatConsoleViewModel::class.java]

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = collapsedX
            y = collapsedY
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@ChatOverlayService)
            setViewTreeSavedStateRegistryOwner(this@ChatOverlayService)
            setViewTreeViewModelStoreOwner(this@ChatOverlayService)
            setContent {
                VoiceAssistantTheme {
                    OverlayChatDrawer(
                        viewModel = viewModel,
                        expanded = expanded,
                        onToggle = ::toggle,
                        onDrag = ::drag,
                        onClose = { stopSelf() }
                    )
                }
            }
        }
        composeView = view
        windowManager.addView(view, params)
        monitorSensitiveApps()
    }

    private fun toggle() {
        expanded = !expanded
        if (expanded) {
            collapsedX = params.x
            collapsedY = params.y
            params.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            params.width = WindowManager.LayoutParams.MATCH_PARENT
            params.height = (resources.displayMetrics.heightPixels * 0.6f).toInt()
            params.x = 0
            params.y = 0
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            params.gravity = Gravity.TOP or Gravity.START
            params.width = WindowManager.LayoutParams.WRAP_CONTENT
            params.height = WindowManager.LayoutParams.WRAP_CONTENT
            params.x = collapsedX
            params.y = collapsedY
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        composeView?.let { runCatching { windowManager.updateViewLayout(it, params) } }
    }

    private fun drag(dx: Float, dy: Float) {
        if (expanded) return
        params.x += dx.toInt()
        params.y += dy.toInt()
        composeView?.let { runCatching { windowManager.updateViewLayout(it, params) } }
    }

    private fun monitorSensitiveApps() {
        val app = application as App
        lifecycleScope.launch {
            while (isActive) {
                val hideEnabled = app.configManager.global.chat.hideOverlayOnSensitiveApps
                val pkg = AutomationAccessibilityService.instance?.currentPackage
                val hide = hideEnabled && app.sensitiveScreenPolicy.isSensitive(pkg)
                composeView?.visibility = if (hide) View.GONE else View.VISIBLE
                delay(400)
            }
        }
    }

    private fun startInForeground() {
        val notification: Notification = NotificationCompat.Builder(this, App.CHANNEL_OVERLAY)
            .setSmallIcon(R.drawable.ic_bubble)
            .setContentTitle(getString(R.string.chat_console))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        composeView?.let { runCatching { windowManager.removeView(it) } }
        composeView = null
        viewModelStore.clear()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 1002
        const val ACTION_HIDE = "com.example.voiceassistant.action.HIDE_OVERLAY"

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            ContextCompat.startForegroundService(context, Intent(context, ChatOverlayService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ChatOverlayService::class.java).setAction(ACTION_HIDE))
        }
    }
}
