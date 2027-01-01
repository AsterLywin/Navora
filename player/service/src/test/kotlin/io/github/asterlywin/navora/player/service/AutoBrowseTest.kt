package io.github.asterlywin.navora.player.service

import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 5 Android Auto browse tree over a small library. */
class AutoBrowseTest {

    private val titles = AutoBrowse.Titles(
        songs = "Songs", albums = "Albums", artists = "Artists",
        playlists = "Playlists", favorites = "Favorites", appName = "Navora",
    )

    private fun track(
        id: Long,
        title: String,
        artist: String = "دمونز",
        album: String = "آلبوم یک",
        favorite: Boolean = false,
        trackNumber: Int = 0,
    ) = Track(
        id = id, title = title, artist = artist, album = album,
        uri = "content://media/$id", durationMs = 200_000,
        isFavorite = favorite, trackNumber = trackNumber,
    )

    private val tracks = listOf(
        track(1, "دارمت", favorite = true, trackNumber = 2),
        track(2, "اول", trackNumber = 1),
        track(3, "دیگر", artist = "خواننده‌ی دیگر", album = "آلبوم دو"),
    )
    private val playlists = listOf(
        Playlist(id = 7, name = "شب", createdAtMs = 1, trackCount = 2),
    )
    private val playlistTracks = mapOf(7L to listOf(tracks[2], tracks[0]))

    @Test
    fun `root categories and children resolve`() {
        val root = AutoBrowse.children(
            AutoBrowse.ROOT_ID, tracks, playlists, playlistTracks, titles,
        )
        assertEquals(5, root.size)
        assertTrue(root.all { it.isBrowsable })

        val songs = AutoBrowse.children(
            AutoBrowse.SONGS_ID, tracks, playlists, playlistTracks, titles,
        )
        assertEquals(3, songs.size)
        assertTrue(songs.all { it.isPlayable })

        val favorites = AutoBrowse.children(
            AutoBrowse.FAVORITES_ID, tracks, playlists, playlistTracks, titles,
        )
        assertEquals(listOf("track:1"), favorites.map { it.mediaId })

        val albums = AutoBrowse.children(
            AutoBrowse.ALBUMS_ID, tracks, playlists, playlistTracks, titles,
        )
        assertEquals(2, albums.size)
        val albumChildren = AutoBrowse.children(
            albums.first { it.title == "آلبوم یک" }.mediaId,
            tracks, playlists, playlistTracks, titles,
        )
        // Album order by track number.
        assertEquals(listOf("track:2", "track:1"), albumChildren.map { it.mediaId })

        val playlistChildren = AutoBrowse.children(
            "playlist:7", tracks, playlists, playlistTracks, titles,
        )
        assertEquals(listOf("track:3", "track:1"), playlistChildren.map { it.mediaId })
    }

    @Test
    fun `search matches every word and folds Arabic letters`() {
        assertEquals(
            listOf("track:1"),
            AutoBrowse.search("دارمت دمونز", tracks).map { it.mediaId },
        )
        // Arabic ي in the query still finds Persian ی titles/artists.
        assertEquals(
            listOf("track:3"),
            AutoBrowse.search("ديگر", tracks).map { it.mediaId },
        )
        assertTrue(AutoBrowse.search("", tracks).isEmpty())
        assertTrue(AutoBrowse.search("ناموجود", tracks).isEmpty())
    }

    @Test
    fun `stale and hostile ids never crash`() {
        assertNull(AutoBrowse.item("track:999", tracks, playlists, playlistTracks, titles))
        assertNull(AutoBrowse.item("garbage", tracks, playlists, playlistTracks, titles))
        assertTrue(
            AutoBrowse.children("album:%zz", tracks, playlists, playlistTracks, titles)
                .isEmpty(),
        )
        assertTrue(
            AutoBrowse.children("playlist:abc", tracks, playlists, playlistTracks, titles)
                .isEmpty(),
        )
        assertNull(
            AutoBrowse.expandForPlayback(
                "track:999", tracks, playlists, playlistTracks, titles,
            ),
        )
    }

    @Test
    fun `playing a track expands to its album, a playlist to its tracks`() {
        val (queue, start) = AutoBrowse.expandForPlayback(
            "track:1", tracks, playlists, playlistTracks, titles,
        )!!
        assertEquals(listOf(2L, 1L), queue.map { it.id })
        assertEquals(1, start)

        val (playlistQueue, playlistStart) = AutoBrowse.expandForPlayback(
            "playlist:7", tracks, playlists, playlistTracks, titles,
        )!!
        assertEquals(listOf(3L, 1L), playlistQueue.map { it.id })
        assertEquals(0, playlistStart)
    }

    @Test
    fun `children window pages without building every node`() {
        val many = (1L..50L).map { track(it, "Song %02d".format(it)) }
        val page = AutoBrowse.children(
            AutoBrowse.SONGS_ID, many, playlists, playlistTracks, titles,
            offset = 10, limit = 5,
        )
        assertEquals(5, page.size)
        val all = AutoBrowse.children(
            AutoBrowse.SONGS_ID, many, playlists, playlistTracks, titles,
        )
        assertEquals(all.drop(10).take(5).map { it.mediaId }, page.map { it.mediaId })
        assertTrue(
            AutoBrowse.children(
                AutoBrowse.SONGS_ID, many, playlists, playlistTracks, titles,
                offset = 1_000, limit = 5,
            ).isEmpty(),
        )
    }

    // -- Visibility gates (audit item 6) --------------------------------

    private val allHidden = AutoBrowse.Visibility(
        showLibrary = false, showFavorites = false, showFolders = false,
    )
    private val favoritesOnly = AutoBrowse.Visibility(
        showLibrary = false, showFavorites = true, showFolders = false,
    )

    @Test
    fun `search respects visibility instead of bypassing it`() {
        assertTrue(AutoBrowse.search("دارمت", tracks, allHidden).isEmpty())
        // Track 1 is the favorite; track 3 is not.
        assertEquals(
            listOf("track:1"),
            AutoBrowse.search("دارمت", tracks, favoritesOnly).map { it.mediaId },
        )
        assertTrue(AutoBrowse.search("دیگر", tracks, favoritesOnly).isEmpty())
    }

    @Test
    fun `stale track id does not resolve or expand when hidden`() {
        assertNull(
            AutoBrowse.item("track:1", tracks, playlists, playlistTracks, titles, allHidden),
        )
        assertNull(
            AutoBrowse.expandForPlayback(
                "track:1", tracks, playlists, playlistTracks, titles, allHidden,
            ),
        )
        // Favorites-only: the favorite expands, the non-favorite does not.
        assertTrue(
            AutoBrowse.item(
                "track:1", tracks, playlists, playlistTracks, titles, favoritesOnly,
            ) != null,
        )
        assertNull(
            AutoBrowse.expandForPlayback(
                "track:3", tracks, playlists, playlistTracks, titles, favoritesOnly,
            ),
        )
    }

    @Test
    fun `folders visibility reaches tracks that live in a folder`() {
        val inFolder = tracks[2].copy(folderPath = "Music/Rock")
        val foldersOnly = AutoBrowse.Visibility(
            showLibrary = false, showFavorites = false, showFolders = true,
        )
        assertTrue(foldersOnly.canSee(inFolder))
        // No folder path: not reachable through folders alone.
        assertTrue(!foldersOnly.canSee(tracks[2]))
        assertEquals(
            listOf("track:3"),
            AutoBrowse.search("دیگر", listOf(inFolder), foldersOnly).map { it.mediaId },
        )
    }

    @Test
    fun `resumption is gated when every category is hidden`() {
        val auto = "com.google.android.projection.gearhead"
        // Display-only request from the car: hidden categories hide
        // the resume entry too.
        assertTrue(!AutoBrowse.canResume(allHidden, false, auto))
        assertTrue(AutoBrowse.canResume(favoritesOnly, false, auto))
        assertTrue(AutoBrowse.canResume(AutoBrowse.Visibility(), false, auto))
        // An explicit play press (headset/Bluetooth/system controls
        // after process death) always resumes the saved queue — the
        // category switches govern browsing, not playback.
        assertTrue(AutoBrowse.canResume(allHidden, true, auto))
        assertTrue(AutoBrowse.canResume(allHidden, true, null))
        // SystemUI's media controls may always show the resume entry.
        assertTrue(
            AutoBrowse.canResume(allHidden, false, "com.android.systemui"),
        )
        assertTrue(AutoBrowse.canResume(allHidden, false, null))
    }

    @Test
    fun `browse ids are recognised for the drop-hidden rule`() {
        assertTrue(AutoBrowse.isBrowseId("track:1"))
        assertTrue(AutoBrowse.isBrowseId("album:x|y"))
        assertTrue(AutoBrowse.isBrowseId(AutoBrowse.SONGS_ID))
        assertTrue(!AutoBrowse.isBrowseId("42"))
        assertTrue(!AutoBrowse.isBrowseId("content://media/42"))
    }
}
