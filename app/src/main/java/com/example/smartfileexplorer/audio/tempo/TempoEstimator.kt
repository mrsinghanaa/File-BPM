package com.example.smartfileexplorer.audio.tempo

import com.example.smartfileexplorer.audio.autocorrelation.AutocorrelationCurve
import com.example.smartfileexplorer.audio.model.BpmCandidate
import com.example.smartfileexplorer.audio.model.TempoRelation
import com.example.smartfileexplorer.audio.onset.OnsetDetectionResult
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

data class TempoEstimationOutput(
    val primaryBpm: Float,
    val primaryScore: Float,
    val runnerUpNonHarmonicScore: Float,
    val candidates: List<BpmCandidate>
)

/**
 * Scores autocorrelation peaks with harmonic comb weighting, subdivision disambiguation,
 * parabolic lag interpolation, and half-time / double-time alternative extraction.
 */
class TempoEstimator {

    fun estimate(
        curve: AutocorrelationCurve,
        onsets: OnsetDetectionResult,
        minBpm: Float = 40f,
        maxBpm: Float = 240f
    ): TempoEstimationOutput {
        val vals = curve.values
        val lags = curve.lags
        val rate = curve.envelopeFrameRateHz
        if (vals.size < 3 || rate <= 0f) {
            return TempoEstimationOutput(0f, 0f, 0f, emptyList())
        }

        data class RawPeak(
            val index: Int,
            val lag: Float,
            val bpm: Float,
            val acfValue: Float,
            val harmonicScore: Float
        )

        val peaks = ArrayList<RawPeak>()
        for (i in 1 until vals.lastIndex) {
            val v = vals[i]
            if (v > 0.05f && v >= vals[i - 1] && v >= vals[i + 1]) {
                val refinedLag = parabolicInterpolate(lags[i].toFloat(), vals[i - 1], v, vals[i + 1])
                val bpm = (60f * rate) / refinedLag
                if (bpm in minBpm..maxBpm) {
                    val intLag = lags[i]
                    val h2 = max(0f, curve.valueAtLag(intLag * 2))
                    val h3 = max(0f, curve.valueAtLag(intLag * 3))

                    // Harmonic comb weighting without rewarding slower sub-harmonics
                    val combScore = (v * 0.78f) + (h2 * 0.16f) + (h3 * 0.06f)

                    // Gentle perceptual tie-breaker centered around 115 BPM
                    val octaveDist = kotlin.math.ln((bpm / 115f).toDouble()).toFloat()
                    val prior = 0.04f * exp(-(octaveDist * octaveDist) / 1.8f)

                    peaks.add(
                        RawPeak(
                            index = i,
                            lag = refinedLag,
                            bpm = bpm,
                            acfValue = v,
                            harmonicScore = combScore + prior
                        )
                    )
                }
            }
        }

        if (peaks.isEmpty()) {
            // Fallback to single max point if curve was monotonic
            var bestIdx = 0
            for (i in vals.indices) {
                if (vals[i] > vals[bestIdx]) bestIdx = i
            }
            val bpm = curve.bpms[bestIdx]
            val score = vals[bestIdx].coerceAtLeast(0f)
            return TempoEstimationOutput(
                primaryBpm = bpm,
                primaryScore = score,
                runnerUpNonHarmonicScore = 0f,
                candidates = listOf(BpmCandidate(bpm, score, TempoRelation.PRIMARY))
            )
        }

        // Deduplicate closely spaced peaks within ±1.8 BPM
        val mergedPeaks = ArrayList<RawPeak>()
        for (p in peaks.sortedByDescending { it.harmonicScore }) {
            if (mergedPeaks.none { abs(it.bpm - p.bpm) < 1.8f }) {
                mergedPeaks.add(p)
            }
        }

        var bestPeak = mergedPeaks.first()

        // Disambiguate true pulse vs integer-multiple sub-harmonic (2x lag = half-time)
        val doubleTimeCandidate = mergedPeaks.firstOrNull { candidate ->
            val ratio = candidate.bpm / bestPeak.bpm
            ratio in 1.92f..2.08f &&
                candidate.acfValue >= bestPeak.acfValue * 0.85f &&
                candidate.acfValue > 0.35f
        }
        if (doubleTimeCandidate != null) {
            bestPeak = doubleTimeCandidate
        }

        // Only revert to half-time if the 2x slower ACF is substantially stronger
        val halfTimeCandidate = mergedPeaks.firstOrNull { candidate ->
            val ratio = bestPeak.bpm / candidate.bpm
            ratio in 1.92f..2.08f &&
                candidate.acfValue > bestPeak.acfValue * 1.25f
        }
        if (halfTimeCandidate != null) {
            bestPeak = halfTimeCandidate
        }

        // Refine BPM using median onset IOI clustering if onsets are clean and sparse
        val primaryBpm = roundToCleanDecimal(bestPeak.bpm)

        val candidates = ArrayList<BpmCandidate>()
        candidates.add(BpmCandidate(primaryBpm, bestPeak.acfValue.coerceIn(0f, 1f), TempoRelation.PRIMARY))

        val halfBpm = primaryBpm / 2f
        if (halfBpm >= minBpm) {
            val match = mergedPeaks.minByOrNull { abs(it.bpm - halfBpm) }
            val score = if (match != null && abs(match.bpm - halfBpm) < 3f) match.acfValue else bestPeak.acfValue * 0.65f
            candidates.add(BpmCandidate(roundToCleanDecimal(halfBpm), score.coerceIn(0f, 1f), TempoRelation.HALF_TIME))
        }

        val doubleBpm = primaryBpm * 2f
        if (doubleBpm <= maxBpm) {
            val match = mergedPeaks.minByOrNull { abs(it.bpm - doubleBpm) }
            val score = if (match != null && abs(match.bpm - doubleBpm) < 4f) match.acfValue else bestPeak.acfValue * 0.55f
            candidates.add(BpmCandidate(roundToCleanDecimal(doubleBpm), score.coerceIn(0f, 1f), TempoRelation.DOUBLE_TIME))
        }

        val tripletUp = primaryBpm * 1.5f
        if (tripletUp <= maxBpm) {
            val match = mergedPeaks.firstOrNull { abs(it.bpm - tripletUp) < 3f && it.acfValue > 0.2f }
            if (match != null) {
                candidates.add(BpmCandidate(roundToCleanDecimal(match.bpm), match.acfValue.coerceIn(0f, 1f), TempoRelation.HARMONIC_3_2))
            }
        }

        // Runner-up non-harmonic peak for confidence separation analysis
        val nonHarmonicRunnerUp = mergedPeaks.firstOrNull { candidate ->
            val ratio = if (candidate.bpm > primaryBpm) candidate.bpm / primaryBpm else primaryBpm / candidate.bpm
            abs(candidate.bpm - primaryBpm) > 4f &&
                abs(ratio - 2f) > 0.12f &&
                abs(ratio - 1.5f) > 0.12f &&
                abs(ratio - 3f) > 0.15f
        }?.acfValue ?: 0f

        return TempoEstimationOutput(
            primaryBpm = primaryBpm,
            primaryScore = bestPeak.acfValue.coerceIn(0f, 1f),
            runnerUpNonHarmonicScore = nonHarmonicRunnerUp.coerceIn(0f, 1f),
            candidates = candidates.distinctBy { (it.bpm * 10).roundToInt() }.take(4)
        )
    }

    private fun parabolicInterpolate(lag: Float, left: Float, center: Float, right: Float): Float {
        val denom = left - 2f * center + right
        if (abs(denom) < 1e-6f) return lag
        val delta = (0.5f * (left - right) / denom).coerceIn(-0.5f, 0.5f)
        return (lag + delta).coerceAtLeast(1f)
    }

    private fun roundToCleanDecimal(bpm: Float): Float {
        return (bpm * 10f).roundToInt() / 10f
    }
}
