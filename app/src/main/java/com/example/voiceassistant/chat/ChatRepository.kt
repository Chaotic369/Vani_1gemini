package com.example.voiceassistant.chat

import com.example.voiceassistant.data.ChatDao
import com.example.voiceassistant.data.ChatMessageEntity
import com.example.voiceassistant.data.ChatThreadEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class ChatRepository(private val chatDao: ChatDao) {

    fun observeThreads(): Flow<List<ChatThreadEntity>> = chatDao.observeThreads()

    fun observeMessages(threadId: String): Flow<List<ChatMessageItem>> {
        return chatDao.observeMessages(threadId).map { list ->
            list.map { e ->
                ChatMessageItem(
                    id = e.id,
                    threadId = e.threadId,
                    role = e.role,
                    text = e.text,
                    timestamp = e.timestamp,
                    isStreaming = e.isStreaming,
                    trace = if (e.traceTier != null && e.traceRoute != null) {
                        ActionTraceSummary(
                            tier = e.traceTier,
                            route = e.traceRoute,
                            target = e.traceTarget.orEmpty(),
                            latencyMs = e.traceLatencyMs ?: 0L,
                            success = e.traceSuccess ?: true
                        )
                    } else {
                        null
                    }
                )
            }
        }
    }

    suspend fun ensureThread(threadId: String, title: String = "Assistant") {
        val now = System.currentTimeMillis()
        chatDao.upsertThread(ChatThreadEntity(id = threadId, title = title, createdAt = now, updatedAt = now))
    }

    suspend fun getRecentHistory(threadId: String, limit: Int = 12): List<ChatMessageEntity> =
        chatDao.getMessages(threadId).takeLast(limit)

    suspend fun appendUserMessage(threadId: String, text: String): String {
        val id = UUID.randomUUID().toString()
        ensureThread(threadId)
        chatDao.insertMessage(
            ChatMessageEntity(
                id = id,
                threadId = threadId,
                role = "user",
                text = text,
                timestamp = System.currentTimeMillis(),
                isStreaming = false
            )
        )
        return id
    }

    suspend fun createStreamingAssistantMessage(threadId: String): String {
        val id = UUID.randomUUID().toString()
        ensureThread(threadId)
        chatDao.insertMessage(
            ChatMessageEntity(
                id = id,
                threadId = threadId,
                role = "assistant",
                text = "",
                timestamp = System.currentTimeMillis(),
                isStreaming = true
            )
        )
        return id
    }

    suspend fun updateStreamingMessage(
        messageId: String,
        text: String,
        provider: String? = null,
        model: String? = null
    ) {
        chatDao.updateMessage(messageId, text, streaming = true, provider = provider, model = model)
    }

    suspend fun finalizeMessage(
        messageId: String,
        text: String,
        provider: String? = null,
        model: String? = null
    ) {
        chatDao.updateMessage(messageId, text, streaming = false, provider = provider, model = model)
    }

    suspend fun appendAssistantMessage(
        threadId: String,
        text: String,
        trace: ActionTraceSummary? = null,
        provider: String? = null,
        model: String? = null
    ): String {
        val id = UUID.randomUUID().toString()
        ensureThread(threadId)
        chatDao.insertMessage(
            ChatMessageEntity(
                id = id,
                threadId = threadId,
                role = "assistant",
                text = text,
                timestamp = System.currentTimeMillis(),
                isStreaming = false,
                provider = provider,
                model = model,
                traceTier = trace?.tier,
                traceRoute = trace?.route,
                traceTarget = trace?.target?.takeIf { it.isNotBlank() },
                traceLatencyMs = trace?.latencyMs,
                traceSuccess = trace?.success
            )
        )
        return id
    }

    suspend fun clearThread(threadId: String) {
        chatDao.clearThread(threadId)
    }
}
