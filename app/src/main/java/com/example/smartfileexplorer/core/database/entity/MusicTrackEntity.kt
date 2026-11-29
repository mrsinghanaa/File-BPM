package com.example.smartfileexplorer.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "music_tracks",
    indices = [
        Index(value = ["contentUri"], unique = true),
        Index(value = ["mediaStoreId"])
    ]
)
data class MusicTrackEntity(
    @PrimaryKey val trackId: String,
    val mediaStoreId: Long,
    val contentUri: String,
    val displayName: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val lastModifiedMs: Long,
    val dateAddedMs: Long,
    val mimeType: String,
    val bitrate: Int,
    val sampleRate: Int,
    val folderPath: String,
    val isFavorite: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedMs: Long = 0L
)
