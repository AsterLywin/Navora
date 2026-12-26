package io.github.asterlywin.navora.core.settingsschema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Half-fix batch D settings: EQ auto-by-genre, ReplayGain analysis,
 * play-count threshold, scrobbling (audit 12/18/19).
 */
class SettingsBatchDTest {

    @Test
    fun `batch d fields round trip through the flat map`() {
        val settings = NavoraSettings(
            eqAutoByGenre = true,
            replayGainAnalyze = true,
            playCountThresholdSeconds = 45,
            scrobbleEnabled = true,
        )
        val restored = NavoraSettings.fromMap(settings.toMap())
        assertTrue(restored.eqAutoByGenre)
        assertTrue(restored.replayGainAnalyze)
        assertEquals(45, restored.playCountThresholdSeconds)
        assertTrue(restored.scrobbleEnabled)
        // DSP aggregate mirrors the two DSP toggles.
        assertTrue(restored.dsp.eqAutoByGenre)
        assertTrue(restored.dsp.replayGainAnalyze)
    }

    @Test
    fun `defaults are off and threshold clamps`() {
        val defaults = NavoraSettings.fromMap(emptyMap())
        assertFalse(defaults.eqAutoByGenre)
        assertFalse(defaults.replayGainAnalyze)
        assertFalse(defaults.scrobbleEnabled)
        assertEquals(30, defaults.playCountThresholdSeconds)
        assertEquals(
            600,
            NavoraSettings.fromMap(
                mapOf("play_count_threshold_seconds" to "99999"),
            ).playCountThresholdSeconds,
        )
        assertEquals(
            1,
            NavoraSettings.fromMap(
                mapOf("play_count_threshold_seconds" to "0"),
            ).playCountThresholdSeconds,
        )
    }
}
