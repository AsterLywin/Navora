package io.github.asterlywin.navora.core.dspmath

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** NaN/Infinity EQ values must never reach the biquads. */
class DspSanitizeFuzzTest {

    @Test
    fun `sanitized cleans nan and infinite equalizer values`() {
        val settings = DspSettings(
            equalizer = EqualizerSettings(
                enabled = true,
                gainsDb = listOf(Float.NaN, Float.POSITIVE_INFINITY, 99f, -99f, 3f) +
                    List(15) { 0f },
                preampDb = Float.NaN,
            ),
        ).sanitized()
        assertTrue(settings.equalizer.gainsDb.all { it.isFinite() })
        assertEquals(0f, settings.equalizer.gainsDb[0])
        assertEquals(15f, settings.equalizer.gainsDb[2])
        assertEquals(-15f, settings.equalizer.gainsDb[3])
        assertEquals(0f, settings.equalizer.preampDb)
    }

    @Test
    fun `nan only equalizer is not audible`() {
        val eq = EqualizerSettings(
            enabled = true,
            gainsDb = List(20) { Float.NaN },
            preampDb = Float.NaN,
        )
        assertFalse(eq.isAudible)
    }
}
