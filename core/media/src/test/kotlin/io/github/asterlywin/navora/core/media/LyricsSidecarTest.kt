package io.github.asterlywin.navora.core.media

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import android.net.Uri
import io.github.asterlywin.navora.core.model.Track
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LyricsSidecarTest {

    private fun track(uri: String, lyricsUri: String? = null, sourceRoot: String = "") =
        Track(
            id = 1L,
            title = "Song Title",
            artist = "Artist",
            album = "Album",
            uri = uri,
            sourceRoot = sourceRoot,
            lyricsUri = lyricsUri,
        )

    @Test
    fun `sidecar name replaces extension and falls back to title`() {
        assertEquals("song.lrc", LyricsSidecarWriter.sidecarName("song.mp3", "T"))
        assertEquals(
            "my.song.lrc",
            LyricsSidecarWriter.sidecarName("Music/my.song.flac", "T"),
        )
        // MediaStore display names can be a bare numeric id: use the title.
        assertEquals("Song Title.lrc", LyricsSidecarWriter.sidecarName("12345", "Song Title"))
        assertEquals("Song Title.lrc", LyricsSidecarWriter.sidecarName(null, "Song Title"))
        assertEquals("a_b.lrc", LyricsSidecarWriter.sidecarName(null, "a/b"))
    }

    @Test
    fun `parent document id of saf documents`() {
        assertEquals(
            "primary:Music",
            LyricsSidecarWriter.parentDocumentId("primary:Music/song.mp3"),
        )
        assertEquals(
            "primary:Music/Rock",
            LyricsSidecarWriter.parentDocumentId("primary:Music/Rock/song.mp3"),
        )
        assertEquals(
            "primary:",
            LyricsSidecarWriter.parentDocumentId("primary:song.mp3"),
        )
        assertNull(LyricsSidecarWriter.parentDocumentId("primary:"))
        assertNull(LyricsSidecarWriter.parentDocumentId("song.mp3"))
    }

    @Test
    fun `file track writes sibling lrc and overwrites it`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = File(context.cacheDir, "sidecar-test").apply {
            deleteRecursively()
            mkdirs()
        }
        val audio = File(dir, "song.mp3").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val writer = LyricsSidecarWriter(context.contentResolver)

        val outcome = writer.write(
            track(Uri.fromFile(audio).toString()),
            "[00:01.00]خط یک",
        )
        assertTrue(outcome is SidecarWriteOutcome.Success)
        assertEquals("song.lrc", (outcome as SidecarWriteOutcome.Success).fileName)
        assertEquals("[00:01.00]خط یک", File(dir, "song.lrc").readText())

        val again = writer.write(
            track(Uri.fromFile(audio).toString()),
            "متن تازه",
        )
        assertTrue(again is SidecarWriteOutcome.Success)
        assertEquals("متن تازه", File(dir, "song.lrc").readText())
    }

    @Test
    fun `mediastore track without saf grant is honestly not writable`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val writer = LyricsSidecarWriter(context.contentResolver)
        val outcome = writer.write(
            track("content://media/external/audio/media/42"),
            "[00:01.00]line",
        )
        assertEquals(SidecarWriteOutcome.NotWritable, outcome)
    }
}
