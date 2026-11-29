package com.example.smartfileexplorer.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartfileexplorer.core.datastore.FileSortOption
import com.example.smartfileexplorer.core.datastore.FileViewMode
import com.example.smartfileexplorer.core.datastore.SettingsDataStore
import com.example.smartfileexplorer.core.permissions.PermissionManager
import com.example.smartfileexplorer.domain.model.FileCategory
import com.example.smartfileexplorer.domain.model.FileItem
import com.example.smartfileexplorer.domain.model.FileSearchFilter
import com.example.smartfileexplorer.domain.model.FileSourceType
import com.example.smartfileexplorer.domain.model.StorageCleanupReport
import com.example.smartfileexplorer.domain.repository.BrowseLocation
import com.example.smartfileexplorer.domain.repository.FileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ClipboardMode { NONE, COPY, MOVE }

data class FileClipboard(
    val items: List<FileItem> = emptyList(),
    val mode: ClipboardMode = ClipboardMode.NONE
)

data class FileBrowserUiState(
    val isLoading: Boolean = true,
    val roots: List<BrowseLocation> = emptyList(),
    val breadcrumbs: List<BrowseLocation> = emptyList(),
    val items: List<FileItem> = emptyList(),
    val activeCategory: FileCategory? = null,
    val searchFilter: FileSearchFilter = FileSearchFilter(),
    val isSearchActive: Boolean = false,
    val sortOption: FileSortOption = FileSortOption.NAME_ASC,
    val viewMode: FileViewMode = FileViewMode.LIST,
    val selectedIds: Set<String> = emptySet(),
    val clipboard: FileClipboard = FileClipboard(),
    val cleanupReport: StorageCleanupReport? = null,
    val isAnalyzingStorage: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    val currentLocation: BrowseLocation? get() = breadcrumbs.lastOrNull()
    val isMultiSelectMode: Boolean get() = selectedIds.isNotEmpty()
    val selectedItems: List<FileItem> get() = items.filter { it.id in selectedIds }
}

class FileBrowserViewModel(
    private val fileRepository: FileRepository,
    private val permissionManager: PermissionManager,
    private val settingsDataStore: SettingsDataStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(FileBrowserUiState())
    val uiState: StateFlow<FileBrowserUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val prefs = settingsDataStore.settingsFlow.first()
            _uiState.update {
                it.copy(
                    sortOption = prefs.defaultSortOption,
                    viewMode = prefs.defaultFileView
                )
            }
            loadInitialRoots()
        }
    }

    fun loadInitialRoots() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                val roots = fileRepository.getAccessibleRoots()
                val firstRoot = roots.firstOrNull()
                val children = if (firstRoot != null) {
                    fileRepository.listDirectory(firstRoot, _uiState.value.sortOption)
                } else emptyList()
                Triple(roots, firstRoot, children)
            }.onSuccess { (roots, firstRoot, children) ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        roots = roots,
                        breadcrumbs = listOfNotNull(firstRoot),
                        items = children,
                        activeCategory = null,
                        selectedIds = emptySet()
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun selectRoot(root: BrowseLocation) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    activeCategory = null,
                    isSearchActive = false,
                    searchFilter = FileSearchFilter(),
                    breadcrumbs = listOf(root),
                    selectedIds = emptySet()
                )
            }
            val list = fileRepository.listDirectory(root, _uiState.value.sortOption)
            _uiState.update { it.copy(isLoading = false, items = list) }
        }
    }

    fun openFolder(folder: FileItem) {
        if (!folder.isDirectory) return
        val nextLoc = BrowseLocation(
            id = folder.id,
            title = folder.name,
            uriString = folder.uriString,
            path = folder.path,
            isSafTree = folder.sourceType == FileSourceType.SAF_TREE
        )
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    activeCategory = null,
                    breadcrumbs = it.breadcrumbs + nextLoc,
                    selectedIds = emptySet()
                )
            }
            val list = fileRepository.listDirectory(nextLoc, _uiState.value.sortOption)
            _uiState.update { it.copy(isLoading = false, items = list) }
        }
    }

    fun navigateToBreadcrumb(index: Int) {
        val crumbs = _uiState.value.breadcrumbs
        if (index !in crumbs.indices) return
        val target = crumbs[index]
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    activeCategory = null,
                    breadcrumbs = crumbs.take(index + 1),
                    selectedIds = emptySet()
                )
            }
            val list = fileRepository.listDirectory(target, _uiState.value.sortOption)
            _uiState.update { it.copy(isLoading = false, items = list) }
        }
    }

    fun navigateUp(): Boolean {
        val crumbs = _uiState.value.breadcrumbs
        if (_uiState.value.activeCategory != null || _uiState.value.isSearchActive) {
            clearCategoryOrSearch()
            return true
        }
        if (crumbs.size > 1) {
            navigateToBreadcrumb(crumbs.lastIndex - 1)
            return true
        }
        return false
    }

    fun openCategory(category: FileCategory) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    activeCategory = category,
                    isSearchActive = false,
                    selectedIds = emptySet()
                )
            }
            val list = fileRepository.getFilesByCategory(category, _uiState.value.sortOption)
            _uiState.update { it.copy(isLoading = false, items = list) }
        }
    }

    fun clearCategoryOrSearch() {
        val current = _uiState.value.currentLocation
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeCategory = null,
                    isSearchActive = false,
                    searchFilter = FileSearchFilter(),
                    selectedIds = emptySet(),
                    isLoading = true
                )
            }
            val list = if (current != null) {
                fileRepository.listDirectory(current, _uiState.value.sortOption)
            } else emptyList()
            _uiState.update { it.copy(isLoading = false, items = list) }
        }
    }

    fun updateSearchFilter(filter: FileSearchFilter) {
        viewModelScope.launch {
            val active = filter.query.isNotBlank() ||
                filter.category != null ||
                filter.minSizeBytes > 0L ||
                filter.modifiedAfterMs > 0L
            _uiState.update {
                it.copy(
                    searchFilter = filter,
                    isSearchActive = active,
                    isLoading = true
                )
            }
            val results = if (active) {
                fileRepository.searchFiles(filter, _uiState.value.sortOption)
            } else {
                val cur = _uiState.value.currentLocation
                if (cur != null) fileRepository.listDirectory(cur, _uiState.value.sortOption) else emptyList()
            }
            _uiState.update { it.copy(isLoading = false, items = results) }
        }
    }

    fun setSortOption(option: FileSortOption) {
        _uiState.update { it.copy(sortOption = option) }
        refreshCurrentView()
    }

    fun toggleViewMode() {
        _uiState.update {
            val next = if (it.viewMode == FileViewMode.LIST) FileViewMode.GRID else FileViewMode.LIST
            it.copy(viewMode = next)
        }
    }

    fun toggleSelection(item: FileItem) {
        _uiState.update { state ->
            val next = if (item.id in state.selectedIds) {
                state.selectedIds - item.id
            } else {
                state.selectedIds + item.id
            }
            state.copy(selectedIds = next)
        }
    }

    fun selectAll() {
        _uiState.update { state ->
            state.copy(selectedIds = state.items.map { it.id }.toSet())
        }
    }

    fun deselectAll() {
        _uiState.update { it.copy(selectedIds = emptySet()) }
    }

    fun stageClipboard(items: List<FileItem>, mode: ClipboardMode) {
        _uiState.update {
            it.copy(
                clipboard = FileClipboard(items = items, mode = mode),
                selectedIds = emptySet(),
                statusMessage = "${items.size} item(s) ready to ${if (mode == ClipboardMode.COPY) "copy" else "move"}"
            )
        }
    }

    fun pasteClipboardHere() {
        val dest = _uiState.value.currentLocation ?: return
        val clip = _uiState.value.clipboard
        if (clip.items.isEmpty() || clip.mode == ClipboardMode.NONE) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val result = if (clip.mode == ClipboardMode.COPY) {
                fileRepository.copyItems(clip.items, dest)
            } else {
                fileRepository.moveItems(clip.items, dest)
            }
            result.onSuccess { count ->
                _uiState.update {
                    it.copy(
                        clipboard = FileClipboard(),
                        statusMessage = "${if (clip.mode == ClipboardMode.COPY) "Copied" else "Moved"} $count item(s)"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Operation failed") }
            }
            refreshCurrentView()
        }
    }

    fun createFolder(name: String) {
        val current = _uiState.value.currentLocation ?: return
        viewModelScope.launch {
            fileRepository.createFolder(current, name)
                .onSuccess {
                    _uiState.update { it.copy(statusMessage = "Folder '$name' created") }
                    refreshCurrentView()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Could not create folder") }
                }
        }
    }

    fun renameItem(item: FileItem, newName: String) {
        viewModelScope.launch {
            fileRepository.renameItem(item, newName)
                .onSuccess {
                    _uiState.update { it.copy(statusMessage = "Renamed to '$newName'") }
                    refreshCurrentView()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Rename failed") }
                }
        }
    }

    fun deleteItems(items: List<FileItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            fileRepository.deleteItems(items)
                .onSuccess { count ->
                    _uiState.update {
                        it.copy(
                            selectedIds = emptySet(),
                            statusMessage = "Deleted $count item(s)"
                        )
                    }
                    refreshCurrentView()
                    if (_uiState.value.cleanupReport != null) {
                        runStorageAnalysis()
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Delete failed") }
                }
        }
    }

    fun runStorageAnalysis() {
        viewModelScope.launch {
            _uiState.update { it.copy(isAnalyzingStorage = true) }
            runCatching { fileRepository.analyzeStorageCleanup() }
                .onSuccess { report ->
                    _uiState.update { it.copy(isAnalyzingStorage = false, cleanupReport = report) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isAnalyzingStorage = false, errorMessage = err.message) }
                }
        }
    }

    fun onSafTreeGranted(uri: Uri) {
        permissionManager.takePersistableTreePermission(uri)
        viewModelScope.launch {
            val roots = fileRepository.getAccessibleRoots()
            val added = roots.firstOrNull { it.uriString == uri.toString() }
            if (added != null) {
                _uiState.update { it.copy(roots = roots, statusMessage = "Authorized folder: ${added.title}") }
                selectRoot(added)
            } else {
                loadInitialRoots()
            }
        }
    }

    fun getShareUri(item: FileItem): Uri? = fileRepository.getShareUri(item)

    fun refreshCurrentView() {
        val state = _uiState.value
        when {
            state.isSearchActive -> updateSearchFilter(state.searchFilter)
            state.activeCategory != null -> openCategory(state.activeCategory)
            state.currentLocation != null -> {
                val loc = state.currentLocation ?: return
                viewModelScope.launch {
                    val list = fileRepository.listDirectory(loc, state.sortOption)
                    _uiState.update { it.copy(isLoading = false, items = list) }
                }
            }
        }
    }

    fun consumeMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }
}
