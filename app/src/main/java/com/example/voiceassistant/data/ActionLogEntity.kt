   package com.example.voiceassistant.data
import androidx.room.Entity
import androidx.room.PrimaryKey
@Entity(tableName = "action_logs")
data class ActionLogEntity(
@PrimaryKey(autoGenerate = true) val id: Long = 0,
val timestamp: Long,
val source: String,
val utterance: String,
val tier: Int,
val route: String,
val success: Boolean,
val latencyMs: Long,
val detail: String = ""
)
