package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatTargetDao {
    @Query("SELECT * FROM chat_targets ORDER BY lastTimestamp DESC")
    fun getAllTargetsFlow(): Flow<List<ChatTargetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTargets(targets: List<ChatTargetEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTarget(target: ChatTargetEntity)

    @Query("DELETE FROM chat_targets")
    suspend fun clearAllTargets()
}
