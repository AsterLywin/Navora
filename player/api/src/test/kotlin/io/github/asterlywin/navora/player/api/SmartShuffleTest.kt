package io.github.asterlywin.navora.player.api

import io.github.asterlywin.navora.core.model.Track
import org.junit.Assert.assertEquals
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
}
