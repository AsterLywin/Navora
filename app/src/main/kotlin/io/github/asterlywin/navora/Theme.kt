package io.github.asterlywin.navora

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.AppearanceLogic
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import io.github.asterlywin.navora.core.settingsschema.AppFont
import io.github.asterlywin.navora.core.settingsschema.LayoutForce
import io.github.asterlywin.navora.core.settingsschema.LayoutSkin
import io.github.asterlywin.navora.core.settingsschema.spec
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.ReadyTheme
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.ui.LocalIsTabletLayout
import io.github.asterlywin.navora.core.ui.LocalLayoutForce
import io.github.asterlywin.navora.core.ui.LocalLayoutSkin
import io.github.asterlywin.navora.core.ui.LocalLayoutSkinSpec
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.NightBoundary
import io.github.asterlywin.navora.core.ui.rememberNightBoundaryTick
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import java.time.LocalDateTime

/**
 * Shadow-mask identity (docs/IDENTITY-fa.md): deep black, cold silver, sharp
 * low-radius corners, flat cards. The user's accent choice still drives
 * `primary` (silver by default); mask-eye red is reserved for play and the
 * now-playing track and never becomes the general accent.
 */
/** A ready theme's palette; the identity theme is the approved default. */
private data class Palette(
    val background: Color,
    val card: Color,
    val border: Color,
    val text: Color,
    val textSecondary: Color,
    val silver: Color,
    val live: Color = NavoraIdentity.LiveRed,
)

private fun paletteForFileTheme(theme: FileTheme): Palette = Palette(
    background = Color(theme.background),
    card = Color(theme.card),
    border = Color(theme.border),
    text = Color(theme.text),
    textSecondary = Color(theme.textSecondary),
    silver = Color(theme.accent),
    live = Color(theme.live),
)

private fun paletteFor(readyTheme: ReadyTheme, dark: Boolean): Palette = when {
    // Day-slot (light) variants keep each ready theme's hue family, so a
    // separate day theme is visibly its own theme, not one shared light.
    !dark && readyTheme == ReadyTheme.MIDNIGHT -> Palette(
        background = Color(0xFFEDF1F8),
        card = Color(0xFFFFFFFF),
        border = Color(0xFFC3CFE2),
        text = Color(0xFF16233A),
        textSecondary = Color(0xFF5A6E8F),
        silver = Color(0xFF46618C),
    )
    !dark && readyTheme == ReadyTheme.CRIMSON -> Palette(
        background = Color(0xFFF8EDEF),
        card = Color(0xFFFFFFFF),
        border = Color(0xFFE2C4CB),
        text = Color(0xFF38161E),
        textSecondary = Color(0xFF8F5A66),
        silver = Color(0xFF9C4256),
    )
    !dark && readyTheme == ReadyTheme.GRAPHITE -> Palette(
        background = Color(0xFFEEEEEE),
        card = Color(0xFFFFFFFF),
        border = Color(0xFFC9CBCF),
        text = Color(0xFF1B1C1E),
        textSecondary = Color(0xFF66696E),
        silver = Color(0xFF55585E),
    )
    readyTheme == ReadyTheme.PORCELAIN || !dark -> Palette(
        background = NavoraIdentity.LightBackground,
        card = NavoraIdentity.LightCard,
        border = NavoraIdentity.LightBorder,
        text = NavoraIdentity.LightTextPrimary,
        textSecondary = NavoraIdentity.LightTextSecondary,
        silver = NavoraIdentity.LightSilver,
    )
    readyTheme == ReadyTheme.MIDNIGHT -> Palette(
        background = Color(0xFF060A14),
        card = Color(0xFF0D1524),
        border = Color(0xFF24334D),
        text = Color(0xFFEDF2FA),
        textSecondary = Color(0xFF93A5C4),
        silver = Color(0xFFB9C9E2),
    )
    readyTheme == ReadyTheme.CRIMSON -> Palette(
        background = Color(0xFF0D0507),
        card = Color(0xFF1A0B0F),
        border = Color(0xFF3D1A22),
        text = Color(0xFFF7ECEE),
        textSecondary = Color(0xFFB98E97),
        silver = Color(0xFFD8B7BE),
    )
    readyTheme == ReadyTheme.GRAPHITE -> Palette(
        background = Color(0xFF101112),
        card = Color(0xFF1B1C1E),
        border = Color(0xFF34363A),
        text = Color(0xFFF0F0F0),
        textSecondary = Color(0xFFA3A6AB),
        silver = Color(0xFFC9CCCF),
    )
    else -> Palette(
        background = NavoraIdentity.Background,
        card = NavoraIdentity.Card,
        border = NavoraIdentity.Border,
        text = NavoraIdentity.TextPrimary,
        textSecondary = NavoraIdentity.TextSecondary,
        silver = NavoraIdentity.Silver,
    )
}

@Composable
fun NavoraTheme(
    themeMode: ThemeMode,
    accent: AccentColor,
    readyTheme: ReadyTheme = ReadyTheme.SHADOW_MASK,
    fontChoice: AppFont = AppFont.SYSTEM,
    textScalePercent: Int = 100,
    /** Installed file theme (phase 7); when set it wins over the ready theme. */
    fileTheme: FileTheme? = null,
    /**
     * Night schedule: when enabled, the dark theme applies inside the
     * [nightStartHour]..[nightEndHour] window and flips live at the
     * boundary while the app is open (no polling; one delay to the next
     * boundary). Pass the user's base [themeMode] here, not a
     * pre-computed night override — the override is computed inside so
     * the end-of-night flip can revert to the base mode.
     */
    nightScheduleEnabled: Boolean = false,
    nightStartHour: Int = 22,
    nightEndHour: Int = 7,
    // Batch E (audit item 15): separate day/night themes. Each slot has
    // its own ready theme and optional file theme; the night schedule
    // picks the night slot even over a light file theme / PORCELAIN.
    separateDayNightThemes: Boolean = false,
    dayReadyTheme: ReadyTheme = ReadyTheme.PORCELAIN,
    nightReadyTheme: ReadyTheme = ReadyTheme.SHADOW_MASK,
    dayFileTheme: FileTheme? = null,
    nightFileTheme: FileTheme? = null,
    /** Tint accent + surfaces from the current cover (see [coverTintArgb]). */
    adaptiveCoverTint: Boolean = false,
    /** Dominant cover color from [dominantCoverTint]; null = no tint. */
    coverTintArgb: Long? = null,
    /** Whole-UI density scale percent, 85..130 (not just text). */
    uiScalePercent: Int = 100,
    /** Force phone/tablet layout; provided via LocalLayoutForce. */
    layoutForce: LayoutForce = LayoutForce.AUTO,
    /** Layout skin preset; provided via LocalLayoutSkin/Spec. */
    layoutSkin: LayoutSkin = LayoutSkin.CLASSIC,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    // Reading the tick in this scope recomposes the theme at each
    // night boundary (the tick value itself is only a trigger).
    val nightTick by rememberNightBoundaryTick(
        nightScheduleEnabled, nightStartHour, nightEndHour,
    )
    val nightNow = nightScheduleEnabled && nightTick >= 0 &&
        NightBoundary.isNightAt(
            LocalDateTime.now().hour, nightStartHour, nightEndHour,
        )
    // One pure resolver decides slot/painter/darkness (unit-tested in
    // settings-schema); this composable only paints its verdict.
    val resolution = AppearanceLogic.resolveTheme(
        settings = NavoraSettings(
            themeMode = themeMode,
            readyTheme = readyTheme,
            activeFileThemeId = fileTheme?.id,
            nightScheduleEnabled = nightScheduleEnabled,
            nightStartHour = nightStartHour,
            nightEndHour = nightEndHour,
            separateDayNightThemes = separateDayNightThemes,
            dayReadyTheme = dayReadyTheme,
            nightReadyTheme = nightReadyTheme,
            dayFileThemeId = dayFileTheme?.id,
            nightFileThemeId = nightFileTheme?.id,
        ),
        systemDark = systemDark,
        nightNow = nightNow,
        legacyFileThemeDark = fileTheme?.dark,
        dayFileThemeDark = dayFileTheme?.dark,
        nightFileThemeDark = nightFileTheme?.dark,
    )
    val dark = resolution.dark
    val activeFileTheme = when (resolution.fileThemeId) {
        null -> null
        dayFileTheme?.id -> dayFileTheme
        nightFileTheme?.id -> nightFileTheme
        else -> fileTheme
    }
    val basePalette = activeFileTheme?.let(::paletteForFileTheme)
        ?: paletteFor(resolution.readyTheme, dark)
    val tint = if (adaptiveCoverTint) coverTintArgb else null
    val palette = if (tint != null) {
        basePalette.copy(
            background = Color(
                AppearanceLogic.blendArgb(
                    basePalette.background.toArgb().toLong(), tint,
                    if (dark) 0.10f else 0.07f,
                ),
            ),
            card = Color(
                AppearanceLogic.blendArgb(
                    basePalette.card.toArgb().toLong(), tint,
                    if (dark) 0.14f else 0.09f,
                ),
            ),
        )
    } else {
        basePalette
    }
    val rawPrimary = tint?.let { Color(it) }
        ?: activeFileTheme?.let { Color(it.accent) }
        ?: Color(accent.argb)
    // Only a user theme/skin/accent change crossfades the palette
    // (250ms). The adaptive cover tint re-tints on every track
    // change; animating that kept eight color animations (and a
    // whole-tree recomposition per frame) running on each track
    // skip, so a tint-only change snaps. The key deliberately
    // excludes coverTintArgb; toggling adaptive tint itself is a
    // user change and stays in the key. Reduced motion still
    // means instant in both cases.
    val themeReducedMotion = rememberReducedMotion()
    val themeKey = listOf(
        themeMode, accent, readyTheme, activeFileTheme?.id, dark,
        separateDayNightThemes, dayReadyTheme, nightReadyTheme,
        dayFileTheme?.id, nightFileTheme?.id, layoutSkin,
        adaptiveCoverTint,
    )
    // Settled = the key the last crossfade finished for. While the
    // current key differs, the spec animates; once settled it drops
    // to 0 so later tint-only changes snap. Updating settled only
    // after the crossfade duration keeps the spec at 250ms for the
    // whole animation instead of cancelling it a frame in.
    var settledThemeKey by remember { mutableStateOf(themeKey) }
    LaunchedEffect(themeKey) {
        if (settledThemeKey != themeKey) {
            kotlinx.coroutines.delay(260)
            settledThemeKey = themeKey
        }
    }
    val crossfadeTheme = settledThemeKey != themeKey
    val paletteSpec = tween<Color>(
        if (themeReducedMotion || !crossfadeTheme) 0 else 250,
    )
    val animatedBackground by animateColorAsState(
        palette.background, paletteSpec, label = "themeBackground",
    )
    val animatedCard by animateColorAsState(
        palette.card, paletteSpec, label = "themeCard",
    )
    val animatedBorder by animateColorAsState(
        palette.border, paletteSpec, label = "themeBorder",
    )
    val animatedText by animateColorAsState(
        palette.text, paletteSpec, label = "themeText",
    )
    val animatedTextSecondary by animateColorAsState(
        palette.textSecondary, paletteSpec, label = "themeTextSecondary",
    )
    val animatedSilver by animateColorAsState(
        palette.silver, paletteSpec, label = "themeSilver",
    )
    val animatedLive by animateColorAsState(
        palette.live, paletteSpec, label = "themeLive",
    )
    val animatedPalette = Palette(
        background = animatedBackground,
        card = animatedCard,
        border = animatedBorder,
        text = animatedText,
        textSecondary = animatedTextSecondary,
        silver = animatedSilver,
        live = animatedLive,
    )
    val primary by animateColorAsState(
        rawPrimary, paletteSpec, label = "themePrimary",
    )
    val scheme = if (dark) {
        darkColorScheme(
            primary = primary,
            onPrimary = animatedPalette.background,
            primaryContainer = animatedPalette.card,
            onPrimaryContainer = animatedPalette.text,
            secondary = animatedPalette.silver,
            secondaryContainer = animatedPalette.border,
            onSecondaryContainer = animatedPalette.text,
            tertiary = animatedPalette.silver,
            tertiaryContainer = animatedPalette.card,
            onTertiaryContainer = animatedPalette.text,
            onSecondary = animatedPalette.background,
            background = animatedPalette.background,
            onBackground = animatedPalette.text,
            surface = animatedPalette.card,
            onSurface = animatedPalette.text,
            surfaceVariant = animatedPalette.card,
            onSurfaceVariant = animatedPalette.textSecondary,
            surfaceContainer = animatedPalette.card,
            surfaceContainerLow = animatedPalette.background,
            surfaceContainerHigh = animatedPalette.card,
            outline = animatedPalette.border,
            outlineVariant = animatedPalette.border,
            error = animatedPalette.live,
        )
    } else {
        lightColorScheme(
            primary = if (accent == AccentColor.SILVER) animatedPalette.silver else primary,
            onPrimary = Color.White,
            primaryContainer = animatedPalette.card,
            onPrimaryContainer = animatedPalette.text,
            secondary = animatedPalette.silver,
            secondaryContainer = animatedPalette.border,
            onSecondaryContainer = animatedPalette.text,
            tertiary = animatedPalette.silver,
            tertiaryContainer = animatedPalette.card,
            onTertiaryContainer = animatedPalette.text,
            onSecondary = Color.White,
            background = animatedPalette.background,
            onBackground = animatedPalette.text,
            surface = animatedPalette.card,
            onSurface = animatedPalette.text,
            surfaceVariant = animatedPalette.card,
            onSurfaceVariant = animatedPalette.textSecondary,
            surfaceContainer = animatedPalette.card,
            surfaceContainerLow = animatedPalette.background,
            surfaceContainerHigh = animatedPalette.card,
            outline = animatedPalette.border,
            outlineVariant = animatedPalette.border,
            error = animatedPalette.live,
        )
    }
    // Sharp, low-radius corners everywhere — nothing soft or round. A file
    // theme may widen them within its validated 0..24dp range; otherwise
    // the layout skin shapes them (CLASSIC = the shipped 8dp).
    val radius = activeFileTheme?.cornerRadiusDp?.coerceIn(0, 24)
        ?: layoutSkin.spec.cornerDp.toInt()
    val shapes = Shapes(
        extraSmall = RoundedCornerShape((radius / 2).dp),
        small = RoundedCornerShape(((radius * 3) / 4).dp),
        medium = RoundedCornerShape(radius.dp),
        large = RoundedCornerShape(radius.dp),
        extraLarge = RoundedCornerShape(radius.dp),
    )
    // Bold, tight headings; numbers/times use monospace at their call sites.
    val fontFamily = when (activeFileTheme?.font ?: fontChoice) {
        AppFont.SYSTEM -> FontFamily.Default
        AppFont.SANS -> FontFamily.SansSerif
        AppFont.SERIF -> FontFamily.Serif
        AppFont.MONOSPACE -> FontFamily.Monospace
    }
    val scale = (activeFileTheme?.textScalePercent ?: textScalePercent).coerceIn(85, 130) / 100f
    fun scaled(style: TextStyle): TextStyle = style.copy(
        fontFamily = if (style.fontFamily == FontFamily.Monospace) {
            FontFamily.Monospace
        } else {
            fontFamily
        },
        fontSize = style.fontSize * scale,
        lineHeight = style.lineHeight * scale,
    )
    val baseTypography = Typography(
        headlineSmall = TextStyle(
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            lineHeight = 30.sp,
            letterSpacing = (-0.5).sp,
        ),
        titleLarge = TextStyle(
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            letterSpacing = (-0.5).sp,
        ),
        titleMedium = TextStyle(
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            letterSpacing = (-0.25).sp,
        ),
        labelMedium = TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        ),
    )
    val typography = Typography(
        displayLarge = scaled(baseTypography.displayLarge),
        displayMedium = scaled(baseTypography.displayMedium),
        displaySmall = scaled(baseTypography.displaySmall),
        headlineLarge = scaled(baseTypography.headlineLarge),
        headlineMedium = scaled(baseTypography.headlineMedium),
        headlineSmall = scaled(baseTypography.headlineSmall),
        titleLarge = scaled(baseTypography.titleLarge),
        titleMedium = scaled(baseTypography.titleMedium),
        titleSmall = scaled(baseTypography.titleSmall),
        bodyLarge = scaled(baseTypography.bodyLarge),
        bodyMedium = scaled(baseTypography.bodyMedium),
        bodySmall = scaled(baseTypography.bodySmall),
        labelLarge = scaled(baseTypography.labelLarge),
        labelMedium = scaled(baseTypography.labelMedium),
        labelSmall = scaled(baseTypography.labelSmall),
    )
    // Widget/notification surfaces cannot read DataStore synchronously;
    // mirror the resolved accent where Surfaces.kt paints from, so the
    // widget follows the theme accent (custom widget colors still win).
    val context = LocalContext.current
    val primaryArgb = primary.toArgb()
    SideEffect {
        val prefs = context.getSharedPreferences("navora_widget", 0)
        if (prefs.getInt("theme_accent_argb", 0) != primaryArgb) {
            prefs.edit().putInt("theme_accent_argb", primaryArgb).apply()
        }
    }
    // Whole-UI scale: density multiplies, so every dp (and sp through it)
    // scales; the separate text-size setting still applies on top.
    val baseDensity = LocalDensity.current
    val scaledDensity = Density(
        density = baseDensity.density *
            AppearanceLogic.uiScaleFactor(uiScalePercent),
        fontScale = baseDensity.fontScale,
    )
    val widthDp = LocalConfiguration.current.screenWidthDp
    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalLayoutForce provides layoutForce,
        LocalLayoutSkin provides layoutSkin,
        LocalLayoutSkinSpec provides layoutSkin.spec,
        LocalIsTabletLayout provides
            AppearanceLogic.isTabletLayout(layoutForce, widthDp),
    ) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = shapes,
            typography = typography,
            content = content,
        )
    }
}

/**
 * Dominant tint of a cover [bitmap] for the adaptive theme, or null for
 * grayscale/near-black art. Downscales first; call off the main thread
 * for full-size covers. The host passes the result as `coverTintArgb`
 * (with `adaptiveCoverTint` from settings) and re-tints per track.
 */
fun dominantCoverTint(bitmap: Bitmap, dark: Boolean): Long? {
    val small = if (bitmap.width > 48 || bitmap.height > 48) {
        Bitmap.createScaledBitmap(bitmap, 48, 48, true)
    } else {
        bitmap
    }
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    if (small !== bitmap) small.recycle()
    return AppearanceLogic.coverTintArgb(pixels, dark)
}
