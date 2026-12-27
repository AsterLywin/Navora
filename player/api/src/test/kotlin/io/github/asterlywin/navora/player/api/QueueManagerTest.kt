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

    private fun track(id: Long, artist: String, album: String, playCount: Int = 0) = Track(
        id = id,
        title = "Song $id",
        artist = artist,
        album = album,
        uri = "content://media/$id",
        playCount = playCount,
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
    fun `playQueue shuffle keeps start first and preserves original order`() {
        val q = QueueManager(Random(7))
        q.setQueue((1..20).map { track(it.toLong(), "Artist ${it % 5}", "Album $it") },
            startIndex = 6, shuffle = true)
        assertTrue(q.shuffle)
        assertEquals(7L, q.current?.id)
        assertEquals(7L, q.queue.first().id)
        assertEquals(0, q.currentIndex)
        assertEquals((1L..20L).toList(), q.originalQueue.map { it.id })
        assertEquals((1L..20L).toSet(), q.queue.map { it.id }.toSet())

        q.setShuffle(false)
        assertEquals((1L..20L).toList(), q.queue.map { it.id })
        assertEquals(7L, q.current?.id)
        assertEquals(6, q.currentIndex)
    }

    @Test
    fun `smart shuffle spreads artists on a large queue`() {
        val tracks = (1..600).map {
            track(it.toLong(), "Artist ${it % 12}", "Album ${it % 40}",
                playCount = it % 7)
        }
        val started = System.nanoTime()
        val q = QueueManager(Random(99))
        q.setQueue(tracks, startIndex = 0, shuffle = true)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        // O(n log n) sanity: 600 tracks must spread effectively instantly;
        // the old O(n^2) rescan+sort was orders of magnitude slower.
        assertTrue("spread took ${'$'}elapsedMs ms", elapsedMs < 2_000)
        assertEquals(600, q.queue.size)
        assertEquals(tracks.map { it.id }.toSet(), q.queue.map { it.id }.toSet())
        // Anti-repeat: with 12 balanced artists, no back-to-back repeats.
        val artists = q.queue.map { it.artist }
        assertTrue(
            "back-to-back artist repeat",
            artists.zipWithNext().none { (a, b) -> a == b },
        )
    }

    @Test
    fun `smart shuffle is deterministic for a seed and prefers least played`() {
        val tracks = (1..60).map {
            track(it.toLong(), "Artist ${it % 6}", "Album $it",
                playCount = if (it <= 30) 0 else 50)
        }
        val a = QueueManager(Random(5)).also { it.setQueue(tracks, 0, shuffle = true) }
        val b = QueueManager(Random(5)).also { it.setQueue(tracks, 0, shuffle = true) }
        assertEquals(a.queue.map { it.id }, b.queue.map { it.id })
        // Least-played half dominates the first half of the queue.
        val firstHalfLeast = a.queue.take(30).count { it.playCount == 0 }
        assertTrue("least-played not preferred: $firstHalfLeast", firstHalfLeast >= 20)
    }

    @Test
    fun `duplicate occurrence survives move remove and unshuffle`() {
        // Same id twice: occurrences are distinct positions.
        val dup = track(1)
        val q = QueueManager(Random(3))
        q.setQueue(listOf(dup, track(2), dup, track(3), dup), startIndex = 2)
        assertEquals(2, q.currentIndex)

        // Move an item across the current duplicate: arithmetic tracking.
        q.move(0, 4)
        assertEquals(listOf(2L, 1L, 3L, 1L, 1L), q.queue.map { it.id })
        assertEquals(1, q.currentIndex)

        // Removing the first copy keeps the playing (second) copy current.
        val q2 = QueueManager(Random(3))
        q2.setQueue(listOf(dup, track(2), dup, track(3)), startIndex = 2)
        q2.removeAt(0)
        assertEquals(listOf(2L, 1L, 3L), q2.queue.map { it.id })
        assertEquals(1, q2.currentIndex)
        assertEquals(listOf(2L, 1L, 3L), q2.originalQueue.map { it.id })

        // Unshuffle lands on the same occurrence that was playing shuffled.
        val q3 = QueueManager(Random(11))
        q3.setQueue(
            listOf(dup, track(2), dup, track(3), track(4), dup),
            startIndex = 0,
        )
        q3.setShuffle(true)
        // Advance to the second copy of id 1 in shuffled order.
        val secondCopy = q3.queue.withIndex()
            .filter { it.value.id == 1L }[1].index
        q3.seekToIndex(secondCopy)
        q3.setShuffle(false)
        assertEquals(listOf(1L, 2L, 1L, 3L, 4L, 1L), q3.queue.map { it.id })
        assertEquals(2, q3.currentIndex)
    }

    @Test
    fun `error skip policy is bounded by queue size and cap`() {
        assertTrue(PlaybackErrorPolicy.shouldAutoSkip(0, 5, hasNext = true))
        assertTrue(PlaybackErrorPolicy.shouldAutoSkip(4, 5, hasNext = true))
        assertTrue(!PlaybackErrorPolicy.shouldAutoSkip(5, 5, hasNext = true))
        assertTrue(!PlaybackErrorPolicy.shouldAutoSkip(0, 5, hasNext = false))
        assertTrue(!PlaybackErrorPolicy.shouldAutoSkip(0, 0, hasNext = true))
        // Large queue: hard cap wins.
        assertEquals(10, PlaybackErrorPolicy.maxConsecutiveSkips(10_000))
        assertTrue(!PlaybackErrorPolicy.shouldAutoSkip(10, 10_000, hasNext = true))
    }

    @Test
    fun `updateRating refreshes every queued copy and clamps`() {
        val q = QueueManager()
        q.setQueue(listOf(track(1), track(2), track(1)), startIndex = 0)
        q.updateRating(1, 4)
        assertEquals(listOf(4, 0, 4), q.queue.map { it.rating })
        assertEquals(listOf(4, 0, 4), q.originalQueue.map { it.rating })
        q.updateRating(1, 99)
        assertEquals(5, q.current?.rating)
        q.updateRating(1, 0)
        assertEquals(0, q.current?.rating)
    }

    @Test
    fun `updateReplayGain fills untagged copies and keeps tag gain`() {
        val q = QueueManager()
        val tagged = track(2).copy(replayGainTrackDb = -3f)
        q.setQueue(listOf(track(1), tagged, track(1)), startIndex = 0)
        q.updateReplayGain(1, -7.5f, 0.9f)
        assertEquals(-7.5f, q.current?.replayGainTrackDb)
        assertEquals(0.9f, q.current?.replayGainTrackPeak)
        assertEquals(
            listOf(-7.5f, -3f, -7.5f),
            q.queue.map { it.replayGainTrackDb },
        )
        assertEquals(
            listOf(-7.5f, -3f, -7.5f),
            q.originalQueue.map { it.replayGainTrackDb },
        )
        // A later analysis never overwrites a gain already present.
        q.updateReplayGain(1, -1f, 0.5f)
        q.updateReplayGain(2, -1f, 0.5f)
        assertEquals(-7.5f, q.current?.replayGainTrackDb)
        assertEquals(-3f, q.queue[1].replayGainTrackDb)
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

    @Test
    fun `favorite toggle refreshes queued copies immediately`() {
        // Aster: tapping the heart did not change its icon — the
        // now-playing track came from this stale queue snapshot.
        val q = manager(3)
        assertEquals(false, q.current?.isFavorite)
        q.updateFavorite(1L, true)
        assertEquals(true, q.current?.isFavorite)
        assertEquals(true, q.queue.first { it.id == 1L }.isFavorite)
        q.updateFavorite(1L, false)
        assertEquals(false, q.current?.isFavorite)
        // Other tracks untouched.
        assertEquals(false, q.queue.first { it.id == 2L }.isFavorite)
    }

    @Test
    fun `tag edit refreshes queued metadata preserving user data and index`() {
        // Aster: FileInfo saved clean tags, now-playing kept showing
        // the site-suffixed snapshot ("Daramet [ GuitarMusics.com ]").
        val q = manager(3)
        q.seekToIndex(1)
        q.updateFavorite(2L, true)
        q.updateRating(2L, 4)
        val edited = track(2L).copy(
            title = "Daramet",
            artist = "Themoons",
            album = "Single",
            albumArtist = "Themoons",
            genre = "Pop",
            year = 2026,
            artworkUri = "file:///cover.jpg",
        )
        q.updateMetadata(edited)
        assertEquals(1, q.currentIndex)
        assertEquals("Daramet", q.current?.title)
        assertEquals("Themoons", q.current?.artist)
        assertEquals("Single", q.current?.album)
        assertEquals("file:///cover.jpg", q.current?.artworkUri)
        // User data on the queued copy survives the merge.
        assertEquals(true, q.current?.isFavorite)
        assertEquals(4, q.current?.rating)
        // Non-playing queued copies refresh too; others untouched.
        q.updateMetadata(track(3L).copy(title = "Renamed"))
        assertEquals("Renamed", q.queue.first { it.id == 3L }.title)
        assertEquals("Song 1", q.queue.first { it.id == 1L }.title)
    }

    @Test
    fun `rewrite restore position keeps playing position and pause`() {
        // Playing: captured + elapsed during the rewrite.
        assertEquals(
            65_000L,
            rewriteRestorePositionMs(59_000L, 6_000L, true, 199_000L),
        )
        // Paused: exactly the captured position.
        assertEquals(
            59_000L,
            rewriteRestorePositionMs(59_000L, 6_000L, false, 199_000L),
        )
        // Clamped to duration; unknown duration stays unclamped.
        assertEquals(
            199_000L,
            rewriteRestorePositionMs(198_000L, 6_000L, true, 199_000L),
        )
        assertEquals(
            65_000L,
            rewriteRestorePositionMs(59_000L, 6_000L, true, 0L),
        )
    }

    @Test
    fun `rewrite restore never resets index to first track`() {
        // Aster regression: embedding lyrics jumped to track 1 of 218.
        // The plan must land on the captured index, playing or paused,
        // errored or not, trimmed or full timeline.
        for (errored in listOf(true, false)) {
            for (trimmed in listOf(true, false)) {
                val plan = rewriteRestorePlan(
                    capturedQueueIndex = 25,
                    queueSize = 218,
                    playerTrimmed = trimmed,
                    capturedPositionMs = 59_000L,
                    elapsedMs = 6_000L,
                    wasPlaying = true,
                    errored = errored,
                    livePositionMs = 65_000L,
                    durationMs = 199_000L,
                )
                assertEquals(25, plan.queueIndex)
                assertEquals(if (trimmed) 0 else 25, plan.playerIndex)
                assertEquals(65_000L, plan.positionMs)
                assertEquals(true, plan.playWhenReady)
            }
        }
        // Paused edit: same index, exact position, stays paused.
        val paused = rewriteRestorePlan(
            capturedQueueIndex = 25, queueSize = 218,
            playerTrimmed = false, capturedPositionMs = 59_000L,
            elapsedMs = 6_000L, wasPlaying = false, errored = true,
            livePositionMs = 0L, durationMs = 199_000L,
        )
        assertEquals(25, paused.queueIndex)
        assertEquals(59_000L, paused.positionMs)
        assertEquals(false, paused.playWhenReady)
    }
}
