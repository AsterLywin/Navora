package io.github.asterlywin.navora.core.dspmath

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Result of an on-the-fly loudness analysis (audit 12, ReplayGain). */
data class LoudnessResult(
    /** Gain in dB that brings the track to the reference loudness. */
    val gainDb: Float,
    /** Loudest absolute sample, 0..~1 (for clipping prevention). */
    val peak: Float,
    /** Integrated loudness estimate in LUFS. */
    val loudnessLufs: Float,
    /** Seconds of audio actually analyzed. */
    val analyzedSeconds: Double,
)

/**
 * Streaming loudness estimator for ReplayGain analysis of untagged files.
 *
 * A deliberately bounded BS.1770-style estimate, not a mastering meter:
 * K-weighting (high shelf + high pass, RBJ biquads per channel), 100 ms
 * block energies, absolute gate at -70 LUFS and relative gate at -10 LU,
 * reference loudness -18 LUFS (the ReplayGain 2.0 target, so analyzed
 * gains sit beside tag gains). Memory is one double per 100 ms block,
 * capped; samples are consumed as they stream past and never retained.
 * Pure math: the decoder lives in core/media, this is JVM-tested.
 */
class LoudnessAnalyzer(
    private val sampleRateHz: Int,
    private val channels: Int,
) {
    private val channelCount = channels.coerceIn(1, 8)
    private val valid = sampleRateHz in 8_000..384_000
    private val shelf = Array(channelCount) { BiquadState() }
    private val highPass = Array(channelCount) { BiquadState() }
    private val shelfCoeffs: DoubleArray
    private val highPassCoeffs: DoubleArray

    private val blockFrames: Int =
        if (valid) (sampleRateHz / 10).coerceAtLeast(1) else 1
    private var blockSumSquares = 0.0
    private var blockFrameCount = 0
    private val blockEnergies = ArrayList<Double>()
    private var peak = 0f
    private var totalFrames = 0L

    init {
        if (valid) {
            shelfCoeffs = highShelf(sampleRateHz.toDouble(), 1_681.974, 3.9998, 0.70717)
            highPassCoeffs = highPass(sampleRateHz.toDouble(), 38.135, 0.50033)
        } else {
            shelfCoeffs = IDENTITY
            highPassCoeffs = IDENTITY
        }
    }

    /** Feeds interleaved float samples in [-1, 1]. */
    fun accept(samples: FloatArray, offset: Int = 0, length: Int = samples.size - offset) {
        if (!valid || length <= 0) return
        val frames = length / channelCount
        var index = offset
        repeat(frames) {
            var frameEnergy = 0.0
            for (channel in 0 until channelCount) {
                val raw = samples[index++]
                val sample = if (raw.isFinite()) raw.coerceIn(-2f, 2f) else 0f
                val magnitude = abs(sample)
                if (magnitude > peak) peak = magnitude
                val weighted = highPass[channel].process(
                    shelf[channel].process(sample.toDouble(), shelfCoeffs),
                    highPassCoeffs,
                )
                // BS.1770 channel weights: front channels 1.0; surround
                // would be 1.41, unknown layout here, so 1.0 for all.
                frameEnergy += weighted * weighted
            }
            blockSumSquares += frameEnergy
            blockFrameCount++
            totalFrames++
            if (blockFrameCount >= blockFrames) flushBlock()
        }
    }

    private fun flushBlock() {
        if (blockFrameCount == 0) return
        if (blockEnergies.size < MAX_BLOCKS) {
            blockEnergies.add(blockSumSquares / blockFrameCount)
        }
        blockSumSquares = 0.0
        blockFrameCount = 0
    }

    /**
     * The estimate, or null when too little / too quiet audio was fed
     * (silence must not produce a huge positive gain).
     */
    fun result(): LoudnessResult? {
        flushBlock()
        if (!valid || totalFrames < sampleRateHz / 2 || blockEnergies.isEmpty()) {
            return null
        }
        // Absolute gate: drop blocks under -70 LUFS.
        val absoluteGate = 10.0.pow((-70.0 + 0.691) / 10.0)
        val audible = blockEnergies.filter { it > absoluteGate }
        if (audible.isEmpty()) return null
        val ungated = audible.average()
        if (ungated <= 0.0 || !ungated.isFinite()) return null
        // Relative gate: drop blocks 10 LU under the ungated loudness.
        val relativeGate = ungated / 10.0
        val gated = audible.filter { it > relativeGate }
        val meanSquare = if (gated.isEmpty()) ungated else gated.average()
        val loudness = -0.691 + 10.0 * log10(meanSquare)
        if (!loudness.isFinite() || loudness < -70.0) return null
        val gain = (REFERENCE_LUFS - loudness)
            .coerceIn(
                ReplayGainMath.MIN_GAIN_DB.toDouble(),
                ReplayGainMath.MAX_GAIN_DB.toDouble(),
            )
        return LoudnessResult(
            gainDb = gain.toFloat(),
            peak = peak.coerceIn(0f, 4f),
            loudnessLufs = loudness.toFloat(),
            analyzedSeconds = totalFrames.toDouble() / sampleRateHz,
        )
    }

    private class BiquadState {
        private var x1 = 0.0
        private var x2 = 0.0
        private var y1 = 0.0
        private var y2 = 0.0

        /** coeffs = [b0, b1, b2, a1, a2] with a0 normalized to 1. */
        fun process(x: Double, c: DoubleArray): Double {
            val y = c[0] * x + c[1] * x1 + c[2] * x2 - c[3] * y1 - c[4] * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            return if (y.isFinite()) y else 0.0
        }
    }

    companion object {
        /** ReplayGain 2.0 reference loudness. */
        const val REFERENCE_LUFS = -18.0

        /** ~5.5 hours of 100 ms blocks; beyond that the estimate stands. */
        const val MAX_BLOCKS = 200_000

        private val IDENTITY = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0)

        private fun highShelf(
            sampleRate: Double,
            frequency: Double,
            gainDb: Double,
            q: Double,
        ): DoubleArray {
            val a = 10.0.pow(gainDb / 40.0)
            val w = 2.0 * PI * frequency / sampleRate
            val alpha = sin(w) / (2.0 * q)
            val cosW = cos(w)
            val sqrtA = sqrt(a)
            val b0 = a * ((a + 1) + (a - 1) * cosW + 2 * sqrtA * alpha)
            val b1 = -2 * a * ((a - 1) + (a + 1) * cosW)
            val b2 = a * ((a + 1) - (a - 1) * cosW - 2 * sqrtA * alpha)
            val a0 = (a + 1) - (a - 1) * cosW + 2 * sqrtA * alpha
            val a1 = 2 * ((a - 1) - (a + 1) * cosW)
            val a2 = (a + 1) - (a - 1) * cosW - 2 * sqrtA * alpha
            return doubleArrayOf(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
        }

        private fun highPass(
            sampleRate: Double,
            frequency: Double,
            q: Double,
        ): DoubleArray {
            val w = 2.0 * PI * frequency / sampleRate
            val alpha = sin(w) / (2.0 * q)
            val cosW = cos(w)
            val b0 = (1 + cosW) / 2
            val b1 = -(1 + cosW)
            val b2 = (1 + cosW) / 2
            val a0 = 1 + alpha
            val a1 = -2 * cosW
            val a2 = 1 - alpha
            return doubleArrayOf(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
        }
    }
}
