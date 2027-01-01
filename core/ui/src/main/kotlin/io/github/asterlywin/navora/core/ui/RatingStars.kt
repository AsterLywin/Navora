package io.github.asterlywin.navora.core.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Tap semantics: tapping the star that is already the rating clears it to
 * 0 (unrated); tapping any other star sets that rating. Pure, unit-tested.
 */
fun ratingAfterTap(current: Int, tapped: Int): Int {
    val star = tapped.coerceIn(1, 5)
    return if (star == current.coerceIn(0, 5)) 0 else star
}

/**
 * Star under a horizontal position inside the 5-segment row. [xPx] is the
 * physical offset from the row's left edge; in RTL the first star sits at
 * the right, so the mapping mirrors. Positions outside the row clamp to
 * the nearest star, so a slide past either end still lands on 1 or 5.
 * Pure, unit-tested.
 */
fun ratingForDragX(xPx: Float, widthPx: Float, rtl: Boolean): Int {
    if (widthPx <= 0f) return 1
    val segment = (xPx / widthPx * 5f).toInt().coerceIn(0, 4)
    return if (rtl) 5 - segment else segment + 1
}

/**
 * Compact professional five-star picker (docs/RATING-fa.md): 23dp icons in
 * 40dp touch targets (200dp total, down from the old 240dp), filled stars
 * in mask-eye red, empty ones outlined in muted silver.
 *
 * - Tap a star to set it; tap the current rating again to clear it.
 * - Slide across the stars to preview, release to commit; a haptic tick
 *   fires each time the previewed star changes.
 * - The shown rating updates optimistically on commit, so surfaces whose
 *   track copy lags the database (now-playing queue) still react at once;
 *   a later external [rating] change re-syncs it. Callers showing
 *   different tracks in one spot should key this by track id.
 */
@Composable
fun RatingStars(
    rating: Int,
    onRate: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var shown by remember { mutableIntStateOf(rating.coerceIn(0, 5)) }
    var preview by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(rating) {
        if (preview == null) shown = rating.coerceIn(0, 5)
    }
    val display = preview ?: shown
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentDescription = if (display > 0) {
        stringResource(R.string.rating_stars, display)
    } else {
        stringResource(R.string.rating_unrated)
    }

    fun commit(value: Int) {
        shown = value
        preview = null
        onRate(value)
    }

    Row(
        modifier = modifier
            .semantics(mergeDescendants = false) {
                stateDescription = currentDescription
            }
            .pointerInput(rtl) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val width = size.width.toFloat()
                    val downStar = ratingForDragX(down.position.x, width, rtl)
                    var dragging = false
                    var lastPreview = downStar
                    var up = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: break
                        if (!change.pressed) {
                            // Up or cancel both end the gesture; a
                            // cancel mid-slide commits the previewed
                            // star, same as releasing there.
                            up = true
                            break
                        }
                        if (!dragging &&
                            abs(change.position.x - down.position.x) >
                            viewConfiguration.touchSlop
                        ) {
                            dragging = true
                            preview = downStar
                        }
                        if (dragging) {
                            val star = ratingForDragX(
                                change.position.x,
                                width,
                                rtl,
                            )
                            if (star != lastPreview) {
                                lastPreview = star
                                preview = star
                                haptics.performHapticFeedback(
                                    HapticFeedbackType.TextHandleMove,
                                )
                            }
                            if (change.positionChange() !=
                                androidx.compose.ui.geometry.Offset.Zero
                            ) {
                                change.consume()
                            }
                        }
                    }
                    when {
                        !up -> preview = null
                        dragging -> commit(lastPreview)
                        else -> commit(ratingAfterTap(shown, downStar))
                    }
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (star in 1..5) {
            val label = stringResource(R.string.rating_stars, star)
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .semantics {
                        contentDescription = label
                        onClick(label = label) {
                            commit(ratingAfterTap(shown, star))
                            true
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                // Staggered scale: stars pop in sequence when the
                // rating changes (30ms apart), draw-phase only.
                val starScale by animateFloatAsState(
                    targetValue = if (star <= display) 1f else 0.85f,
                    animationSpec = tween(
                        durationMillis = 180,
                        delayMillis = (star - 1) * 30,
                    ),
                    label = "ratingStar$star",
                )
                Icon(
                    imageVector = if (star <= display) {
                        Icons.Filled.Star
                    } else {
                        Icons.Outlined.StarBorder
                    },
                    contentDescription = null,
                    tint = if (star <= display) {
                        NavoraIdentity.LiveRed
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(23.dp).graphicsLayer {
                        scaleX = starScale
                        scaleY = starScale
                    },
                )
            }
        }
    }
}
