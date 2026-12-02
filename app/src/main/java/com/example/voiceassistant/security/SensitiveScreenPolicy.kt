package com.example.voiceassistant.security

import android.view.accessibility.AccessibilityNodeInfo
import com.example.voiceassistant.config.ConfigManager

/**
 * Enforces privacy boundaries: sensitive apps ("sendScreenToAI": "never") and password/PIN screens
 * are never transmitted to AI endpoints, never captured for OCR, and hide the floating overlay.
 */
class SensitiveScreenPolicy(private val configManager: ConfigManager) {
    private val hardSensitivePackages = setOf(
        "com.phonepe.app",
        "com.google.android.apps.nbu.paisa.user",
        "net.one97.paytm",
        "com.android.settings"
    )

    fun isSensitive(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        if (pkg in hardSensitivePackages) return true
        val appCfg = configManager.appEntryForPackage(pkg)?.second
        return appCfg?.security?.sendScreenToAI.equals("never", ignoreCase = true)
    }

    fun canSendScreenToAi(pkg: String?, isError: Boolean = false): Boolean {
        if (isSensitive(pkg)) return false
        val appCfg = configManager.appEntryForPackage(pkg)?.second
        val policy = appCfg?.security?.sendScreenToAI
            ?: configManager.global.chat.sendScreenToAiDefault
        return when (policy.lowercase()) {
            "never" -> false
            "always" -> true
            "on_error_only" -> isError
            else -> isError
        }
    }

    fun isScreenBlocked(pkg: String?, root: AccessibilityNodeInfo?): Boolean {
        if (isSensitive(pkg)) return true
        if (root == null) return false
        val appCfg = configManager.appEntryForPackage(pkg)?.second
        val hints = appCfg?.security?.blockedScreenHints.orEmpty()
        return hasSensitiveNode(root, hints)
    }

    private fun hasSensitiveNode(node: AccessibilityNodeInfo, hints: List<String>): Boolean {
        if (node.isPassword) return true
        val text = (node.text ?: "").toString()
        val desc = (node.contentDescription ?: "").toString()
        if (hints.any { h -> text.contains(h, ignoreCase = true) || desc.contains(h, ignoreCase = true) }) {
            return true
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child ->
                if (hasSensitiveNode(child, hints)) return true
            }
        }
        return false
    }
}
