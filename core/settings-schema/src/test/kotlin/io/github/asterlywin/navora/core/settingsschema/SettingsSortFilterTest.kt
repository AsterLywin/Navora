package io.github.asterlywin.navora.core.settingsschema

import io.github.asterlywin.navora.core.model.FileBrowserSort
import io.github.asterlywin.navora.core.model.PlayedState
import io.github.asterlywin.navora.core.model.SortTemplate
import io.github.asterlywin.navora.core.model.TrackFilter
import io.github.asterlywin.navora.core.model.TrackSort
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsSortFilterTest {

    @Test
    fun `sort filter settings round trip`() {
        val settings = NavoraSettings(
            librarySort = TrackSort.GENRE,
            librarySortAscending = false,
            libraryTabSorts = mapOf(
                "SONGS" to (TrackSort.FILE_NAME to false),
                "YEARS" to (TrackSort.YEAR to true),
                "ALBUMS" to (TrackSort.PLAY_COUNT to false),
            ),
            libraryFilter = TrackFilter(
                favoritesOnly = true,
                minRating = 4,
                genres = setOf("Rock", "موسیقی سنتی"),
                formats = setOf("mp3", "flac"),
                minDurationMs = 120_000,
                maxDurationMs = 600_000,
                yearFrom = 1990,
                yearTo = 2020,
                folderContains = "Music/راک",
                playedState = PlayedState.UNPLAYED,
                hasCover = false,
            ),
            fileBrowserSort = FileBrowserSort.SIZE,
            fileBrowserSortAscending = false,
            playlistSortTemplate = SortTemplate.ARTIST_YEAR_ALBUM_TRACK,
            playlistSortReverse = true,
        )
        val parsed = NavoraSettings.fromMap(settings.toMap())
        assertEquals(settings.librarySort, parsed.librarySort)
        assertEquals(settings.librarySortAscending, parsed.librarySortAscending)
        assertEquals(settings.libraryTabSorts, parsed.libraryTabSorts)
        assertEquals(settings.libraryFilter, parsed.libraryFilter)
        assertEquals(settings.fileBrowserSort, parsed.fileBrowserSort)
        assertEquals(
            settings.fileBrowserSortAscending, parsed.fileBrowserSortAscending,
        )
        assertEquals(settings.playlistSortTemplate, parsed.playlistSortTemplate)
        assertEquals(settings.playlistSortReverse, parsed.playlistSortReverse)
    }

    @Test
    fun `old stored sort names still parse`() {
        // Pre-extension installs stored only the first eight names.
        for (name in listOf(
            "TITLE", "ARTIST", "ALBUM", "YEAR",
            "DURATION", "DATE_ADDED", "RATING", "PLAY_COUNT",
        )) {
            val parsed = NavoraSettings.fromMap(
                mapOf(NavoraSettings.KEY_LIBRARY_SORT to name),
            )
            assertEquals(name, parsed.librarySort.name)
        }
        // Unknown/broken values fall back, never crash.
        val parsed = NavoraSettings.fromMap(
            mapOf(
                NavoraSettings.KEY_LIBRARY_SORT to "NOPE",
                NavoraSettings.KEY_LIBRARY_TAB_SORTS to "SONGS=NOPE,1;bad entry;;",
                NavoraSettings.KEY_LIBRARY_FILTER to "garbage",
                NavoraSettings.KEY_FILE_BROWSER_SORT to "MODIFIED",
                NavoraSettings.KEY_PLAYLIST_SORT_TEMPLATE to "SHUFFLE",
            ),
        )
        assertEquals(TrackSort.TITLE, parsed.librarySort)
        assertEquals(emptyMap<String, Pair<TrackSort, Boolean>>(), parsed.libraryTabSorts)
        assertEquals(TrackFilter.EMPTY, parsed.libraryFilter)
        assertEquals(FileBrowserSort.MODIFIED, parsed.fileBrowserSort)
        assertEquals(SortTemplate.SHUFFLE, parsed.playlistSortTemplate)
    }
}
