package io.github.asterlywin.navora.feature.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JumpToTimeTest {

    private val duration = 600_000L // 10:00

    @Test
    fun `mm ss and plain seconds`() {
        assertEquals(90_000L, parseJumpToTimeMs("1:30", duration))
        assertEquals(90_000L, parseJumpToTimeMs("90", duration))
        assertEquals(0L, parseJumpToTimeMs("0:00", duration))
        assertEquals(3_723_000L, parseJumpToTimeMs("1:02:03", 0L))
    }

    @Test
    fun `persian and arabic digits and separators`() {
        assertEquals(90_000L, parseJumpToTimeMs("۱:۳۰", duration))
        assertEquals(90_000L, parseJumpToTimeMs("١:٣٠", duration))
        assertEquals(90_000L, parseJumpToTimeMs("1.30", duration))
        assertEquals(90_000L, parseJumpToTimeMs(" ۱ : ۳۰ ", duration))
        assertEquals(45_000L, parseJumpToTimeMs("۴۵", duration))
    }

    @Test
    fun `out of range fields carry and result clamps to duration`() {
        assertEquals(150_000L, parseJumpToTimeMs("1:90", duration))
        assertEquals(duration, parseJumpToTimeMs("99:59", duration))
        assertEquals(duration, parseJumpToTimeMs("600", duration))
    }

    @Test
    fun `invalid input is null`() {
        assertNull(parseJumpToTimeMs("", duration))
        assertNull(parseJumpToTimeMs("   ", duration))
        assertNull(parseJumpToTimeMs("abc", duration))
        assertNull(parseJumpToTimeMs("-1:30", duration))
        assertNull(parseJumpToTimeMs("1:2:3:4", duration))
        assertNull(parseJumpToTimeMs("1:", duration))
        assertNull(parseJumpToTimeMs(":30", duration))
        assertNull(parseJumpToTimeMs("1:30.5", duration))
    }
}
