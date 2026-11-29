package com.example.smartfileexplorer.features.analysis

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.smartfileexplorer.core.ui.EmptyStateCard
import com.example.smartfileexplorer.core.utils.FormatUtils
import com.example.smartfileexplorer.domain.model.BatchItemStatus
import com.example.smartfileexplorer.domain.model.MusicTrack
import com.example.smartfileexplorer.services.analysis.BatchAnalysisCoordinator
import com.example.ui.theme.SemanticSuccess
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchAnalysisScreen(
    coordinator: BatchAnalysisCoordinator,
    allTracks: List<MusicTrack>,
    onBack: () -> Unit,
    onOpenTrackAnalysis: (String) -> Unit
) {
    val queueState by coordinator.queueState.collectAsStateWithLifecycle()
    var showAddSheet by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.testTag("batch_analysis_screen"),
        topBar = {
            TopAppBar(
                title = { Text("Batch BPM Queue") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showAddSheet = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add tracks to batch")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Queue Summary Card
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${queueState.items.size} queued • ${queueState.completedCount} done • ${queueState.failedCount} failed",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "${(queueState.totalProgress * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    LinearProgressIndicator(
                        progress = { queueState.totalProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (queueState.isRunning) {
                            FilledTonalButton(
                                onClick = coordinator::pauseQueue,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pause")
                            }
                        } else if (queueState.items.any { it.status == BatchItemStatus.QUEUED }) {
                            Button(
                                onClick = coordinator::resumeQueue,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Resume")
                            }
                        }
                        if (queueState.failedCount > 0) {
                            OutlinedButton(
                                onClick = coordinator::retryFailed,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry Failed")
                            }
                        }
                        if (queueState.items.isNotEmpty()) {
                            OutlinedButton(
                                onClick = coordinator::cancelQueue,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Cancel")
                            }
                        }
                    }
                    val queuedTracks = queueState.items
                        .filter { it.status == BatchItemStatus.QUEUED }
                        .map { it.track }
                    if (queuedTracks.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { coordinator.scheduleBackgroundWorker(queuedTracks) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Run via WorkManager Background Job")
                        }
                    }
                }
            }

            if (queueState.items.isEmpty()) {
                EmptyStateCard(
                    title = "Batch Queue Is Empty",
                    subtitle = "Select multiple tracks from your Music Library or tap Add Tracks below to analyze BPM in parallel.",
                    icon = Icons.Rounded.GraphicEq,
                    actionLabel = "Select Tracks",
                    onAction = { showAddSheet = true }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(queueState.items, key = { it.track.trackId }) { item ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            onClick = { onOpenTrackAnalysis(item.track.trackId) }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "#${item.queuePosition} ${item.track.title}",
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    when (item.status) {
                                        BatchItemStatus.COMPLETED -> {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Done", tint = SemanticSuccess, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("${FormatUtils.formatBpm(item.detectedBpm ?: 0f)} BPM", style = MaterialTheme.typography.labelLarge)
                                            }
                                        }
                                        BatchItemStatus.FAILED -> {
                                            Icon(Icons.Rounded.Error, contentDescription = "Failed", tint = MaterialTheme.colorScheme.error)
                                        }
                                        BatchItemStatus.PROCESSING -> {
                                            Text("${(item.progress * 100f).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                        else -> {
                                            Text(item.status.name, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                if (item.status == BatchItemStatus.PROCESSING) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    LinearProgressIndicator(progress = { item.progress }, modifier = Modifier.fillMaxWidth())
                                }
                                item.errorMessage?.let { err ->
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        var selectedIds by remember { mutableStateOf(allTracks.filter { it.bpmAnalysis == null }.map { it.trackId }.toSet()) }
        ModalBottomSheet(onDismissRequest = { showAddSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Select Tracks to Analyze", style = MaterialTheme.typography.titleMedium)
                    Button(
                        onClick = {
                            val chosen = allTracks.filter { it.trackId in selectedIds }
                            coordinator.enqueueTracks(chosen, forceReanalyze = true)
                            showAddSheet = false
                        },
                        enabled = selectedIds.isNotEmpty()
                    ) {
                        Text("Queue (${selectedIds.size})")
                    }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(allTracks, key = { it.trackId }) { track ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = track.trackId in selectedIds,
                                onCheckedChange = { checked ->
                                    selectedIds = if (checked) selectedIds + track.trackId else selectedIds - track.trackId
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(track.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
