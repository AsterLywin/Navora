package io.github.asterlywin.navora.player.service

import androidx.media3.common.PlaybackException
import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.EqualizerPreset
import io.github.asterlywin.navora.core.dspmath.EqualizerSettings
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hardware-offload eligibility: pure decision, no player involved. */
class AudioOffloadPolicyTest {

    private fun eligible(
        dsp: DspSettings = DspSettings(),
        manualEnabled: Boolean = false,
        manualMs: Long = 0L,
        latched: Boolean = false,
    ): Boolean = AudioOffloadPolicy.isEligible(dsp, manualEnabled, manualMs, latched)

    @Test
    fun `all DSP off is eligible`() {
        assertTrue(eligible())
    }

    @Test
    fun `enabled but flat EQ is eligible, audible EQ is not`() {
        assertTrue(
            eligible(DspSettings(equalizer = EqualizerSettings(enabled = true))),
        )
        assertFalse(
            eligible(
                DspSettings(
                    equalizer = EqualizerSettings(enabled = true)
                        .withPreset(EqualizerPreset.ROCK),
                ),
            ),
        )
        assertFalse(
            eligible(
                DspSettings(
                    equalizer = EqualizerSettings(enabled = true, preampDb = 3f),
                ),
            ),
        )
        // A stored curve with the EQ switched off alters nothing.
        assertTrue(
            eligible(
                DspSettings(
                    equalizer = EqualizerSettings(enabled = false)
                        .withPreset(EqualizerPreset.ROCK),
                ),
            ),
        )
    }

    @Test
    fun `every sample altering stage blocks offload`() {
        assertFalse(eligible(DspSettings(replayGainMode = ReplayGainMode.TRACK)))
        assertFalse(eligible(DspSettings(replayGainMode = ReplayGainMode.ALBUM)))
        assertFalse(eligible(DspSettings(limiterEnabled = true)))
        assertFalse(eligible(DspSettings(normalizerEnabled = true)))
        assertFalse(eligible(DspSettings(balance = 0.5f)))
        assertFalse(eligible(DspSettings(mono = true)))
        assertFalse(eligible(DspSettings(speed = 1.25f)))
        assertFalse(eligible(DspSettings(speed = 0.75f)))
        assertFalse(eligible(DspSettings(pitchSemitones = 2f)))
        assertFalse(eligible(DspSettings(pitchSemitones = -2f)))
        assertFalse(eligible(DspSettings(crossfadeMs = 3_000L)))
    }

    @Test
    fun `manual crossfade blocks only when enabled with a length`() {
        assertFalse(eligible(manualEnabled = true, manualMs = 3_000L))
        assertTrue(eligible(manualEnabled = true, manualMs = 0L))
        assertTrue(eligible(manualEnabled = false, manualMs = 3_000L))
    }

    @Test
    fun `bit perfect and genre EQ keep the DSP player`() {
        assertFalse(eligible(DspSettings(bitPerfect = true)))
        assertFalse(eligible(DspSettings(eqAutoByGenre = true)))
    }

    @Test
    fun `fallback latch blocks until cleared`() {
        assertFalse(eligible(latched = true))
    }

    @Test
    fun `non finite values sanitize back to eligible`() {
        assertTrue(eligible(DspSettings(speed = Float.NaN)))
        assertTrue(eligible(DspSettings(balance = Float.NaN)))
        assertTrue(eligible(DspSettings(pitchSemitones = Float.NaN)))
    }

    @Test
    fun `only offload scheduling errors fall back`() {
        assertTrue(
            AudioOffloadPolicy.shouldFallback(
                PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED,
            ),
        )
        assertTrue(
            AudioOffloadPolicy.shouldFallback(
                PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED,
            ),
        )
        assertFalse(
            AudioOffloadPolicy.shouldFallback(
                PlaybackException.ERROR_CODE_DECODING_FAILED,
            ),
        )
        assertFalse(
            AudioOffloadPolicy.shouldFallback(
                PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
            ),
        )
        assertFalse(
            AudioOffloadPolicy.shouldFallback(
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            ),
        )
    }
}
