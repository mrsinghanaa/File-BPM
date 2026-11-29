package com.example.smartfileexplorer.audio.preprocessing

import kotlin.math.abs
import kotlin.math.sqrt

data class PreprocessedAudio(
    val samples: FloatArray,
    val sampleRate: Int,
    val isSilent: Boolean,
    val rmsLevel: Float,
    val peakLevel: Float,
    val dynamicRangeRatio: Float
)

/**
 * Handles channel downmixing, resampling, DC offset removal, silence detection, and safe normalization.
 */
object AudioPreprocessor {

    private const val SILENCE_RMS_THRESHOLD = 1e-4f
    private const val SILENCE_PEAK_THRESHOLD = 1e-3f

    fun interleavedShortToMonoFloat(
        pcm: ShortArray,
        sampleCount: Int,
        channels: Int
    ): FloatArray {
        if (channels <= 1) {
            return FloatArray(sampleCount) { i -> pcm[i] / 32768f }
        }
        val frameCount = sampleCount / channels
        val mono = FloatArray(frameCount)
        val invChannels = 1f / channels
        for (f in 0 until frameCount) {
            var sum = 0f
            val base = f * channels
            for (c in 0 until channels) {
                sum += pcm[base + c] / 32768f
            }
            mono[f] = sum * invChannels
        }
        return mono
    }

    fun resampleLinear(
        input: FloatArray,
        sourceRate: Int,
        targetRate: Int
    ): FloatArray {
        if (input.isEmpty() || sourceRate <= 0 || targetRate <= 0 || sourceRate == targetRate) {
            return input
        }
        val ratio = sourceRate.toDouble() / targetRate.toDouble()
        val outLength = ((input.size / ratio).toInt()).coerceAtLeast(1)
        val output = FloatArray(outLength)
        for (i in 0 until outLength) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, input.lastIndex)
            val idx1 = (idx0 + 1).coerceIn(0, input.lastIndex)
            val frac = (srcPos - idx0).toFloat()
            output[i] = input[idx0] * (1f - frac) + input[idx1] * frac
        }
        return output
    }

    fun preprocess(
        monoInput: FloatArray,
        sourceSampleRate: Int,
        targetSampleRate: Int = 22050
    ): PreprocessedAudio {
        if (monoInput.isEmpty()) {
            return PreprocessedAudio(
                samples = FloatArray(0),
                sampleRate = targetSampleRate,
                isSilent = true,
                rmsLevel = 0f,
                peakLevel = 0f,
                dynamicRangeRatio = 0f
            )
        }

        val resampled = resampleLinear(monoInput, sourceSampleRate, targetSampleRate)

        // Remove DC offset
        var mean = 0.0
        for (s in resampled) mean += s
        mean /= resampled.size
        val dcRemoved = FloatArray(resampled.size) { i -> (resampled[i] - mean).toFloat() }

        // Compute RMS & peak
        var sumSq = 0.0
        var peak = 0f
        for (s in dcRemoved) {
            val a = abs(s)
            if (a > peak) peak = a
            sumSq += s * s
        }
        val rms = sqrt(sumSq / dcRemoved.size).toFloat()

        if (rms < SILENCE_RMS_THRESHOLD || peak < SILENCE_PEAK_THRESHOLD) {
            return PreprocessedAudio(
                samples = dcRemoved,
                sampleRate = targetSampleRate,
                isSilent = true,
                rmsLevel = rms,
                peakLevel = peak,
                dynamicRangeRatio = 0f
            )
        }

        // Safe peak-bounded normalization preserving transients without clipping
        val scale = (0.95f / peak).coerceAtMost(20f)
        for (i in dcRemoved.indices) {
            dcRemoved[i] = (dcRemoved[i] * scale).coerceIn(-1f, 1f)
        }

        val dynamicRange = if (rms > 0f) (peak / rms) else 0f

        return PreprocessedAudio(
            samples = dcRemoved,
            sampleRate = targetSampleRate,
            isSilent = false,
            rmsLevel = rms * scale,
            peakLevel = peak * scale,
            dynamicRangeRatio = dynamicRange
        )
    }

    fun extractWaveformPeaks(samples: FloatArray, barCount: Int): List<Float> {
        if (samples.isEmpty() || barCount <= 0) return emptyList()
        val result = ArrayList<Float>(barCount)
        val step = samples.size.toDouble() / barCount.toDouble()
        var maxPeak = 1e-6f
        val rawPeaks = FloatArray(barCount)
        for (b in 0 until barCount) {
            val start = (b * step).toInt().coerceIn(0, samples.lastIndex)
            val end = (((b + 1) * step).toInt()).coerceIn(start + 1, samples.size)
            var localPeak = 0f
            for (i in start until end) {
                val a = abs(samples[i])
                if (a > localPeak) localPeak = a
            }
            rawPeaks[b] = localPeak
            if (localPeak > maxPeak) maxPeak = localPeak
        }
        for (b in 0 until barCount) {
            result.add((rawPeaks[b] / maxPeak).coerceIn(0f, 1f))
        }
        return result
    }
}
