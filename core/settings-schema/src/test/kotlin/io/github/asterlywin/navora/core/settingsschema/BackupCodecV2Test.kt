package io.github.asterlywin.navora.core.settingsschema

import io.github.asterlywin.navora.core.model.BackupFileTheme
import io.github.asterlywin.navora.core.model.BackupNetworkSource
import io.github.asterlywin.navora.core.model.BackupPlaylist
import io.github.asterlywin.navora.core.model.BackupQueue
import io.github.asterlywin.navora.core.model.BackupRadioStation
import io.github.asterlywin.navora.core.model.BackupTrackRef
import io.github.asterlywin.navora.core.model.BackupWidgetConfig
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.model.PlaylistKind
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.model.ProxyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Backup format v2: every migration section round-trips, v1 files still
 * restore (sections not carried), and no credential can ride along.
 */
class BackupCodecV2Test {

    private val ref = BackupTrackRef(
        uri = "navora-net://src-1/music/a.mp3",
        title = "آهنگ",
        artist = "خواننده",
        album = "آلبوم",
        durationMs = 180_000,
    )

    private fun fullBackup() = NavoraBackup(
        createdAtMs = 1_700_000_000_000,
        settings = NavoraSettings(
            activeFileThemeId = "midnight-silver",
            sleepTimerMinutes = 45,
            safRoots = listOf("content://com.android.externalstorage.documents/tree/primary%3AMusic"),
        ).toMap(),
        playlists = listOf(
            BackupPlaylist(
                name = "شب", createdAtMs = 10, kind = PlaylistKind.MANUAL,
                autoUpdate = true, rules = null, tracks = listOf(ref),
                modifiedAtMs = 999, shuffle = true,
            ),
        ),
        trackData = emptyList(),
        bookmarks = emptyList(),
        networkSources = listOf(
            BackupNetworkSource(
                id = "src-1", name = "خانه", kind = "WEBDAV",
                host = "nas.local", port = 443, username = "aster",
                basePath = "music", useTls = true, passwordRequired = true,
            ),
            BackupNetworkSource(
                id = "src-2", name = "SMB", kind = "SMB", host = "192.168.1.2",
                port = 445, username = "", basePath = "share",
                useTls = false, passwordRequired = false,
            ),
        ),
        radioStations = listOf(
            BackupRadioStation("st-1", "رادیو", "https://radio.example/stream.mp3"),
        ),
        fileThemes = listOf(
            BackupFileTheme(
                name = "Midnight Silver", author = "Aster", dark = true,
                background = 0xFF050607, card = 0xFF101214,
                border = 0xFF2A2E33, text = 0xFFF2F3F5,
                textSecondary = 0xFF9AA3AD, accent = 0xFFC7CDD6,
                live = 0xFFE11D2E, cornerRadiusDp = 6, font = "SERIF",
                textScalePercent = 110,
            ),
        ),
        queue = BackupQueue(
            tracks = listOf(ref, ref.copy(uri = "content://x/2", title = "دوم")),
            originalPositions = listOf(1, 0),
            currentIndex = 1, positionMs = 42_000, shuffle = true,
            repeat = "ALL", smartShuffle = false, suspended = true,
        ),
        widgetConfigs = listOf(
            BackupWidgetConfig(
                "large", showArtwork = false, 75, showQueueInfo = false,
                backgroundColorArgb = 0xFF0D1524.toInt(),
                textColorArgb = 0xFFFFFFFF.toInt(),
                accentColorArgb = 0xFFE11D2E.toInt(),
            ),
            // A style beyond the original three must round-trip too.
            BackupWidgetConfig(
                "cover_only", showArtwork = true, 100, showQueueInfo = true,
            ),
        ),
        proxy = ProxyConfig(
            type = ProxyType.SOCKS5, host = "proxy.example", port = 1080,
            username = "aster", bypassLocal = false,
        ),
    )

    @Test
    fun `v2 backup round trips every section exactly`() {
        val backup = fullBackup()
        val encoded = BackupCodec.encodeBackup(backup)
        assertTrue(encoded.contains("\"version\":2"))
        val decoded = BackupCodec.decodeBackup(encoded)
        assertTrue(decoded is BackupResult.Ok)
        assertEquals(backup, (decoded as BackupResult.Ok).value)
    }

    @Test
    fun `carried empty sections stay empty, absent sections stay null`() {
        val backup = fullBackup().copy(
            networkSources = emptyList(), radioStations = null,
            fileThemes = emptyList(), queue = null, widgetConfigs = null,
            proxy = null,
        )
        val decoded = BackupCodec.decodeBackup(BackupCodec.encodeBackup(backup))
        assertTrue(decoded is BackupResult.Ok)
        val value = (decoded as BackupResult.Ok).value
        assertEquals(emptyList<BackupNetworkSource>(), value.networkSources)
        assertNull(value.radioStations)
        assertEquals(emptyList<BackupFileTheme>(), value.fileThemes)
        assertNull(value.queue)
        assertNull(value.widgetConfigs)
        assertNull(value.proxy)
    }

    /** A payload already in canonical form (sorted keys), checksummed. */
    private fun envelope(version: Int, canonicalPayload: String): String =
        "{\"format\":\"navora-backup\",\"version\":$version," +
            "\"checksum\":\"${BackupCodec.checksum(canonicalPayload)}\"," +
            "\"payload\":$canonicalPayload}"

    @Test
    fun `v1 backup still restores with sections not carried`() {
        // Exactly the v1 shape: no v2 sections, no playlist modifiedAtMs.
        val payload = "{\"bookmarks\":[],\"createdAtMs\":5,\"playlists\":[" +
            "{\"autoUpdate\":true,\"createdAtMs\":1,\"kind\":\"MANUAL\"," +
            "\"name\":\"old\",\"rules\":null,\"tracks\":[]}]," +
            "\"settings\":{\"theme_mode\":\"DARK\"},\"trackData\":[]}"
        val decoded = BackupCodec.decodeBackup(envelope(1, payload))
        assertTrue(decoded is BackupResult.Ok)
        val value = (decoded as BackupResult.Ok).value
        assertEquals(1, value.playlists.size)
        assertEquals(0L, value.playlists.first().modifiedAtMs)
        assertNull(value.networkSources)
        assertNull(value.radioStations)
        assertNull(value.fileThemes)
        assertNull(value.queue)
        assertNull(value.widgetConfigs)
        assertNull(value.proxy)
    }

    @Test
    fun `old v2 backup without proxy section decodes proxy as not carried`() {
        // A v2 file from before the proxy section existed.
        val payload = "{\"bookmarks\":[],\"createdAtMs\":5,\"networkSources\":[],"+
            "\"playlists\":[],\"settings\":{},\"trackData\":[]}"
        val decoded = BackupCodec.decodeBackup(envelope(2, payload))
        assertTrue(decoded is BackupResult.Ok)
        assertNull((decoded as BackupResult.Ok).value.proxy)
    }

    @Test
    fun `proxy round trips and never carries a password`() {
        val encoded = BackupCodec.encodeBackup(fullBackup())
        assertTrue(encoded.contains("\"proxy\":{"))
        assertFalse(encoded.contains("\"password\":"))
        val decoded = BackupCodec.decodeBackup(encoded)
        assertTrue(decoded is BackupResult.Ok)
        assertEquals(fullBackup().proxy, (decoded as BackupResult.Ok).value.proxy)
        // A carried NONE proxy is a real value (restore clears), not absent.
        val cleared = fullBackup().copy(proxy = ProxyConfig())
        val decodedCleared = BackupCodec.decodeBackup(BackupCodec.encodeBackup(cleared))
        assertTrue(decodedCleared is BackupResult.Ok)
        assertEquals(ProxyConfig(), (decodedCleared as BackupResult.Ok).value.proxy)
    }

    @Test
    fun `a proxy carrying a plaintext password is refused`() {
        val payload = "{\"bookmarks\":[],\"createdAtMs\":5,\"playlists\":[],"+
            "\"proxy\":{\"bypassLocal\":true,\"host\":\"proxy.example\","+
            "\"password\":\"hunter2\",\"port\":8080,\"type\":\"HTTP\","+
            "\"username\":\"u\"},\"settings\":{},\"trackData\":[]}"
        val decoded = BackupCodec.decodeBackup(envelope(2, payload))
        assertTrue(
            decoded is BackupResult.Failed &&
                decoded.error == BackupError.CORRUPT,
        )
    }

    @Test
    fun `secret settings keys never reach the file`() {
        val backup = fullBackup().copy(
            settings = fullBackup().settings + mapOf(
                "proxy_password" to "hunter2",
                "network_credential" to "hunter2",
                "api_token" to "hunter2",
            ),
        )
        val encoded = BackupCodec.encodeBackup(backup)
        assertFalse(encoded.contains("hunter2"))
        assertFalse(encoded.contains("proxy_password"))
        val decoded = BackupCodec.decodeBackup(encoded)
        assertTrue(decoded is BackupResult.Ok)
        val settings = (decoded as BackupResult.Ok).value.settings
        assertTrue(settings.keys.none { BackupCodec.isSecretSettingsKey(it) })
        // The settings-only file is filtered the same way and stays v1.
        val settingsFile = BackupCodec.encodeSettings(NavoraSettings())
        assertTrue(settingsFile.contains("\"version\":1"))
    }

    @Test
    fun `a source carrying a plaintext password is refused`() {
        val payload = "{\"bookmarks\":[],\"createdAtMs\":5," +
            "\"networkSources\":[{\"basePath\":\"\",\"host\":\"nas.local\"," +
            "\"id\":\"s1\",\"kind\":\"FTP\",\"name\":\"x\",\"password\":\"hunter2\"," +
            "\"passwordRequired\":true,\"port\":21,\"useTls\":false," +
            "\"username\":\"u\"}],\"playlists\":[],\"settings\":{}," +
            "\"trackData\":[]}"
        val decoded = BackupCodec.decodeBackup(envelope(2, payload))
        assertTrue(
            decoded is BackupResult.Failed &&
                decoded.error == BackupError.CORRUPT,
        )
    }

    @Test
    fun `hostile section values are refused`() {
        val badKind = fullBackup().copy(
            networkSources = listOf(
                fullBackup().networkSources!!.first().copy(kind = "SSH"),
            ),
        )
        val badStation = fullBackup().copy(
            radioStations = listOf(
                BackupRadioStation("s", "x", "file:///etc/passwd"),
            ),
        )
        val badTheme = fullBackup().copy(
            fileThemes = listOf(
                // Text == background: unreadable, theme import refuses it.
                fullBackup().fileThemes!!.first().copy(text = 0xFF050607),
            ),
        )
        val badQueue = fullBackup().copy(
            queue = fullBackup().queue!!.copy(originalPositions = listOf(0)),
        )
        val badWidget = fullBackup().copy(
            widgetConfigs = listOf(BackupWidgetConfig("huge", true, 100, true)),
        )
        val badProxy = fullBackup().copy(
            proxy = ProxyConfig(ProxyType.HTTP, "proxy.example", port = 0),
        )
        for (backup in listOf(
            badKind, badStation, badTheme, badQueue, badWidget, badProxy,
        )) {
            val decoded = BackupCodec.decodeBackup(BackupCodec.encodeBackup(backup))
            assertTrue(
                decoded is BackupResult.Failed &&
                    decoded.error == BackupError.CORRUPT,
            )
        }
    }
}
