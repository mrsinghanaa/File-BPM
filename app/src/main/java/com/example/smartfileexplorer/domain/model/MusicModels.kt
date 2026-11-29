package com.example.smartfileexplorer.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class BpmCandidateInfo(
    val bpm: Float,
    val score: Float,
    val relation: String
)

enum class BpmAnalysisStatus {
    COMPLETED,
    LOW_CONFIDENCE,
    FAILED,
    NEEDS_REANALYSIS
}

enum class TempoBracket(
    val label: String,
    val minBpm: Int,
    val maxBpm: Int
) {
    ALL("All Tempos", 40, 240),
    SLOW("Slow", 40, 70),
    MODERATE("Moderate", 70, 100),
    MEDIUM_FAST("Medium Fast", 100, 130),
    FAST("Fast", 130, 160),
    VERY_FAST("Very Fast", 160, 200),
    EXTREMELY_FAST("Extremely Fast", 200, 240);

    companion object {
        fun forBpm(bpm: Float): TempoBracket {
            return when {
                bpm < 70f -> SLOW
                bpm < 100f -> MODERATE
                bpm < 130f -> MEDIUM_FAST
                bpm < 160f -> FAST
                bpm < 200f -> VERY_FAST
                else -> EXTREMELY_FAST
            }
        }
    }
}

data class BpmAnalysis(
    val analysisId: Long = 0L,
    val trackId: String,
    val primaryBpm: Float,
    val alternativeCandidates: List<BpmCandidateInfo>,
    val confidenceScore: Float,
    val beatTimestampsMs: List<Long>,
    val waveformPeaks: List<Float>,
    val tempoCurve: List<Float>,
    val tempoVariationBpm: Float,
    val beatIntervalMs: Float,
    val beatCount: Int,
    val analysisDateMs: Long,
    val algorithmVersion: Int,
    val status: BpmAnalysisStatus,
    val errorMessage: String? = null,
    val sourceLastModifiedMs: Long,
    val sourceFileSizeBytes: Long
)

data class MusicTrack(
    val trackId: String,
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
    val lastPlayedMs: Long = 0L,
    val bpmAnalysis: BpmAnalysis? = null
)

data class Playlist(
    val playlistId: Long = 0L,
    val name: String,
    val createdAtMs: Long,
    val isBpmGenerated: Boolean = false,
    val minBpm: Int? = null,
    val maxBpm: Int? = null,
    val trackCount: Int = 0
)

enum class BatchItemStatus {
    QUEUED,
    PROCESSING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class BatchAnalysisItem(
    val track: MusicTrack,
    val queuePosition: Int,
    val status: BatchItemStatus = BatchItemStatus.QUEUED,
    val progress: Float = 0f,
    val detectedBpm: Float? = null,
    val confidence: Float? = null,
    val errorMessage: String? = null
)

data class BatchQueueState(
    val items: List<BatchAnalysisItem> = emptyList(),
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val totalProgress: Float = 0f,
    val completedCount: Int = 0,
    val failedCount: Int = 0
)
