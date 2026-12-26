package io.github.asterlywin.navora.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Item 10: disc progress mapping + motion spec ranges. */
class DiscTransportTest {

    @Test
    fun `progress fraction maps and clamps`() {
        assertEquals(0f, discProgressFraction(0, 1000)!!, 0.001f)
        assertEquals(0.5f, discProgressFraction(500, 1000)!!, 0.001f)
        assertEquals(1f, discProgressFraction(1000, 1000)!!, 0.001f)
        assertEquals(1f, discProgressFraction(2000, 1000)!!, 0.001f)
        assertEquals(0f, discProgressFraction(-5, 1000)!!, 0.001f)
    }

    @Test
    fun `zero duration and live stream have no arc`() {
        assertNull(discProgressFraction(0, 0))
        assertNull(discProgressFraction(5000, -1))
    }

    @Test
    fun `motion specs are springy not stiff or bouncy`() {
        assertTrue(TransportMotion.DAMPING_RATIO in 0.75f..0.85f)
        assertTrue(TransportMotion.PRESS_SCALE in 0.90f..0.96f)
        assertTrue(TransportMotion.GLYPH_STIFFNESS in 400f..900f)
        assertTrue(TransportMotion.SKIP_STIFFNESS in 400f..900f)
    }
}
