package com.example.voiceassistant.data
import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
@Database(
entities = [
ChatThreadEntity::class,
ChatMessageEntity::class,
ActionLogEntity::class,
AiLogEntity::class
],
version = 1,
exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
abstract fun chatDao(): ChatDao
abstract fun actionLogDao(): ActionLogDao
abstract fun aiLogDao(): AiLogDao
companion object {
@Volatile
private var INSTANCE: AppDatabase? = null
fun get(context: Context): AppDatabase = getInstance(context)
fun getInstance(context: Context): AppDatabase {
return INSTANCE ?: synchronized(this) {
INSTANCE ?: Room.databaseBuilder(
context.applicationContext,
AppDatabase::class.java,
"voice_assistant.db"
).fallbackToDestructiveMigration().build().also { INSTANCE = it }
}
}
}
}
