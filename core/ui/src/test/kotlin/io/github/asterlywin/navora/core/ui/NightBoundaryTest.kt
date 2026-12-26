package io.github.asterlywin.navora.core.ui

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NightBoundaryTest {

    private fun at(hour: Int, minute: Int = 0, second: Int = 0): LocalDateTime =
        LocalDateTime.of(2026, 12, 26, hour, minute, second)

    @Test
    fun `night window wraps past midnight`() {
        assertTrue(NightBoundary.isNightAt(22, 22, 7))
        assertTrue(NightBoundary.isNightAt(23, 22, 7))
        assertTrue(NightBoundary.isNightAt(0, 22, 7))
        assertTrue(NightBoundary.isNightAt(6, 22, 7))
        assertFalse(NightBoundary.isNightAt(7, 22, 7))
        assertFalse(NightBoundary.isNightAt(21, 22, 7))
        assertFalse(NightBoundary.isNightAt(22, 22, 22)) // start == end: never
    }

    @Test
    fun `delay goes to the next boundary, not a poll interval`() {
        // 21:30 -> night starts 22:00, 30 minutes away.
        assertEquals(
            30 * 60_000L,
            NightBoundary.millisUntilNextBoundary(at(21, 30), true, 22, 7),
        )
        // 23:00 -> night ends 07:00 tomorrow, 8 hours away.
        assertEquals(
            8 * 3_600_000L,
            NightBoundary.millisUntilNextBoundary(at(23), true, 22, 7),
        )
        // 06:59:30 -> ends in 30 seconds.
        assertEquals(
            30_000L,
            NightBoundary.millisUntilNextBoundary(at(6, 59, 30), true, 22, 7),
        )
        // Exactly on a boundary: strictly after, so the following one.
        assertEquals(
            9 * 3_600_000L,
            NightBoundary.millisUntilNextBoundary(at(22), true, 22, 7),
        )
    }

    @Test
    fun `disabled or empty schedule has no boundary`() {
        assertNull(NightBoundary.millisUntilNextBoundary(at(21), false, 22, 7))
        assertNull(NightBoundary.millisUntilNextBoundary(at(21), true, 7, 7))
    }

    @Test
    fun `non wrapping window also flips both ways`() {
        // Night 01:00..05:00 (no wrap).
        assertEquals(
            3_600_000L,
            NightBoundary.millisUntilNextBoundary(at(0), true, 1, 5),
        )
        assertEquals(
            2 * 3_600_000L,
            NightBoundary.millisUntilNextBoundary(at(3), true, 1, 5),
        )
        assertTrue(NightBoundary.isNightAt(3, 1, 5))
        assertFalse(NightBoundary.isNightAt(5, 1, 5))
    }
}
