package com.example.voiceassistant.data
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
@Dao
interface ActionLogDao {
@Insert
suspend fun insert(entry: ActionLogEntity)
@Query("SELECT * FROM action_logs ORDER BY timestamp DESC LIMIT :limit")
fun observeRecent(limit: Int = 100): Flow<List<ActionLogEntity>>
@Query("DELETE FROM action_logs")
suspend fun clearAll()
}
