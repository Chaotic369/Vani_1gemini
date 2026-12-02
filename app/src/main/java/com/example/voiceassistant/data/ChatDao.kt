package com.example.voiceassistant.data
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
@Dao
interface ChatDao {
@Query("SELECT * FROM chat_threads ORDER BY updatedAt DESC")
fun observeThreads(): Flow<List<ChatThreadEntity>>
@Insert(onConflict = OnConflictStrategy.REPLACE)
suspend fun upsertThread(thread: ChatThreadEntity)
@Query("DELETE FROM chat_threads WHERE id = :threadId")
suspend fun deleteThread(threadId: String)
@Query("SELECT * FROM chat_messages WHERE threadId = :threadId ORDER BY timestamp ASC")
fun observeMessages(threadId: String): Flow<List<ChatMessageEntity>>
@Query("SELECT * FROM chat_messages WHERE threadId = :threadId ORDER BY timestamp ASC")
suspend fun getMessages(threadId: String): List<ChatMessageEntity>
@Insert(onConflict = OnConflictStrategy.REPLACE)
suspend fun insertMessage(entity: ChatMessageEntity)
@Query("UPDATE chat_messages SET text = :text, isStreaming = :streaming, provider = :provider, model = :model WHERE id = :id")
suspend fun updateMessage(id: String, text: String, streaming: Boolean, provider: String?, model: String?)
@Query("DELETE FROM chat_messages WHERE threadId = :threadId")
suspend fun clearThread(threadId: String)
}
