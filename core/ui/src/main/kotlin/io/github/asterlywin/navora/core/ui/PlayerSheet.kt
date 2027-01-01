package io.github.asterlywin.navora.core.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp

/**
 * Swipe-down-to-close player sheet motion (Aster-approved mock):
 * the sheet follows the finger 1:1, scales to ~0.84 with ~26dp
 * corners and a slight fade at full travel, the cover scales a
 * touch more for depth, and the mini-player rises/fades in over
 * the last part of the travel. Release below the threshold springs
 * back; past it (or a downward fling) the sheet closes with the
 * release velocity feeding the spring — no fixed-duration tween.
 * Pure decision/transform math lives here, unit-tested; the state
 * holder only writes float state read in graphicsLayer
 * lambdas, so dragging never recomposes the player.
 */
object PlayerSheetMotion {
    /** Fraction of sheet height that commits the close on release. */
    const val CLOSE_FRACTION = 0.28f

    /** Downward fling (dp/s) that closes even from a short drag. */
    const val FLING_CLOSE_DP_PER_SEC = 700f

    /** Minimum travel (dp) for a fling to count as a close. */
    const val FLING_MIN_DP = 24f

    /** Velocity projection window for the release decision. */
    const val PROJECTION_SECONDS = 0.12f

    const val SHEET_SCALE_AT_FULL = 0.84f
    const val SHEET_ALPHA_AT_FULL = 0.75f
    const val SHEET_CORNER_DP_AT_FULL = 26f
    const val COVER_SCALE_AT_FULL = 0.92f

    /** Mini-player entrance starts at this sheet progress. */
    const val MINI_START_FRACTION = 0.55f
    const val MINI_RISE_DP = 24f

    const val SPRING_STIFFNESS = 380f

    // Horizontal swipe-to-close (second close mode, Aster-approved
    // mock): 1:1 finger follow from non-cover areas, slight rotate
    // dx/28, scale to 0.94 and fade by the commit threshold.
    const val H_CLOSE_THRESHOLD_DP = 110f
    const val H_FLING_CLOSE_DP_PER_SEC = 700f
    const val H_FLING_MIN_DP = 32f
    const val H_SCALE_AT_THRESHOLD = 0.94f
    const val H_ALPHA_AT_THRESHOLD = 0.65f
    const val H_ROTATE_DIVISOR_DP = 28f

    /** Horizontal release decision: past threshold, or a same-
     *  direction fling; a flick back toward centre never closes. */
    fun shouldCloseHorizontal(
        offsetXPx: Float,
        velocityXPxPerSec: Float,
        density: Float,
    ): Boolean {
        val threshold = H_CLOSE_THRESHOLD_DP * density
        if (kotlin.math.abs(offsetXPx) >= threshold) return true
        val flingMin = H_FLING_MIN_DP * density
        val flingVelocity = H_FLING_CLOSE_DP_PER_SEC * density
        return kotlin.math.abs(offsetXPx) >= flingMin &&
            kotlin.math.abs(velocityXPxPerSec) >= flingVelocity &&
            (offsetXPx > 0f) == (velocityXPxPerSec > 0f)
    }

    /** 0 at rest, 1 at the horizontal commit threshold. */
    fun horizontalFrac(offsetXPx: Float, density: Float): Float =
        if (density <= 0f) {
            0f
        } else {
            (kotlin.math.abs(offsetXPx) /
                (H_CLOSE_THRESHOLD_DP * density)).coerceIn(0f, 1f)
        }

    fun horizontalScale(frac: Float): Float =
        1f - (1f - H_SCALE_AT_THRESHOLD) * frac.coerceIn(0f, 1f)

    fun horizontalAlpha(frac: Float): Float =
        1f - (1f - H_ALPHA_AT_THRESHOLD) * frac.coerceIn(0f, 1f)

    /** Mock rotation: dx(dp)/28 degrees, sign follows the drag. */
    fun horizontalRotationDeg(offsetXPx: Float, density: Float): Float =
        if (density <= 0f) {
            0f
        } else {
            offsetXPx / density / H_ROTATE_DIVISOR_DP
        }

    /**
     * Release decision: close when the projected resting point
     * (offset + velocity projection) passes the threshold, or on a
     * clear downward fling. An upward flick back toward the top
     * never closes, however far the sheet was dragged.
     */
    fun shouldClose(
        offsetPx: Float,
        velocityYPxPerSec: Float,
        heightPx: Float,
        density: Float,
    ): Boolean {
        if (heightPx <= 0f || offsetPx <= 0f) return false
        val flingVelocity = FLING_CLOSE_DP_PER_SEC * density
        val flingMin = FLING_MIN_DP * density
        if (offsetPx >= flingMin && velocityYPxPerSec >= flingVelocity) {
            return true
        }
        if (velocityYPxPerSec <= -flingVelocity) return false
        val projected = offsetPx + velocityYPxPerSec * PROJECTION_SECONDS
        return projected >= heightPx * CLOSE_FRACTION
    }

    fun progress(offsetPx: Float, heightPx: Float): Float =
        if (heightPx <= 0f) 0f else (offsetPx / heightPx).coerceIn(0f, 1f)

    fun sheetScale(progress: Float): Float =
        1f - (1f - SHEET_SCALE_AT_FULL) * progress.coerceIn(0f, 1f)

    fun sheetAlpha(progress: Float): Float =
        1f - (1f - SHEET_ALPHA_AT_FULL) * progress.coerceIn(0f, 1f)

    fun sheetCornerDp(progress: Float): Float =
        SHEET_CORNER_DP_AT_FULL * progress.coerceIn(0f, 1f)

    /**
     * Corner radius quantized to 2dp steps. The unquantized value
     * changed on every drag frame, so the graphicsLayer lambda
     * allocated a new RoundedCornerShape and rebuilt the
     * full-screen clip path per frame (close-drag catch on the
     * Redmi 9); stepped, the clip rebuilds ~13 times per drag.
     */
    fun sheetCornerStepDp(progress: Float): Float =
        (sheetCornerDp(progress) / 2f).toInt() * 2f

    fun coverScale(progress: Float): Float =
        1f - (1f - COVER_SCALE_AT_FULL) * progress.coerceIn(0f, 1f)

    /** 0 = hidden below, 1 = settled mini-player. */
    fun miniProgress(progress: Float): Float =
        ((progress - MINI_START_FRACTION) / (1f - MINI_START_FRACTION))
            .coerceIn(0f, 1f)
}

/**
 * Sheet offset state. [offsetPx] is float state read only from
 * graphicsLayer lambdas (draw phase), never in composition, so a
 * drag/close animation recomposes nothing — the lag-scan rule.
 * [heightPx] is a plain measured value, not snapshot state.
 */
class PlayerSheetState {
    // Plain float state, written synchronously from the pointer
    // event: the previous Animatable + scope.launch { snapTo() }
    // per move queued a coroutine for every touch sample, so the
    // sheet trailed the finger a frame or more behind on the
    // Redmi 9 (horizontal close felt laggy). Reads stay in
    // graphicsLayer lambdas only.
    val offsetPx = mutableFloatStateOf(0f)

    /** Horizontal close-mode offset; same draw-phase-only rule. */
    val offsetXPx = mutableFloatStateOf(0f)

    /** Bumped on every grab/reset so a running settle spring
     *  stops writing the moment the finger takes over again. */
    private var settleGeneration = 0

    /**
     * True while the finger drags or the settle spring runs.
     * Plain var, never snapshot state: background work (neighbor
     * cover preload/decode) polls it to stay out of the drag's
     * way without recomposing anything.
     */
    @Volatile
    var isInteracting: Boolean = false
        private set

    /** Cached corner shape; rebuilt only when the 2dp step changes. */
    private var cachedCornerStepDp: Float = -1f
    private var cachedCornerShape: RoundedCornerShape? = null

    fun cornerShape(progress: Float): RoundedCornerShape {
        val step = PlayerSheetMotion.sheetCornerStepDp(progress)
        val cached = cachedCornerShape
        if (cached != null && step == cachedCornerStepDp) return cached
        return RoundedCornerShape(step.dp).also {
            cachedCornerStepDp = step
            cachedCornerShape = it
        }
    }

    var widthPx: Float = 0f
        private set

    fun onWidthChanged(widthPx: Int) {
        if (widthPx > 0) this.widthPx = widthPx.toFloat()
    }

    var heightPx: Float = 0f
        private set

    fun onHeightChanged(heightPx: Int) {
        if (heightPx > 0) this.heightPx = heightPx.toFloat()
    }

    val progress: Float
        get() = PlayerSheetMotion.progress(offsetPx.value, heightPx)

    /** Finger-follow, synchronous (cancels any running settle). */
    fun dragTo(offsetPx: Float) {
        isInteracting = true
        settleGeneration++
        this.offsetPx.floatValue = offsetPx.coerceAtLeast(0f)
    }

    /**
     * Settle after release. Returns true when the sheet closed.
     * Reduced motion snaps straight to the end state.
     */
    suspend fun settle(
        velocityYPxPerSec: Float,
        density: Float,
        reducedMotion: Boolean,
    ): Boolean {
        val close = PlayerSheetMotion.shouldClose(
            offsetPx = offsetPx.value,
            velocityYPxPerSec = velocityYPxPerSec,
            heightPx = heightPx,
            density = density,
        )
        val target = if (close) heightPx else 0f
        if (reducedMotion || heightPx <= 0f) {
            offsetPx.floatValue = target
        } else {
            val generation = ++settleGeneration
            animate(
                initialValue = offsetPx.floatValue,
                targetValue = target,
                initialVelocity = velocityYPxPerSec,
                animationSpec = spring(
                    dampingRatio = TransportMotion.DAMPING_RATIO,
                    stiffness = PlayerSheetMotion.SPRING_STIFFNESS,
                ),
            ) { value, _ ->
                if (generation == settleGeneration) {
                    offsetPx.floatValue = value
                }
            }
        }
        isInteracting = false
        return close
    }

    /** Programmatic close (back / gesture action) with the same spring. */
    suspend fun animateClose(reducedMotion: Boolean) {
        if (reducedMotion || heightPx <= 0f) {
            offsetPx.floatValue = heightPx
        } else {
            val generation = ++settleGeneration
            animate(
                initialValue = offsetPx.floatValue,
                targetValue = heightPx,
                animationSpec = spring(
                    dampingRatio = TransportMotion.DAMPING_RATIO,
                    stiffness = PlayerSheetMotion.SPRING_STIFFNESS,
                ),
            ) { value, _ ->
                if (generation == settleGeneration) {
                    offsetPx.floatValue = value
                }
            }
        }
    }

    /** Horizontal finger-follow (either direction), synchronous. */
    fun dragToX(offsetXPx: Float) {
        isInteracting = true
        settleGeneration++
        this.offsetXPx.floatValue = offsetXPx
    }

    /** Horizontal settle: close slides out sideways, else springs
     *  back to centre. Returns true when the sheet closed. */
    suspend fun settleHorizontal(
        velocityXPxPerSec: Float,
        density: Float,
        reducedMotion: Boolean,
    ): Boolean {
        val close = PlayerSheetMotion.shouldCloseHorizontal(
            offsetXPx.value, velocityXPxPerSec, density,
        )
        val target = if (close) {
            val sign = if (offsetXPx.value < 0f) -1f else 1f
            sign * maxOf(widthPx, 1f)
        } else {
            0f
        }
        if (reducedMotion) {
            offsetXPx.floatValue = target
        } else {
            val generation = ++settleGeneration
            animate(
                initialValue = offsetXPx.floatValue,
                targetValue = target,
                initialVelocity = velocityXPxPerSec,
                animationSpec = spring(
                    dampingRatio = TransportMotion.DAMPING_RATIO,
                    stiffness = PlayerSheetMotion.SPRING_STIFFNESS,
                ),
            ) { value, _ ->
                if (generation == settleGeneration) {
                    offsetXPx.floatValue = value
                }
            }
        }
        isInteracting = false
        return close
    }

    fun reset() {
        isInteracting = false
        settleGeneration++
        offsetPx.floatValue = 0f
        offsetXPx.floatValue = 0f
    }

    /**
     * Arm the open animation BEFORE the sheet enters composition:
     * the offset starts a full height below rest so the first
     * drawn frame is already off-screen (no one-frame flash of
     * the settled player). Height may be unknown on the very
     * first open; a large sentinel keeps it off-screen and
     * [animateOpen] clamps it to the measured height.
     */
    fun prepareOpen() {
        settleGeneration++
        offsetXPx.floatValue = 0f
        offsetPx.floatValue = if (heightPx > 0f) heightPx else OFFSCREEN_PX
    }

    /** Spring from the prepared off-screen offset up to rest,
     *  same spring family as the close settle. */
    suspend fun animateOpen(reducedMotion: Boolean) {
        if (reducedMotion) {
            offsetPx.floatValue = 0f
            return
        }
        if (heightPx > 0f && offsetPx.floatValue > heightPx) {
            offsetPx.floatValue = heightPx
        }
        val generation = ++settleGeneration
        animate(
            initialValue = offsetPx.floatValue,
            targetValue = 0f,
            animationSpec = spring(
                dampingRatio = TransportMotion.DAMPING_RATIO,
                stiffness = PlayerSheetMotion.SPRING_STIFFNESS,
            ),
        ) { value, _ ->
            if (generation == settleGeneration) {
                offsetPx.floatValue = value
            }
        }
    }

    private companion object {
        const val OFFSCREEN_PX = 100_000f
    }
}

@Composable
fun rememberPlayerSheetState(): PlayerSheetState =
    remember { PlayerSheetState() }

/**
 * Applies the sheet transform: translation, scale, fade and rounded
 * corners, all read inside the graphicsLayer lambda.
 */
fun Modifier.playerSheet(state: PlayerSheetState): Modifier = this
    .onSizeChanged {
        state.onHeightChanged(it.height)
        state.onWidthChanged(it.width)
    }
    .graphicsLayer {
        val progress = state.progress
        translationY = state.offsetPx.value
        translationX = state.offsetXPx.value
        val hFrac = PlayerSheetMotion.horizontalFrac(
            state.offsetXPx.value, density,
        )
        val scale = minOf(
            PlayerSheetMotion.sheetScale(progress),
            PlayerSheetMotion.horizontalScale(hFrac),
        )
        scaleX = scale
        scaleY = scale
        alpha = minOf(
            PlayerSheetMotion.sheetAlpha(progress),
            PlayerSheetMotion.horizontalAlpha(hFrac),
        )
        rotationZ = PlayerSheetMotion.horizontalRotationDeg(
            state.offsetXPx.value, density,
        )
        // Corners exist only in the vertical mode. Enabling clip
        // for the horizontal drag too forced a full-screen clip
        // path (with a 0dp shape) on every frame — pure GPU cost
        // on the Redmi 9 for zero visual effect.
        if (progress > 0f) {
            shape = state.cornerShape(progress)
            clip = true
        } else {
            shape = RectangleShape
            clip = false
        }
    }

/** Cover depth scale, synced with the sheet progress. */
fun Modifier.playerSheetCover(state: PlayerSheetState?): Modifier =
    if (state == null) {
        this
    } else {
        graphicsLayer {
            val scale = PlayerSheetMotion.coverScale(state.progress)
            scaleX = scale
            scaleY = scale
        }
    }

/** Mini-player entrance synced with the sheet exit. */
fun Modifier.playerSheetMini(state: PlayerSheetState): Modifier =
    graphicsLayer {
        val mini = maxOf(
            PlayerSheetMotion.miniProgress(state.progress),
            PlayerSheetMotion.horizontalFrac(state.offsetXPx.value, density),
        )
        alpha = mini
        translationY = (1f - mini) *
            PlayerSheetMotion.MINI_RISE_DP.dp.toPx()
    }
