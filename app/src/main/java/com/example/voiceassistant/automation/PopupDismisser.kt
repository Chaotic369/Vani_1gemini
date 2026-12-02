package com.example.voiceassistant.automation

import android.view.accessibility.AccessibilityNodeInfo
import com.example.voiceassistant.App
import com.example.voiceassistant.service.AutomationAccessibilityService

class PopupDismisser(private val service: AutomationAccessibilityService) {

    fun onWindowChanged(pkg: String) {
        val appCfg = runCatching { App.instance.configManager.appEntryForPackage(pkg)?.second }.getOrNull()
        val configured = appCfg?.behavior?.popupDismiss.orEmpty()
        if (configured.isEmpty()) return
        tryDismissPopup(service.activeRoot(), configured)
    }

    fun tryDismissPopup(root: AccessibilityNodeInfo?, extraTexts: List<String> = emptyList()): Boolean {
        if (root == null || extraTexts.isEmpty()) return false
        val targets = extraTexts.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (targets.isEmpty()) return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val txt = (node.text ?: "").toString().trim().lowercase()
            val desc = (node.contentDescription ?: "").toString().trim().lowercase()
            val hit = targets.any { t ->
                (txt.isNotEmpty() && (txt == t || txt.startsWith("$t "))) ||
                    (desc.isNotEmpty() && (desc == t || desc.startsWith("$t ")))
            }
            if (node.isClickable && hit && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return false
    }
}
