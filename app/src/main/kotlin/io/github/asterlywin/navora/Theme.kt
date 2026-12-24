package io.github.asterlywin.navora

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.AppFont
import io.github.asterlywin.navora.core.settingsschema.ReadyTheme
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.ui.NavoraIdentity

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
)

private fun paletteFor(readyTheme: ReadyTheme, dark: Boolean): Palette = when {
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
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    } && readyTheme != ReadyTheme.PORCELAIN
    val palette = paletteFor(readyTheme, dark)
    val primary = Color(accent.argb)
    val scheme = if (dark) {
        darkColorScheme(
            primary = primary,
            onPrimary = palette.background,
            primaryContainer = palette.card,
            onPrimaryContainer = palette.text,
            secondary = palette.silver,
            onSecondary = palette.background,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.card,
            onSurface = palette.text,
            surfaceVariant = palette.card,
            onSurfaceVariant = palette.textSecondary,
            surfaceContainer = palette.card,
            surfaceContainerLow = palette.background,
            surfaceContainerHigh = palette.card,
            outline = palette.border,
            outlineVariant = palette.border,
            error = NavoraIdentity.LiveRed,
        )
    } else {
        lightColorScheme(
            primary = if (accent == AccentColor.SILVER) palette.silver else primary,
            onPrimary = Color.White,
            primaryContainer = palette.card,
            onPrimaryContainer = palette.text,
            secondary = palette.silver,
            onSecondary = Color.White,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.card,
            onSurface = palette.text,
            surfaceVariant = palette.card,
            onSurfaceVariant = palette.textSecondary,
            surfaceContainer = palette.card,
            surfaceContainerLow = palette.background,
            surfaceContainerHigh = palette.card,
            outline = palette.border,
            outlineVariant = palette.border,
            error = NavoraIdentity.LiveRed,
        )
    }
    // Sharp, low-radius corners everywhere — nothing soft or round.
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(4.dp),
        small = RoundedCornerShape(6.dp),
        medium = RoundedCornerShape(8.dp),
        large = RoundedCornerShape(8.dp),
        extraLarge = RoundedCornerShape(8.dp),
    )
    // Bold, tight headings; numbers/times use monospace at their call sites.
    val fontFamily = when (fontChoice) {
        AppFont.SYSTEM -> FontFamily.Default
        AppFont.SANS -> FontFamily.SansSerif
        AppFont.SERIF -> FontFamily.Serif
        AppFont.MONOSPACE -> FontFamily.Monospace
    }
    val scale = textScalePercent.coerceIn(85, 130) / 100f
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
    MaterialTheme(colorScheme = scheme, shapes = shapes, typography = typography, content = content)
}
