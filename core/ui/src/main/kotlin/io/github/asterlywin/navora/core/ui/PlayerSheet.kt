package io.github.asterlywin.navora.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
 * holder only animates an [Animatable] read in graphicsLayer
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

    fun coverScale(progress: Float): Float =
        1f - (1f - COVER_SCALE_AT_FULL) * progress.coerceIn(0f, 1f)

    /** 0 = hidden below, 1 = settled mini-player. */
    fun miniProgress(progress: Float): Float =
        ((progress - MINI_START_FRACTION) / (1f - MINI_START_FRACTION))
            .coerceIn(0f, 1f)
}

/**
 * Sheet offset state. [offsetPx] is an [Animatable] read only from
 * graphicsLayer lambdas (draw phase), never in composition, so a
 * drag/close animation recomposes nothing — the lag-scan rule.
 * [heightPx] is a plain measured value, not snapshot state.
 */
class PlayerSheetState {
    val offsetPx = Animatable(0f)

    var heightPx: Float = 0f
        private set

    fun onHeightChanged(heightPx: Int) {
        if (heightPx > 0) this.heightPx = heightPx.toFloat()
    }

    val progress: Float
        get() = PlayerSheetMotion.progress(offsetPx.value, heightPx)

    /** Finger-follow: snap (cancels any running settle — grabbable). */
    suspend fun dragTo(offsetPx: Float) {
        this.offsetPx.snapTo(offsetPx.coerceAtLeast(0f))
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
            offsetPx.snapTo(target)
        } else {
            offsetPx.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = TransportMotion.DAMPING_RATIO,
                    stiffness = PlayerSheetMotion.SPRING_STIFFNESS,
                ),
                initialVelocity = velocityYPxPerSec,
            )
        }
        return close
    }

    /** Programmatic close (back / gesture action) with the same spring. */
    suspend fun animateClose(reducedMotion: Boolean) {
        if (reducedMotion || heightPx <= 0f) {
            offsetPx.snapTo(heightPx)
        } else {
            offsetPx.animateTo(
                targetValue = heightPx,
                animationSpec = spring(
                    dampingRatio = TransportMotion.DAMPING_RATIO,
                    stiffness = PlayerSheetMotion.SPRING_STIFFNESS,
                ),
            )
        }
    }

    suspend fun reset() {
        offsetPx.snapTo(0f)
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
    .onSizeChanged { state.onHeightChanged(it.height) }
    .graphicsLayer {
        val progress = state.progress
        translationY = state.offsetPx.value
        val scale = PlayerSheetMotion.sheetScale(progress)
        scaleX = scale
        scaleY = scale
        alpha = PlayerSheetMotion.sheetAlpha(progress)
        shape = RoundedCornerShape(
            PlayerSheetMotion.sheetCornerDp(progress).dp,
        )
        clip = progress > 0f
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
        val mini = PlayerSheetMotion.miniProgress(state.progress)
        alpha = mini
        translationY = (1f - mini) *
            PlayerSheetMotion.MINI_RISE_DP.dp.toPx()
    }
