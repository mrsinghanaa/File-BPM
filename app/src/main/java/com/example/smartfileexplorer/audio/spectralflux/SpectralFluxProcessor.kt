package com.example.smartfileexplorer.audio.spectralflux

import com.example.smartfileexplorer.audio.fft.Radix2Fft
import kotlin.math.ln
import kotlin.math.max

data class SpectralFluxEnvelope(
    val rawFlux: FloatArray,
    val normalizedEnvelope: FloatArray,
    val frameRateHz: Float,
    val hopSize: Int
)

/**
 * Computes positive spectral flux across overlapping Hann-windowed FFT frames:
 * Flux(t) = sum_k max(0, logMag(t, k) - logMag(t - 1, k))
 */
class SpectralFluxProcessor(
    private val frameSize: Int = 1024,
    private val hopSize: Int = 256,
    private val logCompressionGamma: Float = 10f
) {

    fun compute(samples: FloatArray, sampleRate: Int): SpectralFluxEnvelope {
        val frameRateHz = sampleRate.toFloat() / hopSize.toFloat()
        if (samples.size < frameSize) {
            return SpectralFluxEnvelope(FloatArray(0), FloatArray(0), frameRateHz, hopSize)
        }

        val frameCount = ((samples.size - frameSize) / hopSize) + 1
        val fft = Radix2Fft(frameSize)
        val bins = frameSize / 2 + 1

        val real = FloatArray(frameSize)
        val imag = FloatArray(frameSize)
        val mag = FloatArray(bins)
        val prevLogMag = FloatArray(bins)
        val rawFlux = FloatArray(frameCount)

        // Focus slightly more on rhythmically informative spectrum (up to ~8 kHz) while retaining full transients
        val nyquistBin = bins - 1
        val maxUsefulBin = ((8000.0 / (sampleRate / 2.0)) * nyquistBin).toInt().coerceIn(8, nyquistBin)

        for (t in 0 until frameCount) {
            val offset = t * hopSize
            fft.applyHannWindow(samples, offset, real, imag)
            fft.transform(real, imag)
            fft.computeHalfMagnitudeSpectrum(real, imag, mag)

            var fluxSum = 0f
            for (k in 1..maxUsefulBin) {
                val compressed = ln(1f + logCompressionGamma * mag[k])
                if (t > 0) {
                    val diff = compressed - prevLogMag[k]
                    if (diff > 0f) {
                        // Subtle low-end & mid-percussion emphasis
                        val weight = if (k <= maxUsefulBin / 4) 1.25f else 1.0f
                        fluxSum += diff * weight
                    }
                }
                prevLogMag[k] = compressed
            }
            rawFlux[t] = fluxSum
        }

        val normalizedEnvelope = normalizeAndThreshold(rawFlux, frameRateHz)
        return SpectralFluxEnvelope(
            rawFlux = rawFlux,
            normalizedEnvelope = normalizedEnvelope,
            frameRateHz = frameRateHz,
            hopSize = hopSize
        )
    }

    /**
     * Local adaptive moving-mean subtraction + half-wave rectification + max normalization.
     */
    private fun normalizeAndThreshold(raw: FloatArray, frameRateHz: Float): FloatArray {
        if (raw.isEmpty()) return FloatArray(0)
        // ~0.4s sliding local window
        val halfWin = (0.20f * frameRateHz).toInt().coerceIn(4, 24)
        val filtered = FloatArray(raw.size)

        // Prefix sum for O(N) moving average
        val prefix = DoubleArray(raw.size + 1)
        for (i in raw.indices) {
            prefix[i + 1] = prefix[i] + raw[i]
        }

        var maxVal = 0f
        for (i in raw.indices) {
            val start = (i - halfWin).coerceAtLeast(0)
            val end = (i + halfWin).coerceAtMost(raw.lastIndex)
            val localMean = ((prefix[end + 1] - prefix[start]) / (end - start + 1)).toFloat()
            val v = max(0f, raw[i] - localMean * 0.92f)
            filtered[i] = v
            if (v > maxVal) maxVal = v
        }

        if (maxVal > 1e-6f) {
            val inv = 1f / maxVal
            for (i in filtered.indices) {
                filtered[i] *= inv
            }
        }
        return filtered
    }
}
