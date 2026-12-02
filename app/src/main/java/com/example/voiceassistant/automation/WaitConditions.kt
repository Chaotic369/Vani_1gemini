package com.example.voiceassistant.automation

import com.example.voiceassistant.config.WaitSpec
import com.example.voiceassistant.service.AutomationAccessibilityService
import kotlinx.coroutines.delay

object WaitConditions {

    suspend fun await(
        service: AutomationAccessibilityService,
        wait: WaitSpec?,
        defaultTimeoutMs: Long = 3000L,
        startWindowAt: Long = service.lastWindowChangeAt
    ): Boolean {
        wait ?: return true
        val timeout = (wait.timeoutMs ?: defaultTimeoutMs).coerceAtLeast(200L)
        val deadline = System.currentTimeMillis() + timeout
        while (System.currentTimeMillis() < deadline) {
            if (wait.windowChanged && service.lastWindowChangeAt > startWindowAt) {
                delay(180L)
                return true
            }
            val textQuery = wait.textAppeared
            if (!textQuery.isNullOrBlank()) {
                val nodes = NodeTreeDumper.snapshot(service, maxNodes = 120)
                if (nodes.any {
                        it.text?.contains(textQuery, ignoreCase = true) == true ||
                            it.desc?.contains(textQuery, ignoreCase = true) == true
                    }
                ) {
                    return true
                }
            }
            val nodeSpec = wait.nodeExists
            if (nodeSpec != null) {
                val resolved = service.resolver.resolve(nodeSpec)
                if (resolved.node != null) return true
            }
            if (!wait.windowChanged && textQuery.isNullOrBlank() && nodeSpec == null) {
                return true
            }
            delay(120L)
        }
        return false
    }
}
