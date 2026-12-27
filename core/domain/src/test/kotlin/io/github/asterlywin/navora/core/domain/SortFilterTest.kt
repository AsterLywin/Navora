package io.github.asterlywin.navora.core.domain

import io.github.asterlywin.navora.core.model.Album
import io.github.asterlywin.navora.core.model.NaturalText
import io.github.asterlywin.navora.core.model.PlayedState
import io.github.asterlywin.navora.core.model.SortTemplate
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackFilter
import io.github.asterlywin.navora.core.model.TrackGrouping
import io.github.asterlywin.navora.core.model.TrackSort
import java.util.Locale
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SortFilterTest {

    private fun track(
        id: Long,
        title: String = "T$id",
        artist: String = "Artist",
        album: String = "Album",
        albumArtist: String = artist,
        genre: String? = null,
        year: Int = 0,
        durationMs: Long = 180_000,
        trackNumber: Int = 0,
        discNumber: Int = 0,
        uri: String = "content://media/external/audio/media/$id",
        folder: String = "Music",
        dateAdded: Long = 0,
        size: Long = 0,
        mime: String? = null,
        favorite: Boolean = false,
        rating: Int = 0,
        playCount: Int = 0,
        lastPlayed: Long = 0,
        artwork: String? = null,
        fileName: String = "",
        dateModifiedMs: Long = 0,
        playlistAddedAtMs: Long = 0,
    ) = Track(
        id = id, title = title, artist = artist, album = album,
        albumArtist = albumArtist, genre = genre, year = year,
        durationMs = durationMs, trackNumber = trackNumber,
        discNumber = discNumber, uri = uri, artworkUri = artwork,
        folderPath = folder, dateAddedSec = dateAdded, sizeBytes = size,
        mimeType = mime, isFavorite = favorite, rating = rating,
        playCount = playCount, lastPlayedAtMs = lastPlayed,
        fileName = fileName, dateModifiedMs = dateModifiedMs,
        playlistAddedAtMs = playlistAddedAtMs,
    )

    private fun ids(tracks: List<Track>) = tracks.map { it.id }

    @Test
    fun `missing values last in both directions`() {
        val tracks = listOf(
            track(1, year = 2001, rating = 5, genre = "Rock", durationMs = 300_000),
            track(2, year = 0, rating = 0, genre = null, durationMs = 0),
            track(3, year = 1999, rating = 1, genre = "Pop", durationMs = 100_000),
        )
        assertEquals(
            listOf(3L, 1L, 2L),
            ids(TrackSorting.sort(tracks, TrackSort.YEAR, ascending = true)),
        )
        // Descending used to float the unknown year to the top.
        assertEquals(
            listOf(1L, 3L, 2L),
            ids(TrackSorting.sort(tracks, TrackSort.YEAR, ascending = false)),
        )
        assertEquals(
            listOf(1L, 3L, 2L),
            ids(TrackSorting.sort(tracks, TrackSort.RATING, ascending = false)),
        )
        assertEquals(
            listOf(3L, 1L, 2L),
            ids(TrackSorting.sort(tracks, TrackSort.RATING, ascending = true)),
        )
        assertEquals(
            2L,
            TrackSorting.sort(tracks, TrackSort.GENRE, ascending = false).last().id,
        )
        assertEquals(
            2L,
            TrackSorting.sort(tracks, TrackSort.DURATION, ascending = false).last().id,
        )
        assertEquals(
            2L,
            TrackSorting.sort(tracks, TrackSort.DURATION, ascending = true).last().id,
        )
    }

    @Test
    fun `descending keeps title tiebreak ascending`() {
        val tracks = listOf(
            track(1, title = "Beta", rating = 4),
            track(2, title = "Alpha", rating = 4),
            track(3, title = "Gamma", rating = 5),
        )
        assertEquals(
            listOf(3L, 2L, 1L),
            ids(TrackSorting.sort(tracks, TrackSort.RATING, ascending = false)),
        )
    }

    @Test
    fun `natural numeric ordering latin and persian digits`() {
        val tracks = listOf(
            track(1, title = "Track 10"),
            track(2, title = "Track 2"),
            track(3, title = "Track 1"),
            track(4, title = "Track 02x"),
        )
        assertEquals(
            listOf(3L, 2L, 4L, 1L),
            ids(TrackSorting.sort(tracks, TrackSort.TITLE, locale = Locale.ENGLISH)),
        )
        val fa = listOf(
            track(1, title = "آهنگ ۱۰"),
            track(2, title = "آهنگ ۲"),
            track(3, title = "آهنگ ۱"),
        )
        assertEquals(
            listOf(3L, 2L, 1L),
            ids(TrackSorting.sort(fa, TrackSort.TITLE, locale = Locale.forLanguageTag("fa"))),
        )
    }

    @Test
    fun `persian collation and variant folding`() {
        // fa alphabet: ب < پ, ج < چ, ز < ژ, ک < گ.
        val tracks = listOf(
            track(1, title = "پاپا"),
            track(2, title = "بابا"),
            track(3, title = "چمن"),
            track(4, title = "جمن"),
            track(5, title = "گل"),
            track(6, title = "کل"),
        )
        // Pairwise fa letter order (the JDK collator groups پ/چ/گ as
        // variants of ب/ج/ک, so cross-letter total order is collator-
        // specific; the variant-after-base property is the contract).
        val sorted = ids(
            TrackSorting.sort(
                tracks, TrackSort.TITLE, locale = Locale.forLanguageTag("fa"),
            ),
        )
        assertTrue(sorted.indexOf(2L) < sorted.indexOf(1L)) // ب < پ
        assertTrue(sorted.indexOf(4L) < sorted.indexOf(3L)) // ج < چ
        assertTrue(sorted.indexOf(6L) < sorted.indexOf(5L)) // ک < گ
        // Arabic-keyboard variants fold onto the Persian forms.
        assertEquals(NaturalText.sortKey("یکی"), NaturalText.sortKey("يكي"))
        assertEquals(NaturalText.sortKey("کتاب"), NaturalText.sortKey("كتاب"))
    }

    @Test
    fun `new sort fields`() {
        val tracks = listOf(
            track(
                1, genre = "Rock", albumArtist = "Zed", folder = "Music/B",
                lastPlayed = 500, size = 9_000, trackNumber = 2, discNumber = 1,
                uri = "content://tree/document/primary%3AMusic%2Fzeta.mp3",
            ),
            track(
                2, genre = "Jazz", albumArtist = "Amy", folder = "Music/A",
                lastPlayed = 900, size = 1_000, trackNumber = 1, discNumber = 2,
                uri = "content://tree/document/primary%3AMusic%2Falpha.flac",
            ),
            track(3, genre = null, albumArtist = "", folder = "", uri = "content://media/3"),
        )
        assertEquals(
            listOf(2L, 1L, 3L),
            ids(TrackSorting.sort(tracks, TrackSort.GENRE, locale = Locale.ENGLISH)),
        )
        assertEquals(
            listOf(2L, 1L, 3L),
            ids(
                TrackSorting.sort(
                    tracks, TrackSort.ALBUM_ARTIST, locale = Locale.ENGLISH,
                ),
            ),
        )
        assertEquals(
            listOf(2L, 1L, 3L),
            ids(TrackSorting.sort(tracks, TrackSort.FOLDER, locale = Locale.ENGLISH)),
        )
        assertEquals(
            listOf(1L, 2L, 3L),
            ids(TrackSorting.sort(tracks, TrackSort.LAST_PLAYED)),
        )
        assertEquals(
            listOf(2L, 1L, 3L),
            ids(TrackSorting.sort(tracks, TrackSort.SIZE)),
        )
        // Disc 1 track 2 before disc 2 track 1; untagged last.
        assertEquals(
            listOf(1L, 2L, 3L),
            ids(TrackSorting.sort(tracks, TrackSort.TRACK_NUMBER)),
        )
        // File name from the decoded SAF document URI; the bare MediaStore
        // id is missing, not a name, so it sorts last.
        assertEquals("zeta.mp3", TrackSorting.fileNameOf(tracks[0]))
        assertEquals("", TrackSorting.fileNameOf(tracks[2]))
        assertEquals(
            listOf(2L, 1L, 3L),
            ids(TrackSorting.sort(tracks, TrackSort.FILE_NAME, locale = Locale.ENGLISH)),
        )
    }

    @Test
    fun `reference composite templates`() {
        val tracks = listOf(
            track(1, title = "B", artist = "Amy", year = 2001, album = "X", trackNumber = 2),
            track(2, title = "A", artist = "Amy", year = 2001, album = "X", trackNumber = 1),
            track(3, title = "C", artist = "Amy", year = 1999, album = "Y", trackNumber = 1),
            track(4, title = "D", artist = "Bob", year = 1990, album = "Z", trackNumber = 1),
        )
        assertEquals(
            listOf(3L, 2L, 1L, 4L),
            ids(
                TrackSorting.sortByTemplate(
                    tracks, SortTemplate.ARTIST_YEAR_ALBUM_TRACK,
                    locale = Locale.ENGLISH,
                ),
            ),
        )
        assertEquals(
            listOf(4L, 1L, 2L, 3L),
            ids(
                TrackSorting.sortByTemplate(
                    tracks, SortTemplate.ARTIST_YEAR_ALBUM_TRACK,
                    reverse = true, locale = Locale.ENGLISH,
                ),
            ),
        )
        // Year/Album (no track number) falls back to title inside the album.
        assertEquals(
            listOf(4L, 3L, 2L, 1L),
            ids(
                TrackSorting.sortByTemplate(
                    tracks, SortTemplate.YEAR_ALBUM, locale = Locale.ENGLISH,
                ),
            ),
        )
        assertEquals(
            listOf(4L, 3L, 2L, 1L),
            ids(
                TrackSorting.sortByTemplate(
                    tracks, SortTemplate.YEAR_ALBUM_TRACK, locale = Locale.ENGLISH,
                ),
            ),
        )
        // Displayed text is "Artist - Title".
        assertEquals(
            listOf(2L, 1L, 3L, 4L),
            ids(
                TrackSorting.sortByTemplate(
                    tracks, SortTemplate.DISPLAYED_TEXT, locale = Locale.ENGLISH,
                ),
            ),
        )
        // Album/Track vs Album (title fallback).
        val albumTracks = listOf(
            track(1, title = "Alpha", album = "X", trackNumber = 2),
            track(2, title = "Beta", album = "X", trackNumber = 1),
        )
        assertEquals(
            listOf(1L, 2L),
            ids(
                TrackSorting.sortByTemplate(
                    albumTracks, SortTemplate.ALBUM, locale = Locale.ENGLISH,
                ),
            ),
        )
        assertEquals(
            listOf(2L, 1L),
            ids(
                TrackSorting.sortByTemplate(
                    albumTracks, SortTemplate.ALBUM_TRACK, locale = Locale.ENGLISH,
                ),
            ),
        )
        // Folder / Displayed.
        val folderTracks = listOf(
            track(1, title = "A", artist = "Zed", folder = "Music/A"),
            track(2, title = "Z", artist = "Amy", folder = "Music/B"),
        )
        assertEquals(
            listOf(1L, 2L),
            ids(
                TrackSorting.sortByTemplate(
                    folderTracks, SortTemplate.FOLDER_DISPLAYED,
                    locale = Locale.ENGLISH,
                ),
            ),
        )
    }

    @Test
    fun `none and shuffle templates`() {
        val tracks = (1L..8L).map { track(it) }
        assertEquals(ids(tracks), ids(TrackSorting.sortByTemplate(tracks, SortTemplate.NONE)))
        assertEquals(
            ids(tracks).reversed(),
            ids(TrackSorting.sortByTemplate(tracks, SortTemplate.NONE, reverse = true)),
        )
        val shuffled = TrackSorting.sortByTemplate(
            tracks, SortTemplate.SHUFFLE, random = Random(42),
        )
        assertEquals(ids(tracks).sorted(), ids(shuffled).sorted())
        assertEquals(
            ids(shuffled),
            ids(
                TrackSorting.sortByTemplate(
                    tracks, SortTemplate.SHUFFLE, random = Random(42),
                ),
            ),
        )
    }

    @Test
    fun `grouping keys`() {
        val t = track(1, artist = "Amy", album = "X", genre = "Rock", year = 2001)
        assertEquals("Rock / Amy", TrackSorting.groupKey(t, TrackGrouping.GENRE_ARTIST))
        assertEquals("Amy / X", TrackSorting.groupKey(t, TrackGrouping.ARTIST_ALBUM))
        assertEquals("2001", TrackSorting.groupKey(t, TrackGrouping.YEAR))
        assertEquals("", TrackSorting.groupKey(track(2), TrackGrouping.YEAR))
        assertEquals(TrackGrouping.GENRE, TrackSorting.groupingFor(TrackSort.GENRE))
        assertEquals(null, TrackSorting.groupingFor(TrackSort.DURATION))
    }

    @Test
    fun `filter arms and combinations`() {
        val tracks = listOf(
            track(
                1, genre = "Rock", year = 2001, durationMs = 240_000,
                folder = "Music/Rock", favorite = true, rating = 5,
                playCount = 3, artwork = "content://art/1",
                uri = "file:///Music/a.mp3", mime = "audio/mpeg",
            ),
            track(
                2, genre = "Jazz", year = 1999, durationMs = 60_000,
                folder = "Music/Jazz", rating = 2,
                uri = "file:///Music/b.flac", mime = "audio/flac",
            ),
            track(
                3, genre = "rock", year = 0, durationMs = 0,
                folder = "Podcasts", rating = 4, lastPlayed = 123,
                mime = "audio/ogg",
            ),
        )
        fun filtered(filter: TrackFilter) = ids(TrackFiltering.apply(tracks, filter))
        assertEquals(listOf(1L, 2L, 3L), filtered(TrackFilter.EMPTY))
        assertFalse(TrackFilter.EMPTY.isActive)
        assertEquals(listOf(1L), filtered(TrackFilter(favoritesOnly = true)))
        assertEquals(listOf(1L, 3L), filtered(TrackFilter(minRating = 4)))
        assertEquals(
            listOf(1L, 3L),
            filtered(TrackFilter(genres = setOf("ROCK"))),
        )
        assertEquals(
            listOf(1L),
            filtered(TrackFilter(formats = setOf("mp3"))),
        )
        assertEquals(
            listOf(3L),
            filtered(TrackFilter(formats = setOf(".ogg"))),
        )
        assertEquals(
            listOf(1L),
            filtered(TrackFilter(minDurationMs = 120_000)),
        )
        // Unknown duration never matches a max bound.
        assertEquals(
            listOf(2L),
            filtered(TrackFilter(maxDurationMs = 120_000)),
        )
        assertEquals(
            listOf(1L),
            filtered(TrackFilter(yearFrom = 2000, yearTo = 2010)),
        )
        assertEquals(
            listOf(1L, 2L),
            filtered(TrackFilter(folderContains = "music/")),
        )
        assertEquals(
            listOf(1L, 3L),
            filtered(TrackFilter(playedState = PlayedState.PLAYED)),
        )
        assertEquals(
            listOf(2L),
            filtered(TrackFilter(playedState = PlayedState.UNPLAYED)),
        )
        assertEquals(listOf(1L), filtered(TrackFilter(hasCover = true)))
        assertEquals(listOf(2L, 3L), filtered(TrackFilter(hasCover = false)))
        // Combination: rock + rated + played.
        assertEquals(
            listOf(1L, 3L),
            filtered(
                TrackFilter(
                    genres = setOf("Rock"),
                    minRating = 4,
                    playedState = PlayedState.PLAYED,
                ),
            ),
        )
        assertEquals(
            3,
            TrackFilter(
                genres = setOf("Rock"),
                minRating = 4,
                playedState = PlayedState.PLAYED,
            ).activeCount,
        )
        // Swapped ranges sanitize instead of matching nothing.
        assertEquals(
            listOf(1L, 2L),
            filtered(TrackFilter(yearFrom = 2010, yearTo = 1990)),
        )
        assertEquals(
            listOf("Jazz", "Rock"),
            TrackFiltering.availableGenres(tracks, Locale.ENGLISH),
        )
        assertEquals(
            listOf("flac", "mp3", "ogg"),
            TrackFiltering.availableFormats(tracks),
        )
    }

    @Test
    fun `format key from extension then mime`() {
        assertEquals(
            "flac",
            TrackSorting.formatKeyOf(track(1, uri = "file:///a/b.FLAC", mime = "audio/mpeg")),
        )
        assertEquals(
            "mp3",
            TrackSorting.formatKeyOf(track(2, mime = "audio/mpeg")),
        )
        assertEquals("", TrackSorting.formatKeyOf(track(3)))
    }

    @Test
    fun `reorder moves are occurrence aware`() {
        val a1 = track(1, title = "A")
        val b = track(2, title = "B")
        val a2 = track(1, title = "A copy")
        val current = listOf(a1, b, a2)
        val target = listOf(b, a2, a1)
        val moves = TrackSorting.reorderMoves(current, target)
        val simulation = current.toMutableList()
        moves.forEach { (from, to) -> simulation.add(to, simulation.removeAt(from)) }
        // Duplicate ids are indistinguishable to the queue: occurrence
        // order is preserved, so ids match the target exactly.
        assertEquals(ids(target), ids(simulation))
        assertEquals(current.toSet(), simulation.toSet())
        assertTrue(TrackSorting.reorderMoves(current, current).isEmpty())
    }

    @Test
    fun `group sorting missing last both directions`() {
        val albums = listOf(
            Album("B", "Amy", 2001, 3, null, listOf(1)),
            Album("A", "Bob", 0, 9, null, listOf(2)),
            Album("C", "Cid", 1999, 1, null, listOf(3)),
        )
        assertEquals(
            listOf("C", "B", "A"),
            GroupSorting.albums(albums, TrackSort.YEAR, ascending = true)
                .map { it.title },
        )
        assertEquals(
            listOf("B", "C", "A"),
            GroupSorting.albums(albums, TrackSort.YEAR, ascending = false)
                .map { it.title },
        )
        assertEquals(
            listOf("A", "B", "C"),
            GroupSorting.albums(albums, TrackSort.PLAY_COUNT, ascending = false)
                .map { it.title },
        )
    }

    @Test
    fun `date modified sort uses real mtime, unknown last both ways`() {
        val tracks = listOf(
            track(1, dateModifiedMs = 3000),
            track(2, dateModifiedMs = 0),
            track(3, dateModifiedMs = 1000),
        )
        assertEquals(
            listOf(3L, 1L, 2L),
            ids(TrackSorting.sort(tracks, TrackSort.DATE_MODIFIED, true)),
        )
        assertEquals(
            listOf(1L, 3L, 2L),
            ids(TrackSorting.sort(tracks, TrackSort.DATE_MODIFIED, false)),
        )
        assertEquals(
            listOf(3L, 1L, 2L),
            ids(TrackSorting.sortByTemplate(tracks, SortTemplate.DATE_MODIFIED)),
        )
    }

    @Test
    fun `date added to list sort uses membership timestamp`() {
        val tracks = listOf(
            track(1, playlistAddedAtMs = 2000),
            track(2, playlistAddedAtMs = 0),
            track(3, playlistAddedAtMs = 5000),
        )
        assertEquals(
            listOf(1L, 3L, 2L),
            ids(
                TrackSorting.sort(
                    tracks,
                    TrackSort.DATE_ADDED_TO_PLAYLIST,
                    true,
                ),
            ),
        )
        assertEquals(
            listOf(1L, 3L, 2L),
            ids(
                TrackSorting.sortByTemplate(
                    tracks,
                    SortTemplate.DATE_ADDED_TO_LIST,
                ),
            ),
        )
    }

    @Test
    fun `file name sort uses stored display name for mediastore tracks`() {
        // MediaStore URIs end in a numeric id; the stored DISPLAY_NAME is
        // the real file name and must win.
        val tracks = listOf(
            track(9, fileName = "zebra.mp3"),
            track(10, fileName = "apple.mp3"),
            track(11, fileName = ""),
        )
        assertEquals(
            listOf(10L, 9L, 11L),
            ids(TrackSorting.sort(tracks, TrackSort.FILE_NAME, true)),
        )
        assertEquals(
            "apple.mp3",
            TrackSorting.fileNameOf(tracks[1]),
        )
    }
}
