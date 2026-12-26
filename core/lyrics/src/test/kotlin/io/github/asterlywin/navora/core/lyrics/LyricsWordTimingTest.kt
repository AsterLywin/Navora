package io.github.asterlywin.navora.core.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Word-highlight timing for line-timed (LRCLIB) lyrics. Aster's
 * screenshot: 9-word line «تو مستی اومد اسمت من سفید شد موهام درجا»,
 * singer already through «درجا» while red stopped at «شد» — the old
 * model spread words evenly until the NEXT line and lit each word
 * only after its slot elapsed.
 */
class LyricsWordTimingTest {

    /** Tight lines (weight ~27 over 3s) calibrate a ~9/sec rate. */
    private fun tightLine(startMs: Long) =
        LyricLine(startMs, "aaaaa bbbbb ccccc dddddd eeeeee")

    @Test
    fun `screenshot line completes when singing ends, not at next line`() {
        val lines = listOf(
            tightLine(0L),
            tightLine(3_000L),
            tightLine(6_000L),
            tightLine(9_000L),
            // The screenshot line: 9 words, weight 31, next line 8s
            // later (singing ~3.5s + instrumental gap).
            LyricLine(15_000L, "تو مستی اومد اسمت من سفید شد موهام درجا"),
            LyricLine(23_000L, "خط بعدی اینجاست"),
        )
        val timing = LyricsWordTiming(lines)
        val index = 4
        assertEquals(0, timing.sungWordCount(index, 14_999L))
        // First word lights at line start, not after its slot.
        assertEquals(1, timing.sungWordCount(index, 15_000L))
        // Singing done (~3.5s in): all 9 lit, gap notwithstanding.
        // The old even-spread model showed 4 here.
        assertEquals(9, timing.sungWordCount(index, 18_600L))
        assertEquals(9, timing.sungWordCount(index, 22_999L))
    }

    @Test
    fun `highlight is monotonic and never ahead of line start`() {
        val lines = listOf(
            tightLine(0L),
            tightLine(3_000L),
            tightLine(6_000L),
            LyricLine(10_000L, "تو مستی اومد اسمت من سفید شد موهام درجا"),
            LyricLine(18_000L, "بعدی"),
        )
        val timing = LyricsWordTiming(lines)
        var previous = 0
        var position = 9_000L
        while (position <= 18_000L) {
            val count = timing.sungWordCount(3, position)
            assertTrue(count >= previous)
            if (position < 10_000L) assertEquals(0, count)
            previous = count
            position += 100L
        }
        assertEquals(9, previous)
    }

    @Test
    fun `long words get more time than short words`() {
        // Weights 1 and 10: second word starts at 1/11 of the span,
        // not halfway (equal-count model).
        val lines = listOf(
            tightLine(0L),
            tightLine(3_000L),
            tightLine(6_000L),
            LyricLine(10_000L, "a abcdefghij"),
            LyricLine(13_000L, "next"),
        )
        val timing = LyricsWordTiming(lines)
        // Effective span ~11/9s = 1222ms; word 2 starts ~111ms in.
        assertEquals(1, timing.sungWordCount(3, 10_050L))
        assertEquals(2, timing.sungWordCount(3, 10_200L))
    }

    @Test
    fun `slow document calibrates slow and does not finish early`() {
        // Weight 20 over 5s intervals = 4/sec ballad.
        fun slow(startMs: Long) = LyricLine(startMs, "aaaaa bbbbb ccccc ddddd")
        val lines = listOf(slow(0L), slow(5_000L), slow(10_000L), slow(15_000L))
        val timing = LyricsWordTiming(lines)
        assertTrue(timing.ratePerSec in 3.9..4.1)
        // At 4s into a 5s line the last word has not started yet
        // (starts at 15/20 of 5s = 3.75s, so 4 lit; complete at 5s).
        assertEquals(4, timing.sungWordCount(3, 19_000L))
        assertEquals(4, timing.sungWordCount(3, 20_000L))
    }

    @Test
    fun `fast document calibrates fast`() {
        // Weight 54 over 3s = 18/sec.
        fun fast(startMs: Long) =
            LyricLine(startMs, "aaaaaaaaa bbbbbbbbb ccccccccc ddddddddd eeeeeeeee fffffffff")
        val lines = listOf(fast(0L), fast(3_000L), fast(6_000L), fast(9_000L))
        val timing = LyricsWordTiming(lines)
        assertTrue(timing.ratePerSec in 17.9..18.1)
        assertEquals(6, timing.sungWordCount(3, 12_000L))
    }

    @Test
    fun `last line completes on the model span`() {
        val lines = listOf(
            tightLine(0L),
            tightLine(3_000L),
            tightLine(6_000L),
            LyricLine(10_000L, "تو مستی اومد اسمت من سفید شد موهام درجا"),
        )
        val timing = LyricsWordTiming(lines)
        assertEquals(9, timing.sungWordCount(3, 13_600L))
    }

    @Test
    fun `real word timing stays exact`() {
        val line = LyricLine(
            10_000L,
            "سلام دنیا من",
            words = listOf(
                LyricWord(10_000L, "سلام"),
                LyricWord(10_500L, "دنیا"),
                LyricWord(11_000L, "من"),
            ),
        )
        val timing = LyricsWordTiming(listOf(line, LyricLine(20_000L, "بعدی")))
        assertEquals(0, timing.sungWordCount(0, 9_999L))
        assertEquals(1, timing.sungWordCount(0, 10_200L))
        assertEquals(2, timing.sungWordCount(0, 10_500L))
        assertEquals(3, timing.sungWordCount(0, 11_500L))
    }
}
