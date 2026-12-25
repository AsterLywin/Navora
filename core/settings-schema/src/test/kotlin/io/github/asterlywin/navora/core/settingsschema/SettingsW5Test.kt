package io.github.asterlywin.navora.core.settingsschema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsW5Test {
    @Test
    fun `w5 settings round trip through map with exact keys`() {
        // Every new field set away from its default.
        val settings = NavoraSettings(
            keepScreenOn = true,
            hideStatusBar = true,
            orientation = ScreenOrientation.LANDSCAPE,
            nightScheduleEnabled = true,
            nightStartHour = 21,
            nightEndHour = 6,
            scanOnMediaChange = false,
            skipShortTracksSeconds = 30,
            showHiddenFolders = true,
            playlistShowNumbers = true,
            askPlaylistName = false,
            autoBookmarkThresholdSeconds = 600,
            jumpBackAfterLongPause = true,
            pauseOnMute = true,
            playOnUnmute = true,
            headsetTriplePressPrev = false,
            userAgent = UserAgentChoice.BROWSER,
            autoCloseIdleMinutes = 45,
            importPlayImmediately = false,
            showLibraryInAuto = false,
            showFavoritesInAuto = false,
            showFoldersInAuto = false,
        )
        val map = settings.toMap()
        assertEquals("true", map["keep_screen_on"])
        assertEquals("true", map["hide_status_bar"])
        assertEquals("LANDSCAPE", map["orientation"])
        assertEquals("true", map["night_schedule_enabled"])
        assertEquals("21", map["night_start_hour"])
        assertEquals("6", map["night_end_hour"])
        assertEquals("false", map["scan_on_media_change"])
        assertEquals("30", map["skip_short_tracks_seconds"])
        assertEquals("true", map["show_hidden_folders"])
        assertEquals("true", map["playlist_show_numbers"])
        assertEquals("false", map["ask_playlist_name"])
        assertEquals("600", map["auto_bookmark_threshold_seconds"])
        assertEquals("true", map["jump_back_after_long_pause"])
        assertEquals("true", map["pause_on_mute"])
        assertEquals("true", map["play_on_unmute"])
        assertEquals("false", map["headset_triple_press_prev"])
        assertEquals("BROWSER", map["user_agent"])
        assertEquals("45", map["auto_close_idle_minutes"])
        assertEquals("false", map["import_play_immediately"])
        assertEquals("false", map["show_library_in_auto"])
        assertEquals("false", map["show_favorites_in_auto"])
        assertEquals("false", map["show_folders_in_auto"])
        assertEquals(settings, NavoraSettings.fromMap(map))

        // Defaults round trip too (PORTRAIT/NAVORA enum values included).
        val portrait = NavoraSettings(orientation = ScreenOrientation.PORTRAIT)
        assertEquals(portrait, NavoraSettings.fromMap(portrait.toMap()))
        assertEquals(NavoraSettings(), NavoraSettings.fromMap(NavoraSettings().toMap()))
    }

    @Test
    fun `old map without w5 keys yields w5 defaults`() {
        val old = NavoraSettings.fromMap(
            mapOf(
                NavoraSettings.KEY_THEME_MODE to "LIGHT",
                NavoraSettings.KEY_LANGUAGE to "PERSIAN",
            ),
        )
        val defaults = NavoraSettings()
        assertEquals(false, old.keepScreenOn)
        assertEquals(false, old.hideStatusBar)
        assertEquals(ScreenOrientation.SYSTEM, old.orientation)
        assertEquals(false, old.nightScheduleEnabled)
        assertEquals(22, old.nightStartHour)
        assertEquals(7, old.nightEndHour)
        assertEquals(true, old.scanOnMediaChange)
        assertEquals(0, old.skipShortTracksSeconds)
        assertEquals(false, old.showHiddenFolders)
        assertEquals(false, old.playlistShowNumbers)
        assertEquals(true, old.askPlaylistName)
        assertEquals(0, old.autoBookmarkThresholdSeconds)
        assertEquals(false, old.jumpBackAfterLongPause)
        assertEquals(false, old.pauseOnMute)
        assertEquals(false, old.playOnUnmute)
        assertEquals(true, old.headsetTriplePressPrev)
        assertEquals(UserAgentChoice.NAVORA, old.userAgent)
        assertEquals(0, old.autoCloseIdleMinutes)
        assertEquals(true, old.importPlayImmediately)
        assertEquals(true, old.showLibraryInAuto)
        assertEquals(true, old.showFavoritesInAuto)
        assertEquals(true, old.showFoldersInAuto)
        assertEquals(defaults.copy(themeMode = ThemeMode.LIGHT, language = AppLanguage.PERSIAN), old)
        // A completely empty map is exactly the defaults.
        assertEquals(defaults, NavoraSettings.fromMap(emptyMap()))
    }

    @Test
    fun `hostile w5 values clamp or fall back to defaults`() {
        val hostile = NavoraSettings.fromMap(
            mapOf(
                "keep_screen_on" to "yes",
                "hide_status_bar" to "1",
                "orientation" to "DIAGONAL",
                "night_schedule_enabled" to "maybe",
                "night_start_hour" to "99",
                "night_end_hour" to "-3",
                "scan_on_media_change" to "nope",
                "skip_short_tracks_seconds" to "99999",
                "show_hidden_folders" to "",
                "playlist_show_numbers" to "TRUE",
                "ask_playlist_name" to "0",
                "auto_bookmark_threshold_seconds" to "-50",
                "jump_back_after_long_pause" to "on",
                "pause_on_mute" to "off",
                "play_on_unmute" to "NaN",
                "headset_triple_press_prev" to "x",
                "user_agent" to "curl/8.0",
                "auto_close_idle_minutes" to "100000",
                "import_play_immediately" to "y",
                "show_library_in_auto" to "n",
                "show_favorites_in_auto" to " ",
                "show_folders_in_auto" to "2",
            ),
        )
        assertFalse(hostile.keepScreenOn)
        assertFalse(hostile.hideStatusBar)
        assertEquals(ScreenOrientation.SYSTEM, hostile.orientation)
        assertFalse(hostile.nightScheduleEnabled)
        assertEquals(23, hostile.nightStartHour)
        assertEquals(0, hostile.nightEndHour)
        assertTrue(hostile.scanOnMediaChange)
        assertEquals(120, hostile.skipShortTracksSeconds)
        assertFalse(hostile.showHiddenFolders)
        assertFalse(hostile.playlistShowNumbers)
        assertTrue(hostile.askPlaylistName)
        assertEquals(0, hostile.autoBookmarkThresholdSeconds)
        assertFalse(hostile.jumpBackAfterLongPause)
        assertFalse(hostile.pauseOnMute)
        assertFalse(hostile.playOnUnmute)
        assertTrue(hostile.headsetTriplePressPrev)
        assertEquals(UserAgentChoice.NAVORA, hostile.userAgent)
        assertEquals(240, hostile.autoCloseIdleMinutes)
        assertTrue(hostile.importPlayImmediately)
        assertTrue(hostile.showLibraryInAuto)
        assertTrue(hostile.showFavoritesInAuto)
        assertTrue(hostile.showFoldersInAuto)

        // Other clamp ends + non-numeric ints fall back to defaults.
        val other = NavoraSettings.fromMap(
            mapOf(
                "night_start_hour" to "abc",
                "night_end_hour" to "24",
                "skip_short_tracks_seconds" to "-1",
                "auto_bookmark_threshold_seconds" to "999999",
                "auto_close_idle_minutes" to "-10",
                "orientation" to "portrait",
                "user_agent" to "browser",
            ),
        )
        assertEquals(22, other.nightStartHour)
        assertEquals(23, other.nightEndHour)
        assertEquals(0, other.skipShortTracksSeconds)
        assertEquals(3600, other.autoBookmarkThresholdSeconds)
        assertEquals(0, other.autoCloseIdleMinutes)
        // Enum names are case-sensitive, like the existing fields.
        assertEquals(ScreenOrientation.SYSTEM, other.orientation)
        assertEquals(UserAgentChoice.NAVORA, other.userAgent)
    }

    @Test
    fun `night schedule wraps past midnight with exclusive end`() {
        val night = NavoraSettings(
            nightScheduleEnabled = true,
            nightStartHour = 22,
            nightEndHour = 7,
        )
        assertFalse(night.isNightAt(21))
        assertTrue(night.isNightAt(22))
        assertTrue(night.isNightAt(23))
        assertTrue(night.isNightAt(0))
        assertTrue(night.isNightAt(6))
        assertFalse(night.isNightAt(7))
        assertFalse(night.isNightAt(12))

        // Non-wrapping range.
        val early = NavoraSettings(
            nightScheduleEnabled = true,
            nightStartHour = 1,
            nightEndHour = 5,
        )
        assertFalse(early.isNightAt(0))
        assertTrue(early.isNightAt(1))
        assertTrue(early.isNightAt(4))
        assertFalse(early.isNightAt(5))

        // Disabled schedule is never night, even inside the range.
        val disabled = night.copy(nightScheduleEnabled = false)
        for (hour in 0..23) assertFalse(disabled.isNightAt(hour))

        // Start == end is never night.
        val empty = NavoraSettings(
            nightScheduleEnabled = true,
            nightStartHour = 22,
            nightEndHour = 22,
        )
        for (hour in 0..23) assertFalse(empty.isNightAt(hour))
    }
}
