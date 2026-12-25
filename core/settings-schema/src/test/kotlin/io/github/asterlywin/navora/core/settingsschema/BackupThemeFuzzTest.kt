package io.github.asterlywin.navora.core.settingsschema

import io.github.asterlywin.navora.core.model.BackupPlaylist
import io.github.asterlywin.navora.core.model.BackupTrackRef
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.model.PlaylistKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Backup checksum compatibility + theme alpha guard. */
class BackupThemeFuzzTest {

    @Test
    fun `backup with persian emoji and lone surrogate round trips`() {
        val ref = BackupTrackRef(
            uri = "content://x/1",
            title = "آهنگ 🎧 \uD800 تنها",
            artist = "خواننده",
            album = "آلبوم",
            durationMs = 1_000,
        )
        val backup = NavoraBackup(
            createdAtMs = 1L,
            settings = emptyMap(),
            playlists = listOf(
                BackupPlaylist("پلی‌لیست", 2L, PlaylistKind.MANUAL, false, null, listOf(ref)),
            ),
            trackData = emptyList(),
            bookmarks = emptyList(),
        )
        val encoded = BackupCodec.encodeBackup(backup)
        val decoded = BackupCodec.decodeBackup(encoded)
        assertTrue(decoded is BackupResult.Ok)
        assertEquals(
            "آهنگ 🎧 \uD800 تنها",
            (decoded as BackupResult.Ok).value.playlists[0].tracks[0].title,
        )
        // Tampering with content must break the checksum.
        val tampered = encoded.replace("خواننده", "دیگری")
        assertTrue(BackupCodec.decodeBackup(tampered) is BackupResult.Failed)
    }

    @Test
    fun `near transparent theme text is refused`() {
        val theme = FileTheme(
            name = "Ghost", author = "x", dark = true,
            background = 0xFF000000, card = 0xFF101214, border = 0xFF2A2E33,
            text = 0x01FFFFFF, textSecondary = 0xFF9AA3AD,
            accent = 0xFFC7CDD6, live = 0xFFE11D2E,
            cornerRadiusDp = 6, font = AppFont.SANS, textScalePercent = 100,
        )
        val json = ThemeFileCodec.encode(theme).replace("#FFFFFF", "#01FFFFFF")
        val result = ThemeFileCodec.decode(json)
        assertEquals(
            ThemeFileResult.Failed(ThemeFileError.INVALID_COLORS),
            result,
        )
    }
}
