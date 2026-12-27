package io.github.asterlywin.navora

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.asterlywin.navora.core.lyrics.LrcParser
import io.github.asterlywin.navora.feature.nowplaying.SyncEditorDialog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w420dp-h900dp")
class LyricsSyncEditorTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `sync dialog tap stamps with fake clock and saves`() {
        var clock = 12_340L
        var saved: String? = null
        compose.setContent {
            SyncEditorDialog(
                initial = LrcParser.parse("line one\nline two"),
                positionMs = { clock },
                onSeek = {},
                onDismiss = {},
                onSave = { saved = it },
            )
        }
        compose.onNodeWithText("line one").assertIsDisplayed()
            .performClick()
        compose.onNodeWithText("00:12.34").assertIsDisplayed()
        clock = 20_000L
        compose.onNodeWithText("line two").performClick()
        compose.onNodeWithText("Save").performClick()
        assertEquals("[00:12.34]line one\n[00:20.00]line two", saved)
    }
}
