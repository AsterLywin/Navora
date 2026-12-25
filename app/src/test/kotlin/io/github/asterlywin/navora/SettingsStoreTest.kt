package io.github.asterlywin.navora

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsStoreTest {

    @Test
    fun `only changed keys are written`() {
        val previous = mapOf("a" to "1", "b" to "2", "c" to "3")
        val next = mapOf("a" to "1", "b" to "9", "c" to "3", "d" to "4")
        assertEquals(mapOf("b" to "9", "d" to "4"), changedSettingKeys(previous, next))
        assertEquals(emptyMap<String, String>(), changedSettingKeys(next, next))
    }
}
