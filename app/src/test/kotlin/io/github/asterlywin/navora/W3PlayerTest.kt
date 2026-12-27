package io.github.asterlywin.navora

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsActions
import io.github.asterlywin.navora.core.lyrics.LyricLine
import io.github.asterlywin.navora.core.lyrics.LyricsDocument
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.feature.nowplaying.NowPlayingScreen
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.RepeatMode
import java.io.File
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

private val w3Tracks = listOf(
    Track(
        id = 1, title = "Alpha Song", artist = "Artist One", album = "First Album",
        durationMs = 200_000, uri = "content://media/1", rating = 4, playCount = 3,
    ),
    Track(
        id = 2, title = "Beta Song", artist = "Artist Two", album = "Second Album",
        durationMs = 180_000, uri = "content://media/2",
    ),
    Track(
        id = 3, title = "Gamma Song", artist = "Artist Three", album = "Third Album",
        durationMs = 240_000, uri = "content://media/3",
    ),
)

/** Contract fake with real state transitions for W3 flows. */
private class W3FakeController : PlaybackController {
    private val _state = MutableStateFlow(
        PlaybackState(
            queue = w3Tracks, currentIndex = 1, isPlaying = true,
            positionMs = 60_000, durationMs = 180_000,
        ),
    )
    override val state: StateFlow<PlaybackState> = _state
    val recorded = mutableListOf<String>()

    private fun update(block: (PlaybackState) -> PlaybackState) {
        _state.value = block(_state.value)
    }

    override fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) {
        update { it.copy(queue = tracks, currentIndex = startIndex, isPlaying = true) }
    }
    override fun playNext(track: Track) { recorded += "playNext" }
    override fun addToQueue(track: Track) { recorded += "addToQueue" }
    override fun removeFromQueue(index: Int) { recorded += "remove:$index" }
    override fun moveInQueue(fromIndex: Int, toIndex: Int) { recorded += "move" }
    override fun clearQueue() { recorded += "clearQueue" }
    override fun play() = update { it.copy(isPlaying = true) }
    override fun pause() = update { it.copy(isPlaying = false) }
    override fun togglePlayPause() = update { it.copy(isPlaying = !it.isPlaying) }
    override fun next() = update {
        it.copy(currentIndex = (it.currentIndex + 1).coerceAtMost(it.queue.lastIndex))
    }
    override fun previous() = update {
        it.copy(currentIndex = (it.currentIndex - 1).coerceAtLeast(0))
    }
    override fun seekTo(positionMs: Long) {
        recorded += "seek:$positionMs"
        update { it.copy(positionMs = positionMs) }
    }
    override fun seekToIndex(index: Int) = update { it.copy(currentIndex = index) }
    override fun setShuffle(enabled: Boolean) = update { it.copy(shuffle = enabled) }
    override fun setSmartShuffle(enabled: Boolean) =
        update { it.copy(smartShuffle = enabled) }
    override fun setRepeat(mode: RepeatMode) = update { it.copy(repeat = mode) }
    override fun setSleepTimer(minutes: Int) { recorded += "sleep:$minutes" }
    override fun cycleAbRepeat() {
        recorded += "ab"
        update {
            when {
                it.abRepeatStartMs == null -> it.copy(abRepeatStartMs = it.positionMs)
                it.abRepeatEndMs == null -> it.copy(abRepeatEndMs = it.positionMs)
                else -> it.copy(abRepeatStartMs = null, abRepeatEndMs = null)
            }
        }
    }
    override fun stop() = update { it.copy(isPlaying = false) }
}

@Composable
private fun W3NowPlaying(
    controller: W3FakeController,
    recorded: MutableList<String>,
    speed: Float = 1f,
    onSpeedChange: (Float) -> Unit = { recorded += "speed:$it" },
) {
    NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
        Surface(color = MaterialTheme.colorScheme.background) {
            NowPlayingScreen(
                controller = controller,
                onToggleFavorite = { recorded += "favorite" },
                onOpenEqualizer = { recorded += "eq" },
                lyricsLoader = {
                    LyricsDocument(
                        lines = listOf(
                            LyricLine(0, "First lyric line"),
                            LyricLine(30_000, "Second lyric line"),
                            LyricLine(60_000, "Third lyric line"),
                        ),
                        plainText = "First lyric line\nSecond lyric line\nThird lyric line",
                        isSynced = true,
                    )
                },
                onOpenFileInfo = { recorded += "info" },
                speed = speed,
                onSpeedChange = onSpeedChange,
            )
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w800dp-h1200dp")
class W3FlowTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `mini player controls act and seek works`() {
        val controller = W3FakeController()
        var opened = false
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    val state by remember { mutableStateOf(controller.state.value) }
                    MiniPlayer(
                        playback = state,
                        onOpen = { opened = true },
                        onTogglePlayPause = { controller.togglePlayPause() },
                        onPrevious = { controller.previous() },
                        onNext = { controller.next() },
                        onSeek = { controller.seekTo(it) },
                    )
                }
            }
        }
        compose.onNodeWithText("Beta Song").assertExists()
        compose.onNodeWithContentDescription("Previous").performClick()
        assertEquals(0, controller.state.value.currentIndex)
        compose.onNodeWithContentDescription("Next").performClick()
        assertEquals(1, controller.state.value.currentIndex)
        compose.onNodeWithContentDescription("Pause").performClick()
        assertEquals(false, controller.state.value.isPlaying)
        // Linear seek via semantics setProgress (slider contract).
        compose.onNodeWithContentDescription("Seek")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }
        compose.waitForIdle()
        assertTrue(
            "expected seek recorded, got ${controller.recorded}",
            controller.recorded.any { it.startsWith("seek:") },
        )
        compose.onNodeWithText("Beta Song").performClick()
        assertTrue(opened)
    }

    @Test
    fun `now playing lyrics pill transport speed ab and queue`() {
        val controller = W3FakeController()
        val recorded = mutableListOf<String>()
        var speed by mutableStateOf(1f)
        compose.setContent {
            W3NowPlaying(controller, recorded, speed) { speed = it }
        }
        compose.waitForIdle()
        // Cover/info is the default; tapping LYRICS swaps the title
        // block for inline lyrics in place (the reference player), pill -> INFO.
        compose.onNodeWithText("Beta Song").assertExists()
        compose.onNodeWithText("INFO").assertDoesNotExist()
        compose.onNodeWithText("LYRICS").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithText("Third lyric line").assertExists()
        compose.onNodeWithText("Beta Song").assertDoesNotExist()
        compose.onNodeWithText("INFO").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithText("Beta Song").assertExists()

        // Waveform seek via setProgress semantics.
        compose.onNodeWithContentDescription("Seek")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0.25f) }
        compose.waitForIdle()
        assertEquals(45_000L, controller.state.value.positionMs)

        // Transport + shuffle/repeat.
        compose.onNodeWithContentDescription("Next").performClick()
        assertEquals(2, controller.state.value.currentIndex)
        compose.onNodeWithContentDescription("Previous").performClick()
        assertEquals(1, controller.state.value.currentIndex)
        compose.onNodeWithContentDescription("Shuffle: off").performClick()
        assertTrue(controller.state.value.shuffle)
        compose.onNodeWithContentDescription("Repeat: off").performClick()
        assertEquals(RepeatMode.ALL, controller.state.value.repeat)

        // Speed value opens the tempo slider; setting it changes speed.
        compose.onNodeWithText("1.00×").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("1.25").performClick()
        compose.waitForIdle()
        assertEquals(1.25f, speed)
        // Close the ruler via its label; second row returns.
        compose.onNodeWithText("Playback speed").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("A-B").performClick()
        compose.waitForIdle()
        assertEquals(45_000L, controller.state.value.abRepeatStartMs)
        compose.onNodeWithText("A set").performClick()
        compose.waitForIdle()
        assertEquals(45_000L, controller.state.value.abRepeatEndMs)

        // Queue info opens the queue sheet.
        compose.onNodeWithText("2/3").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Alpha Song").assertExists()
    }

    @Test
    fun `render w3 preview`() {
        val controller = W3FakeController()
        val recorded = mutableListOf<String>()
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.width(265.dp)) {
                            Column(Modifier.fillMaxSize()) {
                                MiniPlayer(
                                    playback = controller.state.collectAsState().value,
                                    onOpen = {},
                                    onTogglePlayPause = {},
                                    onPrevious = {},
                                    onNext = {},
                                    onSeek = {},
                                )
                                Box(Modifier.weight(1f)) {
                                    W3NowPlaying(controller, recorded)
                                }
                            }
                        }
                        Box(Modifier.width(265.dp)) {
                            W3NowPlaying(W3FakeController(), recorded)
                        }
                        Box(Modifier.width(265.dp)) {
                            W3NowPlaying(W3FakeController(), recorded)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        // Third panel shows lyrics via the LYRICS pill.
        compose.onAllNodesWithTextForPreview()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val out = previewFile("navora-w3-preview.png")
        out.parentFile?.mkdirs()
        FileOutputStream(out).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(out.length() > 0)
    }
}

private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>
    .onAllNodesWithTextForPreview() {
    val nodes = onAllNodesWithTextNodes()
    nodes[nodes.fetchSemanticsNodes().size - 1].performClick()
    waitForIdle()
}

private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>
    .onAllNodesWithTextNodes() =
    onAllNodes(androidx.compose.ui.test.hasText("LYRICS"))
