package com.example.voiceassistant.data
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
@Dao
interface AiLogDao {
@Insert
suspend fun insert(entry: AiLogEntity)
@Query("SELECT * FROM ai_logs ORDER BY timestamp DESC LIMIT :limit")
fun observeRecent(limit: Int = 100): Flow<List<AiLogEntity>>
}
