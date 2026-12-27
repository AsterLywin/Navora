package io.github.asterlywin.navora.core.settingsschema

import io.github.asterlywin.navora.core.json.BoundedJson
import io.github.asterlywin.navora.core.json.asJsonObject
import io.github.asterlywin.navora.core.json.jsonBoolean
import io.github.asterlywin.navora.core.json.jsonLong
import io.github.asterlywin.navora.core.json.jsonString

/**
 * Navora's own open theme-file format (phase 7) — not the reference player's `.acsm`.
 * One JSON document, data only: colors, corner radius, font choice and text
 * scale. No code, no assets, no paths, so a hostile file can at worst be
 * refused. Validation is strict and bounded; anything corrupt, oversized or
 * from a newer format version is rejected with a typed error and the app
 * falls back to the default shadow-mask theme.
 *
 * Example:
 * {
 *   "format": "navora-theme", "version": 1,
 *   "name": "Midnight Silver", "author": "Aster", "dark": true,
 *   "colors": { "background": "#050607", "card": "#101214",
 *     "border": "#2A2E33", "text": "#F2F3F5", "textSecondary": "#9AA3AD",
 *     "accent": "#C7CDD6", "live": "#E11D2E" },
 *   "cornerRadiusDp": 6, "font": "SYSTEM", "textScalePercent": 100
 * }
 */
data class FileTheme(
    val name: String,
    val author: String = "",
    val dark: Boolean = true,
    /** ARGB colors. */
    val background: Long,
    val card: Long,
    val border: Long,
    val text: Long,
    val textSecondary: Long,
    val accent: Long,
    val live: Long,
    val cornerRadiusDp: Int = 6,
    val font: AppFont = AppFont.SYSTEM,
    val textScalePercent: Int = 100,
) {
    /** Stable id derived from the name; used as the installed-file name. */
    val id: String get() = slug(name)

    companion object {
        fun slug(name: String): String {
            val cleaned = name.lowercase()
                .map { if (it.isLetterOrDigit()) it else '-' }
                .joinToString("")
                .replace(Regex("-+"), "-")
                .trim('-')
                .take(48)
            return cleaned.ifEmpty { "theme" }
        }
    }
}

enum class ThemeFileError { CORRUPT, UNSUPPORTED_VERSION, TOO_LARGE, INVALID_COLORS }

sealed interface ThemeFileResult {
    data class Ok(val theme: FileTheme) : ThemeFileResult
    data class Failed(val error: ThemeFileError) : ThemeFileResult
}

object ThemeFileCodec {

    const val FORMAT: String = "navora-theme"
    const val VERSION: Int = 1
    const val MAX_BYTES: Int = 256 * 1024
    const val MAX_NAME_CHARS: Int = 64
    const val MAX_AUTHOR_CHARS: Int = 64
    const val MAX_INSTALLED: Int = 64

    private val colorRegex = Regex("""^#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?$""")

    fun encode(theme: FileTheme): String = buildString {
        append("{\n")
        append("  \"format\": ${BoundedJson.quote(FORMAT)},\n")
        append("  \"version\": $VERSION,\n")
        append("  \"name\": ${BoundedJson.quote(theme.name.take(MAX_NAME_CHARS))},\n")
        append("  \"author\": ${BoundedJson.quote(theme.author.take(MAX_AUTHOR_CHARS))},\n")
        append("  \"dark\": ${theme.dark},\n")
        append("  \"colors\": {\n")
        append("    \"background\": \"${hex(theme.background)}\",\n")
        append("    \"card\": \"${hex(theme.card)}\",\n")
        append("    \"border\": \"${hex(theme.border)}\",\n")
        append("    \"text\": \"${hex(theme.text)}\",\n")
        append("    \"textSecondary\": \"${hex(theme.textSecondary)}\",\n")
        append("    \"accent\": \"${hex(theme.accent)}\",\n")
        append("    \"live\": \"${hex(theme.live)}\"\n")
        append("  },\n")
        append("  \"cornerRadiusDp\": ${theme.cornerRadiusDp.coerceIn(0, 24)},\n")
        append("  \"font\": ${BoundedJson.quote(theme.font.name)},\n")
        append("  \"textScalePercent\": ${theme.textScalePercent.coerceIn(85, 130)}\n")
        append("}\n")
    }

    fun decode(text: String): ThemeFileResult {
        if (text.length > MAX_BYTES) return ThemeFileResult.Failed(ThemeFileError.TOO_LARGE)
        val root = when (val result = BoundedJson.parse(text, MAX_BYTES)) {
            is BoundedJson.Result.Ok -> result.value.asJsonObject()
            is BoundedJson.Result.TooLarge ->
                return ThemeFileResult.Failed(ThemeFileError.TOO_LARGE)
            BoundedJson.Result.Invalid ->
                return ThemeFileResult.Failed(ThemeFileError.CORRUPT)
        } ?: return ThemeFileResult.Failed(ThemeFileError.CORRUPT)

        if (root.jsonString("format") != FORMAT) {
            return ThemeFileResult.Failed(ThemeFileError.CORRUPT)
        }
        val version = root.jsonLong("version")
            ?: return ThemeFileResult.Failed(ThemeFileError.CORRUPT)
        if (version > VERSION) {
            return ThemeFileResult.Failed(ThemeFileError.UNSUPPORTED_VERSION)
        }
        if (version < 1) return ThemeFileResult.Failed(ThemeFileError.CORRUPT)

        val name = root.jsonString("name")?.trim()
            ?.takeIf { it.isNotEmpty() && it.length <= MAX_NAME_CHARS }
            ?: return ThemeFileResult.Failed(ThemeFileError.CORRUPT)
        val author = root.jsonString("author")?.trim()?.take(MAX_AUTHOR_CHARS) ?: ""
        val dark = root.jsonBoolean("dark") ?: true
        val colors = root["colors"].asJsonObject()
            ?: return ThemeFileResult.Failed(ThemeFileError.CORRUPT)

        fun color(key: String): Long? {
            val raw = colors.jsonString(key)?.trim() ?: return null
            if (!colorRegex.matches(raw)) return null
            val hexPart = raw.removePrefix("#")
            val value = hexPart.toLongOrNull(16) ?: return null
            return if (hexPart.length == 6) 0xFF000000L or value else value
        }

        val background = color("background")
        val card = color("card")
        val border = color("border")
        val textColor = color("text")
        val textSecondary = color("textSecondary")
        val accent = color("accent")
        val live = color("live")
        if (background == null || card == null || border == null || textColor == null ||
            textSecondary == null || accent == null || live == null
        ) {
            return ThemeFileResult.Failed(ThemeFileError.INVALID_COLORS)
        }
        // Readability guard: main text must contrast with the background, or
        // the theme would make the app unusable. Refuse, don't apply.
        // Alpha counts too: an 8-digit color with alpha ~0 passes the RGB
        // contrast check while rendering invisible text/background.
        if ((textColor ushr 24) < 0x80 || (background ushr 24) < 0x80 ||
            contrastRatio(textColor, background) < 3.0
        ) {
            return ThemeFileResult.Failed(ThemeFileError.INVALID_COLORS)
        }

        val corner = (root.jsonLong("cornerRadiusDp") ?: 6L).coerceIn(0L, 24L).toInt()
        val font = AppFont.entries.firstOrNull { it.name == root.jsonString("font") }
            ?: AppFont.SYSTEM
        val scale = (root.jsonLong("textScalePercent") ?: 100L).coerceIn(85L, 130L).toInt()

        return ThemeFileResult.Ok(
            FileTheme(
                name = name,
                author = author,
                dark = dark,
                background = background,
                card = card,
                border = border,
                text = textColor,
                textSecondary = textSecondary,
                accent = accent,
                live = live,
                cornerRadiusDp = corner,
                font = font,
                textScalePercent = scale,
            ),
        )
    }

    private fun hex(argb: Long): String = "#%06X".format(argb and 0xFFFFFFL)

    /** WCAG contrast ratio between two ARGB colors (alpha ignored). */
    internal fun contrastRatio(a: Long, b: Long): Double {
        fun luminance(argb: Long): Double {
            fun channel(value: Long): Double {
                val c = value / 255.0
                return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
            }
            val r = channel((argb shr 16) and 0xFF)
            val g = channel((argb shr 8) and 0xFF)
            val bl = channel(argb and 0xFF)
            return 0.2126 * r + 0.7152 * g + 0.0722 * bl
        }
        val la = luminance(a)
        val lb = luminance(b)
        val lighter = maxOf(la, lb)
        val darker = minOf(la, lb)
        return (lighter + 0.05) / (darker + 0.05)
    }
}
