package io.github.asterlywin.navora

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.EqualizerPreset
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.DEFAULT_GESTURE_ACTIONS
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.settingsschema.GestureSlot
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.ui.GestureFeedback
import io.github.asterlywin.navora.core.ui.GestureFeedbackOverlay
import io.github.asterlywin.navora.core.ui.NavoraPullToRefresh
import io.github.asterlywin.navora.core.ui.coverGestures
import io.github.asterlywin.navora.feature.nowplaying.NowPlayingScreen
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.RepeatMode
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

private val batch3Tracks = listOf(
    Track(
        id = 1, title = "Daramet", artist = "Themoons", album = "Single",
        durationMs = 212_000, uri = "content://media/1",
    ),
    Track(
        id = 2, title = "Second", artist = "Artist", album = "Album",
        durationMs = 180_000, uri = "content://media/2",
    ),
)

private class Batch3FakeController : PlaybackController {
    private val _state = MutableStateFlow(
        PlaybackState(
            queue = batch3Tracks, currentIndex = 0, isPlaying = true,
            positionMs = 10_000, durationMs = 212_000,
        ),
    )
    override val state: StateFlow<PlaybackState> = _state
    val seeks = mutableListOf<Long>()
    var nextCount = 0
    private fun update(block: (PlaybackState) -> PlaybackState) {
        _state.value = block(_state.value)
    }
    override fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) =
        update { it.copy(queue = tracks, currentIndex = startIndex, isPlaying = true) }
    override fun playNext(track: Track) {}
    override fun addToQueue(track: Track) {}
    override fun removeFromQueue(index: Int) {}
    override fun moveInQueue(fromIndex: Int, toIndex: Int) {}
    override fun clearQueue() {}
    override fun play() = update { it.copy(isPlaying = true) }
    override fun pause() = update { it.copy(isPlaying = false) }
    override fun togglePlayPause() = update { it.copy(isPlaying = !it.isPlaying) }
    override fun next() {
        nextCount++
        update { it.copy(currentIndex = (it.currentIndex + 1).coerceAtMost(it.queue.lastIndex)) }
    }
    override fun previous() =
        update { it.copy(currentIndex = (it.currentIndex - 1).coerceAtLeast(0)) }
    override fun seekTo(positionMs: Long) {
        seeks += positionMs
        update { it.copy(positionMs = positionMs) }
    }
    override fun seekToIndex(index: Int) = update { it.copy(currentIndex = index) }
    override fun setShuffle(enabled: Boolean) = update { it.copy(shuffle = enabled) }
    override fun setSmartShuffle(enabled: Boolean) =
        update { it.copy(smartShuffle = enabled) }
    override fun setRepeat(mode: RepeatMode) = update { it.copy(repeat = mode) }
    override fun setSleepTimer(minutes: Int) {}
    override fun cycleAbRepeat() {}
    override fun stop() = update { it.copy(isPlaying = false) }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w800dp-h1200dp")
class Batch3GesturesTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `cover tap long press and tempo scroll dispatch`() {
        val actions = mutableListOf<GestureAction>()
        val tempoSteps = mutableListOf<Int>()
        val gestureMap = DEFAULT_GESTURE_ACTIONS +
            (GestureSlot.TAP to GestureAction.PLAY_PAUSE) +
            (GestureSlot.LONG_PRESS to GestureAction.TOGGLE_FAVORITE) +
            (GestureSlot.SCROLL_VERTICALLY to GestureAction.TEMPO)
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Box(
                    Modifier
                        .size(400.dp)
                        .background(MaterialTheme.colorScheme.surface)
                        .testTag("cover")
                        .coverGestures(
                            enabled = true,
                            actions = gestureMap,
                            onAction = { actions += it },
                            onVolumeSteps = {},
                            onTempoSteps = { tempoSteps += it },
                        ),
                )
            }
        }
        compose.waitForIdle()
        // Single tap waits out the double-tap window, then fires TAP.
        compose.onNodeWithTag("cover").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertEquals(listOf(GestureAction.PLAY_PAUSE), actions)
        // Long press fires its slot and does not also tap.
        compose.onNodeWithTag("cover").performTouchInput { longClick() }
        compose.waitForIdle()
        assertEquals(
            listOf(GestureAction.PLAY_PAUSE, GestureAction.TOGGLE_FAVORITE),
            actions,
        )
        // Vertical scroll on TEMPO steps up (faster), no swipe action.
        compose.onNodeWithTag("cover").performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertTrue(tempoSteps.isNotEmpty() && tempoSteps.all { it > 0 })
        assertEquals(2, actions.size)
    }

    @Test
    fun `mini player whole bar tap opens swipe and double tap do not`() {
        var opened = 0
        val actions = mutableListOf<GestureAction>()
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    MiniPlayer(
                        playback = PlaybackState(
                            queue = batch3Tracks, currentIndex = 0,
                            isPlaying = true, positionMs = 10_000,
                            durationMs = 212_000,
                        ),
                        onOpen = { opened++ },
                        onTogglePlayPause = {},
                        onPrevious = {},
                        onNext = {},
                        onSeek = {},
                        gesturesEnabled = true,
                        gestureActions = DEFAULT_GESTURE_ACTIONS,
                        onGestureAction = { actions += it },
                        onVolumeSteps = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        // Tap on the title opens (after the double-tap window).
        compose.onNodeWithText("Daramet").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertEquals(1, opened)
        // Swipe left on the bar = next track, does not open.
        compose.onNodeWithText("Daramet").performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertEquals(listOf(GestureAction.NEXT_TRACK), actions)
        assertEquals(1, opened)
        // Double tap on the physical right third of the bar seeks,
        // does not open. (Coordinates are bar-relative: the title node
        // itself sits in the left third.)
        val barCenterY = compose.onNodeWithText("Daramet")
            .fetchSemanticsNode().boundsInRoot.center.y
        compose.onRoot().performTouchInput {
            doubleClick(Offset(width * 0.75f, barCenterY))
        }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertEquals(GestureAction.SEEK_FORWARD, actions.last())
        assertEquals(1, opened)
        // Transport button press is its own: no open, no gesture action.
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertEquals(1, opened)
        assertEquals(2, actions.size)
    }

    @Test
    fun `transport hold repeats seek and release stops click still next`() {
        val controller = Batch3FakeController()
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    NowPlayingScreen(
                        controller = controller,
                        onToggleFavorite = {},
                        onOpenEqualizer = {},
                        seekStepSeconds = 10,
                    )
                }
            }
        }
        compose.waitForIdle()
        // Plain click = next track, no seek.
        compose.onNodeWithContentDescription("Next").performClick()
        compose.waitForIdle()
        assertEquals(1, controller.nextCount)
        assertTrue(controller.seeks.isEmpty())

        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Next").performTouchInput {
            down(center)
        }
        // Past the long-press timeout the repeat starts...
        compose.mainClock.advanceTimeBy(600)
        val afterHoldStart = controller.seeks.size
        assertTrue("hold should seek, seeks=${controller.seeks}", afterHoldStart >= 1)
        // ...and keeps stepping every 333ms while held.
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue(controller.seeks.size > afterHoldStart)
        assertTrue(
            controller.seeks.zipWithNext().all { (a, b) -> b > a },
        )
        // Release stops the repeat and does not fire a click.
        compose.onNodeWithContentDescription("Next").performTouchInput { up() }
        val atRelease = controller.seeks.size
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(atRelease, controller.seeks.size)
        assertEquals(1, controller.nextCount)
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun `eq long press menu toggles effects and applies preset`() {
        val controller = Batch3FakeController()
        var dsp by mutableStateOf(DspSettings())
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    NowPlayingScreen(
                        controller = controller,
                        onToggleFavorite = {},
                        onOpenEqualizer = {},
                        dspSettings = dsp,
                        onDspSettingsChange = { dsp = it },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Equalizer")
            .performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("Limiter").assertExists().performClick()
        compose.waitForIdle()
        assertTrue(dsp.limiterEnabled)
        compose.onNodeWithText("Rock").performClick()
        compose.waitForIdle()
        assertEquals(EqualizerPreset.ROCK, dsp.equalizer.preset)
        assertTrue(dsp.equalizer.enabled)
    }

    @Test
    fun `gesture feedback overlay shows label and value`() {
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Box(Modifier.fillMaxSize()) {
                    GestureFeedbackOverlay(
                        feedback = GestureFeedback(
                            action = GestureAction.TEMPO,
                            valueText = "1.25×",
                            direction = 1,
                        ),
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("gesture_feedback").assertExists()
        compose.onNodeWithText("Tempo").assertExists()
        compose.onNodeWithText("1.25×").assertExists()
    }

    @Test
    fun `pull to refresh fires on downward pull`() {
        var refreshes = 0
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                NavoraPullToRefresh(
                    isRefreshing = false,
                    onRefresh = { refreshes++ },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(Modifier.fillMaxSize().testTag("list")) {
                        items((1..30).toList()) { index ->
                            Text(
                                text = "Row $index",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("list").performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertTrue("pull should refresh, got $refreshes", refreshes >= 1)
    }
}
