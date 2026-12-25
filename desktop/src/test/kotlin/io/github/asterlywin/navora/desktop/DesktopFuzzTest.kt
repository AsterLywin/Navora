package io.github.asterlywin.navora.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Playlist file names: Windows reserved names and trailing dots. */
class DesktopFuzzTest {

    @Test
    fun `reserved device names are made safe`() {
        assertEquals("CON-playlist", DesktopStore.safeFileName("CON"))
        assertEquals("nul-playlist", DesktopStore.safeFileName("nul"))
        assertEquals("COM1-playlist", DesktopStore.safeFileName("COM1"))
    }

    @Test
    fun `trailing dots and spaces are trimmed`() {
        assertFalse(DesktopStore.safeFileName("my list...").endsWith("."))
        assertFalse(DesktopStore.safeFileName("a".repeat(79) + " .").endsWith("."))
        assertEquals("playlist", DesktopStore.safeFileName("..."))
    }
}
