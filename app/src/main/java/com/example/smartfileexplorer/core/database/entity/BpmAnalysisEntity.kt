package com.example.smartfileexplorer.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "bpm_analyses",
    foreignKeys = [
        ForeignKey(
            entity = MusicTrackEntity::class,
            parentColumns = ["trackId"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["trackId"], unique = true),
        Index(value = ["primaryBpm"])
    ]
)
data class BpmAnalysisEntity(
    @PrimaryKey(autoGenerate = true) val analysisId: Long = 0L,
    val trackId: String,
    val primaryBpm: Float,
    val alternativeBpmsJson: String,
    val confidenceScore: Float,
    val beatTimestampsJson: String,
    val waveformPeaksJson: String,
    val tempoCurveJson: String,
    val tempoVariationBpm: Float,
    val beatIntervalMs: Float,
    val beatCount: Int,
    val analysisDateMs: Long,
    val algorithmVersion: Int,
    val status: String,
    val errorMessage: String? = null,
    val sourceLastModifiedMs: Long,
    val sourceFileSizeBytes: Long
)
