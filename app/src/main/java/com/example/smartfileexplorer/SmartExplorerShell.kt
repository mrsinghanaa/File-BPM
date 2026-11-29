package com.example.smartfileexplorer

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.smartfileexplorer.core.di.AppContainer
import com.example.smartfileexplorer.core.navigation.BatchAnalysisRoute
import com.example.smartfileexplorer.core.navigation.BpmAnalysisRoute
import com.example.smartfileexplorer.core.navigation.BpmLibraryRoute
import com.example.smartfileexplorer.core.navigation.BrowseRoute
import com.example.smartfileexplorer.core.navigation.HomeRoute
import com.example.smartfileexplorer.core.navigation.MusicRoute
import com.example.smartfileexplorer.core.navigation.PlayerRoute
import com.example.smartfileexplorer.core.navigation.PlaylistDetailRoute
import com.example.smartfileexplorer.core.navigation.SettingsRoute
import com.example.smartfileexplorer.core.navigation.StorageAnalyzerRoute
import com.example.smartfileexplorer.core.ui.MiniPlayerBar
import com.example.smartfileexplorer.core.utils.FormatUtils
import com.example.smartfileexplorer.domain.model.FileCategory
import com.example.smartfileexplorer.domain.model.FileItem
import com.example.smartfileexplorer.features.analysis.BatchAnalysisScreen
import com.example.smartfileexplorer.features.analysis.BpmAnalysisScreen
import com.example.smartfileexplorer.features.bpmlibrary.BpmLibraryScreen
import com.example.smartfileexplorer.features.browse.BrowseScreen
import com.example.smartfileexplorer.features.home.HomeScreen
import com.example.smartfileexplorer.features.music.MusicScreen
import com.example.smartfileexplorer.features.music.PlaylistDetailScreen
import com.example.smartfileexplorer.features.player.PlayerScreen
import com.example.smartfileexplorer.features.settings.SettingsScreen
import com.example.smartfileexplorer.features.storage.StorageAnalyzerScreen
import com.example.smartfileexplorer.viewmodel.AppViewModelFactory
import com.example.smartfileexplorer.viewmodel.BpmAnalysisViewModel
import com.example.smartfileexplorer.viewmodel.BpmLibraryViewModel
import com.example.smartfileexplorer.viewmodel.FileBrowserViewModel
import com.example.smartfileexplorer.viewmodel.HomeViewModel
import com.example.smartfileexplorer.viewmodel.MusicViewModel
import com.example.smartfileexplorer.viewmodel.PlayerViewModel
import com.example.smartfileexplorer.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

private data class TopLevelNavItem(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TOP_LEVEL_DESTINATIONS = listOf(
    TopLevelNavItem(HomeRoute, "Home", Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
    TopLevelNavItem(BrowseRoute(), "Browse", Icons.Rounded.Folder, Icons.Outlined.Folder, "nav_browse"),
    TopLevelNavItem(MusicRoute, "Music", Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic, "nav_music"),
    TopLevelNavItem(BpmLibraryRoute, "BPM", Icons.Rounded.GraphicEq, Icons.Outlined.GraphicEq, "nav_bpm"),
    TopLevelNavItem(SettingsRoute, "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
)

@Composable
fun SmartExplorerShell(container: AppContainer) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val factory = AppViewModelFactory(container)

    val homeViewModel: HomeViewModel = viewModel(factory = factory)
    val browseViewModel: FileBrowserViewModel = viewModel(factory = factory)
    val musicViewModel: MusicViewModel = viewModel(factory = factory)
    val playerViewModel: PlayerViewModel = viewModel(factory = factory)
    val bpmLibraryViewModel: BpmLibraryViewModel = viewModel(factory = factory)
    val settingsViewModel: SettingsViewModel = viewModel(factory = factory)

    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val browseState by browseViewModel.uiState.collectAsStateWithLifecycle()
    val musicState by musicViewModel.uiState.collectAsStateWithLifecycle()
    val playerState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val bpmLibraryState by bpmLibraryViewModel.uiState.collectAsStateWithLifecycle()
    val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()

    // SAF folder picker
    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            homeViewModel.onSafFolderGranted(it)
            browseViewModel.onSafTreeGranted(it)
            settingsViewModel.refreshPermissions()
        }
    }

    // Single audio file SAF picker
    val audioFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            musicViewModel.importAudioFile(it) { imported ->
                navController.navigate(BpmAnalysisRoute(imported.trackId))
            }
        }
    }

    // Audio permission launcher
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        homeViewModel.refresh()
        browseViewModel.refreshCurrentView()
        musicViewModel.refreshLibrary()
        settingsViewModel.refreshPermissions()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        settingsViewModel.refreshPermissions()
    }

    val requestAudioAndNotifications = {
        audioPermissionLauncher.launch(container.permissionManager.requiredAudioPermission())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !container.permissionManager.hasNotificationPermission()
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val openExternalFile: (FileItem) -> Unit = { item ->
        homeViewModel.recordRecentlyOpened(item)
        val shareUri = browseViewModel.getShareUri(item)
        if (shareUri != null) {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(shareUri, item.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { context.startActivity(Intent.createChooser(intent, "Open with")) }
        }
    }

    val shareFile: (FileItem) -> Unit = { item ->
        val shareUri = browseViewModel.getShareUri(item)
        if (shareUri != null) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = item.mimeType
                putExtra(Intent.EXTRA_STREAM, shareUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { context.startActivity(Intent.createChooser(intent, "Share ${item.name}")) }
        }
    }

    val playFileAsAudio: (FileItem) -> Unit = { item ->
        homeViewModel.recordRecentlyOpened(item)
        scope.launch {
            val track = container.musicRepository.importAudioUri(Uri.parse(item.uriString))
            if (track != null) {
                container.playbackController.playQueue(listOf(track), 0)
            }
        }
    }

    val analyzeFileAsAudio: (FileItem) -> Unit = { item ->
        homeViewModel.recordRecentlyOpened(item)
        scope.launch {
            val track = container.musicRepository.importAudioUri(Uri.parse(item.uriString))
            if (track != null) {
                navController.navigate(BpmAnalysisRoute(track.trackId))
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isTopLevel = currentDestination?.hierarchy?.any { dest ->
        dest.hasRoute<HomeRoute>() ||
            dest.hasRoute<BrowseRoute>() ||
            dest.hasRoute<MusicRoute>() ||
            dest.hasRoute<BpmLibraryRoute>() ||
            dest.hasRoute<SettingsRoute>()
    } == true

    val showMiniPlayer = playerState.playback.currentTrack != null &&
        currentDestination?.hasRoute<PlayerRoute>() != true

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail && isTopLevel) {
                    Column {
                        if (showMiniPlayer) {
                            MiniPlayerBar(
                                playback = playerState.playback,
                                track = playerState.enrichedTrack,
                                onTogglePlayPause = playerViewModel::togglePlayPause,
                                onNext = playerViewModel::next,
                                onOpenPlayer = { navController.navigate(PlayerRoute) }
                            )
                        }
                        NavigationBar {
                            TOP_LEVEL_DESTINATIONS.forEach { item ->
                                val selected = when (item.route) {
                                    is HomeRoute -> currentDestination?.hasRoute<HomeRoute>() == true
                                    is BrowseRoute -> currentDestination?.hasRoute<BrowseRoute>() == true
                                    is MusicRoute -> currentDestination?.hasRoute<MusicRoute>() == true
                                    is BpmLibraryRoute -> currentDestination?.hasRoute<BpmLibraryRoute>() == true
                                    is SettingsRoute -> currentDestination?.hasRoute<SettingsRoute>() == true
                                    else -> false
                                }
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(item.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    },
                                    label = { Text(item.label) },
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && isTopLevel) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        TOP_LEVEL_DESTINATIONS.forEach { item ->
                            val selected = when (item.route) {
                                is HomeRoute -> currentDestination?.hasRoute<HomeRoute>() == true
                                is BrowseRoute -> currentDestination?.hasRoute<BrowseRoute>() == true
                                is MusicRoute -> currentDestination?.hasRoute<MusicRoute>() == true
                                is BpmLibraryRoute -> currentDestination?.hasRoute<BpmLibraryRoute>() == true
                                is SettingsRoute -> currentDestination?.hasRoute<SettingsRoute>() == true
                                else -> false
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(item.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (useRail && showMiniPlayer && isTopLevel) {
                        MiniPlayerBar(
                            playback = playerState.playback,
                            track = playerState.enrichedTrack,
                            onTogglePlayPause = playerViewModel::togglePlayPause,
                            onNext = playerViewModel::next,
                            onOpenPlayer = { navController.navigate(PlayerRoute) }
                        )
                    }

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = HomeRoute,
                            modifier = Modifier.widthIn(max = 920.dp),
                            enterTransition = {
                                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Left, tween(220))
                            },
                            exitTransition = {
                                slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Left, tween(220))
                            },
                            popEnterTransition = {
                                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Right, tween(220))
                            },
                            popExitTransition = {
                                slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Right, tween(220))
                            }
                        ) {
                            composable<HomeRoute> {
                                HomeScreen(
                                    uiState = homeState,
                                    onRefresh = homeViewModel::refresh,
                                    onOpenSearch = {
                                        navController.navigate(BrowseRoute())
                                    },
                                    onOpenSettings = {
                                        navController.navigate(SettingsRoute)
                                    },
                                    onOpenCategory = { category ->
                                        browseViewModel.openCategory(category)
                                        navController.navigate(BrowseRoute(categoryFilter = category.name))
                                    },
                                    onOpenStorageAnalyzer = {
                                        navController.navigate(StorageAnalyzerRoute)
                                    },
                                    onOpenRoot = { root ->
                                        browseViewModel.selectRoot(root)
                                        navController.navigate(BrowseRoute())
                                    },
                                    onRequestSafFolder = { safTreeLauncher.launch(null) },
                                    onRequestAudioPermission = requestAudioAndNotifications,
                                    onOpenFile = { item ->
                                        if (FormatUtils.isAudioFile(item.name, item.mimeType)) {
                                            playFileAsAudio(item)
                                        } else {
                                            openExternalFile(item)
                                        }
                                    }
                                )
                            }

                            composable<BrowseRoute> { backStackEntry ->
                                val route = backStackEntry.toRoute<BrowseRoute>()
                                LaunchedEffect(route.categoryFilter) {
                                    route.categoryFilter?.let { catName ->
                                        runCatching { FileCategory.valueOf(catName) }.getOrNull()?.let { cat ->
                                            browseViewModel.openCategory(cat)
                                        }
                                    }
                                }
                                BrowseScreen(
                                    uiState = browseState,
                                    viewModel = browseViewModel,
                                    onRequestSafFolder = { safTreeLauncher.launch(null) },
                                    onOpenWithExternal = openExternalFile,
                                    onShareItem = shareFile,
                                    onPlayAudioFile = playFileAsAudio,
                                    onAnalyzeAudioFile = analyzeFileAsAudio
                                )
                            }

                            composable<StorageAnalyzerRoute> {
                                StorageAnalyzerScreen(
                                    uiState = browseState,
                                    viewModel = browseViewModel,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable<MusicRoute> {
                                MusicScreen(
                                    uiState = musicState,
                                    viewModel = musicViewModel,
                                    onRequestAudioPermission = requestAudioAndNotifications,
                                    onPickAudioFile = { audioFilePickerLauncher.launch(arrayOf("audio/*")) },
                                    onOpenBpmAnalysis = { trackId ->
                                        navController.navigate(BpmAnalysisRoute(trackId))
                                    },
                                    onOpenBatchQueue = {
                                        navController.navigate(BatchAnalysisRoute)
                                    },
                                    onOpenPlaylist = { playlistId ->
                                        navController.navigate(PlaylistDetailRoute(playlistId))
                                    }
                                )
                            }

                            composable<PlaylistDetailRoute> { entry ->
                                val route = entry.toRoute<PlaylistDetailRoute>()
                                PlaylistDetailScreen(
                                    playlistId = route.playlistId,
                                    playlistRepository = container.playlistRepository,
                                    playbackController = container.playbackController,
                                    onBack = { navController.popBackStack() },
                                    onAnalyzeTrack = { trackId ->
                                        navController.navigate(BpmAnalysisRoute(trackId))
                                    }
                                )
                            }

                            composable<PlayerRoute> {
                                PlayerScreen(
                                    uiState = playerState,
                                    viewModel = playerViewModel,
                                    showWaveform = settingsState.settings.showWaveform,
                                    onBack = { navController.popBackStack() },
                                    onOpenBpmAnalysis = { trackId ->
                                        navController.navigate(BpmAnalysisRoute(trackId))
                                    }
                                )
                            }

                            composable<BpmLibraryRoute> {
                                BpmLibraryScreen(
                                    uiState = bpmLibraryState,
                                    viewModel = bpmLibraryViewModel,
                                    onOpenTrackAnalysis = { trackId ->
                                        navController.navigate(BpmAnalysisRoute(trackId))
                                    },
                                    onOpenBatchQueue = {
                                        navController.navigate(BatchAnalysisRoute)
                                    }
                                )
                            }

                            composable<BpmAnalysisRoute> { entry ->
                                val route = entry.toRoute<BpmAnalysisRoute>()
                                val analysisVm: BpmAnalysisViewModel = viewModel(
                                    key = "bpm_analysis_${route.trackId}",
                                    factory = AppViewModelFactory(container, trackId = route.trackId)
                                )
                                val analysisState by analysisVm.uiState.collectAsStateWithLifecycle()
                                BpmAnalysisScreen(
                                    uiState = analysisState,
                                    viewModel = analysisVm,
                                    showWaveform = settingsState.settings.showWaveform,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable<BatchAnalysisRoute> {
                                BatchAnalysisScreen(
                                    coordinator = container.batchAnalysisCoordinator,
                                    allTracks = musicState.tracks,
                                    onBack = { navController.popBackStack() },
                                    onOpenTrackAnalysis = { trackId ->
                                        navController.navigate(BpmAnalysisRoute(trackId))
                                    }
                                )
                            }

                            composable<SettingsRoute> {
                                SettingsScreen(
                                    uiState = settingsState,
                                    viewModel = settingsViewModel,
                                    onRequestAudioPermission = requestAudioAndNotifications,
                                    onRequestSafFolder = { safTreeLauncher.launch(null) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
