package io.github.asterlywin.navora.core.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * v4 -> v5: playlist groups + per-playlist resume. A real v4 database
 * (schema exactly as exported for v4) must open as v5 with playlists,
 * tracks and queue intact, reading back ungrouped with no resume point.
 */
@RunWith(RobolectricTestRunner::class)
class Migration4To5Test {

    @Test
    fun `v4 data survives migration to v5`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(DB_NAME)
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(DB_NAME)
                .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        V4_CREATE.forEach { db.execSQL(it) }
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
                    "dateAddedSec,sizeBytes,mimeType,source,isFavorite,rating," +
                    "playCount,lastPlayedAtMs,totalListenedMs,replayGainTrackDb," +
                    "replayGainAlbumDb,replayGainTrackPeak,replayGainAlbumPeak," +
                    "cueStartMs,cueEndMs,sourceRoot,lyricsUri) VALUES " +
                    "(1,'Old Song','Singer','Album','Singer','Rock',2000,180000,1,0," +
                    "'content://media/1',NULL,'Music',10,1000,'audio/mpeg'," +
                    "'MEDIASTORE',1,4,3,100,5000,NULL,NULL,NULL,NULL,0,0,'',NULL)",
            )
            execSQL(
                "INSERT INTO playlists (id,name,createdAtMs,kind,autoUpdate," +
                    "modifiedAtMs,rules) VALUES (1,'Mine',100,'MANUAL',1,200,NULL)",
            )
            execSQL(
                "INSERT INTO playlist_tracks (playlistId,position,trackId) " +
                    "VALUES (1,0,1)",
            )
        }
        helper.close()

        val db = Room.databaseBuilder(context, NavoraDatabase::class.java, DB_NAME)
            .addMigrations(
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
            val playlists = repository.observePlaylists().first()
            assertEquals(1, playlists.size)
            assertEquals("Mine", playlists[0].name)
            assertEquals(1, playlists[0].trackCount)
            // New v5 fields default cleanly.
            assertNull(playlists[0].groupName)
            assertNull(playlists[0].group)
            assertNull(playlists[0].resumeTrackId)
            assertEquals(0L, playlists[0].resumePositionMs)
            assertEquals(-1, playlists[0].resumeIndex)
            assertTrue(!playlists[0].hasResume)
            val tracks = repository.playlistTracksOnce(1)
            assertEquals(listOf(1L), tracks.map { it.id })
            assertEquals(4, tracks[0].rating)

            // And the new columns are writable through the repository.
            repository.setPlaylistGroup(1, "Favorites")
            repository.savePlaylistResume(1, trackId = 1, positionMs = 42_000, index = 0)
            val updated = repository.observePlaylists().first().single()
            assertEquals("Favorites", updated.group)
            assertTrue(updated.hasResume)
            assertEquals(42_000L, updated.resumePositionMs)
        } finally {
            db.close()
            context.deleteDatabase(DB_NAME)
        }
    }

    private companion object {
        const val DB_NAME = "migration-4-5-test.db"
        val V4_CREATE = listOf(
            """CREATE TABLE IF NOT EXISTS `tracks` (`id` INTEGER NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `albumArtist` TEXT NOT NULL, `genre` TEXT, `year` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `trackNumber` INTEGER NOT NULL, `discNumber` INTEGER NOT NULL, `uri` TEXT NOT NULL, `artworkUri` TEXT, `folderPath` TEXT NOT NULL, `dateAddedSec` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `mimeType` TEXT, `source` TEXT NOT NULL, `isFavorite` INTEGER NOT NULL, `rating` INTEGER NOT NULL, `playCount` INTEGER NOT NULL, `lastPlayedAtMs` INTEGER NOT NULL, `totalListenedMs` INTEGER NOT NULL, `replayGainTrackDb` REAL, `replayGainAlbumDb` REAL, `replayGainTrackPeak` REAL, `replayGainAlbumPeak` REAL, `cueStartMs` INTEGER NOT NULL, `cueEndMs` INTEGER NOT NULL, `sourceRoot` TEXT NOT NULL, `lyricsUri` TEXT, PRIMARY KEY(`id`))""",
            """CREATE INDEX IF NOT EXISTS `index_tracks_source_folderPath` ON `tracks` (`source`, `folderPath`)""",
            """CREATE INDEX IF NOT EXISTS `index_tracks_source_sourceRoot` ON `tracks` (`source`, `sourceRoot`)""",
            """CREATE VIRTUAL TABLE IF NOT EXISTS `tracks_fts` USING FTS4(`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, content=`tracks`)""",
            """CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL, `kind` TEXT NOT NULL, `autoUpdate` INTEGER NOT NULL, `modifiedAtMs` INTEGER NOT NULL, `rules` TEXT)""",
            """CREATE TABLE IF NOT EXISTS `playlist_tracks` (`playlistId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `trackId` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `position`))""",
            """CREATE INDEX IF NOT EXISTS `index_playlist_tracks_trackId` ON `playlist_tracks` (`trackId`)""",
            """CREATE TABLE IF NOT EXISTS `queue_items` (`position` INTEGER NOT NULL, `trackId` INTEGER NOT NULL, `originalPosition` INTEGER NOT NULL, PRIMARY KEY(`position`))""",
            """CREATE TABLE IF NOT EXISTS `queue_meta` (`id` INTEGER NOT NULL, `currentIndex` INTEGER NOT NULL, `positionMs` INTEGER NOT NULL, `shuffle` INTEGER NOT NULL, `repeat` TEXT NOT NULL, `smartShuffle` INTEGER NOT NULL, `suspended` INTEGER NOT NULL, PRIMARY KEY(`id`))""",
            """CREATE TABLE IF NOT EXISTS `bookmarks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `trackId` INTEGER NOT NULL, `positionMs` INTEGER NOT NULL, `label` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL, `isAuto` INTEGER NOT NULL)""",
            """CREATE INDEX IF NOT EXISTS `index_bookmarks_trackId_isAuto` ON `bookmarks` (`trackId`, `isAuto`)""",
            """CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)""",
            """INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'fb8056f7d48ebb6b10bb8d3f19df24eb')""",
        )
    }
}
