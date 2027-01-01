package io.github.asterlywin.navora

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.database.NavoraDatabase
import io.github.asterlywin.navora.core.ui.WaveformPeaks
import io.github.asterlywin.navora.core.ui.WaveformPeaksState
import io.github.asterlywin.navora.core.ui.WaveformSeekBar
import kotlinx.coroutines.runBlocking
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.lyrics.LrcParser
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.ui.TrackRow
import io.github.asterlywin.navora.core.ui.CloseDragCallbacks
import io.github.asterlywin.navora.core.ui.HorizontalCloseDragCallbacks
import io.github.asterlywin.navora.core.ui.playerSheet
import io.github.asterlywin.navora.core.ui.playerSheetMini
import io.github.asterlywin.navora.core.ui.rememberPlayerSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import io.github.asterlywin.navora.feature.nowplaying.NowPlayingScreen
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.RepeatMode
import java.io.FileOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val carouselTracks = listOf(
    Track(
        id = 1, title = "Alpha Song", artist = "Artist One",
        album = "First Album", durationMs = 200_000, uri = "content://media/1",
    ),
    Track(
        id = 2, title = "Beta Song", artist = "Artist Two",
        album = "Second Album", durationMs = 180_000, uri = "content://media/2",
    ),
    Track(
        id = 3, title = "Gamma Song", artist = "Artist Three",
        album = "Third Album", durationMs = 240_000, uri = "content://media/3",
    ),
)

private class CarouselFakeController : PlaybackController {
    private val _state = MutableStateFlow(
        PlaybackState(
            queue = carouselTracks, currentIndex = 1, isPlaying = true,
            positionMs = 60_000, durationMs = 180_000, smartShuffle = false,
        ),
    )
    override val state: StateFlow<PlaybackState> = _state
    private fun update(block: (PlaybackState) -> PlaybackState) {
        _state.value = block(_state.value)
    }
    override fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) {
        update { it.copy(queue = tracks, currentIndex = startIndex) }
    }
    override fun playNext(track: Track) {}
    override fun addToQueue(track: Track) {}
    override fun addAllToQueue(tracks: List<Track>) {}
    override fun removeFromQueue(index: Int) {}
    override fun moveInQueue(fromIndex: Int, toIndex: Int) {}
    override fun clearQueue() {}
    override fun play() = update { it.copy(isPlaying = true) }
    override fun pause() = update { it.copy(isPlaying = false) }
    override fun togglePlayPause() = update { it.copy(isPlaying = !it.isPlaying) }
    override fun next() = update {
        it.copy(currentIndex = (it.currentIndex + 1).coerceAtMost(it.queue.lastIndex))
    }
    override fun previous() = update {
        it.copy(currentIndex = (it.currentIndex - 1).coerceAtLeast(0))
    }
    override fun seekTo(positionMs: Long) = update { it.copy(positionMs = positionMs) }
    override fun seekToIndex(index: Int) = update { it.copy(currentIndex = index) }
    override fun setShuffle(enabled: Boolean) = update { it.copy(shuffle = enabled) }
    // Mirror service semantics: smart-on enables shuffle itself.
    override fun setSmartShuffle(enabled: Boolean) =
        update {
            it.copy(
                smartShuffle = enabled,
                shuffle = if (enabled) true else it.shuffle,
            )
        }
    override fun setRepeat(mode: RepeatMode) = update { it.copy(repeat = mode) }
    override fun setSleepTimer(minutes: Int) {}
    override fun cycleAbRepeat() {}
    override fun stop() = update { it.copy(isPlaying = false) }
}

/**
 * Items 7+8 preview: real NowPlaying carousel frames (start/mid/end
 * for next and previous, main-clock driven) and a track list with no
 * separator line. PNGs go to previewFile() (NAVORA_PREVIEW_DIR).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w420dp-h900dp")
class CarouselPreviewTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun capture(name: String) {
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val out = Bitmap.createBitmap(
            image.width, image.height, Bitmap.Config.ARGB_8888,
        )
        Canvas(out).drawBitmap(image, 0f, 0f, null)
        val file = previewFile(name)
        FileOutputStream(file).use {
            out.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue("$name empty", file.length() > 0)
    }

    @Test
    fun `carousel next and previous frame strip`() {
        val controller = CarouselFakeController()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    NowPlayingScreen(
                        controller = controller,
                        onToggleFavorite = {},
                        onOpenEqualizer = {},
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        capture("carousel-next-start.png")
        controller.next()
        compose.mainClock.advanceTimeBy(200)
        capture("carousel-next-mid.png")
        compose.mainClock.advanceTimeBy(400)
        capture("carousel-next-end.png")
        controller.previous()
        compose.mainClock.advanceTimeBy(200)
        capture("carousel-previous-mid.png")
        compose.mainClock.advanceTimeBy(400)
        capture("carousel-previous-end.png")
    }

    @Test
    fun `drag peek commit and spring back frames`() {
        val controller = CarouselFakeController()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    NowPlayingScreen(
                        controller = controller,
                        onToggleFavorite = {},
                        onOpenEqualizer = {},
                        gesturesEnabled = true,
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        val cover = compose.onNodeWithContentDescription("Second Album")
        // Mid-drag: finger left, neighbor peeks from the right.
        cover.performTouchInput {
            down(center)
            moveBy(Offset(-center.x * 0.7f, 0f))
        }
        compose.mainClock.advanceTimeBy(100)
        capture("carousel-drag-mid-peek.png")
        // Release past threshold: commit continues to Gamma.
        cover.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(600)
        capture("carousel-drag-commit.png")
        assertTrue(controller.state.value.currentIndex == 2)
        // Small drag right, release below threshold: spring back.
        val gamma = compose.onNodeWithContentDescription("Third Album")
        gamma.performTouchInput {
            down(center)
            moveBy(Offset(center.x * 0.25f, 0f))
        }
        compose.mainClock.advanceTimeBy(100)
        capture("carousel-drag-spring-mid.png")
        gamma.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(800)
        capture("carousel-drag-spring-back.png")
        assertTrue(controller.state.value.currentIndex == 2)
    }

    @Test
    fun `shuffle repeat smart shuffle active states and preview`() {
        val controller = CarouselFakeController()
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    NowPlayingScreen(
                        controller = controller,
                        onToggleFavorite = {},
                        onOpenEqualizer = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        capture("transport-toggles-off.png")
        // Shuffle on: red + dot, description flips.
        compose.onNodeWithContentDescription("Shuffle: off").performClick()
        compose.waitForIdle()
        assertTrue(controller.state.value.shuffle)
        compose.onNodeWithContentDescription("Shuffle: on").assertExists()
        assertTrue(
            compose.onAllNodesWithContentDescription("toggle-dot-on")
                .fetchSemanticsNodes().isNotEmpty(),
        )
        // Repeat OFF -> ALL -> ONE -> OFF.
        compose.onNodeWithContentDescription("Repeat: off").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Repeat: all").assertExists()
        compose.onNodeWithContentDescription("Repeat: all").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Repeat: one").assertExists()
        capture("transport-toggles-on.png")
        compose.onNodeWithContentDescription("Repeat: one").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Repeat: off").assertExists()
        // Shuffle back off.
        compose.onNodeWithContentDescription("Shuffle: on").performClick()
        compose.waitForIdle()
        assertTrue(!controller.state.value.shuffle)
        compose.onNodeWithContentDescription("Shuffle: off").assertExists()
        // Smart-shuffle chip flips its description.
        compose.onNodeWithContentDescription("Smart shuffle: off")
            .performClick()
        compose.waitForIdle()
        assertTrue(controller.state.value.smartShuffle)
        // Chip tap enabled shuffle too (honest red state).
        assertTrue(controller.state.value.shuffle)
        compose.onNodeWithContentDescription("Smart shuffle: on")
            .assertExists()
    }

    @Test
    fun `track rows have no separator line`() {
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Column {
                        carouselTracks.forEachIndexed { index, track ->
                            TrackRow(
                                track = track,
                                isCurrent = index == 1,
                                onClick = {},
                                onOverflow = {},
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        capture("track-rows-no-separator.png")
    }

    @Test
    fun `waveform progressive zoom pill speed ruler bookmark toggle`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repository = LibraryRepository(db)
        runBlocking { repository.applyScan(carouselTracks) }
        val controller = CarouselFakeController()
        var speed by mutableStateOf(1f)
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f)) {
                            NowPlayingScreen(
                                controller = controller,
                                repository = repository,
                                speed = speed,
                                onSpeedChange = { speed = it },
                                onToggleFavorite = {},
                                onOpenEqualizer = {},
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        capture("waveform-progressive-zoom-pill.png")
        // Zoom pill: in -> 2x red level, out -> back to 1x.
        compose.onNodeWithContentDescription("Zoom waveform in").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("2×").assertExists()
        capture("waveform-zoom-pill-2x.png")
        compose.onNodeWithContentDescription("Zoom waveform out").performClick()
        compose.waitForIdle()
        // Bookmark toggle: add -> filled, tap again -> removed + undo.
        compose.onNodeWithContentDescription("Add bookmark here").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription(
                "Remove bookmarks from this track",
            ).fetchSemanticsNodes().isNotEmpty()
        }
        capture("bookmark-on.png")
        compose.onNodeWithContentDescription(
            "Remove bookmarks from this track",
        ).performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription("Add bookmark here")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Undo").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription(
                "Remove bookmarks from this track",
            ).fetchSemanticsNodes().isNotEmpty()
        }
        // Minimal speed slider opens from the second-row value.
        compose.onNodeWithText("1.00×").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("speed-value").assertExists()
        compose.onNodeWithText("0.5×").assertExists()
        compose.onNodeWithText("2×").assertExists()
        capture("nowplaying-speed-minimal.png")
        db.close()
    }

    @Test
    fun `waveform progressive partial preview`() {
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(
                        Modifier.fillMaxSize().padding(21.dp),
                        contentAlignment = androidx.compose.ui.Alignment.Center,
                    ) {
                        WaveformSeekBar(
                            fraction = 0.3f,
                            seed = 2L,
                            contentDescription = "Seek",
                            onSeekFraction = {},
                            peaksState = WaveformPeaksState.Partial(
                                WaveformPeaks.seededPeaks(
                                    2L, WaveformPeaks.BUCKET_COUNT,
                                ),
                                filledBuckets = 80,
                            ),
                            modifier = Modifier.fillMaxWidth().height(53.dp),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        capture("waveform-progressive-partial.png")
    }

    @Test
    fun `lyrics english in rtl ui with persian translation preview`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repository = LibraryRepository(db)
        runBlocking {
            repository.applyScan(carouselTracks)
            repository.saveLyricsTranslation(
                2L,
                "همه‌چیز روبه‌راه می‌شود\n" +
                    "که در راه دوستش دارم؟\n" +
                    "و هرگز رهایش نمی‌کنم",
                shift = 0,
            )
        }
        val document = LrcParser.parse(
            "[00:55.00]Everything will be alright\n" +
                "[01:00.00]That I love on the go?\n" +
                "[01:05.00]And I will never let it go",
        )
        compose.setContent {
            // fa UI: RTL layout direction around an English lyric.
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Rtl,
            ) {
                NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        NowPlayingScreen(
                            controller = CarouselFakeController(),
                            repository = repository,
                            onToggleFavorite = {},
                            onOpenEqualizer = {},
                            lyricsLoader = { document },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        // Single tap: inline lyrics in the title block, no navigation
        // (cover + title area stay; pill switches to INFO).
        compose.onNodeWithText("LYRICS").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription(
                "x",
            ).fetchSemanticsNodes().isEmpty()
        }
        compose.waitForIdle()
        compose.onNodeWithText("INFO").assertExists()
        compose.onNodeWithText("Beta Song").assertDoesNotExist()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("که در راه دوستش دارم؟")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("که در راه دوستش دارم؟").assertExists()
        capture("lyrics-inline-english-rtl.png")
        // Long-press: full lyrics section.
        compose.onNodeWithText("INFO").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("That I love on the go?").assertExists()
        compose.onNodeWithText("که در راه دوستش دارم؟").assertExists()
        capture("lyrics-english-rtl-translation.png")
        db.close()
    }

    @Test
    fun `inline lyrics instrumental shows only music note`() {
        val document = LrcParser.parse(
            "[01:30.00]First line comes much later",
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Rtl,
            ) {
                NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        NowPlayingScreen(
                            controller = CarouselFakeController(),
                            onToggleFavorite = {},
                            onOpenEqualizer = {},
                            lyricsLoader = { document },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("LYRICS").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithContentDescription(
            "Instrumental part or no synced lyrics",
        ).assertExists()
        capture("lyrics-inline-instrumental-note.png")
    }

    @Test
    fun `cover vertical drag is volume chrome drag closes sheet`() {
        val controller = CarouselFakeController()
        val volumeSteps = mutableListOf<Int>()
        var closed = false
        var sheetOffset = -1f
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                val sheet = rememberPlayerSheetState()
                val scope = rememberCoroutineScope()
                val density = LocalDensity.current.density
                var open by remember { mutableStateOf(true) }
                val horizontalCloseDrag = remember {
                    HorizontalCloseDragCallbacks(
                        onStart = {},
                        onDrag = { dx ->
                            sheet.dragToX(dx)
                        },
                        onRelease = { _, velocityX ->
                            scope.launch {
                                val didClose = sheet.settleHorizontal(
                                    velocityX, density,
                                    reducedMotion = false,
                                )
                                if (didClose) {
                                    open = false
                                    closed = true
                                }
                            }
                        },
                    )
                }
                val closeDrag = remember {
                    CloseDragCallbacks(
                        onStart = {},
                        onDrag = { dy ->
                            sheet.dragTo(dy)
                        },
                        onRelease = { _, velocityY ->
                            scope.launch {
                                val didClose = sheet.settle(
                                    velocityY, density,
                                    reducedMotion = false,
                                )
                                sheetOffset = sheet.offsetPx.value
                                if (didClose) {
                                    open = false
                                    closed = true
                                }
                            }
                        },
                    )
                }
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize()) {
                        // Library behind the sheet.
                        Column(Modifier.fillMaxSize()) {
                            carouselTracks.forEachIndexed { index, track ->
                                TrackRow(
                                    track = track,
                                    isCurrent = index == 1,
                                    onClick = {},
                                    onOverflow = {},
                                )
                            }
                        }
                        // Mini-player entering as the sheet leaves.
                        Box(
                            Modifier.align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(72.dp)
                                .playerSheetMini(sheet)
                                .background(
                                    MaterialTheme.colorScheme
                                        .surfaceVariant,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            androidx.compose.material3.Text(
                                "Beta Song — Artist Two",
                            )
                        }
                        if (open) {
                            Box(
                                Modifier.fillMaxSize()
                                    .playerSheet(sheet),
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme
                                        .background,
                                ) {
                                    NowPlayingScreen(
                                        controller = controller,
                                        onToggleFavorite = {},
                                        onOpenEqualizer = {},
                                        gesturesEnabled = true,
                                        onVolumeSteps = {
                                            volumeSteps += it
                                        },
                                        onClosePlayer = {},
                                        closeDrag = closeDrag,
                                        horizontalCloseDrag =
                                            horizontalCloseDrag,
                                        sheetState = sheet,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        val cover = compose.onNodeWithContentDescription("Second Album")
        // Aster's rule: a downward drag STARTING ON THE COVER is
        // volume-down, never the close sheet — even a big one.
        cover.performTouchInput {
            down(center)
            repeat(26) { moveBy(Offset(0f, center.y * 0.1f)) }
        }
        compose.mainClock.advanceTimeBy(150)
        cover.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(900)
        assertTrue(
            "cover drag-down steps volume down: $volumeSteps",
            volumeSteps.isNotEmpty() && volumeSteps.all { it < 0 },
        )
        assertTrue("cover drag-down must not close", !closed)
        // Upward on the cover is volume-up (symmetric).
        volumeSteps.clear()
        cover.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -center.y * 0.1f)) }
        }
        compose.mainClock.advanceTimeBy(100)
        cover.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(300)
        assertTrue(
            "cover drag-up steps volume up: $volumeSteps",
            volumeSteps.isNotEmpty() && volumeSteps.all { it > 0 },
        )
        assertTrue("cover drag-up must not close", !closed)
        // Horizontal cover swipe still drives the carousel (next).
        cover.performTouchInput {
            down(center)
            repeat(20) { moveBy(Offset(-center.x * 0.12f, 0f)) }
        }
        compose.mainClock.advanceTimeBy(100)
        cover.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(900)
        assertTrue(
            "horizontal cover swipe commits next track, index=" +
                controller.state.value.currentIndex +
                " closed=" + closed,
            controller.state.value.currentIndex == 2,
        )
        // Small sideways drag on chrome: sheet follows, springs
        // back below the 110dp threshold, player stays open.
        val titleSmall = compose.onAllNodesWithText("Gamma Song")[1]
        titleSmall.performTouchInput {
            down(center)
            repeat(4) { moveBy(Offset(16f, 0f)) }
        }
        compose.mainClock.advanceTimeBy(100)
        titleSmall.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(900)
        assertTrue("small sideways drag springs back", !closed)
        // Drag-down starting BELOW the cover (title row chrome)
        // is the sheet close: mid-drag preview, then close.
        val title = compose.onAllNodesWithText("Gamma Song")[1]
        title.performTouchInput {
            down(center)
            repeat(60) { moveBy(Offset(0f, 24f)) }
        }
        compose.mainClock.advanceTimeBy(150)
        capture("player-sheet-drag-mid.png")
        title.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1200)
        assertTrue("chrome drag-down closes", closed)
        capture("player-sheet-closed-mini.png")
    }

    @Test
    fun `horizontal sheet drag recomposes nothing`() {
        // Lag regression: offset must be read only in the
        // graphicsLayer lambda, so 60 drag samples recompose the
        // sheet content zero times and land synchronously.
        lateinit var sheet: io.github.asterlywin.navora.core.ui
            .PlayerSheetState
        var compositions = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                sheet = rememberPlayerSheetState()
                Box(
                    Modifier.fillMaxSize().playerSheet(sheet),
                ) {
                    androidx.compose.runtime.SideEffect {
                        compositions++
                    }
                    androidx.compose.material3.Text("sheet body")
                }
            }
        }
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        val before = compositions
        compose.runOnIdle {
            repeat(60) { sheet.dragToX(it * 4f) }
        }
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        assertEquals(
            "drag samples must not recompose sheet content",
            before, compositions,
        )
        assertEquals(236f, sheet.offsetXPx.value, 0.001f)
        // Vertical close drag: same rule (offset + corner clip
        // live in the graphicsLayer lambda only).
        val beforeVertical = compositions
        compose.runOnIdle {
            repeat(60) { sheet.dragTo(it * 6f) }
        }
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        assertEquals(
            "vertical drag samples must not recompose sheet content",
            beforeVertical, compositions,
        )
        assertEquals(354f, sheet.offsetPx.value, 0.001f)
        assertTrue(sheet.isInteracting)
    }

    @Test
    fun `sideways chrome drag closes cover horizontal is carousel`() {
        val controller = CarouselFakeController()
        var closed = false
        var horizontalDrags = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                val sheet = rememberPlayerSheetState()
                val scope = rememberCoroutineScope()
                val density = LocalDensity.current.density
                var open by remember { mutableStateOf(true) }
                val horizontalCloseDrag = remember {
                    HorizontalCloseDragCallbacks(
                        onStart = {},
                        onDrag = { dx ->
                            horizontalDrags++
                            sheet.dragToX(dx)
                        },
                        onRelease = { _, velocityX ->
                            scope.launch {
                                val didClose = sheet.settleHorizontal(
                                    velocityX, density,
                                    reducedMotion = false,
                                )
                                if (didClose) {
                                    open = false
                                    closed = true
                                }
                            }
                        },
                    )
                }
                Surface(color = MaterialTheme.colorScheme.background) {
                    if (open) {
                        Box(
                            Modifier.fillMaxSize().playerSheet(sheet),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme
                                    .background,
                            ) {
                                NowPlayingScreen(
                                    controller = controller,
                                    onToggleFavorite = {},
                                    onOpenEqualizer = {},
                                    gesturesEnabled = true,
                                    onClosePlayer = {},
                                    horizontalCloseDrag =
                                        horizontalCloseDrag,
                                    sheetState = sheet,
                                )
                            }
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        // Horizontal drag ON the cover: carousel, never sideways
        // close (arbitration by consumption).
        val cover = compose.onNodeWithContentDescription("Second Album")
        cover.performTouchInput {
            down(center)
            repeat(20) { moveBy(Offset(-center.x * 0.12f, 0f)) }
        }
        compose.mainClock.advanceTimeBy(100)
        cover.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(900)
        assertTrue(
            "cover horizontal is carousel",
            controller.state.value.currentIndex == 2,
        )
        assertTrue(
            "cover horizontal never reaches sideways close",
            horizontalDrags == 0 && !closed,
        )
        // Big sideways drag on chrome (title): closes sideways.
        val title = compose.onNodeWithText("Gamma Song")
        title.performTouchInput {
            down(center)
            repeat(30) { moveBy(Offset(24f, 0f)) }
        }
        compose.mainClock.advanceTimeBy(150)
        capture("player-sheet-sideways-mid.png")
        title.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1200)
        assertTrue("sideways chrome drag closes", closed)
    }
}
