package io.github.asterlywin.navora.core.settingsschema

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsButtonsFadeTest {
    @Test
    fun `fade button actions and recent destinations round trip`() {
        val settings = NavoraSettings(
            playPauseFadeMs = 750,
            volumeUpDoublePress = ButtonAction.NEXT,
            volumeDownDoublePress = ButtonAction.PREVIOUS,
            headsetSinglePress = ButtonAction.FAVORITE,
            headsetDoublePress = ButtonAction.SEEK_FORWARD,
            headsetTriplePress = ButtonAction.STOP,
            recentDestinations = listOf(
                "content://com.android.externalstorage.documents/tree/primary%3AMusic",
                "content://com.android.externalstorage.documents/tree/primary%3ADownload",
            ),
        )
        assertEquals(settings, NavoraSettings.fromMap(settings.toMap()))
    }

    @Test
    fun `legacy headset toggles off migrate to no action`() {
        val migrated = NavoraSettings.fromMap(
            mapOf(
                NavoraSettings.KEY_HEADSET_DOUBLE_NEXT to "false",
                NavoraSettings.KEY_HEADSET_TRIPLE_PRESS_PREV to "false",
            ),
        )
        assertEquals(ButtonAction.NONE, migrated.headsetDoublePress)
        assertEquals(ButtonAction.NONE, migrated.headsetTriplePress)
        // New keys win over legacy toggles.
        val explicit = NavoraSettings.fromMap(
            mapOf(
                NavoraSettings.KEY_HEADSET_DOUBLE_NEXT to "false",
                NavoraSettings.KEY_HEADSET_DOUBLE to "NEXT",
            ),
        )
        assertEquals(ButtonAction.NEXT, explicit.headsetDoublePress)
    }

    @Test
    fun `broken values fall back and clamp`() {
        val parsed = NavoraSettings.fromMap(
            mapOf(
                NavoraSettings.KEY_PLAY_PAUSE_FADE_MS to "99999",
                NavoraSettings.KEY_VOLUME_UP_DOUBLE to "BOGUS",
                NavoraSettings.KEY_RECENT_DESTINATIONS to "https://evil.example\ncontent://ok/tree",
            ),
        )
        assertEquals(3000, parsed.playPauseFadeMs)
        assertEquals(ButtonAction.NONE, parsed.volumeUpDoublePress)
        assertEquals(listOf("content://ok/tree"), parsed.recentDestinations)
    }
}
