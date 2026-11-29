package com.example.smartfileexplorer.audio.onset

import com.example.smartfileexplorer.audio.spectralflux.SpectralFluxEnvelope
import kotlin.math.sqrt

data class OnsetDetectionResult(
    val onsetFrames: List<Int>,
    val onsetTimestampsMs: List<Long>,
    val onsetStrengths: List<Float>,
    val regularityScore: Float
)

/**
 * Peak-picks transient musical attacks from the normalized spectral flux envelope
 * using adaptive local thresholding and minimum inter-onset refractory spacing.
 */
class OnsetDetector(
    private val minInterOnsetMs: Float = 65f
) {

    fun detect(envelope: SpectralFluxEnvelope): OnsetDetectionResult {
        val env = envelope.normalizedEnvelope
        if (env.size < 5) {
            return OnsetDetectionResult(emptyList(), emptyList(), emptyList(), 0f)
        }

        val minGapFrames = ((minInterOnsetMs / 1000f) * envelope.frameRateHz).toInt().coerceAtLeast(2)
        val localWindow = (0.25f * envelope.frameRateHz).toInt().coerceIn(3, 25)

        // Global stats to reject flat white-noise envelopes
        var mean = 0.0
        for (v in env) mean += v
        mean /= env.size
        var variance = 0.0
        for (v in env) {
            val d = v - mean
            variance += d * d
        }
        val std = sqrt(variance / env.size).toFloat()
        val globalFloor = (mean.toFloat() + 0.45f * std).coerceAtLeast(0.08f)

        val onsetFrames = ArrayList<Int>()
        val onsetTimes = ArrayList<Long>()
        val onsetStrengths = ArrayList<Float>()
        var lastAcceptedFrame = -minGapFrames

        for (i in 1 until env.lastIndex) {
            val valCurrent = env[i]
            if (valCurrent < globalFloor) continue
            if (valCurrent < env[i - 1] || valCurrent <= env[i + 1]) continue

            val start = (i - localWindow).coerceAtLeast(0)
            val end = (i + localWindow).coerceAtMost(env.lastIndex)
            var localSum = 0f
            for (j in start..end) localSum += env[j]
            val localMean = localSum / (end - start + 1)

            if (valCurrent > localMean * 1.30f && (i - lastAcceptedFrame) >= minGapFrames) {
                onsetFrames.add(i)
                val timeMs = ((i * 1000.0) / envelope.frameRateHz).toLong()
                onsetTimes.add(timeMs)
                onsetStrengths.add(valCurrent)
                lastAcceptedFrame = i
            }
        }

        val regularity = computeOnsetRegularity(onsetTimes)
        return OnsetDetectionResult(
            onsetFrames = onsetFrames,
            onsetTimestampsMs = onsetTimes,
            onsetStrengths = onsetStrengths,
            regularityScore = regularity
        )
    }

    private fun computeOnsetRegularity(timesMs: List<Long>): Float {
        if (timesMs.size < 4) return 0f
        val iois = DoubleArray(timesMs.size - 1) { i -> (timesMs[i + 1] - timesMs[i]).toDouble() }
        val mean = iois.average()
        if (mean <= 0.0) return 0f
        var variance = 0.0
        for (ioi in iois) {
            val d = ioi - mean
            variance += d * d
        }
        val cv = sqrt(variance / iois.size) / mean
        // Lower coefficient of variation -> higher rhythmic regularity
        return (1.0 - (cv / 1.2)).toFloat().coerceIn(0f, 1f)
    }
}
