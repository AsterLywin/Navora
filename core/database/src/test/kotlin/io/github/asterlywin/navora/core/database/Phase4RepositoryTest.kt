package io.github.asterlywin.navora.core.database

import android.content.Context
import androidx.room.Room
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

/** Phase 4: SAF roots in the library, CUE segments, tag-edit updates. */
@RunWith(RobolectricTestRunner::class)
class Phase4RepositoryTest {

    private fun safTrack(id: Long, root: String, title: String = "Song $id") = Track(
        id = id,
        title = title,
        artist = "Artist",
        album = "Album",
        uri = "content://tree/doc/$id",
        source = TrackSource.SAF,
        sourceRoot = root,
        lyricsUri = "content://tree/doc/$id.lrc",
    )

    @Test
    fun `saf scan replaces only its root and keeps user data`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val repo = LibraryRepository(db)
            repo.applySafScan("root-a", listOf(safTrack(-1, "root-a"), safTrack(-2, "root-a")))
            repo.applySafScan("root-b", listOf(safTrack(-3, "root-b")))
            repo.setFavorite(-1, true)
            repo.setRating(-1, 4)
            repo.recordPlay(-1, 60_000)

            // Rescan root-a: -2 vanished, -1 renamed by new tags, -4 appeared.
            repo.applySafScan(
                "root-a",
                listOf(safTrack(-1, "root-a", "Renamed"), safTrack(-4, "root-a")),
            )
            val tracks = repo.observeTracks().first().associateBy { it.id }
            assertEquals(setOf(-1L, -3L, -4L), tracks.keys)
            assertEquals("Renamed", tracks.getValue(-1).title)
            assertTrue(tracks.getValue(-1).isFavorite)
            assertEquals(4, tracks.getValue(-1).rating)
            assertEquals(1, tracks.getValue(-1).playCount)
            assertEquals("content://tree/doc/-1.lrc", tracks.getValue(-1).lyricsUri)

            repo.removeSafRoot("root-b")
            assertEquals(setOf(-1L, -4L), repo.observeTracks().first().map { it.id }.toSet())
        } finally {
            db.close()
        }
    }

    @Test
    fun `cue segment and tag edit update round trip`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val repo = LibraryRepository(db)
            val cue = safTrack(-10, "root-a", "Cue One").copy(
                cueStartMs = 65_000,
                cueEndMs = 180_000,
                durationMs = 115_000,
                trackNumber = 2,
            )
            repo.applySafScan("root-a", listOf(cue))
            repo.setFavorite(-10, true)
            val loaded = repo.trackById(-10)!!
            assertEquals(65_000L, loaded.cueStartMs)
            assertEquals(180_000L, loaded.cueEndMs)

            repo.updateTrackMetadata(loaded.copy(title = "Edited", artist = "New Artist"))
            val edited = repo.trackById(-10)!!
            assertEquals("Edited", edited.title)
            assertEquals("New Artist", edited.artist)
            assertTrue(edited.isFavorite)
            assertEquals(65_000L, edited.cueStartMs)
        } finally {
            db.close()
        }
    }
}
