package com.example.smartfileexplorer.services.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.smartfileexplorer.domain.model.MusicTrack
import com.example.smartfileexplorer.domain.repository.MusicRepository
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RepeatModeState { OFF, ALL, ONE }

data class PlaybackUiState(
    val currentTrack: MusicTrack? = null,
    val queue: List<MusicTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val repeatMode: RepeatModeState = RepeatModeState.OFF,
    val shuffleEnabled: Boolean = false,
    val volume: Float = 1f,
    val errorMessage: String? = null
)

class PlaybackController(
    private val context: Context,
    private val musicRepository: MusicRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var progressJob: Job? = null
    private var pendingPlayAction: (() -> Unit)? = null
    private var lastRecordedTrackId: String? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying, errorMessage = null) }
            if (isPlaying) startProgressLoop() else stopProgressLoop()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncCurrentIndexFromPlayer()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val player = controller ?: return
            _uiState.update {
                it.copy(
                    durationMs = player.duration.coerceAtLeast(it.currentTrack?.durationMs ?: 0L),
                    positionMs = player.currentPosition.coerceAtLeast(0L)
                )
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            val mapped = when (repeatMode) {
                Player.REPEAT_MODE_ONE -> RepeatModeState.ONE
                Player.REPEAT_MODE_ALL -> RepeatModeState.ALL
                else -> RepeatModeState.OFF
            }
            _uiState.update { it.copy(repeatMode = mapped) }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _uiState.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
        }

        override fun onPlayerError(error: PlaybackException) {
            _uiState.update {
                it.copy(
                    isPlaying = false,
                    errorMessage = "Playback error: ${error.localizedMessage ?: "Unsupported or inaccessible audio"}"
                )
            }
        }
    }

    fun connect() {
        if (controller != null || controllerFuture != null) return
        val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }.onSuccess { mc ->
                    controller = mc
                    mc.addListener(playerListener)
                    mc.volume = _uiState.value.volume
                    pendingPlayAction?.invoke()
                    pendingPlayAction = null
                }.onFailure { err ->
                    _uiState.update { it.copy(errorMessage = "Unable to connect audio service: ${err.message}") }
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    fun playQueue(tracks: List<MusicTrack>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        val clampedIndex = startIndex.coerceIn(0, tracks.lastIndex)
        _uiState.update {
            it.copy(
                queue = tracks,
                currentIndex = clampedIndex,
                currentTrack = tracks[clampedIndex],
                durationMs = tracks[clampedIndex].durationMs,
                positionMs = 0L,
                errorMessage = null
            )
        }

        val action = {
            val mc = controller
            if (mc != null) {
                val mediaItems = tracks.map { it.toMediaItem() }
                mc.setMediaItems(mediaItems, clampedIndex, 0L)
                mc.prepare()
                mc.play()
                recordPlayIfNew(tracks[clampedIndex].trackId)
            }
        }
        if (controller != null) {
            action()
        } else {
            pendingPlayAction = action
            connect()
        }
    }

    fun updateTrackMetadata(updatedTrack: MusicTrack) {
        _uiState.update { state ->
            val updatedQueue = state.queue.map { if (it.trackId == updatedTrack.trackId) updatedTrack else it }
            val updatedCurrent = if (state.currentTrack?.trackId == updatedTrack.trackId) updatedTrack else state.currentTrack
            state.copy(queue = updatedQueue, currentTrack = updatedCurrent)
        }
    }

    fun togglePlayPause() {
        val mc = controller ?: run {
            connect()
            return
        }
        if (mc.isPlaying) {
            mc.pause()
        } else {
            if (mc.playbackState == Player.STATE_IDLE && _uiState.value.queue.isNotEmpty()) {
                playQueue(_uiState.value.queue, _uiState.value.currentIndex.coerceAtLeast(0))
            } else {
                mc.play()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val mc = controller ?: return
        val target = positionMs.coerceAtLeast(0L)
        mc.seekTo(target)
        _uiState.update { it.copy(positionMs = target) }
    }

    fun next() {
        val mc = controller ?: return
        if (mc.hasNextMediaItem()) {
            mc.seekToNextMediaItem()
        } else if (_uiState.value.queue.isNotEmpty()) {
            mc.seekTo(0, 0L)
        }
    }

    fun previous() {
        val mc = controller ?: return
        if (mc.currentPosition > 3500L) {
            mc.seekTo(0L)
        } else if (mc.hasPreviousMediaItem()) {
            mc.seekToPreviousMediaItem()
        }
    }

    fun cycleRepeatMode() {
        val mc = controller ?: return
        val next = when (_uiState.value.repeatMode) {
            RepeatModeState.OFF -> Player.REPEAT_MODE_ALL
            RepeatModeState.ALL -> Player.REPEAT_MODE_ONE
            RepeatModeState.ONE -> Player.REPEAT_MODE_OFF
        }
        mc.repeatMode = next
    }

    fun toggleShuffle() {
        val mc = controller ?: return
        mc.shuffleModeEnabled = !mc.shuffleModeEnabled
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        controller?.volume = clamped
        _uiState.update { it.copy(volume = clamped) }
    }

    fun addToQueue(track: MusicTrack) {
        val currentQueue = _uiState.value.queue
        if (currentQueue.isEmpty()) {
            playQueue(listOf(track), 0)
            return
        }
        _uiState.update { it.copy(queue = currentQueue + track) }
        controller?.addMediaItem(track.toMediaItem())
    }

    fun removeFromQueue(index: Int) {
        val currentQueue = _uiState.value.queue
        if (index !in currentQueue.indices) return
        val newQueue = currentQueue.toMutableList().apply { removeAt(index) }
        controller?.removeMediaItem(index)
        val newIndex = _uiState.value.currentIndex.let { cur ->
            when {
                newQueue.isEmpty() -> -1
                index < cur -> cur - 1
                index == cur -> cur.coerceAtMost(newQueue.lastIndex)
                else -> cur
            }
        }
        _uiState.update {
            it.copy(
                queue = newQueue,
                currentIndex = newIndex,
                currentTrack = newQueue.getOrNull(newIndex)
            )
        }
    }

    fun jumpToQueueIndex(index: Int) {
        val mc = controller ?: return
        if (index in _uiState.value.queue.indices) {
            mc.seekTo(index, 0L)
            mc.play()
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun syncCurrentIndexFromPlayer() {
        val mc = controller ?: return
        val idx = mc.currentMediaItemIndex
        val queue = _uiState.value.queue
        val track = queue.getOrNull(idx)
        _uiState.update {
            it.copy(
                currentIndex = idx,
                currentTrack = track,
                durationMs = mc.duration.takeIf { d -> d > 0 } ?: (track?.durationMs ?: 0L),
                positionMs = mc.currentPosition.coerceAtLeast(0L)
            )
        }
        track?.let { recordPlayIfNew(it.trackId) }
    }

    private fun recordPlayIfNew(trackId: String) {
        if (trackId == lastRecordedTrackId) return
        lastRecordedTrackId = trackId
        scope.launch(Dispatchers.IO) {
            musicRepository.recordPlayback(trackId)
        }
    }

    private fun startProgressLoop() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (isActive) {
                val mc = controller
                if (mc != null && mc.isPlaying) {
                    _uiState.update {
                        it.copy(
                            positionMs = mc.currentPosition.coerceAtLeast(0L),
                            durationMs = mc.duration.takeIf { d -> d > 0 } ?: it.durationMs
                        )
                    }
                }
                delay(180L)
            }
        }
    }

    private fun stopProgressLoop() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun MusicTrack.toMediaItem(): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .build()
        return MediaItem.Builder()
            .setMediaId(trackId)
            .setUri(Uri.parse(contentUri))
            .setMediaMetadata(metadata)
            .build()
    }
}
