package io.github.asterlywin.navora.player.api

import io.github.asterlywin.navora.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SmartShuffleTest {

    private fun track(id: Long, artist: String, album: String = "Alb-$artist") = Track(
        id = id, title = "T$id", artist = artist, album = album, albumArtist = artist,
        uri = "content://media/$id",
    )

    @Test
    fun `smart shuffle avoids same artist back to back`() {
        val tracks = (1L..12L).map { track(it, if (it % 2L == 0L) "Amy" else "Zed") }
        repeat(20) { seed ->
            val queue = QueueManager(Random(seed))
            queue.setQueue(tracks, 0)
            queue.setShuffle(true)
            val order = queue.queue
            assertEquals(tracks.size, order.size)
            assertEquals(tracks.map { it.id }.toSet(), order.map { it.id }.toSet())
            for (i in 1 until order.size) {
                assertTrue(
                    "seed $seed index $i: ${order[i - 1].artist} then ${order[i].artist}",
                    order[i].artist != order[i - 1].artist,
                )
            }
        }
    }

    @Test
    fun `single artist library still shuffles without losing tracks`() {
        val tracks = (1L..8L).map { track(it, "Solo") }
        val queue = QueueManager(Random(7))
        queue.setQueue(tracks, 2)
        queue.setShuffle(true)
        assertEquals(8, queue.queue.size)
        assertEquals(3L, queue.queue.first().id)
        queue.setShuffle(false)
        assertEquals(tracks.map { it.id }, queue.queue.map { it.id })
    }

    @Test
    fun `single artist single album large queue spreads in bounded time`() {
        // Regression: the album anti-repeat scan was O(n^2) here (~4 s at
        // n=10k on a fast JVM, far worse on the target phone).
        val tracks = (1L..20_000L).map { track(it, "Solo", album = "Only") }
        val queue = QueueManager(Random(42))
        val started = System.nanoTime()
        queue.setQueue(tracks, 0, shuffle = true)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertEquals(20_000, queue.queue.size)
        assertEquals(tracks.map { it.id }.toSet(), queue.queue.map { it.id }.toSet())
        assertTrue("spread took ${elapsedMs}ms", elapsedMs < 3_000)
    }

    @Test
    fun `toggling smart shuffle on re-spreads tail and keeps current`() {
        val tracks = (1L..10L).map { track(it, if (it % 2L == 0L) "Amy" else "Zed") }
        val queue = QueueManager(Random(3))
        queue.setSmartShuffle(false)
        queue.setQueue(tracks, 0)
        queue.setShuffle(true)
        val current = queue.current?.id
        queue.setSmartShuffle(true)
        assertEquals(current, queue.current?.id)
        assertEquals(10, queue.queue.size)
        assertTrue(queue.smartShuffle)
    }

    @Test
    fun `enabling smart shuffle mid queue shuffles upcoming tracks`() {
        // Aster: smart shuffle on, tracks still played in order —
        // the chip only flipped the preference while shuffle itself
        // stayed off.
        val tracks = (1L..12L).map {
            track(it, if (it % 2L == 0L) "Amy" else "Zed")
        }
        val queue = QueueManager(Random(11))
        queue.applySmartShufflePreference(false)
        queue.setQueue(tracks, 2)
        assertFalse(queue.shuffle)
        assertEquals(tracks.map { it.id }, queue.queue.map { it.id })
        queue.setSmartShuffle(true)
        assertTrue(queue.shuffle)
        assertTrue(queue.smartShuffleEffective)
        // Current track keeps playing; upcoming order is shuffled
        // anti-repeat, not the original order.
        assertEquals(3L, queue.current?.id)
        assertNotEquals(
            tracks.map { it.id }, queue.queue.map { it.id },
        )
        assertEquals(
            tracks.map { it.id }.toSet(),
            queue.queue.map { it.id }.toSet(),
        )
        for (i in 1 until queue.queue.size) {
            assertTrue(
                queue.queue[i].artist != queue.queue[i - 1].artist,
            )
        }
    }

    @Test
    fun `disabling smart shuffle keeps plain shuffle`() {
        val tracks = (1L..12L).map {
            track(it, if (it % 2L == 0L) "Amy" else "Zed")
        }
        val queue = QueueManager(Random(5))
        queue.setQueue(tracks, 0)
        queue.setSmartShuffle(true)
        assertTrue(queue.smartShuffleEffective)
        queue.setSmartShuffle(false)
        // Defined behaviour: plain shuffle continues; original
        // order returns only via the shuffle toggle.
        assertTrue(queue.shuffle)
        assertFalse(queue.smartShuffle)
        assertFalse(queue.smartShuffleEffective)
        assertEquals(1L, queue.current?.id)
        queue.setShuffle(false)
        assertEquals(tracks.map { it.id }, queue.queue.map { it.id })
    }

    @Test
    fun `preference apply and restore never enable shuffle`() {
        val tracks = (1L..8L).map { track(it, "Artist$it") }
        val queue = QueueManager(Random(2))
        queue.applySmartShufflePreference(false)
        queue.setQueue(tracks, 1)
        // Cold restore path: preference on, shuffle persisted off.
        queue.restore(
            tracks = tracks,
            originalTracks = tracks,
            currentIndex = 1,
            shuffle = false,
            repeat = RepeatMode.OFF,
        )
        queue.applySmartShufflePreference(true)
        assertTrue(queue.smartShuffle)
        assertFalse(queue.shuffle)
        assertEquals(tracks.map { it.id }, queue.queue.map { it.id })
        // Persisted shuffle on + smart on survives restore as-is.
        val shuffled = QueueManager(Random(2))
        shuffled.setQueue(tracks, 0, shuffle = true)
        val restored = QueueManager(Random(9))
        restored.restore(
            tracks = shuffled.queue,
            originalTracks = tracks,
            currentIndex = shuffled.currentIndex,
            shuffle = true,
            repeat = RepeatMode.OFF,
        )
        restored.applySmartShufflePreference(true)
        assertTrue(restored.smartShuffleEffective)
        assertEquals(
            shuffled.queue.map { it.id },
            restored.queue.map { it.id },
        )
    }
}
