package com.example.smartfileexplorer.features.bpmlibrary

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Queue
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.smartfileexplorer.core.ui.BpmBadgeChip
import com.example.smartfileexplorer.core.ui.EmptyStateCard
import com.example.smartfileexplorer.core.ui.TextInputDialog
import com.example.smartfileexplorer.core.utils.FormatUtils
import com.example.smartfileexplorer.domain.model.MusicTrack
import com.example.smartfileexplorer.domain.model.TempoBracket
import com.example.smartfileexplorer.viewmodel.BpmLibraryUiState
import com.example.smartfileexplorer.viewmodel.BpmLibraryViewModel
import com.example.smartfileexplorer.viewmodel.BpmSortOrder
import kotlin.math.roundToInt

@Composable
fun BpmLibraryScreen(
    uiState: BpmLibraryUiState,
    viewModel: BpmLibraryViewModel,
    onOpenTrackAnalysis: (String) -> Unit,
    onOpenBatchQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showSortMenu by remember { mutableStateOf(false) }
    var showFiltersPanel by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showCustomRangeDialog by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.statusMessage) {
        uiState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeStatusMessage()
        }
    }

    Scaffold(
        modifier = modifier.testTag("bpm_library_screen"),
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Studio Wave Header Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .height(104.dp)
                    .clip(MaterialTheme.shapes.large)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_studio_wave_banner),
                    contentDescription = "BPM Studio banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)
                                )
                            )
                        )
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("BPM Library", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${uiState.analyzedTracks.size} analyzed track(s) in Room DB",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row {
                            IconButton(onClick = { showCreatePlaylistDialog = true }) {
                                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Create BPM playlist")
                            }
                            IconButton(onClick = onOpenBatchQueue) {
                                Icon(Icons.Rounded.Queue, contentDescription = "Batch analysis queue")
                            }
                        }
                    }
                }
            }

            // Search + Sort + Filter Controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = { Text("Search analyzed tracks...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { showFiltersPanel = !showFiltersPanel }) {
                    Icon(Icons.Rounded.Tune, contentDescription = "BPM range & confidence filters")
                }
                Box {
                    IconButton(onClick = { showSortMenu = true }) {
                        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort BPM")
                    }
                    DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                        BpmSortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = { Text(order.label) },
                                onClick = {
                                    viewModel.setSortOrder(order)
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }
            }

            // Tempo Brackets + Custom Ranges
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TempoBracket.entries.forEach { bracket ->
                    val label = if (bracket == TempoBracket.ALL) {
                        "All (40-240)"
                    } else {
                        "${bracket.label} (${bracket.minBpm}-${bracket.maxBpm})"
                    }
                    FilterChip(
                        selected = uiState.selectedCustomRange == null && uiState.selectedBracket == bracket,
                        onClick = { viewModel.selectBracket(bracket) },
                        label = { Text(label) }
                    )
                }
                uiState.customRanges.forEach { custom ->
                    FilterChip(
                        selected = uiState.selectedCustomRange?.id == custom.id,
                        onClick = { viewModel.selectCustomRange(custom) },
                        label = { Text("${custom.label} (${custom.minBpm}-${custom.maxBpm})") },
                        trailingIcon = {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Remove custom range",
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { viewModel.removeCustomTempoRange(custom.id) }
                            )
                        }
                    )
                }
                FilterChip(
                    selected = false,
                    onClick = { showCustomRangeDialog = true },
                    leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Custom Range") }
                )
            }

            if (uiState.similarToTrack != null) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Similar tempo to '${uiState.similarToTrack.title}' (±6%)",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.findSimilarTempo(null) }) {
                            Text("Clear")
                        }
                    }
                }
            }

            if (showFiltersPanel) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "BPM Range: ${uiState.minBpmFilter} - ${uiState.maxBpmFilter} BPM",
                            style = MaterialTheme.typography.labelLarge
                        )
                        RangeSlider(
                            value = uiState.minBpmFilter.toFloat()..uiState.maxBpmFilter.toFloat(),
                            onValueChange = { range ->
                                viewModel.setBpmRange(range.start.roundToInt(), range.endInclusive.roundToInt())
                            },
                            valueRange = 40f..240f
                        )
                        Text(
                            text = "Minimum Confidence: ${(uiState.minConfidenceFilter * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge
                        )
                        androidx.compose.material3.Slider(
                            value = uiState.minConfidenceFilter,
                            onValueChange = viewModel::setMinConfidence,
                            valueRange = 0f..0.9f
                        )
                    }
                }
            }

            if (uiState.filteredTracks.isEmpty()) {
                EmptyStateCard(
                    title = "No Analyzed Tracks Match",
                    subtitle = "Analyze songs from the Music tab or Batch Queue to build your local tempo library.",
                    icon = Icons.Rounded.Speed,
                    actionLabel = "Open Batch Analyzer",
                    onAction = onOpenBatchQueue
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(uiState.filteredTracks, key = { it.trackId }) { track ->
                        BpmLibraryRow(
                            track = track,
                            onPlay = { viewModel.playFiltered(track) },
                            onInspect = { onOpenTrackAnalysis(track.trackId) },
                            onFindSimilar = { viewModel.findSimilarTempo(track) },
                            onReanalyze = { viewModel.reanalyzeTrack(track) },
                            onRemove = { viewModel.removeAnalysisResult(track.trackId) }
                        )
                    }
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        TextInputDialog(
            title = "Create BPM Playlist",
            label = "Playlist name (${uiState.filteredTracks.size} tracks)",
            initialValue = "${uiState.minBpmFilter}-${uiState.maxBpmFilter} BPM Mix",
            confirmLabel = "Create",
            onConfirm = { name ->
                viewModel.createPlaylistFromCurrentFilter(name)
                showCreatePlaylistDialog = false
            },
            onDismiss = { showCreatePlaylistDialog = false }
        )
    }

    if (showCustomRangeDialog) {
        CustomTempoRangeDialog(
            onConfirm = { label, min, max ->
                viewModel.addCustomTempoRange(label, min, max)
                showCustomRangeDialog = false
            },
            onDismiss = { showCustomRangeDialog = false }
        )
    }
}

@Composable
private fun BpmLibraryRow(
    track: MusicTrack,
    onPlay: () -> Unit,
    onInspect: () -> Unit,
    onFindSimilar: () -> Unit,
    onReanalyze: () -> Unit,
    onRemove: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val analysis = track.bpmAnalysis ?: return

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BpmBadgeChip(bpm = analysis.primaryBpm, confidence = analysis.confidenceScore)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artist} • ${(analysis.confidenceScore * 100f).roundToInt()}% conf • ${FormatUtils.formatDurationMs(track.durationMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Track tempo actions")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("View Waveform & Beats") },
                        leadingIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null) },
                        onClick = { menuExpanded = false; onInspect() }
                    )
                    DropdownMenuItem(
                        text = { Text("Find Similar Tempo") },
                        leadingIcon = { Icon(Icons.Rounded.Speed, contentDescription = null) },
                        onClick = { menuExpanded = false; onFindSimilar() }
                    )
                    DropdownMenuItem(
                        text = { Text("Re-analyze") },
                        leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                        onClick = { menuExpanded = false; onReanalyze() }
                    )
                    DropdownMenuItem(
                        text = { Text("Remove Result", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuExpanded = false; onRemove() }
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomTempoRangeDialog(
    onConfirm: (String, Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var label by remember { mutableStateOf("") }
    var sliderRange by remember { mutableStateOf(95f..125f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Custom Tempo Range") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Bracket label (e.g., Warmup)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("${sliderRange.start.roundToInt()} - ${sliderRange.endInclusive.roundToInt()} BPM")
                RangeSlider(
                    value = sliderRange,
                    onValueChange = { sliderRange = it },
                    valueRange = 40f..240f
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(label, sliderRange.start.roundToInt(), sliderRange.endInclusive.roundToInt()) },
                enabled = label.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
