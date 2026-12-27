package io.github.asterlywin.navora

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.media.TagEditor
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.feature.files.FileInfoDialog
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Minimal ID3v2.4 MP3 (same construction as AudioTagsTest). */
private fun sampleMp3Bytes(): ByteArray {
    fun synchsafe(out: ByteArrayOutputStream, value: Int) {
        out.write((value shr 21) and 0x7F)
        out.write((value shr 14) and 0x7F)
        out.write((value shr 7) and 0x7F)
        out.write(value and 0x7F)
    }
    fun frame(id: String, value: String): ByteArray {
        val payload = byteArrayOf(3) + value.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        out.write(id.toByteArray(Charsets.US_ASCII))
        synchsafe(out, payload.size)
        out.write(0); out.write(0)
        out.write(payload)
        return out.toByteArray()
    }
    val frames = frame("TIT2", "Daramet") + frame("TPE1", "Themoons") +
        frame("TALB", "Single") + frame("TCON", "Pop") +
        frame("TDRC", "2024") + frame("TRCK", "3")
    val tag = ByteArrayOutputStream()
    tag.write("ID3".toByteArray(Charsets.US_ASCII))
    tag.write(4); tag.write(0); tag.write(0)
    synchsafe(tag, frames.size)
    tag.write(frames)
    val audio = ByteArray(2048) { (it * 37 % 251).toByte() }
    // MP3 frame sync so the codec recognises the format.
    audio[0] = 0xFF.toByte(); audio[1] = 0xFB.toByte()
    return tag.toByteArray() + audio
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class TrackInfoPageTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun infoTrack(file: File) = Track(
        id = 7, title = "Daramet", artist = "Themoons", album = "Single",
        albumArtist = "", genre = "Pop", year = 2024, trackNumber = 3,
        durationMs = 200_515, uri = file.toURI().toString(),
        folderPath = "Music/Themoons", sizeBytes = 6_400_000,
        mimeType = "audio/mpeg", playCount = 0, lastPlayedAtMs = 0,
        fileName = "Daramet.mp3",
    )

    @Test
    fun `info page shows facts icon rows empty value and path`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "Daramet.mp3")
        file.writeBytes(sampleMp3Bytes())
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    FileInfoDialog(
                        track = infoTrack(file),
                        tagEditor = TagEditor(
                            context.contentResolver, context.cacheDir,
                        ),
                        onDismiss = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Track information").assertExists()
        compose.onNodeWithText("Daramet.mp3").assertExists()
        // Facts beside the cover.
        // No millis (Aster screenshot bug): 200515ms -> 3:20.
        compose.onNodeWithText("3:20").assertExists()
        compose.onNodeWithText("MP3").assertExists()
        compose.onNodeWithText("0 plays").assertExists()
        compose.onNodeWithText("Never played").assertExists()
        // Icon rows (values; album-artist is empty).
        compose.onNodeWithText("Daramet").assertExists()
        compose.onNodeWithText("Themoons").assertExists()
        compose.onNodeWithText("Single").assertExists()
        compose.onNodeWithText("(empty)").assertExists()
        compose.onNodeWithText("Pop").assertExists()
        compose.onNodeWithText("2024").assertExists()
        // File path pinned at the bottom.
        compose.onNodeWithText("Music/Themoons/Daramet.mp3").assertExists()
        // Edit pencil is present.
        compose.onNodeWithContentDescription("Edit tags").assertExists()
    }

    @Test
    fun `edit pencil opens labeled fields and save writes tags`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "DarametEdit.mp3")
        file.writeBytes(sampleMp3Bytes())
        var editedTitle: String? = null
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    FileInfoDialog(
                        track = infoTrack(file),
                        tagEditor = TagEditor(
                            context.contentResolver, context.cacheDir,
                        ),
                        onDismiss = {},
                        onEdited = { tags, _ -> editedTitle = tags.title },
                    )
                }
            }
        }
        compose.waitForIdle()
        // Tags load async on IO; wait for the pencil to enable by
        // polling the semantics tree through waitUntil.
        // Pencil enables only once tags loaded and are editable.
        compose.waitUntil(timeoutMillis = 15_000) {
            runCatching {
                compose.onNodeWithContentDescription("Edit tags")
                    .assertIsEnabled()
            }.isSuccess
        }
        compose.onNodeWithContentDescription("Edit tags").performClick()
        compose.waitForIdle()
        // Outlined labeled fields + save icon.
        compose.onNodeWithText("Title:").assertExists()
        compose.onNodeWithContentDescription("Save").assertExists()
        compose.onNodeWithText("Daramet")
            .performTextReplacement("Daramet (Remix)")
        compose.onNodeWithContentDescription("Save").performClick()
        compose.waitUntil(timeoutMillis = 10_000) { editedTitle != null }
        assertTrue(
            "editedTitle=$editedTitle",
            editedTitle == "Daramet (Remix)",
        )
        assertTrue(
            file.readBytes().toString(Charsets.ISO_8859_1)
                .contains("Daramet (Remix)"),
        )
    }
}
