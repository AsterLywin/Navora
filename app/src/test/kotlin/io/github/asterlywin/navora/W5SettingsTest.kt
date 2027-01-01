package io.github.asterlywin.navora

import android.graphics.Bitmap
import android.graphics.Canvas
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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.BackupCodec
import io.github.asterlywin.navora.core.settingsschema.BackupResult
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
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
class W5SettingsTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var settings by mutableStateOf(NavoraSettings())

    private fun setScreen() {
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    SettingsScreen(
                        settings = settings,
                        onSettingsChange = { settings = it },
                        folders = listOf("Music/Rock", "Music/Pop"),
                        onRescan = {},
                        versionName = "0.3.0",
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `drill into sections toggle persists and back pops page`() {
        setScreen()
        // Root lists the reference player sections.
        compose.onNodeWithText("Interface").assertExists()
        compose.onNodeWithText("Sound").assertExists()
        compose.onNodeWithText("Backup").performScrollTo().assertExists()

        // Integration -> keep screen on toggle actually flips the setting.
        compose.onNodeWithText("Integration").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Keep screen on").assertExists()
        compose.onNodeWithTag("settings_switch_keep_screen_on").performClick()
        compose.waitForIdle()
        assertTrue(settings.keepScreenOn)

        // Header back returns to the root list, not out of settings.
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Interface").assertExists()

        // Sound drills one level deeper (sub-pages), back pops one level.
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
    fun `battery card shows real status MIUI guide and opens settings`() {
        var batteryOpens = 0
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    SettingsScreen(
                        settings = settings,
                        onSettingsChange = { settings = it },
                        folders = listOf("Music/Rock"),
                        onRescan = {},
                        versionName = "0.3.0",
                        onOpenBatterySettings = { batteryOpens++ },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Integration").performScrollTo().performClick()
        compose.waitForIdle()
        // Real exemption status (either state), general + MIUI guidance.
        compose.onNodeWithTag("settings_battery_status")
            .performScrollTo().assertExists()
        compose.onNodeWithText(
            "On Xiaomi phones (MIUI and HyperOS), also check this path: " +
                "Settings → Apps → Manage apps → Navora; turn on " +
                "“Autostart”, and under “Battery saver” choose " +
                "“No restrictions”.",
        ).performScrollTo().assertExists()
        compose.onNodeWithTag("settings_battery_open")
            .performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(1, batteryOpens)
    }

    @Test
    fun `search finds leaf across tree and navigates to its page`() {
        setScreen()
        compose.onNodeWithTag("settings_search").performTextInput("mono")
        compose.waitForIdle()
        // Result carries its breadcrumb; tapping opens Sound > Output.
        compose.onNodeWithText("Mix to mono").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("settings_switch_mono").assertExists()
        // Search navigation must not have toggled anything.
        assertEquals(false, settings.mono)
    }

    @Test
    fun `new settings survive backup round trip`() {
        val original = NavoraSettings(
            keepScreenOn = true,
            hideStatusBar = true,
            nightScheduleEnabled = true,
            nightStartHour = 23,
            nightEndHour = 6,
            scanOnMediaChange = false,
            skipShortTracksSeconds = 30,
            showHiddenFolders = true,
            playlistShowNumbers = true,
            askPlaylistName = false,
            autoBookmarkThresholdSeconds = 600,
            jumpBackAfterLongPause = true,
            pauseOnMute = true,
            playOnUnmute = true,
            headsetTriplePressPrev = false,
            autoCloseIdleMinutes = 45,
            importPlayImmediately = false,
            showLibraryInAuto = false,
            showFavoritesInAuto = false,
            showFoldersInAuto = false,
        )
        val encoded = BackupCodec.encodeSettings(original)
        val decoded = BackupCodec.decodeSettings(encoded)
        assertTrue(decoded is BackupResult.Ok)
        assertEquals(original, (decoded as BackupResult.Ok).value)
        // Full backup carries the same settings map.
        val backup = io.github.asterlywin.navora.core.model.NavoraBackup(
            createdAtMs = 1L,
            settings = original.toMap(),
            playlists = emptyList(),
            trackData = emptyList(),
            bookmarks = emptyList(),
        )
        val restored = BackupCodec.decodeBackup(BackupCodec.encodeBackup(backup))
        assertTrue(restored is BackupResult.Ok)
        assertEquals(
            original,
            NavoraSettings.fromMap((restored as BackupResult.Ok).value.settings),
        )
    }

    @Test
    fun `render w5 preview`() {
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.width(400.dp)) {
                            SettingsScreen(
                                settings = NavoraSettings(),
                                onSettingsChange = {},
                                folders = listOf("Music/Rock"),
                                onRescan = {},
                                versionName = "0.3.0",
                            )
                        }
                        Box(Modifier.width(400.dp)) {
                            SettingsScreen(
                                settings = NavoraSettings(keepScreenOn = true),
                                onSettingsChange = {},
                                folders = listOf("Music/Rock"),
                                onRescan = {},
                                versionName = "0.3.0",
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        // Right panel: drill into Integration for the deep-section shot.
        compose.onAllNodesWithText("Integration")[1]
            .performScrollTo().performClick()
        compose.waitForIdle()
        val top = compose.onRoot().captureToImage().asAndroidBitmap()

        // Search shot: back to root on the left panel is complex with two
        // panels; instead capture root+deep side by side as-is, cropped.
        val cropH = (top.height * 0.62f).toInt()
        val out = Bitmap.createBitmap(top, 0, 0, top.width, cropH)
        val file = previewFile("navora-w5-preview.png")
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
        // Silence unused warning for Canvas import parity with W4 style.
        Canvas(out)
    }
}
