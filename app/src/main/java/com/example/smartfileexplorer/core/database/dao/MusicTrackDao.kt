package com.example.smartfileexplorer.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.smartfileexplorer.core.database.entity.MusicTrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MusicTrackDao {

    @Query("SELECT * FROM music_tracks ORDER BY title COLLATE NOCASE ASC")
    fun observeAllTracks(): Flow<List<MusicTrackEntity>>

    @Query("SELECT * FROM music_tracks WHERE trackId = :trackId LIMIT 1")
    suspend fun getTrackById(trackId: String): MusicTrackEntity?

    @Query("SELECT * FROM music_tracks WHERE trackId = :trackId LIMIT 1")
    fun observeTrackById(trackId: String): Flow<MusicTrackEntity?>

    @Query("SELECT * FROM music_tracks")
    suspend fun getAllTracksOnce(): List<MusicTrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tracks: List<MusicTrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(track: MusicTrackEntity)

    @Query("UPDATE music_tracks SET isFavorite = :isFavorite WHERE trackId = :trackId")
    suspend fun setFavorite(trackId: String, isFavorite: Boolean)

    @Query("UPDATE music_tracks SET playCount = playCount + 1, lastPlayedMs = :playedAtMs WHERE trackId = :trackId")
    suspend fun recordPlayback(trackId: String, playedAtMs: Long)

    @Query("DELETE FROM music_tracks WHERE trackId NOT IN (:activeIds)")
    suspend fun deleteTracksNotIn(activeIds: List<String>)

    @Query("DELETE FROM music_tracks WHERE trackId = :trackId")
    suspend fun deleteById(trackId: String)

    @Transaction
    suspend fun syncMediaStoreTracks(freshTracks: List<MusicTrackEntity>, pruneMissingMediaStore: Boolean) {
        val existing = getAllTracksOnce().associateBy { it.trackId }
        val merged = freshTracks.map { fresh ->
            val old = existing[fresh.trackId]
            if (old != null) {
                fresh.copy(
                    isFavorite = old.isFavorite,
                    playCount = old.playCount,
                    lastPlayedMs = old.lastPlayedMs
                )
            } else {
                fresh
            }
        }
        if (merged.isNotEmpty()) {
            upsertAll(merged)
        }
        if (pruneMissingMediaStore) {
            val activeMediaStoreIds = freshTracks.map { it.trackId }.toSet()
            val staleMediaStoreIds = existing.values
                .filter { it.mediaStoreId > 0L && it.trackId !in activeMediaStoreIds }
                .map { it.trackId }
            staleMediaStoreIds.forEach { deleteById(it) }
        }
    }
}
