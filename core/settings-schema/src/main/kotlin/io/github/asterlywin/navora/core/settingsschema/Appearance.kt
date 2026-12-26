package io.github.asterlywin.navora.core.settingsschema

import kotlin.math.max
import kotlin.math.min

/**
 * Batch E appearance logic (audit items 15/16): separate day/night themes,
 * whole-UI scale, forced phone/tablet layout, adaptive cover tint and the
 * customizable notification-button set. Everything here is pure so the
 * resolution rules are unit-tested without Android; Theme.kt / Surfaces.kt
 * only paint what this file decides.
 */

/** Force a phone or tablet layout, or follow the real window width. */
enum class LayoutForce { AUTO, PHONE, TABLET }

/** Extra notification actions the user can show/hide (transport is fixed). */
enum class NotificationButton { FAVORITE, STOP, SHUFFLE, REPEAT }

/** Which slot of the day/night pair is active right now. */
enum class ThemeSlot { DAY, NIGHT }

/**
 * The resolved appearance for one moment: which slot won, whether the
 * palette is dark, and which theme paints it. Exactly one of
 * [fileThemeId] / [readyTheme] is the painter (file wins when set).
 */
data class ThemeResolution(
    val slot: ThemeSlot,
    val dark: Boolean,
    val readyTheme: ReadyTheme,
    val fileThemeId: String?,
    /** True when the night schedule (not the mode) picked the slot. */
    val scheduleForced: Boolean,
)

object AppearanceLogic {

    const val UI_SCALE_MIN = 85
    const val UI_SCALE_MAX = 130

    /** Width at/above which AUTO counts as tablet (Material expanded-ish). */
    const val TABLET_MIN_WIDTH_DP = 600

    fun sanitizeUiScalePercent(percent: Int): Int =
        percent.coerceIn(UI_SCALE_MIN, UI_SCALE_MAX)

    /** Density multiplier for the whole UI (dp and sp both scale). */
    fun uiScaleFactor(percent: Int): Float =
        sanitizeUiScalePercent(percent) / 100f

    /** Effective tablet-ness for [force] at a window [widthDp] wide. */
    fun isTabletLayout(force: LayoutForce, widthDp: Int): Boolean = when (force) {
        LayoutForce.PHONE -> false
        LayoutForce.TABLET -> true
        LayoutForce.AUTO -> widthDp >= TABLET_MIN_WIDTH_DP
    }

    /**
     * Resolve the active theme.
     *
     * Slot choice: the night schedule, when it says night, always picks the
     * NIGHT slot — that is the schedule's whole point, and it now holds for
     * file themes and PORCELAIN too (before batch E both silently
     * neutralized the schedule). Otherwise the mode decides: DARK -> night
     * slot, LIGHT -> day slot, SYSTEM -> the system flag.
     *
     * Painter choice: with separate day/night themes on, each slot paints
     * its own file theme (when set) or ready theme. With it off, the legacy
     * single ready/file theme paints both slots — except that a
     * schedule-forced night still switches a light-pinned painter
     * (PORCELAIN or a light file theme, reported via [legacyFileThemeDark])
     * to the night ready theme, and the morning reverts. A dark legacy
     * painter is already night-appropriate and stays.
     *
     * [dark] is the palette darkness: a file theme carries its own, a
     * ready theme is dark exactly in the night slot unless it is
     * PORCELAIN (the always-light ready theme) — so picking PORCELAIN as
     * the explicit night theme is respected, not overridden.
     */
    fun resolveTheme(
        settings: NavoraSettings,
        systemDark: Boolean,
        nightNow: Boolean,
        /** Darkness of the legacy single file theme, null = none active. */
        legacyFileThemeDark: Boolean? = null,
        /** Darkness of the day-slot file theme, null = none set/found. */
        dayFileThemeDark: Boolean? = null,
        /** Darkness of the night-slot file theme, null = none set/found. */
        nightFileThemeDark: Boolean? = null,
    ): ThemeResolution {
        val scheduleForced = nightNow && settings.nightScheduleEnabled
        val slot = when {
            scheduleForced -> ThemeSlot.NIGHT
            settings.themeMode == ThemeMode.DARK -> ThemeSlot.NIGHT
            settings.themeMode == ThemeMode.LIGHT -> ThemeSlot.DAY
            systemDark -> ThemeSlot.NIGHT
            else -> ThemeSlot.DAY
        }
        if (settings.separateDayNightThemes) {
            val fileId = if (slot == ThemeSlot.NIGHT) {
                settings.nightFileThemeId
            } else {
                settings.dayFileThemeId
            }
            val fileDark = if (slot == ThemeSlot.NIGHT) {
                nightFileThemeDark
            } else {
                dayFileThemeDark
            }
            val ready = if (slot == ThemeSlot.NIGHT) {
                settings.nightReadyTheme
            } else {
                settings.dayReadyTheme
            }
            // A set-but-missing file theme (deleted/corrupt) falls back to
            // the slot's ready theme instead of painting nothing.
            val useFile = fileId != null && fileDark != null
            return ThemeResolution(
                slot = slot,
                dark = if (useFile) {
                    fileDark!!
                } else {
                    slot == ThemeSlot.NIGHT && ready != ReadyTheme.PORCELAIN
                },
                readyTheme = ready,
                fileThemeId = if (useFile) fileId else null,
                scheduleForced = scheduleForced,
            )
        }
        val legacyDark = legacyFileThemeDark
            ?: (settings.readyTheme != ReadyTheme.PORCELAIN && slot == ThemeSlot.NIGHT)
        if (scheduleForced && !legacyDark) {
            // Schedule night vs a light-pinned legacy theme: the schedule
            // wins for the night, the pinned theme returns in the morning.
            return ThemeResolution(
                slot = slot,
                dark = settings.nightReadyTheme != ReadyTheme.PORCELAIN,
                readyTheme = settings.nightReadyTheme,
                fileThemeId = null,
                scheduleForced = true,
            )
        }
        return ThemeResolution(
            slot = slot,
            dark = legacyDark,
            readyTheme = settings.readyTheme,
            fileThemeId = settings.activeFileThemeId
                ?.takeIf { legacyFileThemeDark != null },
            scheduleForced = scheduleForced,
        )
    }

    /** Notification buttons in their fixed display order, subset applied. */
    fun orderedNotificationButtons(
        selected: Set<NotificationButton>,
    ): List<NotificationButton> =
        NotificationButton.entries.filter { it in selected }

    fun encodeNotificationButtons(selected: Set<NotificationButton>): String =
        orderedNotificationButtons(selected).joinToString(",") { it.name }

    /** Tolerant: unknown names drop out; absent value = the old fixed pair. */
    fun decodeNotificationButtons(raw: String?): Set<NotificationButton> {
        if (raw == null) return DEFAULT_NOTIFICATION_BUTTONS
        if (raw.isBlank()) return emptySet()
        return raw.split(",").mapNotNull { name ->
            NotificationButton.entries.firstOrNull { it.name == name.trim() }
        }.toSet()
    }

    val DEFAULT_NOTIFICATION_BUTTONS: Set<NotificationButton> =
        setOf(NotificationButton.FAVORITE, NotificationButton.STOP)

    /**
     * Adaptive cover tint: the average of the sufficiently saturated,
     * mid-brightness pixels in [argbPixels] (a downscaled cover), pushed
     * to a lightness that stays readable as an accent on a dark or light
     * background. Null when the cover has no usable color (grayscale,
     * near-black/white art) — the theme then keeps its own accent.
     */
    fun coverTintArgb(argbPixels: IntArray, dark: Boolean): Long? {
        if (argbPixels.isEmpty()) return null
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        // Stride so a full-size bitmap passed by mistake stays cheap.
        val stride = max(1, argbPixels.size / 4096)
        var i = 0
        while (i < argbPixels.size) {
            val px = argbPixels[i]
            val a = (px ushr 24) and 0xFF
            if (a >= 128) {
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val hi = max(r, max(g, b))
                val lo = min(r, min(g, b))
                // Saturated enough to carry a hue, not clipped to black/white.
                if (hi - lo >= 36 && hi in 40..245) {
                    rSum += r
                    gSum += g
                    bSum += b
                    count++
                }
            }
            i += stride
        }
        if (count == 0L) return null
        var r = (rSum / count).toInt()
        var g = (gSum / count).toInt()
        var b = (bSum / count).toInt()
        // Normalize lightness: lift toward white on dark themes, deepen
        // toward black on light ones, keeping the hue ratios.
        val hi = max(r, max(g, b)).coerceAtLeast(1)
        val target = if (dark) 205 else 120
        if (dark && hi < target) {
            val f = target.toFloat() / hi
            r = min(255, (r * f).toInt())
            g = min(255, (g * f).toInt())
            b = min(255, (b * f).toInt())
        } else if (!dark && hi > target) {
            val f = target.toFloat() / hi
            r = (r * f).toInt()
            g = (g * f).toInt()
            b = (b * f).toInt()
        }
        // Final guard: a tint that ended up near-gray carries no identity.
        val spread = max(r, max(g, b)) - min(r, min(g, b))
        if (spread < 24) return null
        return (0xFFL shl 24) or (r.toLong() shl 16) or
            (g.toLong() shl 8) or b.toLong()
    }

    /** Blend [fg] over [bg] by [fgFraction] (0..1), both ARGB longs. */
    fun blendArgb(bg: Long, fg: Long, fgFraction: Float): Long {
        val f = fgFraction.coerceIn(0f, 1f)
        fun channel(shift: Int): Long {
            val b = (bg ushr shift) and 0xFF
            val g = (fg ushr shift) and 0xFF
            return (b + (g - b) * f).toLong().coerceIn(0, 255)
        }
        return (0xFFL shl 24) or (channel(16) shl 16) or
            (channel(8) shl 8) or channel(0)
    }

    /** Relative luminance 0..1 of an ARGB color (for contrast checks). */
    fun luminance(argb: Long): Double {
        fun lin(c: Long): Double {
            val v = c / 255.0
            return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * lin((argb ushr 16) and 0xFF) +
            0.7152 * lin((argb ushr 8) and 0xFF) +
            0.0722 * lin(argb and 0xFF)
    }
}
