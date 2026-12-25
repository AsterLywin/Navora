package io.github.asterlywin.navora

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.database.NavoraDatabase
import io.github.asterlywin.navora.core.model.PlaylistManagerSort
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.ui.NavoraConfirmDialog
import io.github.asterlywin.navora.feature.nowplaying.BookmarkManagerScreen
import io.github.asterlywin.navora.feature.nowplaying.QueueManagerScreen
import io.github.asterlywin.navora.feature.playlists.PlaylistsScreen
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.RepeatMode
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

/** W7 fake controller (W4 pattern) with a seeded queue. */
private class W7FakeController(queue: List<Track>) : PlaybackController {
    private val _state = MutableStateFlow(
        PlaybackState(queue = queue, currentIndex = 0, isPlaying = true),
    )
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
class W7ManagersTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: NavoraDatabase
    private lateinit var repository: LibraryRepository

    private val tracks = listOf(
        Track(
            id = 1, title = "Alpha Song", artist = "Artist One",
            album = "First Album", durationMs = 200_000,
            uri = "content://media/1", folderPath = "Music/Rock",
            sizeBytes = 5_000_000,
        ),
        Track(
            id = 2, title = "Beta Song", artist = "Artist One",
            album = "First Album", durationMs = 180_000,
            uri = "content://media/2", folderPath = "Music/Rock",
            sizeBytes = 4_000_000,
        ),
        Track(
            id = 3, title = "Gamma Song", artist = "Artist Two",
            album = "Second Album", durationMs = 240_000,
            uri = "content://media/3", folderPath = "Music/Jazz",
            sizeBytes = 6_000_000,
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
        runBlocking {
            repository.applyScan(tracks)
            val playlistId = repository.createPlaylist("Road Mix")
            repository.addToPlaylist(playlistId, listOf(1L, 2L))
            repository.addBookmark(1L, 65_000L, "Chorus")
            repository.saveAutoBookmark(3L, 120_000L)
        }
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `playlist manager entry points and sort dialog call the host`() {
        val opened = mutableListOf<String>()
        var sort by mutableStateOf(PlaylistManagerSort.NAME)
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    PlaylistsScreen(
                        repository = repository,
                        controller = W7FakeController(tracks),
                        managerSort = sort,
                        onManagerSortChange = { sort = it },
                        onOpenQueueManager = { opened += "queue" },
                        onOpenBookmarkManager = { opened += "bookmarks" },
                        onCreateFromFolder = { },
                        fetchPlaylistText = { null },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Playlists").assertExists()
        compose.onNodeWithText("Road Mix").assertExists()
        compose.onNodeWithContentDescription("Queue manager").performClick()
        compose.onNodeWithContentDescription("Bookmarks").performClick()
        assertEquals(listOf("queue", "bookmarks"), opened)
        // Manager sort choice reaches the host (persisted in settings).
        compose.onNodeWithContentDescription("Sort by…").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Last modified").performClick()
        compose.waitForIdle()
        assertEquals(PlaylistManagerSort.MODIFIED, sort)
    }

    @Test
    fun `render w7 preview`() {
        var dialogOpen by mutableStateOf(true)
        var queueBacks = 0
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.width(400.dp)) {
                            QueueManagerScreen(
                                controller = W7FakeController(tracks),
                                repository = repository,
                                onBack = { queueBacks++ },
                            )
                        }
                        Box(Modifier.width(400.dp)) {
                            BookmarkManagerScreen(
                                controller = W7FakeController(tracks),
                                repository = repository,
                                onBack = { },
                            )
                        }
                    }
                    if (dialogOpen) {
                        NavoraConfirmDialog(
                            title = "Clear the queue?",
                            body = "Every track leaves the queue.",
                            confirmText = "Clear",
                            onConfirm = { dialogOpen = false },
                            onDismiss = { dialogOpen = false },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        // Key nodes: both managers, their seeded rows, the Navora dialog.
        compose.onNodeWithText("Queue manager").assertExists()
        compose.onNodeWithText("Alpha Song").assertExists()
        compose.onNodeWithText("Bookmark manager").assertExists()
        compose.onNodeWithText("Chorus").assertExists()
        compose.onNodeWithText("Clear the queue?").assertExists()
        compose.onNodeWithText("Every track leaves the queue.").assertExists()

        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val file = previewFile("navora-w7-preview.png")
        file.parentFile?.mkdirs()
        FileOutputStream(file).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(file.length() > 0)

        // Cancel is a no-op close; then the queue manager back fires.
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithContentDescription("Back")[0].performClick()
        compose.waitForIdle()
        assertEquals(1, queueBacks)
    }
}
