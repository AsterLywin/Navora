package io.github.asterlywin.navora.core.settingsschema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsPhase6Test {
    @Test
    fun `phase 6 stream settings round trip and hostile values clamp`() {
        val settings = NavoraSettings(
            streamBufferSeconds = 45,
            streamReconnect = false,
            streamReconnectAttempts = 9,
            networkTimeoutSeconds = 30,
        )
        assertEquals(settings, NavoraSettings.fromMap(settings.toMap()))

        val hostile = NavoraSettings.fromMap(
            mapOf(
                NavoraSettings.KEY_STREAM_BUFFER to "99999",
                NavoraSettings.KEY_STREAM_RECONNECT to "maybe",
                NavoraSettings.KEY_STREAM_RECONNECT_ATTEMPTS to "-5",
                NavoraSettings.KEY_NETWORK_TIMEOUT to "NaN",
            ),
        )
        assertEquals(120, hostile.streamBufferSeconds)
        assertTrue(hostile.streamReconnect)
        assertEquals(0, hostile.streamReconnectAttempts)
        assertEquals(15, hostile.networkTimeoutSeconds)
    }

    @Test
    fun `settings map never carries credentials`() {
        val keys = NavoraSettings().toMap().keys
        assertTrue(keys.none { it.contains("password", ignoreCase = true) })
        assertTrue(keys.none { it.contains("credential", ignoreCase = true) })
        assertTrue(keys.none { it.contains("username", ignoreCase = true) })
    }
}
