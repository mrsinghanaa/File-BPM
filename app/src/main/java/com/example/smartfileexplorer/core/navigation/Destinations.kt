package com.example.smartfileexplorer.core.navigation

import kotlinx.serialization.Serializable

@Serializable
object HomeRoute

@Serializable
data class BrowseRoute(
    val categoryFilter: String? = null,
    val initialQuery: String? = null
)

@Serializable
object MusicRoute

@Serializable
object BpmLibraryRoute

@Serializable
object SettingsRoute

@Serializable
object StorageAnalyzerRoute

@Serializable
object PlayerRoute

@Serializable
data class BpmAnalysisRoute(val trackId: String)

@Serializable
object BatchAnalysisRoute

@Serializable
data class PlaylistDetailRoute(val playlistId: Long)
