package com.example.smartfileexplorer.audio

import android.net.Uri
import com.example.smartfileexplorer.audio.autocorrelation.TempoAutocorrelator
import com.example.smartfileexplorer.audio.beattracking.BeatTracker
import com.example.smartfileexplorer.audio.confidence.ConfidenceCalculator
import com.example.smartfileexplorer.audio.decoder.AudioDecoder
import com.example.smartfileexplorer.audio.model.BpmAnalysisConfig
import com.example.smartfileexplorer.audio.model.BpmDetectionResult
import com.example.smartfileexplorer.audio.onset.OnsetDetector
import com.example.smartfileexplorer.audio.preprocessing.AudioPreprocessor
import com.example.smartfileexplorer.audio.spectralflux.SpectralFluxProcessor
import com.example.smartfileexplorer.audio.tempo.TempoEstimator
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * End-to-end local DSP BPM detection engine:
 * Decode -> Preprocess -> STFT Hann + FFT -> Spectral Flux -> Onset Detection ->
 * Autocorrelation -> Harmonic Tempo Estimation -> Dynamic Beat Tracking -> Confidence Scoring.
 */
class BpmEngine(
    private val audioDecoder: AudioDecoder? = null
) {

    companion object {
        const val ALGORITHM_VERSION = 1
    }

    private val autocorrelator = TempoAutocorrelator()
    private val tempoEstimator = TempoEstimator()
    private val beatTracker = BeatTracker()

    suspend fun analyzeUri(
        uri: Uri,
        config: BpmAnalysisConfig = BpmAnalysisConfig(),
        onProgress: (Float) -> Unit = {}
    ): BpmDetectionResult {
        val decoder = requireNotNull(audioDecoder) { "AudioDecoder is required for URI analysis" }
        onProgress(0.05f)
        val decoded = decoder.decodeForAnalysis(
            uri = uri,
            targetSampleRate = config.targetSampleRate,
            maxAnalysisDurationSec = config.maxAnalysisDurationSec,
            waveformBarCount = config.waveformBarCount,
            onDecodeProgress = { decProg ->
                onProgress(0.05f + decProg * 0.45f)
            }
        )
        return analyzePcm(
            monoSamples = decoded.samples,
            sampleRate = decoded.sampleRate,
            config = config,
            precomputedWaveform = decoded.waveformPeaks,
            baseProgress = 0.50f,
            onProgress = onProgress
        )
    }

    suspend fun analyzePcm(
        monoSamples: FloatArray,
        sampleRate: Int,
        config: BpmAnalysisConfig = BpmAnalysisConfig(),
        precomputedWaveform: List<Float>? = null,
        baseProgress: Float = 0f,
        onProgress: (Float) -> Unit = {}
    ): BpmDetectionResult {
        currentCoroutineContext().ensureActive()

        val preprocessed = AudioPreprocessor.preprocess(
            monoInput = monoSamples,
            sourceSampleRate = sampleRate,
            targetSampleRate = config.targetSampleRate
        )
        val waveform = precomputedWaveform ?: AudioPreprocessor.extractWaveformPeaks(
            samples = if (preprocessed.samples.isNotEmpty()) preprocessed.samples else monoSamples,
            barCount = config.waveformBarCount
        )
        onProgress((baseProgress + (1f - baseProgress) * 0.15f).coerceIn(0f, 1f))

        if (preprocessed.isSilent) {
            onProgress(1f)
            return BpmDetectionResult(
                primaryBpm = 0f,
                alternatives = emptyList(),
                confidence = 0f,
                beatIntervalMs = 0f,
                beatTimestampsMs = emptyList(),
                waveformPeaks = waveform,
                tempoCurve = emptyList(),
                tempoVariationBpm = 0f,
                signalQuality = 0f,
                isLowConfidence = true,
                warningReason = "Audio appears silent or below audible threshold."
            )
        }

        currentCoroutineContext().ensureActive()
        val fluxProcessor = SpectralFluxProcessor(
            frameSize = config.frameSize,
            hopSize = config.hopSize
        )
        val fluxEnvelope = fluxProcessor.compute(preprocessed.samples, preprocessed.sampleRate)
        onProgress((baseProgress + (1f - baseProgress) * 0.45f).coerceIn(0f, 1f))

        currentCoroutineContext().ensureActive()
        val onsetDetector = OnsetDetector()
        val onsets = onsetDetector.detect(fluxEnvelope)
        onProgress((baseProgress + (1f - baseProgress) * 0.60f).coerceIn(0f, 1f))

        currentCoroutineContext().ensureActive()
        val acfCurve = autocorrelator.compute(
            envelope = fluxEnvelope,
            minBpm = config.minBpm,
            maxBpm = config.maxBpm
        )
        onProgress((baseProgress + (1f - baseProgress) * 0.78f).coerceIn(0f, 1f))

        val tempoOutput = tempoEstimator.estimate(
            curve = acfCurve,
            onsets = onsets,
            minBpm = config.minBpm,
            maxBpm = config.maxBpm
        )

        currentCoroutineContext().ensureActive()
        val beatResult = beatTracker.track(
            envelope = fluxEnvelope,
            onsets = onsets,
            estimatedBpm = tempoOutput.primaryBpm
        )
        onProgress((baseProgress + (1f - baseProgress) * 0.92f).coerceIn(0f, 1f))

        val confidenceAssessment = ConfidenceCalculator.assess(
            preprocessed = preprocessed,
            onsets = onsets,
            tempo = tempoOutput,
            beats = beatResult
        )

        onProgress(1f)
        return BpmDetectionResult(
            primaryBpm = tempoOutput.primaryBpm,
            alternatives = tempoOutput.candidates,
            confidence = confidenceAssessment.confidence,
            beatIntervalMs = beatResult.beatIntervalMs,
            beatTimestampsMs = beatResult.beatTimestampsMs,
            waveformPeaks = waveform,
            tempoCurve = beatResult.tempoCurve,
            tempoVariationBpm = beatResult.tempoVariationBpm,
            signalQuality = confidenceAssessment.signalQuality,
            isLowConfidence = confidenceAssessment.isLowConfidence,
            warningReason = confidenceAssessment.warningReason
        )
    }
}
