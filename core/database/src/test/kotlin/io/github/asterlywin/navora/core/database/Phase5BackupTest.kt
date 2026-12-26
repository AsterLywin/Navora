package io.github.asterlywin.navora.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.model.PlaylistKind
import io.github.asterlywin.navora.core.model.SmartCondition
import io.github.asterlywin.navora.core.model.SmartField
import io.github.asterlywin.navora.core.model.SmartOperator
import io.github.asterlywin.navora.core.model.SmartPlaylistRules
import io.github.asterlywin.navora.core.model.Track
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Phase 5 backup cycle: export from one database, wipe user data, restore
 * into a fresh database whose MediaStore ids differ (fresh install), and
 * verify playlists/statistics/bookmarks land on the matched tracks.
 */
@RunWith(RobolectricTestRunner::class)
class Phase5BackupTest {

    private fun track(id: Long, title: String) = Track(
        id = id,
        title = title,
        artist = "دمونز",
        album = "آلبوم",
        uri = "content://media/external/audio/media/$id",
        durationMs = 200_000,
    )

    @Test
    fun `backup restores onto a fresh install with different ids`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // Source install.
        val sourceDb = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries().build()
        val backup: NavoraBackup
        try {
            val repo = LibraryRepository(sourceDb)
            repo.applyScan(listOf(track(1, "دارمت"), track(2, "دوم"), track(3, "سوم")))
            repo.setFavorite(1, true)
            repo.setRating(1, 5)
            repo.recordPlay(1, 180_000, atMs = 4242)
            repo.recordPlay(1, 20_000, atMs = 5555)
            val playlistId = repo.createPlaylist("شب‌های تهران")
            repo.setPlaylistTracks(playlistId, listOf(2, 1))
            repo.createPlaylist(
                "هوشمند",
                kind = PlaylistKind.SMART,
                rules = SmartPlaylistRules(
                    conditions = listOf(
                        SmartCondition(SmartField.RATING, SmartOperator.AT_LEAST, "4"),
                    ),
                ),
            )
            repo.addBookmark(2, 61_000, "اینجا")
            repo.saveAutoBookmark(3, 90_000)

            val dbData = repo.exportBackupData()
            backup = NavoraBackup(
                createdAtMs = 1000,
                settings = mapOf("theme_mode" to "DARK"),
                playlists = dbData.playlists,
                trackData = dbData.trackData,
                bookmarks = dbData.bookmarks,
                queue = dbData.queue,
            )
            assertEquals(2, backup.playlists.size)
            assertEquals(1, backup.trackData.size)
            assertEquals(2, backup.bookmarks.size)
        } finally {
            sourceDb.close()
        }

        // Fresh install: same music, different MediaStore ids and URIs,
        // plus pre-existing user data that the restore replaces.
        val targetDb = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val repo = LibraryRepository(targetDb)
            repo.applyScan(
                listOf(track(101, "دارمت"), track(102, "دوم"), track(103, "سوم")),
            )
            val oldPlaylist = repo.createPlaylist("قدیمی")
            repo.setPlaylistTracks(oldPlaylist, listOf(103))
            repo.addBookmark(103, 5_000, "قدیمی")

            val report = repo.restoreBackupData(backup)
            assertEquals(2, report.playlistsRestored)
            assertEquals(3, report.playlistTracksRestored) // manual 2 + smart 1
            assertEquals(0, report.playlistTracksSkipped)
            assertEquals(1, report.trackDataApplied)
            assertEquals(2, report.bookmarksRestored)

            val tracks = repo.observeTracks().first().associateBy { it.title }
            val restored = tracks.getValue("دارمت")
            assertTrue(restored.isFavorite)
            assertEquals(5, restored.rating)
            assertEquals(2, restored.playCount)
            assertEquals(5555L, restored.lastPlayedAtMs)
            assertEquals(200_000L, restored.totalListenedMs)

            val playlists = repo.playlistsOnce()
            assertEquals(setOf("شب‌های تهران", "هوشمند"), playlists.map { it.name }.toSet())
            val manual = playlists.first { it.name == "شب‌های تهران" }
            assertEquals(
                listOf("دوم", "دارمت"),
                repo.playlistTracksOnce(manual.id).map { it.title },
            )
            // Smart playlist re-evaluated against restored ratings.
            val smart = playlists.first { it.name == "هوشمند" }
            assertEquals(
                listOf("دارمت"),
                repo.playlistTracksOnce(smart.id).map { it.title },
            )

            val bookmarks = repo.observeBookmarks().first()
            assertEquals(2, bookmarks.size)
            assertTrue(bookmarks.none { it.label == "قدیمی" })
            assertEquals(
                61_000L,
                bookmarks.first { !it.isAuto }.positionMs,
            )
            assertEquals(90_000L, repo.autoBookmark(103)?.positionMs)
        } finally {
            targetDb.close()
        }
    }

    @Test
    fun `restore skips deleted tracks and counts them`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val repo = LibraryRepository(db)
            repo.applyScan(listOf(track(1, "دارمت")))
            val playlistId = repo.createPlaylist("شب")
            repo.setPlaylistTracks(playlistId, listOf(1))
            repo.setFavorite(1, true)
            repo.addBookmark(1, 10_000)
            val dbData = repo.exportBackupData()
            val backup = NavoraBackup(
                0, emptyMap(), dbData.playlists, dbData.trackData,
                dbData.bookmarks, queue = dbData.queue,
            )

            // The track is deleted before restore: everything is skipped,
            // nothing crashes, playlists still come back (empty).
            repo.applyScan(listOf(track(9, "دیگر")))
            val report = repo.restoreBackupData(backup)
            assertEquals(1, report.playlistsRestored)
            assertEquals(0, report.playlistTracksRestored)
            assertEquals(1, report.playlistTracksSkipped)
            assertEquals(1, report.trackDataSkipped)
            assertEquals(1, report.bookmarksSkipped)
            assertEquals(1, repo.playlistsOnce().size)
            assertTrue(repo.observeBookmarks().first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun `queue and playlist modified time survive fresh install`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sourceDb = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries().build()
        val backup: NavoraBackup
        try {
            val repo = LibraryRepository(sourceDb)
            val tracks = listOf(track(1, "یک"), track(2, "دو"), track(3, "سه"))
            repo.applyScan(tracks)
            val playlistId = repo.createPlaylist("صف")
            repo.setPlaylistTracks(playlistId, listOf(1, 2))
            // Shuffled play order, original order kept, mid-track pause.
            repo.saveQueue(
                tracks = listOf(tracks[2], tracks[0], tracks[1]),
                originalTracks = tracks,
                currentIndex = 1,
                positionMs = 42_000,
                shuffle = true,
                repeat = "ALL",
                smartShuffle = false,
                suspended = true,
            )
            val dbData = repo.exportBackupData()
            backup = NavoraBackup(
                0, emptyMap(), dbData.playlists, dbData.trackData,
                dbData.bookmarks, queue = dbData.queue,
            )
            assertEquals(listOf(2, 0, 1), backup.queue!!.originalPositions)
            assertTrue(backup.playlists.first().modifiedAtMs > 0)
        } finally {
            sourceDb.close()
        }

        val targetDb = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val repo = LibraryRepository(targetDb)
            // Fresh install: different ids/URIs, one queued track missing.
            repo.applyScan(listOf(track(101, "یک"), track(103, "سه")))
            repo.saveQueue(
                tracks = listOf(track(101, "یک")),
                originalTracks = listOf(track(101, "یک")),
                currentIndex = 0, positionMs = 0, shuffle = false,
                repeat = "OFF",
            )
            val report = repo.restoreBackupData(backup)
            assertEquals(2, report.queueTracksRestored)
            assertEquals(1, report.queueTracksSkipped)

            val queue = repo.loadQueue()!!
            assertEquals(listOf("سه", "یک"), queue.tracks.map { it.title })
            assertEquals(listOf("یک", "سه"), queue.originalTracks.map { it.title })
            // Saved index pointed at یک (survived, now index 1).
            assertEquals(1, queue.currentIndex)
            assertEquals(42_000L, queue.positionMs)
            assertTrue(queue.shuffle)
            assertEquals("ALL", queue.repeat)
            assertEquals(false, queue.smartShuffle)
            assertTrue(queue.suspended)
            assertEquals(
                backup.playlists.first().modifiedAtMs,
                repo.playlistsOnce().first().modifiedAtMs,
            )

            // A v1 backup (no queue carried) must not wipe the queue.
            repo.restoreBackupData(backup.copy(queue = null))
            assertEquals(2, repo.loadQueue()!!.tracks.size)
        } finally {
            targetDb.close()
        }
    }
}
