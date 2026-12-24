package io.github.asterlywin.navora.core.domain

import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSort
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryGroupingTest {

    private fun track(
        id: Long,
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        trackNumber: Int = 0,
        dateAdded: Long = 0,
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumArtist = artist,
        trackNumber = trackNumber,
        dateAddedSec = dateAdded,
        uri = "content://media/$id",
    )

    @Test
    fun `album grouping orders by track number`() {
        val tracks = listOf(
            track(2, "Second", trackNumber = 2),
            track(1, "First", trackNumber = 1),
            track(3, "Other", album = "Another", trackNumber = 1),
        )
        val albums = LibraryGrouping.albums(tracks)
        assertEquals(2, albums.size)
        val album = albums.first { it.title == "Album" }
        assertEquals(listOf(1L, 2L), album.trackIds)
    }

    @Test
    fun `artist grouping counts albums`() {
        val tracks = listOf(
            track(1, "A", artist = "One", album = "X"),
            track(2, "B", artist = "One", album = "Y"),
            track(3, "C", artist = "Two", album = "X"),
        )
        val artists = LibraryGrouping.artists(tracks)
        assertEquals(2, artists.size)
        assertEquals(2, artists.first { it.name == "One" }.albumCount)
    }

    @Test
    fun `sort key drops the and folds persian variants`() {
        assertEquals("beatles", LibraryGrouping.sortKey("The Beatles"))
        assertEquals(
            LibraryGrouping.sortKey("یکی"),
            LibraryGrouping.sortKey("يكي"),
        )
    }

    @Test
    fun `date added sort`() {
        val tracks = listOf(
            track(1, "Old", dateAdded = 100),
            track(2, "New", dateAdded = 200),
        )
        assertEquals(
            listOf(1L, 2L),
            LibraryGrouping.sortTracks(tracks, TrackSort.DATE_ADDED).map { it.id },
        )
        assertEquals(
            listOf(2L, 1L),
            LibraryGrouping.sortTracks(tracks, TrackSort.DATE_ADDED, ascending = false).map { it.id },
        )
    }
}
