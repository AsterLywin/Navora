package io.github.asterlywin.navora.core.dspmath

/**
 * Crossfade decision rules (written in phase 1, engine landed in phase 3):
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

    /**
     * Whether [next] is the gapless continuation of [current]: same album and
     * the very next track number (or, without track numbers, same album and
     * artist). Such joins are never crossfaded — the album was mastered as one.
     */
    fun isGaplessContinuation(
        currentAlbum: String?,
        currentArtist: String?,
        currentTrackNumber: Int,
        nextAlbum: String?,
        nextArtist: String?,
        nextTrackNumber: Int,
    ): Boolean {
        val album = currentAlbum?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        if (album != nextAlbum?.trim()?.lowercase()) return false
        if (currentTrackNumber > 0 && nextTrackNumber > 0) {
            return nextTrackNumber == currentTrackNumber + 1
        }
        val artist = currentArtist?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        return artist == nextArtist?.trim()?.lowercase()
    }

    /**
     * Speed factor that brings a silent helper player level with the main one:
     * [driftMs] is helper position minus main position. Gentle (at most ±10%)
     * because the helper is silent only until the swap, and a wild factor
     * would make its buffer underrun. Adapted from Podium's crossfader
     * levelling (GPL-3.0, credited in NOTICE).
     */
    fun catchUpSpeed(driftMs: Long): Float = when {
        driftMs > 400 -> 0.90f
        driftMs > 150 -> 0.96f
        driftMs > IN_STEP_MS -> 0.99f
        driftMs < -400 -> 1.10f
        driftMs < -150 -> 1.04f
        driftMs < -IN_STEP_MS -> 1.01f
        else -> 1f
    }

    /** Positions within this many ms count as level for the swap. */
    const val IN_STEP_MS = 40L

    /**
     * Screen-off stretch after which crossfade stands down
     * (playback-stability item 5): nobody is watching the join, and
     * the helper player plus its watcher polling are pure battery
     * cost. Short screen-off (a glance away, a notification) keeps
     * the user's crossfade; a long pocket session goes gapless.
     */
    const val LONG_SCREEN_OFF_MS = 5L * 60 * 1_000

    /**
     * Whether crossfade must not start (playback-stability item 5):
     * Power Save mode always restrains it — the user explicitly
     * asked the system to save battery, and a second decoding
     * player is exactly what that mode exists to avoid — and so
     * does a long screen-off stretch. Restrained joins are plain
     * gapless follows; a fade already under way finishes, since
     * cutting it mid-swap would jump.
     */
    fun restrained(powerSaveMode: Boolean, screenOffForMs: Long): Boolean =
        powerSaveMode || screenOffForMs >= LONG_SCREEN_OFF_MS

    /** Equal-power fade gains at [fraction] (0 = start, 1 = end): (outgoing, incoming). */
    fun equalPowerGains(fraction: Float): Pair<Float, Float> {
        val f = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
        val angle = f * (Math.PI / 2).toFloat()
        return kotlin.math.cos(angle) to kotlin.math.sin(angle)
    }
}
