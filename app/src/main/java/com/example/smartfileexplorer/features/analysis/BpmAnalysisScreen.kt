package com.example.smartfileexplorer.features.analysis

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.smartfileexplorer.core.ui.EmptyStateCard
import com.example.smartfileexplorer.core.ui.WaveformBeatCanvas
import com.example.smartfileexplorer.core.utils.FormatUtils
import com.example.smartfileexplorer.domain.model.BpmAnalysisStatus
import com.example.smartfileexplorer.domain.model.TempoBracket
import com.example.smartfileexplorer.viewmodel.AnalysisRunState
import com.example.smartfileexplorer.viewmodel.BpmAnalysisUiState
import com.example.smartfileexplorer.viewmodel.BpmAnalysisViewModel
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SemanticSuccess
import com.example.ui.theme.SemanticWarning
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BpmAnalysisScreen(
    uiState: BpmAnalysisUiState,
    viewModel: BpmAnalysisViewModel,
    showWaveform: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(uiState.statusMessage, uiState.errorMessage) {
        val msg = uiState.errorMessage ?: uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeStatusMessage()
        }
    }

    LaunchedEffect(uiState.exportedPayload) {
        val payload = uiState.exportedPayload ?: return@LaunchedEffect
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, payload.first)
            putExtra(Intent.EXTRA_TEXT, payload.second)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Export BPM Analysis (${payload.first})"))
        viewModel.consumeExportedPayload()
    }

    Scaffold(
        modifier = modifier.testTag("bpm_analysis_screen"),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("BPM Studio Analyzer") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        val track = uiState.track
        if (track == null) {
            EmptyStateCard(
                title = "Track Not Found",
                subtitle = "This audio file is no longer available in the local library.",
                modifier = Modifier.padding(innerPadding)
            )
            return@Scaffold
        }

        val analysis = uiState.analysis
        val isTrackPlaying = uiState.playback.currentTrack?.trackId == track.trackId && uiState.playback.isPlaying
        val currentPosMs = if (uiState.playback.currentTrack?.trackId == track.trackId) uiState.playback.positionMs else 0L

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Selected track header
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${track.artist} • ${FormatUtils.formatDurationMs(track.durationMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = viewModel::togglePlayTrack,
                        modifier = Modifier.testTag("analysis_play_pause_btn")
                    ) {
                        Icon(
                            if (isTrackPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isTrackPlaying) "Pause" else "Play"
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isTrackPlaying) "Pause" else "Play")
                    }
                }
            }

            // Large BPM Readout Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = when (uiState.runState) {
                            AnalysisRunState.ANALYZING -> "ANALYZING LOCAL PCM & SPECTRAL FLUX..."
                            AnalysisRunState.ERROR -> "ANALYSIS FAILED"
                            AnalysisRunState.COMPLETED -> "STATUS: ${analysis?.status?.name ?: "COMPLETED"}"
                            AnalysisRunState.IDLE -> "READY FOR LOCAL DSP ANALYSIS"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Text(
                        text = if (analysis != null && analysis.primaryBpm > 0f) {
                            FormatUtils.formatBpm(analysis.primaryBpm)
                        } else {
                            "--"
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.displayLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("analysis_bpm_readout")
                    )

                    if (analysis != null && analysis.primaryBpm > 0f) {
                        val bracket = TempoBracket.forBpm(analysis.primaryBpm)
                        val confPct = (analysis.confidenceScore * 100f).roundToInt()
                        val confColor = when {
                            analysis.confidenceScore >= 0.7f -> SemanticSuccess
                            analysis.confidenceScore >= 0.45f -> SemanticWarning
                            else -> MaterialTheme.colorScheme.error
                        }
                        Text(
                            text = "${bracket.label} • Confidence $confPct%",
                            style = MaterialTheme.typography.titleSmall,
                            color = confColor
                        )
                    }

                    if (uiState.runState == AnalysisRunState.ANALYZING) {
                        LinearProgressIndicator(
                            progress = { uiState.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                        )
                        Text(
                            text = "${(uiState.progress * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    if (analysis?.status == BpmAnalysisStatus.LOW_CONFIDENCE || !analysis?.errorMessage.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Warning,
                                    contentDescription = "Low confidence warning",
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = analysis?.errorMessage ?: "Low rhythmic confidence detected.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            // Primary Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (uiState.runState == AnalysisRunState.ANALYZING) {
                    Button(
                        onClick = viewModel::stopAnalysis,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("analysis_stop_btn")
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Stop Analysis")
                    }
                } else {
                    Button(
                        onClick = { viewModel.analyze(forceReanalyze = analysis != null) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("analysis_start_btn")
                    ) {
                        Icon(
                            if (analysis != null) Icons.Rounded.Refresh else Icons.Rounded.GraphicEq,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (analysis != null) "Re-analyze" else "Analyze BPM")
                    }
                }
            }

            // Metrics & Alternatives when analyzed
            if (analysis != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricBox(
                        label = "Beat Interval",
                        value = if (analysis.beatIntervalMs > 0f) "${analysis.beatIntervalMs.roundToInt()} ms" else "--",
                        modifier = Modifier.weight(1f)
                    )
                    MetricBox(
                        label = "Detected Beats",
                        value = "${analysis.beatCount}",
                        modifier = Modifier.weight(1f)
                    )
                    MetricBox(
                        label = "Tempo Drift",
                        value = "±${String.format(java.util.Locale.US, "%.1f", analysis.tempoVariationBpm)}",
                        modifier = Modifier.weight(1f)
                    )
                }

                if (analysis.alternativeCandidates.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Alternative Tempo Candidates", style = MaterialTheme.typography.titleSmall)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            analysis.alternativeCandidates.forEach { cand ->
                                AssistChip(
                                    onClick = {},
                                    label = {
                                        Text("${FormatUtils.formatBpm(cand.bpm)} BPM (${cand.relation.lowercase().replace('_', ' ')})")
                                    }
                                )
                            }
                        }
                    }
                }

                if (showWaveform && analysis.waveformPeaks.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Waveform, Beat Grid & Tempo Curve", style = MaterialTheme.typography.titleSmall)
                        WaveformBeatCanvas(
                            waveformPeaks = analysis.waveformPeaks,
                            beatTimestampsMs = analysis.beatTimestampsMs,
                            tempoCurve = analysis.tempoCurve,
                            durationMs = track.durationMs.coerceAtLeast(1L),
                            positionMs = currentPosMs,
                            onSeekMs = viewModel::seekTo
                        )
                    }
                }

                // Save & Export row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = viewModel::saveResultExplicitly,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.BookmarkAdded, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Result")
                    }
                    OutlinedButton(
                        onClick = { viewModel.prepareExport(asCsv = false) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export JSON")
                    }
                    OutlinedButton(
                        onClick = { viewModel.prepareExport(asCsv = true) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("CSV")
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
