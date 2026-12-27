package io.github.asterlywin.navora.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TrackEntity::class,
        TrackFts::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        QueueItemEntity::class,
        QueueMetaEntity::class,
        BookmarkEntity::class,
        LyricsTranslationEntity::class,
        UserLyricsEntity::class,
    ],
    version = 9,
    exportSchema = true,
)
abstract class NavoraDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun queueDao(): QueueDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun lyricsTranslationDao(): LyricsTranslationDao
    abstract fun userLyricsDao(): UserLyricsDao

    companion object {
        /**
         * Phase 1 -> phase 2: rating/statistics on tracks, smart-playlist
         * columns, the bookmarks table, smart-shuffle in queue metadata.
         * Pure additions with defaults, so a phase 1 library, its playlists
         * and its queue all survive untouched.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE tracks ADD COLUMN rating INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE tracks ADD COLUMN playCount INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE tracks ADD COLUMN lastPlayedAtMs INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE tracks ADD COLUMN totalListenedMs INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE playlists ADD COLUMN kind TEXT NOT NULL DEFAULT 'MANUAL'",
                )
                db.execSQL(
                    "ALTER TABLE playlists ADD COLUMN autoUpdate INTEGER NOT NULL DEFAULT 1",
                )
                db.execSQL("ALTER TABLE playlists ADD COLUMN rules TEXT")
                db.execSQL(
                    "ALTER TABLE queue_meta ADD COLUMN smartShuffle INTEGER NOT NULL DEFAULT 1",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS bookmarks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        trackId INTEGER NOT NULL,
                        positionMs INTEGER NOT NULL,
                        label TEXT NOT NULL,
                        createdAtMs INTEGER NOT NULL,
                        isAuto INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_bookmarks_trackId ON bookmarks (trackId)",
                )
            }
        }

        /** Phase 2 -> 3: CUE segment, SAF root and sidecar lyrics on tracks. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN cueStartMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tracks ADD COLUMN cueEndMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tracks ADD COLUMN sourceRoot TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE tracks ADD COLUMN lyricsUri TEXT")
            }
        }

        /**
         * 3 -> 4, both branches fused into one migration (each side had
         * independently bumped 3 -> 4; the merged schema needs both):
         * index changes (drop indices no query uses — album/artist/
         * folderPath/source singles, the playlistId index the PK already
         * covers — add the composites the folder list, SAF-root delete
         * and auto-bookmark lookup need) plus W7's playlist modified
         * time and queue suspended flag. No data is touched and there
         * is no destructive fallback anywhere in this builder.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP INDEX IF EXISTS index_tracks_album")
                db.execSQL("DROP INDEX IF EXISTS index_tracks_artist")
                db.execSQL("DROP INDEX IF EXISTS index_tracks_folderPath")
                db.execSQL("DROP INDEX IF EXISTS index_tracks_source")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_tracks_source_folderPath " +
                        "ON tracks (source, folderPath)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_tracks_source_sourceRoot " +
                        "ON tracks (source, sourceRoot)",
                )
                db.execSQL("DROP INDEX IF EXISTS index_playlist_tracks_playlistId")
                db.execSQL("DROP INDEX IF EXISTS index_bookmarks_trackId")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_bookmarks_trackId_isAuto " +
                        "ON bookmarks (trackId, isAuto)",
                )
                db.execSQL(
                    "ALTER TABLE playlists ADD COLUMN modifiedAtMs INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE queue_meta ADD COLUMN suspended INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        /**
         * 4 -> 5: playlist groups (the reference player folders) and the per-playlist
         * resume point. Pure additions with defaults — existing playlists
         * read back ungrouped with no resume point; nothing is rewritten.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlists ADD COLUMN groupName TEXT")
                db.execSQL("ALTER TABLE playlists ADD COLUMN resumeTrackId INTEGER")
                db.execSQL(
                    "ALTER TABLE playlists ADD COLUMN resumePositionMs INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE playlists ADD COLUMN resumeIndex INTEGER NOT NULL DEFAULT -1",
                )
            }
        }

        /**
         * 5 -> 6: sort data the audit found missing — real file name and
         * file mtime on tracks (filled by the next scan; old rows read
         * ""/0 and sort last until then), and the playlist membership
         * timestamp. Pure additions with defaults; no data rewritten and
         * no destructive fallback.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE tracks ADD COLUMN fileName TEXT NOT NULL DEFAULT ''",
                )
                db.execSQL(
                    "ALTER TABLE tracks ADD COLUMN dateModifiedMs INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE playlist_tracks ADD COLUMN addedAtMs INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        /**
         * 6 -> 7: per-playlist shuffle flag. Pure addition with a
         * default — existing playlists keep playing in order until
         * the user turns shuffle on for them.
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE playlists ADD COLUMN shuffle " +
                        "INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        /**
         * 7 -> 8: user-pasted lyrics translations, one row per track.
         * New table only; nothing existing is touched.
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS lyrics_translations (
                        trackId INTEGER NOT NULL PRIMARY KEY,
                        text TEXT NOT NULL,
                        shift INTEGER NOT NULL DEFAULT 0,
                        updatedAtMs INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS user_lyrics (
                        trackId INTEGER NOT NULL PRIMARY KEY,
                        text TEXT NOT NULL,
                        updatedAtMs INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
            }
        }

        @Volatile
        private var instance: NavoraDatabase? = null

        fun get(context: Context): NavoraDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NavoraDatabase::class.java,
                    "navora.db",
                ).addMigrations(
                    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4,
                    MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
                )
                    .build().also { instance = it }
            }
    }
}
