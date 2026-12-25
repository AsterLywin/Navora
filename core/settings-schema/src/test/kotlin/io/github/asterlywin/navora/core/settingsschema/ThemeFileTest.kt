package io.github.asterlywin.navora.core.settingsschema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeFileTest {

    private val theme = FileTheme(
        name = "Midnight Silver",
        author = "Aster",
        dark = true,
        background = 0xFF050607,
        card = 0xFF101214,
        border = 0xFF2A2E33,
        text = 0xFFF2F3F5,
        textSecondary = 0xFF9AA3AD,
        accent = 0xFFC7CDD6,
        live = 0xFFE11D2E,
        cornerRadiusDp = 6,
        font = AppFont.SANS,
        textScalePercent = 110,
    )

    @Test
    fun `round trip preserves the theme`() {
        val decoded = ThemeFileCodec.decode(ThemeFileCodec.encode(theme))
        assertEquals(ThemeFileResult.Ok(theme), decoded)
        assertEquals("midnight-silver", theme.id)
    }

    @Test
    fun `hostile and corrupt files are refused`() {
        fun error(text: String) =
            (ThemeFileCodec.decode(text) as? ThemeFileResult.Failed)?.error

        assertEquals(ThemeFileError.CORRUPT, error("not json"))
        assertEquals(ThemeFileError.CORRUPT, error("{}"))
        assertEquals(
            ThemeFileError.CORRUPT,
            error("""{"format":"other","version":1,"name":"x","colors":{}}"""),
        )
        assertEquals(
            ThemeFileError.UNSUPPORTED_VERSION,
            error(
                ThemeFileCodec.encode(theme).replace("\"version\": 1", "\"version\": 99"),
            ),
        )
        assertEquals(
            ThemeFileError.TOO_LARGE,
            error("x".repeat(ThemeFileCodec.MAX_BYTES + 1)),
        )
        // Path traversal in the name cannot escape: id is a slug.
        val evil = theme.copy(name = "../../etc/passwd")
        val decoded = ThemeFileCodec.decode(ThemeFileCodec.encode(evil))
        assertTrue(decoded is ThemeFileResult.Ok)
        assertEquals("etc-passwd", (decoded as ThemeFileResult.Ok).theme.id)
        // Duplicate keys refused by the bounded parser.
        assertEquals(
            ThemeFileError.CORRUPT,
            error("""{"format":"navora-theme","format":"navora-theme"}"""),
        )
    }

    @Test
    fun `invalid and unreadable colors are refused`() {
        fun error(text: String) =
            (ThemeFileCodec.decode(text) as? ThemeFileResult.Failed)?.error

        assertEquals(
            ThemeFileError.INVALID_COLORS,
            error(ThemeFileCodec.encode(theme).replace("#050607", "red")),
        )
        assertEquals(
            ThemeFileError.INVALID_COLORS,
            error(ThemeFileCodec.encode(theme).replace("#050607", "#12")),
        )
        // White text on white background: unreadable, refused.
        val unreadable = theme.copy(background = 0xFFFFFFFF, text = 0xFFFFFFFF)
        assertEquals(
            ThemeFileError.INVALID_COLORS,
            error(ThemeFileCodec.encode(unreadable)),
        )
    }

    @Test
    fun `out of range values are clamped not trusted`() {
        val wild = ThemeFileCodec.encode(theme)
            .replace("\"cornerRadiusDp\": 6", "\"cornerRadiusDp\": 9999")
            .replace("\"textScalePercent\": 110", "\"textScalePercent\": 500")
        val decoded = ThemeFileCodec.decode(wild) as ThemeFileResult.Ok
        assertEquals(24, decoded.theme.cornerRadiusDp)
        assertEquals(130, decoded.theme.textScalePercent)
    }

    @Test
    fun `phase 7 settings round trip and hostile values fall back`() {
        val settings = NavoraSettings(
            onlineLyricsAuto = true,
            wordByWordLyrics = false,
            updateCheckOnStart = true,
            activeFileThemeId = "midnight-silver",
        )
        assertEquals(settings, NavoraSettings.fromMap(settings.toMap()))

        val hostile = NavoraSettings.fromMap(
            mapOf(
                NavoraSettings.KEY_ACTIVE_FILE_THEME to "../../etc/passwd",
                NavoraSettings.KEY_ONLINE_LYRICS_AUTO to "yes",
            ),
        )
        assertNull(hostile.activeFileThemeId)
        assertEquals(false, hostile.onlineLyricsAuto)
    }
}
