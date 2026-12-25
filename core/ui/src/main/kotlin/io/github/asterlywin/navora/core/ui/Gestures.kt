package io.github.asterlywin.navora.core.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.settingsschema.GestureSlot
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * W6 gesture classification (pure, unit-tested). Directions are PHYSICAL:
 * "swipe left-to-right" means the finger moves right, and "double tap
 * left" is the physical left third — in RTL layouts they do NOT mirror,
 * matching AIMP's naming (audit §4-6) so assignments mean the same thing
 * in Persian and English.
 */
object GestureClassifier {
    /** Dominant-axis swipe slot once [thresholdPx] is passed, else null. */
    fun swipeSlot(dx: Float, dy: Float, thresholdPx: Float): GestureSlot? {
        if (maxOf(abs(dx), abs(dy)) < thresholdPx) return null
        return if (abs(dx) >= abs(dy)) {
            if (dx > 0) GestureSlot.SWIPE_LEFT_TO_RIGHT
            else GestureSlot.SWIPE_RIGHT_TO_LEFT
        } else {
            if (dy > 0) GestureSlot.SWIPE_TOP_TO_BOTTOM
            else GestureSlot.SWIPE_BOTTOM_TO_TOP
        }
    }

    /** Double-tap zone: outer thirds win; the centre picks the nearest edge. */
    fun doubleTapSlot(x: Float, y: Float, width: Float, height: Float): GestureSlot {
        if (width <= 0f || height <= 0f) return GestureSlot.DOUBLE_TAP_LEFT
        val fx = x / width
        val fy = y / height
        return when {
            fx < 1f / 3f -> GestureSlot.DOUBLE_TAP_LEFT
            fx > 2f / 3f -> GestureSlot.DOUBLE_TAP_RIGHT
            fy < 1f / 3f -> GestureSlot.DOUBLE_TAP_TOP
            fy > 2f / 3f -> GestureSlot.DOUBLE_TAP_BOTTOM
            else -> {
                val distances = listOf(
                    GestureSlot.DOUBLE_TAP_LEFT to fx,
                    GestureSlot.DOUBLE_TAP_RIGHT to 1f - fx,
                    GestureSlot.DOUBLE_TAP_TOP to fy,
                    GestureSlot.DOUBLE_TAP_BOTTOM to 1f - fy,
                )
                distances.minByOrNull { it.second }!!.first
            }
        }
    }

    /** Volume steps from a vertical drag delta; drag up = louder. */
    fun volumeSteps(accumulatedDyPx: Float, stepPx: Float): Int =
        (-accumulatedDyPx / stepPx).toInt()
}

/**
 * Shake detection over raw accelerometer samples (m/s², gravity included).
 * A shake is two acceleration peaks above the sensitivity threshold
 * within [WINDOW_MS], at least [MIN_PEAK_GAP_MS] apart; then a cooldown
 * stops one shake firing twice. Pure logic — the Android sensor feed is
 * a thin adapter in the app module.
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
        val magnitude = sqrt(x * x + y * y + z * z)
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

/**
 * Cover gestures: 4 swipes, 4 double-tap zones, vertical scroll.
 * Conflict rules: nothing is consumed before touch slop, so a parent
 * scroll/seek/selection can still win; a vertical drag is only claimed
 * when the scroll slot is assigned (volume or an action) or a vertical
 * swipe is assigned — otherwise the page keeps scrolling from the cover.
 * Disabled (or every slot NONE) returns the modifier untouched.
 */
@Composable
fun Modifier.coverGestures(
    enabled: Boolean,
    actions: Map<GestureSlot, GestureAction>,
    onAction: (GestureAction) -> Unit,
    onVolumeSteps: (Int) -> Unit,
): Modifier {
    // Same stale-closure trap as the seekbars: pointerInput(actions) only
    // restarts when the assignments change, so read callbacks live.
    val currentOnAction by rememberUpdatedState(onAction)
    val currentOnVolumeSteps by rememberUpdatedState(onVolumeSteps)
    if (!enabled || actions.values.all { it == GestureAction.NONE }) return this
    return pointerInput(actions) {
        val swipeThreshold = 72.dp.toPx()
        val volumeStep = 28.dp.toPx()
        var lastTapTimeMs = 0L
        var lastTapPosition = Offset.Zero
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val downTime = down.uptimeMillis
            var totalDx = 0f
            var totalDy = 0f
            var volumeAccumulated = 0f
            var fired = false
            var claimed = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    // Tap / double-tap.
                    val duration = change.uptimeMillis - downTime
                    val moved = maxOf(abs(totalDx), abs(totalDy))
                    if (!fired && duration < 300 && moved < viewConfiguration.touchSlop * 2) {
                        val sinceLast = change.uptimeMillis - lastTapTimeMs
                        val nearLast = (change.position - lastTapPosition).getDistance() <
                            64.dp.toPx()
                        if (sinceLast in 1..350 && nearLast) {
                            val slot = GestureClassifier.doubleTapSlot(
                                change.position.x, change.position.y,
                                size.width.toFloat(), size.height.toFloat(),
                            )
                            val action = actions[slot] ?: GestureAction.NONE
                            if (action != GestureAction.NONE) {
                                if (action == GestureAction.VOLUME) {
                                    currentOnVolumeSteps(
                                        if (slot == GestureSlot.DOUBLE_TAP_BOTTOM) -1 else 1,
                                    )
                                } else {
                                    currentOnAction(action)
                                }
                                change.consume()
                            }
                            lastTapTimeMs = 0L
                        } else {
                            lastTapTimeMs = change.uptimeMillis
                            lastTapPosition = change.position
                        }
                    }
                    break
                }
                val delta = change.positionChange()
                totalDx += delta.x
                totalDy += delta.y
                val scrollAction = actions[GestureSlot.SCROLL_VERTICALLY]
                    ?: GestureAction.NONE
                val verticalAssigned = scrollAction != GestureAction.NONE ||
                    (actions[GestureSlot.SWIPE_TOP_TO_BOTTOM] ?: GestureAction.NONE) !=
                    GestureAction.NONE ||
                    (actions[GestureSlot.SWIPE_BOTTOM_TO_TOP] ?: GestureAction.NONE) !=
                    GestureAction.NONE
                val horizontalAssigned =
                    (actions[GestureSlot.SWIPE_LEFT_TO_RIGHT] ?: GestureAction.NONE) !=
                        GestureAction.NONE ||
                        (actions[GestureSlot.SWIPE_RIGHT_TO_LEFT] ?: GestureAction.NONE) !=
                        GestureAction.NONE
                if (!claimed && maxOf(abs(totalDx), abs(totalDy)) >
                    viewConfiguration.touchSlop
                ) {
                    claimed = if (abs(totalDx) >= abs(totalDy)) {
                        horizontalAssigned
                    } else {
                        verticalAssigned
                    }
                }
                if (claimed) change.consume()
                if (fired || !claimed) continue
                // Vertical scroll = volume, stepped as the finger moves.
                if (abs(totalDy) > abs(totalDx) && scrollAction == GestureAction.VOLUME) {
                    volumeAccumulated += delta.y
                    val steps = GestureClassifier.volumeSteps(volumeAccumulated, volumeStep)
                    if (steps != 0) {
                        currentOnVolumeSteps(steps)
                        volumeAccumulated += steps * volumeStep
                    }
                    continue
                }
                val slot = GestureClassifier.swipeSlot(totalDx, totalDy, swipeThreshold)
                    ?: continue
                // A vertical drag assigned to scroll (non-volume) fires the
                // scroll action once; otherwise the swipe slot's action.
                val effectiveSlot = if (
                    (slot == GestureSlot.SWIPE_TOP_TO_BOTTOM ||
                        slot == GestureSlot.SWIPE_BOTTOM_TO_TOP) &&
                    scrollAction != GestureAction.NONE &&
                    scrollAction != GestureAction.VOLUME
                ) {
                    GestureSlot.SCROLL_VERTICALLY
                } else {
                    slot
                }
                val action = actions[effectiveSlot] ?: GestureAction.NONE
                if (action != GestureAction.NONE) {
                    if (action == GestureAction.VOLUME) {
                        currentOnVolumeSteps(
                            when (slot) {
                                GestureSlot.SWIPE_BOTTOM_TO_TOP,
                                GestureSlot.SWIPE_LEFT_TO_RIGHT,
                                -> 1
                                else -> -1
                            },
                        )
                    } else {
                        currentOnAction(action)
                    }
                    fired = true
                }
            }
        }
    }
}
