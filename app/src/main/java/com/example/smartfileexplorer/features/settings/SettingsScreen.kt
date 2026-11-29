package com.example.smartfileexplorer.features.settings

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.smartfileexplorer.core.datastore.AnalysisQuality
import com.example.smartfileexplorer.core.datastore.FileSortOption
import com.example.smartfileexplorer.core.datastore.FileViewMode
import com.example.smartfileexplorer.core.datastore.ThemeMode
import com.example.smartfileexplorer.viewmodel.SettingsUiState
import com.example.smartfileexplorer.viewmodel.SettingsViewModel
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onRequestAudioPermission: () -> Unit,
    onRequestSafFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var showClearCacheDialog by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.statusMessage) {
        uiState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeStatusMessage()
        }
    }

    LaunchedEffect(uiState.exportPayload) {
        val payload = uiState.exportPayload ?: return@LaunchedEffect
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, payload.first)
            putExtra(Intent.EXTRA_TEXT, payload.second)
        }
        context.startActivity(Intent.createChooser(intent, "Export BPM Database (${payload.first})"))
        viewModel.consumeExportPayload()
    }

    val settings = uiState.settings

    Scaffold(
        modifier = modifier.testTag("settings_screen"),
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("Settings", style = MaterialTheme.typography.titleLarge)
            }

            // Appearance
            item {
                SettingsSectionCard("Appearance & Theme") {
                    Text("Theme Mode", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SettingsSwitchRow(
                            title = "Material You Dynamic Color",
                            subtitle = "Adapt app palette from device wallpaper",
                            checked = settings.dynamicColor,
                            onCheckedChange = viewModel::setDynamicColor
                        )
                    }
                }
            }

            // File Explorer Defaults
            item {
                SettingsSectionCard("File Explorer Defaults") {
                    Text("Default View", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FileViewMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.defaultFileView == mode,
                                onClick = { viewModel.setDefaultFileView(mode) },
                                label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                    Text("Default Sorting", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            FileSortOption.NAME_ASC to "Name",
                            FileSortOption.DATE_DESC to "Date",
                            FileSortOption.SIZE_DESC to "Size",
                            FileSortOption.TYPE_ASC to "Type"
                        ).forEach { (opt, label) ->
                            FilterChip(
                                selected = settings.defaultSortOption == opt,
                                onClick = { viewModel.setDefaultSortOption(opt) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }

            // DSP BPM Engine Settings
            item {
                SettingsSectionCard("Local BPM Analysis Engine") {
                    Text("Audio Analysis Quality", style = MaterialTheme.typography.titleSmall)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AnalysisQuality.entries.forEach { quality ->
                            FilterChip(
                                selected = settings.analysisQuality == quality,
                                onClick = { viewModel.setAnalysisQuality(quality) },
                                label = { Text(quality.label) }
                            )
                        }
                    }

                    Text(
                        text = "BPM Search Range: ${settings.minBpmRange} - ${settings.maxBpmRange} BPM",
                        style = MaterialTheme.typography.titleSmall
                    )
                    RangeSlider(
                        value = settings.minBpmRange.toFloat()..settings.maxBpmRange.toFloat(),
                        onValueChange = { r ->
                            viewModel.setBpmRange(r.start.roundToInt(), r.endInclusive.roundToInt())
                        },
                        valueRange = 40f..240f
                    )

                    Text(
                        text = "Batch Analysis Concurrency: ${settings.analysisConcurrency} worker(s)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = settings.analysisConcurrency.toFloat(),
                        onValueChange = { viewModel.setConcurrency(it.roundToInt()) },
                        valueRange = 1f..3f,
                        steps = 1
                    )

                    SettingsSwitchRow(
                        title = "Show Waveform & Beat Grid",
                        subtitle = "Render interactive waveform canvas in Player & Analyzer",
                        checked = settings.showWaveform,
                        onCheckedChange = viewModel::setShowWaveform
                    )

                    SettingsSwitchRow(
                        title = "Auto-Analyze Newly Added Tracks",
                        subtitle = "Opt-in: automatically queue newly detected music files for local BPM analysis",
                        checked = settings.autoAnalyzeNewTracks,
                        onCheckedChange = viewModel::setAutoAnalyzeNewTracks
                    )
                }
            }

            // Playback Behavior
            item {
                SettingsSectionCard("Playback Behavior") {
                    SettingsSwitchRow(
                        title = "Pause on Audio Focus Loss",
                        subtitle = "Respect calls, navigation prompts, and other media apps",
                        checked = settings.pauseOnAudioFocusLoss,
                        onCheckedChange = viewModel::setPauseOnAudioFocusLoss
                    )
                    SettingsSwitchRow(
                        title = "Pause on Headset Disconnect",
                        subtitle = "Stop playback automatically when headphones/Bluetooth unplug",
                        checked = settings.pauseOnHeadphoneDisconnect,
                        onCheckedChange = viewModel::setPauseOnHeadphoneDisconnect
                    )
                }
            }

            // Storage Permissions & Battery Guidance
            item {
                SettingsSectionCard("Permissions & System Access") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Device Audio Permission", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (uiState.hasAudioPermission) "Granted" else "Not granted",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!uiState.hasAudioPermission) {
                            OutlinedButton(onClick = onRequestAudioPermission) {
                                Text("Grant")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Authorized SAF Folders (${uiState.authorizedFolders.size})", style = MaterialTheme.typography.titleSmall)
                            Text("Persistent user-selected directory access", style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(onClick = onRequestSafFolder) {
                            Text("Add Folder")
                        }
                    }

                    uiState.authorizedFolders.forEach { saf ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = saf.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { viewModel.revokeSafFolder(saf.uri) }) {
                                Icon(Icons.Rounded.FolderOff, contentDescription = "Revoke folder access")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Battery Optimization Guidance", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "For large batch BPM jobs, set battery usage to Unrestricted in Android App Info.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Data, Export & Privacy
            item {
                SettingsSectionCard("Database, Export & Privacy") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.exportAllResults(asCsv = false) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export JSON")
                        }
                        OutlinedButton(
                            onClick = { viewModel.exportAllResults(asCsv = true) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Export CSV")
                        }
                    }

                    OutlinedButton(
                        onClick = { showClearCacheDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Clear Saved BPM Analysis Cache", color = MaterialTheme.colorScheme.error)
                    }

                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("100% Local & Private Processing", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "All file browsing, SHA-256 duplicate verification, audio playback, and BPM DSP analysis run strictly offline on your device. Zero network permissions are requested.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    val pkgInfo = remember {
                        runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
                    }
                    Text(
                        text = "Smart File Explorer v${pkgInfo?.versionName ?: "1.0"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showClearCacheDialog) {
        AlertDialog(
            onDismissRequest = { showClearCacheDialog = false },
            title = { Text("Clear BPM Cache?") },
            text = { Text("This deletes all saved BPM analysis records from the local Room database. Audio files on disk are untouched.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAnalysisCache()
                        showClearCacheDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Clear Cache")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
