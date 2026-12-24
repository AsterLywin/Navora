package io.github.asterlywin.navora.core.domain

import io.github.asterlywin.navora.core.model.SmartCondition
import io.github.asterlywin.navora.core.model.SmartField
import io.github.asterlywin.navora.core.model.SmartMatch
import io.github.asterlywin.navora.core.model.SmartOperator
import io.github.asterlywin.navora.core.model.SmartPlaylistRules
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase2DomainTest {

    private fun track(
        id: Long,
        title: String = "T$id",
        artist: String = "Artist",
        album: String = "Album",
        genre: String? = null,
        year: Int = 0,
        durationMs: Long = 180_000,
        folder: String = "Music",
        rating: Int = 0,
        playCount: Int = 0,
        lastPlayedAtMs: Long = 0,
        favorite: Boolean = false,
        dateAdded: Long = 0,
    ) = Track(
        id = id, title = title, artist = artist, album = album, albumArtist = artist,
        genre = genre, year = year, durationMs = durationMs, folderPath = folder,
        rating = rating, playCount = playCount, lastPlayedAtMs = lastPlayedAtMs,
        isFavorite = favorite, dateAddedSec = dateAdded,
        uri = "content://media/$id",
    )

    @Test
    fun `every sort order works both directions`() {
        val tracks = listOf(
            track(1, "B", artist = "Zed", album = "Y", year = 2001, durationMs = 300_000,
                rating = 5, playCount = 2, dateAdded = 10),
            track(2, "A", artist = "Amy", album = "X", year = 1999, durationMs = 100_000,
                rating = 1, playCount = 9, dateAdded = 30),
            track(3, "C", artist = "Amy", album = "X", year = 0, durationMs = 200_000,
                rating = 3, playCount = 5, dateAdded = 20),
        )
        fun ids(sort: TrackSort, asc: Boolean = true) =
            LibraryGrouping.sortTracks(tracks, sort, asc).map { it.id }
        assertEquals(listOf(2L, 1L, 3L), ids(TrackSort.TITLE))
        assertEquals(listOf(3L, 1L, 2L), ids(TrackSort.TITLE, asc = false))
        assertEquals(1L, ids(TrackSort.ARTIST).last())
        assertEquals(listOf(2L, 3L, 1L), ids(TrackSort.ALBUM))
        // Unknown year last ascending.
        assertEquals(listOf(2L, 1L, 3L), ids(TrackSort.YEAR))
        assertEquals(listOf(2L, 3L, 1L), ids(TrackSort.DURATION))
        assertEquals(listOf(1L, 3L, 2L), ids(TrackSort.DATE_ADDED))
        assertEquals(listOf(2L, 3L, 1L), ids(TrackSort.RATING))
        assertEquals(listOf(1L, 3L, 2L), ids(TrackSort.PLAY_COUNT))
        assertEquals(listOf(2L, 3L, 1L), ids(TrackSort.PLAY_COUNT, asc = false))
        assertEquals(emptyList<Long>(), LibraryGrouping.sortTracks(emptyList(), TrackSort.YEAR).map { it.id })
    }

    @Test
    fun `genre year folder grouping with unknowns last`() {
        val tracks = listOf(
            track(1, genre = "Rock", year = 2001, folder = "Music/Rock"),
            track(2, genre = " rock ", year = 2001, folder = "Music/Rock"),
            track(3, genre = null, year = 0, folder = ""),
            track(4, genre = "Pop", year = 2020, folder = "Music"),
        )
        val genres = LibraryGrouping.genres(tracks)
        assertEquals("", genres.last().name)
        assertEquals(2, genres.first { it.name.equals("rock", true) || it.name == "Rock" }.trackCount +
            genres.filter { it.name == "rock" }.sumOf { it.trackCount })
        val years = LibraryGrouping.years(tracks)
        assertEquals(listOf(2020, 2001, 0), years.map { it.year })
        assertEquals(2, years[1].trackCount)
        val folders = LibraryGrouping.folders(tracks)
        assertEquals("", folders.first().path)
        assertEquals(2, folders.first { it.path == "Music/Rock" }.trackCount)
        assertTrue(LibraryGrouping.genres(emptyList()).isEmpty())
        assertTrue(LibraryGrouping.years(emptyList()).isEmpty())
        assertTrue(LibraryGrouping.folders(emptyList()).isEmpty())
    }

    @Test
    fun `smart playlist rules all any limit sort`() {
        val now = 100L * 24 * 3600 * 1000
        val tracks = listOf(
            track(1, artist = "Amy", rating = 5, playCount = 10, genre = "Rock"),
            track(2, artist = "Amy", rating = 2, playCount = 1, genre = "Pop"),
            track(3, artist = "Zed", rating = 4, playCount = 0, genre = "Rock",
                lastPlayedAtMs = now - 40L * 24 * 3600 * 1000),
            track(4, artist = "Zed", rating = 5, playCount = 3, favorite = true),
        )
        val rules = SmartPlaylistRules(
            conditions = listOf(
                SmartCondition(SmartField.RATING, SmartOperator.AT_LEAST, "4"),
                SmartCondition(SmartField.GENRE, SmartOperator.EQUALS, "rock"),
            ),
        )
        assertEquals(
            listOf(1L, 3L),
            SmartPlaylistEngine.evaluate(tracks, rules, now).map { it.id }.sorted(),
        )
        val anyRules = rules.copy(match = SmartMatch.ANY)
        assertEquals(3, SmartPlaylistEngine.evaluate(tracks, anyRules, now).size)
        val limited = SmartPlaylistRules(
            conditions = listOf(SmartCondition(SmartField.FAVORITE, SmartOperator.IS_FALSE)),
            sort = TrackSort.PLAY_COUNT, ascending = false, limit = 2,
        )
        assertEquals(
            listOf(1L, 2L),
            SmartPlaylistEngine.evaluate(tracks, limited, now).map { it.id },
        )
        // Not played in 30 days includes never-played.
        val stale = SmartPlaylistRules(
            conditions = listOf(
                SmartCondition(SmartField.LAST_PLAYED_DAYS_AGO, SmartOperator.AT_LEAST, "30"),
            ),
        )
        assertEquals(
            listOf(1L, 2L, 3L, 4L),
            SmartPlaylistEngine.evaluate(tracks, stale, now).map { it.id }.sorted(),
        )
        // Persian text condition folds letter variants.
        val fa = listOf(track(9, artist = "یکی"))
        val faRules = SmartPlaylistRules(
            conditions = listOf(SmartCondition(SmartField.ARTIST, SmartOperator.CONTAINS, "يكي")),
        )
        assertEquals(1, SmartPlaylistEngine.evaluate(fa, faRules, now).size)
        // No rules = whole library; empty library = empty.
        assertEquals(4, SmartPlaylistEngine.evaluate(tracks, SmartPlaylistRules(), now).size)
        assertTrue(SmartPlaylistEngine.evaluate(emptyList(), rules, now).isEmpty())
        // Garbage numeric value matches nothing, never crashes.
        val garbage = SmartPlaylistRules(
            conditions = listOf(SmartCondition(SmartField.YEAR, SmartOperator.AT_LEAST, "abc")),
        )
        assertTrue(SmartPlaylistEngine.evaluate(tracks, garbage, now).isEmpty())
    }

    @Test
    fun `smart rules encode decode round trip and hostile input`() {
        val rules = SmartPlaylistRules(
            conditions = listOf(
                SmartCondition(SmartField.ARTIST, SmartOperator.CONTAINS, "a,b;c#d|e%"),
                SmartCondition(SmartField.RATING, SmartOperator.AT_LEAST, "4"),
            ),
            match = SmartMatch.ANY,
            sort = TrackSort.PLAY_COUNT,
            ascending = false,
            limit = 50,
        )
        assertEquals(rules, SmartPlaylistEngine.decode(SmartPlaylistEngine.encode(rules)))
        assertEquals(SmartPlaylistRules(), SmartPlaylistEngine.decode(null))
        assertEquals(SmartPlaylistRules(), SmartPlaylistEngine.decode(""))
        assertEquals(SmartPlaylistRules(), SmartPlaylistEngine.decode("garbage"))
        val hostile = SmartPlaylistEngine.decode("ALL|NOPE|1|999999999#BADFIELD,CONTAINS,x;ARTIST,BADOP,y")
        assertTrue(hostile.conditions.isEmpty())
        assertTrue(hostile.limit <= SmartPlaylistEngine.MAX_LIMIT)
    }

    @Test
    fun `play counting and auto bookmark policy`() {
        assertTrue(PlaybackStatsPolicy.countsAsPlay(30_000, 200_000, completed = false))
        assertFalse(PlaybackStatsPolicy.countsAsPlay(29_999, 200_000, completed = false))
        assertTrue(PlaybackStatsPolicy.countsAsPlay(20_000, 40_000, completed = false))
        assertTrue(PlaybackStatsPolicy.countsAsPlay(5_000, 200_000, completed = true))
        assertFalse(PlaybackStatsPolicy.countsAsPlay(0, 200_000, completed = true))
        assertFalse(PlaybackStatsPolicy.shouldKeepAutoBookmark(5_000, 3_600_000))
        assertTrue(PlaybackStatsPolicy.shouldKeepAutoBookmark(600_000, 3_600_000))
        assertFalse(PlaybackStatsPolicy.shouldKeepAutoBookmark(3_595_000, 3_600_000))
        assertTrue(PlaybackStatsPolicy.shouldKeepAutoBookmark(600_000, 0))
    }
}
