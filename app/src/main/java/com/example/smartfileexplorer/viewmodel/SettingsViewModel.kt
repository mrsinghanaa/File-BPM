package com.example.smartfileexplorer.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartfileexplorer.core.datastore.AnalysisQuality
import com.example.smartfileexplorer.core.datastore.AppSettings
import com.example.smartfileexplorer.core.datastore.FileSortOption
import com.example.smartfileexplorer.core.datastore.FileViewMode
import com.example.smartfileexplorer.core.datastore.SettingsDataStore
import com.example.smartfileexplorer.core.datastore.ThemeMode
import com.example.smartfileexplorer.core.permissions.PersistedSafRoot
import com.example.smartfileexplorer.core.permissions.PermissionManager
import com.example.smartfileexplorer.domain.repository.BpmRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val hasAudioPermission: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val authorizedFolders: List<PersistedSafRoot> = emptyList(),
    val statusMessage: String? = null,
    val exportPayload: Pair<String, String>? = null
)

class SettingsViewModel(
    private val settingsDataStore: SettingsDataStore,
    private val permissionManager: PermissionManager,
    private val bpmRepository: BpmRepository
) : ViewModel() {

    private val permissionVersion = MutableStateFlow(0)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val exportPayload = MutableStateFlow<Pair<String, String>?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsDataStore.settingsFlow,
        permissionVersion,
        statusMessage,
        exportPayload
    ) { settings, _, msg, export ->
        SettingsUiState(
            settings = settings,
            hasAudioPermission = permissionManager.hasAudioPermission(),
            hasNotificationPermission = permissionManager.hasNotificationPermission(),
            authorizedFolders = permissionManager.getPersistedSafRoots(),
            statusMessage = msg,
            exportPayload = export
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    fun refreshPermissions() {
        permissionVersion.value++
    }

    fun revokeSafFolder(uri: Uri) {
        permissionManager.releasePersistableTreePermission(uri)
        permissionVersion.value++
        statusMessage.value = "Removed folder authorization"
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsDataStore.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { settingsDataStore.setDynamicColor(enabled) }
    fun setDefaultFileView(mode: FileViewMode) = viewModelScope.launch { settingsDataStore.setDefaultFileView(mode) }
    fun setDefaultSortOption(option: FileSortOption) = viewModelScope.launch { settingsDataStore.setDefaultSortOption(option) }
    fun setAnalysisQuality(quality: AnalysisQuality) = viewModelScope.launch { settingsDataStore.setAnalysisQuality(quality) }
    fun setBpmRange(min: Int, max: Int) = viewModelScope.launch { settingsDataStore.setBpmRange(min, max) }
    fun setConcurrency(count: Int) = viewModelScope.launch { settingsDataStore.setAnalysisConcurrency(count) }
    fun setShowWaveform(show: Boolean) = viewModelScope.launch { settingsDataStore.setShowWaveform(show) }
    fun setAutoAnalyzeNewTracks(enabled: Boolean) = viewModelScope.launch { settingsDataStore.setAutoAnalyzeNewTracks(enabled) }
    fun setPauseOnAudioFocusLoss(enabled: Boolean) = viewModelScope.launch { settingsDataStore.setPauseOnAudioFocusLoss(enabled) }
    fun setPauseOnHeadphoneDisconnect(enabled: Boolean) = viewModelScope.launch { settingsDataStore.setPauseOnHeadphoneDisconnect(enabled) }

    fun clearAnalysisCache() {
        viewModelScope.launch {
            bpmRepository.clearAllAnalyses()
            statusMessage.value = "Cleared saved BPM analysis cache"
        }
    }

    fun exportAllResults(asCsv: Boolean) {
        viewModelScope.launch {
            val content = if (asCsv) bpmRepository.exportAnalysesAsCsv() else bpmRepository.exportAnalysesAsJson()
            val filename = if (asCsv) "smart_explorer_bpm_library.csv" else "smart_explorer_bpm_library.json"
            exportPayload.value = filename to content
        }
    }

    fun consumeExportPayload() {
        exportPayload.value = null
    }

    fun consumeStatusMessage() {
        statusMessage.value = null
    }
}
