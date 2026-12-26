package io.github.asterlywin.navora

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.dspmath.UserEqPreset
import io.github.asterlywin.navora.core.model.BackupWidgetConfig
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.model.ProxyType
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.settingsschema.BackupCodec
import io.github.asterlywin.navora.core.settingsschema.BackupResult
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.settingsschema.GestureSlot
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.ThemeFileCodec
import io.github.asterlywin.navora.sources.network.CredentialStore
import io.github.asterlywin.navora.sources.network.NetworkKind
import io.github.asterlywin.navora.sources.network.NetworkSourceConfig
import io.github.asterlywin.navora.sources.network.NetworkSourceStore
import io.github.asterlywin.navora.sources.network.ProxyStore
import io.github.asterlywin.navora.sources.network.RadioStation
import io.github.asterlywin.navora.sources.network.SecretCipher
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Backup v2 fresh-install simulation: build real state (network source
 * with a Keystore password, radio, installed+active file theme, widget
 * config, gestures/tab-sorts/DSP presets/sleep minutes in settings),
 * export, wipe every store, restore, and assert it all lands — except
 * the password, which is marked for re-entry and never in the file.
 */
@RunWith(RobolectricTestRunner::class)
class BackupMigrationTest {

    private class XorCipher : SecretCipher {
        override fun encrypt(plain: ByteArray): ByteArray =
            ByteArray(plain.size) { (plain[it].toInt() xor 0x5A).toByte() }

        override fun decrypt(cipher: ByteArray): ByteArray =
            ByteArray(cipher.size) { (cipher[it].toInt() xor 0x5A).toByte() }
    }

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun wipePrefs() {
        for (name in listOf(
            "navora_network", "navora_network_credentials",
            "navora_widget", "navora_backup_migration",
        )) {
            context.getSharedPreferences(name, Context.MODE_PRIVATE)
                .edit().clear().commit()
        }
    }

    @Test
    fun `export wipe restore lands everything except the password`() {
        wipePrefs()
        val themeDir = Files.createTempDirectory("navora-themes-src").toFile()
        val networkStore = NetworkSourceStore(
            context, CredentialStore(context, XorCipher()),
        )
        networkStore.upsertSource(
            NetworkSourceConfig(
                id = "nas1", name = "NAS", kind = NetworkKind.WEBDAV,
                host = "nas.local", port = 443, username = "aster",
                basePath = "music", useTls = true,
            ),
            password = "my-secret-password",
        )
        networkStore.upsertStation(
            RadioStation("st1", "رادیو شب", "https://radio.example/stream.mp3"),
        )
        val proxyStore = ProxyStore(context, CredentialStore(context, XorCipher()))
        val proxyConfig = ProxyConfig(
            ProxyType.SOCKS5, "proxy.example", 1080, "aster",
            bypassLocal = false,
        )
        proxyStore.save(proxyConfig, password = "proxy-secret")
        val themeStore = ThemeStore(themeDir)
        val theme = FileTheme(
            name = "Midnight Silver", author = "Aster", dark = true,
            background = 0xFF050607, card = 0xFF101214, border = 0xFF2A2E33,
            text = 0xFFF2F3F5, textSecondary = 0xFF9AA3AD,
            accent = 0xFFC7CDD6, live = 0xFFE11D2E,
            cornerRadiusDp = 6,
        )
        themeStore.install(ThemeFileCodec.encode(theme))
        // Widget config as a restored default (no launcher host here).
        WidgetPrefs.restoreConfigs(
            context,
            listOf(BackupWidgetConfig("large", false, 75, false)),
        )
        val settings = NavoraSettings(
            activeFileThemeId = theme.id,
            sleepTimerMinutes = 45,
            gestureActions = mapOf(GestureSlot.DOUBLE_TAP_RIGHT to GestureAction.NEXT_TRACK),
            libraryTabSorts = mapOf("ALBUMS" to (TrackSort.YEAR to false)),
            userEqPresets = listOf(
                UserEqPreset("شب", List(20) { 1.5f }, preampDb = -2f),
            ),
        )

        val sections = BackupMigration.collect(
            context, networkStore, themeStore, proxyStore,
        )
        val backup = NavoraBackup(
            createdAtMs = 123,
            settings = settings.toMap(),
            playlists = emptyList(),
            trackData = emptyList(),
            bookmarks = emptyList(),
            networkSources = sections.networkSources,
            radioStations = sections.radioStations,
            fileThemes = sections.fileThemes,
            queue = null,
            widgetConfigs = sections.widgetConfigs,
            proxy = sections.proxy,
        )
        val encoded = BackupCodec.encodeBackup(backup)
        assertFalse("password must never be in the backup", encoded.contains("my-secret-password"))
        assertFalse("proxy password must never be in the backup", encoded.contains("proxy-secret"))

        // Fresh install: every store wiped, new theme directory.
        wipePrefs()
        val freshThemeDir = Files.createTempDirectory("navora-themes-fresh").toFile()
        val freshNetwork = NetworkSourceStore(
            context, CredentialStore(context, XorCipher()),
        )
        val freshThemes = ThemeStore(freshThemeDir)
        val freshProxy = ProxyStore(context, CredentialStore(context, XorCipher()))
        assertEquals(ProxyConfig(), freshProxy.current())
        assertTrue(freshNetwork.sources.value.isEmpty())
        assertTrue(freshThemes.list().isEmpty())

        val decoded = BackupCodec.decodeBackup(encoded)
        assertTrue(decoded is BackupResult.Ok)
        val restored = (decoded as BackupResult.Ok).value
        val applied = BackupMigration.apply(
            context, restored, freshNetwork, freshThemes, freshProxy,
        )

        // Network source back, password honestly absent + marked.
        assertEquals(1, applied.networkSources)
        assertEquals(1, applied.sourcesNeedingPassword)
        val source = freshNetwork.sourceById("nas1")
        assertNotNull(source)
        assertEquals("nas.local", source!!.host)
        assertEquals("aster", source.username)
        assertFalse(freshNetwork.hasPassword("nas1"))
        assertNull(freshNetwork.passwordFor("nas1"))
        assertEquals(setOf("nas1"), BackupMigration.sourcesNeedingPassword(context))

        // Proxy back in the network prefs, password absent + marked.
        assertTrue(applied.proxyRestored)
        assertTrue(applied.proxyNeedsPassword)
        assertEquals(proxyConfig, freshProxy.current())
        assertFalse(freshProxy.hasPassword())
        assertTrue(BackupMigration.proxyNeedsPassword(context))

        // Radio, theme (active id resolves), widget default for new widgets.
        assertEquals(
            listOf("https://radio.example/stream.mp3"),
            freshNetwork.stations.value.map { it.url },
        )
        assertEquals(1, applied.fileThemes)
        val restoredSettings = NavoraSettings.fromMap(restored.settings)
        assertEquals(theme.id, restoredSettings.activeFileThemeId)
        assertNotNull(freshThemes.get(restoredSettings.activeFileThemeId))
        assertEquals(WidgetPrefs.STYLE_LARGE, WidgetPrefs.style(context, 99))
        assertFalse(WidgetPrefs.showArtwork(context, 99))
        assertEquals(75, WidgetPrefs.opacityPercent(context, 99))
        assertFalse(WidgetPrefs.showQueueInfo(context, 99))

        // Settings-carried state: gestures, per-tab sort, DSP preset, sleep.
        assertEquals(45, restoredSettings.sleepTimerMinutes)
        assertEquals(
            GestureAction.NEXT_TRACK,
            restoredSettings.gestureActions[GestureSlot.DOUBLE_TAP_RIGHT],
        )
        assertEquals(
            TrackSort.YEAR to false,
            restoredSettings.libraryTabSorts["ALBUMS"],
        )
        assertEquals(listOf("شب"), restoredSettings.userEqPresets.map { it.name })

        themeDir.deleteRecursively()
        freshThemeDir.deleteRecursively()
    }

    @Test
    fun `v1 backup leaves network radio themes and widgets untouched`() {
        wipePrefs()
        val themeDir = Files.createTempDirectory("navora-themes-v1").toFile()
        val networkStore = NetworkSourceStore(
            context, CredentialStore(context, XorCipher()),
        )
        networkStore.upsertSource(
            NetworkSourceConfig(
                id = "keep", name = "Keep", kind = NetworkKind.SMB,
                host = "192.168.1.2", username = "aster", basePath = "share",
            ),
            password = "still-here",
        )
        networkStore.upsertStation(
            RadioStation("keep-st", "Keep", "https://radio.example/a.mp3"),
        )
        val themeStore = ThemeStore(themeDir)
        val proxyStore = ProxyStore(context, CredentialStore(context, XorCipher()))
        val keepProxy = ProxyConfig(ProxyType.HTTP, "keep.example", 8080, "aster")
        proxyStore.save(keepProxy, password = "keep-proxy-secret")
        themeStore.install(
            ThemeFileCodec.encode(
                FileTheme(
                    name = "Keep Theme", dark = true,
                    background = 0xFF050607, card = 0xFF101214,
                    border = 0xFF2A2E33, text = 0xFFF2F3F5,
                    textSecondary = 0xFF9AA3AD, accent = 0xFFC7CDD6,
                    live = 0xFFE11D2E,
                ),
            ),
        )

        // Null sections = a v1 file: nothing here may be wiped.
        val v1 = NavoraBackup(
            createdAtMs = 1, settings = emptyMap(), playlists = emptyList(),
            trackData = emptyList(), bookmarks = emptyList(),
        )
        BackupMigration.apply(context, v1, networkStore, themeStore, proxyStore)

        assertEquals(listOf("keep"), networkStore.sources.value.map { it.id })
        assertEquals("still-here", networkStore.passwordFor("keep"))
        assertEquals(listOf("keep-st"), networkStore.stations.value.map { it.id })
        assertEquals(listOf("keep-theme"), themeStore.list().map { it.id })
        // Not carried = not cleared: proxy and its password survive.
        assertEquals(keepProxy, proxyStore.current())
        assertEquals("keep-proxy-secret", proxyStore.password())
        themeDir.deleteRecursively()
    }

    @Test
    fun `same-device proxy credential means no re-entry marker`() {
        wipePrefs()
        val themeDir = Files.createTempDirectory("navora-themes-proxy").toFile()
        val networkStore = NetworkSourceStore(
            context, CredentialStore(context, XorCipher()),
        )
        val proxyStore = ProxyStore(context, CredentialStore(context, XorCipher()))
        proxyStore.save(
            ProxyConfig(ProxyType.HTTP, "old.example", 8080, "aster"),
            password = "still-saved",
        )
        val themeStore = ThemeStore(themeDir)
        val backup = NavoraBackup(
            createdAtMs = 1, settings = emptyMap(), playlists = emptyList(),
            trackData = emptyList(), bookmarks = emptyList(),
            proxy = ProxyConfig(
                ProxyType.SOCKS5, "new.example", 1080, "aster",
                bypassLocal = false,
            ),
        )
        val applied = BackupMigration.apply(
            context, backup, networkStore, themeStore, proxyStore,
        )
        assertTrue(applied.proxyRestored)
        assertFalse(applied.proxyNeedsPassword)
        assertFalse(BackupMigration.proxyNeedsPassword(context))
        assertEquals("new.example", proxyStore.current().host)
        assertEquals("still-saved", proxyStore.password())

        // A carried NONE proxy replaces (clears) the current one.
        val cleared = BackupMigration.apply(
            context, backup.copy(proxy = ProxyConfig()),
            networkStore, themeStore, proxyStore,
        )
        assertTrue(cleared.proxyRestored)
        assertFalse(cleared.proxyNeedsPassword)
        assertEquals(ProxyConfig(), proxyStore.current())
        themeDir.deleteRecursively()
    }

    @Test
    fun `fa and en backup strings stay in parity`() {
        fun keys(file: File): Set<String> =
            Regex("""name="([a-z0-9_]+)"""").findAll(file.readText())
                .map { it.groupValues[1] }.toSet()
        val res = listOf(File("src/main/res"), File("app/src/main/res"))
            .first { it.isDirectory }
        val en = keys(File(res, "values/strings.xml"))
        val fa = keys(File(res, "values-fa/strings.xml"))
        assertEquals(en, fa)
        for (key in listOf(
            "backup_transfer_note", "restore_passwords_needed",
            "restore_proxy_password_needed",
            "restore_saf_regrant",
        )) {
            assertTrue(key in en && key in fa)
        }
    }
}
