package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cached_usage")
data class CachedUsageEntity(
    @PrimaryKey val packageName: String,
    val appName: String,
    val foregroundMinutes: Int,
    val dateKey: String,
    val updatedAtMs: Long
)

@Entity(tableName = "local_block_events")
data class BlockEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val packageName: String,
    val appName: String,
    val ruleType: String,
    val reasonDetail: String,
    val timestampMs: Long
)
