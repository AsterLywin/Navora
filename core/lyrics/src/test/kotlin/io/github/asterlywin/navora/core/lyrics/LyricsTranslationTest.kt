package io.github.asterlywin.navora.core.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTranslationTest {

    private fun synced(vararg texts: String): List<LyricLine> =
        texts.mapIndexed { index, text -> LyricLine(index * 5_000L, text) }

    @Test
    fun `plain lines map by order onto synced original`() {
        val aligned = LyricsTranslationAligner.align(
            synced("one", "two", "three"),
            "یک\nدو\nسه",
        )
        assertEquals(listOf("یک", "دو", "سه"), aligned.byOriginalIndex)
        assertTrue(aligned.countsMatch)
        assertFalse(aligned.timed)
    }

    @Test
    fun `blanks and section headers in either text do not shift`() {
        val aligned = LyricsTranslationAligner.align(
            synced("[Verse]", "one", "", "two", "[Chorus]", "three"),
            "[بند]\n\nیک\nدو\n\n[هم‌خوان]\nسه",
        )
        assertEquals(
            listOf(null, "یک", null, "دو", null, "سه"),
            aligned.byOriginalIndex,
        )
        assertEquals(3, aligned.originalCount)
        assertEquals(3, aligned.translationCount)
    }

    @Test
    fun `mismatch is reported and shift realigns`() {
        val original = synced("one", "two", "three", "four")
        val aligned = LyricsTranslationAligner.align(original, "دو\nسه\nچهار")
        assertEquals(4, aligned.originalCount)
        assertEquals(3, aligned.translationCount)
        assertFalse(aligned.countsMatch)
        val shifted = LyricsTranslationAligner.align(
            original, "دو\nسه\nچهار", shift = 1,
        )
        assertEquals(
            listOf(null, "دو", "سه", "چهار"),
            shifted.byOriginalIndex,
        )
    }

    @Test
    fun `timed lrc paste matches nearest original line`() {
        val aligned = LyricsTranslationAligner.align(
            synced("one", "two", "three"),
            "[00:00.10]یک\n[00:04.80]دو\n[00:10.20]سه",
        )
        assertTrue(aligned.timed)
        assertEquals(listOf("یک", "دو", "سه"), aligned.byOriginalIndex)
    }

    @Test
    fun `unsynced original pairs line by line`() {
        val original = listOf(
            LyricLine(null, "one"),
            LyricLine(null, "two"),
        )
        val aligned = LyricsTranslationAligner.align(original, "یک\nدو")
        assertEquals(listOf("یک", "دو"), aligned.byOriginalIndex)
    }

    @Test
    fun `copy text is alignable original lines only`() {
        assertEquals(
            "one\ntwo",
            LyricsTranslationAligner.originalTextForCopy(
                synced("[Verse]", "one", "", "two"),
            ),
        )
    }

    @Test
    fun `line direction comes from content not locale`() {
        assertFalse(isRtlText("That I love on the go?"))
        assertTrue(isRtlText("دوستت دارم"))
        assertTrue(isRtlText("أحبك"))
        // Mixed: first strong character decides.
        assertFalse(isRtlText("I said سلام to her"))
        assertTrue(isRtlText("گفتم hello به او"))
        // Digits/punctuation first are weak and skipped.
        assertFalse(isRtlText("123 go?"))
        assertTrue(isRtlText("؟سلام"))
        assertFalse(isRtlText("..."))
        assertFalse(isRtlText(""))
    }
}
