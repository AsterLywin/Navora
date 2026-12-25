package io.github.asterlywin.navora.sources.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Traversal smuggling (%2F) and control characters in source config. */
class NetworkFuzzTest {

    @Test
    fun `encoded slash traversal is refused`() {
        assertNull(NetworkUri.parse("navora-net://src1/a%2F..%2Fsecret.mp3"))
        assertNull(NetworkUri.parse("navora-net://src1/%2E%2E/secret.mp3"))
        assertNull(NetworkUri.parse("navora-net://src1/a%5Cb.mp3"))
    }

    @Test
    fun `control characters are stripped from config`() {
        val config = NetworkSourceConfig(
            id = "s", name = "n", kind = NetworkKind.FTP,
            host = "exa mple.com", port = 21,
            username = "user\r\nDELE /etc/passwd",
            basePath = "Music\u0000/x", useTls = false,
        ).sanitized()
        assertFalse(config.username.any { it < ' ' })
        assertFalse(config.host.any { it <= ' ' })
        assertFalse(config.basePath.any { it < ' ' })
    }
}
