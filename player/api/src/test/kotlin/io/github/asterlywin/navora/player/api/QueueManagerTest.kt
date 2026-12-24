package io.github.asterlywin.navora.player.api

import io.github.asterlywin.navora.core.model.Track
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueManagerTest {

    private fun track(id: Long) = Track(
        id = id,
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        uri = "content://media/$id",
    )

    private fun manager(count: Int = 5): QueueManager =
        QueueManager(Random(42)).also {
            it.setQueue((1..count).map { id -> track(id.toLong()) }, startIndex = 0)
        }

    @Test
    fun `advance stops at the end with repeat off`() {
        val q = manager(2)
        assertEquals(2L, q.advanceOnEnded()?.id)
        assertNull(q.advanceOnEnded())
    }

    @Test
    fun `repeat all wraps and repeat one stays`() {
        val q = manager(2)
        q.repeat = RepeatMode.ALL
        q.advanceOnEnded()
        assertEquals(1L, q.advanceOnEnded()?.id)

        q.repeat = RepeatMode.ONE
        assertEquals(1L, q.advanceOnEnded()?.id)
        // But the user's next button is not trapped by repeat-one.
        assertEquals(2L, q.next()?.id)
    }

    @Test
    fun `shuffle keeps current first and unshuffle restores order`() {
        val q = manager(10)
        q.seekToIndex(3)
        val currentId = q.current?.id
        q.setShuffle(true)
        assertEquals(currentId, q.queue.first().id)
        assertEquals(currentId, q.current?.id)
        assertEquals((1L..10L).toSet(), q.queue.map { it.id }.toSet())

        q.setShuffle(false)
        assertEquals((1L..10L).toList(), q.queue.map { it.id })
        assertEquals(currentId, q.current?.id)
    }

    @Test
    fun `play next inserts after current`() {
        val q = manager(3)
        q.playNext(track(99))
        assertEquals(listOf(1L, 99L, 2L, 3L), q.queue.map { it.id })
        assertEquals(1L, q.current?.id)
    }

    @Test
    fun `remove current moves to the following track`() {
        val q = manager(3)
        q.seekToIndex(1)
        q.removeAt(1)
        assertEquals(listOf(1L, 3L), q.queue.map { it.id })
        assertEquals(3L, q.current?.id)
    }

    @Test
    fun `move keeps current track`() {
        val q = manager(4)
        q.seekToIndex(2)
        q.move(0, 3)
        assertEquals(listOf(2L, 3L, 4L, 1L), q.queue.map { it.id })
        assertEquals(3L, q.current?.id)
        assertEquals(1, q.currentIndex)
    }

    @Test
    fun `restore brings back shuffle and original order`() {
        val q = manager(6)
        q.seekToIndex(2)
        q.setShuffle(true)
        val shuffled = q.queue
        val original = q.originalQueue

        val restored = QueueManager(Random(1))
        restored.restore(shuffled, original, q.currentIndex, shuffle = true, repeat = RepeatMode.ALL)
        assertEquals(shuffled.map { it.id }, restored.queue.map { it.id })
        assertTrue(restored.shuffle)
        restored.setShuffle(false)
        assertEquals(original.map { it.id }, restored.queue.map { it.id })
    }

    @Test
    fun `empty queue is safe`() {
        val q = QueueManager()
        assertNull(q.advanceOnEnded())
        assertNull(q.next())
        assertNull(q.previous())
        q.playNext(track(7))
        assertEquals(7L, q.current?.id)
    }
}
