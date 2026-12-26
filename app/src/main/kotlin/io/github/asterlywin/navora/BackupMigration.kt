package io.github.asterlywin.navora

import android.content.Context
import io.github.asterlywin.navora.core.model.BackupFileTheme
import io.github.asterlywin.navora.core.model.BackupNetworkSource
import io.github.asterlywin.navora.core.model.BackupRadioStation
import io.github.asterlywin.navora.core.model.BackupWidgetConfig
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.model.ProxyType
import io.github.asterlywin.navora.core.settingsschema.BackupCodec
import io.github.asterlywin.navora.core.settingsschema.BackupCodec.toBackup
import io.github.asterlywin.navora.core.settingsschema.BackupCodec.toFileTheme
import io.github.asterlywin.navora.core.settingsschema.ThemeFileCodec
import io.github.asterlywin.navora.core.settingsschema.ThemeFileResult
import io.github.asterlywin.navora.sources.network.NetworkKind
import io.github.asterlywin.navora.sources.network.NetworkSourceConfig
import io.github.asterlywin.navora.sources.network.NetworkSourceStore
import io.github.asterlywin.navora.sources.network.ProxyStore
import io.github.asterlywin.navora.sources.network.RadioStation

/**
 * Backup v2 migration sections that live outside the database and the
 * settings map: network sources, radio stations, installed file themes,
 * widget configs and the proxy configuration.
 *
 * Passwords are never read here beyond "does one exist": the Keystore
 * credential store is not exportable, so a source that had a password is
 * restored with a re-entry marker instead, and so is a proxy restored
 * with a username but no locally saved password. SAF permission grants
 * likewise cannot transfer; only the root URIs ride in settings, and the UI tells
 * the user the folders must be granted again.
 */
object BackupMigration {

    private const val PREFS = "navora_backup_migration"
    private const val KEY_NEEDS_PASSWORD = "needs_password_source_ids"
    private const val KEY_PROXY_NEEDS_PASSWORD = "proxy_needs_password"

    /** The non-database sections of a backup, ready to encode. */
    data class Sections(
        val networkSources: List<BackupNetworkSource>,
        val radioStations: List<BackupRadioStation>,
        val fileThemes: List<BackupFileTheme>,
        val widgetConfigs: List<BackupWidgetConfig>,
        /** Always carried (NONE included), so a restore replaces it. */
        val proxy: ProxyConfig,
    )

    /** What applying the sections did, for the restore report message. */
    data class Applied(
        val networkSources: Int = 0,
        val sourcesNeedingPassword: Int = 0,
        val radioStations: Int = 0,
        val fileThemes: Int = 0,
        val widgetsConfigured: Int = 0,
        val proxyRestored: Boolean = false,
        val proxyNeedsPassword: Boolean = false,
    )

    fun collect(
        context: Context,
        networkStore: NetworkSourceStore,
        themeStore: ThemeStore,
        proxyStore: ProxyStore,
    ): Sections = Sections(
        networkSources = networkStore.sources.value.map { source ->
            BackupNetworkSource(
                id = source.id,
                name = source.name,
                kind = source.kind.name,
                host = source.host,
                port = source.port,
                username = source.username,
                basePath = source.basePath,
                useTls = source.useTls,
                // Existence only; the password itself never leaves the
                // Keystore-backed credential store.
                passwordRequired = networkStore.hasPassword(source.id),
            )
        },
        radioStations = networkStore.stations.value.map { station ->
            BackupRadioStation(station.id, station.name, station.url)
        },
        fileThemes = themeStore.list().map { with(BackupCodec) { it.toBackup() } },
        widgetConfigs = WidgetPrefs.exportConfigs(context),
        // Non-password fields only: ProxyConfig has no password field,
        // the password itself never leaves the credential store.
        proxy = proxyStore.current(),
    )

    /**
     * Applies the carried sections of [backup]. A null section (v1 file)
     * leaves current data untouched; a carried section replaces it.
     * Call before applying the restored settings, so the active file
     * theme already exists when activeFileThemeId lands.
     */
    fun apply(
        context: Context,
        backup: NavoraBackup,
        networkStore: NetworkSourceStore,
        themeStore: ThemeStore,
        proxyStore: ProxyStore,
    ): Applied {
        var applied = Applied()

        backup.networkSources?.let { sources ->
            val keepIds = sources.map { it.id }.toSet()
            // Replace semantics: sources absent from the backup go away
            // (with their stored credentials, via removeSource).
            networkStore.sources.value
                .filter { it.id !in keepIds }
                .forEach { networkStore.removeSource(it.id) }
            var needing = 0
            val needsPassword = mutableSetOf<String>()
            for (source in sources) {
                val kind = NetworkKind.entries
                    .firstOrNull { it.name == source.kind } ?: continue
                // password = null keeps a locally saved password for the
                // same id (same-device restore); on a fresh install there
                // is none, which is exactly the re-entry case.
                networkStore.upsertSource(
                    NetworkSourceConfig(
                        id = source.id,
                        name = source.name,
                        kind = kind,
                        host = source.host,
                        port = source.port,
                        username = source.username,
                        basePath = source.basePath,
                        useTls = source.useTls,
                    ),
                    password = null,
                )
                if (source.passwordRequired &&
                    !networkStore.hasPassword(source.id)
                ) {
                    needing++
                    needsPassword += source.id
                }
            }
            markNeedsPassword(context, needsPassword)
            applied = applied.copy(
                networkSources = sources.size,
                sourcesNeedingPassword = needing,
            )
        }

        backup.radioStations?.let { stations ->
            val keepIds = stations.map { it.id }.toSet()
            networkStore.stations.value
                .filter { it.id !in keepIds }
                .forEach { networkStore.removeStation(it.id) }
            stations.forEach { station ->
                networkStore.upsertStation(
                    RadioStation(station.id, station.name, station.url),
                )
            }
            applied = applied.copy(radioStations = stations.size)
        }

        backup.fileThemes?.let { themes ->
            var installed = 0
            val keepIds = mutableSetOf<String>()
            for (theme in themes) {
                val fileTheme = with(BackupCodec) { theme.toFileTheme() }
                val result = themeStore.install(ThemeFileCodec.encode(fileTheme))
                if (result is ThemeFileResult.Ok) {
                    installed++
                    keepIds += result.theme.id
                }
            }
            // Replace semantics, after installs so a failed install never
            // leaves the user themeless.
            themeStore.list()
                .filter { it.id !in keepIds }
                .forEach { themeStore.delete(it.id) }
            applied = applied.copy(fileThemes = installed)
        }

        // Null proxy (v1 file, or v2 written before the section) leaves
        // the current proxy and its marker untouched; a carried config
        // replaces it in the network prefs. password = null keeps a
        // locally saved password (same-device restore); without one, a
        // restored username means the password must be re-entered.
        backup.proxy?.let { proxy ->
            proxyStore.save(proxy, password = null)
            val needsPassword = proxy.type != ProxyType.NONE &&
                proxy.username.isNotBlank() && !proxyStore.hasPassword()
            markProxyNeedsPassword(context, needsPassword)
            applied = applied.copy(
                proxyRestored = true,
                proxyNeedsPassword = needsPassword,
            )
        }

        backup.widgetConfigs?.let { configs ->
            applied = applied.copy(
                widgetsConfigured = WidgetPrefs.restoreConfigs(context, configs),
            )
        }

        return applied
    }

    /** Source ids restored without their password, awaiting re-entry. */
    fun sourcesNeedingPassword(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_NEEDS_PASSWORD, emptySet())
            ?.toSet()
            ?: emptySet()

    /** True when a restored proxy awaits its password being re-entered. */
    fun proxyNeedsPassword(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_PROXY_NEEDS_PASSWORD, false)

    /** The user saved a proxy password again; the marker is done. */
    fun clearProxyNeedsPassword(context: Context) {
        markProxyNeedsPassword(context, false)
    }

    private fun markProxyNeedsPassword(context: Context, needed: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_PROXY_NEEDS_PASSWORD, needed)
            .apply()
    }

    private fun markNeedsPassword(context: Context, ids: Set<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(KEY_NEEDS_PASSWORD, ids)
            .apply()
    }
}
