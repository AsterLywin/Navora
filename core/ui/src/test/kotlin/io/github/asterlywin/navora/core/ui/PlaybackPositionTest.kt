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
    fun `poll correction jitter never un-lights a karaoke word`() {
        // Aster: the word turned red, reverted, then red again.
        // Word boundary at 10_200: interpolation crosses it, the
        // next 500ms poll corrects backwards below it, then
        // interpolation crosses again. The shown position (and so
        // the lit-word count, a pure function of position) must be
        // monotonic through the jitter.
        val monotonic = MonotonicPosition()
        val candidates = listOf(
            10_000L, 10_100L, 10_220L, // interpolation crosses boundary
            10_140L, 10_180L, // poll correction steps back, re-advance
            10_260L, 10_500L,
        )
        val shown = candidates.map {
            monotonic.next(it, isPlaying = true, resetKey = 7L)
        }
        assertEquals(
            listOf(10_000L, 10_100L, 10_220L, 10_220L, 10_220L, 10_260L, 10_500L),
            shown,
        )
        val lit = shown.map { if (it >= 10_200L) 2 else 1 }
        assertEquals(lit.sorted(), lit)
    }

    @Test
    fun `real seek back pause and track change still snap`() {
        val monotonic = MonotonicPosition()
        assertEquals(30_000L, monotonic.next(30_000L, true, 7L))
        // 10s-back button: far beyond jitter, snaps immediately.
        assertEquals(20_000L, monotonic.next(20_000L, true, 7L))
        // Small backward seek while paused snaps (no interpolation).
        assertEquals(19_800L, monotonic.next(19_800L, false, 7L))
        // Track change snaps even to a smaller position.
        assertEquals(0L, monotonic.next(0L, true, 8L))
        // Forward seek while playing is immediate.
        assertEquals(45_000L, monotonic.next(45_000L, true, 8L))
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
