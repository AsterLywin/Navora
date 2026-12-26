package io.github.asterlywin.navora.player.api

import io.github.asterlywin.navora.core.settingsschema.ButtonAction
import kotlin.math.abs

/**
 * Pure control logic shared by the service (headset presses, play/pause
 * fade) and the activity (volume-button double-press). Kept free of
 * Android types so the press-count mapping, the double-press window and
 * the fade ramp math are unit-tested on the JVM.
 */

/** The remote command a [ButtonAction] asks for; null = do nothing.
 *  PREVIOUS maps to [ControlCommand.PREVIOUS] here, but executors that
 *  can do better use the previous-track-itself path (see
 *  [PlaybackController.previousTrack]) so a press never just restarts
 *  a track that is already deep in. */
fun ButtonAction.toControlCommand(): ControlCommand? = when (this) {
    ButtonAction.NONE -> null
    ButtonAction.PLAY_PAUSE -> ControlCommand.TOGGLE
    ButtonAction.NEXT -> ControlCommand.NEXT
    ButtonAction.PREVIOUS -> ControlCommand.PREVIOUS
    ButtonAction.SEEK_FORWARD -> ControlCommand.SEEK_FORWARD
    ButtonAction.SEEK_BACK -> ControlCommand.SEEK_BACKWARD
    ButtonAction.STOP -> ControlCommand.STOP
    ButtonAction.FAVORITE -> ControlCommand.TOGGLE_FAVORITE
}

/**
 * Headset single/double/triple press resolution. A press fires at once
 * only when no higher press count has an action configured (so the
 * default single=play/pause still waits out the window for a possible
 * double, while single-only configurations react instantly); otherwise
 * the gesture resolves when the window expires with the count reached.
 */
object HeadsetPressLogic {

    /** Action configured for [pressCount] presses (clamped to 1..3). */
    fun actionForCount(
        pressCount: Int,
        single: ButtonAction,
        double: ButtonAction,
        triple: ButtonAction,
    ): ButtonAction = when (pressCount.coerceIn(1, 3)) {
        1 -> single
        2 -> double
        else -> triple
    }

    /** Highest press count that has a real action; 0 when all are NONE. */
    fun maxConfiguredPress(
        single: ButtonAction,
        double: ButtonAction,
        triple: ButtonAction,
    ): Int = when {
        triple != ButtonAction.NONE -> 3
        double != ButtonAction.NONE -> 2
        single != ButtonAction.NONE -> 1
        else -> 0
    }

    /**
     * True when [pressCount] can fire immediately: either the third
     * press arrived (nothing higher exists) or no higher count is
     * configured, so waiting could only delay the same action.
     */
    fun shouldFireImmediately(
        pressCount: Int,
        single: ButtonAction,
        double: ButtonAction,
        triple: ButtonAction,
    ): Boolean {
        if (pressCount >= 3) return true
        val max = maxConfiguredPress(single, double, triple)
        // All NONE: nothing will ever fire, so resolve at once instead
        // of holding the gesture (the action itself is a no-op).
        return max == 0 || pressCount >= max
    }
}

/**
 * Volume-button double-press detection inside the app. Every press
 * still changes the volume (the activity lets the system handle the
 * key first); this only decides whether the press also completes a
 * double-press of the same direction within [windowMs]. A completed
 * double resets, so a triple press is a double plus a fresh single,
 * never two actions. A press of the other direction starts over.
 */
class VolumeDoublePressDetector(
    private val windowMs: Long = DEFAULT_WINDOW_MS,
) {
    private var lastKey: Int = NO_KEY
    private var lastPressAtMs: Long = 0L

    /**
     * Records a press of [key] (any stable per-direction id, e.g. the
     * Android key code) at [eventTimeMs] (monotonic). Returns true
     * when it completes a double-press.
     */
    fun onPress(key: Int, eventTimeMs: Long): Boolean {
        val delta = eventTimeMs - lastPressAtMs
        val isDouble = key == lastKey && delta in 0..windowMs
        if (isDouble) {
            reset()
        } else {
            lastKey = key
            lastPressAtMs = eventTimeMs
        }
        return isDouble
    }

    /** Forget any pending first press (long-press repeats, focus loss). */
    fun reset() {
        lastKey = NO_KEY
        lastPressAtMs = 0L
    }

    companion object {
        const val DEFAULT_WINDOW_MS = 350L
        private const val NO_KEY = Int.MIN_VALUE
    }
}

/**
 * Play/pause fade ramp math. The fade is one multiplier composed with
 * the crossfade gain (never a replacement for it), and the DSP chain's
 * own gain stage is untouched: player volume = fade x crossfade.
 */
object PlayPauseFade {

    /** Settings bound, mirroring NavoraSettings.playPauseFadeMs. */
    const val MAX_FADE_MS = 3_000

    /**
     * How long a ramp from [fromGain] to [toGain] takes when a full
     * 0..1 (or 1..0) ramp is [fullDurationMs]: proportional to the
     * distance, so reversing a half-finished fade takes half the time
     * instead of restarting the whole duration. 0 = instant.
     */
    fun rampDurationMs(fromGain: Float, toGain: Float, fullDurationMs: Int): Long {
        val full = fullDurationMs.coerceIn(0, MAX_FADE_MS)
        if (full == 0) return 0L
        val distance = abs(
            toGain.coerceIn(0f, 1f) - fromGain.coerceIn(0f, 1f),
        )
        if (distance <= 0f) return 0L
        return (full * distance).toLong().coerceAtLeast(1L)
    }

    /**
     * Gain [elapsedMs] into a ramp of [durationMs] from [fromGain] to
     * [toGain], smoothstep-eased so neither end clicks. Elapsed time
     * outside the ramp clamps to the exact endpoints: a finished
     * fade-in restores exactly 1f, never 0.999f.
     */
    fun gainAt(
        fromGain: Float,
        toGain: Float,
        elapsedMs: Long,
        durationMs: Long,
    ): Float {
        val from = fromGain.coerceIn(0f, 1f)
        val to = toGain.coerceIn(0f, 1f)
        if (durationMs <= 0L) return to
        if (elapsedMs <= 0L) return from
        if (elapsedMs >= durationMs) return to
        val t = elapsedMs.toFloat() / durationMs.toFloat()
        val eased = t * t * (3f - 2f * t)
        return (from + (to - from) * eased).coerceIn(0f, 1f)
    }

    /** Fade and crossfade gains compose multiplicatively. */
    fun composeGain(fadeGain: Float, crossfadeGain: Float): Float =
        (fadeGain.coerceIn(0f, 1f) * crossfadeGain.coerceIn(0f, 1f))
            .coerceIn(0f, 1f)
}
