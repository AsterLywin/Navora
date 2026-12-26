package io.github.asterlywin.navora.core.dspmath

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltinPresetsTest {

    private val builtins = EqualizerPreset.entries.filter {
        it != EqualizerPreset.CUSTOM && it != EqualizerPreset.USER
    }

    @Test
    fun `twenty four built in presets, twenty bands each, in range`() {
        assertEquals(24, builtins.size)
        for (preset in builtins) {
            assertEquals(preset.name, 20, preset.gainsDb.size)
            assertTrue(
                preset.name,
                preset.gainsDb.all {
                    it.isFinite() && it in -EqualizerSettings.MAX_GAIN_DB..
                        EqualizerSettings.MAX_GAIN_DB
                },
            )
        }
    }

    @Test
    fun `curves are distinct and matching round trips`() {
        assertEquals(builtins.size, builtins.map { it.gainsDb }.distinct().size)
        for (preset in builtins) {
            assertEquals(preset, EqualizerPreset.matching(preset.gainsDb))
            val applied = EqualizerSettings().withPreset(preset)
            assertEquals(preset, applied.preset)
            assertEquals(preset.gainsDb, applied.gainsDb)
            assertNull(applied.userPresetName)
        }
    }

    @Test
    fun `rename refuses blank and colliding names, keeps gains`() {
        val presets = listOf(
            UserEqPreset("Mine", List(20) { 1f }, preampDb = 2f),
            UserEqPreset("Other", List(20) { 0f }),
        )
        assertNull(UserPresetManager.rename(presets, "Mine", "  "))
        assertNull(UserPresetManager.rename(presets, "Mine", "other"))
        assertNull(UserPresetManager.rename(presets, "Missing", "New"))
        val renamed = UserPresetManager.rename(presets, "Mine", "  Renamed  ")!!
        assertEquals("Renamed", renamed[0].name)
        assertEquals(presets[0].gainsDb, renamed[0].gainsDb)
        assertEquals(2f, renamed[0].preampDb)
        assertEquals("Other", renamed[1].name)
    }
}
