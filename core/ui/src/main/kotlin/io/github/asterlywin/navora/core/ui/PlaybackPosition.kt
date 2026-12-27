package io.github.asterlywin.navora.core.ui

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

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

/** Whole elapsed seconds: the granularity time labels actually show. */
fun elapsedWholeSeconds(positionMs: Long): Long =
    positionMs.coerceAtLeast(0L) / 1_000L

/**
 * One service position tick, carried as a [State] so the 2x/s ticks
 * never enter composition: a host writes ticks into a holder from a
 * flow collector, and only draw-phase / derivedStateOf readers of the
 * interpolated result ever observe them. [resetKey] (track id) marks
 * a track change inside the sample itself.
 */
data class PlaybackPositionSample(
    val positionMs: Long = 0L,
    val sampledAtUptimeMs: Long = 0L,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0L,
    val speed: Float = 1f,
    val resetKey: Any? = null,
)

/**
 * Monotonic guard for the shown position. Root cause of the karaoke
 * flicker Aster reported (word turns red, reverts, turns red again):
 * between the service's 500ms ticks the UI interpolates ahead from
 * the last sample; the next sample re-anchors to the player's real
 * position, which can be BEHIND the interpolated value (sample
 * latency, player clock drift), so the shown position stepped
 * backwards across a word boundary and un-lit the word until
 * interpolation crossed it again. While playing, a backward
 * correction up to [MAX_BACKWARD_CORRECTION_MS] is held (the shown
 * value freezes briefly, then the candidate catches up); a larger
 * backward jump is a real seek and snaps, as do pause (seek while
 * paused) and a track change ([resetKey]).
 */
class MonotonicPosition {
    private var shownMs: Long? = null
    private var resetKey: Any? = null
    private var hasKey = false

    fun next(candidateMs: Long, isPlaying: Boolean, resetKey: Any?): Long {
        val previous = shownMs
        val result = when {
            previous == null -> candidateMs
            hasKey && resetKey != this.resetKey -> candidateMs
            !isPlaying -> candidateMs
            candidateMs >= previous -> candidateMs
            previous - candidateMs <= MAX_BACKWARD_CORRECTION_MS -> previous
            else -> candidateMs
        }
        shownMs = result
        this.resetKey = resetKey
        hasKey = true
        return result
    }

    companion object {
        /**
         * Poll period is 500ms; interpolation overshoot is bounded by
         * sample latency + drift within one period, so 750ms covers
         * jitter while any deliberate seek back (10s button, scrub)
         * still snaps instantly.
         */
        const val MAX_BACKWARD_CORRECTION_MS: Long = 750L
    }
}

/**
 * Live interpolated position as a [State]: read `.value` ONLY in a
 * Canvas draw block, a graphicsLayer lambda, or inside
 * derivedStateOf (seconds / lyrics gate) — never directly in a
 * parent composition, or that parent recomposes every [stepMs].
 * [sampleState] is observed via snapshotFlow, so neither the 2x/s
 * service ticks nor the local interpolation steps recompose the
 * caller. [stepMsState], when given, is re-read each loop iteration
 * (in the coroutine, not composition) so a caller can slow the loop
 * while nothing position-sensitive is on screen (e.g. the inline
 * lyrics note) without restarting it.
 */
@Composable
fun rememberInterpolatedPositionState(
    sampleState: State<PlaybackPositionSample>,
    stepMs: Long = INTERPOLATION_STEP_MS,
    stepMsState: State<Long>? = null,
): State<Long> {
    val shown = remember { mutableLongStateOf(sampleState.value.positionMs) }
    val monotonic = remember { MonotonicPosition() }
    LaunchedEffect(sampleState, stepMs) {
        snapshotFlow { sampleState.value }.collectLatest { sample ->
            val now = SystemClock.uptimeMillis()
            val anchorUptime = positionAnchorUptimeMs(
                sample.sampledAtUptimeMs, now,
            )
            shown.longValue = monotonic.next(
                interpolatedPositionMs(
                    sample.positionMs, anchorUptime, now,
                    sample.isPlaying, sample.durationMs, sample.speed,
                ),
                sample.isPlaying,
                sample.resetKey,
            )
            if (!sample.isPlaying) return@collectLatest
            while (true) {
                // delay, not withFrameMillis: a perpetual frame callback
                // keeps the UI perpetually busy (never idle) for the
                // whole track.
                delay(
                    (stepMsState?.value ?: stepMs).coerceAtLeast(1L),
                )
                shown.longValue = monotonic.next(
                    interpolatedPositionMs(
                        sample.positionMs, anchorUptime,
                        SystemClock.uptimeMillis(),
                        isPlaying = true, durationMs = sample.durationMs,
                        speed = sample.speed,
                    ),
                    isPlaying = true,
                    resetKey = sample.resetKey,
                )
            }
        }
    }
    return shown
}

/**
 * Value-taking variant of [rememberInterpolatedPositionState] for
 * callers whose inputs already change only at tick rate. The sample
 * is carried through rememberUpdatedState-style state so the
 * interpolation loop still never recomposes this caller; the
 * RETURNED Long, however, is read by the caller in composition, so
 * prefer the State variant wherever the position feeds a draw phase
 * or a derived gate. [stepMs] bounds the step: 50ms for bars, 25ms
 * for the lyrics highlight. [resetKey] (track id) snaps instead of
 * interpolating across tracks.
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
    val sampleState = androidx.compose.runtime.rememberUpdatedState(
        PlaybackPositionSample(
            positionMs = positionMs,
            sampledAtUptimeMs = sampledAtUptimeMs,
            isPlaying = isPlaying,
            durationMs = durationMs,
            speed = speed,
            resetKey = resetKey,
        ),
    )
    return rememberInterpolatedPositionState(sampleState, stepMs).value
}

private const val INTERPOLATION_STEP_MS = 50L

/** Lyrics highlight step: ~40fps while lyrics are on screen. */
const val LYRICS_POSITION_STEP_MS = 25L
