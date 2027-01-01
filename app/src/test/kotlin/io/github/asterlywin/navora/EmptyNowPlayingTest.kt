package io.github.asterlywin.navora

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.feature.nowplaying.NowPlayingScreen
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.RepeatMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private class EmptyFakeController(initial: PlaybackState) : PlaybackController {
    private val _state = MutableStateFlow(initial)
    override val state: StateFlow<PlaybackState> = _state
    override fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) = Unit
    override fun playNext(track: Track) = Unit
    override fun addToQueue(track: Track) = Unit
    override fun removeFromQueue(index: Int) = Unit
    override fun moveInQueue(fromIndex: Int, toIndex: Int) = Unit
    override fun clearQueue() = Unit
    override fun play() = Unit
    override fun pause() = Unit
    override fun togglePlayPause() = Unit
    override fun next() = Unit
    override fun previous() = Unit
    override fun seekTo(positionMs: Long) = Unit
    override fun seekToIndex(index: Int) = Unit
    override fun setShuffle(enabled: Boolean) = Unit
    override fun setSmartShuffle(enabled: Boolean) = Unit
    override fun setRepeat(mode: RepeatMode) = Unit
    override fun setSleepTimer(minutes: Int) = Unit
    override fun cycleAbRepeat() = Unit
    override fun stop() = Unit
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w420dp-h900dp")
class EmptyNowPlayingTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `restore pending shows loading not empty actions`() {
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    NowPlayingScreen(
                        controller = EmptyFakeController(
                            PlaybackState(restorePending = true),
                        ),
                        onToggleFavorite = {},
                        onOpenEqualizer = {},
                        onOpenLibrary = {},
                    )
                }
            }
        }
        compose.onNodeWithText("Preparing playback…").assertIsDisplayed()
        compose.onNodeWithText("Nothing is playing").assertDoesNotExist()
        compose.onNodeWithText("Go to library").assertDoesNotExist()
    }

    @Test
    fun `settled empty shows actions and they navigate`() {
        val actions = mutableListOf<String>()
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    NowPlayingScreen(
                        controller = EmptyFakeController(
                            PlaybackState(restorePending = false),
                        ),
                        onToggleFavorite = {},
                        onOpenEqualizer = {},
                        onOpenLibrary = { actions += "library" },
                        onOpenFavorites = { actions += "favorites" },
                        onShuffleAll = { actions += "shuffle" },
                    )
                }
            }
        }
        compose.onNodeWithText("Nothing is playing").assertIsDisplayed()
        compose.onNodeWithText("Go to library").assertIsDisplayed().performClick()
        compose.onNodeWithText("Favorites").assertIsDisplayed().performClick()
        compose.onNodeWithText("Shuffle all").assertIsDisplayed().performClick()
        assertEquals(listOf("library", "favorites", "shuffle"), actions)
    }
}
