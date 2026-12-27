package io.github.asterlywin.navora

import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageTransitionTest {
    @Test
    fun `rtl exit and enter are opposite`() {
        val spec = languageTransitionSpec(rtl = true)
        assertEquals(-48f, spec.exitOffsetDp)
        assertEquals(48f, spec.enterOffsetDp)
        assertEquals(380, spec.exitMs)
        assertEquals(420, spec.enterMs)
        assertEquals(0.985f, spec.enterScaleFrom)
    }

    @Test
    fun `ltr mirrors rtl`() {
        val spec = languageTransitionSpec(rtl = false)
        assertEquals(48f, spec.exitOffsetDp)
        assertEquals(-48f, spec.enterOffsetDp)
    }
}
