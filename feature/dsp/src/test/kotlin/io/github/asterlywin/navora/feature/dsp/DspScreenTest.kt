package io.github.asterlywin.navora.feature.dsp

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import io.github.asterlywin.navora.core.dspmath.EqualizerPreset
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Feature-local DSP coverage: the screen composes, a preset chip
 * applies its gains and enables the equalizer, and the ReplayGain
 * mode chips write back through settings.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w800dp-h1200dp")
class DspScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var settings by mutableStateOf(NavoraSettings())

    private fun setScreen() {
        compose.setContent {
            MaterialTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    DspScreen(
                        settings = settings,
                        onSettingsChange = { settings = it },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `screen composes with equalizer section and presets`() {
        setScreen()
        compose.onNodeWithText("Sound").assertExists()
        compose.onNodeWithText("Equalizer").assertExists()
        compose.onNodeWithText("Flat").assertExists()
        compose.onNodeWithText("Bass boost").assertExists()
    }

    @Test
    fun `preset chip applies gains and enables equalizer`() {
        setScreen()
        compose.onNodeWithText("Bass boost").performClick()
        compose.waitForIdle()
        assertEquals(EqualizerPreset.BASS, settings.equalizer.preset)
        assertTrue(settings.equalizer.enabled)
        assertEquals(
            EqualizerPreset.BASS.gainsDb,
            settings.equalizer.gainsDb,
        )

        compose.onNodeWithText("Flat").performClick()
        compose.waitForIdle()
        assertEquals(EqualizerPreset.FLAT, settings.equalizer.preset)
        assertTrue(settings.equalizer.gainsDb.all { it == 0f })
    }

    @Test
    fun `replaygain mode chip writes back through settings`() {
        setScreen()
        // Sections below the fold are not composed until scrolled to.
        compose.onAllNodes(hasScrollAction())[0]
            .performScrollToNode(hasText("ReplayGain"))
        compose.waitForIdle()
        compose.onNodeWithText("ReplayGain").assertExists()
        compose.onNodeWithText("Track").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(ReplayGainMode.TRACK, settings.replayGainMode)
    }
}
