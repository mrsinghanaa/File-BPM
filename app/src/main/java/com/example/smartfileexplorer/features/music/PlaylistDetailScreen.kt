package com.example.smartfileexplorer.features.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.smartfileexplorer.core.ui.BpmBadgeChip
import com.example.smartfileexplorer.core.ui.EmptyStateCard
import com.example.smartfileexplorer.core.utils.FormatUtils
import com.example.smartfileexplorer.domain.repository.PlaylistRepository
import com.example.smartfileexplorer.services.playback.PlaybackController
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    playlistRepository: PlaylistRepository,
    playbackController: PlaybackController,
    onBack: () -> Unit,
    onAnalyzeTrack: (String) -> Unit
) {
    val playlist by playlistRepository.observePlaylist(playlistId).collectAsStateWithLifecycle(initialValue = null)
    val tracks by playlistRepository.observePlaylistTracks(playlistId).collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(playlist?.name ?: "Playlist") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (tracks.isEmpty()) {
                EmptyStateCard(
                    title = "Playlist Is Empty",
                    subtitle = "Add songs from the Music Library or BPM Library."
                )
            } else {
                Button(
                    onClick = { playbackController.playQueue(tracks, 0) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Play All (${tracks.size})")
                }
                LazyColumn(
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(tracks, key = { _, t -> t.trackId }) { idx, track ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            onClick = { playbackController.playQueue(tracks, idx) }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${track.artist} • ${FormatUtils.formatDurationMs(track.durationMs)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                track.bpmAnalysis?.takeIf { it.primaryBpm > 0f }?.let {
                                    BpmBadgeChip(bpm = it.primaryBpm, confidence = it.confidenceScore)
                                }
                                IconButton(onClick = { onAnalyzeTrack(track.trackId) }) {
                                    Icon(Icons.Rounded.GraphicEq, contentDescription = "Analyze BPM")
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        playlistRepository.removeTrackFromPlaylist(playlistId, track.trackId)
                                    }
                                }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove from playlist")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
