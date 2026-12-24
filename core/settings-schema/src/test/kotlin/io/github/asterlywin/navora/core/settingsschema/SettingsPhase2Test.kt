package io.github.asterlywin.navora.core.settingsschema

import io.github.asterlywin.navora.core.model.TrackSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SettingsPhase2Test {

    @Test
    fun `phase 2 settings round trip`() {
        val settings = NavoraSettings(
            librarySort = TrackSort.PLAY_COUNT,
            librarySortAscending = false,
            autoBookmark = false,
            smartPlaylistAutoUpdate = false,
            smartShuffle = false,
        )
        assertEquals(settings, NavoraSettings.fromMap(settings.toMap()))
    }

    @Test
    fun `hostile phase 2 values fall back to defaults`() {
        val parsed = NavoraSettings.fromMap(
            mapOf(
                NavoraSettings.KEY_LIBRARY_SORT to "NOPE",
                NavoraSettings.KEY_LIBRARY_SORT_ASC to "maybe",
                NavoraSettings.KEY_AUTO_BOOKMARK to "yes",
            ),
        )
        assertEquals(TrackSort.TITLE, parsed.librarySort)
        assertEquals(true, parsed.librarySortAscending)
        assertEquals(true, parsed.autoBookmark)
        assertFalse(NavoraSettings().smartShuffle.not())
    }
}
