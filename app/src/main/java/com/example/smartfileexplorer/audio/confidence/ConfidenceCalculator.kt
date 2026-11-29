package com.example.smartfileexplorer.audio.confidence

import com.example.smartfileexplorer.audio.model.BeatTrackingResult
import com.example.smartfileexplorer.audio.onset.OnsetDetectionResult
import com.example.smartfileexplorer.audio.preprocessing.PreprocessedAudio
import com.example.smartfileexplorer.audio.tempo.TempoEstimationOutput

data class ConfidenceAssessment(
    val confidence: Float,
    val signalQuality: Float,
    val isLowConfidence: Boolean,
    val warningReason: String?
)

/**
 * Evaluates multi-factor rhythmic confidence from autocorrelation peak strength,
 * non-harmonic candidate separation, beat consistency, onset regularity, and signal quality.
 */
object ConfidenceCalculator {

    private const val LOW_CONFIDENCE_THRESHOLD = 0.45f

    fun assess(
        preprocessed: PreprocessedAudio,
        onsets: OnsetDetectionResult,
        tempo: TempoEstimationOutput,
        beats: BeatTrackingResult
    ): ConfidenceAssessment {
        if (preprocessed.isSilent || tempo.primaryBpm <= 0f) {
            return ConfidenceAssessment(
                confidence = 0f,
                signalQuality = 0f,
                isLowConfidence = true,
                warningReason = "Audio appears silent or contains no audible signal."
            )
        }

        // Dynamic range & crest factor help distinguish pitched/percussive music from flat white noise
        val crestQuality = ((preprocessed.dynamicRangeRatio - 1.5f) / 6.0f).coerceIn(0f, 1f)
        val onsetDensityOk = if (onsets.onsetTimestampsMs.size >= 4) 1f else (onsets.onsetTimestampsMs.size / 4f)
        val signalQuality = (0.55f * crestQuality + 0.45f * onsetDensityOk).coerceIn(0f, 1f)

        val peakStrength = tempo.primaryScore.coerceIn(0f, 1f)
        val separation = if (peakStrength > 0f) {
            ((peakStrength - tempo.runnerUpNonHarmonicScore) / peakStrength.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
        } else {
            0f
        }

        val beatConsistency = if (beats.beatTimestampsMs.size >= 4 && tempo.primaryBpm > 0f) {
            val expectedIbi = 60_000f / tempo.primaryBpm
            val driftNorm = (beats.tempoVariationBpm / tempo.primaryBpm.coerceAtLeast(40f)).coerceIn(0f, 1f)
            val intervalMatch = (1f - kotlin.math.abs(beats.beatIntervalMs - expectedIbi) / expectedIbi).coerceIn(0f, 1f)
            (0.6f * intervalMatch + 0.4f * (1f - driftNorm)).coerceIn(0f, 1f)
        } else {
            0.2f
        }

        val rawConfidence = (
            peakStrength * 0.36f +
                separation * 0.18f +
                beatConsistency * 0.20f +
                onsets.regularityScore * 0.14f +
                beats.onsetAlignmentScore * 0.12f
            ) * (0.45f + 0.55f * signalQuality)

        val confidence = rawConfidence.coerceIn(0f, 0.99f)
        val isLow = confidence < LOW_CONFIDENCE_THRESHOLD

        val warning = when {
            onsets.onsetTimestampsMs.size < 4 ->
                "Insufficient rhythmic transients detected (sparse or ambient audio)."
            peakStrength < 0.22f ->
                "Weak rhythmic periodicity (possible white noise, speech, or arrhythmic texture)."
            isLow ->
                "Low rhythmic confidence: tempo may fluctuate or involve complex syncopation."
            else -> null
        }

        return ConfidenceAssessment(
            confidence = confidence,
            signalQuality = signalQuality,
            isLowConfidence = isLow,
            warningReason = warning
        )
    }
}
