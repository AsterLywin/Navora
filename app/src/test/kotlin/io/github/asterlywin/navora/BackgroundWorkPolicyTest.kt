package io.github.asterlywin.navora

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Item 4 deferral rules: ReplayGain decoding only while charging or
 * idle, automatic scans delayed after playback starts and deferred
 * while buffering. Pure policy; the wiring lives in NavoraApp.
 */
class BackgroundWorkPolicyTest {

    @Test
    fun `replaygain decode waits while playing unplugged`() {
        assertFalse(
            BackgroundWorkPolicy.replayGainMayRun(
                charging = false, playWhenReady = true, isBuffering = false,
            ),
        )
        assertFalse(
            BackgroundWorkPolicy.replayGainMayRun(
                charging = false, playWhenReady = true, isBuffering = true,
            ),
        )
    }

    @Test
    fun `replaygain decode runs while charging or idle`() {
        // Charging: even mid-playback.
        assertTrue(
            BackgroundWorkPolicy.replayGainMayRun(
                charging = true, playWhenReady = true, isBuffering = false,
            ),
        )
        // Idle/paused unplugged.
        assertTrue(
            BackgroundWorkPolicy.replayGainMayRun(
                charging = false, playWhenReady = false, isBuffering = false,
            ),
        )
        // Buffering towards play is not idle, even if playWhenReady
        // has not flipped yet in the published state.
        assertFalse(
            BackgroundWorkPolicy.replayGainMayRun(
                charging = false, playWhenReady = false, isBuffering = true,
            ),
        )
    }

    @Test
    fun `automatic scan defers while buffering`() {
        assertEquals(
            BackgroundWorkPolicy.SCAN_DEFER_POLL_MS,
            BackgroundWorkPolicy.scanWaitMs(
                playWhenReady = true,
                isBuffering = true,
                playbackStartedAtMs = 1_000L,
                nowMs = 1_000_000L,
            ),
        )
    }

    @Test
    fun `automatic scan waits out the first seconds of playback`() {
        val started = 10_000L
        assertEquals(
            BackgroundWorkPolicy.SCAN_DELAY_AFTER_PLAYBACK_START_MS,
            BackgroundWorkPolicy.scanWaitMs(
                playWhenReady = true,
                isBuffering = false,
                playbackStartedAtMs = started,
                nowMs = started,
            ),
        )
        assertEquals(
            BackgroundWorkPolicy.SCAN_DELAY_AFTER_PLAYBACK_START_MS - 2_000L,
            BackgroundWorkPolicy.scanWaitMs(
                playWhenReady = true,
                isBuffering = false,
                playbackStartedAtMs = started,
                nowMs = started + 2_000L,
            ),
        )
        // Window over: run now.
        assertEquals(
            0L,
            BackgroundWorkPolicy.scanWaitMs(
                playWhenReady = true,
                isBuffering = false,
                playbackStartedAtMs = started,
                nowMs = started +
                    BackgroundWorkPolicy.SCAN_DELAY_AFTER_PLAYBACK_START_MS,
            ),
        )
    }

    @Test
    fun `automatic scan runs at once when not playing`() {
        assertEquals(
            0L,
            BackgroundWorkPolicy.scanWaitMs(
                playWhenReady = false,
                isBuffering = false,
                playbackStartedAtMs = 10_000L,
                nowMs = 10_000L,
            ),
        )
    }

    @Test
    fun `unknown playback start counts as just started`() {
        assertEquals(
            BackgroundWorkPolicy.SCAN_DELAY_AFTER_PLAYBACK_START_MS,
            BackgroundWorkPolicy.scanWaitMs(
                playWhenReady = true,
                isBuffering = false,
                playbackStartedAtMs = 0L,
                nowMs = 500_000L,
            ),
        )
    }
}
