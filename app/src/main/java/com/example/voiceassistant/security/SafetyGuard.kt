package com.example.voiceassistant.security

import android.view.accessibility.AccessibilityNodeInfo
import com.example.voiceassistant.config.AppConfig
import com.example.voiceassistant.config.ConfigManager

/** Enforces confirmation rules, hard payment/PIN barriers, and password/OTP autofill bans. */
class SafetyGuard(private val configManager: ConfigManager) {
    fun requiresConfirmation(risk: String?, appCfg: AppConfig?): Boolean {
        if (risk.isNullOrBlank() || risk.equals("none", ignoreCase = true)) return false
        val r = risk.lowercase()
        val globalList = configManager.global.safety.requireConfirmation.map { it.lowercase() }
        val appList = appCfg?.security?.confirm.orEmpty().map { it.lowercase() }
        return r in globalList || r in appList
    }

    fun riskFromText(label: String): String? {
        val t = label.trim().lowercase()
        if (t.isEmpty()) return null
        return when {
            t.contains("pay ") || t == "pay" || t.contains("send money") || t.contains("transfer") -> "pay"
            t.contains("delete") || t.contains("remove") || t.contains("erase") -> "delete"
            t == "send" || t.startsWith("send ") -> "send"
            t.startsWith("call ") || t == "call" -> "call"
            else -> null
        }
    }

    fun isSensitiveInput(node: AccessibilityNodeInfo?): Boolean {
        node ?: return false
        if (node.isPassword) return true
        val cls = node.className?.toString().orEmpty()
        val id = node.viewIdResourceName.orEmpty().lowercase()
        val hint = (node.hintText ?: node.contentDescription ?: "").toString().lowercase()
        val blockedClasses = configManager.global.safety.blockedInputClasses
        if (blockedClasses.any { cls.contains(it, ignoreCase = true) }) return true
        val neverFill = configManager.global.safety.neverAutofill
        return neverFill.any { tok -> id.contains(tok, ignoreCase = true) || hint.contains(tok, ignoreCase = true) }
    }

    fun isBlockedScreen(root: AccessibilityNodeInfo?, appCfg: AppConfig?): String? {
        root ?: return null
        val hints = appCfg?.security?.blockedScreenHints.orEmpty()
        if (hints.isEmpty()) return null
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            val txt = (n.text ?: "").toString()
            val desc = (n.contentDescription ?: "").toString()
            for (h in hints) {
                if (txt.contains(h, ignoreCase = true) || desc.contains(h, ignoreCase = true)) {
                    return "Blocked at sensitive screen ($h). Please complete this step yourself."
                }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
        }
        return null
    }
}
