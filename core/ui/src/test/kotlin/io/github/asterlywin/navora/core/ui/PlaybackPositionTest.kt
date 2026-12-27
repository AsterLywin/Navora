package io.github.asterlywin.navora.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackPositionTest {

    @Test
    fun `playing position advances from the tick anchor`() {
        assertEquals(
            10_250L,
            interpolatedPositionMs(10_000, 1_000, 1_250, true, 60_000),
        )
    }

    @Test
    fun `paused position holds and speed scales`() {
        assertEquals(
            10_000L,
            interpolatedPositionMs(10_000, 1_000, 9_000, false, 60_000),
        )
        assertEquals(
            10_500L,
            interpolatedPositionMs(10_000, 1_000, 1_250, true, 60_000, speed = 2f),
        )
    }

    @Test
    fun `position clamps to duration and never goes backwards`() {
        assertEquals(
            60_000L,
            interpolatedPositionMs(59_900, 1_000, 9_000, true, 60_000),
        )
        assertEquals(
            10_000L,
            interpolatedPositionMs(10_000, 2_000, 1_000, true, 60_000),
        )
        assertEquals(
            0L,
            interpolatedPositionMs(-5, 1_000, 1_000, false, 60_000),
        )
    }

    @Test
    fun `occurrence keys are stable under reorder and unique for duplicates`() {
        assertEquals(
            listOf("7#0", "9#0", "7#1"),
            occurrenceKeys(listOf(7L, 9L, 7L)),
        )
        // Removing the head must not renumber the survivors (index keys did).
        assertEquals(
            listOf("9#0", "7#0"),
            occurrenceKeys(listOf(9L, 7L)),
        )
    }

    @Test
    fun `anchor is sample time, not receipt time`() {
        // Sampled at uptime 1000, UI receives at 1080: interpolation
        // must include those 80ms instead of lagging them.
        assertEquals(1_000L, positionAnchorUptimeMs(1_000L, 1_080L))
        assertEquals(
            10_080L,
            interpolatedPositionMs(
                10_000L,
                positionAnchorUptimeMs(1_000L, 1_080L),
                1_080L,
                true,
                60_000L,
            ),
        )
    }

    @Test
    fun `elapsed whole seconds gates the time label`() {
        assertEquals(0L, elapsedWholeSeconds(-1L))
        assertEquals(0L, elapsedWholeSeconds(999L))
        assertEquals(1L, elapsedWholeSeconds(1_000L))
        assertEquals(1L, elapsedWholeSeconds(1_999L))
        assertEquals(3_661L, elapsedWholeSeconds(3_661_500L))
    }

    @Test
    fun `missing future or stale sample anchors at receipt`() {
        assertEquals(5_000L, positionAnchorUptimeMs(0L, 5_000L))
        assertEquals(5_000L, positionAnchorUptimeMs(6_000L, 5_000L))
        // Restored state sampled long ago must snap, not jump ahead.
        assertEquals(9_000L, positionAnchorUptimeMs(1_000L, 9_000L))
    }
}
