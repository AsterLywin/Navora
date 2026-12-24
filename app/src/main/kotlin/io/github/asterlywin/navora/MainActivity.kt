package io.github.asterlywin.navora

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.database.NavoraDatabase
import io.github.asterlywin.navora.core.media.LyricsLoader
import io.github.asterlywin.navora.core.media.MediaStoreScanner
import io.github.asterlywin.navora.core.media.TagEditor
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.core.settingsschema.AppLanguage
import io.github.asterlywin.navora.core.ui.Artwork
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.MaskEmblem
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.feature.dsp.DspScreen
import io.github.asterlywin.navora.feature.library.LibraryScreen
import io.github.asterlywin.navora.feature.library.LibraryViewModel
import io.github.asterlywin.navora.feature.nowplaying.NowPlayingScreen
import io.github.asterlywin.navora.feature.playlists.PlaylistsScreen
import io.github.asterlywin.navora.feature.files.FileInfoDialog
import io.github.asterlywin.navora.feature.files.FilesScreen
import io.github.asterlywin.navora.feature.settings.SettingsScreen
import io.github.asterlywin.navora.player.service.ServicePlaybackController
import io.github.asterlywin.navora.sources.local.LocalMusicSource
import io.github.asterlywin.navora.sources.local.SafLibrary
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private lateinit var container: AppContainer
    private var pendingExternalUri by mutableStateOf<Uri?>(null)

    override fun attachBaseContext(newBase: Context) {
        val language = runCatching {
            newBase.getSharedPreferences(SettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
                .getString(SettingsStore.KEY_LANGUAGE, AppLanguage.SYSTEM.name)
        }.getOrNull()
        val locale = when (language) {
            AppLanguage.PERSIAN.name -> Locale("fa")
            AppLanguage.ENGLISH.name -> Locale("en")
            else -> null
        }
        if (locale == null) {
            super.attachBaseContext(newBase)
        } else {
            Locale.setDefault(locale)
            val config = Configuration(newBase.resources.configuration)
            config.setLocale(locale)
            config.setLayoutDirection(locale)
            super.attachBaseContext(newBase.createConfigurationContext(config))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = AppContainer(applicationContext)
        pendingExternalUri = extractAudioUri(intent)
        setContent {
            val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
            NavoraTheme(themeMode = settings.themeMode, accent = settings.accent) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    NavoraApp(
                        container = container,
                        externalUri = pendingExternalUri,
                        onExternalConsumed = { pendingExternalUri = null },
                        onLanguageChanged = { recreate() },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingExternalUri = extractAudioUri(intent)
    }

    private fun extractAudioUri(intent: Intent?): Uri? = when (intent?.action) {
        Intent.ACTION_VIEW -> intent.data
        // A hostile/buggy sender can put any type in EXTRA_STREAM; the typed
        // getter throws ClassCastException on a mismatch, so cast safely.
        Intent.ACTION_SEND -> runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            }
        }.getOrNull()
        else -> null
    }
}

/** Manual dependency container: small, explicit, no framework magic. */
class AppContainer(context: Context) {
    val repository = LibraryRepository(NavoraDatabase.get(context))
    val scanner = MediaStoreScanner(context.contentResolver)
    val localSource = LocalMusicSource(scanner, repository)
    val safLibrary = SafLibrary(context.applicationContext)
    val tagEditor = TagEditor(context.contentResolver, context.cacheDir)
    val lyricsLoader = LyricsLoader(context.contentResolver, tagEditor)
    val controller = ServicePlaybackController(context)
    val settingsStore = SettingsStore(context)
    val excludedFolders = MutableStateFlow<Set<String>>(emptySet())
}

private enum class Destination { LIBRARY, PLAYLISTS, FILES, NOW_PLAYING, SOUND, SETTINGS }

@Composable
private fun NavoraApp(
    container: AppContainer,
    externalUri: Uri?,
    onExternalConsumed: () -> Unit,
    onLanguageChanged: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
    var destination by remember { mutableStateOf(Destination.LIBRARY) }
    var scanning by remember { mutableStateOf(false) }
    var scanFailed by remember { mutableStateOf(false) }
    var addToPlaylistTrack by remember { mutableStateOf<Track?>(null) }
    var infoTrack by remember { mutableStateOf<Track?>(null) }

    val audioPermission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> hasPermission = granted }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        container.controller.ensureStarted()
    }

    fun rescan() {
        scope.launch {
            scanning = true
            try {
                // Scan failure is shown to the user, never a crash and never
                // a silently empty library.
                scanFailed = container.localSource.refresh().isFailure
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("NavoraApp", "Rescan failed", e)
                scanFailed = true
            } finally {
                scanning = false
            }
        }
    }

    suspend fun scanSafRoot(root: String): Result<Int> {
        val result = container.safLibrary.scan(
            root,
            includeSubfolders = settings.scanSubfolders,
        )
        return result.mapCatching { scan ->
            container.repository.applySafScan(root, scan.tracks)
            scan.tracks.size
        }
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) rescan()
    }
    // Persisted SAF folders refresh on start (permission survives restart).
    LaunchedEffect(settings.autoScanSaf, settings.safRoots) {
        if (settings.autoScanSaf) {
            settings.safRoots.forEach { root ->
                if (container.safLibrary.hasPersistedPermission(root)) {
                    runCatching { scanSafRoot(root) }
                        .onFailure { Log.e("NavoraApp", "SAF auto-scan failed", it) }
                }
            }
        }
    }
    LaunchedEffect(settings.excludedFolders) {
        container.excludedFolders.value = settings.excludedFolders
    }
    // Phase 2 behaviour settings reach the playback service live.
    LaunchedEffect(settings.autoBookmark) {
        container.controller.setAutoBookmarkEnabled(settings.autoBookmark)
    }
    LaunchedEffect(settings.smartShuffle) {
        container.controller.setSmartShuffle(settings.smartShuffle)
    }
    // Rescan when the media store changes under us.
    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            // Debounce: MediaStore can fire bursts of changes; one rescan
            // after the burst, and an observer failure must not crash the UI.
            try {
                container.scanner.observeChanges()
                    .collect { kotlinx.coroutines.delay(1_500); rescan() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("NavoraApp", "MediaStore observer failed", e)
            }
        }
    }

    // A file opened from a file manager: insert it as an external track and play it.
    LaunchedEffect(externalUri) {
        val uri = externalUri ?: return@LaunchedEffect
        onExternalConsumed()
        val track = withContext(Dispatchers.IO) { externalTrack(context, uri, container) }
        if (track != null) {
            try {
                container.repository.upsertExternal(track)
                container.controller.playQueue(listOf(track), 0)
                destination = Destination.NOW_PLAYING
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("NavoraApp", "Opening external file failed", e)
            }
        }
    }

    if (!hasPermission) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            MaskEmblem(Modifier.size(110.dp))
            Spacer(Modifier.size(16.dp))
            Text(
                text = stringResource(R.string.permission_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.size(8.dp))
            Text(
                text = stringResource(R.string.permission_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(24.dp))
            Button(onClick = { permissionLauncher.launch(audioPermission) }) {
                Text(stringResource(R.string.permission_grant))
            }
        }
        return
    }

    val playback by container.controller.state.collectAsStateWithLifecycle()

    Scaffold(
        bottomBar = {
            Column {
                if (destination != Destination.NOW_PLAYING && playback.currentTrack != null) {
                    MiniPlayer(
                        container = container,
                        onOpen = { destination = Destination.NOW_PLAYING },
                    )
                    CrackDivider()
                }
                NavigationBar {
                    NavigationBarItem(
                        selected = destination == Destination.LIBRARY,
                        onClick = { destination = Destination.LIBRARY },
                        icon = { Icon(Icons.Filled.LibraryMusic, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_library)) },
                    )
                    NavigationBarItem(
                        selected = destination == Destination.PLAYLISTS,
                        onClick = { destination = Destination.PLAYLISTS },
                        icon = { Icon(Icons.Filled.QueueMusic, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_playlists)) },
                    )
                    NavigationBarItem(
                        selected = destination == Destination.FILES,
                        onClick = { destination = Destination.FILES },
                        icon = { Icon(Icons.Filled.Folder, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_files)) },
                    )
                    NavigationBarItem(
                        selected = destination == Destination.NOW_PLAYING,
                        onClick = { destination = Destination.NOW_PLAYING },
                        icon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_now_playing)) },
                    )
                    NavigationBarItem(
                        selected = destination == Destination.SOUND,
                        onClick = { destination = Destination.SOUND },
                        icon = { Icon(Icons.Filled.Equalizer, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_sound)) },
                    )
                    NavigationBarItem(
                        selected = destination == Destination.SETTINGS,
                        onClick = { destination = Destination.SETTINGS },
                        icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_settings)) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (destination) {
                Destination.LIBRARY -> {
                    val viewModel: LibraryViewModel = viewModel(
                        factory = LibraryViewModel.factory(
                            container.repository,
                            container.excludedFolders,
                            initialSort = settings.librarySort,
                            initialAscending = settings.librarySortAscending,
                            onSortChanged = { sort, ascending ->
                                container.settingsStore.update {
                                    it.copy(
                                        librarySort = sort,
                                        librarySortAscending = ascending,
                                    )
                                }
                            },
                        ),
                    )
                    LibraryScreen(
                        viewModel = viewModel,
                        controller = container.controller,
                        onAddToPlaylist = { addToPlaylistTrack = it },
                    )
                }
                Destination.PLAYLISTS -> PlaylistsScreen(
                    repository = container.repository,
                    controller = container.controller,
                    smartAutoUpdateDefault = settings.smartPlaylistAutoUpdate,
                )
                Destination.FILES -> FilesScreen(
                    roots = settings.safRoots,
                    safLibrary = container.safLibrary,
                    repository = container.repository,
                    controller = container.controller,
                    tagEditor = container.tagEditor,
                    onAddRoot = { root ->
                        // Persisted grant: access survives restart and reboot.
                        runCatching {
                            context.contentResolver.takePersistableUriPermission(
                                Uri.parse(root),
                                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                            )
                        }.onFailure {
                            runCatching {
                                context.contentResolver.takePersistableUriPermission(
                                    Uri.parse(root),
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                )
                            }
                        }
                        if (root !in settings.safRoots) {
                            container.settingsStore.update {
                                it.copy(safRoots = it.safRoots + root)
                            }
                        }
                        scope.launch {
                            runCatching { scanSafRoot(root) }
                                .onFailure { Log.e("NavoraApp", "SAF scan failed", it) }
                        }
                    },
                    onRemoveRoot = { root ->
                        container.settingsStore.update {
                            it.copy(safRoots = it.safRoots - root)
                        }
                        scope.launch {
                            runCatching {
                                container.repository.removeSafRoot(root)
                                context.contentResolver.releasePersistableUriPermission(
                                    Uri.parse(root),
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                                )
                            }.onFailure { Log.e("NavoraApp", "SAF root removal failed", it) }
                        }
                    },
                    onScanRoot = { root -> scanSafRoot(root) },
                )
                Destination.NOW_PLAYING -> NowPlayingScreen(
                    controller = container.controller,
                    onToggleFavorite = { track ->
                        scope.launch {
                            runCatching {
                                container.repository.setFavorite(track.id, !track.isFavorite)
                            }.onFailure { Log.e("NavoraApp", "Favorite toggle failed", it) }
                        }
                    },
                    onOpenEqualizer = { destination = Destination.SOUND },
                    repository = container.repository,
                    onSmartShuffleChanged = { enabled ->
                        container.settingsStore.update { it.copy(smartShuffle = enabled) }
                    },
                    lyricsLoader = { track ->
                        container.lyricsLoader.load(track, settings.preferSidecarLyrics)
                    },
                    showLyrics = settings.showLyrics,
                    onOpenFileInfo = { infoTrack = it },
                )
                Destination.SOUND -> DspScreen(
                    settings = settings,
                    onSettingsChange = { new -> container.settingsStore.update { new } },
                )
                Destination.SETTINGS -> {
                    val folders by container.repository.observeFolders()
                        .collectAsStateWithLifecycle(initialValue = emptyList())
                    SettingsScreen(
                        settings = settings,
                        onSettingsChange = { new ->
                            val languageChanged = new.language != settings.language
                            container.settingsStore.update { new }
                            if (languageChanged) onLanguageChanged()
                        },
                        folders = folders,
                        onRescan = { rescan() },
                        versionName = BuildConfig.VERSION_NAME,
                    )
                }
            }
            if (scanFailed && !scanning) {
                Text(
                    text = stringResource(R.string.scan_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.align(Alignment.TopCenter).padding(12.dp),
                )
            }
            if (scanning) {
                Row(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.scanning),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }

    infoTrack?.let { track ->
        FileInfoDialog(
            track = track,
            tagEditor = container.tagEditor,
            onDismiss = { infoTrack = null },
            onEdited = { tags ->
                scope.launch {
                    runCatching {
                        container.repository.updateTrackMetadata(
                            track.copy(
                                title = tags.title.ifBlank { track.title },
                                artist = tags.artist,
                                album = tags.album,
                                albumArtist = tags.albumArtist.ifBlank { tags.artist },
                                genre = tags.genre.takeIf { it.isNotBlank() },
                                year = tags.year,
                                trackNumber = tags.trackNumber,
                                discNumber = tags.discNumber,
                            ),
                        )
                    }.onFailure { Log.e("NavoraApp", "Tag edit library update failed", it) }
                }
            },
        )
    }

    addToPlaylistTrack?.let { track ->
        AddToPlaylistDialog(
            container = container,
            track = track,
            onDismiss = { addToPlaylistTrack = null },
        )
    }
}

@Composable
private fun MiniPlayer(container: AppContainer, onOpen: () -> Unit) {
    val playback by container.controller.state.collectAsStateWithLifecycle()
    val track = playback.currentTrack ?: return
    Column {
        if (playback.isPlaying) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .size(height = 2.dp, width = 0.dp)
                    .background(NavoraIdentity.LiveRed),
            )
        }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(track.artworkUri, null, Modifier.size(44.dp))
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (track.artistDisplay.isNotBlank()) {
                Text(
                    text = track.artistDisplay,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = { container.controller.togglePlayPause() }) {
            Icon(
                if (playback.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = stringResource(
                    if (playback.isPlaying) R.string.mini_pause else R.string.mini_play,
                ),
            )
        }
        IconButton(onClick = { container.controller.next() }) {
            Icon(
                Icons.Filled.SkipNext,
                contentDescription = stringResource(R.string.mini_next),
            )
        }
    }
    }
}

@Composable
private fun AddToPlaylistDialog(
    container: AppContainer,
    track: Track,
    onDismiss: () -> Unit,
) {
    val playlists by container.repository.observePlaylists()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_to_playlist_title)) },
        text = {
            Column {
                // Smart playlists own their contents; only manual ones accept tracks.
                playlists.filter { !it.isSmart }.forEach { playlist ->
                    TextButton(
                        onClick = {
                            scope.launch {
                                runCatching {
                                    container.repository.addToPlaylist(playlist.id, listOf(track.id))
                                }.onFailure { Log.e("NavoraApp", "Add to playlist failed", it) }
                            }
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(playlist.name, Modifier.fillMaxWidth())
                    }
                }
                TextButton(
                    onClick = {
                        scope.launch {
                            runCatching {
                                val id = container.repository.createPlaylist(track.title)
                                container.repository.addToPlaylist(id, listOf(track.id))
                            }.onFailure { Log.e("NavoraApp", "Create playlist failed", it) }
                        }
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.add_to_playlist_new), Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.nav_library))
            }
        },
    )
}

/** Builds a library track for a file opened from outside the app. */
private fun externalTrack(context: Context, uri: Uri, container: AppContainer): Track? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
            ?: "Audio"
        val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: ""
        val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: ""
        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull() ?: 0L
        val tags = container.scanner.readReplayGainTags(uri)
        val fileTags = kotlinx.coroutines.runBlocking {
            container.tagEditor.readTags(uri)
        }
        Track(
            // Negative id: never collides with MediaStore ids, stable per URI.
            id = -(uri.toString().hashCode().toLong() and 0x7FFF_FFFFL) - 1,
            title = fileTags?.title?.takeIf { it.isNotBlank() } ?: title,
            artist = fileTags?.artist?.takeIf { it.isNotBlank() } ?: artist,
            album = fileTags?.album?.takeIf { it.isNotBlank() } ?: album,
            albumArtist = fileTags?.albumArtist?.takeIf { it.isNotBlank() }
                ?: fileTags?.artist?.takeIf { it.isNotBlank() } ?: artist,
            genre = fileTags?.genre?.takeIf { it.isNotBlank() },
            year = fileTags?.year ?: 0,
            trackNumber = fileTags?.trackNumber ?: 0,
            discNumber = fileTags?.discNumber ?: 0,
            durationMs = duration.coerceAtLeast(0L),
            uri = uri.toString(),
            source = TrackSource.EXTERNAL,
            replayGainTrackDb = tags.trackGainDb,
            replayGainAlbumDb = tags.albumGainDb,
            replayGainTrackPeak = tags.trackPeak,
            replayGainAlbumPeak = tags.albumPeak,
        )
    } catch (e: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}
