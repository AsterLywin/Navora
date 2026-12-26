package io.github.asterlywin.navora

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsStoreTest {

    @Test
    fun `only changed keys are written`() {
        val previous = mapOf("a" to "1", "b" to "2", "c" to "3")
        val next = mapOf("a" to "1", "b" to "9", "c" to "3", "d" to "4")
        assertEquals(mapOf("b" to "9", "d" to "4"), changedSettingKeys(previous, next))
        assertEquals(emptyMap<String, String>(), changedSettingKeys(next, next))
    }

    @Test
    fun `critical keys persist on the short debounce`() {
        assertEquals(
            CRITICAL_PERSIST_DEBOUNCE_MS,
            persistDebounceMs(setOf("auto_close_idle_minutes")),
        )
        assertEquals(
            CRITICAL_PERSIST_DEBOUNCE_MS,
            persistDebounceMs(setOf("eq_gains", "show_library_in_auto")),
        )
        assertEquals(
            PERSIST_DEBOUNCE_MS,
            persistDebounceMs(setOf("eq_gains", "speed")),
        )
        assertEquals(PERSIST_DEBOUNCE_MS, persistDebounceMs(emptySet()))
        assertTrue(isCriticalSettingKey("start_action"))
        assertTrue(!isCriticalSettingKey("eq_gains"))
    }
}
