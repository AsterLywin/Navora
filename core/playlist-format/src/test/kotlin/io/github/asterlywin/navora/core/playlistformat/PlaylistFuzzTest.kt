package io.github.asterlywin.navora.core.playlistformat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hostile playlist inputs: huge lines/fields/durations, unclosed tags. */
class PlaylistFuzzTest {

    @Test(timeout = 10_000)
    fun `m3u huge line and fields are bounded`() {
        val parsed = M3u.read(
            "#EXTM3U\n#PLAYLIST:" + "n".repeat(100_000) + "\n" +
                "#EXTINF:999999999999,${"a".repeat(50_000)} - ${"t".repeat(50_000)}\n" +
                "/music/${"x".repeat(50_000)}.mp3\n/music/ok.mp3\n",
        )
        assertTrue((parsed.name?.length ?: 0) <= 200)
        // The over-long location line is skipped; the sane entry survives.
        assertEquals(1, parsed.entries.size)
        assertEquals("/music/ok.mp3", parsed.entries[0].location)
    }

    @Test
    fun `m3u absurd durations become unknown`() {
        val parsed = M3u.read(
            "#EXTM3U\n#EXTINF:999999999,/a\n/music/a.mp3\n" +
                "#EXTINF:-5,/b\n/music/b.mp3\n#EXTINF:215,/c\n/music/c.mp3\n",
        )
        assertNull(parsed.entries[0].durationSec)
        assertNull(parsed.entries[1].durationSec)
        assertEquals(215L, parsed.entries[2].durationSec)
    }

    @Test(timeout = 10_000)
    fun `xspf many unclosed track tags do not backtrack`() {
        // The old DOTALL regex was quadratic on this shape (~1 MB hang).
        val parsed = Xspf.read("<playlist><trackList>" + "<track>".repeat(100_000))
        assertTrue(parsed.entries.size <= 100_000)
    }

    @Test(timeout = 10_000)
    fun `xspf huge fields and duration are bounded`() {
        val parsed = Xspf.read(
            "<playlist><title>" + "n".repeat(10_000) + "</title><trackList><track>" +
                "<location>/music/" + "x".repeat(50_000) + "</location>" +
                "<title>" + "t".repeat(50_000) + "</title>" +
                "<duration>999999999999</duration></track></trackList></playlist>",
        )
        assertTrue((parsed.name?.length ?: 0) <= 200)
        assertEquals(1, parsed.entries.size)
        assertTrue(parsed.entries[0].location.length <= 8_192)
        assertTrue((parsed.entries[0].title?.length ?: 0) <= 2_048)
        assertNull(parsed.entries[0].durationSec)
    }
}
