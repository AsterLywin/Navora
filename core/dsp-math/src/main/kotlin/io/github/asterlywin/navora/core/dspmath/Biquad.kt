package io.github.asterlywin.navora.core.dspmath

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * RBJ-cookbook peaking-EQ biquad math, pure Kotlin so it is unit-testable on the JVM and
 * reusable by the future Windows engine. Adapted from Podium's EqualizerProcessor filter
 * design (GPL-3.0, credited in NOTICE).
 */
object Biquad {

    /** An octave-wide peaking filter: Q = √2. */
    private val Q = sqrt(2.0)

    /** Half-octave bands (the 20-band layout): Q = √(2^0.5)/(2^0.5−1) ≈ 2.87. */
    const val HALF_OCTAVE_Q = 2.871

    /** Normalised coefficients: b0, b1, b2, a1, a2 (a0 folded in). */
    fun peaking(f0Hz: Double, gainDb: Double, sampleRateHz: Double, q: Double = Q): DoubleArray {
        if (!f0Hz.isFinite() || !gainDb.isFinite() || !sampleRateHz.isFinite() ||
            f0Hz <= 0.0 || sampleRateHz <= 0.0 || f0Hz >= sampleRateHz / 2
        ) {
            return doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0) // identity, never NaN coefficients
        }
        val a = 10.0.pow(gainDb.coerceIn(-24.0, 24.0) / 40)
        val w0 = 2 * PI * f0Hz / sampleRateHz
        val safeQ = if (q.isFinite() && q > 0.0) q else Q
        val alpha = sin(w0) / (2 * safeQ)
        val a0 = 1 + alpha / a
        return doubleArrayOf(
            (1 + alpha * a) / a0,
            (-2 * cos(w0)) / a0,
            (1 - alpha * a) / a0,
            (-2 * cos(w0)) / a0,
            (1 - alpha / a) / a0,
        )
    }

    /** One biquad's gain at [freqHz], in dB. */
    fun responseDb(c: DoubleArray, freqHz: Double, sampleRateHz: Double): Double {
        if (c.size < 5 || !freqHz.isFinite() || !sampleRateHz.isFinite() || sampleRateHz <= 0.0) {
            return 0.0
        }
        val w = 2 * PI * freqHz / sampleRateHz
        return responseDb(c, cos(w), sin(w), cos(2 * w), sin(2 * w))
    }

    private fun responseDb(
        c: DoubleArray,
        cw: Double,
        sw: Double,
        c2w: Double,
        s2w: Double,
    ): Double {
        if (c.size < 5) return 0.0
        val numRe = c[0] + c[1] * cw + c[2] * c2w
        val numIm = -(c[1] * sw + c[2] * s2w)
        val denRe = 1 + c[3] * cw + c[4] * c2w
        val denIm = -(c[3] * sw + c[4] * s2w)
        val num = numRe * numRe + numIm * numIm
        val den = denRe * denRe + denIm * denIm
        return 10 * log10(num / den)
    }

    /** The cascade's highest gain, in dB, over the audible range (log-spaced points). */
    fun peakResponseDb(coefficients: List<DoubleArray>, sampleRateHz: Double): Double {
        if (coefficients.isEmpty() || !sampleRateHz.isFinite() || sampleRateHz <= 100.0) return 0.0
        var peak = Double.NEGATIVE_INFINITY
        val top = minOf(20_000.0, sampleRateHz * 0.49)
        if (top <= 20.0) return 0.0
        // Trig depends only on the probe frequency, not the section: hoist it
        // out of the section loop (97 probes x up to 40 sections per EQ tick).
        val ratio = top / 20.0
        for (i in 0..96) {
            val f = 20.0 * ratio.pow(i / 96.0)
            val w = 2 * PI * f / sampleRateHz
            val cw = cos(w)
            val sw = sin(w)
            val c2w = cos(2 * w)
            val s2w = sin(2 * w)
            var db = 0.0
            for (c in coefficients) db += responseDb(c, cw, sw, c2w, s2w)
            if (db > peak) peak = db
        }
        return peak
    }

    /**
     * Linear headroom gain applied before the cascade so a boost never clips:
     * the curve's peak lands at 0 dB. Cuts need no headroom.
     */
    fun headroomGain(coefficients: List<DoubleArray>, sampleRateHz: Double): Float {
        val peakDb = peakResponseDb(coefficients, sampleRateHz)
        if (!peakDb.isFinite()) return 1f
        return 10.0.pow(-peakDb.coerceAtLeast(0.0) / 20).toFloat()
    }
}
