package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FosteraDao {
    @Query("SELECT * FROM cached_usage WHERE dateKey = :dateKey ORDER BY foregroundMinutes DESC")
    fun observeUsageForDate(dateKey: String): Flow<List<CachedUsageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUsage(items: List<CachedUsageEntity>)

    @Query("DELETE FROM cached_usage WHERE dateKey != :currentDateKey")
    suspend fun purgeOldUsage(currentDateKey: String)

    @Insert
    suspend fun insertBlockEvent(event: BlockEventEntity)

    @Query("SELECT * FROM local_block_events ORDER BY timestampMs DESC LIMIT 30")
    fun observeRecentBlockEvents(): Flow<List<BlockEventEntity>>

    @Query("SELECT COUNT(*) FROM local_block_events WHERE timestampMs >= :sinceMs")
    suspend fun countBlockEventsSince(sinceMs: Long): Int
}
