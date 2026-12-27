package io.github.asterlywin.navora.core.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** v8 -> v9: user_lyrics table; save / blank-delete round trip. */
@RunWith(RobolectricTestRunner::class)
class Migration8To9Test {

    @Test
    fun `v8 database migrates and user lyrics round trip`() { runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(DB_NAME)
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(DB_NAME)
                .callback(object : SupportSQLiteOpenHelper.Callback(8) {
                    override fun onCreate(
                        db: androidx.sqlite.db.SupportSQLiteDatabase,
                    ) {
                        V8_CREATE.forEach { db.execSQL(it) }
                    }

                    override fun onUpgrade(
                        db: androidx.sqlite.db.SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int,
                    ) = Unit
                })
                .build(),
        )
        helper.writableDatabase
        helper.close()

        val db = Room.databaseBuilder(context, NavoraDatabase::class.java, DB_NAME)
            .addMigrations(NavoraDatabase.MIGRATION_8_9)
            .allowMainThreadQueries()
            .build()
        val repository = LibraryRepository(db)
        assertNull(repository.userLyrics(7L))
        repository.saveUserLyrics(7L, "[00:01.00]خط یک")
        assertEquals("[00:01.00]خط یک", repository.userLyrics(7L)?.text)
        repository.saveUserLyrics(7L, "  ")
        assertNull(repository.userLyrics(7L))
        db.close()
        context.deleteDatabase(DB_NAME)
    } }

    private companion object {
        const val DB_NAME = "migration8to9.db"
        val V8_CREATE = listOf(
            "CREATE TABLE IF NOT EXISTS `tracks` (`id` INTEGER NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `albumArtist` TEXT NOT NULL, `genre` TEXT, `year` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `trackNumber` INTEGER NOT NULL, `discNumber` INTEGER NOT NULL, `uri` TEXT NOT NULL, `artworkUri` TEXT, `folderPath` TEXT NOT NULL, `dateAddedSec` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `mimeType` TEXT, `source` TEXT NOT NULL, `isFavorite` INTEGER NOT NULL, `rating` INTEGER NOT NULL, `playCount` INTEGER NOT NULL, `lastPlayedAtMs` INTEGER NOT NULL, `totalListenedMs` INTEGER NOT NULL, `replayGainTrackDb` REAL, `replayGainAlbumDb` REAL, `replayGainTrackPeak` REAL, `replayGainAlbumPeak` REAL, `cueStartMs` INTEGER NOT NULL, `cueEndMs` INTEGER NOT NULL, `sourceRoot` TEXT NOT NULL, `lyricsUri` TEXT, `fileName` TEXT NOT NULL, `dateModifiedMs` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE INDEX IF NOT EXISTS `index_tracks_source_folderPath` ON `tracks` (`source`, `folderPath`)",
            "CREATE INDEX IF NOT EXISTS `index_tracks_source_sourceRoot` ON `tracks` (`source`, `sourceRoot`)",
            "CREATE VIRTUAL TABLE IF NOT EXISTS `tracks_fts` USING FTS4(`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, content=`tracks`)",
            "CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL, `kind` TEXT NOT NULL, `autoUpdate` INTEGER NOT NULL, `modifiedAtMs` INTEGER NOT NULL, `rules` TEXT, `groupName` TEXT, `resumeTrackId` INTEGER, `resumePositionMs` INTEGER NOT NULL, `resumeIndex` INTEGER NOT NULL, `shuffle` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `playlist_tracks` (`playlistId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `trackId` INTEGER NOT NULL, `addedAtMs` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `position`))",
            "CREATE INDEX IF NOT EXISTS `index_playlist_tracks_trackId` ON `playlist_tracks` (`trackId`)",
            "CREATE TABLE IF NOT EXISTS `queue_items` (`position` INTEGER NOT NULL, `trackId` INTEGER NOT NULL, `originalPosition` INTEGER NOT NULL, PRIMARY KEY(`position`))",
            "CREATE TABLE IF NOT EXISTS `queue_meta` (`id` INTEGER NOT NULL, `currentIndex` INTEGER NOT NULL, `positionMs` INTEGER NOT NULL, `shuffle` INTEGER NOT NULL, `repeat` TEXT NOT NULL, `smartShuffle` INTEGER NOT NULL, `suspended` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `bookmarks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `trackId` INTEGER NOT NULL, `positionMs` INTEGER NOT NULL, `label` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL, `isAuto` INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS `index_bookmarks_trackId_isAuto` ON `bookmarks` (`trackId`, `isAuto`)",
            "CREATE TABLE IF NOT EXISTS `lyrics_translations` (`trackId` INTEGER NOT NULL, `text` TEXT NOT NULL, `shift` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`trackId`))",
            "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
            "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '141583cc65227c47df2a8e45eab98ca3')",

        )
    }
}
