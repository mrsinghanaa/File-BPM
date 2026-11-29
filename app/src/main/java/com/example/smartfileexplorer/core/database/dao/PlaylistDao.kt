package com.example.smartfileexplorer.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.smartfileexplorer.core.database.entity.MusicTrackEntity
import com.example.smartfileexplorer.core.database.entity.PlaylistEntity
import com.example.smartfileexplorer.core.database.entity.PlaylistTrackEntity
import kotlinx.coroutines.flow.Flow

data class PlaylistWithCount(
    val playlistId: Long,
    val name: String,
    val createdAtMs: Long,
    val isBpmGenerated: Boolean,
    val minBpm: Int?,
    val maxBpm: Int?,
    val trackCount: Int
)

@Dao
interface PlaylistDao {

    @Query(
        """
        SELECT p.*, COUNT(pt.trackId) AS trackCount
        FROM playlists p
        LEFT JOIN playlist_tracks pt ON p.playlistId = pt.playlistId
        GROUP BY p.playlistId
        ORDER BY p.createdAtMs DESC
        """
    )
    fun observePlaylistsWithCounts(): Flow<List<PlaylistWithCount>>

    @Query("SELECT * FROM playlists WHERE playlistId = :playlistId LIMIT 1")
    fun observePlaylist(playlistId: Long): Flow<PlaylistEntity?>

    @Query(
        """
        SELECT mt.* FROM music_tracks mt
        INNER JOIN playlist_tracks pt ON mt.trackId = pt.trackId
        WHERE pt.playlistId = :playlistId
        ORDER BY pt.position ASC
        """
    )
    fun observePlaylistTracks(playlistId: Long): Flow<List<MusicTrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistTracks(items: List<PlaylistTrackEntity>)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun getNextPosition(playlistId: Long): Int

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String)

    @Query("DELETE FROM playlists WHERE playlistId = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Transaction
    suspend fun addTracksToPlaylist(playlistId: Long, trackIds: List<String>) {
        var pos = getNextPosition(playlistId)
        val entries = trackIds.map { trackId ->
            PlaylistTrackEntity(playlistId = playlistId, trackId = trackId, position = pos++)
        }
        if (entries.isNotEmpty()) {
            insertPlaylistTracks(entries)
        }
    }
}
