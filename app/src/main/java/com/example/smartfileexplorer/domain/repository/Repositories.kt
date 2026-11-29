package com.example.smartfileexplorer.domain.repository

import android.net.Uri
import com.example.smartfileexplorer.core.datastore.FileSortOption
import com.example.smartfileexplorer.domain.model.BpmAnalysis
import com.example.smartfileexplorer.domain.model.FileCategory
import com.example.smartfileexplorer.domain.model.FileItem
import com.example.smartfileexplorer.domain.model.FileSearchFilter
import com.example.smartfileexplorer.domain.model.MusicTrack
import com.example.smartfileexplorer.domain.model.Playlist
import com.example.smartfileexplorer.domain.model.StorageCleanupReport
import com.example.smartfileexplorer.domain.model.StorageSummary
import kotlinx.coroutines.flow.Flow

data class BrowseLocation(
    val id: String,
    val title: String,
    val uriString: String,
    val path: String,
    val isSafTree: Boolean
)

interface FileRepository {
    suspend fun getStorageSummary(): StorageSummary
    suspend fun getAccessibleRoots(): List<BrowseLocation>
    suspend fun listDirectory(location: BrowseLocation, sortOption: FileSortOption): List<FileItem>
    suspend fun searchFiles(filter: FileSearchFilter, sortOption: FileSortOption): List<FileItem>
    suspend fun getFilesByCategory(category: FileCategory, sortOption: FileSortOption): List<FileItem>
    suspend fun analyzeStorageCleanup(): StorageCleanupReport
    suspend fun createFolder(parent: BrowseLocation, folderName: String): Result<FileItem>
    suspend fun renameItem(item: FileItem, newName: String): Result<FileItem>
    suspend fun copyItems(items: List<FileItem>, destination: BrowseLocation): Result<Int>
    suspend fun moveItems(items: List<FileItem>, destination: BrowseLocation): Result<Int>
    suspend fun deleteItems(items: List<FileItem>): Result<Int>
    fun getShareUri(item: FileItem): Uri?
}

interface MusicRepository {
    fun observeAllTracksWithBpm(): Flow<List<MusicTrack>>
    fun observeTrackWithBpm(trackId: String): Flow<MusicTrack?>
    suspend fun refreshMusicLibrary(): Int
    suspend fun importAudioUri(uri: Uri): MusicTrack?
    suspend fun setFavorite(trackId: String, isFavorite: Boolean)
    suspend fun recordPlayback(trackId: String)
    suspend fun getTrackById(trackId: String): MusicTrack?
}

interface BpmRepository {
    fun observeAllAnalyses(): Flow<List<BpmAnalysis>>
    fun observeAnalysisForTrack(trackId: String): Flow<BpmAnalysis?>
    suspend fun analyzeTrack(
        track: MusicTrack,
        forceReanalyze: Boolean = false,
        onProgress: (Float) -> Unit = {}
    ): Result<BpmAnalysis>
    suspend fun saveAnalysis(analysis: BpmAnalysis)
    suspend fun deleteAnalysis(trackId: String)
    suspend fun clearAllAnalyses()
    suspend fun exportAnalysesAsJson(): String
    suspend fun exportAnalysesAsCsv(): String
}

interface PlaylistRepository {
    fun observePlaylists(): Flow<List<Playlist>>
    fun observePlaylist(playlistId: Long): Flow<Playlist?>
    fun observePlaylistTracks(playlistId: Long): Flow<List<MusicTrack>>
    suspend fun createPlaylist(
        name: String,
        trackIds: List<String> = emptyList(),
        isBpmGenerated: Boolean = false,
        minBpm: Int? = null,
        maxBpm: Int? = null
    ): Long
    suspend fun addTracksToPlaylist(playlistId: Long, trackIds: List<String>)
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String)
    suspend fun deletePlaylist(playlistId: Long)
}
