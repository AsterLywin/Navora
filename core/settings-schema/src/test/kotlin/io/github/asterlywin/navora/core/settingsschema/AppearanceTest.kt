package io.github.asterlywin.navora.core.settingsschema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Batch E: day/night resolve, UI scale, layout force, tint, notif buttons. */
class AppearanceTest {

    private fun resolve(
        settings: NavoraSettings,
        systemDark: Boolean = false,
        nightNow: Boolean = false,
        legacyDark: Boolean? = null,
        dayDark: Boolean? = null,
        nightDark: Boolean? = null,
    ) = AppearanceLogic.resolveTheme(
        settings, systemDark, nightNow, legacyDark, dayDark, nightDark,
    )

    @Test
    fun separateSlotsPaintTheirOwnReadyThemes() {
        val s = NavoraSettings(
            separateDayNightThemes = true,
            dayReadyTheme = ReadyTheme.PORCELAIN,
            nightReadyTheme = ReadyTheme.MIDNIGHT,
            themeMode = ThemeMode.SYSTEM,
        )
        val day = resolve(s, systemDark = false)
        assertEquals(ThemeSlot.DAY, day.slot)
        assertEquals(ReadyTheme.PORCELAIN, day.readyTheme)
        assertFalse(day.dark)
        val night = resolve(s, systemDark = true)
        assertEquals(ThemeSlot.NIGHT, night.slot)
        assertEquals(ReadyTheme.MIDNIGHT, night.readyTheme)
        assertTrue(night.dark)
    }

    @Test
    fun nightScheduleForcesNightSlotOverLightModeAndFileTheme() {
        val s = NavoraSettings(
            separateDayNightThemes = true,
            themeMode = ThemeMode.LIGHT,
            nightScheduleEnabled = true,
            dayFileThemeId = "day-file",
            nightFileThemeId = "night-file",
            nightReadyTheme = ReadyTheme.CRIMSON,
        )
        val r = resolve(s, nightNow = true, dayDark = false, nightDark = true)
        assertEquals(ThemeSlot.NIGHT, r.slot)
        assertTrue(r.scheduleForced)
        assertEquals("night-file", r.fileThemeId)
        assertTrue(r.dark)
        // Morning reverts to the day slot's file theme.
        val morning = resolve(s, nightNow = false, dayDark = false, nightDark = true)
        assertEquals("day-file", morning.fileThemeId)
        assertFalse(morning.dark)
    }

    @Test
    fun missingSlotFileThemeFallsBackToReadyTheme() {
        val s = NavoraSettings(
            separateDayNightThemes = true,
            themeMode = ThemeMode.DARK,
            nightFileThemeId = "deleted-theme",
            nightReadyTheme = ReadyTheme.GRAPHITE,
        )
        val r = resolve(s, nightDark = null)
        assertNull(r.fileThemeId)
        assertEquals(ReadyTheme.GRAPHITE, r.readyTheme)
        assertTrue(r.dark)
    }

    @Test
    fun porcelainAsExplicitNightThemeIsRespected() {
        val s = NavoraSettings(
            separateDayNightThemes = true,
            themeMode = ThemeMode.DARK,
            nightReadyTheme = ReadyTheme.PORCELAIN,
        )
        val r = resolve(s)
        assertEquals(ThemeSlot.NIGHT, r.slot)
        assertFalse(r.dark)
    }

    @Test
    fun legacyPorcelainNoLongerNeutralizesNightSchedule() {
        val s = NavoraSettings(
            readyTheme = ReadyTheme.PORCELAIN,
            nightReadyTheme = ReadyTheme.SHADOW_MASK,
            themeMode = ThemeMode.LIGHT,
            nightScheduleEnabled = true,
        )
        val night = resolve(s, nightNow = true)
        assertTrue(night.dark)
        assertEquals(ReadyTheme.SHADOW_MASK, night.readyTheme)
        val day = resolve(s, nightNow = false)
        assertFalse(day.dark)
        assertEquals(ReadyTheme.PORCELAIN, day.readyTheme)
    }

    @Test
    fun legacyLightFileThemeYieldsToScheduleButDarkOneStays() {
        val s = NavoraSettings(
            activeFileThemeId = "my-theme",
            themeMode = ThemeMode.LIGHT,
            nightScheduleEnabled = true,
            nightReadyTheme = ReadyTheme.MIDNIGHT,
        )
        val lightFile = resolve(s, nightNow = true, legacyDark = false)
        assertNull(lightFile.fileThemeId)
        assertEquals(ReadyTheme.MIDNIGHT, lightFile.readyTheme)
        val darkFile = resolve(s, nightNow = true, legacyDark = true)
        assertEquals("my-theme", darkFile.fileThemeId)
        assertTrue(darkFile.dark)
    }

    @Test
    fun uiScaleClampsAndLayoutForceWins() {
        assertEquals(85, AppearanceLogic.sanitizeUiScalePercent(10))
        assertEquals(130, AppearanceLogic.sanitizeUiScalePercent(400))
        assertEquals(1.15f, AppearanceLogic.uiScaleFactor(115), 0.001f)
        assertFalse(AppearanceLogic.isTabletLayout(LayoutForce.PHONE, 1200))
        assertTrue(AppearanceLogic.isTabletLayout(LayoutForce.TABLET, 360))
        assertTrue(AppearanceLogic.isTabletLayout(LayoutForce.AUTO, 600))
        assertFalse(AppearanceLogic.isTabletLayout(LayoutForce.AUTO, 599))
    }

    @Test
    fun notificationButtonsRoundTripAndDefault() {
        val selected = setOf(NotificationButton.REPEAT, NotificationButton.FAVORITE)
        assertEquals(
            listOf(NotificationButton.FAVORITE, NotificationButton.REPEAT),
            AppearanceLogic.orderedNotificationButtons(selected),
        )
        assertEquals(
            selected,
            AppearanceLogic.decodeNotificationButtons(
                AppearanceLogic.encodeNotificationButtons(selected),
            ),
        )
        assertEquals(
            AppearanceLogic.DEFAULT_NOTIFICATION_BUTTONS,
            AppearanceLogic.decodeNotificationButtons(null),
        )
        assertEquals(emptySet<NotificationButton>(), AppearanceLogic.decodeNotificationButtons(""))
        assertEquals(
            setOf(NotificationButton.STOP),
            AppearanceLogic.decodeNotificationButtons("STOP,BOGUS"),
        )
    }

    @Test
    fun coverTintPicksSaturatedColorAndRejectsGray() {
        val red = IntArray(64) { 0xFFB02020.toInt() }
        val tint = AppearanceLogic.coverTintArgb(red, dark = true)
        assertTrue(tint != null)
        // Lifted for a dark background, still red-dominant.
        val r = (tint!! ushr 16) and 0xFF
        val g = (tint ushr 8) and 0xFF
        assertTrue(r > 150 && r > g + 60)
        val gray = IntArray(64) { 0xFF808080.toInt() }
        assertNull(AppearanceLogic.coverTintArgb(gray, dark = true))
        assertNull(AppearanceLogic.coverTintArgb(IntArray(0), dark = false))
        val lightTint = AppearanceLogic.coverTintArgb(red, dark = false)
        assertTrue(lightTint != null)
        assertTrue(
            AppearanceLogic.luminance(lightTint!!) <
                AppearanceLogic.luminance(tint),
        )
    }

    @Test
    fun settingsRoundTripAppearanceFields() {
        val s = NavoraSettings(
            separateDayNightThemes = true,
            dayReadyTheme = ReadyTheme.GRAPHITE,
            nightReadyTheme = ReadyTheme.CRIMSON,
            dayFileThemeId = "day-one",
            nightFileThemeId = "night-one",
            adaptiveCoverTint = true,
            uiScalePercent = 115,
            layoutForce = LayoutForce.TABLET,
            notificationButtons = setOf(NotificationButton.SHUFFLE),
        )
        val back = NavoraSettings.fromMap(s.toMap())
        assertEquals(s.separateDayNightThemes, back.separateDayNightThemes)
        assertEquals(s.dayReadyTheme, back.dayReadyTheme)
        assertEquals(s.nightReadyTheme, back.nightReadyTheme)
        assertEquals(s.dayFileThemeId, back.dayFileThemeId)
        assertEquals(s.nightFileThemeId, back.nightFileThemeId)
        assertEquals(s.adaptiveCoverTint, back.adaptiveCoverTint)
        assertEquals(115, back.uiScalePercent)
        assertEquals(LayoutForce.TABLET, back.layoutForce)
        assertEquals(s.notificationButtons, back.notificationButtons)
        // Hostile values fall back, never crash.
        val hostile = NavoraSettings.fromMap(
            mapOf(
                NavoraSettings.KEY_UI_SCALE to "9999",
                NavoraSettings.KEY_DAY_FILE_THEME to "../etc/passwd",
                NavoraSettings.KEY_LAYOUT_FORCE to "WATCH",
            ),
        )
        assertEquals(130, hostile.uiScalePercent)
        assertNull(hostile.dayFileThemeId)
        assertEquals(LayoutForce.AUTO, hostile.layoutForce)
    }
}
