package io.github.asterlywin.navora.core.dspmath

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Phase-3 dynamics math, pure Kotlin: the playback limiter, the peak
 * normalizer with online analysis, balance/mono mixing and level metering.
 * Every entry point sanitizes hostile input (NaN, Infinity, zero rates) —
 * the output is always finite and bounded.
 */

/**
 * A linked peak limiter: one gain for all channels, instant attack so the
 * output can never pass [ceiling] (that is the guarantee a limiter owes),
 * and a smooth release so it does not pump. No lookahead delay.
 */
class PeakLimiter(
    ceilingDb: Float = DEFAULT_CEILING_DB,
    releaseMs: Float = 100f,
) {
    var ceiling: Float = dbToLinear(sanitizeCeilingDb(ceilingDb))
        private set

    private var releaseMs: Float = sanitizeRelease(releaseMs)
    private var sampleRate: Int = 0
    private var releaseCoeff: Float = 0f

    /** Current gain reduction, 0..1 (1 = untouched). */
    var gain: Float = 1f
        private set

    fun configure(sampleRateHz: Int, ceilingDb: Float, releaseMs: Float = this.releaseMs) {
        sampleRate = sampleRateHz.coerceAtLeast(0)
        ceiling = dbToLinear(sanitizeCeilingDb(ceilingDb))
        this.releaseMs = sanitizeRelease(releaseMs)
        releaseCoeff = if (sampleRate > 0) {
            (1.0 - exp(-1.0 / (sampleRate * this.releaseMs / 1000.0))).toFloat()
        } else {
            0f
        }
    }

    fun reset() {
        gain = 1f
    }

    /**
     * The gain to apply to one frame whose loudest channel is [framePeak]
     * (absolute, pre-limiter). Instant attack, smooth release.
     */
    fun gainForFrame(framePeak: Float): Float {
        val peak = if (framePeak.isFinite()) abs(framePeak) else 0f
        val needed = if (peak > ceiling && peak > 0f) ceiling / peak else 1f
        gain = if (needed < gain) {
            needed // attack now: this frame must not pass the ceiling
        } else {
            // Release towards the needed gain, never overshooting it.
            val released = gain + (needed - gain) * releaseCoeff
            minOf(released, needed).coerceIn(0f, 1f)
        }
        return gain
    }

    companion object {
        const val DEFAULT_CEILING_DB = -0.3f
        const val MIN_CEILING_DB = -12f
        const val MAX_CEILING_DB = 0f

        fun sanitizeCeilingDb(db: Float): Float =
            if (db.isFinite()) db.coerceIn(MIN_CEILING_DB, MAX_CEILING_DB) else DEFAULT_CEILING_DB

        private fun sanitizeRelease(ms: Float): Float =
            if (ms.isFinite()) ms.coerceIn(10f, 1_000f) else 100f

        fun dbToLinear(db: Float): Float =
            if (db.isFinite()) 10f.pow(db / 20f) else 1f
    }
}

/**
 * Peak normalizer with online analysis (the reference player's normalizer): it watches the
 * loudest sample heard so far in the track and applies the gain that brings
 * that peak to the target level. Gain drops instantly when a louder peak
 * arrives (so the target is never passed by much) and rises slowly, so a
 * quiet intro is not pumped up and down. Seeded from the file's peak tag
 * when there is one, so the right gain applies from the first sample.
 */
class PeakNormalizer(
    targetDb: Float = DEFAULT_TARGET_DB,
) {
    var target: Float = PeakLimiter.dbToLinear(sanitizeTargetDb(targetDb))
        private set

    /** Loudest pre-normalizer sample observed this track (0 = nothing yet). */
    var observedPeak: Float = 0f
        private set

    /** Gain currently applied. */
    var gain: Float = 1f
        private set

    fun configure(targetDb: Float) {
        target = PeakLimiter.dbToLinear(sanitizeTargetDb(targetDb))
    }

    /** New track: forget the analysis, optionally seed from the peak tag. */
    fun reset(seedPeak: Float? = null) {
        observedPeak = seedPeak?.takeIf { it.isFinite() && it > 0f }?.coerceAtMost(4f) ?: 0f
        gain = desiredGain()
    }

    /**
     * Feeds one frame's pre-normalizer peak and returns the gain for it.
     * [riseCoeff] is the per-frame smoothing for upward moves.
     */
    fun gainForFrame(framePeak: Float, riseCoeff: Float): Float {
        val peak = if (framePeak.isFinite()) abs(framePeak) else 0f
        if (peak > observedPeak) observedPeak = peak
        val desired = desiredGain()
        gain = if (desired < gain) {
            desired
        } else {
            val c = if (riseCoeff.isFinite()) riseCoeff.coerceIn(0f, 1f) else 0f
            gain + (desired - gain) * c
        }
        return gain
    }

    private fun desiredGain(): Float {
        if (observedPeak <= 0f) return 1f
        return (target / observedPeak).coerceIn(MIN_GAIN, MAX_GAIN)
    }

    companion object {
        const val DEFAULT_TARGET_DB = -1f
        const val MIN_TARGET_DB = -24f
        const val MAX_TARGET_DB = 0f

        /** At most +12 dB of lift; a silent file stays silent, not noise. */
        val MAX_GAIN: Float = PeakLimiter.dbToLinear(12f)
        val MIN_GAIN: Float = PeakLimiter.dbToLinear(-24f)

        fun sanitizeTargetDb(db: Float): Float =
            if (db.isFinite()) db.coerceIn(MIN_TARGET_DB, MAX_TARGET_DB) else DEFAULT_TARGET_DB
    }
}

/** Balance (constant-power pan law) and mono mixing. */
object ChannelMix {

    /**
     * Left/right gains for [balance] in -1 (full left) .. +1 (full right).
     * Constant power: centre is unity on both, hard pan keeps total power.
     */
    fun balanceGains(balance: Float): Pair<Float, Float> {
        val b = if (balance.isFinite()) balance.coerceIn(-1f, 1f) else 0f
        // Angle 0..PI/2; centre (PI/4) must give 1.0, so scale by sqrt(2).
        val angle = (b + 1f) * (PI / 4).toFloat()
        val scale = sqrt(2f)
        return (cos(angle) * scale).coerceAtMost(scale) to (sin(angle) * scale).coerceAtMost(scale)
    }

    /** Mono mix of a stereo pair: the average, so level is preserved. */
    fun mono(left: Float, right: Float): Float {
        val l = if (left.isFinite()) left else 0f
        val r = if (right.isFinite()) right else 0f
        return (l + r) * 0.5f
    }
}

/** One level-meter reading: peak and RMS of the last buffer, 0..1+. */
data class LevelReading(
    val peak: Float = 0f,
    val rms: Float = 0f,
    /** Recent peak buckets for the waveform strip, oldest first, 0..1. */
    val waveform: List<Float> = emptyList(),
)

/** Peak/RMS accumulation for one buffer, allocation-free. */
class LevelMeter {
    private var peak: Float = 0f
    private var sumSquares: Double = 0.0
    private var count: Long = 0L

    fun reset() {
        peak = 0f
        sumSquares = 0.0
        count = 0L
    }

    fun add(sample: Float) {
        if (!sample.isFinite()) return
        val a = abs(sample)
        if (a > peak) peak = a
        sumSquares += sample.toDouble() * sample
        count++
    }

    fun reading(): LevelReading {
        val rms = if (count > 0) sqrt(sumSquares / count).toFloat() else 0f
        return LevelReading(peak = peak, rms = if (rms.isFinite()) rms else 0f)
    }
}
