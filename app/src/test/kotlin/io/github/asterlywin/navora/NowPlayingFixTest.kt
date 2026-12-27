package io.github.asterlywin.navora

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.lyrics.LyricLine
import io.github.asterlywin.navora.core.lyrics.LyricsDocument
import io.github.asterlywin.navora.core.lyrics.OnlineLyricsResult
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.ui.TrackActionCallbacks
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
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

private val fixTracks = listOf(
    Track(
        id = 1, title = "Daramet", artist = "Themoons", album = "Single",
        durationMs = 212_000, uri = "content://media/1", rating = 4, isFavorite = true,
    ),
    Track(
        id = 2, title = "Second", artist = "Artist", album = "Album",
        durationMs = 180_000, uri = "content://media/2",
    ),
)

private class FixFakeController(
    positionMs: Long = 65_000,
    isPlaying: Boolean = true,
) : PlaybackController {
    private val _state = MutableStateFlow(
        PlaybackState(
            queue = fixTracks, currentIndex = 0, isPlaying = isPlaying,
            positionMs = positionMs, durationMs = 212_000,
        ),
    )
    override val state: StateFlow<PlaybackState> = _state
    val recorded = mutableListOf<String>()
    private fun update(block: (PlaybackState) -> PlaybackState) {
        _state.value = block(_state.value)
    }
    override fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) =
        update { it.copy(queue = tracks, currentIndex = startIndex, isPlaying = true) }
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
    override fun cycleAbRepeat() { recorded += "ab" }
    override fun stop() = update { it.copy(isPlaying = false) }
}

private val syncedLyrics = LyricsDocument(
    lines = listOf(
        LyricLine(0, "First line"),
        LyricLine(30_000, "Second line"),
        LyricLine(60_000, "Third active line"),
        LyricLine(90_000, "Fourth line"),
        LyricLine(120_000, "Fifth line"),
    ),
    plainText = "First line\nSecond line\nThird active line",
    isSynced = true,
)

private val plainLyrics = LyricsDocument(
    lines = listOf(
        LyricLine(null, "Plain first"),
        LyricLine(null, "Plain second"),
    ),
    plainText = "Plain first\nPlain second",
    isSynced = false,
)

@Composable
private fun FixNowPlaying(
    controller: FixFakeController,
    lyrics: LyricsDocument?,
    rtl: Boolean = false,
    recorded: MutableList<String> = mutableListOf(),
) {
    NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
        Surface(color = MaterialTheme.colorScheme.background) {
            CompositionLocalProvider(
                LocalLayoutDirection provides
                    if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                NowPlayingScreen(
                    controller = controller,
                    onToggleFavorite = { recorded += "favorite:${it.id}" },
                    onOpenEqualizer = { recorded += "eq" },
                    onOpenDrawer = { recorded += "drawer" },
                    onGoToAlbum = { recorded += "album:${it.album}" },
                    onGoToPlaylist = { recorded += "playlist" },
                    trackActions = TrackActionCallbacks(
                        onFileInfo = { recorded += "info:${it.id}" },
                        onAddBookmark = { recorded += "bookmark" },
                        onShare = { recorded += "share:${it.size}" },
                        onCopyTo = { recorded += "copy" },
                        onMoveTo = { recorded += "move" },
                        onSetRingtone = { recorded += "ringtone" },
                        onRemoveFromDevice = {
                            recorded += "delete:${it.size}"
                        },
                        onSendToPlaylists = {
                            recorded += "send:${it.size}"
                        },
                        onOpenQueue = { recorded += "queue" },
                        onSetRating = { _, stars ->
                            recorded += "rating:$stars"
                        },
                    ),
                    lyricsLoader = { lyrics },
                    onlineLyricsFetcher = {
                        OnlineLyricsResult.Failed(
                            io.github.asterlywin.navora.core.lyrics
                                .OnlineLyricsError.NOT_FOUND,
                        )
                    },
                    onOpenFileInfo = { recorded += "info:${it.id}" },
                )
            }
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w822dp-h891dp")
class NowPlayingFixTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `transport order is physical in rtl now playing and mini player`() {
        val controller = FixFakeController()
        compose.setContent { FixNowPlaying(controller, syncedLyrics, rtl = true) }
        compose.waitForIdle()
        val prev = compose.onNodeWithContentDescription("Previous")
            .getBoundsInRoot()
        val pause = compose.onNodeWithContentDescription("Pause")
            .getBoundsInRoot()
        val next = compose.onNodeWithContentDescription("Next")
            .getBoundsInRoot()
        assertTrue("prev $prev must be left of pause $pause", prev.right <= pause.left)
        assertTrue("next $next must be right of pause $pause", next.left >= pause.right)
        // Fixed surface: transport visible without any scrolling.
        compose.onNodeWithText("Daramet").assertExists()
        compose.onNodeWithContentDescription("Seek").assertExists()
    }

    @Test
    fun `mini player transport order is physical in rtl`() {
        val controller = FixFakeController()
        val playbackState = controller.state.value
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    CompositionLocalProvider(
                        LocalLayoutDirection provides LayoutDirection.Rtl,
                    ) {
                        MiniPlayer(
                            playback = playbackState,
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
        val prev = compose.onNodeWithContentDescription("Previous")
            .getBoundsInRoot()
        val pause = compose.onNodeWithContentDescription("Pause")
            .getBoundsInRoot()
        val next = compose.onNodeWithContentDescription("Next")
            .getBoundsInRoot()
        // Centers, not edges: 32dp buttons carry 48dp touch targets
        // whose semantics bounds overlap neighbours.
        assertTrue(
            "prev $prev pause $pause next $next",
            (prev.left + prev.right) / 2 < (pause.left + pause.right) / 2 &&
                (pause.left + pause.right) / 2 < (next.left + next.right) / 2,
        )
    }

    @Test
    fun `synced lyrics show active line and transport stays visible`() {
        val controller = FixFakeController(positionMs = 65_000)
        compose.setContent { FixNowPlaying(controller, syncedLyrics) }
        compose.waitForIdle()
        // Full lyrics section: double-tap-and-hold on the pill.
        compose.onNodeWithText("LYRICS").performTouchInput {
            down(center); advanceEventTime(80); up()
            advanceEventTime(150)
            down(center); advanceEventTime(800); up()
        }
        compose.waitForIdle()
        compose.onNodeWithText("Third active line").assertExists()
        // Controls must not be pushed off-screen by the lyrics tab.
        compose.onNodeWithContentDescription("Next").assertExists()
        compose.onNodeWithContentDescription("Pause").assertExists()
        compose.onNodeWithContentDescription("Seek").assertExists()
        // Tap-to-seek on a synced line.
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText("Fourth line").performClick()
        compose.waitForIdle()
        assertEquals(90_000L, controller.state.value.positionMs)
    }

    @Test
    fun `plain lyrics are labeled unsynced with online fetch offered`() {
        val controller = FixFakeController()
        compose.setContent { FixNowPlaying(controller, plainLyrics) }
        compose.waitForIdle()
        compose.onNodeWithText("LYRICS").performTouchInput {
            down(center); advanceEventTime(80); up()
            advanceEventTime(150)
            down(center); advanceEventTime(800); up()
        }
        compose.waitForIdle()
        compose.onNodeWithText(
            "These lyrics have no timing, so the current line cannot be highlighted.",
        ).assertExists()
        compose.onNodeWithText("Fetch online lyrics").assertExists()
        compose.onNodeWithContentDescription("Next").assertExists()
    }

    @Test
    fun `reference layout top bar pill title block and no rating stars`() {
        val controller = FixFakeController()
        val recorded = mutableListOf<String>()
        compose.setContent {
            FixNowPlaying(controller, syncedLyrics, recorded = recorded)
        }
        compose.waitForIdle()
        // Top bar: hamburger / favorite / EQ / sleep timer.
        compose.onNodeWithContentDescription("Open menu").performClick()
        compose.onNodeWithContentDescription("Favorite").assertExists()
        compose.onNodeWithContentDescription("Equalizer").performClick()
        compose.onNodeWithContentDescription("Sleep timer").assertExists()
        assertTrue(recorded.containsAll(listOf("drawer", "eq")))
        // LYRICS pill + centered title/artist/album + bookmark/overflow.
        compose.onNodeWithText("LYRICS").assertExists()
        compose.onNodeWithText("Daramet").assertExists()
        compose.onNodeWithText("Themoons").assertExists()
        compose.onNodeWithText("Single").assertExists()
        compose.onNodeWithContentDescription("Add bookmark here")
            .assertExists()
        compose.onNodeWithContentDescription("More options").assertExists()
        // Waveform + transport + second row.
        compose.onNodeWithContentDescription("Seek").assertExists()
        compose.onNodeWithContentDescription("Shuffle: off").assertExists()
        compose.onNodeWithContentDescription("Previous").assertExists()
        compose.onNodeWithContentDescription("Pause").assertExists()
        compose.onNodeWithContentDescription("Next").assertExists()
        compose.onNodeWithContentDescription("Repeat: off").assertExists()
        compose.onNodeWithText("1/2").assertExists()
        compose.onNodeWithText("A-B").assertExists()
        // Rating stars are gone from the player even for a rated
        // track (rating lives in the long-press menu / media session).
        assertEquals(
            0,
            compose.onAllNodes(hasStateDescription("4 of 5 stars"))
                .fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            compose.onAllNodes(hasStateDescription("Not rated"))
                .fetchSemanticsNodes().size,
        )
    }

    @Test
    fun `overflow menu items are all wired`() {
        val controller = FixFakeController()
        val recorded = mutableListOf<String>()
        compose.setContent {
            FixNowPlaying(controller, syncedLyrics, recorded = recorded)
        }
        compose.waitForIdle()
        fun openMenu() {
            compose.onNodeWithContentDescription("More options")
                .performClick()
            compose.waitForIdle()
        }
        openMenu()
        listOf(
            "File info…", "Remove from favorites", "Go to album",
            "Go to playlist", "Share…", "Send to playlists…",
            "Remove from playlist", "Remove from device",
        ).forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText("File info…").performClick()
        compose.waitForIdle()
        openMenu()
        compose.onNodeWithText("Go to album").performClick()
        compose.waitForIdle()
        openMenu()
        compose.onNodeWithText("Go to playlist").performClick()
        compose.waitForIdle()
        openMenu()
        compose.onNodeWithText("Share…").performClick()
        compose.waitForIdle()
        openMenu()
        compose.onNodeWithText("Send to playlists…").performClick()
        compose.waitForIdle()
        openMenu()
        compose.onNodeWithText("Remove from device").performClick()
        compose.waitForIdle()
        openMenu()
        compose.onNodeWithText("Remove from playlist").performClick()
        compose.waitForIdle()
        assertTrue(
            "recorded=$recorded controller=${controller.recorded}",
            recorded.containsAll(
                listOf(
                    "info:1", "album:Single", "playlist", "share:1",
                    "send:1", "delete:1",
                ),
            ) && controller.recorded.contains("remove:0"),
        )
    }

    @Test
    fun `render now playing fix preview`() {
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.width(411.dp)) {
                            FixNowPlaying(FixFakeController(), syncedLyrics, rtl = true)
                        }
                        Box(Modifier.width(411.dp)) {
                            FixNowPlaying(FixFakeController(), syncedLyrics, rtl = true)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        // Second panel: lyrics tab.
        val tabs = compose.onAllNodes(
            androidx.compose.ui.test.hasText("LYRICS"),
        )
        tabs[tabs.fetchSemanticsNodes().size - 1].performClick()
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val out = previewFile("navora-player-preview.png")
        out.parentFile?.mkdirs()
        FileOutputStream(out).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(out.length() > 0)
    }

    @Test
    fun `ab long press shows guide within screen bounds`() {
        val controller = FixFakeController()
        compose.setContent { FixNowPlaying(controller, syncedLyrics) }
        compose.waitForIdle()
        compose.onNodeWithText("A-B").performTouchInput { longClick() }
        compose.waitForIdle()
        val guide = compose.onNodeWithText(
            "A-B repeat is off. Tap to set the loop start (A) at the current position.",
        )
        guide.assertExists()
        guide.assertIsDisplayed()
        val bounds = guide.getBoundsInRoot()
        val root = compose.onAllNodes(androidx.compose.ui.test.isRoot())[0].getBoundsInRoot()
        assertTrue("guide $bounds must be inside root $root",
            bounds.top >= root.top && bounds.bottom <= root.bottom &&
                bounds.left >= root.left && bounds.right <= root.right)
        assertTrue("long press must not cycle A-B", controller.recorded.none { it == "ab" })
    }

    @Test
    fun `lyrics double tap and hold opens full lyrics section`() {
        val controller = FixFakeController()
        compose.setContent { FixNowPlaying(controller, syncedLyrics) }
        compose.waitForIdle()
        compose.onNodeWithText("LYRICS").performTouchInput {
            down(center); advanceEventTime(80); up()
            advanceEventTime(120)
            down(center); advanceEventTime(700); up()
        }
        compose.waitForIdle()
        // Full section: INFO pill + non-active lines listed.
        compose.onNodeWithText("INFO").assertExists()
        compose.onNodeWithText("First line").assertExists()
        compose.onNodeWithText("Fifth line").assertExists()
    }

    @Test
    fun `lyrics single tap toggles inline only`() {
        val controller = FixFakeController()
        compose.setContent { FixNowPlaying(controller, syncedLyrics) }
        compose.waitForIdle()
        compose.onNodeWithText("LYRICS").performTouchInput {
            down(center); advanceEventTime(80); up()
        }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithText("INFO").assertExists()
        // Inline shows active + next, not the whole list.
        compose.onNodeWithText("First line").assertDoesNotExist()
    }

    @Test
    fun `lyrics repeated toggles then double tap hold opens section paused no lyrics`() {
        // Video evidence: paused, track without lyrics, pill only
        // toggled inline and the full section never opened.
        val controller = FixFakeController(positionMs = 60_000, isPlaying = false)
        compose.setContent { FixNowPlaying(controller, null) }
        compose.waitForIdle()
        // Repeated single toggles first, like the video.
        repeat(3) {
            compose.onNodeWithText(
                if (it % 2 == 0) "LYRICS" else "INFO",
            ).performTouchInput { click() }
            compose.mainClock.advanceTimeBy(600)
            compose.waitForIdle()
        }
        compose.onNodeWithText("INFO").assertExists()
        // Double-tap-and-hold: full section must open even with no
        // lyrics, showing the empty/search state, never nothing.
        compose.onNodeWithText("INFO").performTouchInput {
            down(center); advanceEventTime(80); up()
            advanceEventTime(150)
            down(center); advanceEventTime(800); up()
        }
        compose.waitForIdle()
        compose.onNodeWithText("No lyrics in this file or next to it.").assertExists()
        compose.onNodeWithText("Fetch online lyrics").assertExists()
    }

    @Test
    fun `lyrics long press alone opens full section`() {
        val controller = FixFakeController(isPlaying = false)
        compose.setContent { FixNowPlaying(controller, syncedLyrics) }
        compose.waitForIdle()
        compose.onNodeWithText("LYRICS").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("First line").assertExists()
        compose.onNodeWithText("Fifth line").assertExists()
    }

    @Test
    fun `render waveform mid detection preview`() {
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(
                        Modifier.fillMaxSize()
                            .padding(horizontal = 21.3.dp, vertical = 40.dp),
                    ) {
                        io.github.asterlywin.navora.core.ui.WaveformSeekBar(
                            fraction = 0.3f,
                            seed = 1L,
                            contentDescription = "Seek",
                            onSeekFraction = {},
                            peaksState =
                                io.github.asterlywin.navora.core.ui
                                    .WaveformPeaksState.Partial(
                                        FloatArray(160) { i ->
                                            0.25f + 0.65f *
                                                kotlin.math.abs(
                                                    kotlin.math.sin(i * 0.55f),
                                                )
                                        },
                                        filledBuckets = 96,
                                    ),
                            modifier = Modifier.fillMaxWidth().height(53.3.dp),
                        )
                    }
                }
            }
        }
        // Let the sweep chase the real 60% progress, then capture
        // mid-rise behind the edge.
        compose.mainClock.advanceTimeBy(180)
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val out = previewFile("waveform-detection-mid.png")
        out.parentFile?.mkdirs()
        FileOutputStream(out).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(out.length() > 0)
    }
}
