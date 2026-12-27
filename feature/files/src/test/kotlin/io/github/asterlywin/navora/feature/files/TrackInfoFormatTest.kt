package io.github.asterlywin.navora.feature.files

import io.github.asterlywin.navora.core.ui.formatDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TrackInfoFormatTest {

    @Test
    fun `duration has no millis and persian digits`() {
        // Aster screenshot: ۲:۱۹٫۴۹۲ must become ۲:۱۹.
        val text = localizeInfoDigits(formatDuration(139_492L), "fa")
        assertEquals("۲:۱۹", text)
        assertFalse(text.contains("٫"))
    }

    @Test
    fun `technical line isolated parts fa digits`() {
        val line = trackStreamLine(
            listOf("44.1 kHz", "129 kbps", "استریو", "16 بیت"),
            "fa",
        )
        assertEquals(
            "⁦۴۴٫۱ kHz⁩، ⁦۱۲۹ kbps⁩، ⁦استریو⁩، ⁦۱۶ بیت⁩",
            line,
        )
    }

    @Test
    fun `technical line english unchanged apart isolation`() {
        val line = trackStreamLine(
            listOf("44.1 kHz", "129 kbps", "Stereo", "16 bit"),
            "en",
        )
        assertEquals(
            "⁦44.1 kHz⁩, ⁦129 kbps⁩, ⁦Stereo⁩, ⁦16 bit⁩",
            line,
        )
    }
}
