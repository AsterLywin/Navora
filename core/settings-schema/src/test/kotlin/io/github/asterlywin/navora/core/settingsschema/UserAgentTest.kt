package io.github.asterlywin.navora.core.settingsschema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** User-Agent choice -> header value, and proxy stays out of settings/backup. */
class UserAgentTest {

    @Test
    fun `choices map to header values with navora default`() {
        assertEquals("Navora", UserAgentChoice.NAVORA.headerValue())
        assertTrue(UserAgentChoice.BROWSER.headerValue().startsWith("Mozilla/5.0"))
        assertEquals(
            UserAgentChoice.NAVORA,
            NavoraSettings().userAgent,
        )
        assertEquals("Navora", UserAgentChoice.sanitize(""))
        assertEquals("Navora", UserAgentChoice.sanitize("\r\n"))
        val cleaned = UserAgentChoice.sanitize(" Custom/1.0\r\nInjected: x")
        assertTrue(cleaned.none { it == '\r' || it == '\n' })
        assertEquals(
            256,
            UserAgentChoice.sanitize("x".repeat(1000)).length,
        )
    }

    @Test
    fun `settings map carries no proxy or password keys`() {
        // The proxy config/password live outside NavoraSettings on purpose:
        // this map is what settings export and backup serialize.
        val keys = NavoraSettings().toMap().keys
        assertTrue(keys.none { it.contains("proxy") || it.contains("password") })
    }
}
