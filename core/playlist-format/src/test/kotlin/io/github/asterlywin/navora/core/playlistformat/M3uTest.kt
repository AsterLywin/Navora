package io.github.asterlywin.navora.core.playlistformat

import io.github.asterlywin.navora.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uTest {

    @Test
    fun `reads extinf entries`() {
        val parsed = M3u.read(
            """
            #EXTM3U
            #PLAYLIST:My Mix
            #EXTINF:215,Artist One - First Song
            /storage/emulated/0/Music/first.mp3
            #EXTINF:-1,Second Song
            Music/second.flac
            """.trimIndent(),
        )
        assertEquals("My Mix", parsed.name)
        assertEquals(2, parsed.entries.size)
        assertEquals("Artist One", parsed.entries[0].artist)
        assertEquals("First Song", parsed.entries[0].title)
        assertEquals(215L, parsed.entries[0].durationSec)
        assertEquals("/storage/emulated/0/Music/first.mp3", parsed.entries[0].location)
        assertEquals("Second Song", parsed.entries[1].title)
    }

    @Test
    fun `reads attribute style extinf and persian titles`() {
        val parsed = M3u.read(
            """
            #EXTM3U
            #EXTINF:180 artist="خواننده" title="آهنگ فارسی",ignored
            content://media/external/audio/media/42
            """.trimIndent(),
        )
        assertEquals(1, parsed.entries.size)
        assertEquals("خواننده", parsed.entries[0].artist)
        assertEquals("آهنگ فارسی", parsed.entries[0].title)
    }

    @Test
    fun `plain path list without header`() {
        val parsed = M3u.read("/music/a.mp3\n/music/b.mp3\n")
        assertEquals(2, parsed.entries.size)
        assertEquals(null, parsed.name)
    }

    @Test
    fun `write then read round trips`() {
        val tracks = listOf(
            Track(
                id = 1, title = "First", artist = "Artist", album = "Album",
                durationMs = 215_000, uri = "content://media/1",
            ),
            Track(
                id = 2, title = "دوم", artist = "خواننده", album = "آلبوم",
                durationMs = 0, uri = "content://media/2",
            ),
        )
        val text = M3u.write("Mix", tracks) { "/music/${it.id}.mp3" }
        val parsed = M3u.read(text)
        assertEquals("Mix", parsed.name)
        assertEquals(2, parsed.entries.size)
        assertEquals("First", parsed.entries[0].title)
        assertEquals("دوم", parsed.entries[1].title)
        assertTrue(M3u.looksLike(text, null))
        assertTrue(M3u.looksLike("anything", "list.m3u8"))
    }

    @Test
    fun `empty and broken input does not crash`() {
        assertEquals(0, M3u.read("").entries.size)
        assertEquals(0, M3u.read("#EXTM3U\n#EXTINF:abc\n").entries.size)
        assertEquals(1, M3u.read("#EXTINF:10,A - B\n#EXTINF:10,C - D\n/x.mp3").entries.size)
    }
}
