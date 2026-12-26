package io.github.asterlywin.navora

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Batch E: seven widget styles, colors, progress ticker gate. */
class WidgetBatchETest {

    @Test
    fun `all seven styles map to distinct kinds and layouts`() {
        val kinds = WidgetPrefs.STYLES.map { WidgetLogic.kindForStyle(it) }
        assertEquals(7, kinds.distinct().size)
        val layouts = kinds.map { WidgetLogic.layoutRes(it) }
        assertEquals(7, layouts.distinct().size)
        assertEquals(
            WidgetLogic.Kind.STANDARD,
            WidgetLogic.kindForStyle("bogus"),
        )
    }

    @Test
    fun `new styles degrade on size floors`() {
        assertEquals(
            WidgetLogic.Kind.COVER_ONLY,
            WidgetLogic.layoutKind(WidgetPrefs.STYLE_COVER_ONLY, 120, 120),
        )
        assertEquals(
            WidgetLogic.Kind.COMPACT,
            WidgetLogic.layoutKind(WidgetPrefs.STYLE_QUEUE, 150, 300),
        )
        assertEquals(
            WidgetLogic.Kind.STANDARD,
            WidgetLogic.layoutKind(WidgetPrefs.STYLE_QUEUE, 320, 90),
        )
        assertEquals(
            WidgetLogic.Kind.STANDARD,
            WidgetLogic.layoutKind(WidgetPrefs.STYLE_TEXT_ONLY, 320, 90),
        )
        assertEquals(
            WidgetLogic.Kind.LARGE_COVER,
            WidgetLogic.layoutKind(WidgetPrefs.STYLE_LARGE_COVER, 320, 300),
        )
        assertEquals(
            WidgetLogic.Kind.QUEUE,
            WidgetLogic.layoutKind(WidgetPrefs.STYLE_QUEUE, 320, 300),
        )
    }

    @Test
    fun `accent precedence custom then theme then default`() {
        assertEquals(0xFF112233.toInt(), WidgetLogic.effectiveAccent(0xFF112233.toInt(), 0xFF445566.toInt()))
        assertEquals(0xFF445566.toInt(), WidgetLogic.effectiveAccent(0, 0xFF445566.toInt()))
        assertEquals(0, WidgetLogic.effectiveAccent(0, 0))
        assertFalse(WidgetLogic.isCustomColor(0))
        assertTrue(WidgetLogic.isCustomColor(0xFF000000.toInt()))
    }

    @Test
    fun `ticker only while playing with a progress widget`() {
        assertTrue(
            WidgetProgressTicker.shouldTick(true, listOf(WidgetPrefs.STYLE_LARGE)),
        )
        assertTrue(
            WidgetProgressTicker.shouldTick(
                true,
                listOf(WidgetPrefs.STYLE_COMPACT, WidgetPrefs.STYLE_TEXT_ONLY),
            ),
        )
        assertFalse(
            WidgetProgressTicker.shouldTick(false, listOf(WidgetPrefs.STYLE_LARGE)),
        )
        assertFalse(
            WidgetProgressTicker.shouldTick(
                true,
                listOf(WidgetPrefs.STYLE_COMPACT, WidgetPrefs.STYLE_QUEUE),
            ),
        )
        assertFalse(WidgetProgressTicker.shouldTick(true, emptyList()))
    }
}
