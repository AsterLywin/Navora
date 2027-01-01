package io.github.asterlywin.navora.feature.library

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.database.NavoraDatabase
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackFilter
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.PlaybackState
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private class FakeController : PlaybackController {
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state
    val recorded = mutableListOf<String>()
    override fun playQueue(
        tracks: List<Track>,
        startIndex: Int,
        startPositionMs: Long,
    ) {
        recorded += "play:${tracks.map { it.id }}@$startIndex"
        _state.value = _state.value.copy(
            queue = tracks, currentIndex = startIndex, isPlaying = true,
        )
    }
    override fun playNext(track: Track) { recorded += "playNext" }
    override fun addToQueue(track: Track) { recorded += "add:${track.id}" }
    override fun removeFromQueue(index: Int) { recorded += "remove:$index" }
    override fun moveInQueue(fromIndex: Int, toIndex: Int) {
        recorded += "move"
    }
    override fun clearQueue() { recorded += "clear" }
    override fun play() { recorded += "play" }
    override fun pause() { recorded += "pause" }
    override fun togglePlayPause() { recorded += "toggle" }
    override fun next() { recorded += "next" }
    override fun previous() { recorded += "prev" }
    override fun seekTo(positionMs: Long) { recorded += "seek" }
    override fun seekToIndex(index: Int) { recorded += "seekIndex" }
    override fun setShuffle(enabled: Boolean) { recorded += "shuffle" }
    override fun setSmartShuffle(enabled: Boolean) { recorded += "smart" }
    override fun setRepeat(mode: RepeatMode) { recorded += "repeat" }
    override fun setSleepTimer(minutes: Int) { recorded += "sleep" }
    override fun stop() { recorded += "stop" }
}

/**
 * Feature-local library coverage: search filtering, the genre filter
 * and tab groupings in the view model, plus a compose smoke of the
 * screen itself (same seed shape as the app-level W4 test).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w800dp-h1200dp")
class LibraryScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: NavoraDatabase
    private lateinit var repository: LibraryRepository

    private fun seed() = listOf(
        Track(
            id = 1, title = "Alpha Song", artist = "Artist One",
            album = "First Album", genre = "Rock", year = 2020,
            durationMs = 200_000, uri = "content://media/1",
            folderPath = "Music/Rock", isFavorite = true,
            sizeBytes = 5_000_000,
        ),
        Track(
            id = 2, title = "Beta Song", artist = "Artist One",
            album = "First Album", genre = "Rock", year = 2020,
            durationMs = 180_000, uri = "content://media/2",
            folderPath = "Music/Rock", sizeBytes = 4_000_000,
        ),
        Track(
            id = 3, title = "Gamma Song", artist = "Artist Two",
            album = "Second Album", genre = "Jazz", year = 2023,
            durationMs = 240_000, uri = "content://media/3",
            folderPath = "Music/Jazz", sizeBytes = 6_000_000,
        ),
        Track(
            id = 4, title = "Delta Song", artist = "Artist Two",
            album = "Second Album", genre = "Jazz", year = 2023,
            durationMs = 120_000, uri = "content://media/4",
            folderPath = "Music/Jazz", sizeBytes = 3_000_000,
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

    private fun viewModel() =
        LibraryViewModel(repository, MutableStateFlow(emptySet()))

    @Test
    fun `search filter and tabs narrow the library state`(): Unit =
        runBlocking {
            val vm = viewModel()
            val loaded = vm.uiState.first {
                !it.isLoading && it.allTracks.size == 4
            }
            assertEquals(4, loaded.totalCount)
            assertEquals(2, loaded.albums.size)
            assertEquals(2, loaded.artists.size)
            assertEquals(1, loaded.favorites.size)
            assertTrue("Rock" in loaded.availableGenres)
            assertTrue("Jazz" in loaded.availableGenres)

            // Search narrows to the matching track only.
            vm.setQuery("beta")
            val searched = vm.uiState.first {
                it.query == "beta" && it.allTracks.size == 1
            }
            assertEquals("Beta Song", searched.allTracks.single().title)
            vm.setQuery("")
            vm.uiState.first { it.query.isEmpty() && it.allTracks.size == 4 }

            // Genre filter applies on top of the full library.
            vm.setFilter(TrackFilter(genres = setOf("Jazz")))
            val filtered = vm.uiState.first { it.filteredCount == 2 }
            assertEquals(
                setOf("Gamma Song", "Delta Song"),
                filtered.allTracks.map { it.title }.toSet(),
            )
            vm.clearFilter()
            vm.uiState.first { it.filteredCount == 4 }

            // Tab switches keep their groupings.
            vm.setTab(LibraryTab.ALBUMS)
            val albums = vm.uiState.first { it.tab == LibraryTab.ALBUMS }
            assertEquals(
                setOf("First Album", "Second Album"),
                albums.albums.map { it.title }.toSet(),
            )
            vm.setTab(LibraryTab.FAVORITES)
            val favorites = vm.uiState.first {
                it.tab == LibraryTab.FAVORITES
            }
            assertEquals(
                listOf("Alpha Song"),
                favorites.favorites.map { it.title },
            )
        }

    @Test
    fun `screen shows songs search results and albums tab`(): Unit =
        runBlocking {
            val vm = viewModel()
            vm.uiState.first { !it.isLoading && it.allTracks.size == 4 }
            compose.setContent {
                MaterialTheme {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        LibraryScreen(
                            viewModel = vm,
                            controller = FakeController(),
                            onAddToPlaylist = {},
                        )
                    }
                }
            }
            compose.waitForIdle()
            // Tracks landing is the sub-view list; open the full list.
            compose.onAllNodesWithText("Songs")[0].performClick()
            compose.waitForIdle()
            compose.onNodeWithText("Alpha Song").assertExists()
            compose.onNodeWithText("Gamma Song").assertExists()

            // The same query state the search field writes filters live.
            vm.setQuery("beta")
            compose.waitUntil(timeoutMillis = 5_000) {
                compose.onAllNodesWithText("Alpha Song")
                    .fetchSemanticsNodes().isEmpty()
            }
            compose.onNodeWithText("Beta Song").assertExists()
            vm.setQuery("")
            compose.waitUntil(timeoutMillis = 5_000) {
                compose.onAllNodesWithText("Alpha Song")
                    .fetchSemanticsNodes().isNotEmpty()
            }

            // Albums tab renders the grouped albums.
            vm.setTab(LibraryTab.ALBUMS)
            compose.waitUntil(timeoutMillis = 5_000) {
                compose.onAllNodesWithText("First Album")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Second Album").assertExists()
        }
}
