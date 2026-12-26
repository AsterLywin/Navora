package io.github.asterlywin.navora.core.ui

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * Pure interpolation between the playback service's 500ms position ticks:
 * without it the seekbar/time jump twice a second instead of moving.
 * [baseMs] is the last reported position, anchored at [baseUptimeMs];
 * paused (or a backwards clock) holds the base. Result is clamped to the
 * track so the bar never overshoots the end between ticks.
 */
fun interpolatedPositionMs(
    baseMs: Long,
    baseUptimeMs: Long,
    nowUptimeMs: Long,
    isPlaying: Boolean,
    durationMs: Long,
    speed: Float = 1f,
): Long {
    val base = baseMs.coerceAtLeast(0L)
    if (!isPlaying) return if (durationMs > 0) base.coerceAtMost(durationMs) else base
    val elapsed = (nowUptimeMs - baseUptimeMs).coerceAtLeast(0L)
    val advanced = base + (elapsed * speed.coerceAtLeast(0f)).toLong()
    return if (durationMs > 0) advanced.coerceAtMost(durationMs) else advanced
}

/**
 * Anchor for interpolating a sampled position: the moment the service
 * SAMPLED it ([sampledAtUptimeMs]), not the moment the UI received
 * it — anchoring at receipt made the shown position lag by the
 * sampling->publish->recompose latency on every tick. A missing,
 * future or stale (>2s, e.g. restored state) sample falls back to
 * [nowUptimeMs] so a seek/pause/track change still snaps.
 */
fun positionAnchorUptimeMs(sampledAtUptimeMs: Long, nowUptimeMs: Long): Long =
    if (sampledAtUptimeMs in 1..nowUptimeMs &&
        nowUptimeMs - sampledAtUptimeMs <= MAX_SAMPLE_AGE_MS
    ) {
        sampledAtUptimeMs
    } else {
        nowUptimeMs
    }

private const val MAX_SAMPLE_AGE_MS = 2_000L

/**
 * Live position for seekbars/time labels/lyrics, re-anchored on every
 * service tick and advanced locally while playing. The anchor is the
 * service's sample time ([sampledAtUptimeMs]), so the first shown
 * value already includes the publish latency instead of lagging it.
 * [stepMs] bounds recomposition: 50ms for bars, 25ms for the lyrics
 * highlight (word changes land within a frame or two; only the
 * lyrics composable recomposes, and only while it is visible).
 * [resetKey] (track id) snaps instead of interpolating across tracks.
 */
@Composable
fun rememberInterpolatedPositionMs(
    positionMs: Long,
    isPlaying: Boolean,
    durationMs: Long,
    speed: Float = 1f,
    resetKey: Any? = null,
    sampledAtUptimeMs: Long = 0L,
    stepMs: Long = INTERPOLATION_STEP_MS,
): Long {
    var shown by remember(resetKey) { mutableLongStateOf(positionMs) }
    LaunchedEffect(
        positionMs, sampledAtUptimeMs, isPlaying, durationMs, speed, resetKey, stepMs,
    ) {
        val now = SystemClock.uptimeMillis()
        val anchorUptime = positionAnchorUptimeMs(sampledAtUptimeMs, now)
        shown = interpolatedPositionMs(
            positionMs, anchorUptime, now, isPlaying, durationMs, speed,
        )
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            // delay, not withFrameMillis: a perpetual frame callback keeps
            // the UI perpetually busy (never idle) for the whole track.
            delay(stepMs.coerceAtLeast(1L))
            shown = interpolatedPositionMs(
                positionMs, anchorUptime, SystemClock.uptimeMillis(),
                isPlaying = true, durationMs = durationMs, speed = speed,
            )
        }
    }
    return shown
}

private const val INTERPOLATION_STEP_MS = 50L

/** Lyrics highlight step: ~40fps while lyrics are on screen. */
const val LYRICS_POSITION_STEP_MS = 25L
