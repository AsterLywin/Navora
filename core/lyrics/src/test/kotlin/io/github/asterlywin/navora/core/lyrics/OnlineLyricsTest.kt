package io.github.asterlywin.navora.core.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineLyricsTest {

    private val query = LyricsQuery(
        title = "دارمت",
        artist = "دمونز",
        album = "تک‌آهنگ",
        durationMs = 200_000,
    )

    private fun candidate(
        title: String = "دارمت",
        artist: String = "دمونز",
        album: String = "تک‌آهنگ",
        duration: Double = 200.0,
        synced: String? = "[00:01.00]سلام",
        plain: String? = null,
        instrumental: Boolean = false,
    ) = OnlineLyricsCandidate(
        id = 1, trackName = title, artistName = artist, albumName = album,
        durationSec = duration, instrumental = instrumental,
        plainLyrics = plain, syncedLyrics = synced,
    )

    @Test
    fun `precise match is accepted`() {
        assertTrue(LyricsMatcher.score(query, candidate()) >= LyricsMatcher.ACCEPT_SCORE)
        assertNotNull(LyricsMatcher.bestMatch(query, listOf(candidate())))
    }

    @Test
    fun `wrong song is rejected`() {
        // Same title, different artist.
        assertEquals(0, LyricsMatcher.score(query, candidate(artist = "خواننده دیگر")))
        // Different title.
        assertEquals(0, LyricsMatcher.score(query, candidate(title = "آهنگ دیگر")))
        // Same names, very different duration = different recording.
        assertEquals(0, LyricsMatcher.score(query, candidate(duration = 320.0)))
        // Instrumental / empty.
        assertEquals(0, LyricsMatcher.score(query, candidate(instrumental = true)))
        assertEquals(0, LyricsMatcher.score(query, candidate(synced = null, plain = null)))
        assertNull(
            LyricsMatcher.bestMatch(
                query,
                listOf(candidate(artist = "کسی دیگر"), candidate(duration = 90.0)),
            ),
        )
    }

    @Test
    fun `normalization folds arabic letters and noise`() {
        assertEquals(
            LyricsMatcher.normalize("دارمت"),
            LyricsMatcher.normalize("دارمت (feat. کسی) [Remastered]"),
        )
        assertEquals("یک کتاب", LyricsMatcher.normalize("يك كتاب"))
        val noisy = candidate(title = "دارمت (Live)", artist = "دمونز feat. مهمان")
        assertTrue(LyricsMatcher.score(query, noisy) >= LyricsMatcher.ACCEPT_SCORE)
    }

    @Test
    fun `lrclib track and search parse, hostile refused`() {
        val track = LrclibCodec.parseTrack(
            """
            {"id":42,"trackName":"دارمت","artistName":"دمونز","albumName":"تک‌آهنگ",
             "duration":200.5,"instrumental":false,
             "plainLyrics":"سلام","syncedLyrics":"[00:01.00]سلام"}
            """.trimIndent(),
        )
        assertNotNull(track)
        assertEquals(42L, track!!.id)
        assertEquals(200.5, track.durationSec, 0.001)
        assertTrue(track.document()!!.isSynced)

        val search = LrclibCodec.parseSearch(
            """[{"id":1,"trackName":"الف","artistName":"ب","duration":10,
                "syncedLyrics":"[00:01.00]x"}, {"bad":true}, 7]""",
        )
        assertEquals(1, search.size)

        assertNull(LrclibCodec.parseTrack("not json"))
        assertNull(LrclibCodec.parseTrack("""{"trackName":""}"""))
        assertTrue(LrclibCodec.parseSearch("{}").isEmpty())
        assertTrue(LrclibCodec.parseSearch("[".repeat(500)).isEmpty())
    }

    @Test
    fun `enhanced lrc word timing`() {
        val doc = LrcParser.parse(
            "[00:10.00]<00:10.00>سلام <00:10.50>دنیا <00:11.00>من\n" +
                "[00:12.00]خط بعدی",
        )
        assertEquals(2, doc.lines.size)
        val line = doc.lines[0]
        assertEquals("سلام دنیا من", line.text)
        assertEquals(3, line.words.size)
        assertEquals(10_500L, line.words[1].timeMs)
        assertEquals(0, line.sungWordCount(9_999, 12_000))
        assertEquals(1, line.sungWordCount(10_200, 12_000))
        assertEquals(3, line.sungWordCount(11_500, 12_000))
    }

    @Test
    fun `line timed words light at their start, not after their slot`() {
        // Old model spread words evenly to the next line and lit each
        // only after its slot elapsed (systematic lag). Now: first
        // word at line start, sung span capped by singing rate.
        val doc = LrcParser.parse("[00:00.00]یک دو سه چهار\n[00:04.00]بعدی")
        val line = doc.lines[0]
        assertTrue(line.words.isEmpty())
        assertEquals(1, line.sungWordCount(0, 4_000))
        assertEquals(4, line.sungWordCount(2_000, 4_000))
        assertEquals(4, line.sungWordCount(4_000, 4_000))
    }

    @Test
    fun `ttml word timing and hostile refusal`() {
        val doc = TtmlParser.parse(
            """
            <tt xmlns="http://www.w3.org/ns/ttml"><body><div>
            <p begin="00:10.000" end="00:12.000">
              <span begin="00:10.000">سلام</span>
              <span begin="00:10.500">دنیا</span>
            </p>
            <p begin="00:12.000">خط ساده &amp; تمیز</p>
            </div></body></tt>
            """.trimIndent(),
        )
        assertEquals(2, doc.lines.size)
        assertEquals("سلام دنیا", doc.lines[0].text)
        assertEquals(2, doc.lines[0].words.size)
        assertEquals("خط ساده & تمیز", doc.lines[1].text)

        assertTrue(
            TtmlParser.parse(
                """<!DOCTYPE tt [<!ENTITY x "boom">]><tt><body><p begin="0:01">x</p></body></tt>""",
            ).lines.isEmpty(),
        )
        assertTrue(TtmlParser.parse("garbage <p begin=").lines.isEmpty())
        assertEquals(12_500L, TtmlParser.parseTime("12.5s"))
        assertEquals(500L, TtmlParser.parseTime("500ms"))
        assertNull(TtmlParser.parseTime("99:99:99"))
    }
}
