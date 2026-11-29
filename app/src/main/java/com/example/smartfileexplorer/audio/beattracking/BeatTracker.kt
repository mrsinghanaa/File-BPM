package com.example.smartfileexplorer.audio.beattracking

import com.example.smartfileexplorer.audio.model.BeatTrackingResult
import com.example.smartfileexplorer.audio.onset.OnsetDetectionResult
import com.example.smartfileexplorer.audio.spectralflux.SpectralFluxEnvelope
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Dynamic-programming beat tracker (Ellis-style objective) that tracks beat frames
 * across the onset strength envelope while tolerating syncopation and gradual tempo drift.
 */
class BeatTracker {

    fun track(
        envelope: SpectralFluxEnvelope,
        onsets: OnsetDetectionResult,
        estimatedBpm: Float
    ): BeatTrackingResult {
        val env = envelope.normalizedEnvelope
        val rate = envelope.frameRateHz
        if (env.size < 16 || rate <= 0f || estimatedBpm <= 0f) {
            return BeatTrackingResult(emptyList(), 0f, emptyList(), 0f, 0f)
        }

        val periodFrames = (60f * rate) / estimatedBpm
        val minPrev = (periodFrames * 0.5f).roundToInt().coerceAtLeast(2)
        val maxPrev = (periodFrames * 2.0f).roundToInt().coerceAtMost(env.size - 1)
        if (maxPrev <= minPrev) {
            return BeatTrackingResult(emptyList(), 60_000f / estimatedBpm, emptyList(), 0f, 0f)
        }

        val cumScore = FloatArray(env.size)
        val backPointer = IntArray(env.size) { -1 }
        val transitionWeight = 0.75f

        for (t in env.indices) {
            var bestScore = env[t]
            var bestPrev = -1
            val searchStart = (t - maxPrev).coerceAtLeast(0)
            val searchEnd = (t - minPrev)
            if (searchEnd >= searchStart) {
                for (prev in searchStart..searchEnd) {
                    val dt = (t - prev).toFloat()
                    val logRatio = ln((dt / periodFrames).toDouble()).toFloat()
                    val penalty = transitionWeight * (logRatio * logRatio)
                    val candidate = cumScore[prev] + env[t] - penalty
                    if (candidate > bestScore) {
                        bestScore = candidate
                        bestPrev = prev
                    }
                }
            }
            cumScore[t] = bestScore
            backPointer[t] = bestPrev
        }

        // Start traceback from highest scoring frame in the final 1.5 beat periods
        val tailStart = (env.size - (periodFrames * 1.5f).roundToInt()).coerceAtLeast(0)
        var current = tailStart
        for (t in tailStart until env.size) {
            if (cumScore[t] > cumScore[current]) current = t
        }

        val beatFramesReversed = ArrayList<Int>()
        while (current >= 0) {
            beatFramesReversed.add(current)
            current = backPointer[current]
        }
        val beatFrames = beatFramesReversed.asReversed()
        val beatTimestampsMs = beatFrames.map { frame ->
            ((frame * 1000.0) / rate).toLong()
        }

        if (beatTimestampsMs.size < 2) {
            return BeatTrackingResult(
                beatTimestampsMs = beatTimestampsMs,
                beatIntervalMs = 60_000f / estimatedBpm,
                tempoCurve = listOf(estimatedBpm),
                tempoVariationBpm = 0f,
                onsetAlignmentScore = 0f
            )
        }

        val intervals = DoubleArray(beatTimestampsMs.size - 1) { i ->
            (beatTimestampsMs[i + 1] - beatTimestampsMs[i]).toDouble()
        }
        val sortedIntervals = intervals.sorted()
        val medianIntervalMs = sortedIntervals[sortedIntervals.size / 2].toFloat()

        // Local sliding-window tempo curve (4-beat windows)
        val tempoCurve = ArrayList<Float>()
        val window = 4
        if (intervals.size >= window) {
            for (i in 0..(intervals.size - window) step 2) {
                var sum = 0.0
                for (j in i until i + window) sum += intervals[j]
                val avgIbi = sum / window
                if (avgIbi > 0.0) {
                    tempoCurve.add((60_000.0 / avgIbi).toFloat())
                }
            }
        } else {
            intervals.forEach { ibi ->
                if (ibi > 0.0) tempoCurve.add((60_000.0 / ibi).toFloat())
            }
        }

        val tempoVariation = if (tempoCurve.size > 1) {
            val meanT = tempoCurve.average()
            var varT = 0.0
            for (t in tempoCurve) {
                val d = t - meanT
                varT += d * d
            }
            sqrt(varT / tempoCurve.size).toFloat()
        } else {
            0f
        }

        // Measure how well tracked beats align with detected strong onsets (±55 ms tolerance)
        val onsetAlignment = if (onsets.onsetTimestampsMs.isEmpty()) {
            0f
        } else {
            var alignedCount = 0
            val toleranceMs = 55L
            for (beatMs in beatTimestampsMs) {
                if (onsets.onsetTimestampsMs.any { abs(it - beatMs) <= toleranceMs }) {
                    alignedCount++
                }
            }
            alignedCount.toFloat() / beatTimestampsMs.size.toFloat()
        }

        return BeatTrackingResult(
            beatTimestampsMs = beatTimestampsMs,
            beatIntervalMs = medianIntervalMs,
            tempoCurve = tempoCurve,
            tempoVariationBpm = tempoVariation,
            onsetAlignmentScore = onsetAlignment.coerceIn(0f, 1f)
        )
    }
}
