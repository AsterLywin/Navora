package io.github.asterlywin.navora.player.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Background ticker cost policy: full-rate position publish only
 * with a foreground UI subscriber, periodic persist every 20s,
 * auto-bookmark writes only after a 10s move (pause/close force).
 */
class TickerPolicyTest {

    @Test
    fun `position publishes at full rate only with a UI subscriber`() {
        assertTrue(TickerPolicy.shouldPublishPosition(true, 0L))
        assertTrue(TickerPolicy.shouldPublishPosition(true, 500L))
        assertFalse(TickerPolicy.shouldPublishPosition(false, 0L))
        assertFalse(TickerPolicy.shouldPublishPosition(false, 4_999L))
        assertTrue(TickerPolicy.shouldPublishPosition(false, 5_000L))
        assertTrue(TickerPolicy.shouldPublishPosition(false, 60_000L))
    }

    @Test
    fun `periodic persist is due every 20 seconds of playing`() {
        assertFalse(TickerPolicy.shouldPersistPeriodically(0L))
        assertFalse(TickerPolicy.shouldPersistPeriodically(19_999L))
        assertTrue(TickerPolicy.shouldPersistPeriodically(20_000L))
        assertTrue(TickerPolicy.PERSIST_INTERVAL_MS in 15_000L..30_000L)
    }

    @Test
    fun `auto bookmark writes only after a 10 second move`() {
        // Nothing saved yet this session.
        assertTrue(
            TickerPolicy.shouldSaveAutoBookmark(null, 0L, 7L, 30_000L, false),
        )
        // Same track, small move either way: skip the delete+insert.
        assertFalse(
            TickerPolicy.shouldSaveAutoBookmark(7L, 30_000L, 7L, 39_999L, false),
        )
        assertFalse(
            TickerPolicy.shouldSaveAutoBookmark(7L, 30_000L, 7L, 20_001L, false),
        )
        // 10s moved (forward, or a seek back): write.
        assertTrue(
            TickerPolicy.shouldSaveAutoBookmark(7L, 30_000L, 7L, 40_000L, false),
        )
        assertTrue(
            TickerPolicy.shouldSaveAutoBookmark(7L, 30_000L, 7L, 20_000L, false),
        )
        // A different track always writes; pause/close force always.
        assertTrue(
            TickerPolicy.shouldSaveAutoBookmark(7L, 30_000L, 8L, 30_000L, false),
        )
        assertTrue(
            TickerPolicy.shouldSaveAutoBookmark(7L, 30_000L, 7L, 30_100L, true),
        )
    }

    @Test
    fun `UI subscriber refcount never goes negative`() {
        val before = PlaybackBus.uiSubscriberCount.value
        PlaybackBus.acquireUiSubscriber()
        PlaybackBus.acquireUiSubscriber()
        assertEquals(before + 2, PlaybackBus.uiSubscriberCount.value)
        PlaybackBus.releaseUiSubscriber()
        assertEquals(before + 1, PlaybackBus.uiSubscriberCount.value)
        PlaybackBus.releaseUiSubscriber()
        assertEquals(before, PlaybackBus.uiSubscriberCount.value)
        if (before == 0) {
            // An unmatched release must not drive the count negative
            // (that would silence the full-rate publish forever).
            PlaybackBus.releaseUiSubscriber()
            assertEquals(0, PlaybackBus.uiSubscriberCount.value)
        }
    }
}
