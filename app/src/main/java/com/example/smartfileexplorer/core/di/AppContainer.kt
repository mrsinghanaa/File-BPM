package com.example.smartfileexplorer.core.di

import android.content.Context
import com.example.smartfileexplorer.audio.BpmEngine
import com.example.smartfileexplorer.audio.decoder.AndroidMediaCodecAudioDecoder
import com.example.smartfileexplorer.core.database.SmartExplorerDatabase
import com.example.smartfileexplorer.core.datastore.SettingsDataStore
import com.example.smartfileexplorer.core.permissions.PermissionManager
import com.example.smartfileexplorer.data.bpm.BpmRepositoryImpl
import com.example.smartfileexplorer.data.file.FileRepositoryImpl
import com.example.smartfileexplorer.data.music.MusicRepositoryImpl
import com.example.smartfileexplorer.data.playlist.PlaylistRepositoryImpl
import com.example.smartfileexplorer.domain.repository.BpmRepository
import com.example.smartfileexplorer.domain.repository.FileRepository
import com.example.smartfileexplorer.domain.repository.MusicRepository
import com.example.smartfileexplorer.domain.repository.PlaylistRepository
import com.example.smartfileexplorer.services.analysis.BatchAnalysisCoordinator
import com.example.smartfileexplorer.services.playback.PlaybackController

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: SmartExplorerDatabase = SmartExplorerDatabase.getInstance(appContext)
    val settingsDataStore: SettingsDataStore = SettingsDataStore(appContext)
    val permissionManager: PermissionManager = PermissionManager(appContext)

    val audioDecoder = AndroidMediaCodecAudioDecoder(appContext)
    val bpmEngine: BpmEngine = BpmEngine(audioDecoder)

    val fileRepository: FileRepository = FileRepositoryImpl(
        context = appContext,
        permissionManager = permissionManager
    )

    val musicRepository: MusicRepository = MusicRepositoryImpl(
        context = appContext,
        musicTrackDao = database.musicTrackDao(),
        bpmAnalysisDao = database.bpmAnalysisDao(),
        permissionManager = permissionManager
    )

    val bpmRepository: BpmRepository = BpmRepositoryImpl(
        bpmAnalysisDao = database.bpmAnalysisDao(),
        musicTrackDao = database.musicTrackDao(),
        bpmEngine = bpmEngine,
        settingsDataStore = settingsDataStore
    )

    val playlistRepository: PlaylistRepository = PlaylistRepositoryImpl(
        playlistDao = database.playlistDao(),
        bpmAnalysisDao = database.bpmAnalysisDao()
    )

    val playbackController: PlaybackController = PlaybackController(
        context = appContext,
        musicRepository = musicRepository
    )

    val batchAnalysisCoordinator: BatchAnalysisCoordinator = BatchAnalysisCoordinator(
        context = appContext,
        bpmRepository = bpmRepository,
        settingsDataStore = settingsDataStore
    )
}
