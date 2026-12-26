package io.github.asterlywin.navora

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.dspmath.EqualizerPreset
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.DEFAULT_GESTURE_ACTIONS
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.ui.coverGestures
import io.github.asterlywin.navora.feature.dsp.DspScreen
import io.github.asterlywin.navora.feature.settings.SettingsScreen
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w800dp-h1200dp")
class W6GesturesEqTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val actions = mutableListOf<GestureAction>()
    private val volumeSteps = mutableListOf<Int>()

    private fun setCover(enabled: Boolean) {
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Box(
                    Modifier
                        .size(400.dp)
                        .background(MaterialTheme.colorScheme.surface)
                        .testTag("cover")
                        .coverGestures(
                            enabled = enabled,
                            actions = DEFAULT_GESTURE_ACTIONS,
                            onAction = { actions += it },
                            onVolumeSteps = { volumeSteps += it },
                        ),
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `cover swipe double tap and scroll dispatch assigned actions`() {
        setCover(enabled = true)
        // Swipe right-to-left = next, left-to-right = previous (physical).
        compose.onNodeWithTag("cover").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        compose.onNodeWithTag("cover").performTouchInput { swipeRight() }
        compose.waitForIdle()
        assertEquals(
            listOf(GestureAction.NEXT_TRACK, GestureAction.PREVIOUS_TRACK),
            actions,
        )
        // Double tap on the physical right third = seek forward.
        compose.onNodeWithTag("cover").performTouchInput {
            doubleClick(Offset(width * 0.9f, height / 2f))
        }
        compose.waitForIdle()
        assertEquals(GestureAction.SEEK_FORWARD, actions.last())
        // Vertical scroll = volume steps, not a swipe action.
        val before = actions.size
        compose.onNodeWithTag("cover").performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertEquals(before, actions.size)
        assertTrue(volumeSteps.isNotEmpty() && volumeSteps.all { it > 0 })
    }

    @Test
    fun `disabled gestures are a no-op`() {
        setCover(enabled = false)
        compose.onNodeWithTag("cover").performTouchInput { swipeLeft() }
        compose.onNodeWithTag("cover").performTouchInput {
            doubleClick(Offset(width * 0.9f, height / 2f))
        }
        compose.waitForIdle()
        assertTrue(actions.isEmpty())
        assertTrue(volumeSteps.isEmpty())
    }

    @Test
    fun `eq curve drag updates band gain and marks preset custom`() {
        var settings by mutableStateOf(NavoraSettings())
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    DspScreen(
                        settings = settings,
                        onSettingsChange = { settings = it },
                    )
                }
            }
        }
        compose.waitForIdle()
        // Drag near the top at the first band: gain goes strongly positive.
        compose.onNodeWithTag("eq_curve").performScrollTo()
        compose.onNodeWithTag("eq_curve").performTouchInput {
            down(Offset(2f, height * 0.05f))
            moveTo(Offset(2f, height * 0.02f))
            up()
        }
        compose.waitForIdle()
        assertTrue(settings.equalizer.gainsDb[0] > 10f)
        assertEquals(EqualizerPreset.CUSTOM, settings.equalizer.preset)
        assertTrue(settings.equalizer.enabled)
    }

    @Test
    fun `gesture settings leaves exist in control section`() {
        var settings by mutableStateOf(NavoraSettings())
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    SettingsScreen(
                        settings = settings,
                        onSettingsChange = { settings = it },
                        folders = emptyList(),
                        onRescan = {},
                        versionName = "0.3.0",
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Controls").performScrollTo().performClick()
        compose.waitForIdle()
        // Settings pages are LazyColumns: scroll the list to each leaf
        // (off-screen leaves are not composed, so performScrollTo on the
        // leaf itself cannot find them).
        listOf("Allow gestures", "Swipe right-to-left", "Shake for next track")
            .forEach { label ->
                compose.onNode(
                    androidx.compose.ui.test.hasScrollAction(),
                ).performScrollToNode(
                    androidx.compose.ui.test.hasText(label),
                )
                compose.waitForIdle()
                compose.onNodeWithText(label).assertExists()
            }
    }

    @Test
    fun `render w6 preview`() {
        var settings by mutableStateOf(
            NavoraSettings(
                equalizer = NavoraSettings().equalizer
                    .withPreset(EqualizerPreset.ROCK).copy(enabled = true),
            ),
        )
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.width(400.dp)) {
                            DspScreen(
                                settings = settings,
                                onSettingsChange = { settings = it },
                            )
                        }
                        Box(Modifier.width(400.dp)) {
                            SettingsScreen(
                                settings = settings,
                                onSettingsChange = { settings = it },
                                folders = emptyList(),
                                onRescan = {},
                                versionName = "0.3.0",
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Controls").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Allow gestures").performScrollTo()
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val file = previewFile("navora-w6-preview.png")
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }
}
