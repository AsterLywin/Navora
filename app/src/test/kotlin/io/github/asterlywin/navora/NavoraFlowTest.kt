package io.github.asterlywin.navora

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.database.NavoraDatabase
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.feature.library.LibraryViewModel
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.QueueManager
import io.github.asterlywin.navora.player.api.RepeatMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * End-to-end phase 1 flow on the JVM: scan results land in the library, search finds
 * a song, playing it fills the queue, and the queue survives a "restart" (a fresh
 * repository read). Playback itself is faked at the contract boundary; the real
 * Media3 service is verified on the phone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class NavoraFlowTest {

    private lateinit var db: NavoraDatabase
    private lateinit var repository: LibraryRepository

    private fun track(id: Long, title: String, artist: String) = Track(
        id = id,
        title = title,
        artist = artist,
        album = "Album",
        albumArtist = artist,
        durationMs = 180_000,
        uri = "content://media/external/audio/media/$id",
        folderPath = "Music",
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LibraryRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `scan to library to queue to restore`() = runBlocking {
        // Scan (as MediaStoreScanner would deliver).
        repository.applyScan(
            listOf(
                track(1, "First Song", "Singer"),
                track(2, "Second Song", "Singer"),
                track(3, "آهنگ سوم", "خواننده"),
            ),
        )

        // Library shows them; search narrows.
        val viewModel = LibraryViewModel(repository, MutableStateFlow(emptySet()))
        val all = viewModel.uiState.first { !it.isLoading && it.tracks.size == 3 }
        assertEquals(3, all.totalCount)
        // Same album title, two album artists: two albums.
        assertEquals(2, all.albums.size)
        assertEquals(2, all.artists.size)

        viewModel.setQuery("second")
        val found = viewModel.uiState.first { it.query == "second" && it.tracks.size == 1 }
        assertEquals("Second Song", found.tracks[0].title)
        viewModel.setQuery("")

        // Play the library from the first song through the contract.
        val controller = FakePlaybackController(repository)
        val library = viewModel.uiState.first { it.query.isEmpty() && it.tracks.size == 3 }
        controller.playQueue(library.tracks, startIndex = 0)
        assertEquals("First Song", controller.state.value.currentTrack?.title)
        controller.next()
        assertEquals("Second Song", controller.state.value.currentTrack?.title)
        controller.setShuffle(true)
        assertTrue(controller.state.value.shuffle)

        // The queue was persisted; a fresh read (app restart) brings it back.
        val restored = repository.loadQueue()!!
        assertEquals(3, restored.tracks.size)
        assertTrue(restored.shuffle)
        assertEquals(
            library.tracks.map { it.id }.toSet(),
            restored.originalTracks.map { it.id }.toSet(),
        )
    }
}

/** Contract-level fake: real QueueManager logic, no Media3. Persists like the service. */
private class FakePlaybackController(
    private val repository: LibraryRepository,
) : PlaybackController {

    private val queue = QueueManager()
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state

    private fun publish() {
        _state.value = PlaybackState(
            queue = queue.queue,
            currentIndex = queue.currentIndex,
            isPlaying = true,
            shuffle = queue.shuffle,
            repeat = queue.repeat,
            smartShuffle = queue.smartShuffle,
        )
        runBlocking {
            repository.saveQueue(
                tracks = queue.queue,
                originalTracks = queue.originalQueue,
                currentIndex = queue.currentIndex,
                positionMs = 0L,
                shuffle = queue.shuffle,
                repeat = queue.repeat.name,
                smartShuffle = queue.smartShuffle,
            )
        }
    }

    override fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) {
        queue.setQueue(tracks, startIndex)
        publish()
    }

    override fun playNext(track: Track) {
        queue.playNext(track); publish()
    }

    override fun addToQueue(track: Track) {
        queue.addToQueue(track); publish()
    }

    override fun removeFromQueue(index: Int) {
        queue.removeAt(index); publish()
    }

    override fun moveInQueue(fromIndex: Int, toIndex: Int) {
        queue.move(fromIndex, toIndex); publish()
    }

    override fun clearQueue() {
        queue.clear(); publish()
    }

    override fun play() = publish()
    override fun pause() = publish()
    override fun togglePlayPause() = publish()

    override fun next() {
        queue.next(); publish()
    }

    override fun previous() {
        queue.previous(); publish()
    }

    override fun seekTo(positionMs: Long) = publish()

    override fun seekToIndex(index: Int) {
        queue.seekToIndex(index); publish()
    }

    override fun setShuffle(enabled: Boolean) {
        queue.setShuffle(enabled); publish()
    }

    override fun setSmartShuffle(enabled: Boolean) {
        queue.setSmartShuffle(enabled); publish()
    }

    override fun setRepeat(mode: RepeatMode) {
        queue.repeat = mode; publish()
    }

    override fun setSleepTimer(minutes: Int) = publish()
    override fun stop() = publish()
}
