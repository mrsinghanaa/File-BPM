package com.example.smartfileexplorer.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.smartfileexplorer.core.utils.FormatUtils
import kotlin.math.max

/**
 * Interactive zoomable, scrollable waveform canvas with synchronized playback position,
 * beat grid lines, detected beat markers, and tap-to-seek.
 */
@Composable
fun WaveformBeatCanvas(
    waveformPeaks: List<Float>,
    beatTimestampsMs: List<Long>,
    tempoCurve: List<Float>,
    durationMs: Long,
    positionMs: Long,
    onSeekMs: (Long) -> Unit,
    modifier: Modifier = Modifier,
    showControls: Boolean = true
) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var scrollFraction by remember { mutableFloatStateOf(0f) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val beatColor = MaterialTheme.colorScheme.secondary
    val unplayedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val playheadColor = MaterialTheme.colorScheme.tertiary

    val safeDuration = max(durationMs, 1L)
    val playFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            if (showControls) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${FormatUtils.formatDurationMs(positionMs)} / ${FormatUtils.formatDurationMs(durationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${zoom.toInt()}x",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        IconButton(
                            onClick = {
                                zoom = (zoom - 0.5f).coerceAtLeast(1f)
                                if (zoom <= 1f) scrollFraction = 0f
                            },
                            modifier = Modifier.testTag("waveform_zoom_out")
                        ) {
                            Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out waveform")
                        }
                        IconButton(
                            onClick = { zoom = (zoom + 0.5f).coerceAtMost(6f) },
                            modifier = Modifier.testTag("waveform_zoom_in")
                        ) {
                            Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in waveform")
                        }
                    }
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .testTag("waveform_canvas")
                    .pointerInput(zoom, durationMs) {
                        detectTapGestures { offset ->
                            val visibleSpan = 1f / zoom
                            val maxOffset = (1f - visibleSpan).coerceAtLeast(0f)
                            val startFrac = (scrollFraction * maxOffset).coerceIn(0f, maxOffset)
                            val tappedFrac = (startFrac + (offset.x / size.width.toFloat()) * visibleSpan)
                                .coerceIn(0f, 1f)
                            onSeekMs((tappedFrac * safeDuration).toLong())
                        }
                    }
                    .pointerInput(zoom) {
                        detectHorizontalDragGestures { _, dragAmount ->
                            if (zoom > 1f) {
                                val deltaFrac = -dragAmount / (size.width.toFloat() * zoom)
                                scrollFraction = (scrollFraction + deltaFrac).coerceIn(0f, 1f)
                            }
                        }
                    }
            ) {
                val width = size.width
                val height = size.height
                val centerY = height * 0.52f

                val visibleSpan = 1f / zoom
                val maxStart = (1f - visibleSpan).coerceAtLeast(0f)
                val startFrac = (scrollFraction * maxStart).coerceIn(0f, maxStart)
                val endFrac = (startFrac + visibleSpan).coerceAtMost(1f)

                // Draw horizontal center baseline & beat grid ticks
                drawLine(
                    color = gridColor,
                    start = Offset(0f, centerY),
                    end = Offset(width, centerY),
                    strokeWidth = 1.dp.toPx()
                )

                // Draw detected beat grid markers
                beatTimestampsMs.forEach { beatMs ->
                    val frac = beatMs.toFloat() / safeDuration.toFloat()
                    if (frac in startFrac..endFrac) {
                        val x = ((frac - startFrac) / visibleSpan) * width
                        drawLine(
                            color = beatColor.copy(alpha = 0.55f),
                            start = Offset(x, 6f),
                            end = Offset(x, height - 6f),
                            strokeWidth = 1.5.dp.toPx()
                        )
                        drawCircle(
                            color = beatColor,
                            radius = 3.dp.toPx(),
                            center = Offset(x, 8.dp.toPx())
                        )
                    }
                }

                // Draw waveform bars
                val peaks = if (waveformPeaks.isNotEmpty()) waveformPeaks else List(64) { 0.25f }
                val totalBars = peaks.size
                val barSlotWidth = width / (totalBars * visibleSpan).coerceAtLeast(1f)
                val barWidth = (barSlotWidth * 0.65f).coerceIn(2f, 14f)

                peaks.forEachIndexed { idx, amp ->
                    val barFrac = idx.toFloat() / totalBars.toFloat()
                    if (barFrac in (startFrac - 0.02f)..(endFrac + 0.02f)) {
                        val x = ((barFrac - startFrac) / visibleSpan) * width
                        val barHalfHeight = (amp.coerceIn(0.06f, 1f) * (height * 0.38f))
                        val color: Color = if (barFrac <= playFraction) primaryColor else unplayedColor
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(x, centerY - barHalfHeight),
                            size = Size(barWidth, barHalfHeight * 2f),
                            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                        )
                    }
                }

                // Draw section-wise tempo variation trend line along bottom strip if available
                if (tempoCurve.size >= 2) {
                    val minT = tempoCurve.minOrNull() ?: 60f
                    val maxT = (tempoCurve.maxOrNull() ?: 140f).coerceAtLeast(minT + 1f)
                    val path = Path()
                    tempoCurve.forEachIndexed { i, bpmVal ->
                        val frac = i.toFloat() / (tempoCurve.size - 1).toFloat()
                        val x = ((frac - startFrac) / visibleSpan) * width
                        val normY = 1f - ((bpmVal - minT) / (maxT - minT)).coerceIn(0f, 1f)
                        val y = height - 18.dp.toPx() + normY * 14.dp.toPx()
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = playheadColor.copy(alpha = 0.7f),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }

                // Draw live playhead
                if (playFraction in startFrac..endFrac) {
                    val playX = ((playFraction - startFrac) / visibleSpan) * width
                    drawLine(
                        color = playheadColor,
                        start = Offset(playX, 0f),
                        end = Offset(playX, height),
                        strokeWidth = 2.5.dp.toPx()
                    )
                    drawCircle(
                        color = playheadColor,
                        radius = 5.dp.toPx(),
                        center = Offset(playX, centerY)
                    )
                }
            }
        }
    }
}
