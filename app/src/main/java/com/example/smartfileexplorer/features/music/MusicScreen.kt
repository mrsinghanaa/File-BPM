package com.example.smartfileexplorer.features.music

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.smartfileexplorer.core.ui.TextInputDialog
import com.example.smartfileexplorer.core.utils.FormatUtils
import com.example.smartfileexplorer.domain.model.MusicTrack
import com.example.smartfileexplorer.domain.model.Playlist
import com.example.smartfileexplorer.viewmodel.MusicCategory
import com.example.smartfileexplorer.viewmodel.MusicUiState
import com.example.smartfileexplorer.viewmodel.MusicViewModel

@Composable
fun MusicScreen(
    uiState: MusicUiState,
    viewModel: MusicViewModel,
    onRequestAudioPermission: () -> Unit,
    onPickAudioFile: () -> Unit,
    onOpenBpmAnalysis: (String) -> Unit,
    onOpenBatchQueue: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var tracksPendingPlaylist by remember { mutableStateOf<List<String>?>(null) }

    LaunchedEffect(uiState.statusMessage) {
        uiState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeStatusMessage()
        }
    }

    Scaffold(
        modifier = modifier.testTag("music_screen"),
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (uiState.selectedTrackIds.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = viewModel::clearSelection) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
                            }
                            Text(
                                text = "${uiState.selectedTrackIds.size} selected",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Row {
                            IconButton(onClick = viewModel::selectAllVisible) {
                                Icon(Icons.Rounded.DoneAll, contentDescription = "Select all visible")
                            }
                            IconButton(onClick = {
                                tracksPendingPlaylist = uiState.selectedTrackIds.toList()
                            }) {
                                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Add to playlist")
                            }
                            FilledTonalButton(
                                onClick = {
                                    viewModel.enqueueSelectedForBpmAnalysis()
                                    onOpenBatchQueue()
                                },
                                modifier = Modifier.testTag("music_batch_analyze_btn")
                            ) {
                                Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Analyze BPM")
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Music Library", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "${uiState.tracks.size} track(s) • ${uiState.tracks.count { it.bpmAnalysis != null }} analyzed",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row {
                        IconButton(onClick = onPickAudioFile) {
                            Icon(Icons.Rounded.Add, contentDescription = "Import audio file")
                        }
                        IconButton(onClick = onOpenBatchQueue) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = "Open batch BPM queue")
                        }
                        IconButton(onClick = viewModel::refreshLibrary) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh music library")
                        }
                    }
                }
            }

            if (!uiState.hasAudioPermission) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Audio Library Permission Needed", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Allow device audio access or pick individual audio files via SAF.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = onRequestAudioPermission) {
                            Text("Allow")
                        }
                    }
                }
            }

            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = viewModel::setSearchQuery,
                placeholder = { Text("Search songs, artists, albums...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setSearchQuery("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MusicCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = uiState.selectedCategory == cat,
                        onClick = { viewModel.selectCategory(cat) },
                        label = { Text(cat.label) }
                    )
                }
            }

            if (uiState.isRefreshing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            when {
                uiState.selectedCategory == MusicCategory.PLAYLISTS -> {
                    PlaylistsTabContent(
                        playlists = uiState.playlists,
                        onCreatePlaylist = { showCreatePlaylistDialog = true },
                        onOpenPlaylist = onOpenPlaylist,
                        onDeletePlaylist = viewModel::deletePlaylist
                    )
                }
                uiState.selectedCategory in listOf(MusicCategory.ALBUMS, MusicCategory.ARTISTS, MusicCategory.FOLDERS) &&
                    uiState.selectedGroupFilter == null -> {
                    GroupedMusicView(
                        tracks = uiState.tracks,
                        category = uiState.selectedCategory,
                        onSelectGroup = { viewModel.selectGroup(it) }
                    )
                }
                else -> {
                    if (uiState.selectedGroupFilter != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Filtered: ${uiState.selectedGroupFilter}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            TextButton(onClick = { viewModel.selectGroup(null) }) {
                                Text("Show All Groups")
                            }
                        }
                    }

                    if (uiState.filteredTracks.isEmpty()) {
                        EmptyStateCard(
                            title = "No Tracks Found",
                            subtitle = "Grant audio permission, import an audio file, or switch categories.",
                            icon = Icons.Rounded.MusicNote,
                            actionLabel = "Pick Audio File",
                            onAction = onPickAudioFile
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (uiState.selectedCategory == MusicCategory.NOT_ANALYZED && uiState.filteredTracks.isNotEmpty()) {
                                item {
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.enqueueAllUnanalyzed()
                                            onOpenBatchQueue()
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Rounded.GraphicEq, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Batch Analyze All (${uiState.filteredTracks.size} Tracks)")
                                    }
                                }
                            }
                            items(uiState.filteredTracks, key = { it.trackId }) { track ->
                                MusicTrackRow(
                                    track = track,
                                    isSelected = track.trackId in uiState.selectedTrackIds,
                                    onClick = {
                                        if (uiState.selectedTrackIds.isNotEmpty()) {
                                            viewModel.toggleTrackSelection(track.trackId)
                                        } else {
                                            viewModel.playTrack(track, uiState.filteredTracks)
                                        }
                                    },
                                    onLongClick = { viewModel.toggleTrackSelection(track.trackId) },
                                    onToggleFavorite = { viewModel.toggleFavorite(track) },
                                    onAnalyzeBpm = { onOpenBpmAnalysis(track.trackId) },
                                    onAddToQueue = { viewModel.addToQueue(track) },
                                    onAddToPlaylist = { tracksPendingPlaylist = listOf(track.trackId) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        TextInputDialog(
            title = "Create Playlist",
            label = "Playlist name",
            confirmLabel = "Create",
            onConfirm = { name ->
                viewModel.createPlaylist(name)
                showCreatePlaylistDialog = false
            },
            onDismiss = { showCreatePlaylistDialog = false }
        )
    }

    tracksPendingPlaylist?.let { trackIds ->
        ChoosePlaylistDialog(
            playlists = uiState.playlists,
            onChoose = { playlistId ->
                viewModel.addTracksToPlaylist(playlistId, trackIds)
                tracksPendingPlaylist = null
            },
            onCreateNew = { name ->
                viewModel.createPlaylist(name, trackIds)
                tracksPendingPlaylist = null
            },
            onDismiss = { tracksPendingPlaylist = null }
        )
    }
}

@Composable
private fun PlaylistsTabContent(
    playlists: List<Playlist>,
    onCreatePlaylist: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onDeletePlaylist: (Long) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Button(
                onClick = onCreatePlaylist,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("New Playlist")
            }
        }
        if (playlists.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Playlists Yet",
                    subtitle = "Create a custom playlist or generate one by BPM range from the BPM Library.",
                    icon = Icons.AutoMirrored.Rounded.PlaylistPlay
                )
            }
        } else {
            items(playlists, key = { it.playlistId }) { playlist ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenPlaylist(playlist.playlistId) },
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                Icons.AutoMirrored.Rounded.QueueMusic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(playlist.name, style = MaterialTheme.typography.titleSmall)
                                val bpmTag = if (playlist.isBpmGenerated && playlist.minBpm != null && playlist.maxBpm != null) {
                                    " • ${playlist.minBpm}-${playlist.maxBpm} BPM"
                                } else ""
                                Text(
                                    text = "${playlist.trackCount} track(s)$bpmTag",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = { onDeletePlaylist(playlist.playlistId) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete playlist")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupedMusicView(
    tracks: List<MusicTrack>,
    category: MusicCategory,
    onSelectGroup: (String) -> Unit
) {
    val grouped = when (category) {
        MusicCategory.ALBUMS -> tracks.groupBy { it.album }
        MusicCategory.ARTISTS -> tracks.groupBy { it.artist }
        else -> tracks.groupBy { it.folderPath }
    }
    val icon = when (category) {
        MusicCategory.ALBUMS -> Icons.Rounded.Album
        MusicCategory.ARTISTS -> Icons.Rounded.Person
        else -> Icons.Rounded.Folder
    }
    if (grouped.isEmpty()) {
        EmptyStateCard(
            title = "No ${category.label}",
            subtitle = "Add or scan audio tracks to browse by ${category.label.lowercase()}.",
            icon = icon
        )
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(grouped.keys.sorted(), key = { it }) { key ->
            val count = grouped[key]?.size ?: 0
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectGroup(key) },
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(key, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("$count song(s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MusicTrackRow(
    track: MusicTrack,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAnalyzeBpm: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = MaterialTheme.shapes.medium,
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelected) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(46.dp).padding(8.dp)
                )
            } else {
                Image(
                    painter = painterResource(id = R.drawable.img_album_placeholder),
                    contentDescription = "Album art",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artist} • ${FormatUtils.formatDurationMs(track.durationMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val bpm = track.bpmAnalysis
            if (bpm != null && bpm.primaryBpm > 0f) {
                BpmBadgeChip(
                    bpm = bpm.primaryBpm,
                    confidence = bpm.confidenceScore,
                    modifier = Modifier
                        .clickable(onClick = onAnalyzeBpm)
                        .padding(end = 4.dp)
                )
            } else {
                IconButton(onClick = onAnalyzeBpm) {
                    Icon(
                        Icons.Rounded.GraphicEq,
                        contentDescription = "Analyze BPM",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Toggle favorite",
                    tint = if (track.isFavorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Track options")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Analyze BPM") },
                        leadingIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null) },
                        onClick = { menuExpanded = false; onAnalyzeBpm() }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to Queue") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
                        onClick = { menuExpanded = false; onAddToQueue() }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to Playlist") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
                        onClick = { menuExpanded = false; onAddToPlaylist() }
                    )
                }
            }
        }
    }
}

@Composable
private fun ChoosePlaylistDialog(
    playlists: List<Playlist>,
    onChoose: (Long) -> Unit,
    onCreateNew: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to Playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                playlists.forEach { pl ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onChoose(pl.playlistId) },
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("${pl.name} (${pl.trackCount})", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Or create new playlist") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreateNew(newName) },
                enabled = newName.isNotBlank()
            ) {
                Text("Create & Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
