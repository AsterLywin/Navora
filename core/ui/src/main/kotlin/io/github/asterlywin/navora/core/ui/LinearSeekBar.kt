package io.github.asterlywin.navora.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/**
 * Thin linear seekbar (audit §4.2: 13.3dp full width above the mini-player)
 * with the identity diamond thumb and live-red centre. Tap seeks
 * immediately; drag previews via [onScrubFraction] and seeks once on
 * release through [onSeekFraction]. Semantics expose progress +
 * setProgress like a slider (immediate seek).
 */
@Composable
fun LinearSeekBar(
    fraction: Float = 0f,
    /**
     * Draw-phase fraction source: when set, the live fraction is read
     * only inside the Canvas draw (plus a percent-quantized derived
     * state for semantics), so a 20x/s interpolated position never
     * recomposes this bar or its parent. [fraction] is ignored while
     * a provider is set.
     */
    fractionProvider: (() -> Float)? = null,
    contentDescription: String,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
    /** Drag preview position while scrubbing; seek happens on release. */
    onScrubFraction: (Float) -> Unit = {},
) {
    val played = MaterialTheme.colorScheme.primary
    val unplayed = MaterialTheme.colorScheme.outline
    val thumb = MaterialTheme.colorScheme.onSurface
    // pointerInput(Unit) below never restarts (restarting mid-drag would
    // cancel the scrub), so callbacks must be read through updated state:
    // capturing them directly froze the first composition's lambda, e.g.
    // seeking with the previous track's duration after a track change.
    val currentOnSeek by rememberUpdatedState(onSeekFraction)
    val currentOnScrub by rememberUpdatedState(onScrubFraction)
    val currentFraction by rememberUpdatedState(fraction)
    val currentFractionProvider by rememberUpdatedState(fractionProvider)
    // Live fraction, read in draw / derived calculations only.
    fun liveFraction(): Float =
        (currentFractionProvider?.invoke() ?: currentFraction)
            .coerceIn(0f, 1f)
    var size by remember { mutableStateOf(IntSize.Zero) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    // Semantics progress quantized to whole percent: accessibility
    // does not need (and must not cause) a 20x/s recomposition.
    val semanticsPercentState = remember {
        derivedStateOf {
            ((dragFraction ?: liveFraction()) * 100f).roundToInt()
                .coerceIn(0, 100)
        }
    }
    val semanticsPercent = semanticsPercentState.value
    Canvas(
        modifier
            .onSizeChanged { size = it }
            .semantics {
                this.contentDescription = contentDescription
                progressBarRangeInfo = ProgressBarRangeInfo(
                    semanticsPercent / 100f, 0f..1f,
                )
                setProgress { target ->
                    currentOnSeek(target.coerceIn(0f, 1f))
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (size.width > 0) {
                        currentOnSeek((offset.x / size.width).coerceIn(0f, 1f))
                    }
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        if (size.width > 0) {
                            val target = (offset.x / size.width).coerceIn(0f, 1f)
                            dragFraction = target
                            currentOnScrub(target)
                        }
                    },
                    onDragEnd = {
                        dragFraction?.let { currentOnSeek(it) }
                        dragFraction = null
                    },
                    onDragCancel = { dragFraction = null },
                ) { change, _ ->
                    change.consume()
                    if (size.width > 0) {
                        val target = (change.position.x / size.width).coerceIn(0f, 1f)
                        dragFraction = target
                        currentOnScrub(target)
                    }
                }
            },
    ) {
        // Fraction read here, in the draw phase: position steps
        // invalidate only this Canvas, never composition.
        val clamped = (dragFraction ?: liveFraction()).coerceIn(0f, 1f)
        val cy = size.height / 2f
        val liveX = clamped * size.width
        drawRect(
            color = unplayed.copy(alpha = 0.55f),
            topLeft = Offset(0f, cy - 1f),
            size = Size(size.width.toFloat(), 2f),
        )
        drawRect(
            color = played,
            topLeft = Offset(0f, cy - 1f),
            size = Size(liveX, 2f),
        )
        val r = size.height * 0.42f
        val diamond = androidx.compose.ui.graphics.Path().apply {
            moveTo(liveX, cy - r)
            lineTo(liveX + r, cy)
            lineTo(liveX, cy + r)
            lineTo(liveX - r, cy)
            close()
        }
        drawPath(diamond, color = thumb)
        drawCircle(color = NavoraIdentity.LiveRed, radius = r * 0.32f, center = Offset(liveX, cy))
    }
}
