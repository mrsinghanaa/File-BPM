package com.example.smartfileexplorer.audio.autocorrelation

import com.example.smartfileexplorer.audio.spectralflux.SpectralFluxEnvelope
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Computes normalized unbiased autocorrelation of the onset strength envelope
 * across the target BPM search range (default 40..240 BPM).
 */
class TempoAutocorrelator {

    fun compute(
        envelope: SpectralFluxEnvelope,
        minBpm: Float = 40f,
        maxBpm: Float = 240f
    ): AutocorrelationCurve {
        val rawEnv = envelope.normalizedEnvelope
        val rate = envelope.frameRateHz
        if (rawEnv.size < 16 || rate <= 0f) {
            return AutocorrelationCurve(IntArray(0), FloatArray(0), FloatArray(0), rate)
        }

        // Gentle 5-tap smoothing prevents sharp 1-frame impulses from attenuating at half-integer lags
        val env = FloatArray(rawEnv.size)
        for (i in rawEnv.indices) {
            val m2 = rawEnv[(i - 2).coerceAtLeast(0)]
            val m1 = rawEnv[(i - 1).coerceAtLeast(0)]
            val c = rawEnv[i]
            val p1 = rawEnv[(i + 1).coerceAtMost(rawEnv.lastIndex)]
            val p2 = rawEnv[(i + 2).coerceAtMost(rawEnv.lastIndex)]
            env[i] = 0.1f * m2 + 0.2f * m1 + 0.4f * c + 0.2f * p1 + 0.1f * p2
        }

        // Zero-mean envelope for proper Pearson-like autocorrelation (prevents noise DC bias)
        var mean = 0.0
        for (v in env) mean += v
        mean /= env.size
        val centered = FloatArray(env.size) { i -> (env[i] - mean).toFloat() }

        var energy = 0.0
        for (v in centered) energy += v * v
        if (energy < 1e-8) {
            return AutocorrelationCurve(IntArray(0), FloatArray(0), FloatArray(0), rate)
        }

        val minLag = ((60f * rate) / maxBpm).roundToInt().coerceAtLeast(2)
        val maxLag = ((60f * rate) / minBpm).roundToInt().coerceAtMost(env.size / 2)
        if (maxLag <= minLag) {
            return AutocorrelationCurve(IntArray(0), FloatArray(0), FloatArray(0), rate)
        }

        val count = maxLag - minLag + 1
        val lags = IntArray(count)
        val bpms = FloatArray(count)
        val values = FloatArray(count)

        for (idx in 0 until count) {
            val lag = minLag + idx
            var dot = 0.0
            var normA = 0.0
            var normB = 0.0
            val overlap = env.size - lag
            for (t in 0 until overlap) {
                val a = centered[t].toDouble()
                val b = centered[t + lag].toDouble()
                dot += a * b
                normA += a * a
                normB += b * b
            }
            val denom = sqrt(normA * normB)
            val corr = if (denom > 1e-9) (dot / denom).toFloat() else 0f
            lags[idx] = lag
            bpms[idx] = (60f * rate) / lag.toFloat()
            values[idx] = corr.coerceIn(-1f, 1f)
        }

        return AutocorrelationCurve(lags, bpms, values, rate)
    }
}

data class AutocorrelationCurve(
    val lags: IntArray,
    val bpms: FloatArray,
    val values: FloatArray,
    val envelopeFrameRateHz: Float
) {
    fun valueAtLag(lag: Int): Float {
        if (lags.isEmpty()) return 0f
        val minLag = lags.first()
        val maxLag = lags.last()
        if (lag < minLag || lag > maxLag) return 0f
        return values[lag - minLag]
    }
}
