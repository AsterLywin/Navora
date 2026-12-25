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
 * Live position for seekbars/time labels, re-anchored on every service
 * tick ([positionMs] change) and advanced locally at ~20fps while
 * playing — smooth enough for a bar, far cheaper than a 60fps frame
 * loop redrawing the waveform canvas. Only the composable reading the
 * returned value recomposes at that rate; keep that scope small.
 * [resetKey] (track id) snaps instead of interpolating across tracks.
 */
@Composable
fun rememberInterpolatedPositionMs(
    positionMs: Long,
    isPlaying: Boolean,
    durationMs: Long,
    speed: Float = 1f,
    resetKey: Any? = null,
): Long {
    var shown by remember(resetKey) { mutableLongStateOf(positionMs) }
    LaunchedEffect(positionMs, isPlaying, durationMs, speed, resetKey) {
        val anchorUptime = SystemClock.uptimeMillis()
        shown = interpolatedPositionMs(
            positionMs, anchorUptime, anchorUptime, isPlaying, durationMs, speed,
        )
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            // delay, not withFrameMillis: a perpetual frame callback keeps
            // the UI perpetually busy (never idle) for the whole track.
            delay(INTERPOLATION_STEP_MS)
            val now = SystemClock.uptimeMillis()
            shown = interpolatedPositionMs(
                positionMs, anchorUptime, now,
                isPlaying = true, durationMs = durationMs, speed = speed,
            )
        }
    }
    return shown
}

private const val INTERPOLATION_STEP_MS = 50L
