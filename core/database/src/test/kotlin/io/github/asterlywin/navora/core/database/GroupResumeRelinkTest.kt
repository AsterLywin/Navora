package io.github.asterlywin.navora.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Playlist groups, per-playlist resume, undo-delete snapshots and
 * find-missing-files relink at the repository level.
 */
@RunWith(RobolectricTestRunner::class)
class GroupResumeRelinkTest {

    private lateinit var db: NavoraDatabase
    private lateinit var repository: LibraryRepository

    private fun track(
        id: Long,
        title: String = "Song $id",
        uri: String = "content://media/external/audio/media/$id",
    ) = Track(
        id = id,
        title = title,
        artist = "Artist",
        album = "Album",
        albumArtist = "Artist",
        durationMs = 200_000,
        uri = uri,
        folderPath = "Music",
        sizeBytes = 5_000_000,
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
    fun `group assign and ungroup round trip`() = runBlocking {
        val id = repository.createPlaylist("Road")
        repository.setPlaylistGroup(id, "  Trips  ")
        assertEquals(
            "Trips",
            repository.observePlaylists().first().single().group,
        )
        repository.setPlaylistGroup(id, " ")
        assertNull(repository.observePlaylists().first().single().group)
        repository.setPlaylistGroup(id, "Trips")
        repository.setPlaylistGroup(id, null)
        assertNull(repository.observePlaylists().first().single().group)
    }

    @Test
    fun `resume save clear and duplicate starts without resume`() = runBlocking {
        repository.applyScan(listOf(track(1), track(2)))
        val id = repository.createPlaylist("Long")
        repository.setPlaylistTracks(id, listOf(1, 2))
        repository.savePlaylistResume(id, trackId = 2, positionMs = 61_000, index = 1)
        var playlist = repository.observePlaylists().first().single()
        assertTrue(playlist.hasResume)
        assertEquals(2L, playlist.resumeTrackId)
        assertEquals(61_000L, playlist.resumePositionMs)
        assertEquals(1, playlist.resumeIndex)

        val copyId = repository.duplicatePlaylist(id, "Long copy")!!
        val copy = repository.observePlaylists().first()
            .first { it.id == copyId }
        assertFalse(copy.hasResume)

        repository.clearPlaylistResume(id)
        playlist = repository.observePlaylists().first().first { it.id == id }
        assertFalse(playlist.hasResume)
        assertEquals(-1, playlist.resumeIndex)
    }

    @Test
    fun `undo snapshot restores playlist tracks order group and resume exactly`() =
        runBlocking {
            repository.applyScan(listOf(track(1), track(2), track(3)))
            val id = repository.createPlaylist("Keep me")
            // Duplicates and order must survive the round trip.
            repository.setPlaylistTracks(id, listOf(3, 1, 3, 2))
            repository.setPlaylistGroup(id, "Trips")
            repository.savePlaylistResume(id, trackId = 3, positionMs = 9_000, index = 2)
            val before = repository.observePlaylists().first().single()

            val snapshot = repository.snapshotPlaylist(id)!!
            repository.deletePlaylist(id)
            assertTrue(repository.observePlaylists().first().isEmpty())

            val restoredId = repository.restorePlaylist(snapshot)
            assertEquals(id, restoredId)
            val after = repository.observePlaylists().first().single()
            assertEquals(before.name, after.name)
            assertEquals(before.createdAtMs, after.createdAtMs)
            assertEquals(before.modifiedAtMs, after.modifiedAtMs)
            assertEquals("Trips", after.group)
            assertEquals(3L, after.resumeTrackId)
            assertEquals(9_000L, after.resumePositionMs)
            assertEquals(2, after.resumeIndex)
            assertEquals(
                listOf(3L, 1L, 3L, 2L),
                repository.playlistTracksOnce(id).map { it.id },
            )
        }

    @Test
    fun `deleting the resume track clears the resume point`() = runBlocking {
        repository.applyScan(listOf(track(1), track(2)))
        val id = repository.createPlaylist("P")
        repository.setPlaylistTracks(id, listOf(1, 2))
        repository.savePlaylistResume(id, trackId = 2, positionMs = 1_000, index = 1)
        repository.deleteTracks(listOf(2))
        val playlist = repository.observePlaylists().first().single()
        assertFalse(playlist.hasResume)
        assertEquals(listOf(1L), repository.playlistTracksOnce(id).map { it.id })
    }

    @Test
    fun `relink preserves rating stats favorite and playlist membership`() =
        runBlocking {
            repository.applyScan(listOf(track(1), track(2)))
            repository.setFavorite(1, true)
            repository.setRating(1, 5)
            repository.recordPlay(1, listenedMs = 120_000, atMs = 1_000)
            val playlistId = repository.createPlaylist("P")
            repository.setPlaylistTracks(playlistId, listOf(2, 1))

            val ok = repository.relinkTrack(
                trackId = 1,
                newUri = "content://media/external/audio/media/555",
                folderPath = "Music/Moved",
                sourceRoot = "",
                source = TrackSource.MEDIASTORE,
            )
            assertTrue(ok)
            val relinked = repository.trackById(1)!!
            assertEquals("content://media/external/audio/media/555", relinked.uri)
            assertEquals("Music/Moved", relinked.folderPath)
            assertTrue(relinked.isFavorite)
            assertEquals(5, relinked.rating)
            assertEquals(1, relinked.playCount)
            assertEquals(120_000L, relinked.totalListenedMs)
            assertEquals(
                listOf(2L, 1L),
                repository.playlistTracksOnce(playlistId).map { it.id },
            )
            assertFalse(repository.relinkTrack(999, "content://media/1"))
        }

    @Test
    fun `rescan adopts the relinked row by uri instead of pruning it`() =
        runBlocking {
            repository.applyScan(listOf(track(1), track(2)))
            repository.setRating(1, 4)
            val playlistId = repository.createPlaylist("P")
            repository.setPlaylistTracks(playlistId, listOf(1, 2))
            // File moved: MediaStore now reports it under a new id/uri,
            // and find-missing-files relinked the old row onto it.
            repository.relinkTrack(
                trackId = 1,
                newUri = "content://media/external/audio/media/555",
                folderPath = "Music/Moved",
                sourceRoot = "",
                source = TrackSource.MEDIASTORE,
            )
            repository.applyScan(
                listOf(
                    track(555, uri = "content://media/external/audio/media/555")
                        .copy(folderPath = "Music/Moved"),
                    track(2),
                ),
            )
            // One row for the moved file, still the old id with its data.
            val all = repository.allTracksOnce()
            assertEquals(setOf(1L, 2L), all.map { it.id }.toSet())
            assertEquals(4, repository.trackById(1)!!.rating)
            assertEquals(
                listOf(1L, 2L),
                repository.playlistTracksOnce(playlistId).map { it.id },
            )
        }

    @Test
    fun `backup round trip carries group and resume`() = runBlocking {
        repository.applyScan(listOf(track(1), track(2), track(3)))
        val id = repository.createPlaylist("Road")
        repository.setPlaylistTracks(id, listOf(1, 2, 3))
        repository.setPlaylistGroup(id, "Trips")
        repository.savePlaylistResume(id, trackId = 3, positionMs = 77_000, index = 2)

        val exported = repository.exportBackupData()
        val backupPlaylist = exported.playlists.single()
        assertEquals("Trips", backupPlaylist.groupName)
        assertEquals(2, backupPlaylist.resumeIndex)
        assertEquals(77_000L, backupPlaylist.resumePositionMs)
        assertEquals(
            "content://media/external/audio/media/3",
            backupPlaylist.resumeTrack?.uri,
        )

        // Restore onto the same library: playlist is replaced, group and
        // resume land back on the matched tracks.
        repository.restoreBackupData(
            NavoraBackup(
                createdAtMs = 0,
                settings = emptyMap(),
                playlists = exported.playlists,
                trackData = exported.trackData,
                bookmarks = exported.bookmarks,
                queue = exported.queue,
            ),
        )
        val restored = repository.observePlaylists().first().single()
        assertEquals("Trips", restored.group)
        assertTrue(restored.hasResume)
        assertEquals(3L, restored.resumeTrackId)
        assertEquals(2, restored.resumeIndex)
        assertEquals(77_000L, restored.resumePositionMs)
        assertEquals(
            listOf(1L, 2L, 3L),
            repository.playlistTracksOnce(restored.id).map { it.id },
        )
    }
}
