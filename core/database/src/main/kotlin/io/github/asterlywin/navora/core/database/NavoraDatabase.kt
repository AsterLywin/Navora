package io.github.asterlywin.navora.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        TrackEntity::class,
        TrackFts::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        QueueItemEntity::class,
        QueueMetaEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class NavoraDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun queueDao(): QueueDao

    companion object {
        @Volatile
        private var instance: NavoraDatabase? = null

        fun get(context: Context): NavoraDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NavoraDatabase::class.java,
                    "navora.db",
                ).build().also { instance = it }
            }
    }
}
