package com.example.smartfileexplorer.features.storage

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.smartfileexplorer.core.ui.ConfirmDeleteDialog
import com.example.smartfileexplorer.core.ui.EmptyStateCard
import com.example.smartfileexplorer.core.ui.FileIconBadge
import com.example.smartfileexplorer.core.utils.FormatUtils
import com.example.smartfileexplorer.domain.model.FileItem
import com.example.smartfileexplorer.viewmodel.FileBrowserUiState
import com.example.smartfileexplorer.viewmodel.FileBrowserViewModel

enum class StorageSectionTab(val label: String) {
    DUPLICATES("Duplicates (SHA-256)"),
    LARGE("Large Files"),
    EMPTY_FOLDERS("Empty Folders"),
    OLD_DOWNLOADS("Old Downloads"),
    APKS("APKs"),
    ARCHIVES("Archives"),
    RECENT("Recently Modified")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageAnalyzerScreen(
    uiState: FileBrowserUiState,
    viewModel: FileBrowserViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableStateOf(StorageSectionTab.DUPLICATES) }
    var checkedItems by remember { mutableStateOf<Map<String, FileItem>>(emptyMap()) }
    var showConfirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (uiState.cleanupReport == null) {
            viewModel.runStorageAnalysis()
        }
    }

    Scaffold(
        modifier = modifier.testTag("storage_analyzer_screen"),
        topBar = {
            TopAppBar(
                title = { Text("Storage Analyzer") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::runStorageAnalysis) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Re-scan storage")
                    }
                }
            )
        },
        bottomBar = {
            if (checkedItems.isNotEmpty()) {
                Surface(tonalElevation = 4.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val totalBytes = checkedItems.values.sumOf { it.sizeBytes }
                        Column {
                            Text(
                                text = "${checkedItems.size} selected",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Reclaim ${FormatUtils.formatFileSize(totalBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Button(
                            onClick = { showConfirmDelete = true },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Delete Selected")
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        val report = uiState.cleanupReport
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (uiState.isAnalyzingStorage) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (report != null) {
                // Media & category breakdown bar
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Category Breakdown", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Potential cleanup: ${FormatUtils.formatFileSize(report.totalReclaimableBytes)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        val total = (report.imageBytes + report.videoBytes + report.audioBytes + report.documentBytes + report.otherBytes).coerceAtLeast(1L)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(12.dp)
                                .clip(RoundedCornerShape(50))
                        ) {
                            BreakdownSegment(report.imageBytes.toFloat() / total, Color(0xFF10B981))
                            BreakdownSegment(report.videoBytes.toFloat() / total, Color(0xFF8B5CF6))
                            BreakdownSegment(report.audioBytes.toFloat() / total, MaterialTheme.colorScheme.primary)
                            BreakdownSegment(report.documentBytes.toFloat() / total, Color(0xFF3B82F6))
                            BreakdownSegment(report.otherBytes.toFloat() / total, Color(0xFF64748B))
                        }
                        Text(
                            text = "Images ${FormatUtils.formatFileSize(report.imageBytes)} • Videos ${FormatUtils.formatFileSize(report.videoBytes)} • Audio ${FormatUtils.formatFileSize(report.audioBytes)} • Docs ${FormatUtils.formatFileSize(report.documentBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StorageSectionTab.entries.forEach { tab ->
                    FilterChip(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        label = { Text(tab.label) }
                    )
                }
            }

            if (report == null) {
                EmptyStateCard(
                    title = "Scanning Storage...",
                    subtitle = "Computing file categories and SHA-256 duplicate hashes locally.",
                    icon = Icons.Rounded.CleaningServices
                )
            } else {
                when (selectedTab) {
                    StorageSectionTab.DUPLICATES -> {
                        if (report.duplicateGroups.isEmpty()) {
                            EmptyStateCard(
                                title = "No Duplicate Files Found",
                                subtitle = "Files are verified by exact byte size and SHA-256 hash, never by filename alone.",
                                icon = Icons.Rounded.CleaningServices
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(report.duplicateGroups, key = { it.sha256 }) { group ->
                                    Surface(
                                        shape = MaterialTheme.shapes.medium,
                                        color = MaterialTheme.colorScheme.surface,
                                        tonalElevation = 1.dp
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text(
                                                text = "${group.files.size} identical files • ${FormatUtils.formatFileSize(group.fileSizeBytes)} each",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "SHA-256: ${group.sha256.take(18)}...",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            group.files.forEach { file ->
                                                AnalyzerSelectableRow(
                                                    item = file,
                                                    checked = file.id in checkedItems,
                                                    onToggle = {
                                                        checkedItems = if (file.id in checkedItems) {
                                                            checkedItems - file.id
                                                        } else {
                                                            checkedItems + (file.id to file)
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        val list = when (selectedTab) {
                            StorageSectionTab.LARGE -> report.largeFiles
                            StorageSectionTab.EMPTY_FOLDERS -> report.emptyFolders
                            StorageSectionTab.OLD_DOWNLOADS -> report.oldDownloads
                            StorageSectionTab.APKS -> report.apkFiles
                            StorageSectionTab.ARCHIVES -> report.archiveFiles
                            StorageSectionTab.RECENT -> report.recentlyModified
                            StorageSectionTab.DUPLICATES -> emptyList()
                        }
                        if (list.isEmpty()) {
                            EmptyStateCard(
                                title = "Nothing in ${selectedTab.label}",
                                subtitle = "No cleanup candidates detected in your currently accessible folders.",
                                icon = Icons.Rounded.CleaningServices
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(list, key = { it.id }) { item ->
                                    AnalyzerSelectableRow(
                                        item = item,
                                        checked = item.id in checkedItems,
                                        onToggle = {
                                            checkedItems = if (item.id in checkedItems) {
                                                checkedItems - item.id
                                            } else {
                                                checkedItems + (item.id to item)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConfirmDelete) {
        val list = checkedItems.values.toList()
        ConfirmDeleteDialog(
            title = "Delete Cleanup Candidates",
            message = "Permanently delete ${list.size} selected item(s)? No files are ever deleted automatically.",
            onConfirm = {
                viewModel.deleteItems(list)
                checkedItems = emptyMap()
                showConfirmDelete = false
            },
            onDismiss = { showConfirmDelete = false }
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BreakdownSegment(fraction: Float, color: Color) {
    if (fraction > 0.005f) {
        Box(
            modifier = Modifier
                .weight(fraction)
                .height(12.dp)
                .background(color)
        )
    }
}

@Composable
private fun AnalyzerSelectableRow(
    item: FileItem,
    checked: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
            FileIconBadge(item, modifier = Modifier.size(36.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${FormatUtils.formatFileSize(item.sizeBytes)} • ${item.path}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
