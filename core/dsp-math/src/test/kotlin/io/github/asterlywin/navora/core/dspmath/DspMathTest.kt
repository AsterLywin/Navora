package io.github.asterlywin.navora.core.dspmath

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DspMathTest {

    @Test
    fun `peaking filter boosts at its centre frequency`() {
        val c = Biquad.peaking(1000.0, 6.0, 44100.0)
        val atCentre = Biquad.responseDb(c, 1000.0, 44100.0)
        assertTrue("expected ~6dB at centre, was $atCentre", abs(atCentre - 6.0) < 0.5)
        val farAway = Biquad.responseDb(c, 60.0, 44100.0)
        assertTrue("expected near 0dB far away, was $farAway", abs(farAway) < 0.5)
    }

    @Test
    fun `flat equalizer needs no headroom`() {
        val coefficients = EqualizerSettings.BANDS_HZ.map {
            Biquad.peaking(it.toDouble(), 0.0, 44100.0)
        }
        assertEquals(1f, Biquad.headroomGain(coefficients, 44100.0), 0.01f)
    }

    @Test
    fun `boost headroom brings the peak to zero`() {
        val coefficients = listOf(Biquad.peaking(100.0, 12.0, 44100.0))
        val headroom = Biquad.headroomGain(coefficients, 44100.0)
        val peakDb = Biquad.peakResponseDb(coefficients, 44100.0)
        val headroomDb = 20 * kotlin.math.log10(headroom.toDouble())
        assertTrue(abs(peakDb + headroomDb) < 0.5)
    }

    @Test
    fun `equalizer preset and custom curve`() {
        val eq = EqualizerSettings().withPreset(EqualizerPreset.BASS)
        assertEquals(EqualizerPreset.BASS, eq.preset)
        val custom = eq.withGain(0, 3f)
        assertEquals(EqualizerPreset.CUSTOM, custom.preset)
        assertEquals(3f, custom.gainsDb[0], 0f)
        val clamped = eq.withGain(0, 99f)
        assertEquals(EqualizerSettings.MAX_GAIN_DB, clamped.gainsDb[0], 0f)
    }

    @Test
    fun `replaygain track gain converts to linear`() {
        val linear = ReplayGainMath.linearGain(
            mode = ReplayGainMode.TRACK,
            trackGainDb = -6.0206f,
            albumGainDb = null,
            trackPeak = 0.5f,
            albumPeak = null,
        )
        assertEquals(0.5f, linear, 0.01f)
    }

    @Test
    fun `replaygain clipping prevention caps gain by peak`() {
        val linear = ReplayGainMath.linearGain(
            mode = ReplayGainMode.TRACK,
            trackGainDb = 10f,
            albumGainDb = null,
            trackPeak = 0.9f,
            albumPeak = null,
            preventClipping = true,
        )
        // Peak 0.9 allows at most ~0.92 dB before clipping.
        assertTrue(linear < 1.12f)
        val unclipped = ReplayGainMath.linearGain(
            mode = ReplayGainMode.TRACK,
            trackGainDb = 10f,
            albumGainDb = null,
            trackPeak = 0.9f,
            albumPeak = null,
            preventClipping = false,
        )
        assertTrue(unclipped > 3f)
    }

    @Test
    fun `replaygain falls back between track and album`() {
        val linear = ReplayGainMath.linearGain(
            mode = ReplayGainMode.ALBUM,
            trackGainDb = -6.0206f,
            albumGainDb = null,
            trackPeak = null,
            albumPeak = null,
        )
        assertEquals(0.5f, linear, 0.01f)
        assertEquals(
            1f,
            ReplayGainMath.linearGain(ReplayGainMode.OFF, -6f, -6f, null, null),
            0f,
        )
        assertEquals(
            1f,
            ReplayGainMath.linearGain(ReplayGainMode.TRACK, null, null, null, null),
            0f,
        )
    }

    @Test
    fun `replaygain tag parsing`() {
        assertEquals(-6.54f, ReplayGainMath.parseGainTag("-6.54 dB")!!, 0.001f)
        assertEquals(3.2f, ReplayGainMath.parseGainTag("+3.20")!!, 0.001f)
        assertEquals(null, ReplayGainMath.parseGainTag("loud"))
        assertEquals(0.987f, ReplayGainMath.parsePeakTag("0.987")!!, 0.001f)
        assertEquals(null, ReplayGainMath.parsePeakTag("-1"))
    }

    @Test
    fun `crossfade rules`() {
        // Gapless album continuation: no fade unless the user skipped.
        assertEquals(
            0L,
            CrossfadeRules.fadeDurationMs(5000, 200_000, 200_000, sameAlbumGapless = true, userSkipped = false),
        )
        assertEquals(
            5000L,
            CrossfadeRules.fadeDurationMs(5000, 200_000, 200_000, sameAlbumGapless = true, userSkipped = true),
        )
        // Short track: no fade.
        assertEquals(
            0L,
            CrossfadeRules.fadeDurationMs(5000, 8000, 200_000, sameAlbumGapless = false, userSkipped = false),
        )
        // Clamped to the maximum.
        assertEquals(
            CrossfadeRules.MAX_CROSSFADE_MS,
            CrossfadeRules.fadeDurationMs(60_000, 300_000, 300_000, sameAlbumGapless = false, userSkipped = false),
        )
        val (out, into) = CrossfadeRules.equalPowerGains(0.5f)
        assertTrue(abs(out * out + into * into - 1f) < 0.01f)
    }


    @Test
    fun `hostile dsp inputs never produce nan`() {
        // NaN/Infinity from a corrupt tag or settings file.
        assertEquals(1f, ReplayGainMath.linearGain(ReplayGainMode.TRACK, Float.NaN, null, null, null), 0f)
        assertTrue(
            ReplayGainMath.linearGain(
                ReplayGainMode.TRACK, -6f, null, Float.NaN, null, preampDb = Float.NaN,
            ).isFinite(),
        )
        val eq = EqualizerSettings()
        assertEquals(eq, eq.withGain(99, 6f))
        assertEquals(eq, eq.withGain(-1, 6f))
        assertTrue(eq.withGain(0, Float.NaN).gainsDb.all { it.isFinite() })
        assertTrue(Biquad.peaking(1000.0, Double.NaN, 44100.0).all { it.isFinite() })
        assertTrue(Biquad.peaking(1000.0, 6.0, 0.0).all { it.isFinite() })
        assertEquals(1f, Biquad.headroomGain(emptyList(), 0.0), 0f)
        assertEquals(
            0L,
            CrossfadeRules.fadeDurationMs(Long.MAX_VALUE, 200_000, 200_000, false, true),
        )
        val (out, into) = CrossfadeRules.equalPowerGains(Float.NaN)
        assertTrue(out.isFinite() && into.isFinite())
    }

}
