package io.github.asterlywin.navora.core.settingsschema

import io.github.asterlywin.navora.core.dspmath.EqualizerPreset
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTest {

    @Test
    fun `map round trip preserves everything`() {
        val settings = NavoraSettings(
            themeMode = ThemeMode.LIGHT,
            accent = AccentColor.BLUE,
            language = AppLanguage.PERSIAN,
            equalizer = NavoraSettings().equalizer
                .withPreset(EqualizerPreset.ROCK).copy(enabled = true),
            replayGainMode = ReplayGainMode.ALBUM,
            replayGainPreampDb = 3f,
            replayGainPreventClipping = false,
            excludedFolders = setOf("Music/Trash", "Recordings"),
            resumeOnStart = false,
            sleepTimerMinutes = 30,
        )
        assertEquals(settings, NavoraSettings.fromMap(settings.toMap()))
    }

    @Test
    fun `broken values fall back to defaults`() {
        val settings = NavoraSettings.fromMap(
            mapOf(
                NavoraSettings.KEY_THEME_MODE to "NEON",
                NavoraSettings.KEY_EQ_GAINS to "1,2,3",
                NavoraSettings.KEY_RG_PREAMP to "loud",
                NavoraSettings.KEY_SLEEP_MINUTES to "-5",
            ),
        )
        assertEquals(ThemeMode.DARK, settings.themeMode)
        assertEquals(10, settings.equalizer.gainsDb.size)
        assertEquals(0f, settings.replayGainPreampDb, 0f)
        assertEquals(0, settings.sleepTimerMinutes)
    }


    @Test
    fun `nan and infinity settings fall back instead of crashing sliders`() {
        val settings = NavoraSettings.fromMap(
            mapOf(
                NavoraSettings.KEY_RG_PREAMP to "NaN",
                NavoraSettings.KEY_EQ_GAINS to "NaN,Infinity,1,1,1,1,1,1,1,1",
            ),
        )
        assertEquals(0f, settings.replayGainPreampDb, 0f)
        assertTrue(settings.equalizer.gainsDb.all { it.isFinite() })
    }

}
