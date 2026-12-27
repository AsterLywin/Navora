package io.github.asterlywin.navora.core.ui

import io.github.asterlywin.navora.core.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Batch E: waveform zoom math + remote-decode eligibility. */
class WaveformZoomTest {

    @Test
    fun `zoom 1 is the whole track and clamps`() {
        assertEquals(0f to 1f, WaveformZoom.window(0.5f, 1f))
        assertEquals(1f, WaveformZoom.sanitizeZoom(0.2f), 0.001f)
        assertEquals(16f, WaveformZoom.sanitizeZoom(100f), 0.001f)
        assertEquals(1f, WaveformZoom.sanitizeZoom(Float.NaN), 0.001f)
        assertEquals(2f, WaveformZoom.zoomIn(1f), 0.001f)
        assertEquals(1f, WaveformZoom.zoomOut(1f), 0.001f)
        assertEquals(4f, WaveformZoom.pinch(2f, 2f), 0.001f)
        assertEquals(2f, WaveformZoom.pinch(2f, -1f), 0.001f)
    }

    @Test
    fun `window centres on playhead and clamps at edges`() {
        val (start, end) = WaveformZoom.window(0.5f, 4f)
        assertEquals(0.375f, start, 0.001f)
        assertEquals(0.625f, end, 0.001f)
        val (edgeStart, edgeEnd) = WaveformZoom.window(0.01f, 4f)
        assertEquals(0f, edgeStart, 0.001f)
        assertEquals(0.25f, edgeEnd, 0.001f)
        val (tailStart, tailEnd) = WaveformZoom.window(0.99f, 4f)
        assertEquals(0.75f, tailStart, 0.001f)
        assertEquals(1f, tailEnd, 0.001f)
    }

    @Test
    fun `touch mapping round-trips through the window`() {
        val (start, end) = WaveformZoom.window(0.5f, 4f)
        assertEquals(0.375f, WaveformZoom.xToFraction(0f, start, end), 0.001f)
        assertEquals(0.5f, WaveformZoom.xToFraction(0.5f, start, end), 0.001f)
        assertEquals(0.625f, WaveformZoom.xToFraction(1f, start, end), 0.001f)
        assertEquals(
            0.5f,
            WaveformZoom.fractionToX(
                WaveformZoom.xToFraction(0.5f, start, end), start, end,
            ),
            0.001f,
        )
        // Out-of-window fractions map outside 0..1 (clipped when drawn).
        assertTrue(WaveformZoom.fractionToX(0.1f, start, end) < 0f)
    }

    @Test
    fun `window peaks slice only the visible span`() {
        val peaks = FloatArray(100) { it / 100f }
        val slice = WaveformZoom.windowPeaks(peaks, 0.4f, 0.6f, 10)
        assertEquals(10, slice.size)
        assertTrue(slice.first() >= 0.4f && slice.first() < 0.45f)
        assertTrue(slice.last() >= 0.55f && slice.last() <= 0.6f)
        assertEquals(0, WaveformZoom.windowPeaks(peaks, 0f, 1f, 0).size)
        assertEquals(5, WaveformZoom.windowPeaks(FloatArray(0), 0f, 1f, 5).size)
    }

    @Test
    fun `remote decode only for finite http streams`() {
        assertTrue(
            WaveformPeaks.isRemoteDecodable(
                "https://example.com/ep.mp3", TrackSource.RADIO, 3_600_000,
            ),
        )
        assertTrue(
            WaveformPeaks.isRemoteDecodable(
                "http://nas.local/a.flac", TrackSource.NETWORK, 60_000,
            ),
        )
        // Live radio: no finite shape, no second connection.
        assertFalse(
            WaveformPeaks.isRemoteDecodable(
                "https://radio.example/stream", TrackSource.RADIO, 0,
            ),
        )
        // navora-net needs player credential resolution.
        assertFalse(
            WaveformPeaks.isRemoteDecodable(
                "navora-net://src-1/a.mp3", TrackSource.NETWORK, 60_000,
            ),
        )
        assertFalse(
            WaveformPeaks.isRemoteDecodable(
                "content://media/1", TrackSource.MEDIASTORE, 60_000,
            ),
        )
    }
}

class SpeedRulerTest {

    @Test
    fun `presets snap and free drag steps by 0_05`() {
        // Touching near 1.00 lands exactly on the detent.
        assertEquals(1.0f, SpeedRuler.speedAt(SpeedRuler.fraction(1.02f)), 0.001f)
        assertEquals(0.5f, SpeedRuler.speedAt(0f), 0.001f)
        assertEquals(2.0f, SpeedRuler.speedAt(1f), 0.001f)
        assertEquals(1.5f, SpeedRuler.speedAt(SpeedRuler.fraction(1.49f)), 0.001f)
        // Between detents: 0.05 steps, no snap.
        assertEquals(1.1f, SpeedRuler.speedAt(SpeedRuler.fraction(1.12f)), 0.001f)
        assertTrue(SpeedRuler.isPreset(1.25f))
        assertFalse(SpeedRuler.isPreset(1.1f))
        assertEquals(1f, SpeedRuler.sanitize(Float.NaN), 0.001f)
    }
}
