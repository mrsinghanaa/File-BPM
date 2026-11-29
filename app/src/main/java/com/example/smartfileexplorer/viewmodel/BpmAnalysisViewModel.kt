package com.example.smartfileexplorer.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartfileexplorer.domain.model.BpmAnalysis
import com.example.smartfileexplorer.domain.model.MusicTrack
import com.example.smartfileexplorer.domain.repository.BpmRepository
import com.example.smartfileexplorer.domain.repository.MusicRepository
import com.example.smartfileexplorer.services.playback.PlaybackController
import com.example.smartfileexplorer.services.playback.PlaybackUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AnalysisRunState { IDLE, ANALYZING, COMPLETED, ERROR }

data class BpmAnalysisUiState(
    val track: MusicTrack? = null,
    val analysis: BpmAnalysis? = null,
    val runState: AnalysisRunState = AnalysisRunState.IDLE,
    val progress: Float = 0f,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val playback: PlaybackUiState = PlaybackUiState(),
    val exportedPayload: Pair<String, String>? = null // filename to content
)

class BpmAnalysisViewModel(
    private val trackId: String,
    private val musicRepository: MusicRepository,
    private val bpmRepository: BpmRepository,
    private val playbackController: PlaybackController
) : ViewModel() {

    private val runState = MutableStateFlow(AnalysisRunState.IDLE)
    private val progress = MutableStateFlow(0f)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val exportedPayload = MutableStateFlow<Pair<String, String>?>(null)

    private var activeJob: Job? = null

    val uiState: StateFlow<BpmAnalysisUiState> = combine(
        musicRepository.observeTrackWithBpm(trackId),
        bpmRepository.observeAnalysisForTrack(trackId),
        runState,
        progress,
        errorMessage,
        statusMessage,
        playbackController.uiState,
        exportedPayload
    ) { args ->
        val track = args[0] as MusicTrack?
        val analysis = args[1] as BpmAnalysis?
        val state = args[2] as AnalysisRunState
        val prog = args[3] as Float
        val err = args[4] as String?
        val status = args[5] as String?
        val playback = args[6] as PlaybackUiState
        @Suppress("UNCHECKED_CAST")
        val export = args[7] as Pair<String, String>?

        val effectiveState = if (state == AnalysisRunState.IDLE && analysis != null) {
            AnalysisRunState.COMPLETED
        } else {
            state
        }

        BpmAnalysisUiState(
            track = track,
            analysis = analysis ?: track?.bpmAnalysis,
            runState = effectiveState,
            progress = prog,
            errorMessage = err,
            statusMessage = status,
            playback = playback,
            exportedPayload = export
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BpmAnalysisUiState())

    fun analyze(forceReanalyze: Boolean = false) {
        val track = uiState.value.track ?: return
        if (activeJob?.isActive == true) return
        runState.value = AnalysisRunState.ANALYZING
        progress.value = 0.02f
        errorMessage.value = null
        statusMessage.value = null

        activeJob = viewModelScope.launch {
            val result = bpmRepository.analyzeTrack(
                track = track,
                forceReanalyze = forceReanalyze,
                onProgress = { p -> progress.value = p }
            )
            result.onSuccess {
                runState.value = AnalysisRunState.COMPLETED
                progress.value = 1f
                statusMessage.value = "BPM analysis saved to library"
            }.onFailure { err ->
                runState.value = AnalysisRunState.ERROR
                progress.value = 0f
                errorMessage.value = err.message ?: "Unable to analyze audio file"
            }
        }
    }

    fun stopAnalysis() {
        activeJob?.cancel()
        activeJob = null
        runState.value = AnalysisRunState.IDLE
        progress.value = 0f
        statusMessage.value = "Analysis stopped"
    }

    fun togglePlayTrack() {
        val track = uiState.value.track ?: return
        val current = uiState.value.playback.currentTrack
        if (current?.trackId == track.trackId) {
            playbackController.togglePlayPause()
        } else {
            playbackController.playQueue(listOf(track), 0)
        }
    }

    fun seekTo(ms: Long) {
        val track = uiState.value.track ?: return
        if (uiState.value.playback.currentTrack?.trackId != track.trackId) {
            playbackController.playQueue(listOf(track), 0)
        }
        playbackController.seekTo(ms)
    }

    fun saveResultExplicitly() {
        val analysis = uiState.value.analysis ?: return
        viewModelScope.launch {
            bpmRepository.saveAnalysis(analysis)
            statusMessage.value = "Result verified & saved in local database"
        }
    }

    fun prepareExport(asCsv: Boolean) {
        val track = uiState.value.track ?: return
        val analysis = uiState.value.analysis ?: return
        val safeTitle = track.title.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "track" }
        val payload = if (asCsv) {
            val header = "title,artist,primary_bpm,confidence,beat_interval_ms,beat_count,status\n"
            val row = "\"${track.title}\",\"${track.artist}\",${analysis.primaryBpm},${analysis.confidenceScore},${analysis.beatIntervalMs},${analysis.beatCount},${analysis.status}"
            "${safeTitle}_bpm.csv" to (header + row)
        } else {
            val content = """
                {
                  "title": "${track.title.replace("\"", "'")}",
                  "artist": "${track.artist.replace("\"", "'")}",
                  "primaryBpm": ${analysis.primaryBpm},
                  "confidence": ${analysis.confidenceScore},
                  "beatIntervalMs": ${analysis.beatIntervalMs},
                  "beatCount": ${analysis.beatCount},
                  "tempoVariationBpm": ${analysis.tempoVariationBpm},
                  "status": "${analysis.status}",
                  "alternatives": [${analysis.alternativeCandidates.joinToString { "{\"bpm\": ${it.bpm}, \"relation\": \"${it.relation}\"}" }}]
                }
            """.trimIndent()
            "${safeTitle}_bpm.json" to content
        }
        exportedPayload.value = payload
    }

    fun consumeExportedPayload() {
        exportedPayload.value = null
    }

    fun consumeStatusMessage() {
        statusMessage.value = null
        errorMessage.value = null
    }
}
