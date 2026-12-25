package io.github.asterlywin.navora.core.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hostile TTML/CUE inputs: unclosed tags, absurd times, huge lines. */
class LyricsFuzzTest {

    @Test(timeout = 10_000)
    fun `ttml many unclosed p tags do not backtrack`() {
        val doc = TtmlParser.parse(
            "<tt><body><div>" + "<p begin=\"0:01\">".repeat(50_000),
        )
        assertTrue(doc.lines.size <= 50_000)
    }

    @Test
    fun `ttml word timed line still parses and absurd times are capped`() {
        val doc = TtmlParser.parse(
            "<tt><body><div>" +
                "<p begin=\"0:01.000\"><span begin=\"0:01.000\">hello</span> " +
                "<span begin=\"0:01.500\">world</span></p>" +
                "<p begin=\"9999:59:59\">far future</p>" +
                "</div></body></tt>",
        )
        assertEquals(2, doc.lines.size)
        assertEquals(1_000L, doc.lines[0].timeMs)
        assertTrue((doc.lines[1].timeMs ?: Long.MAX_VALUE) <= 7L * 24 * 3600 * 1000)
    }

    @Test(timeout = 10_000)
    fun `cue huge line and invalid index times are skipped`() {
        val sheet = CueParser.parse(
            "FILE \"album.flac\" WAVE\n" +
                "  TRACK 01 AUDIO\n" +
                "    TITLE \"" + "t".repeat(100_000) + "\"\n" +
                "    INDEX 01 00:00:00\n" +
                "  TRACK 02 AUDIO\n" +
                "    INDEX 01 999999999:99:99\n",
        )
        assertTrue(sheet != null)
        assertTrue(sheet!!.tracks.all { it.startMs >= 0 })
        assertTrue(sheet.tracks.all { it.title.length <= CueParser.MAX_FIELD_CHARS })
    }
}
