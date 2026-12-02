package com.example.voiceassistant.chat
data class ActionTraceSummary(
val tier: Int,
val route: String,
val target: String = "",
val latencyMs: Long = 0L,
val success: Boolean = true
)
data class PendingActionConfirmation(
val id: String,
val actionType: String,
val description: String,
val payloadJson: String
)
data class ChatMessageItem(
val id: String,
val threadId: String,
val role: String,
val text: String,
val timestamp: Long,
val isStreaming: Boolean = false,
val trace: ActionTraceSummary? = null
)
