package io.github.asterlywin.navora.feature.nowplaying

import io.github.asterlywin.navora.core.lyrics.LrcParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LyricsEditorTest {

    @Test
    fun `paste auto detects timed vs plain`() {
        val timed = LrcParser.parse("[00:01.00]یک\n[00:03.50]دو")
        assertTrue(timed.isSynced)
        assertEquals(2, timed.lines.size)
        val plain = LrcParser.parse("یک\nدو")
        assertFalse(plain.isSynced)
        assertEquals(2, plain.lines.size)
    }

    @Test
    fun `import decode utf8 bom and windows1256`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "[00:01.00]سلام".toByteArray(Charsets.UTF_8)
        assertEquals("[00:01.00]سلام", decodeImportedLyrics(bom))
        val legacy = "سلام".toByteArray(
            java.nio.charset.Charset.forName("windows-1256"),
        )
        assertEquals("سلام", decodeImportedLyrics(legacy))
    }

    @Test
    fun `sync state stamp nudge offset undo fake clock`() {
        val state = SyncEditorState(LrcParser.parse("یک\nدو\nسه"))
        var clock = 1_000L
        state.stamp(0, clock)
        clock = 3_500L
        state.stamp(1, clock)
        assertEquals(1_000L, state.lines[0].timeMs)
        assertEquals(3_500L, state.lines[1].timeMs)
        state.nudge(1, 100L)
        assertEquals(3_600L, state.lines[1].timeMs)
        state.nudge(1, -100L)
        state.offsetAll(200L)
        assertEquals(1_200L, state.lines[0].timeMs)
        assertEquals(3_700L, state.lines[1].timeMs)
        state.undoLastStamp()
        assertEquals(null, state.lines[1].timeMs)
        assertEquals("[00:01.20]یک\nدو\nسه", state.toLrc())
    }

}
