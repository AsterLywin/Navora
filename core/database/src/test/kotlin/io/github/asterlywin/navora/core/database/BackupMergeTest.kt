package io.github.asterlywin.navora.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.model.BackupBookmark
import io.github.asterlywin.navora.core.model.BackupPlaylist
import io.github.asterlywin.navora.core.model.BackupQueue
import io.github.asterlywin.navora.core.model.BackupRestoreMode
import io.github.asterlywin.navora.core.model.BackupRestoreOptions
import io.github.asterlywin.navora.core.model.BackupSection
import io.github.asterlywin.navora.core.model.BackupTrackData
import io.github.asterlywin.navora.core.model.BackupTrackRef
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.model.PlaylistKind
import io.github.asterlywin.navora.core.model.Track
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Selective merge restore (audit 9): chosen sections only, merge folds
 * playlists/bookmarks/queue by identity without duplicates, track data
 * keeps the better value, and replace stays the historic behaviour.
 */
@RunWith(RobolectricTestRunner::class)
class BackupMergeTest {

    private fun track(id: Long, title: String) = Track(
        id = id,
        title = title,
        artist = "هنرمند",
        album = "آلبوم",
        uri = "content://media/external/audio/media/$id",
        durationMs = 200_000,
    )

    private fun ref(title: String) = BackupTrackRef(
        uri = "content://other/$title",
        title = title,
        artist = "هنرمند",
        album = "آلبوم",
        durationMs = 200_000,
    )

    private fun playlist(
        name: String,
        vararg titles: String,
        group: String? = null,
    ) = BackupPlaylist(
        name = name,
        createdAtMs = 1,
        kind = PlaylistKind.MANUAL,
        autoUpdate = false,
        rules = null,
        tracks = titles.map { ref(it) },
        groupName = group,
    )

    private fun backup(
        playlists: List<BackupPlaylist> = emptyList(),
        trackData: List<BackupTrackData> = emptyList(),
        bookmarks: List<BackupBookmark> = emptyList(),
        queue: BackupQueue? = null,
    ) = NavoraBackup(
        createdAtMs = 0,
        settings = emptyMap(),
        playlists = playlists,
        trackData = trackData,
        bookmarks = bookmarks,
        queue = queue,
    )

    private suspend fun seededRepo(db: NavoraDatabase): LibraryRepository {
        val repo = LibraryRepository(db)
        repo.applyScan(
            listOf(track(1, "یک"), track(2, "دو"), track(3, "سه")),
        )
        return repo
    }

    @Test
    fun `merge folds same playlist dedupes tracks keeps others`() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val db = Room.inMemoryDatabaseBuilder(
                context, NavoraDatabase::class.java,
            ).allowMainThreadQueries().build()
            try {
                val repo = seededRepo(db)
                val existing = repo.createPlaylist("شب")
                repo.setPlaylistTracks(existing, listOf(1, 2))
                val keep = repo.createPlaylist("نگه‌دار")
                repo.setPlaylistTracks(keep, listOf(3))

                val report = repo.restoreBackupData(
                    backup(
                        playlists = listOf(
                            playlist("شب", "دو", "سه"),
                            playlist("تازه", "یک"),
                            // Duplicate inside the backup folds too.
                            playlist("تازه", "دو"),
                        ),
                    ),
                    BackupRestoreOptions(mode = BackupRestoreMode.MERGE),
                )
                assertEquals(1, report.playlistsRestored)
                assertEquals(2, report.playlistsMerged)

                val playlists = repo.playlistsOnce()
                assertEquals(
                    setOf("شب", "نگه‌دار", "تازه"),
                    playlists.map { it.name }.toSet(),
                )
                val night = playlists.first { it.name == "شب" }
                assertEquals(
                    listOf("یک", "دو", "سه"),
                    repo.playlistTracksOnce(night.id).map { it.title },
                )
                val fresh = playlists.first { it.name == "تازه" }
                assertEquals(
                    listOf("یک", "دو"),
                    repo.playlistTracksOnce(fresh.id).map { it.title },
                )
            } finally {
                db.close()
            }
        }

    @Test
    fun `merge different group does not fold`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(
            context, NavoraDatabase::class.java,
        ).allowMainThreadQueries().build()
        try {
            val repo = seededRepo(db)
            val existing = repo.createPlaylist("شب")
            repo.setPlaylistTracks(existing, listOf(1))
            val report = repo.restoreBackupData(
                backup(
                    playlists = listOf(
                        playlist("شب", "دو", group = "گروه"),
                    ),
                ),
                BackupRestoreOptions(mode = BackupRestoreMode.MERGE),
            )
            assertEquals(1, report.playlistsRestored)
            assertEquals(0, report.playlistsMerged)
            assertEquals(2, repo.playlistsOnce().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun `selective sections leave unchosen data untouched`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(
            context, NavoraDatabase::class.java,
        ).allowMainThreadQueries().build()
        try {
            val repo = seededRepo(db)
            val existing = repo.createPlaylist("موجود")
            repo.setPlaylistTracks(existing, listOf(1))
            repo.addBookmark(1, 5_000, "موجود")
            repo.setRating(1, 2)

            // Only bookmarks chosen, replace mode: playlist + rating stay.
            repo.restoreBackupData(
                backup(
                    playlists = listOf(playlist("جایگزین", "دو")),
                    trackData = listOf(
                        BackupTrackData(ref("یک"), true, 5, 9, 99, 99),
                    ),
                    bookmarks = listOf(
                        BackupBookmark(ref("دو"), 7_000, "تازه", 1, false),
                    ),
                ),
                BackupRestoreOptions(
                    sections = setOf(BackupSection.BOOKMARKS),
                ),
            )
            assertEquals(
                listOf("موجود"),
                repo.playlistsOnce().map { it.name },
            )
            val track = repo.observeTracks().first().first { it.id == 1L }
            assertEquals(2, track.rating)
            assertTrue(!track.isFavorite)
            val bookmarks = repo.observeBookmarks().first()
            assertEquals(1, bookmarks.size)
            assertEquals("تازه", bookmarks.first().label)
        } finally {
            db.close()
        }
    }

    @Test
    fun `merge track data keeps better values and bookmarks dedupe`() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val db = Room.inMemoryDatabaseBuilder(
                context, NavoraDatabase::class.java,
            ).allowMainThreadQueries().build()
            try {
                val repo = seededRepo(db)
                repo.setRating(1, 4)
                repo.recordPlay(1, 100_000, atMs = 500)
                repo.addBookmark(1, 10_000, "اینجا")

                val report = repo.restoreBackupData(
                    backup(
                        trackData = listOf(
                            BackupTrackData(
                                ref("یک"),
                                isFavorite = true,
                                rating = 2,
                                playCount = 7,
                                lastPlayedAtMs = 100,
                                totalListenedMs = 50_000,
                            ),
                        ),
                        bookmarks = listOf(
                            BackupBookmark(ref("یک"), 10_000, "اینجا", 1, false),
                            BackupBookmark(ref("یک"), 20_000, "دوم", 1, false),
                        ),
                    ),
                    BackupRestoreOptions(mode = BackupRestoreMode.MERGE),
                )
                assertEquals(1, report.bookmarksDuplicated)
                val track = repo.observeTracks().first().first { it.id == 1L }
                assertTrue(track.isFavorite)
                assertEquals(4, track.rating)
                assertEquals(7, track.playCount)
                assertEquals(500L, track.lastPlayedAtMs)
                assertEquals(100_000L, track.totalListenedMs)
                assertEquals(2, repo.observeBookmarks().first().size)
            } finally {
                db.close()
            }
        }

    @Test
    fun `merge queue appends missing and preserves current`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(
            context, NavoraDatabase::class.java,
        ).allowMainThreadQueries().build()
        try {
            val repo = seededRepo(db)
            repo.saveQueue(
                tracks = listOf(track(1, "یک")),
                originalTracks = listOf(track(1, "یک")),
                currentIndex = 0,
                positionMs = 3_000,
                shuffle = false,
                repeat = "OFF",
            )
            repo.restoreBackupData(
                backup(
                    queue = BackupQueue(
                        tracks = listOf(ref("یک"), ref("دو")),
                        originalPositions = listOf(0, 1),
                        currentIndex = 1,
                        positionMs = 9_000,
                        shuffle = true,
                        repeat = "ALL",
                        smartShuffle = true,
                        suspended = false,
                    ),
                ),
                BackupRestoreOptions(mode = BackupRestoreMode.MERGE),
            )
            val queue = repo.loadQueue()!!
            assertEquals(
                listOf("یک", "دو"),
                queue.tracks.map { it.title },
            )
            assertEquals(0, queue.currentIndex)
            assertEquals(3_000L, queue.positionMs)
        } finally {
            db.close()
        }
    }
}
