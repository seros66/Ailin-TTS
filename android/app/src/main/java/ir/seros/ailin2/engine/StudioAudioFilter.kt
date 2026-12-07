package ir.seros.ailin2.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure primitive-FloatArray studio post-processor (24 kHz):
 * 1) 90 Hz High-Pass (removes sub-bass hum)
 * 2) 4th-order 7.6 kHz Butterworth Low-Pass (eliminates negative-SNR >7.6 kHz cassette hiss)
 * 3) 512-pt Radix-2 STFT Per-Bin Quantile Wiener Denoiser (strips background floor cleanly)
 * 4) Subtle De-Box / Clarity EQ (-1.0 dB @ 330 Hz, +1.2 dB @ 3.1 kHz)
 * 5) Smooth 20 ms centered-RMS pause expander + 10 ms edge fades
 */
object StudioAudioFilter {

    private const val N_FFT = 512
    private const val HOP = 128
    private const val HALF_BINS = N_FFT / 2 + 1 // 257

    // Precomputed Hann window & Radix-2 trig tables for 512-pt FFT
    private val HANN = FloatArray(N_FFT) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (N_FFT - 1)))).toFloat()
    }
    private val HANN2 = FloatArray(N_FFT) { i -> HANN[i] * HANN[i] }

    private val BIT_REV = IntArray(N_FFT).also { arr ->
        val bits = 9 // log2(512)
        for (i in 0 until N_FFT) {
            var rev = 0
            var x = i
            for (b in 0 until bits) {
                rev = (rev shl 1) or (x and 1)
                x = x ushr 1
            }
            arr[i] = rev
        }
    }

    private val COS_TAB = DoubleArray(N_FFT / 2) { k -> cos(-2.0 * PI * k / N_FFT) }
    private val SIN_TAB = DoubleArray(N_FFT / 2) { k -> sin(-2.0 * PI * k / N_FFT) }

    fun cleanChunk(audio: FloatArray, sampleRate: Int = AvaEngine.SAMPLE_RATE): FloatArray {
        if (audio.size < 128) return audio

        // 1. Sub-bass 90 Hz HPF + 4th-order 9.0 kHz LPF
        var x = highPass(audio, sampleRate, 90.0, 0.7071)
        x = lowPassButter4(x, sampleRate, 9000.0)

        // 2. STFT Wiener denoiser
        x = wienerClean(x, sampleRate)

        // 3. Mild Studio De-Box & Clarity EQ
        x = peakingEq(x, sampleRate, 330.0, -1.0, 1.0)
        x = peakingEq(x, sampleRate, 3100.0, 1.2, 0.90)

        // 4. Smooth pause expander + 10 ms fade edges
        x = pauseExpander(x, sampleRate)

        val fade = minOf((0.010f * sampleRate).toInt(), x.size / 4)
        if (fade > 0) {
            val inv = 1.0f / fade.toFloat()
            for (i in 0 until fade) {
                val r = i * inv
                x[i] *= r
                x[x.size - 1 - i] *= r
            }
        }
        return x
    }

    private fun applyBiquad(x: FloatArray, b0: Double, b1: Double, b2: Double, a1: Double, a2: Double): FloatArray {
        val y = FloatArray(x.size)
        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0
        for (i in x.indices) {
            val xi = x[i].toDouble()
            val yi = b0 * xi + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = xi
            y2 = y1
            y1 = yi
            y[i] = yi.toFloat()
        }
        return y
    }

    private fun highPass(x: FloatArray, sr: Int, fc: Double, q: Double): FloatArray {
        val w0 = 2.0 * PI * fc / sr
        val cw = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val a0 = 1.0 + alpha
        return applyBiquad(
            x,
            (1.0 + cw) * 0.5 / a0,
            -(1.0 + cw) / a0,
            (1.0 + cw) * 0.5 / a0,
            (-2.0 * cw) / a0,
            (1.0 - alpha) / a0,
        )
    }

    private fun lowPass(x: FloatArray, sr: Int, fc: Double, q: Double): FloatArray {
        val w0 = 2.0 * PI * fc / sr
        val cw = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val a0 = 1.0 + alpha
        return applyBiquad(
            x,
            (1.0 - cw) * 0.5 / a0,
            (1.0 - cw) / a0,
            (1.0 - cw) * 0.5 / a0,
            (-2.0 * cw) / a0,
            (1.0 - alpha) / a0,
        )
    }

    private fun lowPassButter4(x: FloatArray, sr: Int, fc: Double): FloatArray {
        val stage1 = lowPass(x, sr, fc, 0.5411961)
        return lowPass(stage1, sr, fc, 1.3065630)
    }

    private fun peakingEq(x: FloatArray, sr: Int, fc: Double, gainDb: Double, q: Double): FloatArray {
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * fc / sr
        val cw = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val a0 = 1.0 + alpha / a
        return applyBiquad(
            x,
            (1.0 + alpha * a) / a0,
            (-2.0 * cw) / a0,
            (1.0 - alpha * a) / a0,
            (-2.0 * cw) / a0,
            (1.0 - alpha / a) / a0,
        )
    }

    private fun fft512(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        for (i in 0 until N_FFT) {
            val j = BIT_REV[i]
            if (j > i) {
                var tmp = re[i]; re[i] = re[j]; re[j] = tmp
                tmp = im[i]; im[i] = im[j]; im[j] = tmp
            }
        }
        var len = 2
        while (len <= N_FFT) {
            val half = len ushr 1
            val step = N_FFT / len
            for (i in 0 until N_FFT step len) {
                var kIdx = 0
                for (j in 0 until half) {
                    val wr = COS_TAB[kIdx]
                    val wi = if (inverse) -SIN_TAB[kIdx] else SIN_TAB[kIdx]
                    val p = i + j
                    val q = p + half
                    val tr = wr * re[q] - wi * im[q]
                    val ti = wr * im[q] + wi * re[q]
                    re[q] = re[p] - tr
                    im[q] = im[p] - ti
                    re[p] += tr
                    im[p] += ti
                    kIdx += step
                }
            }
            len = len shl 1
        }
        if (inverse) {
            val invN = 1.0 / N_FFT
            for (i in 0 until N_FFT) {
                re[i] *= invN
                im[i] *= invN
            }
        }
    }

    private fun wienerClean(x: FloatArray, sr: Int): FloatArray {
        val pad = N_FFT
        val xp = FloatArray(x.size + pad * 2)
        System.arraycopy(x, 0, xp, pad, x.size)

        val nFrames = (xp.size - N_FFT) / HOP + 1
        if (nFrames < 6) return x

        val specRe = Array(nFrames) { FloatArray(HALF_BINS) }
        val specIm = Array(nFrames) { FloatArray(HALF_BINS) }
        val mag2 = Array(nFrames) { FloatArray(HALF_BINS) }
        val frameRms = FloatArray(nFrames)

        val re = DoubleArray(N_FFT)
        val im = DoubleArray(N_FFT)

        for (t in 0 until nFrames) {
            val s = t * HOP
            var sumSq = 0.0
            for (i in 0 until N_FFT) {
                val sample = xp[s + i]
                sumSq += sample * sample
                re[i] = (sample * HANN[i]).toDouble()
                im[i] = 0.0
            }
            frameRms[t] = sqrt((sumSq / N_FFT) + 1e-12).toFloat()
            fft512(re, im, false)
            val rArr = specRe[t]
            val iArr = specIm[t]
            val mArr = mag2[t]
            for (b in 0 until HALF_BINS) {
                val rb = re[b].toFloat()
                val ib = im[b].toFloat()
                rArr[b] = rb
                iArr[b] = ib
                mArr[b] = rb * rb + ib * ib
            }
        }

        // Smooth power across 3 time frames & 3 freq bins to eliminate musical noise
        val mag2S = Array(nFrames) { FloatArray(HALF_BINS) }
        val tmpRow = FloatArray(HALF_BINS)
        for (t in 0 until nFrames) {
            val tm1 = mag2[(t - 1).coerceAtLeast(0)]
            val t0 = mag2[t]
            val tp1 = mag2[(t + 1).coerceAtMost(nFrames - 1)]
            for (b in 0 until HALF_BINS) {
                tmpRow[b] = 0.22f * tm1[b] + 0.56f * t0[b] + 0.22f * tp1[b]
            }
            val dst = mag2S[t]
            for (b in 0 until HALF_BINS) {
                val bm1 = tmpRow[(b - 1).coerceAtLeast(0)]
                val bp1 = tmpRow[(b + 1).coerceAtMost(HALF_BINS - 1)]
                dst[b] = 0.15f * bm1 + 0.70f * tmpRow[b] + 0.15f * bp1
            }
        }

        // Non-zero RMS values to locate pause/inter-word noise floor
        val nzList = FloatArray(nFrames)
        var nzCount = 0
        for (t in 0 until nFrames) {
            if (frameRms[t] > 3e-4f) nzList[nzCount++] = frameRms[t]
        }
        val speechRef: Float
        val floorMin: Float
        if (nzCount >= 16) {
            val sortedNz = nzList.copyOf(nzCount).also { it.sort() }
            floorMin = sortedNz[((nzCount - 1) * 0.08).toInt()]
            speechRef = sortedNz[((nzCount - 1) * 0.85).toInt()]
        } else {
            floorMin = 0f
            speechRef = 0.05f
        }

        // Per-frequency-bin 25th percentile noise PSD
        val noisePsd = FloatArray(HALF_BINS)
        val colVals = FloatArray(nFrames)
        for (b in 0 until HALF_BINS) {
            var c = 0
            for (t in 0 until nFrames) {
                if (nzCount < 16 || frameRms[t] >= floorMin) {
                    colVals[c++] = mag2S[t][b]
                }
            }
            val used = if (c > 0) c else 1
            val sorted = colVals.copyOf(used).also { it.sort() }
            val q = if (nzCount >= 16) 0.16 else 0.12
            noisePsd[b] = sorted[((used - 1) * q).toInt()]
        }
        // Frequency smooth [0.2, 0.6, 0.2]
        val noiseSmooth = FloatArray(HALF_BINS)
        for (b in 0 until HALF_BINS) {
            val bm1 = noisePsd[(b - 1).coerceAtLeast(0)]
            val bp1 = noisePsd[(b + 1).coerceAtMost(HALF_BINS - 1)]
            noiseSmooth[b] = 0.2f * bm1 + 0.6f * noisePsd[b] + 0.2f * bp1
        }

        val quietThr = speechRef * 0.1188f // -18.5 dB
        val hzPerBin = sr.toFloat() / N_FFT
        val alphaF = FloatArray(HALF_BINS) { b -> if (b * hzPerBin >= 1500f) 1.75f else 1.25f }

        val gPrev = FloatArray(HALF_BINS)
        val outP = FloatArray(xp.size)
        val normP = FloatArray(xp.size)

        for (t in 0 until nFrames) {
            val spProb = ((frameRms[t] - quietThr * 0.45f) / (quietThr * 1.35f + 1e-9f)).coerceIn(0f, 1f)
            val gMin = 0.04f + 0.24f * spProb
            val mRow = mag2S[t]
            val rArr = specRe[t]
            val iArr = specIm[t]

            for (b in 0 until HALF_BINS) {
                val snr = (mRow[b] / (noiseSmooth[b] + 1e-12f) - 1.0f).coerceAtLeast(0f)
                val rawG = snr / (snr + alphaF[b] + 1e-6f)
                val g = maxOf(gMin, rawG)
                val smG = if (t == 0) {
                    g
                } else {
                    val prev = gPrev[b]
                    val coeff = if (g > prev) 0.38f else 0.72f
                    coeff * prev + (1.0f - coeff) * g
                }
                gPrev[b] = smG

                re[b] = (rArr[b] * smG).toDouble()
                im[b] = (iArr[b] * smG).toDouble()
                if (b in 1 until N_FFT / 2) {
                    re[N_FFT - b] = re[b]
                    im[N_FFT - b] = -im[b]
                }
            }

            fft512(re, im, true)
            val s = t * HOP
            for (i in 0 until N_FFT) {
                outP[s + i] += re[i].toFloat() * HANN[i]
                normP[s + i] += HANN2[i]
            }
        }

        val out = FloatArray(x.size)
        for (i in out.indices) {
            val denom = normP[pad + i].coerceAtLeast(1e-6f)
            out[i] = outP[pad + i] / denom
        }
        return out
    }

    private fun pauseExpander(x: FloatArray, sr: Int): FloatArray {
        val n = x.size
        val halfWin = ((0.010f * sr).toInt()).coerceAtLeast(16)
        val winLen = halfWin * 2 + 1
        // Prefix sum of squares for O(N) centered 20 ms RMS lookahead
        val pref = DoubleArray(n + 1)
        for (i in 0 until n) {
            val v = x[i].toDouble()
            pref[i + 1] = pref[i] + v * v
        }

        val env = FloatArray(n)
        val envDb = FloatArray(n)
        val nzDb = FloatArray(n)
        var nzCount = 0
        for (i in 0 until n) {
            val lo = (i - halfWin).coerceAtLeast(0)
            val hi = (i + halfWin + 1).coerceAtMost(n)
            val meanSq = (pref[hi] - pref[lo]) / (hi - lo).coerceAtLeast(1)
            val rms = sqrt(meanSq + 1e-12).toFloat()
            env[i] = rms
            val db = (20.0 * log10(rms + 1e-9)).toFloat()
            envDb[i] = db
            if (rms > 2e-4f) nzDb[nzCount++] = db
        }

        val refDb = if (nzCount > 16) {
            val sorted = nzDb.copyOf(nzCount).also { it.sort() }
            sorted[((nzCount - 1) * 0.85).toInt()]
        } else -22.0f

        val thrDb = refDb - 24.0f
        val aAtk = exp(-1.0 / (0.005 * sr)).toFloat()
        val aRel = exp(-1.0 / (0.042 * sr)).toFloat()

        val out = FloatArray(n)
        var curG = 1.0f
        for (i in 0 until n) {
            val db = envDb[i]
            val targetG = if (db < thrDb) {
                val excess = (thrDb - db).coerceIn(0f, 24f)
                val soft = minOf(1.0f, excess / 6.5f)
                val gateDb = maxOf(-24.0f, -(excess * 1.0f) * (0.45f + 0.55f * soft))
                10.0f.pow(gateDb / 20.0f)
            } else {
                1.0f
            }
            val c = if (targetG > curG) aAtk else aRel
            curG = c * curG + (1.0f - c) * targetG
            out[i] = x[i] * curG
        }

        var peak = 0f
        for (v in out) {
            val a = abs(v)
            if (a > peak) peak = a
        }
        if (peak > 0.98f) {
            val sc = 0.98f / peak
            for (i in out.indices) out[i] *= sc
        }
        return out
    }
}
