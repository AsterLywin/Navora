package io.github.asterlywin.navora.player.api

import io.github.asterlywin.navora.core.dspmath.CrossfadeRules
import io.github.asterlywin.navora.core.settingsschema.ButtonAction
import io.github.asterlywin.navora.core.settingsschema.StartAction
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

/**
 * How long a headset press gesture may still grow before it resolves.
 * Only-single configurations fire immediately (see
 * [HeadsetPressLogic.shouldFireImmediately]) and never wait; with a
 * double configured the window is shorter than with a triple, so a
 * single press is not held hostage for a gesture that cannot happen.
 */
fun headsetPressWindowMs(
    single: ButtonAction,
    double: ButtonAction,
    triple: ButtonAction,
): Long = when (HeadsetPressLogic.maxConfiguredPress(single, double, triple)) {
    0, 1 -> 0L
    2 -> 320L
    else -> 420L
}

/**
 * Media keys beyond the headset hook (audit item 14). Dedicated
 * Bluetooth/car keys (PLAY, PAUSE, NEXT, PREVIOUS, STOP, FF, REWIND)
 * mean exactly what they say and act at once — PLAY plays and PAUSE
 * pauses, neither toggles. They are honoured unless the user turned
 * every headset press action to NONE, which is read as "headset
 * buttons do nothing" and silences the dedicated keys too.
 *
 * Key codes are the Android KeyEvent values, named here so this stays
 * pure JVM logic; the service passes event.keyCode straight in.
 */
object HeadsetKeyLogic {
    const val KEYCODE_HEADSETHOOK = 79
    const val KEYCODE_MEDIA_PLAY_PAUSE = 85
    const val KEYCODE_MEDIA_STOP = 86
    const val KEYCODE_MEDIA_NEXT = 87
    const val KEYCODE_MEDIA_PREVIOUS = 88
    const val KEYCODE_MEDIA_REWIND = 89
    const val KEYCODE_MEDIA_FAST_FORWARD = 90
    const val KEYCODE_MEDIA_PLAY = 126
    const val KEYCODE_MEDIA_PAUSE = 127

    enum class Decision {
        /** Count it in the single/double/triple press gesture. */
        PRESS_GESTURE,
        /** Long-press of the hook: fire the double-press action once. */
        LONG_PRESS,
        PLAY, PAUSE, NEXT, PREVIOUS, STOP, SEEK_FORWARD, SEEK_BACK,
        /** Consume and do nothing (repeats, key-up, disabled). */
        IGNORE,
        /** Not a media key we own; let the session default handle it. */
        PASS_THROUGH,
    }

    fun decide(
        keyCode: Int,
        actionDown: Boolean,
        repeatCount: Int,
        single: ButtonAction,
        double: ButtonAction,
        triple: ButtonAction,
    ): Decision {
        val hook = keyCode == KEYCODE_HEADSETHOOK ||
            keyCode == KEYCODE_MEDIA_PLAY_PAUSE
        val dedicated = when (keyCode) {
            KEYCODE_MEDIA_PLAY -> Decision.PLAY
            KEYCODE_MEDIA_PAUSE -> Decision.PAUSE
            KEYCODE_MEDIA_NEXT -> Decision.NEXT
            KEYCODE_MEDIA_PREVIOUS -> Decision.PREVIOUS
            KEYCODE_MEDIA_STOP -> Decision.STOP
            KEYCODE_MEDIA_FAST_FORWARD -> Decision.SEEK_FORWARD
            KEYCODE_MEDIA_REWIND -> Decision.SEEK_BACK
            else -> null
        }
        if (!hook && dedicated == null) return Decision.PASS_THROUGH
        // Key-up of a key we own is consumed so the session default
        // cannot toggle a second time on release.
        if (!actionDown) return Decision.IGNORE
        if (hook) {
            return when {
                repeatCount == 0 -> Decision.PRESS_GESTURE
                // First repeat = the press became a long-press. Fire
                // once (the double-press action) instead of handing
                // the event to the system (assistant/redial); later
                // repeats and the release do nothing.
                repeatCount == 1 -> Decision.LONG_PRESS
                else -> Decision.IGNORE
            }
        }
        if (HeadsetPressLogic.maxConfiguredPress(single, double, triple) == 0) {
            return Decision.IGNORE
        }
        // Holding FF/REWIND keeps seeking step by step; holding
        // NEXT/PREVIOUS/PLAY/PAUSE/STOP must not machine-gun.
        val repeatable = dedicated == Decision.SEEK_FORWARD ||
            dedicated == Decision.SEEK_BACK
        return if (repeatCount == 0 || repeatable) dedicated!! else Decision.IGNORE
    }
}

/**
 * Shake-for-next guards (audit item 13). The sensor is only worth
 * registering while music is actually playing from a non-empty queue,
 * and a shake never fires with the proximity sensor covered (pocket /
 * face-down): walking with the phone in a pocket is the classic
 * false-next, and an intentional shake is done with the phone out.
 */
object ShakeGuard {
    fun shouldRegister(
        shakeEnabled: Boolean,
        isPlaying: Boolean,
        queueSize: Int,
    ): Boolean = shakeEnabled && isPlaying && queueSize > 0

    fun shouldFire(
        shakeEnabled: Boolean,
        isPlaying: Boolean,
        queueSize: Int,
        proximityNear: Boolean,
    ): Boolean = shouldRegister(shakeEnabled, isPlaying, queueSize) &&
        !proximityNear

    /**
     * Proximity "near" for binary and ranged sensors alike: anything
     * clearly below the sensor's maximum range counts as covered.
     * A missing/broken reading (negative, NaN, no range) is "far", so
     * a phone without a proximity sensor still shakes.
     */
    fun isProximityNear(valueCm: Float, maximumRangeCm: Float): Boolean {
        if (!valueCm.isFinite() || !maximumRangeCm.isFinite()) return false
        if (maximumRangeCm <= 0f || valueCm < 0f) return false
        return valueCm < maximumRangeCm
    }
}

/**
 * Manual vs automatic crossfade choice (audit item 12). Automatic
 * fades use the DSP length at track end; a manual skip uses its own
 * length only when the user enabled manual crossfade. The short-track
 * rule still applies to both; a manual skip may crossfade into a
 * gapless album continuation because the user explicitly skipped.
 * Returns 0 = cut instantly.
 */
object CrossfadeChoice {
    fun manualFadeMs(
        manualEnabled: Boolean,
        manualMs: Long,
        currentDurationMs: Long,
        nextDurationMs: Long,
    ): Long {
        if (!manualEnabled) return 0L
        return CrossfadeRules.fadeDurationMs(
            requestedMs = manualMs,
            currentDurationMs = currentDurationMs,
            nextDurationMs = nextDurationMs,
            sameAlbumGapless = false,
            userSkipped = true,
        )
    }
}

/**
 * Idle definition for auto-close (audit item 13). Paused/ended is
 * idle. A stream that claims playWhenReady but has made no position
 * progress for the whole idle window is stuck, not playing, and
 * counts as idle too; a stream still progressing (or buffering for
 * less than the window) never does.
 */
object AutoCloseLogic {
    fun isIdle(
        isPlaying: Boolean,
        playWhenReady: Boolean,
        playbackEnded: Boolean,
        msSincePositionProgress: Long,
        idleWindowMs: Long,
    ): Boolean {
        if (isPlaying) return false
        if (!playWhenReady || playbackEnded) return true
        return idleWindowMs > 0 && msSincePositionProgress >= idleWindowMs
    }
}

/** Where natural advance lands when pause-between-tracks holds it. */
object PauseBetweenLogic {
    /**
     * Index to play after the between-track silence, or null when the
     * queue is finished. Repeat-one replays the same track (after the
     * silence, like every other join); repeat-all wraps.
     */
    fun nextIndexAfterEnd(
        currentIndex: Int,
        queueSize: Int,
        repeat: RepeatMode,
    ): Int? {
        if (queueSize <= 0 || currentIndex !in 0 until queueSize) return null
        return when (repeat) {
            RepeatMode.ONE -> currentIndex
            RepeatMode.ALL -> (currentIndex + 1) % queueSize
            RepeatMode.OFF ->
                if (currentIndex < queueSize - 1) currentIndex + 1 else null
        }
    }
}

/** Previous-button behaviour (audit item 12). */
object PreviousLogic {
    /**
     * True = restart the current track. The threshold is exclusive:
     * exactly at it still goes to the previous track. A threshold of
     * 0 restarts whenever any of the track has played.
     */
    fun shouldRestart(positionMs: Long, thresholdSeconds: Int): Boolean =
        positionMs > thresholdSeconds.coerceIn(0, 30) * 1_000L
}

/** What a cold start does with the restored queue (audit item 12). */
object StartActionLogic {
    data class Decision(
        val play: Boolean,
        val restartTrack: Boolean,
        val enableShuffle: Boolean,
    )

    fun decide(action: StartAction): Decision = when (action) {
        StartAction.RESUME -> Decision(play = true, restartTrack = false, enableShuffle = false)
        StartAction.PAUSE -> Decision(play = false, restartTrack = false, enableShuffle = false)
        StartAction.PLAY -> Decision(play = true, restartTrack = true, enableShuffle = false)
        StartAction.SHUFFLE -> Decision(play = true, restartTrack = false, enableShuffle = true)
    }
}

/**
 * Shake detection: two acceleration peaks above the sensitivity
 * threshold inside a short window, then a cooldown so one shake is
 * one skip. Pure (timestamps are parameters) and identical in tuning
 * to the detector the Activity used before shake moved into the
 * service; the service feeds it only while [ShakeGuard] allows.
 */
class ShakeDetector(sensitivity: Int) {
    /** Peak magnitude needed; sensitivity 1 (hard) .. 10 (easy). */
    val threshold: Float = 32f - sensitivity.coerceIn(1, 10) * 1.8f

    private var firstPeakMs: Long = -1L
    private var lastPeakMs: Long = -1L
    private var cooldownUntilMs: Long = 0L

    /** Returns true exactly once per detected shake. */
    fun feed(x: Float, y: Float, z: Float, timeMs: Long): Boolean {
        if (timeMs < cooldownUntilMs) return false
        val magnitude = kotlin.math.sqrt(x * x + y * y + z * z)
        if (magnitude < threshold) return false
        if (lastPeakMs >= 0 && timeMs - lastPeakMs < MIN_PEAK_GAP_MS) return false
        if (firstPeakMs < 0 || timeMs - firstPeakMs > WINDOW_MS) {
            firstPeakMs = timeMs
            lastPeakMs = timeMs
            return false
        }
        // Second peak inside the window: shake.
        firstPeakMs = -1L
        lastPeakMs = -1L
        cooldownUntilMs = timeMs + COOLDOWN_MS
        return true
    }

    companion object {
        const val WINDOW_MS = 700L
        const val MIN_PEAK_GAP_MS = 120L
        const val COOLDOWN_MS = 900L
    }
}
