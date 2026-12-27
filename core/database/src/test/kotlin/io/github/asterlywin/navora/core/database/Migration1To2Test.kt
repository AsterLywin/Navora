package io.github.asterlywin.navora.core.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Phase 1 -> phase 2 migration: a real v1 database (schema exactly as
 * exported for phase 1) with user data must open as v2 with everything
 * intact and the new defaults in place.
 */
@RunWith(RobolectricTestRunner::class)
class Migration1To2Test {

    @Test
    fun `phase 1 data survives migration to phase 2`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(DB_NAME)
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(DB_NAME)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        V1_CREATE.forEach { db.execSQL(it) }
                    }
                    override fun onUpgrade(
                        db: androidx.sqlite.db.SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int,
                    ) = Unit
                })
                .build(),
        )
        helper.writableDatabase.apply {
            execSQL(
                "INSERT INTO tracks (id,title,artist,album,albumArtist,genre,year," +
                    "durationMs,trackNumber,discNumber,uri,artworkUri,folderPath," +
                    "dateAddedSec,sizeBytes,mimeType,source,isFavorite," +
                    "replayGainTrackDb,replayGainAlbumDb,replayGainTrackPeak," +
                    "replayGainAlbumPeak) VALUES (1,'Old Song','Singer','Album','Singer'," +
                    "'Rock',2000,180000,1,0,'content://media/1',NULL,'Music',10,1000," +
                    "'audio/mpeg','MEDIASTORE',1,NULL,NULL,NULL,NULL)",
            )
            execSQL(
                "INSERT INTO playlists (id,name,createdAtMs) VALUES (1,'Mine',100)",
            )
            execSQL(
                "INSERT INTO playlist_tracks (playlistId,trackId,position) VALUES (1,1,0)",
            )
            execSQL(
                "INSERT INTO queue_items (position,trackId,originalPosition) VALUES (0,1,0)",
            )
            execSQL(
                "INSERT INTO queue_meta (id,currentIndex,positionMs,shuffle,repeat) " +
                    "VALUES (1,0,42000,0,'OFF')",
            )
        }
        helper.close()

        val db = Room.databaseBuilder(context, NavoraDatabase::class.java, DB_NAME)
            .addMigrations(
                NavoraDatabase.MIGRATION_1_2,
                NavoraDatabase.MIGRATION_2_3,
                NavoraDatabase.MIGRATION_3_4,
                NavoraDatabase.MIGRATION_4_5,
                NavoraDatabase.MIGRATION_5_6,
                NavoraDatabase.MIGRATION_6_7,
                NavoraDatabase.MIGRATION_7_8,
                NavoraDatabase.MIGRATION_8_9,
            )
            .allowMainThreadQueries()
            .build()
        try {
            val repository = LibraryRepository(db)
            val tracks = repository.observeTracks().first()
            assertEquals(1, tracks.size)
            assertEquals("Old Song", tracks[0].title)
            assertTrue(tracks[0].isFavorite)
            // New phase 2 fields default cleanly.
            assertEquals(0, tracks[0].rating)
            assertEquals(0, tracks[0].playCount)
            val playlists = repository.observePlaylists().first()
            assertEquals(1, playlists.size)
            assertEquals("Mine", playlists[0].name)
            assertEquals(1, playlists[0].trackCount)
            assertTrue(!playlists[0].isSmart)
            val queue = repository.loadQueue()
            assertEquals(1, queue?.tracks?.size)
            assertEquals(42_000L, queue?.positionMs)
            assertTrue(repository.observeBookmarks().first().isEmpty())
        } finally {
            db.close()
            context.deleteDatabase(DB_NAME)
        }
    }

    private companion object {
        const val DB_NAME = "migration-test.db"
        val V1_CREATE = listOf(
            """CREATE TABLE IF NOT EXISTS `tracks` (`id` INTEGER NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `albumArtist` TEXT NOT NULL, `genre` TEXT, `year` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `trackNumber` INTEGER NOT NULL, `discNumber` INTEGER NOT NULL, `uri` TEXT NOT NULL, `artworkUri` TEXT, `folderPath` TEXT NOT NULL, `dateAddedSec` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `mimeType` TEXT, `source` TEXT NOT NULL, `isFavorite` INTEGER NOT NULL, `replayGainTrackDb` REAL, `replayGainAlbumDb` REAL, `replayGainTrackPeak` REAL, `replayGainAlbumPeak` REAL, PRIMARY KEY(`id`))""",
            """CREATE INDEX IF NOT EXISTS `index_tracks_album` ON `tracks` (`album`)""",
            """CREATE INDEX IF NOT EXISTS `index_tracks_artist` ON `tracks` (`artist`)""",
            """CREATE INDEX IF NOT EXISTS `index_tracks_folderPath` ON `tracks` (`folderPath`)""",
            """CREATE INDEX IF NOT EXISTS `index_tracks_source` ON `tracks` (`source`)""",
            """CREATE VIRTUAL TABLE IF NOT EXISTS `tracks_fts` USING FTS4(`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, content=`tracks`)""",
            """CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL)""",
            """CREATE TABLE IF NOT EXISTS `playlist_tracks` (`playlistId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `trackId` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `position`))""",
            """CREATE INDEX IF NOT EXISTS `index_playlist_tracks_playlistId` ON `playlist_tracks` (`playlistId`)""",
            """CREATE INDEX IF NOT EXISTS `index_playlist_tracks_trackId` ON `playlist_tracks` (`trackId`)""",
            """CREATE TABLE IF NOT EXISTS `queue_items` (`position` INTEGER NOT NULL, `trackId` INTEGER NOT NULL, `originalPosition` INTEGER NOT NULL, PRIMARY KEY(`position`))""",
            """CREATE TABLE IF NOT EXISTS `queue_meta` (`id` INTEGER NOT NULL, `currentIndex` INTEGER NOT NULL, `positionMs` INTEGER NOT NULL, `shuffle` INTEGER NOT NULL, `repeat` TEXT NOT NULL, PRIMARY KEY(`id`))""",
            """CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)""",
            """INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '8dee7b8655913ec9d80071ed456666f6')""",
        )
    }
}
