package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [CachedUsageEntity::class, BlockEventEntity::class],
    version = 1,
    exportSchema = false
)
abstract class FosteraDatabase : RoomDatabase() {
    abstract fun fosteraDao(): FosteraDao

    companion object {
        @Volatile
        private var INSTANCE: FosteraDatabase? = null

        fun getInstance(context: Context): FosteraDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FosteraDatabase::class.java,
                    "fostera_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
