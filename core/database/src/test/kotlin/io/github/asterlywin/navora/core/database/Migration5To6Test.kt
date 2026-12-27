package io.github.asterlywin.navora.core.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * v5 -> v6: sort data — tracks.fileName, tracks.dateModifiedMs and the
 * playlist membership timestamp playlist_tracks.addedAtMs. A real v5
 * database must open as v6 with everything intact; pre-v6 rows read the
 * new fields as unknown ("" / 0), new members get stamped, and a reorder
 * preserves the stamps.
 */
@RunWith(RobolectricTestRunner::class)
class Migration5To6Test {

    @Test
    fun `v5 data survives migration to v6 and stamps work`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(DB_NAME)
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(DB_NAME)
                .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                    override fun onCreate(
                        db: androidx.sqlite.db.SupportSQLiteDatabase,
                    ) {
                        V5_CREATE.forEach { db.execSQL(it) }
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
                    "modifiedAtMs,rules,groupName,resumeTrackId," +
                    "resumePositionMs,resumeIndex) VALUES " +
                    "(1,'Mine',100,'MANUAL',1,200,NULL,NULL,NULL,0,-1)",
            )
            execSQL(
                "INSERT INTO playlist_tracks (playlistId,position,trackId) " +
                    "VALUES (1,0,1)",
            )
        }
        helper.close()

        val db = Room.databaseBuilder(context, NavoraDatabase::class.java, DB_NAME)
            .addMigrations(
                NavoraDatabase.MIGRATION_5_6,
                NavoraDatabase.MIGRATION_6_7,
                NavoraDatabase.MIGRATION_7_8,
                NavoraDatabase.MIGRATION_8_9,
            )
            .allowMainThreadQueries()
            .build()
        try {
            val repository = LibraryRepository(db)
            val before = repository.playlistTracksOnce(1).single()
            assertEquals("Old Song", before.title)
            // Pre-v6 rows: new sort fields unknown, not fabricated.
            assertEquals("", before.fileName)
            assertEquals(0L, before.dateModifiedMs)
            assertEquals(0L, before.playlistAddedAtMs)

            // New columns writable; a new member gets an added-at stamp.
            repository.upsertExternal(
                Track(
                    id = 2,
                    title = "New Song",
                    artist = "Singer",
                    album = "",
                    durationMs = 60_000,
                    uri = "content://media/2",
                    source = TrackSource.MEDIASTORE,
                    fileName = "new-song.mp3",
                    dateModifiedMs = 1_700_000_000_000,
                ),
            )
            repository.addToPlaylist(1, listOf(2))
            val after = repository.playlistTracksOnce(1)
            assertEquals(listOf(1L, 2L), after.map { it.id })
            assertEquals("new-song.mp3", after[1].fileName)
            assertEquals(1_700_000_000_000, after[1].dateModifiedMs)
            assertTrue(after[1].playlistAddedAtMs > 0)
            // The pre-v6 member keeps its unknown stamp.
            assertEquals(0L, after[0].playlistAddedAtMs)
            val stamp = after[1].playlistAddedAtMs

            // Reorder preserves stamps occurrence-wise.
            repository.setPlaylistTracks(1, listOf(2, 1))
            val reordered = repository.observePlaylistTracks(1).first()
            assertEquals(listOf(2L, 1L), reordered.map { it.id })
            assertEquals(stamp, reordered[0].playlistAddedAtMs)
            assertEquals(0L, reordered[1].playlistAddedAtMs)
        } finally {
            db.close()
            context.deleteDatabase(DB_NAME)
        }
    }

    private companion object {
        const val DB_NAME = "migration-5-6-test.db"
        // Exactly the exported v5 schema (v4 + playlist group/resume).
        val V5_CREATE = listOf(
            """CREATE TABLE IF NOT EXISTS `tracks` (`id` INTEGER NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `albumArtist` TEXT NOT NULL, `genre` TEXT, `year` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `trackNumber` INTEGER NOT NULL, `discNumber` INTEGER NOT NULL, `uri` TEXT NOT NULL, `artworkUri` TEXT, `folderPath` TEXT NOT NULL, `dateAddedSec` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `mimeType` TEXT, `source` TEXT NOT NULL, `isFavorite` INTEGER NOT NULL, `rating` INTEGER NOT NULL, `playCount` INTEGER NOT NULL, `lastPlayedAtMs` INTEGER NOT NULL, `totalListenedMs` INTEGER NOT NULL, `replayGainTrackDb` REAL, `replayGainAlbumDb` REAL, `replayGainTrackPeak` REAL, `replayGainAlbumPeak` REAL, `cueStartMs` INTEGER NOT NULL, `cueEndMs` INTEGER NOT NULL, `sourceRoot` TEXT NOT NULL, `lyricsUri` TEXT, PRIMARY KEY(`id`))""",
            """CREATE INDEX IF NOT EXISTS `index_tracks_source_folderPath` ON `tracks` (`source`, `folderPath`)""",
            """CREATE INDEX IF NOT EXISTS `index_tracks_source_sourceRoot` ON `tracks` (`source`, `sourceRoot`)""",
            """CREATE VIRTUAL TABLE IF NOT EXISTS `tracks_fts` USING FTS4(`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, content=`tracks`)""",
            """CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL, `kind` TEXT NOT NULL, `autoUpdate` INTEGER NOT NULL, `modifiedAtMs` INTEGER NOT NULL, `rules` TEXT, `groupName` TEXT, `resumeTrackId` INTEGER, `resumePositionMs` INTEGER NOT NULL DEFAULT 0, `resumeIndex` INTEGER NOT NULL DEFAULT -1)""",
            """CREATE TABLE IF NOT EXISTS `playlist_tracks` (`playlistId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `trackId` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `position`))""",
            """CREATE INDEX IF NOT EXISTS `index_playlist_tracks_trackId` ON `playlist_tracks` (`trackId`)""",
            """CREATE TABLE IF NOT EXISTS `queue_items` (`position` INTEGER NOT NULL, `trackId` INTEGER NOT NULL, `originalPosition` INTEGER NOT NULL, PRIMARY KEY(`position`))""",
            """CREATE TABLE IF NOT EXISTS `queue_meta` (`id` INTEGER NOT NULL, `currentIndex` INTEGER NOT NULL, `positionMs` INTEGER NOT NULL, `shuffle` INTEGER NOT NULL, `repeat` TEXT NOT NULL, `smartShuffle` INTEGER NOT NULL, `suspended` INTEGER NOT NULL, PRIMARY KEY(`id`))""",
            """CREATE TABLE IF NOT EXISTS `bookmarks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `trackId` INTEGER NOT NULL, `positionMs` INTEGER NOT NULL, `label` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL, `isAuto` INTEGER NOT NULL)""",
            """CREATE INDEX IF NOT EXISTS `index_bookmarks_trackId_isAuto` ON `bookmarks` (`trackId`, `isAuto`)""",
            """CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)""",
        )
    }
}
