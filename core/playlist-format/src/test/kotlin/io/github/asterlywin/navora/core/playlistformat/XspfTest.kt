package io.github.asterlywin.navora.core.playlistformat

import io.github.asterlywin.navora.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XspfTest {

    private fun track(id: Long, title: String) = Track(
        id = id, title = title, artist = "A & B <Live>", album = "Alb\"um",
        durationMs = 123_000, trackNumber = 3, uri = "content://media/$id",
    )

    @Test
    fun `xspf export escapes xml and reads back`() {
        val text = Xspf.write("My <List> & Co", listOf(track(1, "One"), track(2, "دو"))) {
            it.uri
        }
        assertTrue(text.contains("&lt;List&gt;"))
        assertTrue(text.contains("A &amp; B &lt;Live&gt;"))
        val parsed = Xspf.read(text)
        assertEquals("My <List> & Co", parsed.name)
        assertEquals(2, parsed.entries.size)
        assertEquals("content://media/1", parsed.entries[0].location)
        assertEquals("One", parsed.entries[0].title)
        assertEquals("A & B <Live>", parsed.entries[0].artist)
        assertEquals(123L, parsed.entries[0].durationSec)
    }

    @Test
    fun `xspf hostile input does not crash`() {
        assertTrue(Xspf.read("").entries.isEmpty())
        assertTrue(Xspf.read("<playlist><track><location>x").entries.isEmpty())
        assertTrue(Xspf.looksLike("<?xml?><playlist></playlist>", null))
        assertTrue(Xspf.looksLike("anything", "list.XSPF"))
        val empty = Xspf.write("", emptyList()) { it.uri }
        assertTrue(Xspf.read(empty).entries.isEmpty())
    }

    @Test
    fun `m3u export location cannot break lines`() {
        val evil = track(1, "One").copy(uri = "content://x\n#EXTINF:-1,Hacked")
        val text = M3u.write("List", listOf(evil)) { it.uri }
        assertEquals(1, text.lines().count { it.startsWith("#EXTINF") })
    }
}
