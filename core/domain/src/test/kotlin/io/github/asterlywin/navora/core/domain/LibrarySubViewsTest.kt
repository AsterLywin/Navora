package io.github.asterlywin.navora.core.domain

import io.github.asterlywin.navora.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySubViewsTest {
    private val now = 1_800_000_000_000L
    private fun track(
        id: Long,
        addedDaysAgo: Long = 200,
        playCount: Int = 0,
        lastPlayedDaysAgo: Long? = null,
    ) = Track(
        id = id,
        title = "T$id",
        artist = "A",
        album = "Al",
        durationMs = 60_000,
        uri = "content://$id",
        dateAddedSec = (now - addedDaysAgo * 86_400_000) / 1000,
        playCount = playCount,
        lastPlayedAtMs = lastPlayedDaysAgo?.let { now - it * 86_400_000 } ?: 0L,
        totalListenedMs = playCount * 30_000L,
        sizeBytes = 1_000_000,
        isFavorite = id == 1L,
    )

    private val tracks = listOf(
        track(1, addedDaysAgo = 2, playCount = 5, lastPlayedDaysAgo = 1),
        track(2, addedDaysAgo = 100),
        track(3, addedDaysAgo = 100, playCount = 2, lastPlayedDaysAgo = 120),
        track(4, addedDaysAgo = 5),
        track(5, addedDaysAgo = 100, playCount = 9, lastPlayedDaysAgo = 3),
    )

    @Test
    fun `sub views filter and order`() {
        assertEquals(
            listOf(1L, 4L),
            LibrarySubViews.tracks(tracks, TrackSubView.NEW, now).map { it.id },
        )
        assertEquals(
            listOf(2L, 4L),
            LibrarySubViews.tracks(tracks, TrackSubView.NOT_PLAYED, now).map { it.id },
        )
        assertEquals(
            listOf(1L, 5L, 3L),
            LibrarySubViews.tracks(tracks, TrackSubView.RECENTLY_PLAYED, now).map { it.id },
        )
        assertEquals(
            listOf(3L),
            LibrarySubViews.tracks(tracks, TrackSubView.FORGOTTEN, now).map { it.id },
        )
        assertEquals(
            listOf(5L, 1L, 3L),
            LibrarySubViews.tracks(tracks, TrackSubView.TOP_100, now).map { it.id },
        )
        assertEquals(5, LibrarySubViews.counts(tracks, now)[TrackSubView.ALL])
    }

    @Test
    fun `statistics aggregate`() {
        val stats = LibraryStatistics.of(tracks)
        assertEquals(5, stats.trackCount)
        assertEquals(300_000L, stats.totalDurationMs)
        assertEquals(1, stats.favoriteCount)
        assertEquals(3, stats.playedCount)
        assertEquals(16, stats.totalPlays)
    }
}
