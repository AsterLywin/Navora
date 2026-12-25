package io.github.asterlywin.navora

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.WindowManager
import android.net.Uri
import android.util.Log
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.database.NavoraDatabase
import io.github.asterlywin.navora.core.media.LyricsLoader
import io.github.asterlywin.navora.core.media.MediaStoreScanner
import io.github.asterlywin.navora.core.media.TagEditor
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.core.settingsschema.BackupCodec
import io.github.asterlywin.navora.core.settingsschema.BackupError
import io.github.asterlywin.navora.core.settingsschema.BackupResult
import io.github.asterlywin.navora.core.settingsschema.AppLanguage
import io.github.asterlywin.navora.core.settingsschema.ScreenOrientation
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.settingsschema.UserAgentChoice
import io.github.asterlywin.navora.core.ui.Artwork
import io.github.asterlywin.navora.core.ui.clearArtworkCache
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.MaskEmblem
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.LinearSeekBar
import io.github.asterlywin.navora.core.ui.ShakeDetector
import io.github.asterlywin.navora.core.ui.coverGestures
import io.github.asterlywin.navora.core.ui.formatDuration
import io.github.asterlywin.navora.feature.dsp.DspScreen
import io.github.asterlywin.navora.feature.library.LibraryScreen
import io.github.asterlywin.navora.feature.library.LibraryViewModel
import io.github.asterlywin.navora.feature.nowplaying.NowPlayingScreen
import io.github.asterlywin.navora.feature.playlists.PlaylistsScreen
import io.github.asterlywin.navora.feature.files.FileInfoDialog
import io.github.asterlywin.navora.feature.files.FilesScreen
import io.github.asterlywin.navora.feature.settings.SettingsScreen
import io.github.asterlywin.navora.feature.settings.UpdateUiState
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import io.github.asterlywin.navora.core.settingsschema.ReadyTheme
import io.github.asterlywin.navora.core.settingsschema.ThemeFileCodec
import io.github.asterlywin.navora.core.settingsschema.ThemeFileError
import io.github.asterlywin.navora.core.settingsschema.ThemeFileResult
import io.github.asterlywin.navora.player.service.ServicePlaybackController
import io.github.asterlywin.navora.sources.local.LocalMusicSource
import io.github.asterlywin.navora.sources.local.SafLibrary
import io.github.asterlywin.navora.sources.network.CredentialStore
import io.github.asterlywin.navora.sources.network.NetworkSourceStore
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private lateinit var container: AppContainer
    private var pendingExternalUri by mutableStateOf<Uri?>(null)
    private var pendingShortcut by mutableStateOf<String?>(null)
    private var pendingVoiceQuery by mutableStateOf<String?>(null)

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
        pendingShortcut = intent?.getStringExtra(EXTRA_SHORTCUT)
        pendingVoiceQuery = extractVoiceQuery(intent)
        setContent {
            val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
            // W5 window behaviour, re-applied whenever the settings change.
            LaunchedEffect(
                settings.keepScreenOn,
                settings.hideStatusBar,
                settings.orientation,
            ) {
                if (settings.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                val insetsController =
                    WindowCompat.getInsetsController(window, window.decorView)
                if (settings.hideStatusBar) {
                    insetsController.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    insetsController.hide(WindowInsetsCompat.Type.statusBars())
                } else {
                    insetsController.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                    insetsController.show(WindowInsetsCompat.Type.statusBars())
                }
                requestedOrientation = when (settings.orientation) {
                    ScreenOrientation.SYSTEM -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    ScreenOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    ScreenOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                }
            }
            // W5 night schedule: dark inside the night window. Recomputed on
            // settings change/recomposition; crossing the boundary while the
            // app sits open flips on the next settings change, not by clock.
            val effectiveThemeMode =
                if (settings.nightScheduleEnabled &&
                    settings.isNightAt(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
                ) {
                    ThemeMode.DARK
                } else {
                    settings.themeMode
                }
            // A corrupt/missing installed theme falls back to the ready
            // theme; it can never break the app (phase 7 acceptance).
            val fileTheme = remember(settings.activeFileThemeId) {
                container.themeStore.get(settings.activeFileThemeId)
            }
            NavoraTheme(
                themeMode = effectiveThemeMode,
                accent = settings.accent,
                readyTheme = settings.readyTheme,
                fontChoice = settings.fontChoice,
                textScalePercent = settings.textScalePercent,
                fileTheme = fileTheme,
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    NavoraApp(
                        container = container,
                        externalUri = pendingExternalUri,
                        onExternalConsumed = { pendingExternalUri = null },
                        onLanguageChanged = { recreate() },
                        shortcut = pendingShortcut,
                        onShortcutConsumed = { pendingShortcut = null },
                        voiceQuery = pendingVoiceQuery,
                        onVoiceQueryConsumed = { pendingVoiceQuery = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingExternalUri = extractAudioUri(intent)
        pendingShortcut = intent.getStringExtra(EXTRA_SHORTCUT)
        pendingVoiceQuery = extractVoiceQuery(intent)
    }

    /** Assistant/voice search: "play <query>" arrives as MEDIA_PLAY_FROM_SEARCH. */
    private fun extractVoiceQuery(intent: Intent?): String? {
        if (intent?.action != "android.media.action.MEDIA_PLAY_FROM_SEARCH") return null
        return intent.getStringExtra(android.app.SearchManager.QUERY)
            ?.trim()?.takeIf { it.isNotEmpty() }
            ?: intent.getStringExtra("query")?.trim()?.takeIf { it.isNotEmpty() }
            ?: ""
    }

    companion object {
        /** W5 UserAgentChoice.BROWSER: a common mobile browser UA string. */
        const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        const val EXTRA_SHORTCUT = "shortcut"
        const val SHORTCUT_RESUME = "resume"
        const val SHORTCUT_SHUFFLE_ALL = "shuffle_all"
        const val SHORTCUT_FAVORITES = "favorites"
        const val SHORTCUT_NOW_PLAYING = "now_playing"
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
    val settingsStore = SettingsStore(context)
    val localSource = LocalMusicSource(scanner, repository) {
        settingsStore.settings.value.skipShortTracksSeconds
    }
    val safLibrary = SafLibrary(context.applicationContext)
    val tagEditor = TagEditor(context.contentResolver, context.cacheDir)
    val lyricsLoader = LyricsLoader(context.contentResolver, tagEditor)
    val controller = ServicePlaybackController(context)
    val networkStore = NetworkSourceStore(context, CredentialStore(context))
    // Phase 7: online lyrics, GitHub updates, installed file themes.
    val httpFetcher = UrlConnectionFetcher(UpdateManager.userAgent(context))
    val onlineLyrics = OnlineLyricsRepository(context.cacheDir, httpFetcher)
    val updateManager = UpdateManager(context, httpFetcher, BuildConfig.VERSION_NAME)
    val themeStore = ThemeStore(context.filesDir)
    val excludedFolders = MutableStateFlow<Set<String>>(emptySet())
}

internal enum class Destination { LIBRARY, PLAYLISTS, FILES, SOUND, SETTINGS }

/**
 * W1 navigation skeleton (AIMP audit G1): content destinations form a real
 * back stack; now-playing is a layer over content, not a peer destination.
 * Pure logic so back behaviour is unit-testable without a device.
 */
internal class NavBackStack {
    private val stack = mutableListOf(Destination.LIBRARY)
    val current: Destination get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1
    fun navigate(destination: Destination) {
        if (destination == current) return
        // Returning to a destination already in the stack pops back to it
        // instead of growing duplicates (AIMP drawer behaviour).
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

@Composable
private fun NavoraApp(
    container: AppContainer,
    externalUri: Uri?,
    onExternalConsumed: () -> Unit,
    onLanguageChanged: () -> Unit,
    shortcut: String? = null,
    onShortcutConsumed: () -> Unit = {},
    voiceQuery: String? = null,
    onVoiceQueryConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
    val backStack = remember { NavBackStack() }
    var destination by remember { mutableStateOf(backStack.current) }
    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    // Mirrored as Compose state: reading backStack.canGoBack alone would not
    // recompose this scope (destination is only read in Scaffold lambdas),
    // leaving BackHandler disabled.
    var canGoBack by remember { mutableStateOf(backStack.canGoBack) }
    fun navigate(dest: Destination) {
        nowPlayingOpen = false
        backStack.navigate(dest)
        destination = backStack.current
        canGoBack = backStack.canGoBack
    }
    // System back: close the now-playing layer first, then pop the content
    // stack; only at the root does back leave the app (audit G1).
    BackHandler(enabled = nowPlayingOpen || canGoBack) {
        if (nowPlayingOpen) {
            nowPlayingOpen = false
        } else if (backStack.back()) {
            destination = backStack.current
            canGoBack = backStack.canGoBack
        }
    }
    var addToPlaylistTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    // W6 gestures + shake (audit §4-6). Every action is a real capability.
    fun volumeSteps(steps: Int) {
        if (steps == 0) return
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return
        repeat(kotlin.math.abs(steps)) {
            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (steps > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                0,
            )
        }
    }
    fun gestureAction(action: GestureAction) {
        val controller = container.controller
        val track = controller.state.value.currentTrack
        when (action) {
            GestureAction.NONE -> Unit
            GestureAction.PLAY_PAUSE -> controller.togglePlayPause()
            GestureAction.NEXT_TRACK -> controller.next()
            GestureAction.PREVIOUS_TRACK -> controller.previous()
            GestureAction.NEXT_ALBUM -> controller.nextAlbum()
            GestureAction.PREVIOUS_ALBUM -> controller.previousAlbum()
            GestureAction.SEEK_FORWARD -> controller.seekForward()
            GestureAction.SEEK_BACKWARD -> controller.seekBackward()
            GestureAction.RESTART_TRACK -> controller.seekTo(0L)
            GestureAction.TOGGLE_SHUFFLE -> controller.toggleShuffle()
            GestureAction.CYCLE_REPEAT -> controller.cycleRepeat()
            GestureAction.ADD_BOOKMARK -> if (track != null) {
                val position = controller.state.value.positionMs
                scope.launch {
                    runCatching { container.repository.addBookmark(track.id, position) }
                }
            }
            GestureAction.TOGGLE_FAVORITE -> if (track != null) {
                scope.launch {
                    runCatching {
                        container.repository.setFavorite(track.id, !track.isFavorite)
                    }
                }
            }
            GestureAction.SEND_TO_PLAYLIST -> if (track != null) {
                addToPlaylistTracks = listOf(track)
            }
            GestureAction.GO_TO_LIBRARY -> navigate(Destination.LIBRARY)
            GestureAction.GO_TO_PLAYLISTS -> navigate(Destination.PLAYLISTS)
            GestureAction.STOP -> controller.stop()
            GestureAction.VOLUME -> volumeSteps(1)
        }
    }
    // Shake for next track; sensor only registered while enabled.
    DisposableEffect(settings.shakeEnabled, settings.shakeSensitivity) {
        if (!settings.shakeEnabled) {
            onDispose { }
        } else {
            val sensorManager =
                context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val accelerometer =
                sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            val detector = ShakeDetector(settings.shakeSensitivity)
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    if (detector.feed(
                            event.values[0], event.values[1], event.values[2],
                            event.timestamp / 1_000_000L,
                        )
                    ) {
                        container.controller.next()
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            if (sensorManager != null && accelerometer != null) {
                sensorManager.registerListener(
                    listener, accelerometer, SensorManager.SENSOR_DELAY_GAME,
                )
            }
            onDispose { sensorManager?.unregisterListener(listener) }
        }
    }
    var scanning by remember { mutableStateOf(false) }
    var scanFailed by remember { mutableStateOf(false) }
    var infoTrack by remember { mutableStateOf<Track?>(null) }
    var pendingRestore by remember { mutableStateOf<NavoraBackup?>(null) }
    var installedThemes by remember { mutableStateOf(container.themeStore.list()) }
    var updateState by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    var downloadedUpdate by remember { mutableStateOf<java.io.File?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val configuration = LocalConfiguration.current
    // Landscape phones and tablets get a navigation rail (phase 5 layout).
    val wideLayout = configuration.screenWidthDp >= 600 ||
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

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
    // Rescan when the media store changes under us (W5: setting can stop
    // the observer; toggling it cancels/restarts this effect).
    LaunchedEffect(hasPermission, settings.scanOnMediaChange) {
        if (hasPermission && settings.scanOnMediaChange) {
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
                if (settings.importPlayImmediately) {
                    container.controller.playQueue(listOf(track), 0)
                    nowPlayingOpen = true
                } else {
                    // W5: add to the library and show it, without playing.
                    navigate(Destination.LIBRARY)
                    scope.launch {
                        snackbar.showSnackbar(
                            resources.getString(R.string.external_added_to_library),
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("NavoraApp", "Opening external file failed", e)
            }
        }
    }

    // Launcher shortcuts (phase 5).
    LaunchedEffect(shortcut, hasPermission) {
        val action = shortcut ?: return@LaunchedEffect
        if (!hasPermission && action != MainActivity.SHORTCUT_NOW_PLAYING) {
            return@LaunchedEffect
        }
        onShortcutConsumed()
        when (action) {
            MainActivity.SHORTCUT_RESUME -> container.controller.play()
            MainActivity.SHORTCUT_NOW_PLAYING -> nowPlayingOpen = true
            MainActivity.SHORTCUT_SHUFFLE_ALL -> {
                val tracks = withContext(Dispatchers.IO) {
                    runCatching { container.repository.allTracksOnce() }
                        .getOrDefault(emptyList())
                }
                if (tracks.isNotEmpty()) {
                    container.controller.playQueue(tracks, 0)
                    container.controller.setShuffle(true)
                    nowPlayingOpen = true
                }
            }
            MainActivity.SHORTCUT_FAVORITES -> {
                val tracks = withContext(Dispatchers.IO) {
                    runCatching { container.repository.allTracksOnce() }
                        .getOrDefault(emptyList())
                }.filter { it.isFavorite }
                if (tracks.isNotEmpty()) {
                    container.controller.playQueue(tracks, 0)
                    nowPlayingOpen = true
                }
            }
        }
    }

    // Voice search: play the best library matches for the spoken query.
    LaunchedEffect(voiceQuery, hasPermission) {
        val query = voiceQuery ?: return@LaunchedEffect
        if (!hasPermission) return@LaunchedEffect
        onVoiceQueryConsumed()
        val tracks = withContext(Dispatchers.IO) {
            runCatching { container.repository.allTracksOnce() }.getOrDefault(emptyList())
        }
        val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val matches = if (words.isEmpty()) {
            tracks
        } else {
            tracks.filter { track ->
                val haystack = "${track.title} ${track.artistDisplay} ${track.album}"
                    .lowercase()
                words.all { it in haystack }
            }
        }
        if (matches.isNotEmpty()) {
            container.controller.playQueue(matches, 0)
            nowPlayingOpen = true
        }
    }

    // Phase 5 backup / settings file flows. Writing goes through the system
    // file picker; reading validates fully before anything is applied, and
    // a restore always asks for confirmation first.
    fun showMessage(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    // W2: host track actions (share/copy/move/ringtone/delete/bookmark) for
    // the full AIMP track menu in every list.
    val trackActions = rememberTrackActions(
        repository = container.repository,
        controller = container.controller,
        onFileInfo = { infoTrack = it },
        onSendToPlaylists = { addToPlaylistTracks = it },
        onOpenQueue = { nowPlayingOpen = true },
        showMessage = ::showMessage,
    )

    fun checkForUpdate(announce: Boolean) {
        if (updateState is UpdateUiState.Checking ||
            updateState is UpdateUiState.Downloading
        ) {
            return
        }
        updateState = UpdateUiState.Checking
        scope.launch {
            updateState = when (val result = container.updateManager.check()) {
                is UpdateCheckResult.Available -> {
                    if (announce) {
                        showMessage(
                            resources.getString(
                                R.string.update_available_snackbar,
                                result.release.versionName,
                            ),
                        )
                    }
                    UpdateUiState.Available(result.release)
                }
                UpdateCheckResult.UpToDate -> UpdateUiState.UpToDate
                is UpdateCheckResult.Failed -> UpdateUiState.Failed(
                    updateErrorMessageRes(result.error),
                )
            }
        }
    }

    // Opt-in update check at start (phase 7); silent unless one is available.
    LaunchedEffect(settings.updateCheckOnStart) {
        if (settings.updateCheckOnStart) checkForUpdate(announce = true)
    }
    val backupCreateLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val (playlists, trackData, bookmarks) =
                        container.repository.exportBackupData()
                    val backup = NavoraBackup(
                        createdAtMs = System.currentTimeMillis(),
                        settings = settings.toMap(),
                        playlists = playlists,
                        trackData = trackData,
                        bookmarks = bookmarks,
                    )
                    val text = BackupCodec.encodeBackup(backup)
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(text.encodeToByteArray())
                    } ?: error("No output stream")
                }
            }
            showMessage(
                resources.getString(
                    if (result.isSuccess) R.string.backup_done else R.string.backup_failed,
                ),
            )
        }
    }
    val backupRestoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val decoded = withContext(Dispatchers.IO) {
                readBackupText(context, uri)?.let { BackupCodec.decodeBackup(it) }
                    ?: BackupResult.Failed(BackupError.CORRUPT)
            }
            when (decoded) {
                is BackupResult.Ok -> pendingRestore = decoded.value
                is BackupResult.Failed -> showMessage(
                    resources.getString(
                        when (decoded.error) {
                            BackupError.CORRUPT -> R.string.backup_corrupt
                            BackupError.UNSUPPORTED_VERSION -> R.string.backup_unsupported
                            BackupError.TOO_LARGE -> R.string.backup_too_large
                        },
                    ),
                )
            }
        }
    }
    val settingsExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = BackupCodec.encodeSettings(settings)
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(text.encodeToByteArray())
                    } ?: error("No output stream")
                }
            }
            showMessage(
                resources.getString(
                    if (result.isSuccess) {
                        R.string.settings_export_done
                    } else {
                        R.string.backup_failed
                    },
                ),
            )
        }
    }
    val settingsImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val decoded = withContext(Dispatchers.IO) {
                readBackupText(context, uri)?.let { BackupCodec.decodeSettings(it) }
                    ?: BackupResult.Failed(BackupError.CORRUPT)
            }
            when (decoded) {
                is BackupResult.Ok -> {
                    val languageChanged = decoded.value.language != settings.language
                    container.settingsStore.update { decoded.value }
                    showMessage(resources.getString(R.string.settings_import_done))
                    if (languageChanged) onLanguageChanged()
                }
                is BackupResult.Failed -> showMessage(
                    resources.getString(
                        when (decoded.error) {
                            BackupError.CORRUPT -> R.string.settings_file_corrupt
                            BackupError.UNSUPPORTED_VERSION ->
                                R.string.settings_file_unsupported
                            BackupError.TOO_LARGE -> R.string.settings_file_too_large
                        },
                    ),
                )
            }
        }
    }

    // Phase 7 theme file flows: import validates before installing;
    // export writes the chosen installed theme or the current ready look.
    var themeExportTarget by remember { mutableStateOf<FileTheme?>(null) }
    val themeImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val text = readCappedText(context, uri, ThemeFileCodec.MAX_BYTES)
                if (text == null) {
                    ThemeFileResult.Failed(ThemeFileError.CORRUPT)
                } else {
                    container.themeStore.install(text)
                }
            }
            when (result) {
                is ThemeFileResult.Ok -> {
                    installedThemes = container.themeStore.list()
                    showMessage(
                        resources.getString(R.string.theme_imported, result.theme.name),
                    )
                }
                is ThemeFileResult.Failed -> showMessage(
                    resources.getString(
                        when (result.error) {
                            ThemeFileError.CORRUPT -> R.string.theme_import_corrupt
                            ThemeFileError.UNSUPPORTED_VERSION ->
                                R.string.theme_import_unsupported
                            ThemeFileError.TOO_LARGE -> R.string.theme_import_too_large
                            ThemeFileError.INVALID_COLORS ->
                                R.string.theme_import_invalid_colors
                        },
                    ),
                )
            }
        }
    }
    val themeExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val theme = themeExportTarget
        themeExportTarget = null
        if (uri == null || theme == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(ThemeFileCodec.encode(theme).encodeToByteArray())
                    } ?: error("No output stream")
                }
            }
            showMessage(
                resources.getString(
                    if (result.isSuccess) R.string.theme_exported else R.string.backup_failed,
                ),
            )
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
            Button(
                onClick = { permissionLauncher.launch(audioPermission) },
                // Sharp identity corner + silver edge, not the soft M3 pill.
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Text(stringResource(R.string.permission_grant))
            }
        }
        return
    }

    val playback by container.controller.state.collectAsStateWithLifecycle()

    val destinations = listOf(
        Triple(Destination.LIBRARY, Icons.Filled.LibraryMusic, R.string.nav_library),
        Triple(Destination.PLAYLISTS, Icons.Filled.QueueMusic, R.string.nav_playlists),
        Triple(Destination.FILES, Icons.Filled.Folder, R.string.nav_files),
        Triple(Destination.SOUND, Icons.Filled.Equalizer, R.string.nav_sound),
        Triple(Destination.SETTINGS, Icons.Filled.Settings, R.string.nav_settings),
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Column {
                if (!nowPlayingOpen && playback.currentTrack != null) {
                    MiniPlayer(
                        playback = playback,
                        onOpen = { nowPlayingOpen = true },
                        onTogglePlayPause = { container.controller.togglePlayPause() },
                        onPrevious = { container.controller.previous() },
                        onNext = { container.controller.next() },
                        onSeek = { container.controller.seekTo(it) },
                        gesturesEnabled = settings.gesturesEnabled,
                        gestureActions = settings.gestureActions,
                        onGestureAction = { gestureAction(it) },
                        onVolumeSteps = { volumeSteps(it) },
                    )
                    CrackDivider()
                }
                if (!wideLayout) {
                    NavigationBar {
                        destinations.forEach { (dest, icon, labelRes) ->
                            NavigationBarItem(
                                selected = destination == dest,
                                onClick = { navigate(dest) },
                                icon = { Icon(icon, contentDescription = null) },
                                label = { Text(stringResource(labelRes), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding)) {
            if (wideLayout) {
                NavigationRail {
                    destinations.forEach { (dest, icon, labelRes) ->
                        NavigationRailItem(
                            selected = destination == dest,
                            onClick = { navigate(dest) },
                            icon = { Icon(icon, contentDescription = null) },
                            label = { Text(stringResource(labelRes), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
        Column(Modifier.weight(1f).fillMaxSize()) {
            // Scan status lives in a header strip above the content, never
            // floating over the search field (screenshot defect, audit G4).
            if (scanning) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.scanning),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                    )
                }
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else if (scanFailed) {
                Text(
                    text = stringResource(R.string.scan_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            Box(Modifier.weight(1f).fillMaxSize()) {
            val saveableStateHolder = rememberSaveableStateHolder()
            saveableStateHolder.SaveableStateProvider(destination.name) {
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
                            initialLayout = settings.libraryLayout,
                            initialGridColumns = settings.libraryGridColumns,
                            initialPinnedFolders = settings.pinnedFolders,
                            onLayoutChanged = { layout, columns ->
                                container.settingsStore.update {
                                    it.copy(
                                        libraryLayout = layout,
                                        libraryGridColumns = columns,
                                    )
                                }
                            },
                            onPinnedFoldersChanged = { pinned ->
                                container.settingsStore.update {
                                    it.copy(pinnedFolders = pinned)
                                }
                            },
                        ),
                    )
                    LibraryScreen(
                        viewModel = viewModel,
                        controller = container.controller,
                        onAddToPlaylist = { addToPlaylistTracks = it },
                        trackActions = trackActions,
                    )
                }
                Destination.PLAYLISTS -> PlaylistsScreen(
                    repository = container.repository,
                    controller = container.controller,
                    smartAutoUpdateDefault = settings.smartPlaylistAutoUpdate,
                    trackActions = trackActions,
                    askPlaylistName = settings.askPlaylistName,
                    showNumbers = settings.playlistShowNumbers,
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
                    networkStore = container.networkStore,
                    networkTimeoutMs = settings.networkTimeoutSeconds * 1000,
                    showHiddenFolders = settings.showHiddenFolders,
                    userAgent = when (settings.userAgent) {
                        UserAgentChoice.BROWSER -> MainActivity.BROWSER_USER_AGENT
                        UserAgentChoice.NAVORA -> "Navora"
                    },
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
                        onCreateBackup = {
                            backupCreateLauncher.launch("navora-backup.json")
                        },
                        onRestoreBackup = {
                            backupRestoreLauncher.launch(
                                arrayOf("application/json", "text/plain", "*/*"),
                            )
                        },
                        onExportSettings = {
                            settingsExportLauncher.launch("navora-settings.json")
                        },
                        onImportSettings = {
                            settingsImportLauncher.launch(
                                arrayOf("application/json", "text/plain", "*/*"),
                            )
                        },
                        installedThemes = installedThemes,
                        onImportTheme = {
                            themeImportLauncher.launch(
                                arrayOf("application/json", "text/plain", "*/*"),
                            )
                        },
                        onExportTheme = { theme ->
                            val target = theme ?: currentLookAsFileTheme(settings)
                            themeExportTarget = target
                            themeExportLauncher.launch(
                                "navora-theme-${target.id}.json",
                            )
                        },
                        onDeleteTheme = { theme ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    container.themeStore.delete(theme.id)
                                }
                                installedThemes = container.themeStore.list()
                                if (settings.activeFileThemeId == theme.id) {
                                    container.settingsStore.update {
                                        it.copy(activeFileThemeId = null)
                                    }
                                }
                                showMessage(
                                    resources.getString(R.string.theme_deleted),
                                )
                            }
                        },
                        updateState = updateState,
                        onCheckUpdate = { checkForUpdate(announce = false) },
                        onDownloadUpdate = { release ->
                            updateState = UpdateUiState.Downloading
                            scope.launch {
                                when (
                                    val result =
                                        container.updateManager.download(release)
                                ) {
                                    is UpdateDownloadResult.Ready -> {
                                        downloadedUpdate = result.file
                                        updateState = UpdateUiState.Ready(release)
                                    }
                                    is UpdateDownloadResult.Failed ->
                                        updateState = UpdateUiState.Failed(
                                            updateErrorMessageRes(result.error),
                                        )
                                }
                            }
                        },
                        onInstallUpdate = {
                            val file = downloadedUpdate
                            if (file != null) {
                                if (container.updateManager.canInstallPackages()) {
                                    runCatching {
                                        context.startActivity(
                                            container.updateManager.installIntent(file),
                                        )
                                    }.onFailure {
                                        Log.e("NavoraApp", "Installer launch failed", it)
                                    }
                                } else {
                                    showMessage(
                                        resources.getString(
                                            R.string.update_install_permission,
                                        ),
                                    )
                                    runCatching {
                                        context.startActivity(
                                            Intent(
                                                android.provider.Settings
                                                    .ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                                Uri.parse("package:" + context.packageName),
                                            ),
                                        )
                                    }
                                }
                            }
                        },
                        // W5 settings actions.
                        onOpenSound = { navigate(Destination.SOUND) },
                        onOpenNotificationSettings = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        android.provider.Settings
                                            .ACTION_APP_NOTIFICATION_SETTINGS,
                                    ).putExtra(
                                        android.provider.Settings.EXTRA_APP_PACKAGE,
                                        context.packageName,
                                    ),
                                )
                            }.onFailure {
                                Log.e("NavoraApp", "Notification settings failed", it)
                            }
                        },
                        onOpenPermissions = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        android.provider.Settings
                                            .ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:" + context.packageName),
                                    ),
                                )
                            }.onFailure {
                                Log.e("NavoraApp", "App permissions failed", it)
                            }
                        },
                        onOpenBatterySettings = {
                            // The per-app request intent needs a manifest
                            // permission Navora does not declare; the system
                            // battery-optimization list needs none.
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        android.provider.Settings
                                            .ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
                                    ),
                                )
                            }.onFailure {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            android.provider.Settings
                                                .ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.parse("package:" + context.packageName),
                                        ),
                                    )
                                }
                            }
                        },
                        onRemoveMissing = { rescan() },
                        onFlushCoverCache = {
                            scope.launch(Dispatchers.IO) {
                                runCatching { clearArtworkCache(context) }
                                    .onFailure {
                                        Log.e("NavoraApp", "Cover cache flush failed", it)
                                    }
                            }
                        },
                    )
                }
            }
            }
            if (nowPlayingOpen) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize()) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = { nowPlayingOpen = false }) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.nav_now_playing),
                                )
                            }
                            Text(
                                text = stringResource(R.string.nav_now_playing),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxSize()) {
                    NowPlayingScreen(
                    controller = container.controller,
                    onToggleFavorite = { track ->
                        scope.launch {
                            runCatching {
                                container.repository.setFavorite(track.id, !track.isFavorite)
                            }.onFailure { Log.e("NavoraApp", "Favorite toggle failed", it) }
                        }
                    },
                    onOpenEqualizer = { navigate(Destination.SOUND) },
                    repository = container.repository,
                    onSmartShuffleChanged = { enabled ->
                        container.settingsStore.update { it.copy(smartShuffle = enabled) }
                    },
                    lyricsLoader = { track ->
                        container.lyricsLoader.load(track, settings.preferSidecarLyrics)
                    },
                    showLyrics = settings.showLyrics,
                    onOpenFileInfo = { infoTrack = it },
                    onlineLyricsFetcher = { track ->
                        container.onlineLyrics.fetch(track)
                    },
                    onlineLyricsAccept = { track, candidate ->
                        container.onlineLyrics.accept(track, candidate)
                    },
                    onlineLyricsAuto = settings.onlineLyricsAuto,
                    trackActions = trackActions,
                    wordByWordLyrics = settings.wordByWordLyrics,
                    speed = settings.speed,
                    onSpeedChange = { newSpeed ->
                        container.settingsStore.update { it.copy(speed = newSpeed) }
                    },
                    gesturesEnabled = settings.gesturesEnabled,
                    gestureActions = settings.gestureActions,
                    onGestureAction = { gestureAction(it) },
                    onVolumeSteps = { volumeSteps(it) },
                    )
                        }
                    }
                }
            }
            }
        }
        }
    }

    pendingRestore?.let { backup ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text(stringResource(R.string.restore_confirm_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.restore_confirm_body))
                    Spacer(Modifier.size(8.dp))
                    Text(
                        stringResource(
                            R.string.restore_confirm_summary,
                            backup.playlists.size,
                            backup.bookmarks.size,
                            backup.trackData.size,
                        ),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRestore = null
                        scope.launch {
                            // Database first (one transaction), then settings:
                            // a failure leaves current data untouched.
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    container.repository.restoreBackupData(backup)
                                }
                            }
                            result.onSuccess { report ->
                                val restoredSettings =
                                    io.github.asterlywin.navora.core.settingsschema
                                        .NavoraSettings.fromMap(backup.settings)
                                val languageChanged =
                                    restoredSettings.language != settings.language
                                container.settingsStore.update { restoredSettings }
                                showMessage(
                                    resources.getString(
                                        R.string.restore_done,
                                        report.playlistsRestored,
                                        report.bookmarksRestored,
                                    ),
                                )
                                if (languageChanged) onLanguageChanged()
                            }.onFailure { error ->
                                Log.e("NavoraApp", "Restore failed", error)
                                showMessage(resources.getString(R.string.restore_failed))
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.restore_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text(stringResource(R.string.restore_cancel))
                }
            },
        )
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

    if (addToPlaylistTracks.isNotEmpty()) {
        AddToPlaylistDialog(
            container = container,
            tracks = addToPlaylistTracks,
            onDismiss = { addToPlaylistTracks = emptyList() },
        )
    }
}

/**
 * Mini-player at audit density (§4.2): linear seek 13.3dp full width above a
 * 64dp bar — cover 50dp, title 14.7sp, artist+album 10.7sp, prev/next 32dp,
 * play 37.3dp. Tapping the text area opens the now-playing layer.
 */
@Composable
internal fun MiniPlayer(
    playback: io.github.asterlywin.navora.player.api.PlaybackState,
    onOpen: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    gesturesEnabled: Boolean = false,
    gestureActions: Map<
        io.github.asterlywin.navora.core.settingsschema.GestureSlot,
        GestureAction,
        > = io.github.asterlywin.navora.core.settingsschema.DEFAULT_GESTURE_ACTIONS,
    onGestureAction: (GestureAction) -> Unit = {},
    onVolumeSteps: (Int) -> Unit = {},
) {
    val track = playback.currentTrack ?: return
    val seekLabel = stringResource(R.string.mini_seek)
    val duration = playback.durationMs.coerceAtLeast(1L)
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    val shownPosition = scrubbing?.let { (it * duration).toLong() }
        ?: playback.positionMs
    Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
        LinearSeekBar(
            fraction = (shownPosition.toFloat() / duration).coerceIn(0f, 1f),
            contentDescription = seekLabel,
            onSeekFraction = { fraction ->
                scrubbing = fraction
                onSeek((fraction * duration).toLong())
                scrubbing = null
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(13.3.dp),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 5.3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(track.artworkUri, null, Modifier.size(50.dp))
            Column(
                Modifier
                    .weight(1f)
                    // Horizontal swipe = assigned swipe action; tap still opens.
                    .coverGestures(
                        enabled = gesturesEnabled,
                        actions = gestureActions,
                        onAction = onGestureAction,
                        onVolumeSteps = onVolumeSteps,
                    )
                    .clickable(onClick = onOpen)
                    .padding(horizontal = 10.dp),
            ) {
                Text(
                    text = track.title,
                    fontSize = 14.7.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = listOf(track.artistDisplay, track.album)
                    .filter { it.isNotBlank() }.joinToString(" • ")
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 10.7.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "${formatDuration(shownPosition)} / " +
                        formatDuration(playback.durationMs),
                    fontSize = 10.7.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            IconButton(onClick = onPrevious, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Filled.SkipPrevious,
                    contentDescription = stringResource(R.string.mini_previous),
                    modifier = Modifier.size(24.dp),
                )
            }
            IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(37.3.dp)) {
                Icon(
                    if (playback.isPlaying) Icons.Filled.Pause
                    else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(
                        if (playback.isPlaying) R.string.mini_pause
                        else R.string.mini_play,
                    ),
                    tint = if (playback.isPlaying) {
                        NavoraIdentity.LiveRed
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.size(28.dp),
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Filled.SkipNext,
                    contentDescription = stringResource(R.string.mini_next),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
private fun AddToPlaylistDialog(
    container: AppContainer,
    tracks: List<Track>,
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
                                    container.repository.addToPlaylist(playlist.id, tracks.map { it.id })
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
                                val id = container.repository.createPlaylist(tracks.first().title)
                                container.repository.addToPlaylist(id, tracks.map { it.id })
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

/**
 * Reads a backup/settings file with a hard size cap: an oversized or
 * unreadable file returns null and is refused as corrupt, never OOM.
 */
private fun readBackupText(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val buffer = ByteArray(64 * 1024)
        val output = java.io.ByteArrayOutputStream()
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            if (output.size() > BackupCodec.MAX_BYTES) return@runCatching null
        }
        output.toByteArray().decodeToString()
    }
}.getOrNull()

/** Maps an update failure to its fa/en settings string. */
private fun updateErrorMessageRes(error: UpdateError): Int = when (error) {
    UpdateError.OFFLINE ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_offline
    UpdateError.SERVER ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_server
    UpdateError.BAD_RESPONSE ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_bad
    UpdateError.DOWNLOAD_FAILED ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_download
    UpdateError.DIGEST_MISMATCH ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_digest
    UpdateError.SIGNATURE_MISMATCH ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_signature
    UpdateError.NOT_NEWER ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_not_newer
}

/** The current ready-theme look as an exportable file theme. */
private fun currentLookAsFileTheme(
    settings: io.github.asterlywin.navora.core.settingsschema.NavoraSettings,
): FileTheme {
    val dark = settings.readyTheme != ReadyTheme.PORCELAIN &&
        settings.themeMode != io.github.asterlywin.navora.core.settingsschema.ThemeMode.LIGHT
    return when (settings.readyTheme) {
        ReadyTheme.MIDNIGHT -> FileTheme(
            name = "Midnight", author = "Navora", dark = true,
            background = 0xFF060A14, card = 0xFF0D1524, border = 0xFF24334D,
            text = 0xFFEDF2FA, textSecondary = 0xFF93A5C4,
            accent = settings.accent.argb, live = 0xFFE11D2E,
            font = settings.fontChoice, textScalePercent = settings.textScalePercent,
        )
        ReadyTheme.CRIMSON -> FileTheme(
            name = "Crimson", author = "Navora", dark = true,
            background = 0xFF0D0507, card = 0xFF1A0B0F, border = 0xFF3D1A22,
            text = 0xFFF7ECEE, textSecondary = 0xFFB98E97,
            accent = settings.accent.argb, live = 0xFFE11D2E,
            font = settings.fontChoice, textScalePercent = settings.textScalePercent,
        )
        ReadyTheme.GRAPHITE -> FileTheme(
            name = "Graphite", author = "Navora", dark = true,
            background = 0xFF101112, card = 0xFF1B1C1E, border = 0xFF34363A,
            text = 0xFFF0F0F0, textSecondary = 0xFFA3A6AB,
            accent = settings.accent.argb, live = 0xFFE11D2E,
            font = settings.fontChoice, textScalePercent = settings.textScalePercent,
        )
        ReadyTheme.PORCELAIN -> FileTheme(
            name = "Porcelain", author = "Navora", dark = false,
            background = 0xFFF2F3F5, card = 0xFFFFFFFF, border = 0xFFC9CED6,
            text = 0xFF0B0C0E, textSecondary = 0xFF4C545E,
            accent = settings.accent.argb, live = 0xFFE11D2E,
            font = settings.fontChoice, textScalePercent = settings.textScalePercent,
        )
        ReadyTheme.SHADOW_MASK -> if (dark) {
            FileTheme(
                name = "Shadow Mask", author = "Navora", dark = true,
                background = 0xFF050607, card = 0xFF101214, border = 0xFF2A2E33,
                text = 0xFFF2F3F5, textSecondary = 0xFF9AA3AD,
                accent = settings.accent.argb, live = 0xFFE11D2E,
                font = settings.fontChoice,
                textScalePercent = settings.textScalePercent,
            )
        } else {
            FileTheme(
                name = "Shadow Mask Light", author = "Navora", dark = false,
                background = 0xFFF2F3F5, card = 0xFFFFFFFF, border = 0xFFC9CED6,
                text = 0xFF0B0C0E, textSecondary = 0xFF4C545E,
                accent = settings.accent.argb, live = 0xFFE11D2E,
                font = settings.fontChoice,
                textScalePercent = settings.textScalePercent,
            )
        }
    }
}

/** Reads a small text file with a hard cap; oversized/unreadable = null. */
private fun readCappedText(context: Context, uri: Uri, maxBytes: Int): String? =
    runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(32 * 1024)
            val output = java.io.ByteArrayOutputStream()
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
                if (output.size() > maxBytes) return@runCatching null
            }
            output.toByteArray().decodeToString()
        }
    }.getOrNull()
