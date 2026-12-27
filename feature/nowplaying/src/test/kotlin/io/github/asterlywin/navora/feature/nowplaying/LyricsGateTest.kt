package io.github.asterlywin.navora.feature.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsGateTest {

    private fun instrumental(
        loaded: Boolean = true,
        synced: Boolean = true,
        activeIndex: Int = 2,
        currentText: String? = "hello",
        positionMs: Long = 10_000L,
        lastTimeMs: Long? = 60_000L,
        isLastLine: Boolean = false,
    ): Boolean = inlineLyricsInstrumental(
        loaded, synced, activeIndex, currentText,
        positionMs, lastTimeMs, isLastLine,
    )

    @Test
    fun `singable line is not instrumental`() {
        assertFalse(instrumental())
    }

    @Test
    fun `missing unsynced or unloaded lyrics show only the note`() {
        assertTrue(instrumental(loaded = false))
        assertTrue(instrumental(synced = false))
        assertTrue(instrumental(activeIndex = -1))
        assertTrue(instrumental(currentText = null))
        assertTrue(instrumental(currentText = "  "))
    }

    @Test
    fun `long past the last line is instrumental, within grace is not`() {
        assertFalse(
            instrumental(
                positionMs = 72_000L, lastTimeMs = 60_000L,
                isLastLine = true,
            ),
        )
        assertTrue(
            instrumental(
                positionMs = 72_001L, lastTimeMs = 60_000L,
                isLastLine = true,
            ),
        )
        // Same position on a non-last line keeps showing the line.
        assertFalse(
            instrumental(
                positionMs = 90_000L, lastTimeMs = 60_000L,
                isLastLine = false,
            ),
        )
    }

    @Test
    fun `gate equality is what derivedStateOf compares`() {
        assertEquals(LyricsGate(2, 3, false), LyricsGate(2, 3, false))
        assertFalse(LyricsGate(2, 3, false) == LyricsGate(2, 4, false))
        assertFalse(LyricsGate(2, 3, false) == LyricsGate(3, 3, false))
        assertFalse(LyricsGate(2, 0, true) == LyricsGate(2, 0, false))
    }
}
