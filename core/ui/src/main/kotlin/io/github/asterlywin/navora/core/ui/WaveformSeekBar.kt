package io.github.asterlywin.navora.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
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
import kotlin.math.roundToInt

/**
 * Waveform seekbar at the audit-measured 53.3dp height (the reference player WaveformSlider,
 * UI-UX-AUDIT §4.1). Bars are the file's real decoded peaks once they
 * land; while they decode the bar is a neutral flat line (never a fake
 * shape that would deform into the real one — Aster phone report), and
 * only sources with no decodable shape keep a stable seeded shape.
 * Played bars are silver,
 * the live point is mask-eye red, an A-B region is tinted red.
 * Tap seeks immediately; drag only previews (via [onScrubFraction] and the
 * bar's own live point) and seeks once on release through [onSeekFraction] —
 * a drag must not fire a seek (and a queue persist) per pointer move.
 * Semantics expose progress + setProgress for a11y/tests (immediate seek).
 */
@Composable
fun WaveformSeekBar(
    fraction: Float = 0f,
    /**
     * Draw-phase fraction source: when set, the live fraction is read
     * only inside the Canvas draw (plus a percent-quantized derived
     * state for semantics and, while zoomed, the follow window), so a
     * 20x/s interpolated position never recomposes this bar or its
     * parent. [fraction] is ignored while a provider is set.
     */
    fractionProvider: (() -> Float)? = null,
    seed: Long,
    contentDescription: String,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
    /** Drag preview position while scrubbing; seek happens on release. */
    onScrubFraction: (Float) -> Unit = {},
    abStartFraction: Float? = null,
    abEndFraction: Float? = null,
    /** Peak state: flat while loading, real once decoded (see WaveformPeaks). */
    peaksState: WaveformPeaksState = WaveformPeaksState.Unavailable(stableSeeded = true),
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
    val currentFraction by rememberUpdatedState(fraction)
    val currentFractionProvider by rememberUpdatedState(fractionProvider)
    // Live fraction, read in draw / derived calculations only.
    fun liveFraction(): Float =
        (currentFractionProvider?.invoke() ?: currentFraction)
            .coerceIn(0f, 1f)
    var size by remember { mutableStateOf(IntSize.Zero) }
    val barCount = (size.width / 5).coerceAtLeast(1)
    // Zoom window follows the playhead (not the scrub preview, so the
    // window cannot run away from the finger mid-drag). Derived, so
    // at 1x (window pinned to the whole track) the moving fraction
    // never recomposes the bar; while zoomed the window genuinely
    // slides and only this leaf recomposes.
    val windowState = remember {
        derivedStateOf {
            if (currentZoom <= WaveformZoom.MIN_ZOOM) {
                0f to 1f
            } else {
                WaveformZoom.window(liveFraction(), currentZoom)
            }
        }
    }
    val (windowStart, windowEnd) = windowState.value
    // Bar heights come straight from the peak state, with NO morph or
    // interpolation between shapes: Loading is flat, Ready is the real
    // shape, and the flat -> real change happens exactly once when the
    // decode lands. (The previous seeded placeholder + 450ms morph
    // still read as the waveform deforming mid-playback.)
    val barAmps = remember(peaksState, seed, barCount, windowStart, windowEnd) {
        WaveformPeaks.barAmps(peaksState, seed, barCount, windowStart, windowEnd)
    }
    // Detection animation (light sweep + wave rise): displayed
    // progress chases the REAL filled-bucket fraction published by
    // progressive decode — it never runs ahead of it and is not a
    // free timer. Cached Ready peaks start settled (progress 1,
    // alpha 0: no animation); seeded/failed shapes never sweep.
    // Both animatables are read only in the Canvas draw phase.
    val reducedMotion = rememberReducedMotion()
    val detectionProgress = remember(seed) {
        Animatable(
            if (WaveformDetection.isDetecting(peaksState)) 0f else 1f,
        )
    }
    val detectionAlpha = remember(seed) {
        Animatable(
            if (WaveformDetection.isDetecting(peaksState)) 1f else 0f,
        )
    }
    var wasDetecting by remember(seed) {
        mutableStateOf(WaveformDetection.isDetecting(peaksState))
    }
    LaunchedEffect(peaksState, seed, reducedMotion) {
        val target = WaveformDetection.progress(peaksState)
        when {
            target != null -> {
                wasDetecting = true
                if (reducedMotion) {
                    // Bars appear at true height, no rise/sweep.
                    detectionProgress.snapTo(target)
                    detectionAlpha.snapTo(0f)
                } else {
                    detectionAlpha.snapTo(1f)
                    detectionProgress.animateTo(
                        target,
                        tween(durationMillis = 300),
                    )
                }
            }
            peaksState is WaveformPeaksState.Ready && wasDetecting -> {
                // Settle: edge completes its travel, sweep fades,
                // heights are already true — no jump.
                wasDetecting = false
                if (reducedMotion) {
                    detectionProgress.snapTo(1f)
                    detectionAlpha.snapTo(0f)
                } else {
                    detectionProgress.animateTo(1f, tween(250))
                    detectionAlpha.animateTo(0f, tween(300))
                }
            }
            else -> {
                wasDetecting = false
                detectionProgress.snapTo(1f)
                detectionAlpha.snapTo(0f)
            }
        }
    }
    // pointerInput(Unit) captures this lambda once; read the window
    // through updated state or zoomed touches map through the old window.
    val currentWindow by rememberUpdatedState(windowStart to windowEnd)
    fun xToFraction(x: Float): Float = if (size.width > 0) {
        WaveformZoom.xToFraction(x / size.width, currentWindow.first, currentWindow.second)
    } else {
        0f
    }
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
        // Fraction read here, in the draw phase: position steps
        // invalidate only this Canvas, never composition.
        val clamped = (dragFraction ?: liveFraction()).coerceIn(0f, 1f)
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
        // Detection sweep, read in draw phase only.
        val detectAlpha = detectionAlpha.value
        val detectProgress = detectionProgress.value
        val edgeX = WaveformZoom.fractionToX(
            detectProgress, windowStart, windowEnd,
        ) * size.width
        val edgeBar = edgeX / (barWidth + gap)
        if (detectAlpha > 0f && edgeX in 0f..size.width.toFloat()) {
            // Light sweep: glow trailing the detection edge.
            val glowWidth = 90f
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        NavoraIdentity.LiveRed.copy(alpha = 0f),
                        NavoraIdentity.LiveRed.copy(
                            alpha = 0.13f * detectAlpha,
                        ),
                    ),
                    startX = (edgeX - glowWidth).coerceAtLeast(0f),
                    endX = edgeX,
                ),
                topLeft = Offset(
                    (edgeX - glowWidth).coerceAtLeast(0f), 0f,
                ),
                size = Size(
                    minOf(glowWidth, edgeX), size.height.toFloat(),
                ),
            )
        }
        for (i in 0 until count) {
            val x = i * (barWidth + gap)
            val trueAmp = barAmps.getOrElse(i) { 0.08f }
            val amp = if (detectAlpha > 0f) {
                val risen = WaveformDetection.barAmp(
                    trueAmp,
                    WaveformDetection.riseFactor(i, edgeBar),
                )
                trueAmp + (risen - trueAmp) * detectAlpha
            } else {
                trueAmp
            }
            val barHeight = amp * size.height
            val inAb = abStartX != null && abEndX != null && x in abStartX..abEndX
            val barFraction = windowStart +
                (windowEnd - windowStart) * (i + 0.5f) / count
            val baseColor = when {
                inAb -> NavoraIdentity.LiveRed.copy(alpha = 0.75f)
                x <= liveX -> played
                // Completed region reads bright while detecting;
                // undetected region stays dim and flat.
                detectAlpha > 0f && barFraction <= detectProgress ->
                    unplayed.copy(alpha = 0.55f + 0.35f * detectAlpha)
                detectAlpha > 0f ->
                    unplayed.copy(alpha = 0.55f - 0.25f * detectAlpha)
                else -> unplayed.copy(alpha = 0.55f)
            }
            val color = if (detectAlpha > 0f && !inAb) {
                lerp(
                    baseColor,
                    NavoraIdentity.LiveRed,
                    WaveformDetection.edgeTint(i, edgeBar) *
                        detectAlpha * 0.85f,
                )
            } else {
                baseColor
            }
            drawRect(
                color = color,
                topLeft = Offset(x, (size.height - barHeight) / 2f),
                size = Size(barWidth, barHeight),
            )
        }
        if (detectAlpha > 0f && edgeX in 0f..size.width.toFloat()) {
            // Bright detection edge line.
            drawRect(
                color = NavoraIdentity.LiveRed.copy(
                    alpha = 0.85f * detectAlpha,
                ),
                topLeft = Offset(edgeX - 1f, 0f),
                size = Size(2f, size.height.toFloat()),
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
