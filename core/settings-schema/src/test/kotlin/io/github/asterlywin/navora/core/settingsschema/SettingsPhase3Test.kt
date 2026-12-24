package io.github.asterlywin.navora.core.settingsschema

import io.github.asterlywin.navora.core.dspmath.EqQuality
import io.github.asterlywin.navora.core.dspmath.EqualizerPreset
import io.github.asterlywin.navora.core.dspmath.UserEqPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsPhase3Test {

    @Test
    fun `phase 3 dsp round trip preserves everything`() {
        val user = UserEqPreset("باس من\tشب", List(20) { it * 0.5f - 5f }, preampDb = 3f)
        val settings = NavoraSettings(
            equalizer = NavoraSettings().equalizer
                .withUserPreset(user).copy(enabled = true, quality = EqQuality.ULTRA),
            eqPreampDb = 3f,
            eqQuality = EqQuality.ULTRA,
            eqUserPresetName = user.name,
            userEqPresets = listOf(user),
            limiterEnabled = true,
            limiterCeilingDb = -1.5f,
            normalizerEnabled = true,
            normalizerTargetDb = -3f,
            balance = -0.25f,
            mono = true,
            speed = 1.25f,
            pitchSemitones = -2f,
            crossfadeMs = 6_000L,
            bitPerfect = true,
        )
        val restored = NavoraSettings.fromMap(settings.toMap())
        assertEquals(settings, restored)
        assertEquals(settings.dsp, restored.dsp)
    }

    @Test
    fun `phase 1 ten band settings survive the upgrade`() {
        val legacy = mapOf(
            NavoraSettings.KEY_EQ_ENABLED to "true",
            NavoraSettings.KEY_EQ_PRESET to "CUSTOM",
            NavoraSettings.KEY_EQ_GAINS to "6,5,4,2,0,0,0,0,0,0",
        )
        val settings = NavoraSettings.fromMap(legacy)
        assertTrue(settings.equalizer.enabled)
        assertEquals(20, settings.equalizer.gainsDb.size)
        assertEquals(6f, settings.equalizer.gainsDb.first(), 0.1f)
        assertEquals(0f, settings.equalizer.gainsDb.last(), 0.01f)

        val legacyPreset = NavoraSettings.fromMap(
            legacy + (NavoraSettings.KEY_EQ_PRESET to "ROCK"),
        )
        assertEquals(EqualizerPreset.ROCK, legacyPreset.equalizer.preset)
        assertEquals(EqualizerPreset.ROCK.gainsDb, legacyPreset.equalizer.gainsDb)
    }

    @Test
    fun `hostile phase 3 values fall back safely`() {
        val settings = NavoraSettings.fromMap(
            mapOf(
                NavoraSettings.KEY_SPEED to "NaN",
                NavoraSettings.KEY_PITCH to "Infinity",
                NavoraSettings.KEY_BALANCE to "99",
                NavoraSettings.KEY_CROSSFADE_MS to "999999999",
                NavoraSettings.KEY_LIMITER_CEILING to "loud",
                NavoraSettings.KEY_USER_PRESETS to "broken\tline\n\t1,2\t3",
                NavoraSettings.KEY_EQ_QUALITY to "MEGA",
            ),
        )
        assertEquals(1f, settings.speed, 0f)
        assertEquals(0f, settings.pitchSemitones, 0f)
        assertEquals(1f, settings.balance, 0f)
        assertEquals(12_000L, settings.crossfadeMs)
        assertEquals(EqQuality.STANDARD, settings.eqQuality)
        assertTrue(settings.userEqPresets.isEmpty())
        assertTrue(settings.dsp.limiterCeilingDb.isFinite())
    }
}
