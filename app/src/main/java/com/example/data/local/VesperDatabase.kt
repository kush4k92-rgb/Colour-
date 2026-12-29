package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ChatSessionEntity::class,
        ChatMessageEntity::class,
        ProviderConfigEntity::class,
        PinnedModelEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class VesperDatabase : RoomDatabase() {
    abstract fun vesperDao(): VesperDao

    companion object {
        @Volatile
        private var INSTANCE: VesperDatabase? = null

        fun getInstance(context: Context): VesperDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VesperDatabase::class.java,
                    "vesper_database.db",
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
