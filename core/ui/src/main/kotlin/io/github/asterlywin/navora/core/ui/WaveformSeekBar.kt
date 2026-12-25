package io.github.asterlywin.navora.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
import kotlin.math.abs
import kotlin.math.sin

/**
 * Waveform seekbar at the audit-measured 53.3dp height (AIMP WaveformSlider,
 * UI-UX-AUDIT §4.1). Bars are a deterministic per-track shape (seeded by
 * [seed]); Navora does not decode the file for real peaks, so the shape is
 * stable decoration, never a claim about the audio. Played bars are silver,
 * the live point is mask-eye red, an A-B region is tinted red.
 * Tap seeks immediately; drag only previews (via [onScrubFraction] and the
 * bar's own live point) and seeks once on release through [onSeekFraction] —
 * a drag must not fire a seek (and a queue persist) per pointer move.
 * Semantics expose progress + setProgress for a11y/tests (immediate seek).
 */
@Composable
fun WaveformSeekBar(
    fraction: Float,
    seed: Long,
    contentDescription: String,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
    /** Drag preview position while scrubbing; seek happens on release. */
    onScrubFraction: (Float) -> Unit = {},
    abStartFraction: Float? = null,
    abEndFraction: Float? = null,
) {
    val played = MaterialTheme.colorScheme.primary
    val unplayed = MaterialTheme.colorScheme.outline
    // pointerInput(Unit) below never restarts (restarting mid-drag would
    // cancel the scrub), so callbacks must be read through updated state:
    // capturing them directly froze the first composition's lambda, e.g.
    // seeking with the previous track's duration after a track change.
    val currentOnSeek by rememberUpdatedState(onSeekFraction)
    val currentOnScrub by rememberUpdatedState(onScrubFraction)
    var size by remember { mutableStateOf(IntSize.Zero) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val clamped = (dragFraction ?: fraction).coerceIn(0f, 1f)
    Canvas(
        modifier
            .onSizeChanged { size = it }
            .semantics {
                this.contentDescription = contentDescription
                progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f)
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
        val barWidth = 3f
        val gap = 2f
        val count = (size.width / (barWidth + gap)).toInt().coerceAtLeast(1)
        val liveX = clamped * size.width
        val abStartX = abStartFraction?.let { it.coerceIn(0f, 1f) * size.width }
        val abEndX = abEndFraction?.let { it.coerceIn(0f, 1f) * size.width }
        if (abStartX != null) {
            val end = abEndX ?: liveX
            drawRect(
                color = NavoraIdentity.LiveRed.copy(alpha = 0.16f),
                topLeft = Offset(minOf(abStartX, end), 0f),
                size = Size(abs(end - abStartX), size.height.toFloat()),
            )
        }
        for (i in 0 until count) {
            val x = i * (barWidth + gap)
            // Deterministic pseudo-peaks from seed + index (stable per track).
            val h1 = frac(sin((seed % 997L).toFloat() * 12.9898f + i * 78.233f) * 43758.5453f)
            val h2 = frac(sin(i * 0.35f + (seed % 89L).toFloat()) * 0.5f + 0.5f)
            val amp = (0.18f + 0.82f * (h1 * 0.65f + h2 * 0.35f)).coerceIn(0.08f, 1f)
            val barHeight = amp * size.height
            val inAb = abStartX != null && abEndX != null && x in abStartX..abEndX
            drawRect(
                color = when {
                    inAb -> NavoraIdentity.LiveRed.copy(alpha = 0.75f)
                    x <= liveX -> played
                    else -> unplayed.copy(alpha = 0.55f)
                },
                topLeft = Offset(x, (size.height - barHeight) / 2f),
                size = Size(barWidth, barHeight),
            )
        }
        // Live point: red diamond centre line.
        drawRect(
            color = NavoraIdentity.LiveRed,
            topLeft = Offset(liveX - 1f, 0f),
            size = Size(2f, size.height.toFloat()),
        )
    }
}

private fun frac(value: Float): Float = value - kotlin.math.floor(value)
