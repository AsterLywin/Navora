package io.github.asterlywin.navora

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class WidgetConfigTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `per-widget colors alpha empty-cover and auto-color persist`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val transparentSecondary = WidgetColorLogic.transparent(0xFFC7CDD6.toInt())
        WidgetPrefs.save(
            context, 41, WidgetPrefs.STYLE_LARGE, artwork = true,
            opacityPercent = 75, showQueueInfo = false,
            backgroundColor = 0x80050607.toInt(),
            textColor = 0xFFF2F3F5.toInt(),
            accentColor = transparentSecondary,
            emptyCover = true, autoColor = true,
        )
        assertEquals(0x80050607.toInt(), WidgetPrefs.backgroundColor(context, 41))
        assertEquals(0xFFF2F3F5.toInt(), WidgetPrefs.textColor(context, 41))
        assertEquals(transparentSecondary, WidgetPrefs.accentColor(context, 41))
        assertTrue(WidgetPrefs.emptyCover(context, 41))
        assertTrue(WidgetPrefs.autoColor(context, 41))
        // Another widget is unaffected.
        assertEquals(0, WidgetPrefs.backgroundColor(context, 42))
        assertTrue(!WidgetPrefs.emptyCover(context, 42))
        // Reset/remove clear the new keys too.
        WidgetPrefs.reset(context, 41)
        assertEquals(0, WidgetPrefs.accentColor(context, 41))
        assertTrue(!WidgetPrefs.emptyCover(context, 41))
        assertTrue(!WidgetPrefs.autoColor(context, 41))
    }

    @Test
    fun `color logic transparent sentinel resolve and palette extraction`() {
        val transparent = WidgetColorLogic.transparent(0xFFC7CDD6.toInt())
        assertTrue(transparent != 0)
        assertTrue(WidgetColorLogic.isTransparent(transparent))
        assertEquals(0, WidgetColorLogic.alphaOf(transparent))

        // Manual 0 = default slot; auto palette wins when present.
        val manual = WidgetColorLogic.resolve(0, 0xFFF2F3F5.toInt(), 0, null)
        assertNull(manual.background)
        assertEquals(0xFFF2F3F5.toInt(), manual.main)
        assertNull(manual.secondary)
        val auto = WidgetColorLogic.Colors(1, 2, 3)
        assertEquals(
            WidgetColorLogic.Effective(1, 2, 3),
            WidgetColorLogic.resolve(9, 9, 9, auto),
        )
        // Preview fills identity defaults and applies opacity.
        val preview = WidgetColorLogic.previewColors(0, 0, 0, 50, null)
        assertEquals(127, WidgetColorLogic.alphaOf(preview.background))
        assertEquals(WidgetColorLogic.DEFAULT_MAIN, preview.main)
        assertEquals(WidgetColorLogic.DEFAULT_SECONDARY, preview.secondary)

        // Red cover -> dark red-tinted background, porcelain main,
        // warm secondary. Gray cover -> silver secondary. Empty -> null.
        val red = WidgetColorLogic.fromPixels(
            IntArray(256) { 0xFFC62828.toInt() },
        )
        assertNotNull(red)
        assertEquals(WidgetColorLogic.DEFAULT_MAIN, red!!.main)
        assertTrue(
            "secondary ${red.secondary.toString(16)} should be warm",
            ((red.secondary shr 16) and 0xFF) > (red.secondary and 0xFF),
        )
        val gray = WidgetColorLogic.fromPixels(
            IntArray(256) { 0xFF808080.toInt() },
        )
        assertEquals(0xFFC7CDD6.toInt(), gray!!.secondary)
        assertNull(WidgetColorLogic.fromPixels(IntArray(16) { 0 }))
        assertNull(WidgetColorLogic.fromPixels(IntArray(0)))
    }

    private fun redCover(): Bitmap {
        val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(140, 20, 30))
        val paint = Paint().apply { color = Color.rgb(240, 200, 90) }
        canvas.drawCircle(48f, 48f, 26f, paint)
        return bitmap
    }

    @Test
    fun `config screen preview banner pickers checkboxes and buttons`() {
        var draft by mutableStateOf(WidgetConfigDraft())
        var reset = false
        var confirmed = false
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    WidgetConfigScreen(
                        draft = draft,
                        onDraftChange = { draft = it },
                        title = "Daramet",
                        artist = "Themoons",
                        album = "Single",
                        playing = true,
                        favorite = true,
                        coverBitmap = redCover(),
                        onReset = { reset = true },
                        onConfirm = { confirmed = true },
                    )
                }
            }
        }
        compose.waitForIdle()
        // Live preview + resize banner + three color slots.
        compose.onNodeWithText("Daramet").assertExists()
        // Preview matches the real standard widget: artist line only,
        // no joined artist-album, no gear/favorite/progress.
        compose.onNodeWithText("Themoons").assertExists()
        compose.onNodeWithText(
            "After placing the widget on your home screen, you can " +
                "resize it. Just long-press the widget to activate " +
                "resize mode.",
        ).assertExists()
        compose.onNodeWithText("Background color").assertExists()
        compose.onNodeWithText("Main color").assertExists()
        compose.onNodeWithText("Secondary color").assertExists()
        // Checkboxes apply to the draft (preview repaints from it).
        compose.onNodeWithText("Always leave the album cover space empty")
            .performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(draft.emptyCover)
        compose.onNodeWithText("Auto-adjust colors from the album cover")
            .performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(draft.autoColor)
        // Styles stay reachable below.
        compose.onNodeWithText("Queue list").performScrollTo().assertExists()
        compose.onNodeWithText("Reset").performClick()
        compose.onNodeWithText("Confirm").performClick()
        assertTrue(reset && confirmed)
    }

    @Test
    fun `render widget config preview`() {
        var draft by mutableStateOf(
            WidgetConfigDraft(autoColor = true),
        )
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.width(411.dp)) {
                            WidgetConfigScreen(
                                draft = draft,
                                onDraftChange = { draft = it },
                                title = "Daramet",
                                artist = "Themoons",
                                album = "Single",
                                playing = true,
                                favorite = true,
                                coverBitmap = redCover(),
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val out = previewFile("navora-widget-config-preview.png")
        out.parentFile?.mkdirs()
        FileOutputStream(out).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(out.length() > 0)
    }
}
