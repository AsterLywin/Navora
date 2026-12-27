package io.github.asterlywin.navora.feature.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TagNumberValidationTest {

    @Test
    fun `blank is a deliberate clear, not invalid`() {
        assertEquals(TagNumberParse.Blank, parseTagNumber(""))
        assertEquals(TagNumberParse.Blank, parseTagNumber("   "))
        assertTrue(isValidTagNumber(""))
        assertEquals(0, tagNumberChange("", original = 2024))
        assertNull(tagNumberChange("", original = 0))
    }

    @Test
    fun `whole numbers parse, unchanged is no change`() {
        assertEquals(TagNumberParse.Value(2024), parseTagNumber("2024"))
        assertEquals(TagNumberParse.Value(3), parseTagNumber(" 03 "))
        assertEquals(TagNumberParse.Value(0), parseTagNumber("0"))
        assertEquals(2025, tagNumberChange("2025", original = 2024))
        assertNull(tagNumberChange("2024", original = 2024))
        assertEquals(0, tagNumberChange("0", original = 2024))
    }

    @Test
    fun `persian and arabic digits are read as numbers`() {
        assertEquals(TagNumberParse.Value(2024), parseTagNumber("۲۰۲۴"))
        assertEquals(TagNumberParse.Value(12), parseTagNumber("١٢"))
    }

    @Test
    fun `non-blank garbage is invalid, never silently unchanged`() {
        for (raw in listOf(
            "abc", "2024a", "a2024", "20.24", "2,024", "20 24",
            "-1", "+-3", "99999999999999999999",
        )) {
            assertEquals(raw, TagNumberParse.Invalid, parseTagNumber(raw))
            assertFalse(raw, isValidTagNumber(raw))
        }
    }

    @Test
    fun `out of stored range is invalid`() {
        assertEquals(TagNumberParse.Value(9_999), parseTagNumber("9999"))
        assertEquals(TagNumberParse.Invalid, parseTagNumber("10000"))
        assertEquals(TagNumberParse.Invalid, parseTagNumber("20245"))
    }
}
