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
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.ui.NavoraIdentity

/**
 * Shadow-mask identity (docs/IDENTITY-fa.md): deep black, cold silver, sharp
 * low-radius corners, flat cards. The user's accent choice still drives
 * `primary` (silver by default); mask-eye red is reserved for play and the
 * now-playing track and never becomes the general accent.
 */
@Composable
fun NavoraTheme(
    themeMode: ThemeMode,
    accent: AccentColor,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val primary = Color(accent.argb)
    val scheme = if (dark) {
        darkColorScheme(
            primary = primary,
            onPrimary = NavoraIdentity.Background,
            primaryContainer = NavoraIdentity.Card,
            onPrimaryContainer = NavoraIdentity.TextPrimary,
            secondary = NavoraIdentity.Silver,
            onSecondary = NavoraIdentity.Background,
            background = NavoraIdentity.Background,
            onBackground = NavoraIdentity.TextPrimary,
            surface = NavoraIdentity.Card,
            onSurface = NavoraIdentity.TextPrimary,
            surfaceVariant = NavoraIdentity.Card,
            onSurfaceVariant = NavoraIdentity.TextSecondary,
            surfaceContainer = NavoraIdentity.Card,
            surfaceContainerLow = NavoraIdentity.Background,
            surfaceContainerHigh = NavoraIdentity.Card,
            outline = NavoraIdentity.Border,
            outlineVariant = NavoraIdentity.Border,
            error = NavoraIdentity.LiveRed,
        )
    } else {
        lightColorScheme(
            primary = if (accent == AccentColor.SILVER) {
                NavoraIdentity.LightSilver
            } else {
                primary
            },
            onPrimary = Color.White,
            primaryContainer = NavoraIdentity.LightCard,
            onPrimaryContainer = NavoraIdentity.LightTextPrimary,
            secondary = NavoraIdentity.LightSilver,
            onSecondary = Color.White,
            background = NavoraIdentity.LightBackground,
            onBackground = NavoraIdentity.LightTextPrimary,
            surface = NavoraIdentity.LightCard,
            onSurface = NavoraIdentity.LightTextPrimary,
            surfaceVariant = NavoraIdentity.LightCard,
            onSurfaceVariant = NavoraIdentity.LightTextSecondary,
            surfaceContainer = NavoraIdentity.LightCard,
            surfaceContainerLow = NavoraIdentity.LightBackground,
            surfaceContainerHigh = NavoraIdentity.LightCard,
            outline = NavoraIdentity.LightBorder,
            outlineVariant = NavoraIdentity.LightBorder,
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
    val typography = Typography(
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
    MaterialTheme(colorScheme = scheme, shapes = shapes, typography = typography, content = content)
}
