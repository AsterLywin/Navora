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

            val (playlists, trackData, bookmarks) = repo.exportBackupData()
            backup = NavoraBackup(
                createdAtMs = 1000,
                settings = mapOf("theme_mode" to "DARK"),
                playlists = playlists,
                trackData = trackData,
                bookmarks = bookmarks,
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
            val (playlists, trackData, bookmarks) = repo.exportBackupData()
            val backup = NavoraBackup(0, emptyMap(), playlists, trackData, bookmarks)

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
}
