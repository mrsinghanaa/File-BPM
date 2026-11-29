package com.example.smartfileexplorer.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.smartfileexplorer.core.database.entity.BpmAnalysisEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BpmAnalysisDao {

    @Query("SELECT * FROM bpm_analyses")
    fun observeAllAnalyses(): Flow<List<BpmAnalysisEntity>>

    @Query("SELECT * FROM bpm_analyses WHERE trackId = :trackId LIMIT 1")
    fun observeByTrackId(trackId: String): Flow<BpmAnalysisEntity?>

    @Query("SELECT * FROM bpm_analyses WHERE trackId = :trackId LIMIT 1")
    suspend fun getByTrackId(trackId: String): BpmAnalysisEntity?

    @Query("SELECT * FROM bpm_analyses")
    suspend fun getAllOnce(): List<BpmAnalysisEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(analysis: BpmAnalysisEntity): Long

    @Query("DELETE FROM bpm_analyses WHERE trackId = :trackId")
    suspend fun deleteByTrackId(trackId: String)

    @Query("DELETE FROM bpm_analyses")
    suspend fun clearAll()
}
