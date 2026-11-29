package com.example.smartfileexplorer.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartfileexplorer.core.datastore.CustomTempoRange
import com.example.smartfileexplorer.core.datastore.SettingsDataStore
import com.example.smartfileexplorer.domain.model.MusicTrack
import com.example.smartfileexplorer.domain.model.TempoBracket
import com.example.smartfileexplorer.domain.repository.BpmRepository
import com.example.smartfileexplorer.domain.repository.MusicRepository
import com.example.smartfileexplorer.domain.repository.PlaylistRepository
import com.example.smartfileexplorer.services.analysis.BatchAnalysisCoordinator
import com.example.smartfileexplorer.services.playback.PlaybackController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class BpmSortOrder(val label: String) {
    BPM_ASC("BPM: Low to High"),
    BPM_DESC("BPM: High to Low"),
    CONFIDENCE_DESC("Confidence: Highest"),
    TITLE_ASC("Title: A-Z")
}

data class BpmLibraryUiState(
    val analyzedTracks: List<MusicTrack> = emptyList(),
    val filteredTracks: List<MusicTrack> = emptyList(),
    val allArtists: List<String> = emptyList(),
    val allAlbums: List<String> = emptyList(),
    val customRanges: List<CustomTempoRange> = emptyList(),
    val selectedBracket: TempoBracket = TempoBracket.ALL,
    val selectedCustomRange: CustomTempoRange? = null,
    val minBpmFilter: Int = 40,
    val maxBpmFilter: Int = 240,
    val minConfidenceFilter: Float = 0f,
    val selectedArtist: String? = null,
    val selectedAlbum: String? = null,
    val searchQuery: String = "",
    val sortOrder: BpmSortOrder = BpmSortOrder.BPM_ASC,
    val similarToTrack: MusicTrack? = null,
    val statusMessage: String? = null
)

class BpmLibraryViewModel(
    private val musicRepository: MusicRepository,
    private val bpmRepository: BpmRepository,
    private val playlistRepository: PlaylistRepository,
    private val settingsDataStore: SettingsDataStore,
    private val playbackController: PlaybackController,
    private val batchCoordinator: BatchAnalysisCoordinator
) : ViewModel() {

    private val selectedBracket = MutableStateFlow(TempoBracket.ALL)
    private val selectedCustomRange = MutableStateFlow<CustomTempoRange?>(null)
    private val minBpm = MutableStateFlow(40)
    private val maxBpm = MutableStateFlow(240)
    private val minConfidence = MutableStateFlow(0f)
    private val selectedArtist = MutableStateFlow<String?>(null)
    private val selectedAlbum = MutableStateFlow<String?>(null)
    private val searchQuery = MutableStateFlow("")
    private val sortOrder = MutableStateFlow(BpmSortOrder.BPM_ASC)
    private val similarToTrack = MutableStateFlow<MusicTrack?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<BpmLibraryUiState> = combine(
        musicRepository.observeAllTracksWithBpm(),
        settingsDataStore.settingsFlow,
        selectedBracket,
        selectedCustomRange,
        minBpm,
        maxBpm,
        minConfidence,
        selectedArtist,
        selectedAlbum,
        searchQuery,
        sortOrder,
        similarToTrack,
        statusMessage
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        val allTracks = args[0] as List<MusicTrack>
        val settings = args[1] as com.example.smartfileexplorer.core.datastore.AppSettings
        val bracket = args[2] as TempoBracket
        val customRange = args[3] as CustomTempoRange?
        val minB = args[4] as Int
        val maxB = args[5] as Int
        val minConf = args[6] as Float
        val artist = args[7] as String?
        val album = args[8] as String?
        val query = args[9] as String
        val sort = args[10] as BpmSortOrder
        val similarTarget = args[11] as MusicTrack?
        val message = args[12] as String?

        val analyzed = allTracks.filter {
            it.bpmAnalysis != null && it.bpmAnalysis.primaryBpm > 0f
        }

        val effMin = customRange?.minBpm ?: if (bracket != TempoBracket.ALL) bracket.minBpm else minB
        val effMax = customRange?.maxBpm ?: if (bracket != TempoBracket.ALL) bracket.maxBpm else maxB
        val qLower = query.trim().lowercase()

        val filtered = analyzed.filter { track ->
            val analysis = track.bpmAnalysis!!
            val bpm = analysis.primaryBpm
            val matchesRange = bpm >= effMin.toFloat() && bpm <= effMax.toFloat()
            val matchesConf = analysis.confidenceScore >= minConf
            val matchesArtist = artist == null || track.artist == artist
            val matchesAlbum = album == null || track.album == album
            val matchesQuery = qLower.isEmpty() ||
                track.title.lowercase().contains(qLower) ||
                track.artist.lowercase().contains(qLower) ||
                track.album.lowercase().contains(qLower)
            val matchesSimilar = similarTarget == null || run {
                val targetBpm = similarTarget.bpmAnalysis?.primaryBpm ?: return@run true
                abs(bpm - targetBpm) <= targetBpm * 0.06f
            }
            matchesRange && matchesConf && matchesArtist && matchesAlbum && matchesQuery && matchesSimilar
        }.let { list ->
            when (sort) {
                BpmSortOrder.BPM_ASC -> list.sortedBy { it.bpmAnalysis?.primaryBpm ?: 0f }
                BpmSortOrder.BPM_DESC -> list.sortedByDescending { it.bpmAnalysis?.primaryBpm ?: 0f }
                BpmSortOrder.CONFIDENCE_DESC -> list.sortedByDescending { it.bpmAnalysis?.confidenceScore ?: 0f }
                BpmSortOrder.TITLE_ASC -> list.sortedBy(String.CASE_INSENSITIVE_ORDER.let { cmp ->
                    { t: MusicTrack -> t.title }
                })
            }
        }

        BpmLibraryUiState(
            analyzedTracks = analyzed,
            filteredTracks = filtered,
            allArtists = analyzed.map { it.artist }.distinct().sorted(),
            allAlbums = analyzed.map { it.album }.distinct().sorted(),
            customRanges = settings.customTempoRanges,
            selectedBracket = bracket,
            selectedCustomRange = customRange,
            minBpmFilter = effMin,
            maxBpmFilter = effMax,
            minConfidenceFilter = minConf,
            selectedArtist = artist,
            selectedAlbum = album,
            searchQuery = query,
            sortOrder = sort,
            similarToTrack = similarTarget,
            statusMessage = message
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BpmLibraryUiState())

    fun selectBracket(bracket: TempoBracket) {
        selectedCustomRange.value = null
        selectedBracket.value = bracket
        minBpm.value = bracket.minBpm
        maxBpm.value = bracket.maxBpm
    }

    fun selectCustomRange(range: CustomTempoRange) {
        selectedBracket.value = TempoBracket.ALL
        selectedCustomRange.value = range
        minBpm.value = range.minBpm
        maxBpm.value = range.maxBpm
    }

    fun setBpmRange(min: Int, max: Int) {
        selectedBracket.value = TempoBracket.ALL
        selectedCustomRange.value = null
        minBpm.value = min
        maxBpm.value = max
    }

    fun setMinConfidence(conf: Float) {
        minConfidence.value = conf
    }

    fun setArtistFilter(artist: String?) {
        selectedArtist.value = artist
    }

    fun setAlbumFilter(album: String?) {
        selectedAlbum.value = album
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setSortOrder(order: BpmSortOrder) {
        sortOrder.value = order
    }

    fun findSimilarTempo(track: MusicTrack?) {
        similarToTrack.value = track
    }

    fun addCustomTempoRange(label: String, min: Int, max: Int) {
        if (label.isBlank() || min >= max) return
        viewModelScope.launch {
            settingsDataStore.addCustomTempoRange(
                CustomTempoRange(
                    id = "custom_${System.currentTimeMillis()}",
                    label = label.trim(),
                    minBpm = min.coerceIn(40, 239),
                    maxBpm = max.coerceIn(min + 1, 240)
                )
            )
            statusMessage.value = "Saved custom tempo range '$label'"
        }
    }

    fun removeCustomTempoRange(id: String) {
        viewModelScope.launch {
            if (selectedCustomRange.value?.id == id) {
                selectedCustomRange.value = null
            }
            settingsDataStore.removeCustomTempoRange(id)
        }
    }

    fun createPlaylistFromCurrentFilter(name: String) {
        val tracks = uiState.value.filteredTracks
        if (tracks.isEmpty() || name.isBlank()) return
        viewModelScope.launch {
            playlistRepository.createPlaylist(
                name = name.trim(),
                trackIds = tracks.map { it.trackId },
                isBpmGenerated = true,
                minBpm = uiState.value.minBpmFilter,
                maxBpm = uiState.value.maxBpmFilter
            )
            statusMessage.value = "Created BPM playlist '$name' (${tracks.size} tracks)"
        }
    }

    fun playFiltered(startTrack: MusicTrack) {
        val list = uiState.value.filteredTracks
        val idx = list.indexOfFirst { it.trackId == startTrack.trackId }.coerceAtLeast(0)
        playbackController.playQueue(list, idx)
    }

    fun reanalyzeTrack(track: MusicTrack) {
        batchCoordinator.enqueueTracks(listOf(track), forceReanalyze = true)
        statusMessage.value = "Queued '${track.title}' for re-analysis"
    }

    fun removeAnalysisResult(trackId: String) {
        viewModelScope.launch {
            bpmRepository.deleteAnalysis(trackId)
            statusMessage.value = "Removed saved BPM analysis"
        }
    }

    fun consumeStatusMessage() {
        statusMessage.value = null
    }
}
