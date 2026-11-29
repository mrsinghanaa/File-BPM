package com.example.smartfileexplorer.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.smartfileexplorer.core.di.AppContainer

class AppViewModelFactory(
    private val container: AppContainer,
    private val trackId: String? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when {
            modelClass.isAssignableFrom(HomeViewModel::class.java) -> HomeViewModel(
                fileRepository = container.fileRepository,
                musicRepository = container.musicRepository,
                permissionManager = container.permissionManager
            ) as T
            modelClass.isAssignableFrom(FileBrowserViewModel::class.java) -> FileBrowserViewModel(
                fileRepository = container.fileRepository,
                permissionManager = container.permissionManager,
                settingsDataStore = container.settingsDataStore
            ) as T
            modelClass.isAssignableFrom(MusicViewModel::class.java) -> MusicViewModel(
                musicRepository = container.musicRepository,
                playlistRepository = container.playlistRepository,
                permissionManager = container.permissionManager,
                settingsDataStore = container.settingsDataStore,
                playbackController = container.playbackController,
                batchCoordinator = container.batchAnalysisCoordinator
            ) as T
            modelClass.isAssignableFrom(PlayerViewModel::class.java) -> PlayerViewModel(
                playbackController = container.playbackController,
                musicRepository = container.musicRepository
            ) as T
            modelClass.isAssignableFrom(BpmAnalysisViewModel::class.java) -> BpmAnalysisViewModel(
                trackId = requireNotNull(trackId) { "trackId is required for BpmAnalysisViewModel" },
                musicRepository = container.musicRepository,
                bpmRepository = container.bpmRepository,
                playbackController = container.playbackController
            ) as T
            modelClass.isAssignableFrom(BpmLibraryViewModel::class.java) -> BpmLibraryViewModel(
                musicRepository = container.musicRepository,
                bpmRepository = container.bpmRepository,
                playlistRepository = container.playlistRepository,
                settingsDataStore = container.settingsDataStore,
                playbackController = container.playbackController,
                batchCoordinator = container.batchAnalysisCoordinator
            ) as T
            modelClass.isAssignableFrom(SettingsViewModel::class.java) -> SettingsViewModel(
                settingsDataStore = container.settingsDataStore,
                permissionManager = container.permissionManager,
                bpmRepository = container.bpmRepository
            ) as T
            else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
