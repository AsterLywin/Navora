package io.github.asterlywin.navora
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

import android.content.Context
import androidx.compose.foundation.layout.size
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.database.NavoraDatabase
import io.github.asterlywin.navora.core.media.LyricsLoader
import io.github.asterlywin.navora.core.media.LyricsSidecarWriter
import io.github.asterlywin.navora.core.media.MediaStoreScanner
import io.github.asterlywin.navora.core.media.TagEditor
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.player.service.ServicePlaybackController
import io.github.asterlywin.navora.sources.local.LocalMusicSource
import io.github.asterlywin.navora.sources.local.SafLibrary
import io.github.asterlywin.navora.sources.network.CredentialStore
import io.github.asterlywin.navora.sources.network.NetworkSourceStore
import io.github.asterlywin.navora.sources.network.ProxyStore
import kotlinx.coroutines.flow.MutableStateFlow

/** Manual dependency container: small, explicit, no framework magic. */
class AppContainer(context: Context) {
    val repository = LibraryRepository(NavoraDatabase.get(context))
    val scanner = MediaStoreScanner(context.contentResolver, context.cacheDir)
    val settingsStore = SettingsStore(context)
    val localSource = LocalMusicSource(
        scanner,
        repository,
        skipShortTracksSeconds = {
            settingsStore.settings.value.skipShortTracksSeconds
        },
        showHiddenFolders = { settingsStore.settings.value.showHiddenFolders },
    )
    val safLibrary = SafLibrary(context.applicationContext)
    val tagEditor = TagEditor(context.contentResolver, context.cacheDir)
    val lyricsLoader = LyricsLoader(context.contentResolver, tagEditor)
    val lyricsSidecarWriter = LyricsSidecarWriter(context.contentResolver)
    val controller = ServicePlaybackController(context)
    val networkStore = NetworkSourceStore(context, CredentialStore(context))
    // Proxy config + Keystore password, outside settings (backup v2
    // carries the config, never the password).
    val proxyStore = ProxyStore(context, CredentialStore(context))
    val proxyProvider: () -> Pair<ProxyConfig, String?> =
        { proxyStore.current() to proxyStore.password() }
    // Phase 7: online lyrics, GitHub updates, installed file themes.
    val httpFetcher = UrlConnectionFetcher(UpdateManager.userAgent(context), proxyProvider)
    val onlineLyrics = OnlineLyricsRepository(context.cacheDir, httpFetcher)
    val updateManager = UpdateManager(
        context, httpFetcher, BuildConfig.VERSION_NAME, proxyProvider,
    )
    val themeStore = ThemeStore(context.filesDir)
    val excludedFolders = MutableStateFlow<Set<String>>(emptySet())

    init {
        // Auto snapshot + smart playlists respect excluded folders even
        // though they never pass through the library UI filter.
        repository.excludedFoldersProvider = {
            settingsStore.settings.value.excludedFolders
        }
    }
}

internal enum class Destination { LIBRARY, PLAYLISTS, FILES, SOUND, SETTINGS }

/**
 * W1 navigation skeleton (the reference player audit G1): content destinations form a real
 * back stack; now-playing is a layer over content, not a peer destination.
 * Pure logic so back behaviour is unit-testable without a device.
 */
internal class NavBackStack(
    initial: List<Destination> = listOf(Destination.LIBRARY),
) {
    private val stack = initial.ifEmpty { listOf(Destination.LIBRARY) }
        .toMutableList()

    fun snapshot(): List<Destination> = stack.toList()
    val current: Destination get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1
    fun navigate(destination: Destination) {
        if (destination == current) return
        // Returning to a destination already in the stack pops back to it
        // instead of growing duplicates (the reference player drawer behaviour).
        val existing = stack.indexOf(destination)
        if (existing >= 0) {
            while (stack.size > existing + 1) stack.removeAt(stack.lastIndex)
        } else {
            stack.add(destination)
        }
    }
    /** Returns true when a destination was popped. */
    fun back(): Boolean {
        if (!canGoBack) return false
        stack.removeAt(stack.lastIndex)
        return true
    }
}

