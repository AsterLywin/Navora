package io.github.asterlywin.navora.core.ui

import androidx.compose.runtime.compositionLocalOf
import io.github.asterlywin.navora.core.settingsschema.LayoutForce
import io.github.asterlywin.navora.core.settingsschema.LayoutSkin
import io.github.asterlywin.navora.core.settingsschema.LayoutSkinSpec
import io.github.asterlywin.navora.core.settingsschema.spec

/**
 * Batch E appearance locals, provided by NavoraTheme (app module):
 * the forced layout mode and the resolved tablet-ness for the current
 * window, so screens can adapt without re-reading settings. Defaults are
 * the pre-batch-E behaviour (auto, phone).
 */
val LocalLayoutForce = compositionLocalOf { LayoutForce.AUTO }

/** True when the effective layout (force or width) is the tablet layout. */
val LocalIsTabletLayout = compositionLocalOf { false }

/**
 * Active layout skin + its resolved spec, provided by NavoraTheme.
 * Surfaces read dimensions from the spec instead of hardcoding them;
 * the default is CLASSIC, the pre-skin layout, so any surface rendered
 * outside the theme (previews, widget config) keeps today's look.
 */
val LocalLayoutSkin = compositionLocalOf { LayoutSkin.CLASSIC }

val LocalLayoutSkinSpec = compositionLocalOf<LayoutSkinSpec> {
    LayoutSkin.CLASSIC.spec
}

/**
 * Waveform zoom math (audit item 17): a zoom level magnifies a window of
 * the track around a centre fraction; the seek bar paints only that
 * window and maps touches back through it. Pure and unit-tested.
 */
object WaveformZoom {

    const val MIN_ZOOM = 1f
    const val MAX_ZOOM = 16f

    /** One button step multiplies/divides by this. */
    const val STEP = 2f

    fun sanitizeZoom(zoom: Float): Float =
        if (zoom.isFinite()) zoom.coerceIn(MIN_ZOOM, MAX_ZOOM) else MIN_ZOOM

    fun zoomIn(zoom: Float): Float = sanitizeZoom(sanitizeZoom(zoom) * STEP)

    fun zoomOut(zoom: Float): Float = sanitizeZoom(sanitizeZoom(zoom) / STEP)

    /** Pinch: [scaleFactor] is new/old finger distance. */
    fun pinch(zoom: Float, scaleFactor: Float): Float =
        if (scaleFactor.isFinite() && scaleFactor > 0f) {
            sanitizeZoom(sanitizeZoom(zoom) * scaleFactor)
        } else {
            sanitizeZoom(zoom)
        }

    /**
     * Visible window [start, end] (track fractions) for [zoom] centred on
     * [centerFraction], clamped inside the track. Zoom 1 = whole track.
     */
    fun window(centerFraction: Float, zoom: Float): Pair<Float, Float> {
        val span = 1f / sanitizeZoom(zoom)
        if (span >= 1f) return 0f to 1f
        val center = if (centerFraction.isFinite()) {
            centerFraction.coerceIn(0f, 1f)
        } else {
            0f
        }
        val start = (center - span / 2f).coerceIn(0f, 1f - span)
        return start to (start + span)
    }

    /** Track fraction for a touch at [xFraction] across the window. */
    fun xToFraction(xFraction: Float, windowStart: Float, windowEnd: Float): Float {
        val span = (windowEnd - windowStart).coerceAtLeast(0f)
        return (windowStart + xFraction.coerceIn(0f, 1f) * span).coerceIn(0f, 1f)
    }

    /** X position (0..1 across the bar) of a track [fraction]; may be <0/>1. */
    fun fractionToX(fraction: Float, windowStart: Float, windowEnd: Float): Float {
        val span = (windowEnd - windowStart)
        if (span <= 0f) return 0f
        return (fraction - windowStart) / span
    }

    /**
     * The slice of [peaks] inside the window, max-pooled/repeated to
     * exactly [count] bars (same contract as WaveformPeaks.downsample).
     */
    fun windowPeaks(
        peaks: FloatArray,
        windowStart: Float,
        windowEnd: Float,
        count: Int,
    ): FloatArray {
        if (count <= 0) return FloatArray(0)
        if (peaks.isEmpty()) return FloatArray(count)
        val startIdx = (windowStart.coerceIn(0f, 1f) * peaks.size).toInt()
            .coerceIn(0, peaks.size - 1)
        val endIdx = (windowEnd.coerceIn(0f, 1f) * peaks.size).toInt()
            .coerceIn(startIdx + 1, peaks.size)
        return WaveformPeaks.downsample(
            peaks.copyOfRange(startIdx, endIdx),
            count,
        )
    }
}
