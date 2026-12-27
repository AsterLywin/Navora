package io.github.asterlywin.navora.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** About page links point at the public repository and its issues. */
class AboutLinksTest {

    @Test
    fun `links target the navora repository`() {
        assertEquals(
            "https://github.com/AsterLywin/Navora",
            NavoraLinks.REPOSITORY,
        )
        assertEquals(
            "https://github.com/AsterLywin/Navora/issues",
            NavoraLinks.ISSUES,
        )
        assertTrue(
            NavoraLinks.NEW_BUG_REPORT.startsWith(
                "https://github.com/AsterLywin/Navora/issues/new",
            ),
        )
        assertTrue(NavoraLinks.NEW_BUG_REPORT.contains("labels=bug"))
        assertTrue(NavoraLinks.NEW_IDEA.contains("labels=enhancement"))
        // No reference-player name anywhere in the links.
        val all = listOf(
            NavoraLinks.REPOSITORY, NavoraLinks.ISSUES,
            NavoraLinks.NEW_BUG_REPORT, NavoraLinks.NEW_IDEA,
        ).joinToString(" ").lowercase()
        assertTrue(("aim" + "p") !in all)
    }
}
