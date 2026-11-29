package com.example.smartfileexplorer.features.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.smartfileexplorer.core.ui.BpmBadgeChip
import com.example.smartfileexplorer.core.ui.EmptyStateCard
import com.example.smartfileexplorer.core.ui.WaveformBeatCanvas
import com.example.smartfileexplorer.core.utils.FormatUtils
import com.example.smartfileexplorer.services.playback.RepeatModeState
import com.example.smartfileexplorer.viewmodel.PlayerScreenState
import com.example.smartfileexplorer.viewmodel.PlayerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    uiState: PlayerScreenState,
    viewModel: PlayerViewModel,
    showWaveform: Boolean,
    onBack: () -> Unit,
    onOpenBpmAnalysis: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showQueueSheet by remember { mutableStateOf(false) }
    val playback = uiState.playback
    val track = uiState.enrichedTrack ?: playback.currentTrack

    Scaffold(
        modifier = modifier.testTag("player_screen"),
        topBar = {
            TopAppBar(
                title = { Text("Now Playing") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showQueueSheet = true }) {
                        Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Open queue")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (track == null) {
            EmptyStateCard(
                title = "No Track Loaded",
                subtitle = "Choose a song from the Music Library or Browse tab to start playback.",
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_album_placeholder),
                    contentDescription = "Album artwork",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth(0.72f)
                        .aspectRatio(1f)
                        .clip(MaterialTheme.shapes.extraLarge)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${track.artist} • ${track.album}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { viewModel.toggleFavorite(track) }) {
                        Icon(
                            imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favorite track",
                            tint = if (track.isFavorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Format & BPM strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val formatDetails = buildString {
                        append(track.mimeType.substringAfter('/').uppercase())
                        if (track.bitrate > 0) append(" • ${track.bitrate / 1000} kbps")
                        if (track.sampleRate > 0) append(" • ${track.sampleRate / 1000} kHz")
                    }
                    Text(
                        text = formatDetails,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val analysis = track.bpmAnalysis
                    if (analysis != null && analysis.primaryBpm > 0f) {
                        BpmBadgeChip(
                            bpm = analysis.primaryBpm,
                            confidence = analysis.confidenceScore,
                            modifier = Modifier.clickable { onOpenBpmAnalysis(track.trackId) }
                        )
                    } else {
                        FilledTonalButton(onClick = { onOpenBpmAnalysis(track.trackId) }) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Detect BPM")
                        }
                    }
                }

                playback.errorMessage?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Waveform + beat markers if analyzed and enabled
                val analysis = track.bpmAnalysis
                if (showWaveform && analysis != null && analysis.waveformPeaks.isNotEmpty()) {
                    WaveformBeatCanvas(
                        waveformPeaks = analysis.waveformPeaks,
                        beatTimestampsMs = analysis.beatTimestampsMs,
                        tempoCurve = analysis.tempoCurve,
                        durationMs = playback.durationMs.coerceAtLeast(track.durationMs),
                        positionMs = playback.positionMs,
                        onSeekMs = viewModel::seekTo,
                        showControls = false
                    )
                }

                // Seekbar
                val totalMs = playback.durationMs.coerceAtLeast(track.durationMs).coerceAtLeast(1L)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Slider(
                        value = (playback.positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { frac -> viewModel.seekTo((frac * totalMs).toLong()) },
                        modifier = Modifier.testTag("player_seekbar")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(FormatUtils.formatDurationMs(playback.positionMs), style = MaterialTheme.typography.labelSmall)
                        Text(FormatUtils.formatDurationMs(totalMs), style = MaterialTheme.typography.labelSmall)
                    }
                }

                // Transport Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = viewModel::toggleShuffle) {
                        Icon(
                            Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (playback.shuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = viewModel::previous, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(32.dp))
                    }
                    FilledIconButton(
                        onClick = viewModel::togglePlayPause,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(68.dp)
                            .testTag("player_play_pause")
                    ) {
                        Icon(
                            imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playback.isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    IconButton(onClick = viewModel::next, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(32.dp))
                    }
                    IconButton(onClick = viewModel::cycleRepeat) {
                        Icon(
                            imageVector = if (playback.repeatMode == RepeatModeState.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            contentDescription = "Repeat mode",
                            tint = if (playback.repeatMode != RepeatModeState.OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Volume Control
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Volume")
                    Spacer(modifier = Modifier.width(10.dp))
                    Slider(
                        value = playback.volume,
                        onValueChange = viewModel::setVolume,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (showQueueSheet) {
        ModalBottomSheet(onDismissRequest = { showQueueSheet = false }) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Playback Queue (${playback.queue.size})", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(playback.queue) { index, qTrack ->
                        val isCurrent = index == playback.currentIndex
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.jumpToQueueIndex(index) },
                            shape = MaterialTheme.shapes.small,
                            color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(qTrack.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(qTrack.artist, style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(onClick = { viewModel.removeFromQueue(index) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove from queue")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
