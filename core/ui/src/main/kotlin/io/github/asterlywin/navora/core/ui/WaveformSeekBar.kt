package io.github.asterlywin.navora.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
    /**
     * Zoom level (1 = whole track, see [WaveformZoom]); the visible
     * window follows the playhead and touches map through it. Pinch on
     * the bar reports through [onZoomChange]; buttons live in the host.
     */
    zoom: Float = WaveformZoom.MIN_ZOOM,
    onZoomChange: (Float) -> Unit = {},
) {
    val played = MaterialTheme.colorScheme.primary
    val unplayed = MaterialTheme.colorScheme.outline
    // pointerInput(Unit) below never restarts (restarting mid-drag would
    // cancel the scrub), so callbacks must be read through updated state:
    // capturing them directly froze the first composition's lambda, e.g.
    // seeking with the previous track's duration after a track change.
    val currentOnSeek by rememberUpdatedState(onSeekFraction)
    val currentOnScrub by rememberUpdatedState(onScrubFraction)
    val currentZoom by rememberUpdatedState(zoom)
    val currentOnZoom by rememberUpdatedState(onZoomChange)
    var size by remember { mutableStateOf(IntSize.Zero) }
    val barCount = (size.width / 5).coerceAtLeast(1)
    // Zoom window follows the playhead (not the scrub preview, so the
    // window cannot run away from the finger mid-drag).
    val (windowStart, windowEnd) = WaveformZoom.window(fraction, zoom)
    // Target shape. The seeded placeholder uses the SAME fixed bucket
    // count as real peaks, so resizing/zooming resamples one stable
    // shape instead of generating a different one per bar count.
    val targetAmps = remember(peaks, seed, barCount, windowStart, windowEnd) {
        val real = peaks?.takeIf { it.isNotEmpty() }
        if (real != null) {
            val down = WaveformZoom.windowPeaks(real, windowStart, windowEnd, barCount)
            FloatArray(down.size) { (0.08f + 0.92f * down[it]).coerceIn(0.08f, 1f) }
        } else {
            val full = WaveformPeaks.seededPeaks(seed, WaveformPeaks.BUCKET_COUNT)
            WaveformZoom.windowPeaks(full, windowStart, windowEnd, barCount)
        }
    }
    // Morph, never jump: when real peaks land mid-playback (or the
    // window/zoom changes the resampling), bars interpolate from the
    // shape on screen to the new one over 450ms. The old code swapped
    // seeded -> real in one frame, which read as the waveform suddenly
    // deforming during playback (Aster phone report).
    var shownAmps by remember(seed) { mutableStateOf(targetAmps) }
    val morph = remember(seed) { Animatable(1f) }
    LaunchedEffect(targetAmps) {
        if (shownAmps.contentEquals(targetAmps)) return@LaunchedEffect
        val from = shownAmps
        morph.snapTo(0f)
        morph.animateTo(1f, tween(durationMillis = 450)) {
            val t = value
            shownAmps = FloatArray(targetAmps.size) { i ->
                val a = from.getOrElse(i) { targetAmps[i] }
                a + (targetAmps[i] - a) * t
            }
        }
        shownAmps = targetAmps
    }
    val barAmps = shownAmps
    // pointerInput(Unit) captures this lambda once; read the window
    // through updated state or zoomed touches map through the old window.
    val currentWindow by rememberUpdatedState(windowStart to windowEnd)
    fun xToFraction(x: Float): Float = if (size.width > 0) {
        WaveformZoom.xToFraction(x / size.width, currentWindow.first, currentWindow.second)
    } else {
        0f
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
                        currentOnSeek(xToFraction(offset.x))
                    }
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        if (size.width > 0) {
                            val target = xToFraction(offset.x)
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
                        val target = xToFraction(change.position.x)
                        dragFraction = target
                        currentOnScrub(target)
                    }
                }
            }
            .pointerInput(Unit) {
                // Two-finger pinch zoom. Single-pointer events are left
                // untouched for tap/drag above; only a changing
                // two-pointer distance reports a zoom.
                awaitPointerEventScope {
                    var lastDistance = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            val distance = (pressed[0].position - pressed[1].position)
                                .getDistance()
                            if (lastDistance > 0f && distance > 0f) {
                                val factor = distance / lastDistance
                                if (factor < 0.98f || factor > 1.02f) {
                                    currentOnZoom(
                                        WaveformZoom.pinch(currentZoom, factor),
                                    )
                                    lastDistance = distance
                                }
                            } else {
                                lastDistance = distance
                            }
                        } else {
                            lastDistance = 0f
                        }
                    }
                }
            },
    ) {
        val barWidth = 3f
        val gap = 2f
        val count = barCount
        val liveX = WaveformZoom.fractionToX(clamped, windowStart, windowEnd) *
            size.width
        val abStartX = abStartFraction?.let {
            WaveformZoom.fractionToX(it, windowStart, windowEnd) * size.width
        }
        val abEndX = abEndFraction?.let {
            WaveformZoom.fractionToX(it, windowStart, windowEnd) * size.width
        }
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
