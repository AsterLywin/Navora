package io.github.asterlywin.navora.feature.settings

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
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
 * Feature-local settings coverage: section navigation with a real
 * toggle round-trip, back popping one level, and search landing on
 * the leaf's page without toggling anything.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w800dp-h1200dp")
class SettingsScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var settings by mutableStateOf(NavoraSettings())

    private fun setScreen() {
        compose.setContent {
            MaterialTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    SettingsScreen(
                        settings = settings,
                        onSettingsChange = { settings = it },
                        folders = listOf("Music/Rock", "Music/Pop"),
                        onRescan = {},
                        versionName = "0.7.0",
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `drill into sections toggle persists and back pops page`() {
        setScreen()
        compose.onNodeWithText("Interface").assertExists()
        compose.onNodeWithText("Sound").assertExists()
        compose.onNodeWithText("Backup").performScrollTo().assertExists()

        compose.onNodeWithText("Integration").performScrollTo()
            .performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Keep screen on").assertExists()
        compose.onNodeWithTag("settings_switch_keep_screen_on")
            .performClick()
        compose.waitForIdle()
        assertTrue(settings.keepScreenOn)

        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Interface").assertExists()

        // Sound drills one level deeper; back pops only that level.
        compose.onNodeWithText("Sound").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Output").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Mix to mono").assertExists()
        compose.onNodeWithTag("settings_switch_mono").performClick()
        compose.waitForIdle()
        assertTrue(settings.mono)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Equalizer").assertExists()
    }

    @Test
    fun `search finds leaf across tree and navigates to its page`() {
        setScreen()
        compose.onNodeWithTag("settings_search").performTextInput("mono")
        compose.waitForIdle()
        compose.onNodeWithText("Mix to mono").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("settings_switch_mono").assertExists()
        // Search navigation must not have toggled anything.
        assertEquals(false, settings.mono)
    }

    @Test
    fun `about page shows version`() {
        setScreen()
        compose.onNode(hasScrollAction())
            .performScrollToNode(hasText("About"))
        compose.waitForIdle()
        compose.onNodeWithText("About").performClick()
        compose.waitForIdle()
        assertTrue(
            compose.onAllNodesWithText("Navora 0.7.0")
                .fetchSemanticsNodes().isNotEmpty(),
        )
    }
}
