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
    ],
    version = 3,
    exportSchema = true,
)
abstract class NavoraDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun queueDao(): QueueDao
    abstract fun bookmarkDao(): BookmarkDao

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

        @Volatile
        private var instance: NavoraDatabase? = null

        fun get(context: Context): NavoraDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NavoraDatabase::class.java,
                    "navora.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
            }
    }
}
