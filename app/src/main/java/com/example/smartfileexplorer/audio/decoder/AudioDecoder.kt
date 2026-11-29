package com.example.smartfileexplorer.audio.decoder

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.example.smartfileexplorer.audio.model.AudioDecodeException
import com.example.smartfileexplorer.audio.model.DecodedAudio
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

interface AudioDecoder {
    suspend fun decodeForAnalysis(
        uri: Uri,
        targetSampleRate: Int = 22050,
        maxAnalysisDurationSec: Int = 120,
        waveformBarCount: Int = 180,
        onDecodeProgress: (Float) -> Unit = {}
    ): DecodedAudio
}

/**
 * Streams compressed audio files through Android MediaExtractor + MediaCodec into
 * bounded-memory mono PCM floats at targetSampleRate while simultaneously downsampling
 * full-file waveform amplitude peaks.
 */
class AndroidMediaCodecAudioDecoder(private val context: Context) : AudioDecoder {

    override suspend fun decodeForAnalysis(
        uri: Uri,
        targetSampleRate: Int,
        maxAnalysisDurationSec: Int,
        waveformBarCount: Int,
        onDecodeProgress: (Float) -> Unit
    ): DecodedAudio {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        try {
            try {
                extractor.setDataSource(context, uri, null)
            } catch (e: Exception) {
                throw AudioDecodeException.FileNotFound("Unable to open audio URI: ${e.message}")
            }

            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = fmt
                    break
                }
            }

            if (audioTrackIndex < 0 || trackFormat == null) {
                throw AudioDecodeException.NoAudioTrack("File does not contain a playable audio track.")
            }

            val mime = trackFormat.getString(MediaFormat.KEY_MIME)
                ?: throw AudioDecodeException.UnsupportedFormat("Missing audio MIME type.")
            val durationUs = if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) {
                trackFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            val durationMs = (durationUs / 1000L).coerceAtLeast(0L)
            if (durationUs in 1L..799_999L) {
                throw AudioDecodeException.InsufficientDuration("Audio file is shorter than 0.8 seconds.")
            }

            extractor.selectTrack(audioTrackIndex)

            codec = try {
                MediaCodec.createDecoderByType(mime).apply {
                    configure(trackFormat, null, null, 0)
                    start()
                }
            } catch (e: Exception) {
                throw AudioDecodeException.UnsupportedFormat("Decoder unavailable for $mime: ${e.message}")
            }

            var currentSampleRate = trackFormat.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 44100)
            var currentChannels = trackFormat.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 2).coerceAtLeast(1)
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            val originalSampleRate = currentSampleRate
            val originalChannels = currentChannels

            // Bounded PCM buffer for tempo DSP (e.g., maxAnalysisDurationSec * targetSampleRate floats)
            val maxAnalysisSamples = maxAnalysisDurationSec * targetSampleRate
            val analysisBuffer = FloatArray(maxAnalysisSamples)
            var analysisWritePos = 0

            // Lightweight streaming waveform bucket peaks across the analyzed window
            val rawWaveformBins = FloatArray(waveformBarCount)
            val samplesPerWaveBin = max(1, maxAnalysisSamples / waveformBarCount)
            var totalMonoTargetSamples = 0L

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val timeoutUs = 10_000L

            while (!outputDone) {
                currentCoroutineContext().ensureActive()

                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(timeoutUs)
                    if (inIndex >= 0) {
                        val inputBuf = codec.getInputBuffer(inIndex)
                        if (inputBuf != null) {
                            val sampleSize = extractor.readSampleData(inputBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inIndex,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                val pts = extractor.sampleTime
                                codec.queueInputBuffer(inIndex, 0, sampleSize, pts, 0)
                                extractor.advance()
                                if (durationUs > 0L) {
                                    onDecodeProgress((pts.toFloat() / durationUs.toFloat()).coerceIn(0f, 0.9f))
                                }
                            }
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFormat = codec.outputFormat
                        currentSampleRate = newFormat.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, currentSampleRate)
                        currentChannels = newFormat.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, currentChannels).coerceAtLeast(1)
                        pcmEncoding = newFormat.getIntegerOrDefault(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    }
                    outIndex >= 0 -> {
                        val outBuffer = codec.getOutputBuffer(outIndex)
                        if (outBuffer != null && bufferInfo.size > 0) {
                            outBuffer.position(bufferInfo.offset)
                            outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            outBuffer.order(ByteOrder.LITTLE_ENDIAN)

                            val stepRatio = currentSampleRate.toDouble() / targetSampleRate.toDouble()
                            val monoChunk = decodeBufferToMono(outBuffer, bufferInfo.size, currentChannels, pcmEncoding)

                            // Streaming downsample into analysisBuffer & waveform bins
                            var pos = 0.0
                            while (pos < monoChunk.size && analysisWritePos < maxAnalysisSamples) {
                                val idx = pos.toInt().coerceIn(0, monoChunk.lastIndex)
                                val sample = monoChunk[idx]
                                analysisBuffer[analysisWritePos] = sample

                                val binIdx = (analysisWritePos / samplesPerWaveBin).coerceIn(0, waveformBarCount - 1)
                                val amp = abs(sample)
                                if (amp > rawWaveformBins[binIdx]) rawWaveformBins[binIdx] = amp

                                analysisWritePos++
                                totalMonoTargetSamples++
                                pos += stepRatio
                            }

                            // Stop decoding early once we've collected the bounded analysis window
                            if (analysisWritePos >= maxAnalysisSamples) {
                                outputDone = true
                            }
                        }

                        codec.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            if (analysisWritePos < targetSampleRate) {
                throw AudioDecodeException.InsufficientDuration(
                    "Decoded audio is too short (${analysisWritePos / targetSampleRate.toFloat()}s) for reliable BPM analysis."
                )
            }

            val trimmed = analysisBuffer.copyOf(analysisWritePos)
            val actualDurationMs = if (durationMs > 0L) durationMs else ((analysisWritePos * 1000L) / targetSampleRate)

            // Re-bin waveform cleanly over actual decoded length
            val waveform = ArrayList<Float>(waveformBarCount)
            val actualStep = trimmed.size.toDouble() / waveformBarCount.toDouble()
            var maxPeak = 1e-6f
            val tempPeaks = FloatArray(waveformBarCount)
            for (b in 0 until waveformBarCount) {
                val start = (b * actualStep).toInt().coerceIn(0, trimmed.lastIndex)
                val end = (((b + 1) * actualStep).toInt()).coerceIn(start + 1, trimmed.size)
                var peak = 0f
                for (i in start until end) {
                    val a = abs(trimmed[i])
                    if (a > peak) peak = a
                }
                tempPeaks[b] = peak
                if (peak > maxPeak) maxPeak = peak
            }
            for (b in 0 until waveformBarCount) {
                waveform.add((tempPeaks[b] / maxPeak).coerceIn(0f, 1f))
            }

            onDecodeProgress(1f)

            return DecodedAudio(
                samples = trimmed,
                sampleRate = targetSampleRate,
                durationMs = actualDurationMs,
                originalChannelCount = originalChannels,
                originalSampleRate = originalSampleRate,
                waveformPeaks = waveform
            )
        } catch (e: AudioDecodeException) {
            throw e
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            throw AudioDecodeException.CorruptedStream("Audio decoding failed: ${e.message ?: "corrupted stream"}")
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun decodeBufferToMono(
        buffer: java.nio.ByteBuffer,
        sizeBytes: Int,
        channels: Int,
        encoding: Int
    ): FloatArray {
        return if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
            val floatBuf = buffer.asFloatBuffer()
            val totalFloats = minOf(floatBuf.remaining(), sizeBytes / 4)
            val frames = totalFloats / channels
            val mono = FloatArray(frames)
            val inv = 1f / channels
            for (f in 0 until frames) {
                var sum = 0f
                for (c in 0 until channels) {
                    sum += floatBuf.get()
                }
                mono[f] = (sum * inv).coerceIn(-1f, 1f)
            }
            mono
        } else {
            val shortBuf = buffer.asShortBuffer()
            val totalShorts = minOf(shortBuf.remaining(), sizeBytes / 2)
            val frames = totalShorts / channels
            val mono = FloatArray(frames)
            val inv = 1f / (channels * 32768f)
            for (f in 0 until frames) {
                var sum = 0f
                for (c in 0 until channels) {
                    sum += shortBuf.get().toFloat()
                }
                mono[f] = (sum * inv).coerceIn(-1f, 1f)
            }
            mono
        }
    }

    private fun MediaFormat.getIntegerOrDefault(key: String, default: Int): Int {
        return if (containsKey(key)) getInteger(key) else default
    }
}
