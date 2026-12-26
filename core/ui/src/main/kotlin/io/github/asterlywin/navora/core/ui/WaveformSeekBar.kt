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

/**
 * Waveform seekbar at the audit-measured 53.3dp height (AIMP WaveformSlider,
 * UI-UX-AUDIT §4.1). Bars are the file's real decoded peaks ([peaks], see
 * WaveformPeaks) once they land; until then — and for streams or decode
 * failures — a deterministic per-track seeded shape stands in, so the bar
 * never blocks on decoding. Played bars are silver,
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
    /** Real decoded peaks (0..1 buckets); null = seeded placeholder. */
    peaks: FloatArray? = null,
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
    val barCount = (size.width / 5).coerceAtLeast(1)
    val barAmps = remember(peaks, seed, barCount) {
        val real = peaks?.takeIf { it.isNotEmpty() }
        if (real != null) {
            val down = WaveformPeaks.downsample(real, barCount)
            FloatArray(down.size) { (0.08f + 0.92f * down[it]).coerceIn(0.08f, 1f) }
        } else {
            WaveformPeaks.seededPeaks(seed, barCount)
        }
    }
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
        val count = barCount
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
            val amp = barAmps.getOrElse(i) { 0.08f }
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
