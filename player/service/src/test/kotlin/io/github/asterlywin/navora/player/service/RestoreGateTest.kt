package io.github.asterlywin.navora.player.service

import io.github.asterlywin.navora.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cold-command arbitration against an in-flight queue restore. */
class RestoreGateTest {

    @Test
    fun `deferred state commands run in arrival order on finish`() {
        val gate = RestoreGate()
        val generation = gate.begin()
        val ran = mutableListOf<String>()
        assertTrue(gate.defer { ran += "shuffle" })
        assertTrue(gate.defer { ran += "repeat" })
        assertTrue(gate.defer(playback = true) { ran += "next" })
        val finish = gate.finish(generation)!!
        assertFalse(finish.superseded)
        finish.actions.forEach { it() }
        assertEquals(listOf("shuffle", "repeat", "next"), ran)
        // Gate is closed afterwards: deferral is refused again.
        assertFalse(gate.defer { ran += "late" })
        assertFalse(gate.isRestoring)
    }

    @Test
    fun `pause during restore suppresses autoplay and playback actions only`() {
        val gate = RestoreGate()
        gate.requestPlay()
        val generation = gate.begin()
        // Play intent recorded before the restore started survives begin.
        assertTrue(gate.playIntent)
        val ran = mutableListOf<String>()
        gate.defer(playback = true) { ran += "next" }
        gate.defer { ran += "shuffle" }
        gate.suppressAutoplay(stop = false)
        assertFalse(gate.playIntent)
        assertTrue(gate.autoplaySuppressed)
        assertFalse(gate.stopRequested)
        val finish = gate.finish(generation)!!
        assertTrue(finish.autoplaySuppressed)
        finish.actions.forEach { it() }
        // Shuffle-then-pause still shuffles; next-then-pause does not play.
        assertEquals(listOf("shuffle"), ran)
    }

    @Test
    fun `stop during restore lands stopped and play after stop wins`() {
        val gate = RestoreGate()
        val generation = gate.begin()
        gate.suppressAutoplay(stop = true)
        assertTrue(gate.stopRequested)
        gate.requestPlay()
        assertTrue(gate.playIntent)
        assertFalse(gate.autoplaySuppressed)
        assertFalse(gate.stopRequested)
        assertTrue(gate.finish(generation)!!.playIntent)
    }

    @Test
    fun `clear during restore supersedes load and actions but not settled`() {
        val gate = RestoreGate()
        gate.requestPlay()
        val generation = gate.begin()
        val ran = mutableListOf<String>()
        gate.defer { ran += "shuffle" }
        gate.supersede()
        assertFalse(gate.isCurrent(generation))
        assertTrue(gate.isRestoring)
        // New commands no longer defer into the dead restore...
        assertFalse(gate.defer { ran += "late" })
        // ...but the widget handover still queues for finish.
        assertTrue(gate.deferSettled { ran += "settled" })
        val finish = gate.finish(generation)!!
        assertTrue(finish.superseded)
        assertFalse(finish.playIntent)
        assertTrue(finish.actions.isEmpty())
        finish.settled.forEach { it() }
        assertEquals(listOf("settled"), ran)
    }

    @Test
    fun `pause with no restore does not poison the next one`() {
        val gate = RestoreGate()
        gate.suppressAutoplay(stop = true)
        val generation = gate.begin()
        assertFalse(gate.autoplaySuppressed)
        assertFalse(gate.stopRequested)
        gate.finish(generation)
    }

    @Test
    fun `finish with a stale generation is refused`() {
        val gate = RestoreGate()
        val first = gate.begin()
        gate.finish(first)
        val second = gate.begin()
        assertNull(gate.finish(first))
        assertTrue(gate.isCurrent(second))
        gate.finish(second)
    }

    private fun track(id: Long) = Track(
        id = id,
        title = "t$id",
        artist = "a",
        album = "al",
        uri = "content://$id",
    )

    @Test
    fun `queue hash is stable per list and changes with ids and order`() {
        val cache = QueueHashCache()
        val queue = listOf(track(1), track(2), track(3))
        val hash = cache.hash(queue)
        // Same reference: cached value, no refold needed.
        assertEquals(hash, cache.hash(queue))
        // Equal ids in a new list fold to the same hash.
        assertEquals(hash, cache.hash(listOf(track(1), track(2), track(3))))
        // Order and membership both change it.
        assertTrue(hash != cache.hash(listOf(track(3), track(2), track(1))))
        assertTrue(hash != cache.hash(listOf(track(1), track(2))))
        assertEquals(0L, cache.hash(emptyList()))
    }
}
