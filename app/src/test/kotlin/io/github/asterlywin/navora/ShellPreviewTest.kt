package io.github.asterlywin.navora

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.database.NavoraDatabase
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.ui.SelectionHeader
import io.github.asterlywin.navora.feature.library.LibraryScreen
import io.github.asterlywin.navora.feature.library.LibraryTab
import io.github.asterlywin.navora.feature.library.LibraryViewModel
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.RepeatMode
import java.io.FileOutputStream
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private class ShellFakeController : PlaybackController {
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state
    override fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) {
        _state.value = _state.value.copy(
            queue = tracks, currentIndex = startIndex, isPlaying = true,
        )
    }
    override fun playQueue(
        tracks: List<Track>, startIndex: Int, startPositionMs: Long, shuffle: Boolean,
    ) = playQueue(tracks, startIndex, startPositionMs)
    override fun playNext(track: Track) {}
    override fun addToQueue(track: Track) {}
    override fun addAllToQueue(tracks: List<Track>) {}
    override fun removeFromQueue(index: Int) {}
    override fun moveInQueue(fromIndex: Int, toIndex: Int) {}
    override fun clearQueue() {}
    override fun play() {}
    override fun pause() {}
    override fun togglePlayPause() {}
    override fun next() {}
    override fun previous() {}
    override fun seekTo(positionMs: Long) {}
    override fun seekToIndex(index: Int) {}
    override fun setShuffle(enabled: Boolean) {}
    override fun setSmartShuffle(enabled: Boolean) {}
    override fun setRepeat(mode: RepeatMode) {}
    override fun setSleepTimer(minutes: Int) {}
    override fun stop() {}
}

/**
 * JVM render of the classic-structure shell surfaces (library tabs landing,
 * albums grid, artists, multi-select header, mini-player). Not a phone
 * screenshot; the drawer/top tabs live in the private shell composable
 * and are judged on device.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1200dp-h1200dp")
class ShellPreviewTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: NavoraDatabase
    private lateinit var repository: LibraryRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries().build()
        repository = LibraryRepository(db)
        val now = System.currentTimeMillis()
        runBlocking {
            repository.applyScan(
                listOf(
                    Track(1, "Alpha Song", "Artist One", "First Album", genre = "Rock",
                        year = 2020, durationMs = 200_000, uri = "content://media/1",
                        folderPath = "Music/Rock", dateAddedSec = now / 1000,
                        isFavorite = true, playCount = 5, sizeBytes = 5_000_000),
                    Track(2, "Beta Song", "Artist One", "First Album", genre = "Rock",
                        year = 2020, durationMs = 180_000, uri = "content://media/2",
                        folderPath = "Music/Rock", dateAddedSec = now / 1000,
                        sizeBytes = 4_000_000),
                    Track(3, "Gamma Song", "Artist Two", "Second Album", genre = "Jazz",
                        year = 2023, durationMs = 240_000, uri = "content://media/3",
                        folderPath = "Music/Jazz", dateAddedSec = now / 1000,
                        playCount = 2, sizeBytes = 6_000_000),
                    Track(4, "Delta Song", "Artist Two", "Second Album", genre = "Jazz",
                        year = 2023, durationMs = 120_000, uri = "content://media/4",
                        folderPath = "Music/Jazz", dateAddedSec = now / 1000,
                        sizeBytes = 3_000_000),
                ),
            )
        }
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `render shell preview`() = runBlocking {
        val controller = ShellFakeController()
        val vmSongs = LibraryViewModel(repository, MutableStateFlow(emptySet()))
        val vmAlbums = LibraryViewModel(repository, MutableStateFlow(emptySet()))
        val vmArtists = LibraryViewModel(repository, MutableStateFlow(emptySet()))
        listOf(vmSongs, vmAlbums, vmArtists).forEach { vm ->
            vm.uiState.first { !it.isLoading && it.allTracks.size == 4 }
        }
        vmAlbums.setTab(LibraryTab.ALBUMS)
        vmArtists.setTab(LibraryTab.ARTISTS)
        val playing = PlaybackState(
            queue = vmSongs.uiState.value.allTracks,
            currentIndex = 0,
            isPlaying = true,
            positionMs = 42_000,
            durationMs = 200_000,
        )
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize()) {
                        SelectionHeader(
                            count = 2,
                            durationMs = 380_000,
                            sizeBytes = 9_000_000,
                            onExit = {},
                            onHome = {},
                        )
                        Row(Modifier.weight(1f)) {
                            Box(Modifier.width(400.dp)) {
                                LibraryScreen(vmSongs, controller, onAddToPlaylist = {})
                            }
                            Box(Modifier.width(400.dp)) {
                                LibraryScreen(vmAlbums, controller, onAddToPlaylist = {})
                            }
                            Box(Modifier.width(400.dp)) {
                                LibraryScreen(vmArtists, controller, onAddToPlaylist = {})
                            }
                        }
                        MiniPlayer(
                            playback = playing,
                            onOpen = {},
                            onTogglePlayPause = {},
                            onPrevious = {},
                            onNext = {},
                            onSeek = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val out = Bitmap.createBitmap(
            image.width, image.height, Bitmap.Config.ARGB_8888,
        )
        Canvas(out).drawBitmap(image, 0f, 0f, null)
        val file = previewFile("navora-shell-preview.png")
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }
}
