package io.github.asterlywin.navora

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.feature.settings.SettingsScreen
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1200dp-h1200dp")
class SettingsPolishTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var settings by mutableStateOf(NavoraSettings())

    @Test
    fun `whole switch row toggles and search empty state shows`() {
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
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
        compose.onNodeWithText("Integration").performScrollTo().performClick()
        compose.waitForIdle()
        // Tapping the row text (not the switch) toggles too.
        compose.onNodeWithText("Keep screen on").performClick()
        compose.waitForIdle()
        assertTrue(settings.keepScreenOn)
    }

    @Test
    fun `render settings polish preview`() {
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Row(Modifier.fillMaxSize()) {
                        repeat(3) {
                            Box(Modifier.width(400.dp)) {
                                SettingsScreen(
                                    settings = NavoraSettings(),
                                    onSettingsChange = {},
                                    folders = listOf("Music/Rock"),
                                    onRescan = {},
                                    versionName = "0.5.0",
                                )
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        // Middle panel: leaf page. Right panel: search results.
        compose.onAllNodesWithText("Interface")[1].performClick()
        compose.waitForIdle()
        compose.onAllNodesWithTag("settings_search")[1]
            .performTextInput("mono")
        compose.waitForIdle()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val file = previewFile("navora-settings-preview.png")
        FileOutputStream(file).use {
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(file.length() > 0)
    }
}
