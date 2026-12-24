package io.github.asterlywin.navora.core.settingsschema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsPhase4Test {
    @Test
    fun `phase 4 settings round trip and hostile values fall back`() {
        val settings = NavoraSettings(
            safRoots = listOf("content://tree/primary%3AMusic", "content://tree/sd%3AAudio"),
            autoScanSaf = false,
            scanSubfolders = false,
            preferSidecarLyrics = false,
            showLyrics = false,
        )
        assertEquals(settings, NavoraSettings.fromMap(settings.toMap()))

        val hostile = NavoraSettings.fromMap(
            mapOf(
                NavoraSettings.KEY_SAF_ROOTS to "https://evil.example/x\ncontent://ok/tree\n\ncontent://ok/tree",
                NavoraSettings.KEY_AUTO_SCAN_SAF to "maybe",
            ),
        )
        assertEquals(listOf("content://ok/tree"), hostile.safRoots)
        assertTrue(hostile.autoScanSaf)
        assertFalse(NavoraSettings().safRoots.isNotEmpty())
    }
}
