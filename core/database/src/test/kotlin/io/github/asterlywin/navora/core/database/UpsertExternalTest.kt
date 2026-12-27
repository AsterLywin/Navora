package io.github.asterlywin.navora.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.model.PlaylistKind
import io.github.asterlywin.navora.core.model.SmartCondition
import io.github.asterlywin.navora.core.model.SmartField
import io.github.asterlywin.navora.core.model.SmartOperator
import io.github.asterlywin.navora.core.model.SmartPlaylistRules
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UpsertExternalTest {

    private lateinit var db: NavoraDatabase
    private lateinit var repository: LibraryRepository

    private fun external(
        id: Long = -7L,
        title: String = "Stream Song",
        artworkUri: String? = null,
        replayGainTrackDb: Float? = null,
    ) = Track(
        id = id,
        title = title,
        artist = "Artist",
        album = "Album",
        albumArtist = "Artist",
        durationMs = 200_000,
        uri = "content://tree/root/document/song$id.mp3",
        artworkUri = artworkUri,
        folderPath = "Music",
        source = TrackSource.SAF,
        sourceRoot = "content://tree/root",
        replayGainTrackDb = replayGainTrackDb,
        fileName = "song$id.mp3",
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LibraryRepository(db)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `upsert external inserts a new track`() = runBlocking {
        repository.upsertExternal(external())

        val track = repository.trackById(-7L)
        assertEquals("Stream Song", track?.title)
        assertEquals(TrackSource.SAF, track?.source)
        assertEquals(false, track?.isFavorite)
        assertEquals(0, track?.playCount)
    }

    @Test
    fun `re-upsert preserves user data and updates metadata`() = runBlocking {
        repository.upsertExternal(
            external(artworkUri = "content://tree/root/document/cover.jpg"),
        )
        repository.setFavorite(-7L, true)
        repository.setRating(-7L, 4)
        repository.recordPlay(-7L, listenedMs = 90_000, atMs = 1_234_567)
        repository.addListened(-7L, 10_000)
        // Analyzed ReplayGain (no tag value stored yet).
        repository.setAnalyzedReplayGain(-7L, gainDb = -6.5f, peak = 0.9f)

        // The same file opened again: fresh track, default user fields,
        // no artwork / ReplayGain read this time, retagged title.
        repository.upsertExternal(external(title = "Stream Song (Remaster)"))

        val track = repository.trackById(-7L)!!
        assertEquals("Stream Song (Remaster)", track.title)
        assertTrue(track.isFavorite)
        assertEquals(4, track.rating)
        assertEquals(1, track.playCount)
        assertEquals(1_234_567L, track.lastPlayedAtMs)
        assertEquals(100_000L, track.totalListenedMs)
        assertEquals(-6.5f, track.replayGainTrackDb)
        assertEquals(0.9f, track.replayGainTrackPeak)
        assertEquals(
            "content://tree/root/document/cover.jpg",
            track.artworkUri,
        )
    }

    @Test
    fun `re-upsert tag replaygain wins over analyzed`() = runBlocking {
        repository.upsertExternal(external())
        repository.setAnalyzedReplayGain(-7L, gainDb = -6.5f, peak = 0.9f)

        repository.upsertExternal(external(replayGainTrackDb = -3.0f))

        assertEquals(-3.0f, repository.trackById(-7L)?.replayGainTrackDb)
    }

    @Test
    fun `concurrent smart refreshes coalesce and all see the result`() =
        runBlocking {
            repository.upsertExternal(external())
            val rules = SmartPlaylistRules(
                conditions = listOf(
                    SmartCondition(SmartField.FAVORITE, SmartOperator.IS_TRUE),
                ),
            )
            val id = repository.createPlaylist(
                "Favs", PlaylistKind.SMART, rules, true,
            )
            repository.setFavorite(-7L, true)
            // A burst of refresh requests (favorite toggles, counted
            // plays): every caller returns only once a covering
            // refresh finished, so the contents are current for all.
            coroutineScope {
                (1..8).map { async { repository.refreshSmartPlaylists() } }
                    .awaitAll()
            }
            assertEquals(
                listOf(-7L),
                repository.playlistTracksOnce(id).map { it.id },
            )
        }

    @Test
    fun `observe mapping runs on the compute dispatcher`() = runBlocking {
        val dispatched = AtomicBoolean(false)
        val recording = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                dispatched.set(true)
                block.run()
            }
        }
        val repo = LibraryRepository(db, recording)
        repo.upsertExternal(external())

        val tracks = repo.observeTracks().first()

        assertEquals(1, tracks.size)
        assertTrue(dispatched.get())
        assertNull(repo.trackById(999L))
    }
}
