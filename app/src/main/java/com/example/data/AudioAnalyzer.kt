package com.example.data

import kotlin.math.*

object AudioAnalyzer {
    private const val SAMPLE_RATE = 16000
    private const val FFT_SIZE = 512
    private const val HOP_SIZE = 256
    private const val NUM_MEL_FILTERS = 26
    private const val NUM_CEPS = 13

    // Precomputed Hamming window
    private val hammingWindow = DoubleArray(FFT_SIZE) { i ->
        0.54 - 0.46 * cos(2 * PI * i / (FFT_SIZE - 1))
    }

    // Mel filterbank weights
    private val filterBank: List<DoubleArray> by lazy {
        createMelFilterBank()
    }

    // Precomputed DCT matrix
    private val dctMatrix: Array<DoubleArray> by lazy {
        Array(NUM_CEPS) { i ->
            DoubleArray(NUM_MEL_FILTERS) { j ->
                cos(PI * i * (j + 0.5) / NUM_MEL_FILTERS)
            }
        }
    }

    /**
     * Extracts MFCC features from 16kHz, 16-bit mono PCM bytes.
     */
    fun extractMFCC(pcmBytes: ByteArray): Array<DoubleArray> {
        val samples = ShortArray(pcmBytes.size / 2)
        for (i in samples.indices) {
            val low = pcmBytes[2 * i].toInt() and 0xFF
            val high = pcmBytes[2 * i + 1].toInt()
            samples[i] = ((high shl 8) or low).toShort()
        }

        val doubleSamples = DoubleArray(samples.size) { samples[it].toDouble() / 32768.0 }
        if (doubleSamples.size < FFT_SIZE) {
            // Padding if audio is too short
            val padded = DoubleArray(FFT_SIZE)
            System.arraycopy(doubleSamples, 0, padded, 0, doubleSamples.size)
            return computeMFCCFromNormalizedSamples(padded)
        }

        return computeMFCCFromNormalizedSamples(doubleSamples)
    }

    private fun computeMFCCFromNormalizedSamples(samples: DoubleArray): Array<DoubleArray> {
        val numFrames = (samples.size - FFT_SIZE) / HOP_SIZE + 1
        if (numFrames <= 0) return emptyArray()

        val mfccFeatures = ArrayList<DoubleArray>()

        for (frameIdx in 0 until numFrames) {
            val start = frameIdx * HOP_SIZE
            val frame = DoubleArray(FFT_SIZE)
            System.arraycopy(samples, start, frame, 0, FFT_SIZE)

            // 1. Windowing
            val windowedFrame = DoubleArray(FFT_SIZE) { i -> frame[i] * hammingWindow[i] }

            // 2. FFT
            val re = windowedFrame.clone()
            val im = DoubleArray(FFT_SIZE)
            fft(re, im)

            // 3. Power Spectrum
            val powerSpectrum = DoubleArray(FFT_SIZE / 2 + 1)
            for (k in powerSpectrum.indices) {
                powerSpectrum[k] = (re[k] * re[k] + im[k] * im[k]) / FFT_SIZE
            }

            // 4. Mel Filterbank Energies
            val melEnergies = DoubleArray(NUM_MEL_FILTERS)
            for (m in 0 until NUM_MEL_FILTERS) {
                val weights = filterBank[m]
                var energy = 0.0
                for (k in weights.indices) {
                    energy += powerSpectrum[k] * weights[k]
                }
                melEnergies[m] = ln(energy + 1e-5) // Log transform
            }

            // 5. DCT-II to obtain 13 MFCCs
            val mfcc = DoubleArray(NUM_CEPS)
            for (i in 0 until NUM_CEPS) {
                var sum = 0.0
                for (j in 0 until NUM_MEL_FILTERS) {
                    sum += melEnergies[j] * dctMatrix[i][j]
                }
                mfcc[i] = sum
            }

            mfccFeatures.add(mfcc)
        }

        // 6. Cepstral Mean Subtraction (CMS) for noise cancellation and channel normalization
        val finalFeatures = Array(mfccFeatures.size) { DoubleArray(NUM_CEPS) }
        val means = DoubleArray(NUM_CEPS)
        for (i in 0 until NUM_CEPS) {
            var sum = 0.0
            for (f in mfccFeatures.indices) {
                sum += mfccFeatures[f][i]
            }
            means[i] = sum / mfccFeatures.size
        }

        for (f in mfccFeatures.indices) {
            for (i in 0 until NUM_CEPS) {
                finalFeatures[f][i] = mfccFeatures[f][i] - means[i]
            }
        }

        return finalFeatures
    }

    /**
     * Compute DTW distance between two MFCC feature sets.
     * Returns a normalized distance value. Lower means a closer match.
     */
    fun computeDTWDistance(test: Array<DoubleArray>, reference: Array<DoubleArray>): Double {
        val n = test.size
        val m = reference.size

        if (n == 0 || m == 0) return Double.MAX_VALUE

        // DTW table
        val dtw = Array(n) { DoubleArray(m) }

        // Initial cell
        dtw[0][0] = euclideanDistance(test[0], reference[0])

        // First row
        for (j in 1 until m) {
            dtw[0][j] = dtw[0][j - 1] + euclideanDistance(test[0], reference[j])
        }

        // First column
        for (i in 1 until n) {
            dtw[i][0] = dtw[i - 1][0] + euclideanDistance(test[i], reference[0])
        }

        // Dynamic programming matching
        for (i in 1 until n) {
            for (j in 1 until m) {
                val cost = euclideanDistance(test[i], reference[j])
                val minPrev = minOf(
                    dtw[i - 1][j],      // Insertion
                    dtw[i][j - 1],      // Deletion
                    dtw[i - 1][j - 1]   // Match
                )
                dtw[i][j] = cost + minPrev
            }
        }

        // Normalized distance by warp path length (approx. n + m)
        return dtw[n - 1][m - 1] / (n + m)
    }

    private fun euclideanDistance(a: DoubleArray, b: DoubleArray): Double {
        var sum = 0.0
        for (i in a.indices) {
            val diff = a[i] - b[i]
            sum += diff * diff
        }
        return sqrt(sum)
    }

    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        if (n == 0) return

        // Bit reversal
        var i = 0
        for (j in 1 until n - 1) {
            var k = n shr 1
            while (i >= k) {
                i -= k
                k = k shr 1
            }
            i += k
            if (j < i) {
                val tempRe = re[j]
                re[j] = re[i]
                re[i] = tempRe

                val tempIm = im[j]
                im[j] = im[i]
                im[i] = tempIm
            }
        }

        // Butterfly calculations
        var size = 2
        while (size <= n) {
            val halfSize = size shr 1
            for (j in 0 until halfSize) {
                val angle = -2 * PI * j / size
                val wr = cos(angle)
                val wi = sin(angle)
                for (k in 0 until n step size) {
                    val idx1 = k + j
                    val idx2 = idx1 + halfSize
                    val tRe = re[idx2] * wr - im[idx2] * wi
                    val tIm = re[idx2] * wi + im[idx2] * wr

                    re[idx2] = re[idx1] - tRe
                    im[idx2] = im[idx1] - tIm
                    re[idx1] = re[idx1] + tRe
                    im[idx1] = im[idx1] + tIm
                }
            }
            size = size shl 1
        }
    }

    private fun createMelFilterBank(): List<DoubleArray> {
        val minFreq = 100.0
        val maxFreq = 8000.0

        val melMin = 1127.0 * ln(1.0 + minFreq / 700.0)
        val melMax = 1127.0 * ln(1.0 + maxFreq / 700.0)

        // Generate filter boundary points
        val melPoints = DoubleArray(NUM_MEL_FILTERS + 2) { i ->
            melMin + i * (melMax - melMin) / (NUM_MEL_FILTERS + 1)
        }

        val hzPoints = DoubleArray(melPoints.size) { i ->
            700.0 * (exp(melPoints[i] / 1127.0) - 1.0)
        }

        val fftBinIndices = IntArray(hzPoints.size) { i ->
            floor((FFT_SIZE + 1) * hzPoints[i] / SAMPLE_RATE).toInt()
        }

        val filters = ArrayList<DoubleArray>()
        val numPowerBins = FFT_SIZE / 2 + 1

        for (m in 1..NUM_MEL_FILTERS) {
            val filterWeights = DoubleArray(numPowerBins)
            val leftBin = fftBinIndices[m - 1]
            val centerBin = fftBinIndices[m]
            val rightBin = fftBinIndices[m + 1]

            // Triangular rising edge
            for (k in leftBin until centerBin) {
                if (k < numPowerBins) {
                    filterWeights[k] = (k - leftBin).toDouble() / (centerBin - leftBin)
                }
            }
            // Triangular falling edge
            for (k in centerBin..rightBin) {
                if (k < numPowerBins) {
                    filterWeights[k] = (rightBin - k).toDouble() / (rightBin - centerBin)
                }
            }

            filters.add(filterWeights)
        }

        return filters
    }
}
