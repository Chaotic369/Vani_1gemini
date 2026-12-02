package com.example.voiceassistant.data
import androidx.room.Entity
import androidx.room.PrimaryKey
@Entity(tableName = "chat_threads")
data class ChatThreadEntity(
@PrimaryKey val id: String,
val title: String,
val createdAt: Long,
val updatedAt: Long
)
@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
@PrimaryKey val id: String,
val threadId: String,
val role: String,
val text: String,
val timestamp: Long,
val isStreaming: Boolean = false,
val provider: String? = null,
val model: String? = null,
val traceTier: Int? = null,
val traceRoute: String? = null,
val traceTarget: String? = null,
val traceLatencyMs: Long? = null,
val traceSuccess: Boolean? = null
)
