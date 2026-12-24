package io.github.asterlywin.navora.core.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsCueTest {

    // ---- LRC ----

    @Test
    fun `empty and blank input`() {
        val empty = LrcParser.parse("")
        assertTrue(empty.lines.isEmpty())
        assertEquals("", empty.plainText)
        assertFalse(empty.isSynced)
        assertEquals(-1, empty.activeIndex(0))

        val blank = LrcParser.parse("\n  \n\r\n")
        assertTrue(blank.lines.isEmpty())
        assertFalse(blank.isSynced)
    }

    @Test
    fun `basic synced lines sorted by time`() {
        val doc = LrcParser.parse(
            """
            [00:10.00]second
            [00:01.50]first
            [00:20]third
            """.trimIndent(),
        )
        assertTrue(doc.isSynced)
        assertEquals(listOf("first", "second", "third"), doc.lines.map { it.text })
        assertEquals(listOf(1500L, 10000L, 20000L), doc.lines.map { it.timeMs })
        assertEquals("first\nsecond\nthird", doc.plainText)
    }

    @Test
    fun `timestamp fraction widths and hour form`() {
        val doc = LrcParser.parse(
            "[00:01.5]a\n[00:02.05]b\n[00:03.005]c\n[01:02:03.04]d\n[75:00.00]e",
        )
        val byText = doc.lines.associate { it.text to it.timeMs }
        assertEquals(1500L, byText["a"])
        assertEquals(2050L, byText["b"])
        assertEquals(3005L, byText["c"])
        assertEquals((62L * 60 + 3) * 1000 + 40, byText["d"])
        assertEquals(75L * 60 * 1000, byText["e"])
    }

    @Test
    fun `multiple timestamps on one line`() {
        val doc = LrcParser.parse("[00:05.00][00:15.00][00:25.00]chorus\n[00:10.00]verse")
        assertEquals(
            listOf(5000L to "chorus", 10000L to "verse", 15000L to "chorus", 25000L to "chorus"),
            doc.lines.map { it.timeMs to it.text },
        )
    }

    @Test
    fun `metadata tags are dropped`() {
        val doc = LrcParser.parse(
            "[ti:My Title]\n[ar:Some Artist]\n[al:Album]\n[by:Me]\n[length:03:30]\n[00:01.00]line",
        )
        assertEquals(1, doc.lines.size)
        assertEquals("line", doc.lines[0].text)
        assertEquals("line", doc.plainText)
    }

    @Test
    fun `positive offset makes lyrics earlier and clamps at zero`() {
        val doc = LrcParser.parse("[offset:+2000]\n[00:01.00]a\n[00:05.00]b")
        assertEquals(listOf(0L, 3000L), doc.lines.map { it.timeMs })
    }

    @Test
    fun `negative offset makes lyrics later`() {
        val doc = LrcParser.parse("[00:05.00]b\n[offset:-1500]\n[00:01.00]a")
        assertEquals(listOf(2500L, 6500L), doc.lines.map { it.timeMs })
        assertEquals(listOf("a", "b"), doc.lines.map { it.text })
    }

    @Test
    fun `crlf and cr line endings and bom`() {
        val doc = LrcParser.parse("\uFEFF[00:01.00]one\r\n[00:02.00]two\r\nplain\r\n")
        assertEquals(listOf("one", "two", "plain"), doc.lines.map { it.text })
        assertEquals(1000L, doc.lines[0].timeMs)
        assertNull(doc.lines[2].timeMs)
    }

    @Test
    fun `persian text preserved`() {
        val doc = LrcParser.parse("[00:03.00]سلام دنیا\n[00:01.00]خط اول")
        assertEquals(listOf("خط اول", "سلام دنیا"), doc.lines.map { it.text })
        assertEquals("خط اول\nسلام دنیا", doc.plainText)
    }

    @Test
    fun `plain lyrics without timestamps`() {
        val doc = LrcParser.parse("line one\n\n[Chorus]\nline two")
        assertFalse(doc.isSynced)
        assertEquals(listOf("line one", "[Chorus]", "line two"), doc.lines.map { it.text })
        assertTrue(doc.lines.all { it.timeMs == null })
        assertEquals(-1, doc.activeIndex(60_000))
    }

    @Test
    fun `broken timestamps do not crash and words survive as plain`() {
        val doc = LrcParser.parse("[12:99.00]bad seconds\n[1:2]bad shape\n[00:05.00]good")
        assertTrue(doc.isSynced)
        assertEquals("good", doc.lines.first().text)
        assertEquals(5000L, doc.lines.first().timeMs)
        assertTrue(doc.plainText.contains("bad seconds"))
        assertTrue(doc.plainText.contains("bad shape"))
    }

    @Test
    fun `timestamped empty line is kept as instrumental break`() {
        val doc = LrcParser.parse("[00:01.00]a\n[00:05.00]\n[00:09.00]b")
        assertEquals(3, doc.lines.size)
        assertEquals("", doc.lines[1].text)
        assertEquals(1, doc.activeIndex(5000))
    }

    @Test
    fun `active index boundaries`() {
        val doc = LrcParser.parse("[00:10.00]a\n[00:20.00]b\n[00:20.00]b2\n[00:30.00]c")
        assertEquals(-1, doc.activeIndex(0))
        assertEquals(-1, doc.activeIndex(9_999))
        assertEquals(0, doc.activeIndex(10_000))
        assertEquals(0, doc.activeIndex(19_999))
        // Duplicate timestamps: last one wins.
        assertEquals(2, doc.activeIndex(20_000))
        assertEquals(3, doc.activeIndex(30_000))
        assertEquals(3, doc.activeIndex(Long.MAX_VALUE))
        assertEquals(-1, doc.activeIndex(-5))
    }

    @Test
    fun `very long line and huge input are capped`() {
        val longLine = "[00:01.00]" + "x".repeat(100_000)
        val doc = LrcParser.parse(longLine)
        assertEquals(LrcParser.MAX_LINE_CHARS, doc.lines[0].text.length)

        val huge = buildString {
            repeat(50_000) { append("[00:01.00]line $it\n") }
        }
        val hugeDoc = LrcParser.parse(huge)
        assertTrue(hugeDoc.lines.size <= LrcParser.MAX_LINES)
    }

    // ---- CUE ----

    private val fullCue = """
        REM DATE 2024
        REM GENRE Rock
        PERFORMER "Album Artist"
        TITLE "Album Title"
        FILE "album.flac" WAVE
          TRACK 01 AUDIO
            TITLE "First Song"
            PERFORMER "Track Artist"
            INDEX 01 00:00:00
          TRACK 02 AUDIO
            TITLE "دومین آهنگ"
            INDEX 00 03:20:00
            INDEX 01 03:22:37
          TRACK 03 AUDIO
            TITLE Third Bare Title
            PREGAP 00:02:00
            INDEX 01 07:00:00
    """.trimIndent()

    @Test
    fun `full cue sheet`() {
        val sheet = CueParser.parse(fullCue)!!
        assertEquals("Album Title", sheet.title)
        assertEquals("Album Artist", sheet.performer)
        assertEquals("album.flac", sheet.fileName)
        assertEquals(3, sheet.tracks.size)

        assertEquals(1, sheet.tracks[0].number)
        assertEquals("First Song", sheet.tracks[0].title)
        assertEquals("Track Artist", sheet.tracks[0].performer)
        assertEquals(0L, sheet.tracks[0].startMs)
        assertNull(sheet.tracks[0].pregapMs)

        // Persian title, performer inherited, pregap = INDEX01 - INDEX00.
        assertEquals("دومین آهنگ", sheet.tracks[1].title)
        assertEquals("Album Artist", sheet.tracks[1].performer)
        assertEquals((3L * 60 + 22) * 1000 + 37 * 1000 / 75, sheet.tracks[1].startMs)
        assertEquals(sheet.tracks[1].startMs - (3L * 60 + 20) * 1000, sheet.tracks[1].pregapMs)

        assertEquals("Third Bare Title", sheet.tracks[2].title)
        assertEquals(2000L, sheet.tracks[2].pregapMs)
        assertEquals(7L * 60 * 1000, sheet.tracks[2].startMs)
    }

    @Test
    fun `cue crlf unquoted file and frame timing`() {
        val cue = "FILE album.wav WAVE\r\n  TRACK 01 AUDIO\r\n    TITLE One\r\n    INDEX 01 00:00:74\r\n"
        val sheet = CueParser.parse(cue)!!
        assertEquals("album.wav", sheet.fileName)
        assertEquals(74L * 1000 / 75, sheet.tracks[0].startMs)
    }

    @Test
    fun `cue empty and garbage return null`() {
        assertNull(CueParser.parse(""))
        assertNull(CueParser.parse("   \n\n"))
        assertNull(CueParser.parse("hello world\nthis is not a cue"))
        // Tracks but no FILE.
        assertNull(CueParser.parse("TRACK 01 AUDIO\n INDEX 01 00:00:00"))
        // FILE but no valid track.
        assertNull(CueParser.parse("FILE \"a.flac\" WAVE\n TRACK 01 AUDIO\n TITLE No Index"))
    }

    @Test
    fun `cue broken duplicate and invalid tracks dropped`() {
        val cue = """
            FILE "a.flac" WAVE
              TRACK 01 AUDIO
                TITLE Good
                INDEX 01 00:00:00
              TRACK 01 AUDIO
                TITLE Duplicate
                INDEX 01 01:00:00
              TRACK 02 AUDIO
                TITLE Bad Time
                INDEX 01 02:99:00
              TRACK 03 AUDIO
                TITLE Bad Frames
                INDEX 01 03:00:75
              TRACK 04 MODE2/2352
                TITLE Data Track
                INDEX 01 04:00:00
              TRACK 05 AUDIO
                TITLE Also Good
                INDEX 01 05:00:00
        """.trimIndent()
        val sheet = CueParser.parse(cue)!!
        assertEquals(listOf(1, 5), sheet.tracks.map { it.number })
        assertEquals(listOf("Good", "Also Good"), sheet.tracks.map { it.title })
    }

    @Test
    fun `cue only first file tracks are kept`() {
        val cue = """
            FILE "first.flac" WAVE
              TRACK 01 AUDIO
                TITLE One
                INDEX 01 00:00:00
            FILE "second.flac" WAVE
              TRACK 02 AUDIO
                TITLE Two
                INDEX 01 00:00:00
        """.trimIndent()
        val sheet = CueParser.parse(cue)!!
        assertEquals("first.flac", sheet.fileName)
        assertEquals(listOf("One"), sheet.tracks.map { it.title })
    }

    @Test
    fun `cue quoted escapes and persian sheet fields`() {
        val cue = "PERFORMER \"خواننده\"\nTITLE \"آلبوم\"\nFILE \"a b.flac\" WAVE\n" +
            " TRACK 01 AUDIO\n  TITLE \"a \"\"quoted\"\" title\"\n  INDEX 01 00:00:00\n"
        val sheet = CueParser.parse(cue)!!
        assertEquals("خواننده", sheet.performer)
        assertEquals("آلبوم", sheet.title)
        assertEquals("a b.flac", sheet.fileName)
        assertEquals("a \"quoted\" title", sheet.tracks[0].title)
    }
}
