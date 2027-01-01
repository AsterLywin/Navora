package io.github.asterlywin.navora

import io.github.asterlywin.navora.feature.library.LibraryTab

/**
 * Every sidebar entry and exactly where it lands. Radio used to
 * navigate to Files without selecting the radio tab, and Themes
 * opened Settings at its root — both read as "wrong section" on
 * the phone. The mapping lives in one table so a test can
 * enumerate every entry and an offset/mismatch breaks loudly.
 */
internal enum class DrawerEntry {
    HOME, MY_MUSIC, SOUND, BOOKMARKS, FAVORITES, QUEUE,
    CREATE_PLAYLIST, MANAGE_PLAYLISTS, PLAYLIST,
    FILES, RADIO_NETWORK, THEMES, SETTINGS, ABOUT, EXIT,
}

internal data class DrawerTarget(
    val destination: Destination? = null,
    val libraryTab: LibraryTab? = null,
    /** FilesScreen sources tab: 0 files, 1 radio, 2 network. */
    val filesTab: Int? = null,
    /** Settings page id to open (deep link). */
    val settingsPage: String? = null,
    /** Settings leaf to highlight/scroll to within the page. */
    val settingsLeaf: String? = null,
    /** Manager overlay name ("QUEUE" / "BOOKMARKS"). */
    val manager: String? = null,
    /** Specific playlist to open in detail (sidebar playlist row). */
    val playlistId: Long? = null,
)

internal object DrawerTargets {
    val all: Map<DrawerEntry, DrawerTarget> = mapOf(
        DrawerEntry.HOME to DrawerTarget(
            Destination.LIBRARY, libraryTab = LibraryTab.SONGS,
        ),
        DrawerEntry.MY_MUSIC to DrawerTarget(Destination.LIBRARY),
        DrawerEntry.SOUND to DrawerTarget(Destination.SOUND),
        DrawerEntry.BOOKMARKS to DrawerTarget(manager = "BOOKMARKS"),
        DrawerEntry.FAVORITES to DrawerTarget(
            Destination.LIBRARY, libraryTab = LibraryTab.FAVORITES,
        ),
        DrawerEntry.QUEUE to DrawerTarget(manager = "QUEUE"),
        DrawerEntry.CREATE_PLAYLIST to DrawerTarget(
            Destination.PLAYLISTS,
        ),
        DrawerEntry.MANAGE_PLAYLISTS to DrawerTarget(
            Destination.PLAYLISTS,
        ),
        DrawerEntry.PLAYLIST to DrawerTarget(Destination.PLAYLISTS),
        DrawerEntry.FILES to DrawerTarget(
            Destination.FILES, filesTab = 0,
        ),
        DrawerEntry.RADIO_NETWORK to DrawerTarget(
            Destination.FILES, filesTab = 1,
        ),
        DrawerEntry.THEMES to DrawerTarget(
            Destination.SETTINGS,
            settingsPage = "interface",
            settingsLeaf = "ready_theme",
        ),
        DrawerEntry.SETTINGS to DrawerTarget(Destination.SETTINGS),
        DrawerEntry.ABOUT to DrawerTarget(
            Destination.SETTINGS, settingsPage = "about",
        ),
        DrawerEntry.EXIT to DrawerTarget(),
    )

    fun target(entry: DrawerEntry): DrawerTarget = all.getValue(entry)

    /**
     * A specific sidebar playlist: lands on Playlists with that
     * playlist's detail open, not on the playlists list. The id is
     * carried through so the host can deep-link the detail; a
     * playlist deleted in the meantime simply leaves the list.
     */
    fun playlist(playlistId: Long): DrawerTarget = DrawerTarget(
        Destination.PLAYLISTS,
        playlistId = playlistId,
    )
}
