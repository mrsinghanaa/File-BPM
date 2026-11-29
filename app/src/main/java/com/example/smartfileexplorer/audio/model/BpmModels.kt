package com.example.smartfileexplorer.audio.model

enum class TempoRelation {
    PRIMARY,
    HALF_TIME,
    DOUBLE_TIME,
    HARMONIC_3_2,
    HARMONIC_2_3
}

data class BpmAnalysisConfig(
    val minBpm: Float = 40f,
    val maxBpm: Float = 240f,
    val targetSampleRate: Int = 22050,
    val frameSize: Int = 1024,
    val hopSize: Int = 256,
    val maxAnalysisDurationSec: Int = 120,
    val waveformBarCount: Int = 180
)

data class DecodedAudio(
    val samples: FloatArray,
    val sampleRate: Int,
    val durationMs: Long,
    val originalChannelCount: Int,
    val originalSampleRate: Int,
    val waveformPeaks: List<Float>
)

data class BpmCandidate(
    val bpm: Float,
    val score: Float,
    val relation: TempoRelation
)

data class AutocorrelationCurve(
    val lags: IntArray,
    val bpms: FloatArray,
    val values: FloatArray,
    val envelopeFrameRateHz: Float
)

data class BeatTrackingResult(
    val beatTimestampsMs: List<Long>,
    val beatIntervalMs: Float,
    val tempoCurve: List<Float>,
    val tempoVariationBpm: Float,
    val onsetAlignmentScore: Float
)

data class BpmDetectionResult(
    val primaryBpm: Float,
    val alternatives: List<BpmCandidate>,
    val confidence: Float,
    val beatIntervalMs: Float,
    val beatTimestampsMs: List<Long>,
    val waveformPeaks: List<Float>,
    val tempoCurve: List<Float>,
    val tempoVariationBpm: Float,
    val signalQuality: Float,
    val isLowConfidence: Boolean,
    val warningReason: String? = null
)

sealed class AudioDecodeException(message: String) : Exception(message) {
    class FileNotFound(message: String) : AudioDecodeException(message)
    class NoAudioTrack(message: String) : AudioDecodeException(message)
    class UnsupportedFormat(message: String) : AudioDecodeException(message)
    class CorruptedStream(message: String) : AudioDecodeException(message)
    class InsufficientDuration(message: String) : AudioDecodeException(message)
}
