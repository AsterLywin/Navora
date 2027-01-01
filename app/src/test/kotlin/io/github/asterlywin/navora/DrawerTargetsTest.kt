package io.github.asterlywin.navora

import io.github.asterlywin.navora.feature.library.LibraryTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Every sidebar entry lands on its own destination+section.
 * Regression: Radio navigated to Files without selecting the
 * radio tab; Themes opened Settings at its root.
 */
class DrawerTargetsTest {

    @Test
    fun `every drawer entry has a target`() {
        for (entry in DrawerEntry.entries) {
            assertNotNull(entry.name, DrawerTargets.all[entry])
        }
        assertEquals(DrawerEntry.entries.size, DrawerTargets.all.size)
    }

    @Test
    fun `radio lands on files radio tab not files tab`() {
        val radio = DrawerTargets.target(DrawerEntry.RADIO_NETWORK)
        assertEquals(Destination.FILES, radio.destination)
        assertEquals(1, radio.filesTab)
        val files = DrawerTargets.target(DrawerEntry.FILES)
        assertEquals(Destination.FILES, files.destination)
        assertEquals(0, files.filesTab)
    }

    @Test
    fun `themes deep links to settings appearance`() {
        val themes = DrawerTargets.target(DrawerEntry.THEMES)
        assertEquals(Destination.SETTINGS, themes.destination)
        assertEquals("interface", themes.settingsPage)
        assertEquals("ready_theme", themes.settingsLeaf)
        val about = DrawerTargets.target(DrawerEntry.ABOUT)
        assertEquals(Destination.SETTINGS, about.destination)
        assertEquals("about", about.settingsPage)
        // Plain Settings lands on the root, no subsection preselected
        // (Aster: it opened inside Interface after a Themes visit).
        val settings = DrawerTargets.target(DrawerEntry.SETTINGS)
        assertEquals(Destination.SETTINGS, settings.destination)
        assertNull(settings.settingsPage)
        assertNull(settings.settingsLeaf)
    }

    @Test
    fun `remaining entries map to their own sections`() {
        assertEquals(
            LibraryTab.SONGS,
            DrawerTargets.target(DrawerEntry.HOME).libraryTab,
        )
        assertEquals(
            LibraryTab.FAVORITES,
            DrawerTargets.target(DrawerEntry.FAVORITES).libraryTab,
        )
        assertEquals(
            Destination.LIBRARY,
            DrawerTargets.target(DrawerEntry.MY_MUSIC).destination,
        )
        assertEquals(
            Destination.SOUND,
            DrawerTargets.target(DrawerEntry.SOUND).destination,
        )
        assertEquals(
            "BOOKMARKS",
            DrawerTargets.target(DrawerEntry.BOOKMARKS).manager,
        )
        assertEquals(
            "QUEUE",
            DrawerTargets.target(DrawerEntry.QUEUE).manager,
        )
        for (entry in listOf(
            DrawerEntry.CREATE_PLAYLIST,
            DrawerEntry.MANAGE_PLAYLISTS,
            DrawerEntry.PLAYLIST,
        )) {
            assertEquals(
                entry.name,
                Destination.PLAYLISTS,
                DrawerTargets.target(entry).destination,
            )
            // The generic entries open the list, no detail preselected.
            assertNull(entry.name, DrawerTargets.target(entry).playlistId)
        }
    }

    @Test
    fun `specific sidebar playlist carries its id to the detail`() {
        val target = DrawerTargets.playlist(42L)
        assertEquals(Destination.PLAYLISTS, target.destination)
        assertEquals(42L, target.playlistId)
        // A different playlist is a different target, never the list.
        assertEquals(7L, DrawerTargets.playlist(7L).playlistId)
    }
}
