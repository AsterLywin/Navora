package io.github.asterlywin.navora.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatDurationTest {

    @Test
    fun `under an hour is m colon ss with padded seconds`() {
        assertEquals("0:00", formatDuration(0L))
        assertEquals("0:09", formatDuration(9_000L))
        assertEquals("1:05", formatDuration(65_000L))
        assertEquals("9:59", formatDuration(599_999L))
        assertEquals("59:59", formatDuration(3_599_000L))
    }

    @Test
    fun `past an hour is h colon mm colon ss`() {
        assertEquals("1:00:00", formatDuration(3_600_000L))
        assertEquals("1:01:01", formatDuration(3_661_000L))
        assertEquals("12:34:56", formatDuration(45_296_000L))
        assertEquals("100:00:00", formatDuration(360_000_000L))
    }

    @Test
    fun `negative and sub-second values clamp and truncate`() {
        assertEquals("0:00", formatDuration(-5_000L))
        assertEquals("0:00", formatDuration(999L))
        assertEquals("0:01", formatDuration(1_999L))
    }

    @Test
    fun `digits stay Latin`() {
        // fa/en alike: callers never wrap this in localizedDigits.
        val text = formatDuration(3_661_000L)
        assertEquals(true, text.all { it in '0'..'9' || it == ':' })
    }
}
