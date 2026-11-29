package com.example.smartfileexplorer.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartfileexplorer.domain.model.MusicTrack
import com.example.smartfileexplorer.domain.repository.MusicRepository
import com.example.smartfileexplorer.services.playback.PlaybackController
import com.example.smartfileexplorer.services.playback.PlaybackUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlayerScreenState(
    val playback: PlaybackUiState = PlaybackUiState(),
    val enrichedTrack: MusicTrack? = null
)

class PlayerViewModel(
    private val playbackController: PlaybackController,
    private val musicRepository: MusicRepository
) : ViewModel() {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val liveTrackFlow = playbackController.uiState
        .map { it.currentTrack?.trackId }
        .flatMapLatest { trackId ->
            if (trackId != null) musicRepository.observeTrackWithBpm(trackId) else flowOf(null)
        }

    val uiState: StateFlow<PlayerScreenState> = kotlinx.coroutines.flow.combine(
        playbackController.uiState,
        liveTrackFlow
    ) { playback, enriched ->
        PlayerScreenState(
            playback = playback,
            enrichedTrack = enriched ?: playback.currentTrack
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlayerScreenState())

    fun togglePlayPause() = playbackController.togglePlayPause()
    fun next() = playbackController.next()
    fun previous() = playbackController.previous()
    fun seekTo(ms: Long) = playbackController.seekTo(ms)
    fun cycleRepeat() = playbackController.cycleRepeatMode()
    fun toggleShuffle() = playbackController.toggleShuffle()
    fun setVolume(vol: Float) = playbackController.setVolume(vol)
    fun jumpToQueueIndex(index: Int) = playbackController.jumpToQueueIndex(index)
    fun removeFromQueue(index: Int) = playbackController.removeFromQueue(index)
    fun clearError() = playbackController.clearError()

    fun toggleFavorite(track: MusicTrack) {
        viewModelScope.launch {
            musicRepository.setFavorite(track.trackId, !track.isFavorite)
        }
    }
}
