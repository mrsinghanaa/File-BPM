package com.example.smartfileexplorer.audio.fft

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * In-place iterative Cooley-Tukey Radix-2 FFT with cached Hann windows.
 */
class Radix2Fft(private val size: Int) {

    init {
        require(size > 0 && (size and (size - 1)) == 0) {
            "FFT size must be a positive power of two, got $size"
        }
    }

    private val bitReversedIndices = IntArray(size)
    private val cosTable = FloatArray(size / 2)
    private val sinTable = FloatArray(size / 2)
    private val hannWindow = FloatArray(size)

    init {
        val levels = Integer.numberOfTrailingZeros(size)
        for (i in 0 until size) {
            var rev = 0
            var x = i
            for (bit in 0 until levels) {
                rev = (rev shl 1) or (x and 1)
                x = x ushr 1
            }
            bitReversedIndices[i] = rev
        }

        for (i in 0 until size / 2) {
            val angle = -2.0 * PI * i / size
            cosTable[i] = cos(angle).toFloat()
            sinTable[i] = sin(angle).toFloat()
        }

        for (i in 0 until size) {
            hannWindow[i] = (0.5 * (1.0 - cos(2.0 * PI * i / (size - 1)))).toFloat()
        }
    }

    fun applyHannWindow(input: FloatArray, offset: Int, outReal: FloatArray, outImag: FloatArray) {
        val available = (input.size - offset).coerceAtMost(size)
        for (i in 0 until available) {
            outReal[i] = input[offset + i] * hannWindow[i]
            outImag[i] = 0f
        }
        for (i in available until size) {
            outReal[i] = 0f
            outImag[i] = 0f
        }
    }

    fun transform(real: FloatArray, imag: FloatArray) {
        for (i in 0 until size) {
            val j = bitReversedIndices[i]
            if (j > i) {
                val tr = real[i]
                real[i] = real[j]
                real[j] = tr
                val ti = imag[i]
                imag[i] = imag[j]
                imag[j] = ti
            }
        }

        var halfSize = 1
        while (halfSize < size) {
            val step = size / (halfSize * 2)
            var i = 0
            while (i < size) {
                var k = 0
                for (j in 0 until halfSize) {
                    val idx1 = i + j
                    val idx2 = idx1 + halfSize
                    val c = cosTable[k]
                    val s = sinTable[k]
                    val tRe = real[idx2] * c - imag[idx2] * s
                    val tIm = real[idx2] * s + imag[idx2] * c
                    real[idx2] = real[idx1] - tRe
                    imag[idx2] = imag[idx1] - tIm
                    real[idx1] = real[idx1] + tRe
                    imag[idx1] = imag[idx1] + tIm
                    k += step
                }
                i += halfSize * 2
            }
            halfSize *= 2
        }
    }

    fun computeHalfMagnitudeSpectrum(real: FloatArray, imag: FloatArray, outMag: FloatArray) {
        val bins = size / 2 + 1
        for (k in 0 until bins) {
            val re = real[k]
            val im = imag[k]
            outMag[k] = sqrt(re * re + im * im)
        }
    }
}
