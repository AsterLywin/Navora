package io.github.asterlywin.navora.core.dspmath

/**
 * Crossfade decision rules. The crossfade engine itself lands in phase 3; the rules are
 * written and tested now (spec phase 1 test list) so the engine has a fixed contract:
 * never crossfade into a gapless album continuation, never on short tracks, and the fade
 * is clamped to what both tracks can give.
 */
object CrossfadeRules {

    const val MAX_CROSSFADE_MS = 12_000L

    /**
     * How long the fade between [currentDurationMs] and [nextDurationMs] may be.
     * Returns 0 when crossfade must not happen.
     */
    fun fadeDurationMs(
        requestedMs: Long,
        currentDurationMs: Long,
        nextDurationMs: Long,
        sameAlbumGapless: Boolean,
        userSkipped: Boolean,
    ): Long {
        if (requestedMs <= 0) return 0L
        if (sameAlbumGapless && !userSkipped) return 0L
        val shortest = minOf(currentDurationMs, nextDurationMs)
        if (shortest <= 0) return 0L
        // A track shorter than twice the fade would be mostly fade; skip it.
        if (requestedMs > shortest / 2) return 0L // overflow-safe form of shortest < requested*2
        return requestedMs.coerceAtMost(MAX_CROSSFADE_MS)
    }

    /** Equal-power fade gains at [fraction] (0 = start, 1 = end): (outgoing, incoming). */
    fun equalPowerGains(fraction: Float): Pair<Float, Float> {
        val f = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
        val angle = f * (Math.PI / 2).toFloat()
        return kotlin.math.cos(angle) to kotlin.math.sin(angle)
    }
}
