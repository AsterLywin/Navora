package io.github.asterlywin.navora.core.settingsschema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsDiffTest {

    @Test
    fun `changed and new keys are writes`() {
        val previous = mapOf("a" to "1", "b" to "2")
        val next = mapOf("a" to "1", "b" to "9", "c" to "3")
        val changes = diffSettings(previous, next)
        assertEquals(mapOf("b" to "9", "c" to "3"), changes.writes)
        assertEquals(emptySet<String>(), changes.deletions)
        assertFalse(changes.isEmpty)
        assertEquals(setOf("b", "c"), changes.keys)
    }

    @Test
    fun `clear-only change is a deletion and counts as a change`() {
        val previous = mapOf("a" to "1", "eq_user_preset_name" to "Mine")
        val next = mapOf("a" to "1")
        val changes = diffSettings(previous, next)
        assertEquals(emptyMap<String, String>(), changes.writes)
        assertEquals(setOf("eq_user_preset_name"), changes.deletions)
        // The regression: this used to read as "nothing changed", the
        // persisted key survived, and the value resurrected on restart.
        assertFalse(changes.isEmpty)
        assertEquals(setOf("eq_user_preset_name"), changes.keys)
    }

    @Test
    fun `identical maps diff to nothing`() {
        val map = mapOf("a" to "1", "b" to "2")
        assertTrue(diffSettings(map, map).isEmpty)
        assertTrue(diffSettings(emptyMap(), emptyMap()).isEmpty)
    }

    @Test
    fun `clearing every nullable setting deletes exactly its keys`() {
        val set = NavoraSettings(
            eqUserPresetName = "Mine",
            activeFileThemeId = "theme-1",
            dayFileThemeId = "theme-day",
            nightFileThemeId = "theme-night",
        )
        val cleared = set.copy(
            eqUserPresetName = null,
            activeFileThemeId = null,
            dayFileThemeId = null,
            nightFileThemeId = null,
        )
        val changes = diffSettings(set.toMap(), cleared.toMap())
        assertEquals(emptyMap<String, String>(), changes.writes)
        assertEquals(
            setOf(
                NavoraSettings.KEY_EQ_USER_PRESET,
                NavoraSettings.KEY_ACTIVE_FILE_THEME,
                NavoraSettings.KEY_DAY_FILE_THEME,
                NavoraSettings.KEY_NIGHT_FILE_THEME,
            ),
            changes.deletions,
        )
        // Applying the deletions to the persisted map (what
        // writeChangedKeys does on disk) reads back as cleared.
        val persisted = set.toMap().filterKeys { it !in changes.deletions }
        val restored = NavoraSettings.fromMap(persisted)
        assertNull(restored.eqUserPresetName)
        assertNull(restored.activeFileThemeId)
        assertNull(restored.dayFileThemeId)
        assertNull(restored.nightFileThemeId)
    }

    @Test
    fun `setting a nullable value writes it again after a clear`() {
        val cleared = NavoraSettings()
        val set = cleared.copy(eqUserPresetName = "Mine")
        val changes = diffSettings(cleared.toMap(), set.toMap())
        assertEquals(
            mapOf(NavoraSettings.KEY_EQ_USER_PRESET to "Mine"),
            changes.writes,
        )
        assertEquals(emptySet<String>(), changes.deletions)
    }
}
