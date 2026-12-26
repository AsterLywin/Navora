package io.github.asterlywin.navora.feature.files

import io.github.asterlywin.navora.sources.local.SafEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentDestinationsTest {

    @Test
    fun `newest first, deduplicated, capped at five`() {
        var recent = emptyList<String>()
        for (i in 1..7) {
            recent = updatedRecentDestinations(recent, "content://tree/$i")
        }
        assertEquals(
            listOf(7, 6, 5, 4, 3).map { "content://tree/$it" },
            recent,
        )
        // Re-picking an old destination moves it to the front, no duplicate.
        recent = updatedRecentDestinations(recent, "content://tree/5")
        assertEquals("content://tree/5", recent.first())
        assertEquals(5, recent.size)
        assertEquals(recent.size, recent.distinct().size)
        // Blank picks change nothing.
        assertEquals(recent, updatedRecentDestinations(recent, "  "))
    }

    @Test
    fun `label shows the folder path of a tree uri`() {
        assertEquals(
            "Music/Rock",
            recentDestinationLabel(
                "content://com.android.externalstorage.documents/tree/" +
                    "primary%3AMusic%2FRock",
            ),
        )
        assertEquals(
            "Music",
            recentDestinationLabel(
                "content://com.android.externalstorage.documents/tree/primary%3AMusic",
            ),
        )
        assertEquals("plain", recentDestinationLabel("plain"))
    }

    @Test
    fun `usable only while the persisted grant holds`() {
        val granted = listOf("content://tree/a")
        assertTrue(isRecentDestinationUsable("content://tree/a", granted))
        assertFalse(isRecentDestinationUsable("content://tree/b", granted))
        assertFalse(isRecentDestinationUsable("", granted))
    }

    @Test
    fun `fla files are audio in the browser`() {
        assertTrue("fla" in AUDIO_EXTENSIONS)
        assertTrue(
            SafEntry(
                uri = "content://x/document/1",
                name = "song.FLA",
                isDirectory = false,
                mimeType = "application/octet-stream",
            ).isAudio(),
        )
        assertFalse(
            SafEntry(
                uri = "content://x/document/2",
                name = "notes.txt",
                isDirectory = false,
                mimeType = "text/plain",
            ).isAudio(),
        )
    }
}
