package com.example.voiceassistant

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.example.voiceassistant.ai.AiCallLogger
import com.example.voiceassistant.ai.AiOrchestrator
import com.example.voiceassistant.config.ConfigManager
import com.example.voiceassistant.data.AppDatabase
import com.example.voiceassistant.device.AliasManager
import com.example.voiceassistant.router.ExecutionRouter
import com.example.voiceassistant.security.ConfirmationManager
import com.example.voiceassistant.security.SafetyGuard
import com.example.voiceassistant.security.SensitiveScreenPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application class. Acts as a tiny service locator so that services, activities and
 * view models share one config manager, one database, one AI orchestrator and one router.
 */
class App : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val configManager: ConfigManager by lazy { ConfigManager(this) }
    val database: AppDatabase by lazy { AppDatabase.get(this) }
    val aiLogger: AiCallLogger by lazy { AiCallLogger(database.aiLogDao()) }
    val aiOrchestrator: AiOrchestrator by lazy { AiOrchestrator(configManager, aiLogger) }
    val sensitiveScreenPolicy: SensitiveScreenPolicy by lazy { SensitiveScreenPolicy(configManager) }
    val safetyGuard: SafetyGuard by lazy { SafetyGuard(configManager) }
    val confirmationManager: ConfirmationManager by lazy { ConfirmationManager() }
    val aliasManager: AliasManager by lazy { AliasManager(this) }
    val executionRouter: ExecutionRouter by lazy { ExecutionRouter(this) }

    override fun onCreate() {
        super.onCreate()
        instance = this
        createChannels()
        appScope.launch { configManager.load() }
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ASSISTANT,
                getString(R.string.notification_channel_assistant),
                NotificationManager.IMPORTANCE_LOW
            )
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_OVERLAY,
                getString(R.string.notification_channel_overlay),
                NotificationManager.IMPORTANCE_MIN
            )
        )
    }

    companion object {
        const val CHANNEL_ASSISTANT = "assistant_listening"
        const val CHANNEL_OVERLAY = "chat_overlay"

        lateinit var instance: App
            private set
    }
}
