package io.github.asterlywin.navora.core.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.settingsschema.GestureSlot
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gesture classification (pure, unit-tested). Directions are PHYSICAL:
 * "swipe left-to-right" means the finger moves right, and "double tap
 * left" is the physical left third — in RTL layouts they do NOT mirror,
 * matching the reference player's naming (audit §4-6) so assignments mean the same thing
 * in Persian and English.
 *
 * Batch-3 tuning vs the reference player's GestureDetector: a swipe fires at ~48dp of
 * travel, or earlier as a fling — a fast short flick (>=24dp at
 * >=400dp/s in the travel direction) counts even if it never reaches
 * 48dp. Double-tap window is 400ms. Vertical scroll steps every 18dp so
 * volume/tempo feel continuous instead of discrete jumps.
 */
object GestureClassifier {
    const val SWIPE_THRESHOLD_DP = 48f
    const val FLING_MIN_DISTANCE_DP = 24f
    const val FLING_VELOCITY_DP_PER_SEC = 400f
    const val DOUBLE_TAP_WINDOW_MS = 400L
    const val DOUBLE_TAP_MAX_DISTANCE_DP = 64f
    const val TAP_MAX_DURATION_MS = 350L
    const val SCROLL_STEP_DP = 18f

    /** Dominant-axis swipe slot once [thresholdPx] is passed, else null. */
    fun swipeSlot(dx: Float, dy: Float, thresholdPx: Float): GestureSlot? {
        if (maxOf(abs(dx), abs(dy)) < thresholdPx) return null
        return dominantSlot(dx, dy)
    }

    /**
     * Swipe slot for a finished drag: either the travel passed
     * [thresholdPx], or it was a fling — at least [flingMinPx] of travel
     * whose release velocity along the dominant axis reached
     * [flingVelocityPxPerSec] in the same direction as the travel (a
     * flick back toward the start is not a swipe).
     */
    fun swipeOrFlingSlot(
        dx: Float,
        dy: Float,
        velocityXPxPerSec: Float,
        velocityYPxPerSec: Float,
        thresholdPx: Float,
        flingMinPx: Float,
        flingVelocityPxPerSec: Float,
    ): GestureSlot? {
        swipeSlot(dx, dy, thresholdPx)?.let { return it }
        val horizontal = abs(dx) >= abs(dy)
        val travel = if (horizontal) dx else dy
        val velocity = if (horizontal) velocityXPxPerSec else velocityYPxPerSec
        if (abs(travel) < flingMinPx) return null
        if (abs(velocity) < flingVelocityPxPerSec) return null
        if ((travel > 0f) != (velocity > 0f)) return null
        return dominantSlot(dx, dy)
    }

    private fun dominantSlot(dx: Float, dy: Float): GestureSlot =
        if (abs(dx) >= abs(dy)) {
            if (dx > 0) GestureSlot.SWIPE_LEFT_TO_RIGHT
            else GestureSlot.SWIPE_RIGHT_TO_LEFT
        } else {
            if (dy > 0) GestureSlot.SWIPE_TOP_TO_BOTTOM
            else GestureSlot.SWIPE_BOTTOM_TO_TOP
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

    /** Scroll steps from a vertical drag delta; drag up = more (louder/faster). */
    fun scrollSteps(accumulatedDyPx: Float, stepPx: Float): Int =
        (-accumulatedDyPx / stepPx).toInt()

    /** Volume steps from a vertical drag delta; drag up = louder. */
    fun volumeSteps(accumulatedDyPx: Float, stepPx: Float): Int =
        scrollSteps(accumulatedDyPx, stepPx)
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
 * Cover / mini-player gestures: 4 swipes (+fling), 4 double-tap zones,
 * vertical scroll (volume/tempo stepped with haptic ticks), tap and
 * long-press.
 *
 * Conflict rules: nothing is consumed before touch slop, so a parent
 * scroll/seek/selection can still win; a drag is only claimed on an axis
 * that has an assigned slot. A single tap is delayed by the double-tap
 * window only when a double-tap slot is assigned AND the tap itself does
 * something (assigned TAP action or [onTap], e.g. the mini-player opening
 * now-playing) — otherwise taps fire immediately and double-taps still
 * land. An unassigned TAP falls back to [onTap]; an assigned TAP wins
 * over it. Disabled gestures still honour [onTap] (the mini-player must
 * open even with gestures off) but nothing else.
 */
/**
 * Interactive horizontal drag (now-playing carousel): while the drag
 * direction's swipe slot holds its track-change action, the cover
 * follows the finger instead of firing the swipe at threshold.
 * [canDrag] receives true for a leftward drag (next), false for
 * rightward (previous); a reassigned slot returns false and the
 * gesture behaves exactly as before.
 */
class CarouselDragCallbacks(
    val canDrag: (next: Boolean) -> Boolean,
    val onDrag: (dxPx: Float) -> Unit,
    val onRelease: (dxPx: Float, velocityXPxPerSec: Float) -> Unit,
)

/**
 * Interactive swipe-down-to-close (player sheet): while the
 * swipe-down slot holds CLOSE_PLAYER, a downward vertical drag
 * drives the sheet instead of firing the action at threshold.
 * [onStart] captures the sheet offset so a grab mid-animation
 * continues from where the sheet is; [onDrag] receives total
 * downward travel; [onRelease] decides close vs spring-back.
 */
class CloseDragCallbacks(
    val onStart: () -> Unit,
    val onDrag: (dyPx: Float) -> Unit,
    val onRelease: (dyPx: Float, velocityYPxPerSec: Float) -> Unit,
)

/**
 * Horizontal swipe-to-close (second close mode): a left/right drag
 * starting on NON-COVER player areas drives the sheet sideways
 * 1:1; release past ~110dp (or a fling) closes, below it springs
 * back. On the cover, horizontal drags belong to the carousel, so
 * this never attaches there.
 */
class HorizontalCloseDragCallbacks(
    val onStart: () -> Unit,
    val onDrag: (dxPx: Float) -> Unit,
    val onRelease: (dxPx: Float, velocityXPxPerSec: Float) -> Unit,
)

@Composable
fun Modifier.coverGestures(
    enabled: Boolean,
    actions: Map<GestureSlot, GestureAction>,
    onAction: (GestureAction) -> Unit,
    onVolumeSteps: (Int) -> Unit,
    onTempoSteps: (Int) -> Unit = {},
    onTap: (() -> Unit)? = null,
    carouselDrag: CarouselDragCallbacks? = null,
    closeDrag: CloseDragCallbacks? = null,
    /**
     * Now-playing cover rule (Aster): a vertical drag that STARTS on
     * the cover is volume in BOTH directions (up louder, down
     * quieter) and must never become the swipe-down-to-close sheet
     * drag; closing by drag belongs to non-cover chrome only. When
     * true and the scroll slot holds VOLUME/TEMPO, vertical drags
     * are owned by the scroll action: no close drag, no swipe-down
     * suppression of volume-down, no vertical swipe/fling dispatch.
     * Horizontal carousel drags are unaffected (axis-locked).
     */
    verticalScrollOwnsDrag: Boolean = false,
): Modifier {
    // Same stale-closure trap as the seekbars: pointerInput(actions) only
    // restarts when the assignments change, so read callbacks live.
    val currentOnAction by rememberUpdatedState(onAction)
    val currentOnVolumeSteps by rememberUpdatedState(onVolumeSteps)
    val currentOnTempoSteps by rememberUpdatedState(onTempoSteps)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentCarouselDrag by rememberUpdatedState(carouselDrag)
    val currentCloseDrag by rememberUpdatedState(closeDrag)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val effective = if (enabled) actions else emptyMap()
    if (effective.values.all { it == GestureAction.NONE } && onTap == null) {
        return this
    }
    return pointerInput(effective) {
        val swipeThreshold = GestureClassifier.SWIPE_THRESHOLD_DP.dp.toPx()
        val flingMin = GestureClassifier.FLING_MIN_DISTANCE_DP.dp.toPx()
        val flingVelocity =
            GestureClassifier.FLING_VELOCITY_DP_PER_SEC.dp.toPx()
        val scrollStep = GestureClassifier.SCROLL_STEP_DP.dp.toPx()
        val doubleTapMaxDistance =
            GestureClassifier.DOUBLE_TAP_MAX_DISTANCE_DP.dp.toPx()

        fun assigned(slot: GestureSlot): GestureAction =
            effective[slot] ?: GestureAction.NONE

        fun dispatch(action: GestureAction, stepSign: Int = 1) {
            when (action) {
                GestureAction.NONE -> Unit
                GestureAction.VOLUME -> currentOnVolumeSteps(stepSign)
                GestureAction.TEMPO -> currentOnTempoSteps(stepSign)
                else -> currentOnAction(action)
            }
        }

        var lastTapTimeMs = 0L
        var lastTapPosition = Offset.Zero
        var pendingTap: Job? = null

        fun fireTap() {
            val tapAction = assigned(GestureSlot.TAP)
            if (tapAction != GestureAction.NONE) {
                dispatch(tapAction)
            } else {
                currentOnTap?.invoke()
            }
        }

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            // A child control (mini-player transport buttons) already
            // claimed this press: the bar gesture must not also fire.
            if (down.isConsumed) return@awaitEachGesture
            val downTime = down.uptimeMillis
            val velocityTracker = VelocityTracker()
            velocityTracker.addPosition(downTime, down.position)
            var totalDx = 0f
            var totalDy = 0f
            var scrollAccumulated = 0f
            var scrollStepped = false
            var fired = false
            var claimed = false
            var lastEventTimeMs = downTime
            var longPressFired = false
            var longPressDead = false
            var carouselDragging = false
            var verticalLocked = false
            var horizontalLocked = false
            var closeDragging = false
            var closeDragStartDy = 0f
            val scrollAction = assigned(GestureSlot.SCROLL_VERTICALLY)
            val longPressAction = assigned(GestureSlot.LONG_PRESS)
            val verticalAssigned = scrollAction != GestureAction.NONE ||
                assigned(GestureSlot.SWIPE_TOP_TO_BOTTOM) != GestureAction.NONE ||
                assigned(GestureSlot.SWIPE_BOTTOM_TO_TOP) != GestureAction.NONE
            val horizontalAssigned =
                assigned(GestureSlot.SWIPE_LEFT_TO_RIGHT) != GestureAction.NONE ||
                    assigned(GestureSlot.SWIPE_RIGHT_TO_LEFT) != GestureAction.NONE

            while (true) {
                // Wait for the next event, but wake at the long-press
                // deadline so a held finger fires without moving.
                val longPressDeadline = downTime +
                    viewConfiguration.longPressTimeoutMillis
                val event = if (
                    longPressAction != GestureAction.NONE &&
                    !longPressFired && !longPressDead && !fired && !claimed
                ) {
                    val remaining = longPressDeadline - lastEventTimeMs
                    if (remaining <= 0L) {
                        null
                    } else {
                        withTimeoutOrNull(remaining) {
                            awaitPointerEvent(PointerEventPass.Main)
                        }
                    }
                } else {
                    awaitPointerEvent(PointerEventPass.Main)
                }
                if (event == null) {
                    // Long-press deadline hit with the finger still down
                    // and (nearly) still: fire once, swallow the rest.
                    if (maxOf(abs(totalDx), abs(totalDy)) <=
                        viewConfiguration.touchSlop * 2
                    ) {
                        longPressFired = true
                        pendingTap?.cancel()
                        pendingTap = null
                        lastTapTimeMs = 0L
                        haptics.performHapticFeedback(
                            HapticFeedbackType.LongPress,
                        )
                        dispatch(longPressAction)
                    } else {
                        // Moved too far: never a long press now, and
                        // re-arming a spent deadline would spin.
                        longPressDead = true
                    }
                    continue
                }
                val change = event.changes.firstOrNull { it.id == down.id }
                    ?: break
                lastEventTimeMs = change.uptimeMillis
                velocityTracker.addPosition(
                    change.uptimeMillis, change.position,
                )
                if (!change.pressed) {
                    if (closeDragging) {
                        val velocity = velocityTracker.calculateVelocity()
                        currentCloseDrag?.onRelease(
                            totalDy - closeDragStartDy, velocity.y,
                        )
                        closeDragging = false
                        change.consume()
                    } else if (carouselDragging) {
                        val velocity = velocityTracker.calculateVelocity()
                        currentCarouselDrag?.onRelease(totalDx, velocity.x)
                        carouselDragging = false
                        change.consume()
                    } else if (!fired && !longPressFired) {
                        // Fling: a fast short flick that never reached
                        // the swipe threshold still counts on release.
                        val velocity = velocityTracker.calculateVelocity()
                        val slot = GestureClassifier.swipeOrFlingSlot(
                            totalDx, totalDy, velocity.x, velocity.y,
                            swipeThreshold, flingMin, flingVelocity,
                        )
                        val flingAction = slot?.let { flingSlot ->
                            if (verticalScrollOwnsDrag &&
                                (scrollAction == GestureAction.VOLUME ||
                                    scrollAction == GestureAction.TEMPO) &&
                                (flingSlot ==
                                    GestureSlot.SWIPE_TOP_TO_BOTTOM ||
                                    flingSlot ==
                                    GestureSlot.SWIPE_BOTTOM_TO_TOP)
                            ) {
                                // Cover vertical flick = volume step,
                                // never a swipe action (close player).
                                GestureAction.NONE
                            } else {
                                val effectiveSlot = effectiveSwipeSlot(
                                    flingSlot, scrollAction,
                                )
                                assigned(effectiveSlot)
                            }
                        } ?: GestureAction.NONE
                        val duration = change.uptimeMillis - downTime
                        val moved = maxOf(abs(totalDx), abs(totalDy))
                        if (slot != null && flingAction != GestureAction.NONE &&
                            !scrollStepped &&
                            moved > viewConfiguration.touchSlop
                        ) {
                            pendingTap?.cancel()
                            pendingTap = null
                            lastTapTimeMs = 0L
                            dispatch(
                                flingAction,
                                stepSignFor(slot),
                            )
                            change.consume()
                        } else if (
                            duration < GestureClassifier.TAP_MAX_DURATION_MS &&
                            moved < viewConfiguration.touchSlop * 2
                        ) {
                            // Tap / double-tap.
                            val sinceLast =
                                change.uptimeMillis - lastTapTimeMs
                            val nearLast = (change.position - lastTapPosition)
                                .getDistance() < doubleTapMaxDistance
                            if (sinceLast in 1..GestureClassifier
                                    .DOUBLE_TAP_WINDOW_MS && nearLast
                            ) {
                                pendingTap?.cancel()
                                pendingTap = null
                                val zone = GestureClassifier.doubleTapSlot(
                                    change.position.x, change.position.y,
                                    size.width.toFloat(),
                                    size.height.toFloat(),
                                )
                                val zoneAction = assigned(zone)
                                if (zoneAction != GestureAction.NONE) {
                                    dispatch(
                                        zoneAction,
                                        if (zone ==
                                            GestureSlot.DOUBLE_TAP_BOTTOM ||
                                            zone ==
                                            GestureSlot.DOUBLE_TAP_LEFT
                                        ) {
                                            -1
                                        } else {
                                            1
                                        },
                                    )
                                    change.consume()
                                } else {
                                    // No double-tap action here: the pair
                                    // is just a tap.
                                    fireTap()
                                }
                                lastTapTimeMs = 0L
                            } else {
                                lastTapTimeMs = change.uptimeMillis
                                lastTapPosition = change.position
                                val anyDoubleTap = listOf(
                                    GestureSlot.DOUBLE_TAP_LEFT,
                                    GestureSlot.DOUBLE_TAP_RIGHT,
                                    GestureSlot.DOUBLE_TAP_TOP,
                                    GestureSlot.DOUBLE_TAP_BOTTOM,
                                ).any { assigned(it) != GestureAction.NONE }
                                val tapDoesSomething =
                                    assigned(GestureSlot.TAP) !=
                                        GestureAction.NONE ||
                                        currentOnTap != null
                                if (anyDoubleTap && tapDoesSomething) {
                                    // Hold the tap for the double-tap
                                    // window; a second tap cancels it.
                                    pendingTap?.cancel()
                                    pendingTap = scope.launch {
                                        delay(
                                            GestureClassifier
                                                .DOUBLE_TAP_WINDOW_MS,
                                        )
                                        lastTapTimeMs = 0L
                                        fireTap()
                                    }
                                } else if (tapDoesSomething) {
                                    fireTap()
                                }
                            }
                        }
                    }
                    break
                }
                val delta = change.positionChange()
                totalDx += delta.x
                totalDy += delta.y
                if (!claimed && maxOf(abs(totalDx), abs(totalDy)) >
                    viewConfiguration.touchSlop
                ) {
                    claimed = if (abs(totalDx) >= abs(totalDy)) {
                        horizontalAssigned
                    } else {
                        verticalAssigned
                    }
                    if (claimed) {
                        // Axis lock: the dominant axis at claim time
                        // owns the whole gesture, so a volume drag
                        // cannot turn into a carousel drag (or the
                        // reverse) mid-finger.
                        horizontalLocked = abs(totalDx) >= abs(totalDy)
                        verticalLocked = !horizontalLocked
                    }
                    if (claimed) {
                        // A drag is not the second half of a double tap.
                        pendingTap?.cancel()
                        pendingTap = null
                        lastTapTimeMs = 0L
                    }
                }
                if (claimed) change.consume()
                if (fired || longPressFired || !claimed) continue
                // Close drag: vertical-dominant downward while the
                // swipe-down slot holds CLOSE_PLAYER. Axis locks
                // vertical once started, so carousel (horizontal)
                // and volume (upward scroll) cannot steal it; an
                // upward drag never starts it, keeping volume-up.
                val close = currentCloseDrag
                if (!verticalScrollOwnsDrag && close != null &&
                    assigned(GestureSlot.SWIPE_TOP_TO_BOTTOM) ==
                    GestureAction.CLOSE_PLAYER &&
                    (closeDragging ||
                        (totalDy > 0f && abs(totalDy) > abs(totalDx)))
                ) {
                    if (!closeDragging) {
                        closeDragging = true
                        // Travel before the axis claimed is slop, not
                        // sheet movement: report from here so the
                        // sheet starts at the finger, no jump.
                        closeDragStartDy = totalDy
                        close.onStart()
                    }
                    close.onDrag(totalDy - closeDragStartDy)
                    continue
                }
                // Carousel drag: horizontal-dominant and the slot for
                // this direction still holds its track action. Once
                // dragging, the axis is locked horizontal (vertical
                // volume/close cannot steal it).
                val carousel = currentCarouselDrag
                if (!verticalLocked && carousel != null &&
                    (carouselDragging ||
                        (abs(totalDx) >= abs(totalDy) &&
                            carousel.canDrag(totalDx < 0f)))
                ) {
                    carouselDragging = true
                    carousel.onDrag(totalDx)
                    continue
                }
                // Vertical scroll = volume/tempo, stepped continuously
                // as the finger moves, one haptic tick per step batch.
                if (!horizontalLocked &&
                    (verticalLocked || abs(totalDy) > abs(totalDx)) &&
                    (scrollAction == GestureAction.VOLUME ||
                        scrollAction == GestureAction.TEMPO) &&
                    // A downward drag with an assigned swipe-down slot
                    // (close player) must reach the swipe, not spend
                    // itself on volume-down steps first — unless the
                    // cover rule gives vertical drags to volume.
                    (verticalScrollOwnsDrag ||
                        !(totalDy > 0f &&
                            assigned(GestureSlot.SWIPE_TOP_TO_BOTTOM) !=
                            GestureAction.NONE))
                ) {
                    scrollAccumulated += delta.y
                    val steps = GestureClassifier.scrollSteps(
                        scrollAccumulated, scrollStep,
                    )
                    if (steps != 0) {
                        if (scrollAction == GestureAction.VOLUME) {
                            currentOnVolumeSteps(steps)
                        } else {
                            currentOnTempoSteps(steps)
                        }
                        scrollStepped = true
                        haptics.performHapticFeedback(
                            HapticFeedbackType.TextHandleMove,
                        )
                        scrollAccumulated += steps * scrollStep
                    }
                    continue
                }
                val slot = GestureClassifier.swipeSlot(
                    totalDx, totalDy, swipeThreshold,
                ) ?: continue
                val action = assigned(effectiveSwipeSlot(slot, scrollAction))
                // Cover rule holds even if the scroll slot was
                // reassigned away from VOLUME: swipe-down-to-close
                // never fires from a drag that started on the cover.
                if (verticalScrollOwnsDrag &&
                    slot == GestureSlot.SWIPE_TOP_TO_BOTTOM &&
                    action == GestureAction.CLOSE_PLAYER
                ) {
                    continue
                }
                if (action != GestureAction.NONE) {
                    dispatch(action, stepSignFor(slot))
                    fired = true
                }
            }
        }
    }
}

/** A vertical drag assigned to a non-stepped scroll action fires the
 *  scroll action once; otherwise the swipe slot's own action. */
private fun effectiveSwipeSlot(
    slot: GestureSlot,
    scrollAction: GestureAction,
): GestureSlot =
    if ((slot == GestureSlot.SWIPE_TOP_TO_BOTTOM ||
            slot == GestureSlot.SWIPE_BOTTOM_TO_TOP) &&
        scrollAction != GestureAction.NONE &&
        scrollAction != GestureAction.VOLUME &&
        scrollAction != GestureAction.TEMPO
    ) {
        GestureSlot.SCROLL_VERTICALLY
    } else {
        slot
    }

/** Step direction when VOLUME/TEMPO sits on a swipe slot: right/up = more. */
private fun stepSignFor(slot: GestureSlot): Int = when (slot) {
    GestureSlot.SWIPE_BOTTOM_TO_TOP,
    GestureSlot.SWIPE_LEFT_TO_RIGHT,
    -> 1
    else -> -1
}

/**
 * Transport hold-to-seek (the reference player audit: long-press next/previous repeats
 * the seek step every 333ms while held). The step accelerates the longer
 * the button is held — x1, then +1x every three ticks, capped at x8 —
 * so a short hold nudges and a long hold crosses the track.
 */
object TransportSeek {
    const val REPEAT_MS = 333L
    const val MAX_MULTIPLIER = 8

    fun multiplierForTick(tick: Int): Int =
        (1 + tick.coerceAtLeast(0) / 3).coerceAtMost(MAX_MULTIPLIER)

    fun stepMs(baseStepMs: Long, tick: Int): Long =
        baseStepMs.coerceAtLeast(0L) * multiplierForTick(tick)
}

/**
 * Press handling for a transport button: a quick press is a click; holding
 * past the long-press timeout starts the hold (repeat seek) and releasing
 * ends it. [combinedClickable] cannot report the release, which the
 * repeat loop needs to stop, so this is a small dedicated detector.
 * Accessibility keeps a plain click action.
 */
@Composable
fun Modifier.transportHold(
    contentDescription: String,
    onClick: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldEnd: () -> Unit,
): Modifier {
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnHoldStart by rememberUpdatedState(onHoldStart)
    val currentOnHoldEnd by rememberUpdatedState(onHoldEnd)
    val haptics = LocalHapticFeedback.current
    return this
        .semantics {
            this.contentDescription = contentDescription
            onClick(label = contentDescription) {
                currentOnClick()
                true
            }
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val deadline = down.uptimeMillis +
                    viewConfiguration.longPressTimeoutMillis
                var lastEventMs = down.uptimeMillis
                var holding = false
                while (true) {
                    val event = if (holding) {
                        awaitPointerEvent(PointerEventPass.Main)
                    } else {
                        val remaining = deadline - lastEventMs
                        if (remaining <= 0L) {
                            null
                        } else {
                            withTimeoutOrNull(remaining) {
                                awaitPointerEvent(PointerEventPass.Main)
                            }
                        }
                    }
                    if (event == null) {
                        holding = true
                        haptics.performHapticFeedback(
                            HapticFeedbackType.LongPress,
                        )
                        currentOnHoldStart()
                        continue
                    }
                    val change = event.changes
                        .firstOrNull { it.id == down.id } ?: break
                    lastEventMs = change.uptimeMillis
                    if (!change.pressed) {
                        change.consume()
                        if (holding) {
                            holding = false
                            currentOnHoldEnd()
                        } else {
                            currentOnClick()
                        }
                        break
                    }
                }
                if (holding) {
                    // Gesture cancelled (parent took it / window lost):
                    // the repeat must not outlive the finger.
                    currentOnHoldEnd()
                }
            }
        }
}

/**
 * Sheet close drags for NON-COVER player areas, both modes:
 * downward (sheet animation) and, when [horizontalCloseDrag] is
 * given, left/right (sideways sheet). Axis locks on the dominant
 * direction past touch slop. Attached at the player root, it only
 * sees drags no child claimed: the cover consumes its vertical
 * (volume) and horizontal (carousel) drags first, seek/transport/
 * lyrics consume theirs, so arbitration is by consumption and a
 * drag starting on the cover can never close the player.
 */
@Composable
fun Modifier.dragDownToClose(
    enabled: Boolean = true,
    thresholdDp: Float = 72f,
    closeDrag: CloseDragCallbacks? = null,
    horizontalCloseDrag: HorizontalCloseDragCallbacks? = null,
    /**
     * Down positions (local coords) that must never start a close
     * drag — the cover bounds. Consumption alone proved racy for
     * horizontal drags (root detector locked axis before the cover
     * carousel claimed), so exclusion is by start position: a drag
     * starting on the cover belongs to the cover, full stop.
     */
    excludeDown: ((Offset) -> Boolean)? = null,
    onClose: () -> Unit,
): Modifier {
    val currentOnClose by rememberUpdatedState(onClose)
    val currentCloseDrag by rememberUpdatedState(closeDrag)
    val currentHorizontalCloseDrag by
        rememberUpdatedState(horizontalCloseDrag)
    val currentExcludeDown by rememberUpdatedState(excludeDown)
    if (!enabled) return this
    return pointerInput(Unit) {
        val threshold = thresholdDp.dp.toPx()
        val flingMin = GestureClassifier.FLING_MIN_DISTANCE_DP.dp.toPx()
        val flingVelocity =
            GestureClassifier.FLING_VELOCITY_DP_PER_SEC.dp.toPx()
        // Close drags claim at 10dp, not the full touch slop: the
        // sheet only starts moving after the claim, so slop travel
        // is dead travel the finger feels as the sheet catching /
        // trailing behind it (Aster phone verdict, both modes).
        // Axis dominance + child consumption still arbitrate.
        val closeSlop = minOf(
            viewConfiguration.touchSlop, 10.dp.toPx(),
        )
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.isConsumed) return@awaitEachGesture
            if (currentExcludeDown?.invoke(down.position) == true) {
                return@awaitEachGesture
            }
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            var totalDx = 0f
            var totalDy = 0f
            var fired = false
            var sheetDragging = false
            var sheetDragStartDy = 0f
            var horizontalDragging = false
            var horizontalDragStartDx = 0f
            var axisLocked = 0 // 0 none, 1 vertical, 2 horizontal
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == down.id }
                    ?: break
                tracker.addPosition(change.uptimeMillis, change.position)
                if (!change.pressed) {
                    if (horizontalDragging) {
                        currentHorizontalCloseDrag?.onRelease(
                            totalDx - horizontalDragStartDx,
                            tracker.calculateVelocity().x,
                        )
                    } else if (sheetDragging) {
                        // Sheet followed the finger; release decides
                        // close vs spring-back in the host.
                        currentCloseDrag?.onRelease(
                            totalDy - sheetDragStartDy,
                            tracker.calculateVelocity().y,
                        )
                    } else if (!fired && totalDy > flingMin &&
                        totalDy > abs(totalDx) &&
                        tracker.calculateVelocity().y >= flingVelocity
                    ) {
                        currentOnClose()
                    }
                    break
                }
                // A child claimed this drag (cover volume/carousel,
                // seek, lyrics scroll): never steal it for closing.
                if (change.isConsumed && !sheetDragging &&
                    !horizontalDragging
                ) {
                    break
                }
                val delta = change.positionChange()
                totalDx += delta.x
                totalDy += delta.y
                if (axisLocked == 0 &&
                    maxOf(abs(totalDx), abs(totalDy)) >
                    closeSlop
                ) {
                    axisLocked = if (abs(totalDy) > abs(totalDx)) 1 else 2
                }
                val horizontal = currentHorizontalCloseDrag
                if (horizontal != null && axisLocked == 2) {
                    if (!horizontalDragging) {
                        horizontalDragging = true
                        horizontalDragStartDx = totalDx
                        horizontal.onStart()
                    }
                    change.consume()
                    horizontal.onDrag(totalDx - horizontalDragStartDx)
                    continue
                }
                val close = currentCloseDrag
                if (close != null && axisLocked == 1 && totalDy > 0f &&
                    abs(totalDy) > abs(totalDx) &&
                    totalDy > closeSlop
                ) {
                    if (!sheetDragging) {
                        sheetDragging = true
                        sheetDragStartDy = totalDy
                        close.onStart()
                    }
                    change.consume()
                    close.onDrag(totalDy - sheetDragStartDy)
                } else if (!fired && totalDy >= threshold &&
                    totalDy > abs(totalDx)
                ) {
                    fired = true
                    change.consume()
                    currentOnClose()
                } else if (totalDy > closeSlop &&
                    totalDy > abs(totalDx)
                ) {
                    change.consume()
                }
            }
        }
    }
}
