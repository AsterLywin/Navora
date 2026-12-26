package io.github.asterlywin.navora.player.api

import org.junit.Assert.assertEquals
import org.junit.Test

/** Stream settings mirrored into the service, incl. the User-Agent. */
class StreamSettingsTest {

    @Test
    fun `user agent defaults to navora and is header sanitized`() {
        assertEquals("Navora", StreamSettings().sanitized().userAgent)
        assertEquals(
            "Mozilla/5.0 (test)",
            StreamSettings(userAgent = "Mozilla/5.0 (test)").sanitized().userAgent,
        )
        assertEquals(
            "Navora",
            StreamSettings(userAgent = "\r\n").sanitized().userAgent,
        )
        val cleaned = StreamSettings(userAgent = "A\r\nB").sanitized().userAgent
        assertEquals("AB", cleaned)
        assertEquals(
            256,
            StreamSettings(userAgent = "x".repeat(1000)).sanitized().userAgent.length,
        )
    }
}
