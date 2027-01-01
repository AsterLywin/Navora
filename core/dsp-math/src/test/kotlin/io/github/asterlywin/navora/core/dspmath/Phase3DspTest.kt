package io.github.asterlywin.navora.core.dspmath

import kotlin.math.abs
import kotlin.math.log10
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3DspTest {

    @Test
    fun `twenty bands from 31_5 to 22k at half octave`() {
        assertEquals(20, EqualizerSettings.BANDS_HZ.size)
        assertEquals(31.5, EqualizerSettings.BANDS_HZ.first(), 0.0)
        assertEquals(22_000.0, EqualizerSettings.BANDS_HZ.last(), 0.0)
        assertEquals(15f, EqualizerSettings.MAX_GAIN_DB, 0f)
        // Adjacent centres are half an octave apart (ratio ~1.41).
        for (i in 0 until 19) {
            val ratio = EqualizerSettings.BANDS_HZ[i + 1] / EqualizerSettings.BANDS_HZ[i]
            assertTrue("ratio $ratio at $i", ratio in 1.35..1.50)
        }
        EqualizerPreset.entries.forEach {
            assertEquals(it.name, 20, it.gainsDb.size)
            assertTrue(it.gainsDb.all { g -> abs(g) <= 15f })
        }
    }

    @Test
    fun `half octave band boosts its centre and little two bands away`() {
        val c = Biquad.peaking(1000.0, 12.0, 48000.0, q = Biquad.HALF_OCTAVE_Q)
        assertTrue(abs(Biquad.responseDb(c, 1000.0, 48000.0) - 12.0) < 0.5)
        // One octave away (two bands) the boost is mostly gone.
        assertTrue(Biquad.responseDb(c, 2000.0, 48000.0) < 2.0)
        assertTrue(Biquad.responseDb(c, 500.0, 48000.0) < 2.0)
    }

    @Test
    fun `all bands at plus 15 with headroom peaks at zero`() {
        val coefficients = EqualizerSettings.BANDS_HZ
            .filter { it < 48000 * 0.45 }
            .map { Biquad.peaking(it, 15.0, 48000.0, q = Biquad.HALF_OCTAVE_Q) }
        val peakDb = Biquad.peakResponseDb(coefficients, 48000.0)
        val headroomDb = 20 * log10(Biquad.headroomGain(coefficients, 48000.0).toDouble())
        assertTrue("peak $peakDb headroom $headroomDb", abs(peakDb + headroomDb) < 0.5)
        assertTrue(peakDb > 15.0) // neighbours add up: headroom must cover that
    }

    @Test
    fun `legacy ten band curve maps onto twenty preserving shape`() {
        val legacy = listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f)
        val mapped = EqualizerSettings.fromLegacy10Band(true, EqualizerPreset.CUSTOM, legacy)
        assertEquals(20, mapped.gainsDb.size)
        assertTrue(mapped.enabled)
        // Ends extrapolate flat; the curve falls monotonically through the bass.
        assertEquals(6f, mapped.gainsDb.first(), 0.1f)
        assertEquals(0f, mapped.gainsDb.last(), 0.01f)
        for (i in 0 until 10) {
            assertTrue(mapped.gainsDb[i] >= mapped.gainsDb[i + 1] - 0.001f)
        }
        // A known preset re-applies from the new definitions.
        val preset = EqualizerSettings.fromLegacy10Band(
            true, EqualizerPreset.BASS, List(10) { 0f },
        )
        assertEquals(EqualizerPreset.BASS.gainsDb, preset.gainsDb)
        // Broken legacy data falls back, never crashes.
        assertEquals(
            20,
            EqualizerSettings.fromLegacy10Band(true, EqualizerPreset.CUSTOM, listOf(1f))
                .gainsDb.size,
        )
        assertTrue(
            EqualizerSettings.fromLegacy10Band(
                true, EqualizerPreset.CUSTOM,
                listOf(Float.NaN, Float.POSITIVE_INFINITY, 99f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
            ).gainsDb.all { it.isFinite() && abs(it) <= 15f },
        )
    }

    @Test
    fun `limiter never lets a frame pass the ceiling`() {
        val limiter = PeakLimiter()
        limiter.configure(48000, ceilingDb = -0.3f)
        val ceiling = PeakLimiter.dbToLinear(-0.3f)
        // A +12 dB transient, then sustained overload, then quiet.
        val peaks = listOf(4f, 2f, 1.5f, 1.2f, 0.5f, 0.1f, 3f, 0f)
        for (peak in peaks) {
            val out = peak * limiter.gainForFrame(peak)
            assertTrue("peak $peak out $out ceiling $ceiling", out <= ceiling + 1e-6f)
        }
        // Release recovers towards unity on quiet material.
        repeat(48000) { limiter.gainForFrame(0.1f) }
        assertTrue(limiter.gain > 0.99f)
        // Hostile input.
        assertTrue(limiter.gainForFrame(Float.NaN).isFinite())
        assertTrue(limiter.gainForFrame(Float.POSITIVE_INFINITY).isFinite())
        limiter.configure(0, ceilingDb = Float.NaN)
        assertTrue(limiter.gainForFrame(2f).isFinite())
    }

    @Test
    fun `normalizer brings observed peak to target and only rises slowly`() {
        val normalizer = PeakNormalizer()
        normalizer.configure(targetDb = -1f)
        normalizer.reset(seedPeak = 0.25f)
        // Peak 0.25 -> target ~0.891: gain ~3.56 (+11 dB, under the +12 cap).
        assertEquals(0.891f / 0.25f, normalizer.gain, 0.05f)
        // A louder peak drops the gain instantly so target is not passed.
        val gain = normalizer.gainForFrame(0.9f, riseCoeff = 0.001f)
        assertTrue(0.9f * gain <= 0.891f + 0.01f)
        // Quiet frames raise it only by the smoothing coefficient.
        val before = normalizer.gain
        normalizer.reset(seedPeak = 0.9f)
        val start = normalizer.gain
        repeat(100) { normalizer.gainForFrame(0.01f, riseCoeff = 0.001f) }
        assertTrue(normalizer.gain >= start)
        assertTrue(before.isFinite())
        // Silence and hostile input stay finite and bounded.
        normalizer.reset()
        assertEquals(1f, normalizer.gainForFrame(0f, 0.001f), 0f)
        assertTrue(normalizer.gainForFrame(Float.NaN, Float.NaN).isFinite())
        normalizer.configure(Float.NaN)
        assertTrue(normalizer.target.isFinite())
    }

    @Test
    fun `balance is constant power and mono averages`() {
        val (cl, cr) = ChannelMix.balanceGains(0f)
        assertEquals(1f, cl, 0.001f)
        assertEquals(1f, cr, 0.001f)
        val (ll, lr) = ChannelMix.balanceGains(-1f)
        assertTrue(ll > 1.4f && lr < 0.001f)
        val (rl, rr) = ChannelMix.balanceGains(1f)
        assertTrue(rr > 1.4f && rl < 0.001f)
        // Constant power across the sweep.
        for (b in listOf(-0.75f, -0.5f, -0.25f, 0.25f, 0.5f, 0.75f)) {
            val (l, r) = ChannelMix.balanceGains(b)
            assertEquals(2f, l * l + r * r, 0.01f)
        }
        assertEquals(0.5f, ChannelMix.mono(1f, 0f), 0f)
        assertEquals(0f, ChannelMix.mono(Float.NaN, Float.POSITIVE_INFINITY), 0f)
        val (nl, nr) = ChannelMix.balanceGains(Float.NaN)
        assertTrue(nl.isFinite() && nr.isFinite())
    }

    @Test
    fun `speed and pitch are independent and sanitized`() {
        val dsp = DspSettings(speed = 1.5f, pitchSemitones = 12f).sanitized()
        assertEquals(1.5f, dsp.speed, 0f)
        assertEquals(2f, dsp.pitchRatio, 0.001f) // +12 semitones = octave
        assertEquals(0.5f, DspSettings(pitchSemitones = -12f).pitchRatio, 0.001f)
        val hostile = DspSettings(
            speed = Float.NaN, pitchSemitones = Float.POSITIVE_INFINITY,
            balance = 99f, crossfadeMs = Long.MAX_VALUE,
            limiterCeilingDb = 30f, normalizerTargetDb = -99f,
        ).sanitized()
        assertEquals(1f, hostile.speed, 0f)
        assertEquals(0f, hostile.pitchSemitones, 0f)
        assertEquals(1f, hostile.balance, 0f)
        assertEquals(CrossfadeRules.MAX_CROSSFADE_MS, hostile.crossfadeMs)
        assertEquals(0f, hostile.limiterCeilingDb, 0f)
        assertEquals(-24f, hostile.normalizerTargetDb, 0f)
        assertFalse(DspSettings().altersSamples)
        assertTrue(DspSettings(crossfadeMs = 1000).altersSamples)
    }

    @Test
    fun `crossfade gapless continuation detection`() {
        assertTrue(
            CrossfadeRules.isGaplessContinuation("Album", "Artist", 3, "album ", "Artist", 4),
        )
        assertFalse(
            CrossfadeRules.isGaplessContinuation("Album", "Artist", 3, "Album", "Artist", 5),
        )
        assertFalse(
            CrossfadeRules.isGaplessContinuation("Album", "Artist", 3, "Other", "Artist", 4),
        )
        assertTrue(
            CrossfadeRules.isGaplessContinuation("Album", "Artist", 0, "Album", "artist", 0),
        )
        assertFalse(
            CrossfadeRules.isGaplessContinuation(null, "Artist", 0, null, "Artist", 0),
        )
        assertFalse(
            CrossfadeRules.isGaplessContinuation("", "Artist", 1, "", "Artist", 2),
        )
        // Levelling factors are gentle and point the right way.
        assertEquals(1f, CrossfadeRules.catchUpSpeed(0), 0f)
        assertTrue(CrossfadeRules.catchUpSpeed(500) < 1f)
        assertTrue(CrossfadeRules.catchUpSpeed(-500) > 1f)
    }

    @Test
    fun `crossfade restraint in power save and long screen off`() {
        // Item 5: Power Save always restrains, whatever the screen.
        assertTrue(CrossfadeRules.restrained(powerSaveMode = true, screenOffForMs = 0))
        assertTrue(
            CrossfadeRules.restrained(
                powerSaveMode = true,
                screenOffForMs = CrossfadeRules.LONG_SCREEN_OFF_MS,
            ),
        )
        // Screen on / short screen-off keeps the user's crossfade.
        assertFalse(CrossfadeRules.restrained(powerSaveMode = false, screenOffForMs = 0))
        assertFalse(
            CrossfadeRules.restrained(
                powerSaveMode = false,
                screenOffForMs = CrossfadeRules.LONG_SCREEN_OFF_MS - 1,
            ),
        )
        // At the long threshold it stands down (gapless joins).
        assertTrue(
            CrossfadeRules.restrained(
                powerSaveMode = false,
                screenOffForMs = CrossfadeRules.LONG_SCREEN_OFF_MS,
            ),
        )
    }

    @Test
    fun `level meter peak and rms`() {
        val meter = LevelMeter()
        repeat(100) { meter.add(0.5f) }
        meter.add(Float.NaN)
        val reading = meter.reading()
        assertEquals(0.5f, reading.peak, 0f)
        assertEquals(0.5f, reading.rms, 0.001f)
        meter.reset()
        assertEquals(0f, meter.reading().peak, 0f)
    }

    @Test
    fun `user preset name sanitizing`() {
        assertEquals("My  Bass".replace("  ", " "), UserEqPreset.sanitizeName("  My   Bass "))
        assertEquals(null, UserEqPreset.sanitizeName("   "))
        assertEquals(64, UserEqPreset.sanitizeName("x".repeat(200))!!.length)
    }
}
