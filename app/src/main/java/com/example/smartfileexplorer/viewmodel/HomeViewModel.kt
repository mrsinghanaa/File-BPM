package com.example.smartfileexplorer.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartfileexplorer.core.permissions.PermissionManager
import com.example.smartfileexplorer.domain.model.FileItem
import com.example.smartfileexplorer.domain.model.StorageCleanupReport
import com.example.smartfileexplorer.domain.model.StorageSummary
import com.example.smartfileexplorer.domain.repository.BrowseLocation
import com.example.smartfileexplorer.domain.repository.FileRepository
import com.example.smartfileexplorer.domain.repository.MusicRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = true,
    val storageSummary: StorageSummary? = null,
    val cleanupReport: StorageCleanupReport? = null,
    val quickAccessRoots: List<BrowseLocation> = emptyList(),
    val recentlyOpened: List<FileItem> = emptyList(),
    val hasAudioPermission: Boolean = false,
    val errorMessage: String? = null
)

class HomeViewModel(
    private val fileRepository: FileRepository,
    private val musicRepository: MusicRepository,
    private val permissionManager: PermissionManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = it.storageSummary == null,
                    hasAudioPermission = permissionManager.hasAudioPermission(),
                    errorMessage = null
                )
            }
            runCatching {
                val summary = fileRepository.getStorageSummary()
                val roots = fileRepository.getAccessibleRoots()
                val cleanup = fileRepository.analyzeStorageCleanup()
                Triple(summary, roots, cleanup)
            }.onSuccess { (summary, roots, cleanup) ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        storageSummary = summary,
                        quickAccessRoots = roots,
                        cleanupReport = cleanup
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Unable to read storage metrics"
                    )
                }
            }
        }
    }

    fun onSafFolderGranted(uri: Uri) {
        permissionManager.takePersistableTreePermission(uri)
        viewModelScope.launch {
            musicRepository.refreshMusicLibrary()
            refresh()
        }
    }

    fun recordRecentlyOpened(item: FileItem) {
        _uiState.update { state ->
            val updated = (listOf(item) + state.recentlyOpened.filterNot { it.id == item.id }).take(10)
            state.copy(recentlyOpened = updated)
        }
    }
}
