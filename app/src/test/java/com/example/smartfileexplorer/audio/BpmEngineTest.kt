package com.example.smartfileexplorer.audio

import com.example.smartfileexplorer.audio.model.BpmAnalysisConfig
import com.example.smartfileexplorer.audio.model.TempoRelation
import com.example.smartfileexplorer.audio.preprocessing.AudioPreprocessor
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class BpmEngineTest {

    private val engine = BpmEngine(audioDecoder = null)

    /**
     * Synthesizes a realistic percussive beat (low punch transient + harmonic click burst)
     * with optional off-beat subdivision or syncopation.
     */
    private fun synthesizeBeatSignal(
        bpm: Float,
        durationSec: Float = 24f,
        sampleRate: Int = 22050,
        amplitude: Float = 0.85f,
        subdivisionAccentRatio: Float = 0f,
        syncopated: Boolean = false
    ): FloatArray {
        val totalSamples = (durationSec * sampleRate).toInt()
        val signal = FloatArray(totalSamples)
        val beatIntervalSec = 60.0 / bpm

        fun addDrumHit(startSec: Double, gain: Float, freqHz: Double) {
            val startIdx = (startSec * sampleRate).toInt()
            val hitLen = (0.075 * sampleRate).toInt()
            for (i in 0 until hitLen) {
                val idx = startIdx + i
                if (idx >= totalSamples) break
                val t = i.toDouble() / sampleRate
                val env = exp(-t * 55.0)
                val body = sin(2.0 * PI * freqHz * t) + 0.5 * sin(2.0 * PI * (freqHz * 2.7) * t)
                signal[idx] += (gain * env * body).toFloat().coerceIn(-1f, 1f)
            }
        }

        var beatTime = 0.2
        var beatIndex = 0
        while (beatTime < durationSec - 0.1) {
            val isAccented = if (syncopated) (beatIndex % 4 == 0 || beatIndex % 4 == 2) else true
            val hitGain = if (isAccented) amplitude else amplitude * 0.65f
            addDrumHit(beatTime, hitGain, if (beatIndex % 2 == 0) 95.0 else 155.0)

            if (subdivisionAccentRatio > 0f) {
                addDrumHit(beatTime + beatIntervalSec * 0.5, amplitude * subdivisionAccentRatio, 420.0)
            }
            if (syncopated && beatIndex % 4 == 1) {
                addDrumHit(beatTime + beatIntervalSec * 0.75, amplitude * 0.45f, 210.0)
            }
            beatTime += beatIntervalSec
            beatIndex++
        }
        return signal
    }

    private fun assertBpmClose(expected: Float, actual: Float, tolerance: Float = 2.5f) {
        assertTrue(
            "Expected BPM near $expected (±$tolerance), but got $actual",
            abs(actual - expected) <= tolerance
        )
    }

    @Test fun `detects synthetic 60 BPM`() = runTest {
        val res = engine.analyzePcm(synthesizeBeatSignal(60f, durationSec = 28f), 22050)
        assertBpmClose(60f, res.primaryBpm)
        assertTrue("Expected confidence >= 0.45, got ${res.confidence}", res.confidence >= 0.45f)
    }

    @Test fun `detects synthetic 75 BPM`() = runTest {
        val res = engine.analyzePcm(synthesizeBeatSignal(75f), 22050)
        assertBpmClose(75f, res.primaryBpm)
    }

    @Test fun `detects synthetic 90 BPM`() = runTest {
        val res = engine.analyzePcm(synthesizeBeatSignal(90f), 22050)
        assertBpmClose(90f, res.primaryBpm)
    }

    @Test fun `detects synthetic 100 BPM`() = runTest {
        val res = engine.analyzePcm(synthesizeBeatSignal(100f), 22050)
        assertBpmClose(100f, res.primaryBpm)
    }

    @Test fun `detects synthetic 120 BPM`() = runTest {
        val res = engine.analyzePcm(synthesizeBeatSignal(120f), 22050)
        assertBpmClose(120f, res.primaryBpm)
        assertTrue(res.beatTimestampsMs.size >= 30)
    }

    @Test fun `detects synthetic 128 BPM`() = runTest {
        val res = engine.analyzePcm(synthesizeBeatSignal(128f), 22050)
        assertBpmClose(128f, res.primaryBpm)
    }

    @Test fun `detects synthetic 140 BPM`() = runTest {
        val res = engine.analyzePcm(synthesizeBeatSignal(140f), 22050)
        assertBpmClose(140f, res.primaryBpm)
    }

    @Test fun `detects synthetic 160 BPM`() = runTest {
        val res = engine.analyzePcm(synthesizeBeatSignal(160f), 22050)
        assertBpmClose(160f, res.primaryBpm)
    }

    @Test fun `detects synthetic 180 BPM`() = runTest {
        val res = engine.analyzePcm(synthesizeBeatSignal(180f), 22050)
        assertBpmClose(180f, res.primaryBpm)
    }

    @Test fun `detects synthetic 200 BPM`() = runTest {
        val res = engine.analyzePcm(synthesizeBeatSignal(200f), 22050)
        assertBpmClose(200f, res.primaryBpm, tolerance = 3.5f)
    }

    @Test fun `detects silence safely with zero BPM and low confidence`() = runTest {
        val silent = FloatArray(22050 * 8) { 0f }
        val res = engine.analyzePcm(silent, 22050)
        assertEquals(0f, res.primaryBpm, 0.01f)
        assertTrue(res.isLowConfidence)
        assertTrue(!res.warningReason.isNullOrBlank())
    }

    @Test fun `flags white noise as low rhythmic confidence`() = runTest {
        val rng = Random(42)
        val noise = FloatArray(22050 * 12) { (rng.nextFloat() * 2f - 1f) * 0.6f }
        val res = engine.analyzePcm(noise, 22050)
        assertTrue(
            "Expected white noise to trigger low confidence, got ${res.confidence}",
            res.isLowConfidence
        )
    }

    @Test fun `handles sparse percussion at 84 BPM`() = runTest {
        val totalSamples = 22050 * 24
        val signal = FloatArray(totalSamples)
        val step = 60.0 / 84.0
        var t = 0.25
        while (t < 23.5) {
            val start = (t * 22050).toInt()
            for (i in 0 until 800) {
                if (start + i < totalSamples) {
                    val sec = i / 22050.0
                    signal[start + i] = (0.9 * exp(-sec * 65.0) * sin(2.0 * PI * 110.0 * sec)).toFloat()
                }
            }
            t += step
        }
        val res = engine.analyzePcm(signal, 22050)
        assertBpmClose(84f, res.primaryBpm)
    }

    @Test fun `handles syncopated rhythm and exposes half or double time alternatives`() = runTest {
        val signal = synthesizeBeatSignal(
            bpm = 116f,
            durationSec = 24f,
            subdivisionAccentRatio = 0.25f,
            syncopated = true
        )
        val res = engine.analyzePcm(signal, 22050)
        assertBpmClose(116f, res.primaryBpm, tolerance = 4f)
        assertTrue(
            res.alternatives.any {
                it.relation == TempoRelation.HALF_TIME || it.relation == TempoRelation.DOUBLE_TIME
            }
        )
    }

    @Test fun `handles variable tempo and reports non-zero variation`() = runTest {
        val sampleRate = 22050
        val durationSec = 28f
        val totalSamples = (durationSec * sampleRate).toInt()
        val signal = FloatArray(totalSamples)
        var timeSec = 0.2
        while (timeSec < durationSec - 0.2) {
            val instBpm = 112.0 + (timeSec / durationSec) * 18.0 // drifts 112 -> 130 BPM
            val start = (timeSec * sampleRate).toInt()
            for (i in 0 until 900) {
                if (start + i < totalSamples) {
                    val sec = i / sampleRate.toDouble()
                    signal[start + i] = (0.9 * exp(-sec * 60.0) * sin(2.0 * PI * 105.0 * sec)).toFloat()
                }
            }
            timeSec += 60.0 / instBpm
        }
        val res = engine.analyzePcm(signal, sampleRate)
        assertTrue("Detected BPM ${res.primaryBpm} should lie within drift range", res.primaryBpm in 108f..134f)
        assertTrue("Tempo variation should be > 0", res.tempoVariationBpm > 0f)
    }

    @Test fun `handles 44100 Hz and 48000 Hz sample rates consistently`() = runTest {
        val s44 = synthesizeBeatSignal(124f, durationSec = 18f, sampleRate = 44100)
        val s48 = synthesizeBeatSignal(124f, durationSec = 18f, sampleRate = 48000)

        val r44 = engine.analyzePcm(s44, 44100)
        val r48 = engine.analyzePcm(s48, 48000)

        assertBpmClose(124f, r44.primaryBpm)
        assertBpmClose(124f, r48.primaryBpm)
    }

    @Test fun `downmixes stereo short PCM to mono accurately`() {
        val stereo = shortArrayOf(10000, -10000, 16384, 16384)
        val mono = AudioPreprocessor.interleavedShortToMonoFloat(stereo, stereo.size, channels = 2)
        assertEquals(2, mono.size)
        assertEquals(0f, mono[0], 1e-4f)
        assertEquals(0.5f, mono[1], 1e-4f)
    }

    @Test fun `analyzes long 120s recording within bounded config`() = runTest {
        val longSignal = synthesizeBeatSignal(132f, durationSec = 120f, sampleRate = 22050)
        val res = engine.analyzePcm(
            monoSamples = longSignal,
            sampleRate = 22050,
            config = BpmAnalysisConfig(maxAnalysisDurationSec = 120)
        )
        assertBpmClose(132f, res.primaryBpm)
        assertEquals(180, res.waveformPeaks.size)
    }
}
