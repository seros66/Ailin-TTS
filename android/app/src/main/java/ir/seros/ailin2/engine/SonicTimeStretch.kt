package ir.seros.ailin2.engine

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Zero-boxing primitive FloatArray WSOLA time-stretcher, pitch-shifter,
 * and RMS loudness balancer so Parisa (FA) and Inflect-Nano-v2 (EN) sound seamless together.
 */
object SonicTimeStretch {

    private const val MIN_PITCH_HZ = 65
    private const val MAX_PITCH_HZ = 420
    private const val TARGET_RMS = 0.145f

    /**
     * Speed up or slow down mono [samples] at [sampleRate] by [factor] (> 1.0 = faster)
     * without changing vocal pitch. Uses primitive FloatArray (no boxing!).
     */
    fun changeSpeed(samples: FloatArray, sampleRate: Int, factor: Float): FloatArray {
        if (samples.isEmpty() || abs(factor - 1.0f) < 0.02f) return samples

        val minPeriod = (sampleRate / MAX_PITCH_HZ).coerceAtLeast(32)
        val maxPeriod = (sampleRate / MIN_PITCH_HZ).coerceAtMost(samples.size / 3)
        if (maxPeriod <= minPeriod || samples.size < maxPeriod * 3) {
            return samples
        }

        val estCap = ((samples.size / factor).roundToInt() + maxPeriod * 4).coerceAtLeast(1024)
        var out = FloatArray(estCap)
        var outPos = 0

        fun ensureCap(extra: Int) {
            if (outPos + extra <= out.size) return
            val newSize = maxOf(out.size * 2, outPos + extra + 1024)
            out = out.copyOf(newSize)
        }

        var inPos = 0
        val n = samples.size

        while (inPos + maxPeriod * 2 < n) {
            val period = findPitchPeriod(samples, inPos, minPeriod, maxPeriod)
            if (factor > 1.0f) {
                val skip = if (factor >= 2.0f) {
                    (period * (factor - 1.0f)).roundToInt().coerceAtLeast(period)
                } else {
                    period
                }
                val copyAfter = if (factor >= 2.0f) {
                    0
                } else {
                    (period * (2.0f - factor) / (factor - 1.0f)).roundToInt().coerceAtLeast(0)
                }

                if (inPos + skip + period >= n) break

                val safeCopy = minOf(copyAfter, n - (inPos + period + skip))
                ensureCap(period + safeCopy)

                val invP = 1.0f / period.toFloat()
                for (i in 0 until period) {
                    val w = i * invP
                    out[outPos++] = samples[inPos + i] * (1.0f - w) + samples[inPos + skip + i] * w
                }
                inPos += period + skip

                if (safeCopy > 0) {
                    System.arraycopy(samples, inPos, out, outPos, safeCopy)
                    outPos += safeCopy
                    inPos += safeCopy
                }
            } else {
                val copyAfter = (period * factor / (1.0f - factor)).roundToInt().coerceAtLeast(0)
                val safeCopy = minOf(copyAfter, n - (inPos + period))
                ensureCap(period * 2 + safeCopy)

                System.arraycopy(samples, inPos, out, outPos, period)
                outPos += period
                val invP = 1.0f / period.toFloat()
                val prevIdx = (inPos - period).coerceAtLeast(0)
                for (i in 0 until period) {
                    val w = i * invP
                    out[outPos++] = samples[prevIdx + i] * (1.0f - w) + samples[inPos + i] * w
                }
                inPos += period
                if (safeCopy > 0) {
                    System.arraycopy(samples, inPos, out, outPos, safeCopy)
                    outPos += safeCopy
                    inPos += safeCopy
                }
            }
        }

        val tail = n - inPos
        if (tail > 0) {
            ensureCap(tail)
            System.arraycopy(samples, inPos, out, outPos, tail)
            outPos += tail
        }

        return if (outPos == out.size) out else out.copyOf(outPos)
    }

    /** Pitch-shift via linear resampling followed by WSOLA tempo compensation. */
    fun changePitchSemitones(samples: FloatArray, sampleRate: Int, semitones: Float): FloatArray {
        if (samples.isEmpty() || abs(semitones) < 0.15f) return samples
        val ratio = 2.0.pow(semitones / 12.0).toFloat().coerceIn(0.65f, 1.5f)
        val resampledLen = (samples.size / ratio).roundToInt().coerceAtLeast(1)
        val resampled = FloatArray(resampledLen)
        val maxIdx = samples.size - 1
        for (i in 0 until resampledLen) {
            val pos = i * ratio
            val i0 = pos.toInt().coerceIn(0, maxIdx)
            val i1 = (i0 + 1).coerceAtMost(maxIdx)
            val frac = pos - i0
            resampled[i] = samples[i0] * (1.0f - frac) + samples[i1] * frac
        }
        return changeSpeed(resampled, sampleRate, 1.0f / ratio)
    }

    /** Balance loudness of a wave toward a consistent target RMS + optional dB trim, with soft peak ceiling. */
    fun balanceLoudness(
        samples: FloatArray,
        autoRms: Boolean,
        extraGainDb: Float = 0.0f,
    ): FloatArray {
        if (samples.isEmpty()) return samples
        var gain = if (abs(extraGainDb) >= 0.1f) 10.0.pow(extraGainDb / 20.0).toFloat() else 1.0f

        if (autoRms) {
            var sumSq = 0.0
            var activeCount = 0
            for (s in samples) {
                val a = abs(s)
                if (a > 0.01f) {
                    sumSq += (s * s).toDouble()
                    activeCount++
                }
            }
            if (activeCount >= 64) {
                val rms = sqrt(sumSq / activeCount).toFloat()
                if (rms > 0.005f) {
                    val rmsGain = (TARGET_RMS / rms).coerceIn(0.55f, 1.85f)
                    gain *= rmsGain
                }
            }
        }

        var maxAbs = 0f
        for (s in samples) {
            val a = abs(s * gain)
            if (a > maxAbs) maxAbs = a
        }
        if (maxAbs > 0.96f) {
            gain *= 0.96f / maxAbs
        }
        if (abs(gain - 1.0f) < 0.02f) return samples
        return FloatArray(samples.size) { samples[it] * gain }
    }

    private fun findPitchPeriod(
        samples: FloatArray,
        offset: Int,
        minP: Int,
        maxP: Int,
    ): Int {
        var bestP = minP
        var bestDiff = Float.MAX_VALUE
        var p = minP
        while (p <= maxP) {
            var diff = 0f
            var i = 0
            while (i < p) {
                diff += abs(samples[offset + i] - samples[offset + p + i])
                i += 2
            }
            val norm = diff / (p / 2 + 1)
            if (norm < bestDiff) {
                bestDiff = norm
                bestP = p
            }
            p += 2
        }
        val lo = (bestP - 2).coerceAtLeast(minP)
        val hi = (bestP + 2).coerceAtMost(maxP)
        var fineBest = bestP
        var fineDiff = Float.MAX_VALUE
        for (cand in lo..hi) {
            var diff = 0f
            for (i in 0 until cand) {
                diff += abs(samples[offset + i] - samples[offset + cand + i])
            }
            val norm = diff / cand
            if (norm < fineDiff) {
                fineDiff = norm
                fineBest = cand
            }
        }
        return fineBest
    }
}
