package com.example.smartfileexplorer.features.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.smartfileexplorer.core.datastore.FileSortOption
import com.example.smartfileexplorer.core.datastore.FileViewMode
import com.example.smartfileexplorer.core.ui.ConfirmDeleteDialog
import com.example.smartfileexplorer.core.ui.EmptyStateCard
import com.example.smartfileexplorer.core.ui.FileIconBadge
import com.example.smartfileexplorer.core.ui.FilePropertiesDialog
import com.example.smartfileexplorer.core.ui.TextInputDialog
import com.example.smartfileexplorer.core.utils.FormatUtils
import com.example.smartfileexplorer.domain.model.FileCategory
import com.example.smartfileexplorer.domain.model.FileItem
import com.example.smartfileexplorer.domain.model.FileSearchFilter
import com.example.smartfileexplorer.viewmodel.ClipboardMode
import com.example.smartfileexplorer.viewmodel.FileBrowserUiState
import com.example.smartfileexplorer.viewmodel.FileBrowserViewModel

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BrowseScreen(
    uiState: FileBrowserUiState,
    viewModel: FileBrowserViewModel,
    onRequestSafFolder: () -> Unit,
    onOpenWithExternal: (FileItem) -> Unit,
    onShareItem: (FileItem) -> Unit,
    onPlayAudioFile: (FileItem) -> Unit,
    onAnalyzeAudioFile: (FileItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var itemToRename by remember { mutableStateOf<FileItem?>(null) }
    var itemsToDelete by remember { mutableStateOf<List<FileItem>?>(null) }
    var itemProperties by remember { mutableStateOf<FileItem?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    var searchText by remember(uiState.searchFilter.query) { mutableStateOf(uiState.searchFilter.query) }

    BackHandler(enabled = uiState.isMultiSelectMode || uiState.breadcrumbs.size > 1 || uiState.activeCategory != null || uiState.isSearchActive) {
        if (uiState.isMultiSelectMode) {
            viewModel.deselectAll()
        } else {
            viewModel.navigateUp()
        }
    }

    LaunchedEffect(uiState.statusMessage, uiState.errorMessage) {
        val msg = uiState.errorMessage ?: uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeMessages()
        }
    }

    Scaffold(
        modifier = modifier.testTag("browse_screen"),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (!uiState.isMultiSelectMode && uiState.activeCategory == null && !uiState.isSearchActive) {
                FloatingActionButton(
                    onClick = { showCreateFolderDialog = true },
                    modifier = Modifier.testTag("browse_create_folder_fab")
                ) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Create folder")
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Top bar or multi-select bar
            if (uiState.isMultiSelectMode) {
                MultiSelectActionBar(
                    selectedCount = uiState.selectedIds.size,
                    onClose = viewModel::deselectAll,
                    onSelectAll = viewModel::selectAll,
                    onCopy = { viewModel.stageClipboard(uiState.selectedItems, ClipboardMode.COPY) },
                    onMove = { viewModel.stageClipboard(uiState.selectedItems, ClipboardMode.MOVE) },
                    onDelete = { itemsToDelete = uiState.selectedItems },
                    onShare = { uiState.selectedItems.firstOrNull()?.let(onShareItem) }
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (uiState.breadcrumbs.size > 1 || uiState.activeCategory != null || uiState.isSearchActive) {
                            IconButton(onClick = { viewModel.navigateUp() }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Navigate up")
                            }
                        }
                        Text(
                            text = uiState.activeCategory?.displayName
                                ?: if (uiState.isSearchActive) "Search Results" else "File Explorer",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    Row {
                        IconButton(onClick = { showFilters = !showFilters }) {
                            Icon(Icons.Rounded.FilterList, contentDescription = "Toggle search filters")
                        }
                        Box {
                            IconButton(
                                onClick = { showSortMenu = true },
                                modifier = Modifier.testTag("browse_sort_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort files")
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false }
                            ) {
                                FileSortOption.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                when (option) {
                                                    FileSortOption.NAME_ASC -> "Name (A-Z)"
                                                    FileSortOption.NAME_DESC -> "Name (Z-A)"
                                                    FileSortOption.DATE_DESC -> "Date Modified"
                                                    FileSortOption.SIZE_DESC -> "File Size"
                                                    FileSortOption.TYPE_ASC -> "File Type"
                                                }
                                            )
                                        },
                                        onClick = {
                                            viewModel.setSortOption(option)
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = viewModel::toggleViewMode,
                            modifier = Modifier.testTag("browse_view_toggle")
                        ) {
                            Icon(
                                imageVector = if (uiState.viewMode == FileViewMode.LIST) {
                                    Icons.Rounded.GridView
                                } else {
                                    Icons.Rounded.ViewList
                                },
                                contentDescription = "Toggle list or grid view"
                            )
                        }
                    }
                }
            }

            // Search Bar
            OutlinedTextField(
                value = searchText,
                onValueChange = { value ->
                    searchText = value
                    viewModel.updateSearchFilter(uiState.searchFilter.copy(query = value))
                },
                placeholder = { Text("Search files & folders...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchText.isNotEmpty()) {
                        IconButton(onClick = {
                            searchText = ""
                            viewModel.updateSearchFilter(uiState.searchFilter.copy(query = ""))
                        }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .testTag("browse_search_input")
            )

            // Expandable Filter Chips (Type / Size / Date)
            if (showFilters) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = uiState.searchFilter.minSizeBytes >= 10_000_000L,
                        onClick = {
                            val nextMin = if (uiState.searchFilter.minSizeBytes >= 10_000_000L) 0L else 10_000_000L
                            viewModel.updateSearchFilter(uiState.searchFilter.copy(minSizeBytes = nextMin))
                        },
                        label = { Text("> 10 MB") }
                    )
                    FilterChip(
                        selected = uiState.searchFilter.modifiedAfterMs > 0L,
                        onClick = {
                            val weekAgo = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
                            val nextDate = if (uiState.searchFilter.modifiedAfterMs > 0L) 0L else weekAgo
                            viewModel.updateSearchFilter(uiState.searchFilter.copy(modifiedAfterMs = nextDate))
                        },
                        label = { Text("Last 7 days") }
                    )
                    listOf(
                        FileCategory.AUDIO,
                        FileCategory.IMAGES,
                        FileCategory.VIDEOS,
                        FileCategory.DOCUMENTS,
                        FileCategory.APKS,
                        FileCategory.ARCHIVES
                    ).forEach { cat ->
                        FilterChip(
                            selected = uiState.searchFilter.category == cat,
                            onClick = {
                                val nextCat = if (uiState.searchFilter.category == cat) null else cat
                                viewModel.updateSearchFilter(uiState.searchFilter.copy(category = nextCat))
                            },
                            label = { Text(cat.displayName) }
                        )
                    }
                }
            }

            // Root selector + Grant SAF button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = false,
                    onClick = onRequestSafFolder,
                    leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("+ Authorize Folder") }
                )
                uiState.roots.forEach { root ->
                    val isCurrentRoot = uiState.breadcrumbs.firstOrNull()?.id == root.id && uiState.activeCategory == null
                    FilterChip(
                        selected = isCurrentRoot,
                        onClick = { viewModel.selectRoot(root) },
                        label = { Text(root.title) }
                    )
                }
            }

            // Breadcrumbs
            if (uiState.breadcrumbs.isNotEmpty() && uiState.activeCategory == null && !uiState.isSearchActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    uiState.breadcrumbs.forEachIndexed { idx, loc ->
                        TextButton(onClick = { viewModel.navigateToBreadcrumb(idx) }) {
                            Text(
                                text = loc.title,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                        if (idx < uiState.breadcrumbs.lastIndex) {
                            Text("/", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // Clipboard Paste Banner
            if (uiState.clipboard.items.isNotEmpty() && uiState.activeCategory == null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${uiState.clipboard.items.size} item(s) staged for ${uiState.clipboard.mode.name.lowercase()}",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Row {
                            TextButton(onClick = { viewModel.stageClipboard(emptyList(), ClipboardMode.NONE) }) {
                                Text("Cancel")
                            }
                            TextButton(onClick = viewModel::pasteClipboardHere) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Paste Here")
                            }
                        }
                    }
                }
            }

            if (uiState.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (uiState.items.isEmpty() && !uiState.isLoading) {
                EmptyStateCard(
                    title = if (uiState.isSearchActive) "No Matching Files" else "Folder Is Empty",
                    subtitle = if (uiState.isSearchActive) {
                        "Try adjusting your search query or clearing active category filters."
                    } else {
                        "Create a new folder or authorize a device directory via SAF."
                    },
                    icon = Icons.Rounded.FolderOpen,
                    actionLabel = "Authorize Device Folder",
                    onAction = onRequestSafFolder
                )
            } else if (uiState.viewMode == FileViewMode.LIST) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(uiState.items, key = { it.id }) { item ->
                        val isSelected = item.id in uiState.selectedIds
                        FileListRow(
                            item = item,
                            isSelected = isSelected,
                            onClick = {
                                if (uiState.isMultiSelectMode) {
                                    viewModel.toggleSelection(item)
                                } else if (item.isDirectory) {
                                    viewModel.openFolder(item)
                                } else if (FormatUtils.isAudioFile(item.name, item.mimeType)) {
                                    onPlayAudioFile(item)
                                } else {
                                    onOpenWithExternal(item)
                                }
                            },
                            onLongClick = { viewModel.toggleSelection(item) },
                            onOpenWith = { onOpenWithExternal(item) },
                            onShare = { onShareItem(item) },
                            onRename = { itemToRename = item },
                            onCopy = { viewModel.stageClipboard(listOf(item), ClipboardMode.COPY) },
                            onMove = { viewModel.stageClipboard(listOf(item), ClipboardMode.MOVE) },
                            onDelete = { itemsToDelete = listOf(item) },
                            onProperties = { itemProperties = item },
                            onAnalyzeBpm = { onAnalyzeAudioFile(item) }
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(140.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.items, key = { it.id }) { item ->
                        val isSelected = item.id in uiState.selectedIds
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        if (uiState.isMultiSelectMode) viewModel.toggleSelection(item)
                                        else if (item.isDirectory) viewModel.openFolder(item)
                                        else if (FormatUtils.isAudioFile(item.name, item.mimeType)) onPlayAudioFile(item)
                                        else onOpenWithExternal(item)
                                    },
                                    onLongClick = { viewModel.toggleSelection(item) }
                                ),
                            shape = MaterialTheme.shapes.medium,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            tonalElevation = 1.dp
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                FileIconBadge(item)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (item.isDirectory) "${item.childCount} items" else FormatUtils.formatFileSize(item.sizeBytes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateFolderDialog) {
        TextInputDialog(
            title = "Create Folder",
            label = "Folder name",
            confirmLabel = "Create",
            onConfirm = { name ->
                viewModel.createFolder(name)
                showCreateFolderDialog = false
            },
            onDismiss = { showCreateFolderDialog = false }
        )
    }

    itemToRename?.let { target ->
        TextInputDialog(
            title = "Rename",
            label = "New name",
            initialValue = target.name,
            confirmLabel = "Rename",
            onConfirm = { newName ->
                viewModel.renameItem(target, newName)
                itemToRename = null
            },
            onDismiss = { itemToRename = null }
        )
    }

    itemsToDelete?.let { targets ->
        ConfirmDeleteDialog(
            title = "Confirm Delete",
            message = "Permanently delete ${targets.size} selected item(s)? This cannot be undone.",
            onConfirm = {
                viewModel.deleteItems(targets)
                itemsToDelete = null
            },
            onDismiss = { itemsToDelete = null }
        )
    }

    itemProperties?.let { item ->
        FilePropertiesDialog(item = item, onDismiss = { itemProperties = null })
    }
}

@Composable
private fun MultiSelectActionBar(
    selectedCount: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit
) {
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
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Deselect all")
                }
                Text(
                    text = "$selectedCount selected",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Row {
                IconButton(onClick = onSelectAll) {
                    Icon(Icons.Rounded.DoneAll, contentDescription = "Select all")
                }
                IconButton(onClick = onCopy) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy selected")
                }
                IconButton(onClick = onMove) {
                    Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = "Move selected")
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share selected")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete selected", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListRow(
    item: FileItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpenWith: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onProperties: () -> Unit,
    onAnalyzeBpm: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isAudio = !item.isDirectory && FormatUtils.isAudioFile(item.name, item.mimeType)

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
                    modifier = Modifier.size(44.dp).padding(8.dp)
                )
            } else {
                FileIconBadge(item)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (item.isDirectory) {
                        "${item.childCount} item(s) • ${FormatUtils.formatDate(item.lastModifiedMs)}"
                    } else {
                        "${FormatUtils.formatFileSize(item.sizeBytes)} • ${FormatUtils.formatDate(item.lastModifiedMs)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isAudio) {
                IconButton(onClick = onAnalyzeBpm) {
                    Icon(
                        Icons.Rounded.GraphicEq,
                        contentDescription = "Analyze BPM",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "File options")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (isAudio) {
                        DropdownMenuItem(
                            text = { Text("Play Audio") },
                            leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                            onClick = { menuExpanded = false; onClick() }
                        )
                        DropdownMenuItem(
                            text = { Text("Analyze BPM") },
                            leadingIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null) },
                            onClick = { menuExpanded = false; onAnalyzeBpm() }
                        )
                    }
                    if (!item.isDirectory) {
                        DropdownMenuItem(
                            text = { Text("Open With") },
                            leadingIcon = { Icon(Icons.Rounded.OpenInNew, contentDescription = null) },
                            onClick = { menuExpanded = false; onOpenWith() }
                        )
                        DropdownMenuItem(
                            text = { Text("Share") },
                            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                            onClick = { menuExpanded = false; onShare() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                        onClick = { menuExpanded = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text("Copy") },
                        leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                        onClick = { menuExpanded = false; onCopy() }
                    )
                    DropdownMenuItem(
                        text = { Text("Move") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null) },
                        onClick = { menuExpanded = false; onMove() }
                    )
                    DropdownMenuItem(
                        text = { Text("Properties") },
                        leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                        onClick = { menuExpanded = false; onProperties() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuExpanded = false; onDelete() }
                    )
                }
            }
        }
    }
}
