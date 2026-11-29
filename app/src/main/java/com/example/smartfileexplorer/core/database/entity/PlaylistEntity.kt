package com.example.smartfileexplorer.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val playlistId: Long = 0L,
    val name: String,
    val createdAtMs: Long,
    val isBpmGenerated: Boolean = false,
    val minBpm: Int? = null,
    val maxBpm: Int? = null
)
