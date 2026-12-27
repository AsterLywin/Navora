package io.github.asterlywin.navora.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsDigitsTest {

    @Test
    fun `fa values use persian digits bidi isolated`() {
        assertEquals("\u2066۱۰۰٪\u2069", localizeSettingsDigits("100٪", "fa"))
        assertEquals("\u2066×۱٫۲۵\u2069", localizeSettingsDigits("×1.25", "fa"))
        assertEquals("\u2066-۳٫۰ دسی‌بل\u2069", localizeSettingsDigits("-3.0 دسی‌بل", "fa"))
    }

    @Test
    fun `ar values use arabic indic digits`() {
        assertEquals("\u2066١٠٪\u2069", localizeSettingsDigits("10٪", "ar"))
    }

    @Test
    fun `en and digit free text unchanged`() {
        assertEquals("100%", localizeSettingsDigits("100%", "en"))
        assertEquals("خاموش", localizeSettingsDigits("خاموش", "fa"))
        assertEquals("GPL", localizeSettingsDigits("GPL", "fa"))
    }
}
