package io.github.asterlywin.navora

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.ThemeMode

/**
 * Classic professional theme: black/navy surfaces in the dark, accent colour chosen by
 * the user (red by default). No turquoise, per Aster's recorded taste.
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
            onPrimary = Color.White,
            background = Color(0xFF0A0E17),
            onBackground = Color(0xFFE6E9F0),
            surface = Color(0xFF101625),
            onSurface = Color(0xFFE6E9F0),
            surfaceVariant = Color(0xFF1B2338),
            onSurfaceVariant = Color(0xFF9AA5B8),
            outline = Color(0xFF2A3550),
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            background = Color(0xFFF7F8FA),
            onBackground = Color(0xFF14181F),
            surface = Color.White,
            onSurface = Color(0xFF14181F),
            surfaceVariant = Color(0xFFE3E7EE),
            onSurfaceVariant = Color(0xFF4A5468),
            outline = Color(0xFFC3CAD6),
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
