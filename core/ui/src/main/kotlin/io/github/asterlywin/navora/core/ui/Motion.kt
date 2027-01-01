package io.github.asterlywin.navora.core.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * Shared motion family for overlays and small state changes.
 * Every helper honours the system reduced-motion setting through
 * [rememberReducedMotion]: reduced motion means instant, never a
 * slower or partial animation.
 */

/**
 * Item placement/fade animation for lazy lists and grids, gated on
 * reduced motion: when [reducedMotion] is on the item snaps into
 * place (plain [Modifier], no placement animation at all). Callers
 * read [rememberReducedMotion] once at list level and pass it in, so
 * no per-item settings read happens while scrolling. The receiver is
 * the lazy item scope, exactly like the platform `animateItem`.
 */
fun LazyItemScope.animateItemUnlessReducedMotion(
    reducedMotion: Boolean,
): Modifier = if (reducedMotion) Modifier else Modifier.animateItem()

/** Grid form of [animateItemUnlessReducedMotion]. */
fun LazyGridItemScope.animateItemUnlessReducedMotion(
    reducedMotion: Boolean,
): Modifier = if (reducedMotion) Modifier else Modifier.animateItem()

/**
 * Fullscreen overlay layer (queue/bookmark managers): slides up
 * from the bottom with a fade on the player-sheet spring family
 * and reverses on exit. The last non-null target is retained
 * during the exit so the content does not vanish mid-slide.
 */
@Composable
fun <T> AnimatedOverlay(
    target: T?,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    var retained by remember { mutableStateOf(target) }
    LaunchedEffect(target) {
        if (target != null) retained = target
    }
    val shown = target ?: retained
    AnimatedVisibility(
        visible = target != null,
        modifier = modifier,
        enter = if (reducedMotion) {
            fadeIn(tween(0))
        } else {
            slideInVertically(
                animationSpec = spring(
                    dampingRatio = TransportMotion.DAMPING_RATIO,
                    stiffness = PlayerSheetMotion.SPRING_STIFFNESS,
                ),
            ) { it } + fadeIn(tween(200))
        },
        exit = if (reducedMotion) {
            fadeOut(tween(0))
        } else {
            slideOutVertically(
                animationSpec = spring(
                    dampingRatio = TransportMotion.DAMPING_RATIO,
                    stiffness = PlayerSheetMotion.SPRING_STIFFNESS,
                ),
            ) { it } + fadeOut(tween(180))
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            shown?.let { content(it) }
        }
    }
}

/**
 * One-shot scale pulse (1 -> 1.25 -> 1, spring) whenever [value]
 * changes after the first composition. Used for favourite /
 * bookmark toggles so the state change is felt, not just seen.
 * The scale is read in the graphicsLayer lambda (draw phase).
 */
@Composable
fun Modifier.pulseOnChange(value: Boolean): Modifier {
    val reducedMotion = rememberReducedMotion()
    val scale = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(value) {
        if (first) {
            first = false
            return@LaunchedEffect
        }
        if (reducedMotion) return@LaunchedEffect
        scale.snapTo(1.25f)
        scale.animateTo(
            1f,
            spring(
                dampingRatio = 0.45f,
                stiffness = TransportMotion.DOT_STIFFNESS,
            ),
        )
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * Three-bar playing indicator for the now-playing row. Bars move
 * only while [isPlaying]; the phase is read inside the Canvas
 * draw lambda, so nothing recomposes per frame. Reduced motion
 * (or paused) draws static bars.
 */
@Composable
fun EqualizerIndicator(
    isPlaying: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val animate = isPlaying && !reducedMotion
    val transition = rememberInfiniteTransition(label = "eq")
    val phases = listOf(0, 180, 360).map { delay ->
        transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(420, delayMillis = delay, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "eqBar$delay",
        )
    }
    Canvas(modifier.size(width = 14.dp, height = 12.dp)) {
        val barWidth = size.width / 5f
        phases.forEachIndexed { index, phase ->
            val fraction = if (animate) phase.value else 0.45f
            val barHeight = size.height * fraction
            val x = barWidth * (index * 2) + barWidth / 2f
            drawLine(
                color = color,
                start = Offset(x, size.height),
                end = Offset(x, size.height - barHeight),
                strokeWidth = barWidth,
            )
        }
    }
}
