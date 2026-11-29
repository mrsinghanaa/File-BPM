package com.example.smartfileexplorer.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartfileexplorer.core.datastore.SettingsDataStore
import com.example.smartfileexplorer.core.permissions.PermissionManager
import com.example.smartfileexplorer.domain.model.MusicTrack
import com.example.smartfileexplorer.domain.model.Playlist
import com.example.smartfileexplorer.domain.repository.MusicRepository
import com.example.smartfileexplorer.domain.repository.PlaylistRepository
import com.example.smartfileexplorer.services.analysis.BatchAnalysisCoordinator
import com.example.smartfileexplorer.services.playback.PlaybackController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MusicCategory(val label: String) {
    ALL_SONGS("All Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    FOLDERS("Folders"),
    RECENTLY_PLAYED("Recently Played"),
    RECENTLY_ADDED("Recently Added"),
    FAVORITES("Favorites"),
    PLAYLISTS("Playlists"),
    BPM_ANALYZED("BPM Analyzed"),
    NOT_ANALYZED("Not Analyzed")
}

data class MusicUiState(
    val tracks: List<MusicTrack> = emptyList(),
    val filteredTracks: List<MusicTrack> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val selectedCategory: MusicCategory = MusicCategory.ALL_SONGS,
    val selectedGroupFilter: String? = null,
    val searchQuery: String = "",
    val selectedTrackIds: Set<String> = emptySet(),
    val hasAudioPermission: Boolean = false,
    val isRefreshing: Boolean = false,
    val statusMessage: String? = null
)

class MusicViewModel(
    private val musicRepository: MusicRepository,
    private val playlistRepository: PlaylistRepository,
    private val permissionManager: PermissionManager,
    private val settingsDataStore: SettingsDataStore,
    private val playbackController: PlaybackController,
    private val batchCoordinator: BatchAnalysisCoordinator
) : ViewModel() {

    private val selectedCategory = MutableStateFlow(MusicCategory.ALL_SONGS)
    private val selectedGroup = MutableStateFlow<String?>(null)
    private val searchQuery = MutableStateFlow("")
    private val selectedTrackIds = MutableStateFlow<Set<String>>(emptySet())
    private val isRefreshing = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val hasAudioPermission = MutableStateFlow(permissionManager.hasAudioPermission())

    private var autoAnalyzeCheckedIds = emptySet<String>()

    val uiState: StateFlow<MusicUiState> = combine(
        musicRepository.observeAllTracksWithBpm(),
        playlistRepository.observePlaylists(),
        selectedCategory,
        selectedGroup,
        searchQuery,
        selectedTrackIds,
        isRefreshing,
        statusMessage,
        hasAudioPermission
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        val tracks = args[0] as List<MusicTrack>
        @Suppress("UNCHECKED_CAST")
        val playlists = args[1] as List<Playlist>
        val cat = args[2] as MusicCategory
        val group = args[3] as String?
        val query = args[4] as String
        @Suppress("UNCHECKED_CAST")
        val selIds = args[5] as Set<String>
        val refreshing = args[6] as Boolean
        val message = args[7] as String?
        val hasPerm = args[8] as Boolean

        val qLower = query.trim().lowercase()
        val byCat = when (cat) {
            MusicCategory.ALL_SONGS -> tracks
            MusicCategory.ALBUMS -> if (group != null) tracks.filter { it.album == group } else tracks
            MusicCategory.ARTISTS -> if (group != null) tracks.filter { it.artist == group } else tracks
            MusicCategory.FOLDERS -> if (group != null) tracks.filter { it.folderPath == group } else tracks
            MusicCategory.RECENTLY_PLAYED -> tracks.filter { it.lastPlayedMs > 0L }.sortedByDescending { it.lastPlayedMs }
            MusicCategory.RECENTLY_ADDED -> tracks.sortedByDescending { it.dateAddedMs }
            MusicCategory.FAVORITES -> tracks.filter { it.isFavorite }
            MusicCategory.PLAYLISTS -> tracks
            MusicCategory.BPM_ANALYZED -> tracks.filter { it.bpmAnalysis != null && it.bpmAnalysis.primaryBpm > 0f }
            MusicCategory.NOT_ANALYZED -> tracks.filter { it.bpmAnalysis == null }
        }

        val filtered = if (qLower.isEmpty()) {
            byCat
        } else {
            byCat.filter {
                it.title.lowercase().contains(qLower) ||
                    it.artist.lowercase().contains(qLower) ||
                    it.album.lowercase().contains(qLower)
            }
        }

        MusicUiState(
            tracks = tracks,
            filteredTracks = filtered,
            playlists = playlists,
            selectedCategory = cat,
            selectedGroupFilter = group,
            searchQuery = query,
            selectedTrackIds = selIds,
            hasAudioPermission = hasPerm,
            isRefreshing = refreshing,
            statusMessage = message
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MusicUiState())

    init {
        refreshLibrary()
        observeOptInAutoAnalysis()
    }

    private fun observeOptInAutoAnalysis() {
        viewModelScope.launch {
            combine(
                musicRepository.observeAllTracksWithBpm(),
                settingsDataStore.settingsFlow
            ) { tracks, settings ->
                Pair(tracks, settings.autoAnalyzeNewTracks)
            }.collect { (tracks, autoEnabled) ->
                if (autoEnabled) {
                    val unanalyzedNew = tracks.filter {
                        it.bpmAnalysis == null && it.trackId !in autoAnalyzeCheckedIds
                    }
                    if (unanalyzedNew.isNotEmpty()) {
                        autoAnalyzeCheckedIds = autoAnalyzeCheckedIds + unanalyzedNew.map { it.trackId }
                        batchCoordinator.enqueueTracks(unanalyzedNew)
                    }
                }
            }
        }
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            hasAudioPermission.value = permissionManager.hasAudioPermission()
            isRefreshing.value = true
            musicRepository.refreshMusicLibrary()
            isRefreshing.value = false
        }
    }

    fun importAudioFile(uri: Uri, onImported: (MusicTrack) -> Unit = {}) {
        viewModelScope.launch {
            val imported = musicRepository.importAudioUri(uri)
            if (imported != null) {
                statusMessage.value = "Imported '${imported.title}'"
                onImported(imported)
            } else {
                statusMessage.value = "Unable to read audio metadata from file"
            }
        }
    }

    fun selectCategory(category: MusicCategory) {
        selectedCategory.value = category
        selectedGroup.value = null
        selectedTrackIds.value = emptySet()
    }

    fun selectGroup(groupName: String?) {
        selectedGroup.value = groupName
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun toggleTrackSelection(trackId: String) {
        selectedTrackIds.update { set ->
            if (trackId in set) set - trackId else set + trackId
        }
    }

    fun clearSelection() {
        selectedTrackIds.value = emptySet()
    }

    fun selectAllVisible() {
        selectedTrackIds.value = uiState.value.filteredTracks.map { it.trackId }.toSet()
    }

    fun toggleFavorite(track: MusicTrack) {
        viewModelScope.launch {
            musicRepository.setFavorite(track.trackId, !track.isFavorite)
        }
    }

    fun playTrack(track: MusicTrack, listContext: List<MusicTrack>) {
        val queue = listContext.ifEmpty { listOf(track) }
        val idx = queue.indexOfFirst { it.trackId == track.trackId }.coerceAtLeast(0)
        playbackController.playQueue(queue, idx)
    }

    fun addToQueue(track: MusicTrack) {
        playbackController.addToQueue(track)
        statusMessage.value = "Added '${track.title}' to queue"
    }

    fun createPlaylist(name: String, trackIds: List<String> = emptyList()) {
        if (name.isBlank()) return
        viewModelScope.launch {
            playlistRepository.createPlaylist(name = name.trim(), trackIds = trackIds)
            statusMessage.value = "Playlist '$name' created"
            selectedTrackIds.value = emptySet()
        }
    }

    fun addTracksToPlaylist(playlistId: Long, trackIds: List<String>) {
        viewModelScope.launch {
            playlistRepository.addTracksToPlaylist(playlistId, trackIds)
            statusMessage.value = "Added ${trackIds.size} track(s) to playlist"
            selectedTrackIds.value = emptySet()
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            playlistRepository.deletePlaylist(playlistId)
            statusMessage.value = "Playlist removed"
        }
    }

    fun enqueueSelectedForBpmAnalysis() {
        val selected = uiState.value.tracks.filter { it.trackId in selectedTrackIds.value }
        if (selected.isNotEmpty()) {
            batchCoordinator.enqueueTracks(selected, forceReanalyze = true)
            selectedTrackIds.value = emptySet()
            statusMessage.value = "Queued ${selected.size} track(s) for BPM analysis"
        }
    }

    fun enqueueAllUnanalyzed() {
        val unanalyzed = uiState.value.tracks.filter { it.bpmAnalysis == null }
        if (unanalyzed.isNotEmpty()) {
            batchCoordinator.enqueueTracks(unanalyzed)
            statusMessage.value = "Queued ${unanalyzed.size} unanalyzed track(s)"
        }
    }

    fun consumeStatusMessage() {
        statusMessage.value = null
    }
}
