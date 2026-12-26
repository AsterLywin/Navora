package io.github.asterlywin.navora

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.LayoutSkin
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.settingsschema.spec
import io.github.asterlywin.navora.core.ui.TrackRow
import io.github.asterlywin.navora.feature.nowplaying.NowPlayingScreen
import io.github.asterlywin.navora.feature.settings.SettingsScreen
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

private val skinTracks = listOf(
    Track(
        id = 1, title = "Daramet", artist = "Themoons", album = "Single",
        durationMs = 212_000, uri = "content://media/1",
        isFavorite = true, playCount = 7, totalListenedMs = 900_000,
    ),
    Track(
        id = 2, title = "Second Song", artist = "Artist Two",
        album = "Album Two", durationMs = 180_000,
        uri = "content://media/2",
    ),
    Track(
        id = 3, title = "Third Song", artist = "Artist Three",
        album = "Album Three", durationMs = 240_000,
        uri = "content://media/3",
    ),
)

private class SkinFakeController : PlaybackController {
    private val _state = MutableStateFlow(
        PlaybackState(
            queue = skinTracks, currentIndex = 0, isPlaying = true,
            positionMs = 65_000, durationMs = 212_000,
        ),
    )
    override val state: StateFlow<PlaybackState> = _state
    override fun playQueue(
        tracks: List<Track>, startIndex: Int, startPositionMs: Long,
    ) {}
    override fun playNext(track: Track) {}
    override fun addToQueue(track: Track) {}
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
    override fun cycleAbRepeat() {}
    override fun stop() {}
}

/**
 * Layout skins on real surfaces: each preset renders the actual player,
 * library rows and mini-player at its spec dimensions (CLASSIC = the
 * shipped layout), and the settings preview cards apply a preset.
 * JVM render, not a phone screenshot.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1600dp-h1250dp")
class LayoutSkinTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `each preset renders player rows and mini at spec size`() {
        val controller = SkinFakeController()
        val playback = controller.state.value
        compose.setContent {
            Row(Modifier.fillMaxSize()) {
                LayoutSkin.entries.forEach { skin ->
                    Box(Modifier.width(400.dp)) {
                        NavoraTheme(
                            ThemeMode.DARK, AccentColor.SILVER,
                            layoutSkin = skin,
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.background,
                            ) {
                                Column {
                                    Text(skin.name)
                                    Box(
                                        Modifier.fillMaxWidth()
                                            .height(760.dp)
                                            .testTag("player-${skin.name}"),
                                    ) {
                                        NowPlayingScreen(
                                            controller = controller,
                                            onToggleFavorite = {},
                                            onOpenEqualizer = {},
                                            onOpenDrawer = {},
                                            onClosePlayer = {},
                                        )
                                    }
                                    Column(
                                        Modifier.testTag("rows-${skin.name}"),
                                    ) {
                                        skinTracks.forEachIndexed { i, t ->
                                            TrackRow(
                                                track = t,
                                                isCurrent = i == 0,
                                                onClick = {},
                                                onOverflow = {},
                                            )
                                        }
                                    }
                                    Box(
                                        Modifier.testTag("mini-${skin.name}"),
                                    ) {
                                        MiniPlayer(
                                            playback = playback,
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
                    }
                }
            }
        }
        compose.waitForIdle()
        for (skin in LayoutSkin.entries) {
            val spec = skin.spec
            val rows = compose.onNodeWithTag("rows-${skin.name}")
                .getBoundsInRoot()
            assertEquals(
                "$skin rows height",
                // Row height + the 0.7dp divider under each row.
                (spec.libraryRowHeightDp + 0.7f) * skinTracks.size,
                (rows.bottom - rows.top).value,
                1.5f,
            )
            val mini = compose.onNodeWithTag("mini-${skin.name}")
                .getBoundsInRoot()
            assertEquals(
                "$skin mini height",
                spec.miniSeekHeightDp + spec.miniHeightDp,
                (mini.bottom - mini.top).value,
                1.5f,
            )
        }
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val file = previewFile("navora-layout-skins-preview.png")
        FileOutputStream(file).use {
            image.compress(
                android.graphics.Bitmap.CompressFormat.PNG, 100, it,
            )
        }
        assertTrue(file.length() > 0)
    }

    @Test
    fun `settings preview cards apply a layout skin`() {
        var settings by mutableStateOf(NavoraSettings())
        compose.setContent {
            NavoraTheme(
                ThemeMode.DARK, AccentColor.SILVER,
                layoutSkin = settings.layoutSkin,
            ) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    SettingsScreen(
                        settings = settings,
                        onSettingsChange = { settings = it },
                        folders = emptyList(),
                        onRescan = {},
                        versionName = "0.5.0",
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Interface").performScrollTo()
            .performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Layout skin").performScrollTo()
        compose.onNodeWithText("Immersive").performScrollTo()
            .performClick()
        compose.waitForIdle()
        assertEquals(LayoutSkin.IMMERSIVE, settings.layoutSkin)
    }
}
