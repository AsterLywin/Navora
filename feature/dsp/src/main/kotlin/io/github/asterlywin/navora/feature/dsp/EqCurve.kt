package io.github.asterlywin.navora.feature.dsp

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.dspmath.EqualizerSettings
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import kotlin.math.roundToInt

/** Pure mapping between curve pixels and band gains (unit-tested). */
object EqCurveMath {
    /** Nearest band index for an x position; bands are evenly spaced. */
    fun bandAt(x: Float, width: Float, bands: Int): Int {
        if (width <= 0f || bands <= 1) return 0
        val fraction = (x / width).coerceIn(0f, 1f)
        return (fraction * (bands - 1)).roundToInt().coerceIn(0, bands - 1)
    }

    fun xForBand(band: Int, width: Float, bands: Int): Float =
        if (bands <= 1) width / 2f else width * band / (bands - 1)

    /** Gain for a y position; top = +MAX, bottom = -MAX, stepped to 0.5 dB. */
    fun gainAt(y: Float, height: Float): Float {
        if (height <= 0f) return 0f
        val fraction = (y / height).coerceIn(0f, 1f)
        val raw = (0.5f - fraction) * 2f * EqualizerSettings.MAX_GAIN_DB
        return ((raw * 2).roundToInt() / 2f)
            .coerceIn(-EqualizerSettings.MAX_GAIN_DB, EqualizerSettings.MAX_GAIN_DB)
    }

    fun yForGain(gainDb: Float, height: Float): Float =
        height * (0.5f - gainDb / (2f * EqualizerSettings.MAX_GAIN_DB))
}

/**
 * W6 curve EQ (audit §4-3): draggable band points over the response
 * curve. It reads and writes the same [EqualizerSettings] gains as the
 * sliders and presets — one DSP store, no separate curve state — so
 * dragging a point marks the preset custom exactly like moving a slider.
 * Sharp identity: flat bordered panel, diamond points, silver curve,
 * red only on the dragged/centre reference.
 */
@Composable
fun EqCurve(
    gainsDb: List<Float>,
    contentDescription: String,
    onGainChange: (band: Int, gainDb: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    // pointerInput is keyed only by band count (restarting mid-drag
    // would cancel it), so the callback must be read live: capturing it
    // froze the first composition's settings snapshot and dragging the
    // curve reverted every other change made since.
    val currentOnGainChange by rememberUpdatedState(onGainChange)
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outline
    val panelColor = MaterialTheme.colorScheme.surface
    Canvas(
        modifier
            .fillMaxWidth()
            .height(180.dp)
            .background(panelColor)
            .border(1.dp, gridColor)
            .semantics { this.contentDescription = contentDescription }
            .testTag("eq_curve")
            .pointerInput(gainsDb.size) {
                detectTapGestures { offset ->
                    val band = EqCurveMath.bandAt(offset.x - 16f, size.width - 32f, gainsDb.size)
                    currentOnGainChange(band, EqCurveMath.gainAt(offset.y, size.height.toFloat()))
                }
            }
            .pointerInput(gainsDb.size) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val band = EqCurveMath.bandAt(
                        change.position.x - 16f, size.width - 32f, gainsDb.size,
                    )
                    currentOnGainChange(
                        band,
                        EqCurveMath.gainAt(change.position.y, size.height.toFloat()),
                    )
                }
            },
    ) {
        val w = size.width
        val h = size.height
        // Grid: ±7.5 dB hairlines, 0 dB stronger.
        listOf(-7.5f, 7.5f).forEach { gain ->
            val y = EqCurveMath.yForGain(gain, h)
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }
        val zeroY = EqCurveMath.yForGain(0f, h)
        drawLine(gridColor, Offset(0f, zeroY), Offset(w, zeroY), strokeWidth = 2f)
        if (gainsDb.isEmpty()) return@Canvas
        val points = gainsDb.mapIndexed { band, gain ->
            Offset(
                16f + EqCurveMath.xForBand(band, w - 32f, gainsDb.size),
                EqCurveMath.yForGain(gain, h),
            )
        }
        // Smooth response curve through the band points.
        val path = Path()
        path.moveTo(points.first().x, points.first().y)
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val current = points[i]
            val midX = (prev.x + current.x) / 2f
            path.cubicTo(midX, prev.y, midX, current.y, current.x, current.y)
        }
        drawPath(path, lineColor, style = Stroke(width = 3f))
        // Diamond band points (identity slider thumbs).
        val r = 7f
        points.forEachIndexed { band, point ->
            val diamond = Path().apply {
                moveTo(point.x, point.y - r)
                lineTo(point.x + r, point.y)
                lineTo(point.x, point.y + r)
                lineTo(point.x - r, point.y)
                close()
            }
            drawPath(
                diamond,
                if (gainsDb[band] != 0f) NavoraIdentity.LiveRed else lineColor,
            )
        }
    }
}
