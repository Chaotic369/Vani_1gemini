package com.example.voiceassistant.data
import androidx.room.Entity
import androidx.room.PrimaryKey
@Entity(tableName = "ai_logs")
data class AiLogEntity(
@PrimaryKey(autoGenerate = true) val id: Long = 0,
val timestamp: Long,
val mode: String,
val pool: String,
val provider: String,
val model: String,
val latencyMs: Long,
val status: String,
val fallbackCount: Int
)
