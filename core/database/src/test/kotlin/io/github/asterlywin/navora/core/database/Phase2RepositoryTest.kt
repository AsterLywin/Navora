package io.github.asterlywin.navora.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.model.PlaylistKind
import io.github.asterlywin.navora.core.model.SmartCondition
import io.github.asterlywin.navora.core.model.SmartField
import io.github.asterlywin.navora.core.model.SmartOperator
import io.github.asterlywin.navora.core.model.SmartPlaylistRules
import io.github.asterlywin.navora.core.model.Track
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class Phase2RepositoryTest {

    private lateinit var db: NavoraDatabase
    private lateinit var repository: LibraryRepository

    private fun track(
        id: Long,
        title: String = "T$id",
        artist: String = "Artist",
        genre: String? = "Rock",
    ) = Track(
        id = id, title = title, artist = artist, album = "Album", albumArtist = artist,
        genre = genre, year = 2000, durationMs = 3_600_000,
        uri = "content://media/$id", folderPath = "Music",
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LibraryRepository(db)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `rating and stats survive rescan and clamp hostile values`() = runBlocking {
        repository.applyScan(listOf(track(1), track(2)))
        repository.setRating(1, 5)
        repository.setRating(2, 99)
        repository.recordPlay(1, listenedMs = 60_000, atMs = 123_456)
        repository.addListened(1, 10_000)

        // Rescan with fresh scanner data must not wipe user data.
        repository.applyScan(listOf(track(1, "Renamed"), track(2)))
        val tracks = repository.observeTracks().first().associateBy { it.id }
        assertEquals(5, tracks[1]?.rating)
        assertEquals(5, tracks[2]?.rating)
        assertEquals(1, tracks[1]?.playCount)
        assertEquals(123_456L, tracks[1]?.lastPlayedAtMs)
        assertEquals(70_000L, tracks[1]?.totalListenedMs)
    }

    @Test
    fun `smart playlist auto-updates on rating favorite scan and stats`() = runBlocking {
        repository.applyScan(listOf(track(1), track(2), track(3, genre = "Pop")))
        val rules = SmartPlaylistRules(
            conditions = listOf(
                SmartCondition(SmartField.RATING, SmartOperator.AT_LEAST, "4"),
            ),
        )
        val id = repository.createPlaylist("Top rated", PlaylistKind.SMART, rules, true)
        assertTrue(repository.playlistTracksOnce(id).isEmpty())

        repository.setRating(2, 5)
        assertEquals(listOf(2L), repository.playlistTracksOnce(id).map { it.id })

        repository.setRating(2, 1)
        assertTrue(repository.playlistTracksOnce(id).isEmpty())

        // Library change (scan) also refreshes.
        repository.applyScan(listOf(track(1), track(2), track(3, genre = "Pop"), track(4)))
        repository.setRating(4, 4)
        assertEquals(listOf(4L), repository.playlistTracksOnce(id).map { it.id })

        val playlist = repository.observePlaylists().first().first { it.id == id }
        assertTrue(playlist.isSmart)
        assertEquals(rules, playlist.rules)
    }

    @Test
    fun `smart playlist with auto-update off waits for manual refresh`() = runBlocking {
        repository.applyScan(listOf(track(1), track(2)))
        val rules = SmartPlaylistRules(
            conditions = listOf(
                SmartCondition(SmartField.FAVORITE, SmartOperator.IS_TRUE),
            ),
        )
        val id = repository.createPlaylist("Favs", PlaylistKind.SMART, rules, false)
        repository.setFavorite(1, true)
        assertTrue(repository.playlistTracksOnce(id).isEmpty())
        repository.refreshSmartPlaylist(id)
        assertEquals(listOf(1L), repository.playlistTracksOnce(id).map { it.id })
        // Manual additions to a smart playlist are refused.
        repository.addToPlaylist(id, listOf(2L))
        assertEquals(listOf(1L), repository.playlistTracksOnce(id).map { it.id })
    }

    @Test
    fun `bookmarks auto manual resume and prune`() = runBlocking {
        repository.applyScan(listOf(track(1, "Audiobook"), track(2)))
        repository.saveAutoBookmark(1, 600_000)
        repository.saveAutoBookmark(1, 900_000)
        val auto = repository.autoBookmark(1)
        assertEquals(900_000L, auto?.positionMs)
        assertEquals(1, repository.observeBookmarksForTrack(1).first().count { it.isAuto })

        val manualId = repository.addBookmark(1, 1_200_000, "Chapter 5")
        assertEquals(2, repository.observeBookmarks().first().size)
        repository.deleteBookmark(manualId)
        assertEquals(1, repository.observeBookmarks().first().size)

        // Track deleted by rescan: its bookmarks and playlist rows prune.
        val playlistId = repository.createPlaylist("Manual")
        repository.setPlaylistTracks(playlistId, listOf(1L, 2L))
        repository.applyScan(listOf(track(2)))
        assertTrue(repository.observeBookmarks().first().isEmpty())
        assertEquals(listOf(2L), repository.playlistTracksOnce(playlistId).map { it.id })
    }

    @Test
    fun `bookmark toggle remove and undo restore exactly`() = runBlocking {
        repository.applyScan(listOf(track(1), track(2)))
        repository.saveAutoBookmark(1, 900_000)
        repository.addBookmark(1, 60_000, "Intro")
        repository.addBookmark(1, 120_000, "Chorus")
        repository.addBookmark(2, 30_000)

        val removed = repository.removeUserBookmarks(1)
        assertEquals(listOf(60_000L, 120_000L), removed.map { it.positionMs })
        assertEquals(listOf("Intro", "Chorus"), removed.map { it.label })
        // Auto resume point and other tracks untouched.
        val remaining = repository.observeBookmarksForTrack(1).first()
        assertEquals(1, remaining.size)
        assertTrue(remaining.single().isAuto)
        assertEquals(1, repository.observeBookmarksForTrack(2).first().size)
        // Removing again is a no-op.
        assertTrue(repository.removeUserBookmarks(1).isEmpty())

        repository.restoreBookmarks(removed)
        val restored = repository.observeBookmarksForTrack(1).first()
            .filter { !it.isAuto }
        assertEquals(listOf(60_000L, 120_000L), restored.map { it.positionMs })
        assertEquals(listOf("Intro", "Chorus"), restored.map { it.label })
    }

    @Test
    fun `duplicate playlist copies contents and kind`() = runBlocking {
        repository.applyScan(listOf(track(1), track(2)))
        val manual = repository.createPlaylist("Mine")
        repository.setPlaylistTracks(manual, listOf(2L, 1L))
        val copy = repository.duplicatePlaylist(manual, "Mine (copy)")
        assertEquals(listOf(2L, 1L), repository.playlistTracksOnce(copy!!).map { it.id })

        val smart = repository.createPlaylist(
            "All",
            PlaylistKind.SMART,
            SmartPlaylistRules(),
            true,
        )
        val smartCopy = repository.duplicatePlaylist(smart, "All (copy)")
        val copied = repository.observePlaylists().first().first { it.id == smartCopy }
        assertTrue(copied.isSmart)
        assertEquals(2, copied.trackCount)
    }

    @Test
    fun `empty and large library stay safe`() = runBlocking {
        val id = repository.createPlaylist(
            "Empty smart",
            PlaylistKind.SMART,
            SmartPlaylistRules(
                conditions = listOf(
                    SmartCondition(SmartField.RATING, SmartOperator.AT_LEAST, "5"),
                ),
            ),
            true,
        )
        assertTrue(repository.playlistTracksOnce(id).isEmpty())
        repository.applyScan((1L..1_500L).map { track(it) })
        repository.setRating(1_500, 5)
        assertEquals(listOf(1_500L), repository.playlistTracksOnce(id).map { it.id })
        repository.refreshSmartPlaylists()
        assertEquals(listOf(1_500L), repository.playlistTracksOnce(id).map { it.id })
    }
}
