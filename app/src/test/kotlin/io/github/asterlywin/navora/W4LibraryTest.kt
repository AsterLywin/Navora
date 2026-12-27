package io.github.asterlywin.navora

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.database.NavoraDatabase
import io.github.asterlywin.navora.core.domain.TrackSubView
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.feature.library.LibraryScreen
import io.github.asterlywin.navora.feature.library.LibraryTab
import io.github.asterlywin.navora.feature.library.LibraryViewModel
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.RepeatMode
import java.io.File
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private class W4FakeController : PlaybackController {
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state
    val recorded = mutableListOf<String>()
    override fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) {
        recorded += "play:${tracks.map { it.id }}@$startIndex"
        _state.value = _state.value.copy(
            queue = tracks, currentIndex = startIndex, isPlaying = true,
        )
    }
    override fun playQueue(
        tracks: List<Track>,
        startIndex: Int,
        startPositionMs: Long,
        shuffle: Boolean,
    ) {
        recorded += "shuffle:$shuffle"
        playQueue(tracks, startIndex, startPositionMs)
    }
    override fun playNext(track: Track) { recorded += "playNext" }
    override fun addToQueue(track: Track) { recorded += "add:${track.id}" }
    override fun addAllToQueue(tracks: List<Track>) {
        recorded += "queue:${tracks.map { it.id }}"
    }
    override fun removeFromQueue(index: Int) { recorded += "remove:$index" }
    override fun moveInQueue(fromIndex: Int, toIndex: Int) { recorded += "move" }
    override fun clearQueue() { recorded += "clear" }
    override fun play() { recorded += "play" }
    override fun pause() { recorded += "pause" }
    override fun togglePlayPause() { recorded += "toggle" }
    override fun next() { recorded += "next" }
    override fun previous() { recorded += "prev" }
    override fun seekTo(positionMs: Long) { recorded += "seek" }
    override fun seekToIndex(index: Int) { recorded += "seekIndex" }
    override fun setShuffle(enabled: Boolean) {
        recorded += "shuffle:$enabled"
        _state.value = _state.value.copy(shuffle = enabled)
    }
    override fun setSmartShuffle(enabled: Boolean) { recorded += "smart" }
    override fun setRepeat(mode: RepeatMode) { recorded += "repeat" }
    override fun setSleepTimer(minutes: Int) { recorded += "sleep" }
    override fun stop() { recorded += "stop" }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w800dp-h1200dp")
class W4LibraryTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: NavoraDatabase
    private lateinit var repository: LibraryRepository
    private val now = System.currentTimeMillis()

    private fun seed() = listOf(
        Track(
            id = 1, title = "Alpha Song", artist = "Artist One", album = "First Album",
            genre = "Rock", year = 2020, durationMs = 200_000,
            uri = "content://media/1", folderPath = "Music/Rock",
            dateAddedSec = (now - 2 * 86_400_000L) / 1000,
            isFavorite = true, playCount = 5, lastPlayedAtMs = now - 86_400_000,
            sizeBytes = 5_000_000,
        ),
        Track(
            id = 2, title = "Beta Song", artist = "Artist One", album = "First Album",
            genre = "Rock", year = 2020, durationMs = 180_000,
            uri = "content://media/2", folderPath = "Music/Rock",
            dateAddedSec = (now - 100 * 86_400_000L) / 1000,
            sizeBytes = 4_000_000,
        ),
        Track(
            id = 3, title = "Gamma Song", artist = "Artist Two", album = "Second Album",
            genre = "Jazz", year = 2023, durationMs = 240_000,
            uri = "content://media/3", folderPath = "Music/Jazz",
            dateAddedSec = (now - 100 * 86_400_000L) / 1000,
            playCount = 2, lastPlayedAtMs = now - 120 * 86_400_000L,
            sizeBytes = 6_000_000,
        ),
        Track(
            id = 4, title = "Delta Song", artist = "Artist Two", album = "Second Album",
            genre = "Jazz", year = 2023, durationMs = 120_000,
            uri = "content://media/4", folderPath = "Music/Jazz",
            dateAddedSec = (now - 3 * 86_400_000L) / 1000,
            sizeBytes = 3_000_000,
        ),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LibraryRepository(db)
        runBlocking { repository.applyScan(seed()) }
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun viewModel() = LibraryViewModel(repository, MutableStateFlow(emptySet()))

    private fun setLibrary(
        vm: LibraryViewModel,
        controller: W4FakeController,
        sent: MutableList<List<Long>> = mutableListOf(),
    ) {
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    LibraryScreen(
                        viewModel = vm,
                        controller = controller,
                        onAddToPlaylist = { sent += it.map { t -> t.id } },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `categories drill down back sort search subview selection`(): Unit = runBlocking {
        val vm = viewModel()
        val controller = W4FakeController()
        val loaded = vm.uiState.first { !it.isLoading && it.allTracks.size == 4 }
        assertEquals(2, loaded.stats.albumCount)
        assertEquals(1, loaded.subViewCounts[TrackSubView.FORGOTTEN])
        setLibrary(vm, controller)
        // Reference-player structure: Tracks landing is the sub-view list.
        compose.onNodeWithText("Top 100").assertExists()
        compose.onNodeWithText("Forgotten tracks").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Gamma Song").assertExists()
        assertEquals(0, compose.onAllNodesWithText("Alpha Song").fetchSemanticsNodes().size)
        compose.activity.onBackPressedDispatcher.onBackPressed()
        compose.waitForIdle()
        compose.onAllNodesWithText("Songs")[0].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Alpha Song").assertExists()

        // Search filters live (field opens from the shell search action;
        // the VM query is the same state it writes).
        vm.setQuery("beta")
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Alpha Song").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("Beta Song").assertExists()
        vm.setQuery("")
        compose.waitForIdle()

        // Sort applies (duration ascending: Delta 120s first in state).
        vm.setSort(TrackSort.DURATION)
        val sorted = vm.uiState.first {
            it.sort == TrackSort.DURATION && it.tracks.size == 4
        }
        assertEquals("Delta Song", sorted.tracks.first().title)
        vm.setSort(TrackSort.TITLE)
        compose.waitForIdle()

        // Every category opens (shell top tabs drive the same VM tab).
        listOf(
            LibraryTab.ALBUMS to "First Album",
            LibraryTab.ARTISTS to "Artist One",
            LibraryTab.GENRES to "Rock",
            LibraryTab.YEARS to "2023",
            LibraryTab.FOLDERS to "Rock",
            LibraryTab.FAVORITES to "Alpha Song",
            LibraryTab.SONGS to "Alpha Song",
        ).forEach { (tab, expected) ->
            vm.setTab(tab)
            compose.waitForIdle()
            assertTrue(
                "tab $tab should show $expected",
                compose.onAllNodesWithText(expected, substring = true)
                    .fetchSemanticsNodes().isNotEmpty(),
            )
        }

        // Drill into an album: summary header + tracks; system back returns.
        vm.setTab(LibraryTab.ALBUMS)
        compose.waitForIdle()
        compose.onNodeWithText("First Album").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Beta Song").assertExists()
        compose.activity.onBackPressedDispatcher.onBackPressed()
        compose.waitForIdle()
        compose.onNodeWithText("Second Album").assertExists()

        // Selection still works on songs.
        vm.setTab(LibraryTab.SONGS)
        compose.waitForIdle()
        if (compose.onAllNodesWithText("Alpha Song").fetchSemanticsNodes().isEmpty()) {
            compose.onAllNodesWithText("Songs")[0].performClick()
            compose.waitForIdle()
        }
        compose.onNodeWithContentDescription("Multiple selection mode").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Alpha Song").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Add to queue").performClick()
        compose.waitForIdle()
        assertTrue(controller.recorded.contains("queue:[1]"))
    }

    @Test
    fun `group menu play shuffled queue pin layout statistics`(): Unit = runBlocking {
        val vm = viewModel()
        val controller = W4FakeController()
        val sent = mutableListOf<List<Long>>()
        vm.uiState.first { !it.isLoading && it.allTracks.size == 4 }
        setLibrary(vm, controller, sent)

        // Album group menu: play shuffled + statistics.
        vm.setTab(LibraryTab.ALBUMS)
        compose.waitForIdle()
        compose.onAllNodesWithContentDescription("Group options")[0].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Play shuffled").performClick()
        compose.waitForIdle()
        assertTrue(controller.recorded.contains("shuffle:true"))
        assertTrue(controller.recorded.any { it.startsWith("play:") })

        compose.onAllNodesWithContentDescription("Group options")[0].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Statistics").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Total duration").assertExists()
        compose.onNodeWithText("Close").performClick()
        compose.waitForIdle()

        // Layout switch to cards (view sheet writes the same VM state).
        vm.setLayout(LibraryLayout.CARDS)
        compose.waitForIdle()
        assertEquals(LibraryLayout.CARDS, vm.uiState.value.layout)
        compose.onNodeWithText("First Album").assertExists()

        // Folder pin: pinned folder sorts first and shows the pin label.
        vm.setLayout(LibraryLayout.ROWS)
        vm.setTab(LibraryTab.FOLDERS)
        compose.waitForIdle()
        // Music/Jazz is first alphabetically; pin Music/Rock (second row).
        compose.onAllNodesWithContentDescription("Group options")[1].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pin folder").performClick()
        compose.waitForIdle()
        assertEquals(setOf("Music/Rock"), vm.uiState.value.pinnedFolders)
        assertEquals("Music/Rock", vm.uiState.value.folders.first().path)
        compose.onNodeWithText("Pinned", substring = true).assertExists()
    }

    @Test
    fun `render w4 preview`(): Unit = runBlocking {
        val controller = W4FakeController()
        val vmSongs = viewModel()
        val vmAlbums = viewModel()
        vmSongs.uiState.first { !it.isLoading && it.allTracks.size == 4 }
        vmAlbums.uiState.first { !it.isLoading && it.allTracks.size == 4 }
        vmAlbums.setTab(LibraryTab.ALBUMS)
        vmAlbums.setLayout(LibraryLayout.CARDS)
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.width(400.dp)) {
                            LibraryScreen(vmSongs, controller, onAddToPlaylist = {})
                        }
                        Box(Modifier.width(400.dp)) {
                            LibraryScreen(vmAlbums, controller, onAddToPlaylist = {})
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val top = compose.onRoot().captureToImage().asAndroidBitmap()

        // Drill-down panel.
        compose.onNodeWithText("First Album").performClick()
        compose.waitForIdle()
        val detail = compose.onRoot().captureToImage().asAndroidBitmap()

        val topCrop = Bitmap.createBitmap(top, 0, 0, top.width, (top.height * 0.42f).toInt())
        val detailCrop = Bitmap.createBitmap(
            detail, detail.width / 2, 0, detail.width / 2, (detail.height * 0.30f).toInt(),
        )
        val detailScaled = Bitmap.createScaledBitmap(
            detailCrop, top.width, detailCrop.height * 2, true,
        )
        val out = Bitmap.createBitmap(
            top.width, topCrop.height + detailScaled.height, Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(out)
        canvas.drawBitmap(topCrop, 0f, 0f, null)
        canvas.drawBitmap(detailScaled, 0f, topCrop.height.toFloat(), null)
        val file = previewFile("navora-w4-preview.png")
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }
}
