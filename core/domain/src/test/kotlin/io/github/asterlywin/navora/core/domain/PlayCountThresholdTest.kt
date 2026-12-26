package io.github.asterlywin.navora.core.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Configurable play-count threshold (audit 18). */
class PlayCountThresholdTest {

    @Test
    fun `custom threshold is honoured`() {
        assertFalse(
            PlaybackStatsPolicy.countsAsPlay(
                20_000, 200_000, completed = false, thresholdSeconds = 45,
            ),
        )
        assertTrue(
            PlaybackStatsPolicy.countsAsPlay(
                45_000, 200_000, completed = false, thresholdSeconds = 45,
            ),
        )
        assertTrue(
            PlaybackStatsPolicy.countsAsPlay(
                10_000, 200_000, completed = false, thresholdSeconds = 10,
            ),
        )
    }

    @Test
    fun `short track still counts at half duration`() {
        assertTrue(
            PlaybackStatsPolicy.countsAsPlay(
                15_000, 30_000, completed = false, thresholdSeconds = 60,
            ),
        )
        assertFalse(
            PlaybackStatsPolicy.countsAsPlay(
                14_000, 30_000, completed = false, thresholdSeconds = 60,
            ),
        )
    }

    @Test
    fun `default threshold unchanged`() {
        assertTrue(
            PlaybackStatsPolicy.countsAsPlay(30_000, 200_000, false),
        )
        assertFalse(
            PlaybackStatsPolicy.countsAsPlay(29_999, 200_000, false),
        )
    }
}
