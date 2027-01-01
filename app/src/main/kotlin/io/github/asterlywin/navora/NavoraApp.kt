package io.github.asterlywin.navora
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.util.Log
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.DrawerState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.asterlywin.navora.core.domain.PlaybackStatsPolicy
import io.github.asterlywin.navora.core.dspmath.GenreEq
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import io.github.asterlywin.navora.core.media.IncrementalScan
import io.github.asterlywin.navora.core.media.ReplayGainAnalyzer
import io.github.asterlywin.navora.core.model.GoToTarget
import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.BackupRestoreMode
import io.github.asterlywin.navora.core.model.BackupRestoreOptions
import io.github.asterlywin.navora.core.model.BackupSection
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.model.FolderExclusions
import io.github.asterlywin.navora.core.model.ScanRules
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.core.settingsschema.BackupCodec
import io.github.asterlywin.navora.core.settingsschema.spec
import io.github.asterlywin.navora.core.settingsschema.BackupError
import io.github.asterlywin.navora.core.settingsschema.BackupResult
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.settingsschema.tempoAfterSteps
import io.github.asterlywin.navora.core.ui.Artwork
import io.github.asterlywin.navora.core.ui.clearArtworkCache
import io.github.asterlywin.navora.core.ui.MaskEmblem
import io.github.asterlywin.navora.core.ui.GestureFeedback
import io.github.asterlywin.navora.core.ui.formatDuration
import io.github.asterlywin.navora.core.ui.SelectionActionBar
import io.github.asterlywin.navora.core.ui.SelectionHeader
import io.github.asterlywin.navora.core.ui.SelectionToolbarState
import io.github.asterlywin.navora.core.ui.CloseDragCallbacks
import io.github.asterlywin.navora.core.ui.HorizontalCloseDragCallbacks
import io.github.asterlywin.navora.core.ui.playerSheet
import io.github.asterlywin.navora.core.ui.playerSheetMini
import io.github.asterlywin.navora.core.ui.rememberPlayerSheetState
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import io.github.asterlywin.navora.core.ui.AnimatedOverlay
import io.github.asterlywin.navora.core.ui.NavoraDialog
import io.github.asterlywin.navora.feature.dsp.DspScreen
import io.github.asterlywin.navora.feature.library.LibraryScreen
import io.github.asterlywin.navora.feature.library.LibraryTab
import io.github.asterlywin.navora.feature.library.LibraryViewModel
import io.github.asterlywin.navora.feature.nowplaying.BookmarkManagerScreen
import io.github.asterlywin.navora.feature.nowplaying.NowPlayingScreen
import io.github.asterlywin.navora.feature.nowplaying.QueueManagerScreen
import io.github.asterlywin.navora.feature.playlists.PlaylistsScreen
import io.github.asterlywin.navora.feature.playlists.ResumeOrigin
import io.github.asterlywin.navora.feature.files.FileInfoDialog
import io.github.asterlywin.navora.feature.files.FilesScreen
import io.github.asterlywin.navora.feature.settings.SettingsScreen
import io.github.asterlywin.navora.player.api.PlaybackBus
import io.github.asterlywin.navora.feature.settings.ProxyTestUiState
import io.github.asterlywin.navora.core.media.LanguagePackDownloader
import io.github.asterlywin.navora.core.media.LanguagePackError
import io.github.asterlywin.navora.core.media.LanguagePackResult
import io.github.asterlywin.navora.core.media.LanguagePromptDecision
import io.github.asterlywin.navora.core.media.languagePromptDecision
import io.github.asterlywin.navora.core.settingsschema.AppLanguage
import io.github.asterlywin.navora.feature.settings.LanguagePackUiState
import io.github.asterlywin.navora.feature.settings.UpdateUiState
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import io.github.asterlywin.navora.core.settingsschema.ThemeFileCodec
import io.github.asterlywin.navora.core.settingsschema.ThemeFileError
import io.github.asterlywin.navora.core.settingsschema.ThemeFileResult
import io.github.asterlywin.navora.sources.network.testProxyConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun NavoraApp(
    container: AppContainer,
    settings: io.github.asterlywin.navora.core.settingsschema.NavoraSettings,
    externalUris: List<Uri>,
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
    // Back stack + destination survive rotation/process death: plain
    // remember reset the user to Library on every config change.
    val backStack = rememberSaveable(
        saver = listSaver<NavBackStack, String>(
            save = { it.snapshot().map { dest -> dest.name } },
            restore = { names ->
                NavBackStack(
                    names.mapNotNull { name ->
                        Destination.entries.firstOrNull { it.name == name }
                    },
                )
            },
        ),
    ) { NavBackStack() }
    var destination by rememberSaveable { mutableStateOf(backStack.current) }
    // classic-structure shell state: modal drawer, the library tab mirrored
    // for the top-bar tabs / drawer selection, a one-shot tab request for
    // LibraryScreen, and a one-shot bottom-toolbar action for it
    // ("add"/"select"/"sort"/"search"/"stats"/"refresh"/"view"). The
    // cleared by the library callbacks once applied, so re-entering the
    // library never replays a stale one.
    // Transient layer: plain remember, NOT rememberDrawerState (which is
    // rememberSaveable-backed and restored an open drawer after process
    // death / close-and-reopen, trapped over the restored player layer
    // with gestures disabled). A fresh launch always starts closed;
    // rotation is a configChange here, so the state still survives it.
    val drawerState = remember { DrawerState(DrawerValue.Closed) }
    var libraryTab by rememberSaveable { mutableStateOf(LibraryTab.SONGS) }
    var requestedTab by remember { mutableStateOf<LibraryTab?>(null) }
    var shellAction by remember { mutableStateOf<String?>(null) }
    // Library multi-select bridge: the visible library track list
    // publishes its selection here; while active the shell top bar
    // becomes the selection header and the bottom toolbar becomes
    // the selection toolbar (the reference player), mini-player untouched between.
    val selectionToolbar = remember { SelectionToolbarState() }
    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    // Swipe-down-to-close sheet: offset lives in an Animatable read
    // only in graphicsLayer lambdas, so dragging recomposes nothing.
    // sheetActive (dragging/settling) is the only composition state
    // it flips, at gesture start/end.
    val playerSheet = rememberPlayerSheetState()
    var sheetActive by remember { mutableStateOf(false) }
    val sheetReducedMotion = rememberReducedMotion()
    val sheetDensity = LocalDensity.current.density
    var sheetDragBasePx by remember { mutableStateOf(0f) }
    // Open animation: arm the sheet below the screen BEFORE it
    // enters composition, then spring up (mirror of the close).
    // Restored-open state (process death) does not replay it:
    // only an explicit openPlayer() call arms the animation.
    var playerOpenPending by remember { mutableStateOf(false) }
    fun openPlayer() {
        if (nowPlayingOpen) return
        if (!sheetReducedMotion) playerSheet.prepareOpen()
        playerOpenPending = true
        nowPlayingOpen = true
    }
    LaunchedEffect(playerOpenPending, nowPlayingOpen) {
        if (playerOpenPending && nowPlayingOpen) {
            playerSheet.animateOpen(sheetReducedMotion)
            playerOpenPending = false
        }
    }
    fun closePlayerAnimated() {
        if (!nowPlayingOpen || sheetActive) return
        sheetActive = true
        scope.launch {
            playerSheet.animateClose(sheetReducedMotion)
            nowPlayingOpen = false
            sheetActive = false
        }
    }
    val sheetCloseDrag = remember(playerSheet, sheetReducedMotion) {
        CloseDragCallbacks(
            onStart = {
                sheetActive = true
                sheetDragBasePx = playerSheet.offsetPx.value
            },
            // Synchronous write in the pointer event — launching
            // a coroutine per move sample made the sheet trail
            // the finger (horizontal close lag on Redmi 9).
            onDrag = { dyPx ->
                playerSheet.dragTo(sheetDragBasePx + dyPx)
            },
            onRelease = { _, velocityY ->
                scope.launch {
                    val closed = playerSheet.settle(
                        velocityYPxPerSec = velocityY,
                        density = sheetDensity,
                        reducedMotion = sheetReducedMotion,
                    )
                    if (closed) nowPlayingOpen = false
                    sheetActive = false
                }
            },
        )
    }
    var sheetDragBaseXPx by remember { mutableStateOf(0f) }
    val sheetHorizontalCloseDrag = remember(
        playerSheet, sheetReducedMotion,
    ) {
        HorizontalCloseDragCallbacks(
            onStart = {
                sheetActive = true
                sheetDragBaseXPx = playerSheet.offsetXPx.value
            },
            onDrag = { dxPx ->
                playerSheet.dragToX(sheetDragBaseXPx + dxPx)
            },
            onRelease = { _, velocityX ->
                scope.launch {
                    val closed = playerSheet.settleHorizontal(
                        velocityXPxPerSec = velocityX,
                        density = sheetDensity,
                        reducedMotion = sheetReducedMotion,
                    )
                    if (closed) nowPlayingOpen = false
                    sheetActive = false
                }
            },
        )
    }
    // Reset the sheet once it leaves composition (after a close
    // settle), so the next open starts at rest with no flash.
    DisposableEffect(nowPlayingOpen) {
        onDispose {
            if (!nowPlayingOpen) {
                playerSheet.reset()
            }
        }
    }
    // W7 dedicated managers opened from Playlists (audit G12): a layer over
    // the content like now-playing, not a peer destination. "QUEUE" /
    // "BOOKMARKS", null = closed; survives rotation like nowPlayingOpen.
    var managerOverlay by rememberSaveable { mutableStateOf<String?>(null) }
    // Mirrored as Compose state: reading backStack.canGoBack alone would not
    // recompose this scope (destination is only read in Scaffold lambdas),
    // leaving BackHandler disabled.
    var canGoBack by rememberSaveable { mutableStateOf(backStack.canGoBack) }
    fun navigate(dest: Destination) {
        nowPlayingOpen = false
        managerOverlay = null
        backStack.navigate(dest)
        destination = backStack.current
        canGoBack = backStack.canGoBack
    }
    fun closeDrawer() {
        scope.launch { drawerState.close() }
    }
    /** Drawer/top-bar library entry: land on a specific library tab. */
    fun goLibraryTab(tab: LibraryTab) {
        libraryTab = tab
        requestedTab = tab
        navigate(Destination.LIBRARY)
    }
    /** Queue/bookmark manager as a layer over the current destination. */
    fun openManager(which: String) {
        nowPlayingOpen = false
        managerOverlay = which
    }
    // Drawer deep links: Files tab (Radio) + Settings page/leaf
    // (Themes, About). Nonces re-apply on every drawer tap.
    var filesTabRequest by rememberSaveable {
        mutableStateOf(0 to 0)
    }
    var settingsDeepLink by rememberSaveable {
        mutableStateOf(Triple<String?, String?, Int>(null, null, 0))
    }
    // Sidebar playlist deep link: playlist id + nonce, re-applied
    // on every sidebar playlist tap (like filesTabRequest). Plain
    // remember, not saveable: PlaylistsScreen restores its own open
    // detail after process death, and a restored request would
    // reopen a detail the user had already backed out of.
    var playlistDeepLink by remember {
        mutableStateOf<Pair<Long?, Int>>(null to 0)
    }
    fun applyDrawerTargetResolved(target: DrawerTarget) {
        closeDrawer()
        target.manager?.let {
            openManager(it)
            return
        }
        target.filesTab?.let { tab ->
            filesTabRequest = tab to (filesTabRequest.second + 1)
        }
        // Every Settings-bound drawer entry re-applies its page,
        // including plain Settings (page = null = root): otherwise a
        // previous Themes/About deep link stuck and Settings opened
        // inside Interface (Aster phone report).
        target.playlistId?.let { id ->
            playlistDeepLink = id to (playlistDeepLink.second + 1)
        }
        if (target.destination == Destination.SETTINGS) {
            settingsDeepLink = Triple(
                target.settingsPage,
                target.settingsLeaf,
                settingsDeepLink.third + 1,
            )
        }
        when {
            target.libraryTab != null -> goLibraryTab(target.libraryTab)
            target.destination != null -> navigate(target.destination)
        }
    }
    fun applyDrawerTarget(entry: DrawerEntry) {
        applyDrawerTargetResolved(DrawerTargets.target(entry))
    }
    // System back: close the drawer first, then the manager layer, then
    // the now-playing layer, then pop the content stack; only at the
    // root does back leave the app (audit G1).
    BackHandler(
        enabled = drawerState.isOpen || managerOverlay != null ||
            nowPlayingOpen || canGoBack,
    ) {
        if (drawerState.isOpen) {
            closeDrawer()
        } else if (managerOverlay != null) {
            managerOverlay = null
        } else if (nowPlayingOpen) {
            closePlayerAnimated()
        } else if (backStack.back()) {
            destination = backStack.current
            canGoBack = backStack.canGoBack
        }
    }
    var addToPlaylistTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    // Batch-3 gesture feedback flash: one host-owned state rendered over
    // both now-playing and the mini-player, auto-hidden here so every
    // surface shows the same pill for the same time.
    var gestureFeedback by remember { mutableStateOf<GestureFeedback?>(null) }
    LaunchedEffect(gestureFeedback?.id) {
        if (gestureFeedback != null) {
            kotlinx.coroutines.delay(900)
            gestureFeedback = null
        }
    }
    fun showGestureFeedback(
        action: GestureAction,
        valueText: String? = null,
        direction: Int = 0,
    ) {
        gestureFeedback = GestureFeedback(action, valueText, direction)
    }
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
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            .coerceAtLeast(1)
        val percent = audio.getStreamVolume(AudioManager.STREAM_MUSIC) *
            100 / max
        showGestureFeedback(
            GestureAction.VOLUME,
            valueText = "$percent%",
            direction = if (steps > 0) 1 else -1,
        )
    }
    fun tempoSteps(steps: Int) {
        if (steps == 0) return
        val current = container.settingsStore.settings.value.speed
        val next = tempoAfterSteps(current, steps)
        if (next != current) {
            container.settingsStore.update { it.copy(speed = next) }
        }
        showGestureFeedback(
            GestureAction.TEMPO,
            valueText = "%.2f×".format(next),
            direction = if (steps > 0) 1 else -1,
        )
    }
    fun gestureAction(action: GestureAction) {
        val controller = container.controller
        val state = controller.state.value
        val track = state.currentTrack
        // Feedback first for value-bearing actions (seek target), plain
        // icon+label for the rest; VOLUME/TEMPO flash from their steppers.
        when (action) {
            GestureAction.SEEK_FORWARD, GestureAction.SEEK_BACKWARD -> {
                val stepMs = container.settingsStore.settings.value
                    .seekStepSeconds.coerceIn(5, 60) * 1_000L
                val target = if (action == GestureAction.SEEK_FORWARD) {
                    (state.positionMs + stepMs)
                        .coerceAtMost(state.durationMs.coerceAtLeast(0L))
                } else {
                    (state.positionMs - stepMs).coerceAtLeast(0L)
                }
                showGestureFeedback(
                    action,
                    valueText = formatDuration(target),
                    direction = if (action == GestureAction.SEEK_FORWARD) {
                        1
                    } else {
                        -1
                    },
                )
            }
            GestureAction.PLAY_PAUSE -> showGestureFeedback(
                action,
                direction = if (state.isPlaying) -1 else 1,
            )
            GestureAction.VOLUME, GestureAction.TEMPO,
            GestureAction.NONE -> Unit
            else -> showGestureFeedback(action)
        }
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
                        .onFailure {
                            Log.e("NavoraApp", "Gesture bookmark failed", it)
                            // Manual save: never fail silently. The
                            // feedback pill re-flashes with the failure
                            // text over the earlier "added" flash.
                            showGestureFeedback(
                                GestureAction.ADD_BOOKMARK,
                                valueText = resources.getString(
                                    R.string.bookmark_save_failed,
                                ),
                            )
                        }
                }
            }
            GestureAction.TOGGLE_FAVORITE -> if (track != null) {
                scope.launch {
                    runCatching {
                        container.repository.setFavorite(track.id, !track.isFavorite)
                    }.onSuccess {
                        controller.onTrackFavoriteChanged(track.id, !track.isFavorite)
                    }.onFailure { Log.e("NavoraApp", "Gesture favorite failed", it) }
                }
            }
            GestureAction.SEND_TO_PLAYLIST -> if (track != null) {
                addToPlaylistTracks = listOf(track)
            }
            GestureAction.GO_TO_LIBRARY -> navigate(Destination.LIBRARY)
            GestureAction.GO_TO_PLAYLISTS -> navigate(Destination.PLAYLISTS)
            GestureAction.CLOSE_PLAYER -> closePlayerAnimated()
            GestureAction.STOP -> controller.stop()
            GestureAction.VOLUME -> volumeSteps(1)
            GestureAction.TEMPO -> tempoSteps(1)
        }
    }
    // Shake-for-next lives in the playback service now: it works
    // with the screen off / no Activity, registers only while
    // playing a non-empty queue, and ignores pocket shakes via the
    // proximity sensor. (The gesture-feedback flash for shake went
    // with it; the track change itself is the feedback.)
    var scanning by remember { mutableStateOf(false) }
    var scanFailed by remember { mutableStateOf(false) }
    var infoTrack by remember { mutableStateOf<Track?>(null) }
    var pendingRestore by remember { mutableStateOf<NavoraBackup?>(null) }
    // themeStore.list() reads + decodes every installed theme file; it
    // ran on the main thread in composition. Load/refresh on IO instead.
    var installedThemes by remember { mutableStateOf<List<FileTheme>>(emptyList()) }
    LaunchedEffect(Unit) {
        installedThemes = withContext(Dispatchers.IO) { container.themeStore.list() }
    }
    var updateState by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    var languagePackState by remember {
        mutableStateOf<LanguagePackUiState>(LanguagePackUiState.Idle)
    }
    // First-run system-language prompt: shown once per language
    // code when the device language is neither built-in nor an
    // installed pack. The dialog itself does no network; only
    // tapping Download fetches the index, then the pack if present.
    var languagePromptCode by remember { mutableStateOf<String?>(null) }
    var languagePromptBusy by remember { mutableStateOf(false) }
    var languagePromptMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        container.settingsStore.loaded.first { it }
        val current = container.settingsStore.settings.value
        val systemCode = android.content.res.Resources.getSystem()
            .configuration.locales[0]?.language.orEmpty()
        val installed = withContext(Dispatchers.IO) {
            LanguagePackFiles.store(context).installedCodes().toSet()
        }
        val decision = languagePromptDecision(
            systemLanguageCode = systemCode,
            userChoseBuiltIn = current.language != AppLanguage.SYSTEM,
            activePackCode = current.languagePackCode,
            installedCodes = installed,
            dismissedCodes = current.dismissedLanguagePrompts,
        )
        if (decision == LanguagePromptDecision.PROMPT) {
            languagePromptCode = systemCode.lowercase()
        }
    }
    var proxyConfig by remember { mutableStateOf(container.proxyStore.current()) }
    var proxyHasPassword by remember { mutableStateOf(container.proxyStore.hasPassword()) }
    var proxyTestState by remember {
        mutableStateOf<ProxyTestUiState>(ProxyTestUiState.Idle)
    }
    var downloadedUpdate by remember { mutableStateOf<java.io.File?>(null) }
    val snackbar = remember { SnackbarHostState() }
    // No navigation rail/bar in any width: the reference player shell navigates by
    // drawer + top-bar tabs + bottom toolbar, wide layouts included.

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

    // Permission can be revoked (or granted) in system settings while the
    // app is backgrounded; the one-shot check above never saw that, so a
    // revoked permission left a silently empty library instead of the
    // permission screen. Re-check on every resume.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, audioPermission) {
        // Foreground-UI subscriber for the service ticker: while the
        // Activity is started the position publishes at full rate;
        // backgrounded, it drops to the slow cadence instead of
        // waking every collector 2x/s for an unseen screen. The
        // composition's own state collectors stay subscribed either
        // way, so subscriptionCount alone cannot say "UI visible".
        var uiSubscriberHeld = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (!uiSubscriberHeld) {
                    uiSubscriberHeld = true
                    PlaybackBus.acquireUiSubscriber()
                }
                Lifecycle.Event.ON_STOP -> if (uiSubscriberHeld) {
                    uiSubscriberHeld = false
                    PlaybackBus.releaseUiSubscriber()
                }
                Lifecycle.Event.ON_RESUME -> {
                    hasPermission = ContextCompat.checkSelfPermission(
                        context, audioPermission,
                    ) == PackageManager.PERMISSION_GRANTED
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (uiSubscriberHeld) {
                uiSubscriberHeld = false
                PlaybackBus.releaseUiSubscriber()
            }
        }
    }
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

    // Playback-stability item 4: heavy automatic work defers around
    // playback instead of competing with it. Track when playback
    // (re)started so automatic scans can wait out the first seconds;
    // a player already playing at first composition counts as just
    // started. Manual scans (pull-refresh, settings, SAF folder
    // actions) are never deferred: the user asked, it runs now.
    var playbackStartedAtMs by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        var wasPlayWhenReady = false
        var first = true
        container.controller.state.collect { state ->
            if (state.playWhenReady && (first || !wasPlayWhenReady)) {
                playbackStartedAtMs =
                    android.os.SystemClock.elapsedRealtime()
            }
            wasPlayWhenReady = state.playWhenReady
            first = false
        }
    }

    /**
     * Wait until an automatic scan may run: not while the player is
     * buffering, and not in the first seconds after playback
     * (re)starts (see BackgroundWorkPolicy). The scanning indicator
     * stays off while waiting — nothing is scanning yet.
     */
    suspend fun awaitScanWindow() {
        while (true) {
            val state = container.controller.state.value
            val waitMs = BackgroundWorkPolicy.scanWaitMs(
                playWhenReady = state.playWhenReady,
                isBuffering = state.isBuffering,
                playbackStartedAtMs = playbackStartedAtMs,
                nowMs = android.os.SystemClock.elapsedRealtime(),
            )
            if (waitMs <= 0L) return
            kotlinx.coroutines.delay(
                minOf(waitMs, BackgroundWorkPolicy.SCAN_DEFER_POLL_MS),
            )
        }
    }

    // One library scan at a time: automatic triggers that pile up
    // behind the deferral window (or behind a running scan)
    // coalesce into the scan already under way instead of queueing
    // repeats. The gate runs before the lock, so a manual scan is
    // never stuck behind a deferred automatic one.
    val scanMutex = remember { kotlinx.coroutines.sync.Mutex() }

    suspend fun rescanNow(manual: Boolean = false) {
        if (!manual) awaitScanWindow()
        if (!scanMutex.tryLock()) return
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
            scanMutex.unlock()
        }
    }

    fun rescan(manual: Boolean = false) {
        scope.launch { rescanNow(manual) }
    }

    suspend fun scanSafRoot(
        root: String,
        manual: Boolean = false,
    ): Result<Int> {
        if (!manual) awaitScanWindow()
        val result = container.safLibrary.scan(
            root,
            includeSubfolders = settings.scanSubfolders,
            showHiddenFolders = settings.showHiddenFolders,
            skipShortTracksSeconds = settings.skipShortTracksSeconds,
            known = IncrementalScan.knownByUri(
                container.repository.allTracksOnce()
                    .filter { it.source == TrackSource.SAF && it.sourceRoot == root },
            ),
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
    // Skip-short / hidden-folder changes only bite on the next scan;
    // rescan (debounced, slider drags coalesce) so the library reflects
    // the setting immediately instead of at some later manual refresh.
    // The first composition is skipped: the start-up scans already use
    // the loaded values, and a settings-load change after that is a real
    // change worth rescanning for.
    var scanRulesSeen by remember { mutableStateOf(false) }
    LaunchedEffect(settings.skipShortTracksSeconds, settings.showHiddenFolders) {
        if (!scanRulesSeen) {
            scanRulesSeen = true
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(800)
        if (hasPermission) rescan()
        settings.safRoots.forEach { root ->
            if (container.safLibrary.hasPersistedPermission(root)) {
                runCatching { scanSafRoot(root) }
                    .onFailure { Log.e("NavoraApp", "SAF rescan failed", it) }
            }
        }
    }
    // autoBookmark/smartShuffle reach the service through the
    // settings mirror (cold load included), not from here: an
    // Activity effect with pre-load defaults could override the
    // persisted values on a cold start.
    // Rescan when the media store changes under us (W5: setting can stop
    // the observer; toggling it cancels/restarts this effect).
    LaunchedEffect(hasPermission, settings.scanOnMediaChange) {
        if (hasPermission && settings.scanOnMediaChange) {
            // Debounce: MediaStore can fire bursts of changes; one rescan
            // after the burst, and an observer failure must not crash the UI.
            try {
                // collectLatest, not collect+delay: bursts used to queue
                // one delayed rescan per change instead of coalescing.
                container.scanner.observeChanges()
                    .collectLatest { kotlinx.coroutines.delay(1_500); rescan() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("NavoraApp", "MediaStore observer failed", e)
            }
        }
    }

    // Files opened/shared from a file manager: one audio file, several
    // (SEND_MULTIPLE, queued in sender order), and/or playlist files
    // (m3u/m3u8/xspf, imported as a playlist and queued). Explicit opens
    // always play when importPlayImmediately is on; skip-short only
    // keeps known-short files out of the library, never out of the queue
    // the user just asked for.
    LaunchedEffect(externalUris) {
        if (externalUris.isEmpty()) return@LaunchedEffect
        val uris = externalUris
        onExternalConsumed()
        // Cold open from a file manager: importPlayImmediately (and
        // skip-short below) must be the persisted values, not the
        // pre-load defaults. Bounded so a broken store cannot hang
        // the open forever.
        kotlinx.coroutines.withTimeoutOrNull(3_000L) {
            container.settingsStore.loaded.first { it }
        }
        val loadedSettings = container.settingsStore.settings.value
        try {
            val queue = mutableListOf<Track>()
            var importedPlaylistTracks = 0
            var addedToLibrary = 0
            for (uri in uris) {
                if (isPlaylistUri(context, uri)) {
                    val imported = withContext(Dispatchers.IO) {
                        importExternalPlaylist(context, uri, container)
                    }
                    if (imported != null) {
                        queue += imported
                        importedPlaylistTracks += imported.size
                    }
                } else {
                    val track = withContext(Dispatchers.IO) {
                        externalTrack(context, uri, container)
                    } ?: continue
                    if (ScanRules.keepScanned(
                            track,
                            showHiddenFolders = true,
                            skipShortTracksSeconds =
                                settings.skipShortTracksSeconds,
                        )
                    ) {
                        container.repository.upsertExternal(track)
                        addedToLibrary++
                    }
                    queue += track
                }
            }
            when {
                queue.isEmpty() -> scope.launch {
                    snackbar.showSnackbar(
                        resources.getString(R.string.external_open_failed),
                    )
                }
                loadedSettings.importPlayImmediately -> {
                    container.controller.playQueue(queue, 0)
                    openPlayer()
                    if (importedPlaylistTracks > 0) {
                        scope.launch {
                            snackbar.showSnackbar(
                                resources.getString(
                                    R.string.external_playlist_imported,
                                    importedPlaylistTracks,
                                ),
                            )
                        }
                    }
                }
                else -> {
                    // W5: add to the library and show it, without playing.
                    navigate(Destination.LIBRARY)
                    scope.launch {
                        snackbar.showSnackbar(
                            if (importedPlaylistTracks > 0) {
                                resources.getString(
                                    R.string.external_playlist_imported,
                                    importedPlaylistTracks,
                                )
                            } else {
                                resources.getString(
                                    R.string.external_added_to_library,
                                )
                            },
                        )
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("NavoraApp", "Opening external files failed", e)
        }
    }

    // Launcher shortcuts (phase 5).
    LaunchedEffect(shortcut, hasPermission) {
        val action = shortcut ?: return@LaunchedEffect
        if (!hasPermission && action != MainActivity.SHORTCUT_NOW_PLAYING) {
            return@LaunchedEffect
        }
        onShortcutConsumed()
        // Per-playlist launcher shortcut (audit 18).
        if (action.startsWith("playlist:")) {
            val playlistId = action.removePrefix("playlist:")
                .toLongOrNull()
            if (playlistId != null) {
                val (tracks, shuffle) = withContext(Dispatchers.IO) {
                    val loaded = runCatching {
                        container.repository.playlistTracksOnce(playlistId)
                    }.onFailure {
                        Log.e("NavoraApp", "Playlist shortcut failed", it)
                    }.getOrDefault(emptyList())
                    // Per-playlist shuffle (v7) applies to shortcuts too.
                    val flag = runCatching {
                        container.repository.playlistsOnce()
                            .firstOrNull { it.id == playlistId }?.shuffle
                    }.getOrNull() ?: false
                    loaded to flag
                }
                if (tracks.isNotEmpty()) {
                    container.controller.playQueue(tracks, 0, 0L, shuffle)
                    openPlayer()
                }
            }
            return@LaunchedEffect
        }
        when (action) {
            MainActivity.SHORTCUT_RESUME -> container.controller.play()
            MainActivity.SHORTCUT_NOW_PLAYING -> openPlayer()
            MainActivity.SHORTCUT_SHUFFLE_ALL -> {
                val tracks = FolderExclusions.filterVisible(
                    withContext(Dispatchers.IO) {
                        runCatching { container.repository.allTracksOnce() }
                            .onFailure {
                                Log.e("NavoraApp", "Load tracks failed", it)
                            }
                            .getOrDefault(emptyList())
                    },
                    settings.excludedFolders,
                )
                if (tracks.isNotEmpty()) {
                    container.controller.playQueue(tracks, 0, 0L, shuffle = true)
                    openPlayer()
                }
            }
            MainActivity.SHORTCUT_FAVORITES -> {
                val tracks = withContext(Dispatchers.IO) {
                    runCatching { container.repository.allTracksOnce() }
                        .onFailure { Log.e("NavoraApp", "Load tracks failed", it) }
                        .getOrDefault(emptyList())
                }.filter {
                    it.isFavorite &&
                        !FolderExclusions.isExcluded(it, settings.excludedFolders)
                }
                if (tracks.isNotEmpty()) {
                    container.controller.playQueue(tracks, 0)
                    openPlayer()
                }
            }
        }
    }

    // Audit 12/18/19 observers: EQ auto-by-genre, ReplayGain on-the-fly
    // analysis, and Last.fm scrobble intents. One collector; settings
    // are read live so toggles apply without restarting it.
    LaunchedEffect(Unit) {
        val analyzer = ReplayGainAnalyzer(context)
        var lastTrackKey: String? = null
        var analysisJob: kotlinx.coroutines.Job? = null
        var scrobbleKey: String? = null
        var listenedMs = 0L
        var lastPositionMs = -1L
        var lastSampledAtMs = 0L
        var scrobbled = false
        container.controller.state.collect { state ->
            val track = state.currentTrack
            val current = container.settingsStore.settings.value
            if (track == null) {
                lastTrackKey = null
                scrobbleKey = null
                lastPositionMs = -1L
                lastSampledAtMs = 0L
                return@collect
            }
            val trackKey = track.id.toString() + ":" + state.currentIndex
            if (trackKey != lastTrackKey) {
                lastTrackKey = trackKey
                // EQ auto-by-genre: unknown genre keeps the preset.
                if (current.dsp.eqAutoByGenre) {
                    val preset = GenreEq.presetFor(track.genre)
                    if (preset != null &&
                        preset != current.dsp.equalizer.preset
                    ) {
                        container.settingsStore.update { settings ->
                            settings.withDsp(
                                settings.dsp.copy(
                                    equalizer = settings.dsp.equalizer
                                        .withPreset(preset)
                                        .copy(enabled = true),
                                ),
                            )
                        }
                    }
                }
                // ReplayGain analysis: local untagged file, mode on,
                // one at a time; the persisted gain is handed to the
                // service, which applies it live to the current track
                // and refreshes queued copies.
                //
                // Item 4: a cached result applies at once, but the
                // decode itself (the playing file decoded a second
                // time, up to ten minutes of audio) waits for a
                // charging or idle/not-playing window instead of
                // starting with the track. A track change cancels
                // the wait, as it cancelled the decode before; the
                // settings are re-checked after the wait, so turning
                // analysis off while it waits still stops it.
                analysisJob?.cancel()
                val local = track.source == TrackSource.MEDIASTORE ||
                    track.source == TrackSource.SAF ||
                    track.source == TrackSource.EXTERNAL
                if (local && current.dsp.replayGainAnalyze &&
                    current.dsp.replayGainMode != ReplayGainMode.OFF &&
                    track.replayGainTrackDb == null &&
                    track.replayGainAlbumDb == null
                ) {
                    val uri = Uri.parse(track.uri)
                    val trackId = track.id
                    analysisJob = scope.launch {
                        suspend fun applyResult(
                            result: io.github.asterlywin.navora.core.dspmath.LoudnessResult,
                        ) {
                            val persisted = runCatching {
                                container.repository.setAnalyzedReplayGain(
                                    trackId,
                                    result.gainDb,
                                    result.peak,
                                )
                            }.onFailure {
                                Log.e(
                                    "NavoraApp",
                                    "RG analysis persist failed", it,
                                )
                            }.isSuccess
                            if (persisted) {
                                container.controller.onAnalyzedReplayGain(
                                    trackId,
                                    result.gainDb,
                                    result.peak,
                                )
                            }
                        }
                        val cached = runCatching {
                            analyzer.cachedResult(
                                uri, track.sizeBytes, track.durationMs,
                            )
                        }.getOrNull()
                        if (cached != null) {
                            applyResult(cached)
                            return@launch
                        }
                        while (true) {
                            val playback = container.controller.state.value
                            if (BackgroundWorkPolicy.replayGainMayRun(
                                    charging = BackgroundWorkPolicy
                                        .isCharging(context),
                                    playWhenReady = playback.playWhenReady,
                                    isBuffering = playback.isBuffering,
                                )
                            ) {
                                break
                            }
                            kotlinx.coroutines.delay(
                                BackgroundWorkPolicy.ANALYSIS_DEFER_POLL_MS,
                            )
                        }
                        val settingsNow =
                            container.settingsStore.settings.value
                        if (!settingsNow.dsp.replayGainAnalyze ||
                            settingsNow.dsp.replayGainMode ==
                            ReplayGainMode.OFF ||
                            container.controller.state.value
                                .currentTrack?.id != trackId
                        ) {
                            return@launch
                        }
                        val result = try {
                            analyzer.analyze(
                                uri, track.sizeBytes, track.durationMs,
                            )
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.e("NavoraApp", "RG analysis failed", e)
                            null
                        }
                        if (result != null) applyResult(result)
                    }
                }
                if (current.scrobbleEnabled) {
                    sendScrobbleIntent(
                        context, track, state.durationMs,
                        state.positionMs, playing = true,
                        scrobble = false,
                    )
                }
            }
            // Scrobble accumulation: position deltas while playing,
            // seeks/pauses do not count. The publish cadence drops
            // to ~5s with no foreground UI, so a delta counts when
            // it matches the time between the two samples (a seek
            // moves the position by more than the elapsed time);
            // unknown sample times keep the old tight cap.
            if (trackKey != scrobbleKey) {
                scrobbleKey = trackKey
                listenedMs = 0L
                scrobbled = false
                lastPositionMs = state.positionMs
                lastSampledAtMs = state.positionSampledAtUptimeMs
            } else {
                val delta = state.positionMs - lastPositionMs
                val sampledElapsedMs =
                    state.positionSampledAtUptimeMs - lastSampledAtMs
                val maxDeltaMs = if (sampledElapsedMs > 0L) {
                    sampledElapsedMs + 1_500L
                } else {
                    2_500L
                }
                if (state.isPlaying && delta in 1..maxDeltaMs) {
                    listenedMs += delta
                }
                lastPositionMs = state.positionMs
                lastSampledAtMs = state.positionSampledAtUptimeMs
                if (!scrobbled && current.scrobbleEnabled &&
                    PlaybackStatsPolicy.countsAsPlay(
                        listenedMs,
                        if (state.durationMs > 0) {
                            state.durationMs
                        } else {
                            track.durationMs
                        },
                        completed = false,
                        thresholdSeconds =
                            current.playCountThresholdSeconds,
                    )
                ) {
                    scrobbled = true
                    sendScrobbleIntent(
                        context, track, state.durationMs,
                        state.positionMs, playing = state.isPlaying,
                        scrobble = true,
                    )
                }
            }
        }
    }

    // Voice search: play the best library matches for the spoken query.
    // Excluded folders are respected, like the library view.
    LaunchedEffect(voiceQuery, hasPermission) {
        val query = voiceQuery ?: return@LaunchedEffect
        if (!hasPermission) return@LaunchedEffect
        onVoiceQueryConsumed()
        val tracks = FolderExclusions.filterVisible(
            withContext(Dispatchers.IO) {
                runCatching { container.repository.allTracksOnce() }
                    .onFailure { Log.e("NavoraApp", "Load tracks failed", it) }
                    .getOrDefault(emptyList())
            },
            settings.excludedFolders,
        )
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
            openPlayer()
        }
    }

    // Phase 5 backup / settings file flows. Writing goes through the system
    // file picker; reading validates fully before anything is applied, and
    // a restore always asks for confirmation first.
    fun showMessage(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    // Language-pack safe recovery: attachBaseContext flags a
    // corrupt/incompatible selected pack instead of crash-looping
    // on it. Surface it once, remove the damaged pack, and clear
    // the selection so the built-in language stays. Also covers a
    // pack that went bad while selected without a restart flag.
    LaunchedEffect(Unit) {
        container.settingsStore.loaded.first { it }
        val prefs = context.getSharedPreferences(
            SettingsStore.PREFS_NAME,
            android.content.Context.MODE_PRIVATE,
        )
        val flagged = prefs.getString(
            SettingsStore.KEY_PACK_RECOVERY,
            null,
        )
        val selected = container.settingsStore.settings.value
            .languagePackCode
        val badCode = flagged ?: selected.takeIf { code ->
            code.isNotBlank() && withContext(Dispatchers.IO) {
                LanguagePackFiles.loadSelected(context, code) == null
            }
        }
        if (badCode.isNullOrBlank()) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            LanguagePackFiles.store(context).delete(badCode)
        }
        if (selected == badCode) {
            container.settingsStore.update {
                it.copy(languagePackCode = "")
            }
        }
        prefs.edit().remove(SettingsStore.KEY_PACK_RECOVERY).apply()
        showMessage(
            resources.getString(R.string.language_pack_recovered),
        )
    }

    // W2: host track actions (share/copy/move/ringtone/delete/bookmark) for
    // the full the reference player track menu in every list.
    val trackActions = rememberTrackActions(
        repository = container.repository,
        controller = container.controller,
        onFileInfo = { infoTrack = it },
        onSendToPlaylists = { addToPlaylistTracks = it },
        onOpenQueue = { openPlayer() },
        showMessage = ::showMessage,
        recentDestinations = settings.recentDestinations,
        onRecentDestinationsChange = { updated ->
            container.settingsStore.update { it.copy(recentDestinations = updated) }
        },
    )
    // Reference-player "Go to album/artist": playlists menu -> library detail.
    var goToRequest by remember { mutableStateOf<GoToTarget?>(null) }
    val goToCallbacks = rememberGoToCallbacks { target ->
        goToRequest = target
        navigate(Destination.LIBRARY)
    }
    // Per-playlist resume tracking at app level: PlaylistsScreen reports
    // the queue origin; this collector keeps the resume point current
    // even after leaving the playlists tab (background playback while
    // the app process lives; the service persists the queue itself).
    var playlistResumeOrigin by remember { mutableStateOf<ResumeOrigin?>(null) }
    LaunchedEffect(playlistResumeOrigin) {
        val origin = playlistResumeOrigin ?: return@LaunchedEffect
        // Identity precomputed once per origin: the state collector
        // below runs on every 500 ms position tick, so per-tick work
        // must be O(1) — no id mapping, no sorting. The queue list
        // reference only changes on a structural queue change
        // (QueueManager replaces it), so stillOurs is rechecked only
        // then; shuffled matching is by id multiset, unshuffled by
        // exact id order.
        val originIdCounts: Map<Long, Int>? = if (origin.shuffled) {
            origin.queueTrackIds.groupingBy { it }.eachCount()
        } else {
            null
        }
        // First occurrence wins, matching the old indexOf lookup.
        val shuffledPlaylistIndex: Map<Long, Int> = if (origin.shuffled) {
            buildMap {
                origin.queueTrackIds.forEachIndexed { index, trackId ->
                    putIfAbsent(trackId, origin.playlistIndices.getOrElse(index) { -1 })
                }
            }
        } else {
            emptyMap()
        }
        var lastQueueRef: List<Track>? = null
        var lastStillOurs = false
        var lastTrackId: Long? = null
        var lastIndex = -1
        var lastPosition = -1L
        var wasPlaying = false
        container.controller.state.collect { state ->
            val track = state.currentTrack ?: return@collect
            if (state.queue !== lastQueueRef) {
                lastQueueRef = state.queue
                lastStillOurs = if (originIdCounts != null) {
                    state.queue.size == origin.queueTrackIds.size &&
                        state.queue.groupingBy { it.id }.eachCount() ==
                        originIdCounts
                } else {
                    state.queue.size == origin.queueTrackIds.size &&
                        state.queue.indices.all {
                            state.queue[it].id == origin.queueTrackIds[it]
                        }
                }
            }
            if (!lastStillOurs) {
                if (playlistResumeOrigin == origin) playlistResumeOrigin = null
                return@collect
            }
            val playlistIndex = if (origin.shuffled) {
                shuffledPlaylistIndex[track.id]?.takeIf { it >= 0 }
            } else {
                origin.playlistIndices.getOrNull(state.currentIndex)
            } ?: return@collect
            val changed = track.id != lastTrackId ||
                playlistIndex != lastIndex ||
                kotlin.math.abs(state.positionMs - lastPosition) >= 5_000L ||
                (wasPlaying && !state.playWhenReady &&
                    state.positionMs != lastPosition)
            if (changed) {
                lastTrackId = track.id
                lastIndex = playlistIndex
                lastPosition = state.positionMs
                runCatching {
                    container.repository.savePlaylistResume(
                        origin.playlistId, track.id,
                        state.positionMs, playlistIndex,
                    )
                }
            }
            wasPlaying = state.playWhenReady
        }
    }

    // W7 "Create playlist from folder…": SAF tree picker owned by the host.
    // The picked folder becomes a persisted SAF root (same grant flow as
    // Files) so its tracks are real library rows the playlist can point at
    // and auto-scan keeps them fresh; the scan result goes back to
    // PlaylistsScreen, which creates the playlist.
    var pendingFolderPlaylist by remember {
        mutableStateOf<((List<Track>, String) -> Unit)?>(null)
    }
    val playlistFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        val callback = pendingFolderPlaylist
        pendingFolderPlaylist = null
        if (uri == null || callback == null) {
            return@rememberLauncherForActivityResult
        }
        val root = uri.toString()
        // Persisted grant, read+write with read-only fallback (Files flow).
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }.onFailure { firstError ->
            Log.e("NavoraApp", "SAF write grant failed, retrying read", firstError)
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }.onFailure {
                Log.e("NavoraApp", "SAF read grant failed", it)
                showMessage(resources.getString(R.string.saf_permission_failed))
            }
        }
        if (root !in settings.safRoots) {
            container.settingsStore.update {
                it.copy(safRoots = it.safRoots + root)
            }
        }
        scope.launch {
            val scanned = container.safLibrary.scan(
                root,
                includeSubfolders = settings.scanSubfolders,
                showHiddenFolders = settings.showHiddenFolders,
                skipShortTracksSeconds = settings.skipShortTracksSeconds,
                known = IncrementalScan.knownByUri(
                    container.repository.allTracksOnce()
                        .filter { it.source == TrackSource.SAF && it.sourceRoot == root },
                ),
            )
            scanned.onSuccess { scan ->
                val applied = runCatching {
                    container.repository.applySafScan(root, scan.tracks)
                }.onFailure {
                    Log.e("NavoraApp", "SAF playlist-folder apply failed", it)
                }
                if (applied.isFailure) {
                    showMessage(resources.getString(R.string.scan_failed))
                } else if (scan.tracks.isEmpty()) {
                    showMessage(
                        resources.getString(
                            io.github.asterlywin.navora.feature.files.R
                                .string.files_play_folder_empty,
                        ),
                    )
                } else {
                    val name = withContext(Dispatchers.IO) {
                        safFolderDisplayName(context, uri)
                    }
                    callback(scan.tracks, name)
                }
            }.onFailure {
                Log.e("NavoraApp", "SAF playlist-folder scan failed", it)
                showMessage(resources.getString(R.string.scan_failed))
            }
        }
    }

    /**
     * [manual] = user tapped check: always report the result
     * (available / up-to-date with version / failure). Auto check at
     * start stays silent unless an update is available.
     */
    fun checkForUpdate(manual: Boolean) {
        if (updateState is UpdateUiState.Checking ||
            updateState is UpdateUiState.Downloading
        ) {
            return
        }
        updateState = UpdateUiState.Checking
        scope.launch {
            updateState = when (val result = container.updateManager.check()) {
                is UpdateCheckResult.Available -> {
                    showMessage(
                        resources.getString(
                            R.string.update_available_snackbar,
                            result.release.versionName,
                        ),
                    )
                    UpdateUiState.Available(result.release)
                }
                UpdateCheckResult.UpToDate -> {
                    if (manual) {
                        showMessage(
                            resources.getString(
                                io.github.asterlywin.navora.feature
                                    .settings.R.string.update_up_to_date,
                                BuildConfig.VERSION_NAME,
                            ),
                        )
                    }
                    UpdateUiState.UpToDate(BuildConfig.VERSION_NAME)
                }
                is UpdateCheckResult.Failed -> {
                    if (manual) {
                        showMessage(
                            resources.getString(
                                updateErrorMessageRes(result.error),
                            ),
                        )
                    }
                    UpdateUiState.Failed(
                        updateErrorMessageRes(result.error),
                    )
                }
            }
        }
    }

    // Downloadable language packs: network only on explicit taps
    // in Settings > Language; failures leave the language untouched.
    fun languagePackInstalledVersions(): Map<String, Int> {
        val store = LanguagePackFiles.store(context)
        return store.installedCodes().mapNotNull { code ->
            store.load(code)?.let { code to it.meta.version }
        }.toMap()
    }

    fun fetchLanguageIndex() {
        if (languagePackState is LanguagePackUiState.FetchingIndex) return
        languagePackState = LanguagePackUiState.FetchingIndex
        scope.launch {
            val downloader = LanguagePackDownloader(
                LanguagePackFiles.store(context),
            )
            languagePackState = when (
                val result = downloader.fetchIndex()
            ) {
                is LanguagePackResult.Ok -> LanguagePackUiState.Available(
                    entries = result.value,
                    installed = withContext(Dispatchers.IO) {
                        languagePackInstalledVersions()
                    },
                )
                is LanguagePackResult.Failed -> LanguagePackUiState.Error(
                    offline = result.error is LanguagePackError.Offline,
                )
            }
        }
    }

    // Opt-in update check at start (phase 7); silent unless one is available.
    LaunchedEffect(settings.updateCheckOnStart) {
        if (settings.updateCheckOnStart) checkForUpdate(manual = false)
    }
    val backupCreateLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val dbData = container.repository.exportBackupData()
                    val sections = BackupMigration.collect(
                        context, container.networkStore, container.themeStore,
                        container.proxyStore,
                    )
                    val backup = NavoraBackup(
                        createdAtMs = System.currentTimeMillis(),
                        settings = settings.toMap(),
                        playlists = dbData.playlists,
                        trackData = dbData.trackData,
                        bookmarks = dbData.bookmarks,
                        networkSources = sections.networkSources,
                        radioStations = sections.radioStations,
                        fileThemes = sections.fileThemes,
                        queue = dbData.queue,
                        widgetConfigs = sections.widgetConfigs,
                        proxy = sections.proxy,
                    )
                    val text = BackupCodec.encodeBackup(backup)
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(text.encodeToByteArray())
                    } ?: error("No output stream")
                }
            }
            result.onFailure { Log.e("NavoraApp", "Backup export failed", it) }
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
            result.onFailure { Log.e("NavoraApp", "Settings export failed", it) }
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
                    installedThemes = withContext(Dispatchers.IO) {
                        container.themeStore.list()
                    }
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
            result.onFailure { Log.e("NavoraApp", "Theme export failed", it) }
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

    // Drawer "+" / playlists-toolbar "+": a real playlist created through
    // the repository with the default name, then the playlists screen
    // (rename there). Duplicate default names are allowed by the
    // repository; nothing is faked host-side.
    fun createPlaylistFromShell() {
        val name = resources.getString(R.string.shell_default_playlist_name)
        scope.launch {
            runCatching { container.repository.createPlaylist(name) }
                .onSuccess {
                    showMessage(
                        resources.getString(R.string.shell_playlist_created),
                    )
                    navigate(Destination.PLAYLISTS)
                }
                .onFailure {
                    Log.e("NavoraApp", "Shell create playlist failed", it)
                    showMessage(
                        resources.getString(
                            R.string.shell_playlist_create_failed,
                        ),
                    )
                }
        }
    }

    // Reference-player shell: the drawer and hamburger stay on the physical left in
    // every language (the reference screenshots keep them there in fa),
    // so the drawer is forced LTR and the app direction is restored for
    // the scaffold content. Drawer rows therefore read icon-then-label
    // with counts at the physical right, exactly like the reference.
    val appLayoutDirection = LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerGesturesEnabled(
            drawerOpen = drawerState.isOpen,
            nowPlayingOpen = nowPlayingOpen,
            managerOpen = managerOverlay != null,
        ),
        drawerContent = {
            ModalDrawerSheet(
                // ~80% of the screen, capped so wide layouts keep a
                // drawer instead of a second screen; sharp corners.
                modifier = Modifier
                    .fillMaxWidth(settings.layoutSkin.spec.drawerWidthFraction)
                    .widthIn(max = 360.dp),
                drawerShape = RoundedCornerShape(0.dp),
                drawerContainerColor = MaterialTheme.colorScheme.surface,
            ) {
                ShellDrawer(
                    repository = container.repository,
                    destination = destination,
                    libraryTab = libraryTab,
                    onHome = { applyDrawerTarget(DrawerEntry.HOME) },
                    onMyMusic = {
                        applyDrawerTarget(DrawerEntry.MY_MUSIC)
                    },
                    onSound = { applyDrawerTarget(DrawerEntry.SOUND) },
                    onBookmarks = {
                        applyDrawerTarget(DrawerEntry.BOOKMARKS)
                    },
                    onFavorites = {
                        applyDrawerTarget(DrawerEntry.FAVORITES)
                    },
                    onQueue = { applyDrawerTarget(DrawerEntry.QUEUE) },
                    onCreatePlaylist = {
                        closeDrawer()
                        createPlaylistFromShell()
                    },
                    onManagePlaylists = {
                        applyDrawerTarget(DrawerEntry.MANAGE_PLAYLISTS)
                    },
                    // A specific sidebar playlist opens that
                    // playlist's detail, not the playlists list.
                    onPlaylist = { playlist ->
                        applyDrawerTargetResolved(
                            DrawerTargets.playlist(playlist.id),
                        )
                    },
                    onFiles = { applyDrawerTarget(DrawerEntry.FILES) },
                    // Radio lives in FilesScreen's radio tab; the
                    // target selects that tab (it used to land on
                    // the files tab — Aster's report).
                    onRadioNetwork = {
                        applyDrawerTarget(DrawerEntry.RADIO_NETWORK)
                    },
                    // Themes deep-links into Settings > Interface,
                    // highlighted at the ready-theme leaf.
                    onThemes = { applyDrawerTarget(DrawerEntry.THEMES) },
                    onSettings = {
                        applyDrawerTarget(DrawerEntry.SETTINGS)
                    },
                    onAbout = { applyDrawerTarget(DrawerEntry.ABOUT) },
                    onDiagnosticReport = {
                        closeDrawer()
                        scope.launch {
                            shareDiagnosticReport(
                                context, container.repository,
                            ).onFailure {
                                showMessage(
                                    resources.getString(
                                        R.string.diagnostic_report_failed,
                                    ),
                                )
                            }
                        }
                    },
                    onExit = {
                        // Drawer state is not saveable, so nothing leaks
                        // into the next launch; close first anyway so
                        // the exit never leaves a half-open drawer.
                        scope.launch { drawerState.close() }
                        container.controller.stop()
                        context.findActivity()?.finish()
                    },
                )
            }
        },
    ) {
    CompositionLocalProvider(LocalLayoutDirection provides appLayoutDirection) {
    Box(Modifier.fillMaxSize()) {
    Scaffold(
        modifier = if (nowPlayingOpen) {
            // Library/mini stay composed behind the sheet for the
            // drag reveal, but must not be reachable by TalkBack
            // while the player covers them. Keyed on open only:
            // also keying on sheetActive flipped the semantics of
            // the whole scaffold at drag start/end, recomposing
            // the library tree mid-gesture (visible hitch).
            Modifier.clearAndSetSemantics {}
        } else {
            Modifier
        },
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            // Now-playing and the managers carry their own headers; the
            // shell top bar only frames the content destinations.
            if (managerOverlay == null) {
                AnimatedContent(
                    targetState = selectionToolbar.active &&
                        destination == Destination.LIBRARY,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(150))
                    },
                    label = "selectionHeader",
                ) { selectionActive ->
                if (selectionActive) {
                    SelectionHeader(
                        count = selectionToolbar.count,
                        durationMs = selectionToolbar.durationMs,
                        sizeBytes = selectionToolbar.sizeBytes,
                        onExit = { selectionToolbar.onExit?.invoke() },
                        onHome = { selectionToolbar.onHome?.invoke() },
                        statusBarPadding = true,
                    )
                } else {
                ShellTopBar(
                    destination = destination,
                    libraryTab = libraryTab,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onTabSelected = { tab -> goLibraryTab(tab) },
                )
                }
                }
            }
        },
        bottomBar = {
            // One fused identity surface: mini-player and the contextual
            // toolbar share the surfaceVariant background under a single
            // top hairline. No NavigationBar/NavigationRail anywhere.
            val toolbarVisible = managerOverlay == null &&
                destination != Destination.SOUND &&
                destination != Destination.SETTINGS
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .navigationBarsPadding(),
            ) {
                if (toolbarVisible) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
                Box(
                    if (nowPlayingOpen) {
                        Modifier.playerSheetMini(playerSheet)
                    } else {
                        Modifier
                    },
                ) {
                    // Playback state is collected inside the host, not at
                    // the NavoraApp root: the 500ms position ticker then
                    // recomposes only the mini-player, not the scaffold
                    // and whichever screen is showing under it.
                    MiniPlayerHost(
                        container = container,
                        speed = settings.speed,
                        gesturesEnabled = settings.gesturesEnabled,
                        gestureActions = settings.gestureActions,
                        onOpen = { openPlayer() },
                        onGestureAction = { gestureAction(it) },
                        onVolumeSteps = { volumeSteps(it) },
                        onTempoSteps = { tempoSteps(it) },
                        gestureFeedback = gestureFeedback,
                    )
                }
                if (toolbarVisible) {
                    AnimatedContent(
                        targetState = selectionToolbar.active &&
                            destination == Destination.LIBRARY,
                        transitionSpec = {
                            (expandVertically(tween(180)) +
                                fadeIn(tween(180))) togetherWith
                                (shrinkVertically(tween(180)) +
                                    fadeOut(tween(150)))
                        },
                        label = "selectionBar",
                    ) { selectionActive ->
                    if (selectionActive) {
                        SelectionActionBar(
                            count = selectionToolbar.count,
                            totalCount = selectionToolbar.totalCount,
                            onClose = {
                                selectionToolbar.onExit?.invoke()
                            },
                            onSelectAll = {
                                selectionToolbar.onSelectAll?.invoke()
                            },
                            onInvert = {
                                selectionToolbar.onInvert?.invoke()
                            },
                            onAddToQueue = selectionToolbar.onAddToQueue,
                            onSendToPlaylists =
                                selectionToolbar.onSendToPlaylists,
                            batchActions = selectionToolbar
                                .batchActionsProvider?.invoke(),
                            containerColor =
                                MaterialTheme.colorScheme.surfaceVariant,
                            bordered = false,
                        )
                    } else {
                    ShellToolbar(
                        destination = destination,
                        onLibraryAction = { shellAction = it },
                        onCreatePlaylist = { createPlaylistFromShell() },
                        onOpenQueue = { openManager("QUEUE") },
                        onOpenBookmarks = { openManager("BOOKMARKS") },
                        onSearchLibrary = {
                            shellAction = "search"
                            navigate(Destination.LIBRARY)
                        },
                        onNavigate = { navigate(it) },
                    )
                    }
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // Scan status lives in a header strip above the content, never
            // floating over the search field (screenshot defect, audit G4).
            AnimatedVisibility(
                visible = scanning || scanFailed,
                enter = expandVertically(tween(180)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(150)),
            ) {
            Column {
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
            }
            }
            Box(Modifier.weight(1f).fillMaxSize()) {
            val saveableStateHolder = rememberSaveableStateHolder()
            // Destination switch: crossfade + directional slide by
            // display order (mirrored in RTL); per-destination
            // saveable state is preserved inside the transition.
            AnimatedContent(
                targetState = destination,
                transitionSpec = {
                    if (sheetReducedMotion) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else {
                        val forward = targetState.ordinal > initialState.ordinal
                        val rtl = appLayoutDirection == LayoutDirection.Rtl
                        val dir = if (forward xor rtl) 1 else -1
                        (slideInHorizontally(tween(200)) { dir * it / 6 } +
                            fadeIn(tween(180))) togetherWith
                            (slideOutHorizontally(tween(200)) { -dir * it / 6 } +
                                fadeOut(tween(150)))
                    }
                },
                label = "destination",
            ) { dest ->
            saveableStateHolder.SaveableStateProvider(dest.name) {
            when (dest) {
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
                            initialTabSorts = settings.libraryTabSorts,
                            onTabSortChanged = { tabName, sort, ascending ->
                                container.settingsStore.update {
                                    it.copy(
                                        libraryTabSorts = it.libraryTabSorts +
                                            (tabName to (sort to ascending)),
                                    )
                                }
                            },
                            initialGroupingTabs = settings.libraryGroupingOffTabs,
                            onGroupingChanged = { offTabs ->
                                container.settingsStore.update {
                                    it.copy(libraryGroupingOffTabs = offTabs)
                                }
                            },
                            initialFilter = settings.libraryFilter,
                            onFilterChanged = { filter ->
                                container.settingsStore.update {
                                    it.copy(libraryFilter = filter)
                                }
                            },
                            initialTabLayouts = settings.libraryTabLayouts,
                            onTabLayoutChanged = { tabName, layout, columns ->
                                container.settingsStore.update {
                                    it.copy(
                                        libraryTabLayouts =
                                            it.libraryTabLayouts +
                                                (tabName to layout),
                                        libraryLayout = layout,
                                        libraryGridColumns = columns,
                                    )
                                }
                            },
                        ),
                    )
                    // Cold start: viewModel() cached the instance seeded
                    // from default settings (DataStore had not loaded on
                    // first composition), so persisted sort/filter/
                    // layout/grouping never reached the library — the
                    // «تنظیمات حفظ نمیشن» / dead card-view root cause.
                    // Reconcile once loading lands; in-session choices
                    // made meanwhile win (VM dirty flags).
                    val settingsLoaded by container.settingsStore.loaded
                        .collectAsStateWithLifecycle()
                    val latestSettings by rememberUpdatedState(settings)
                    LaunchedEffect(settingsLoaded) {
                        if (settingsLoaded) {
                            val loaded = latestSettings
                            viewModel.applyPersistedLibrarySettings(
                                sort = loaded.librarySort,
                                ascending = loaded.librarySortAscending,
                                tabSortsValue = loaded.libraryTabSorts,
                                filterValue = loaded.libraryFilter,
                                layoutValue = loaded.libraryLayout,
                                tabLayoutsValue = loaded.libraryTabLayouts,
                                gridColumnsValue = loaded.libraryGridColumns,
                                pinnedFoldersValue = loaded.pinnedFolders,
                                groupingOffTabsValue =
                                    loaded.libraryGroupingOffTabs,
                            )
                        }
                    }
                    LibraryScreen(
                        viewModel = viewModel,
                        controller = container.controller,
                        onAddToPlaylist = { addToPlaylistTracks = it },
                        trackActions = trackActions,
                        goToRequest = goToRequest,
                        onGoToHandled = { goToRequest = null },
                        onTrackPlayed = { openPlayer() },
                        refreshing = scanning,
                        onRefresh = { rescanNow(manual = true) },
                        requestedTab = requestedTab,
                        onTabChanged = { tab ->
                            libraryTab = tab
                            if (tab == requestedTab) requestedTab = null
                        },
                        shellAction = shellAction,
                        onShellActionHandled = { shellAction = null },
                        selectionToolbar = selectionToolbar,
                    )
                }
                Destination.PLAYLISTS -> PlaylistsScreen(
                    repository = container.repository,
                    controller = container.controller,
                    goToCallbacks = goToCallbacks,
                    onResumeOriginChange = { playlistResumeOrigin = it },
                    requestedPlaylistId = playlistDeepLink.first,
                    requestedPlaylistNonce = playlistDeepLink.second,
                    smartAutoUpdateDefault = settings.smartPlaylistAutoUpdate,
                    trackActions = trackActions,
                    askPlaylistName = settings.askPlaylistName,
                    showNumbers = settings.playlistShowNumbers,
                    onTrackPlayed = { openPlayer() },
                    // W7 manager sort is a persisted settings field
                    // (playlistManagerSort, backup map round-trips it).
                    managerSort = settings.playlistManagerSort,
                    onManagerSortChange = { sort ->
                        container.settingsStore.update {
                            it.copy(playlistManagerSort = sort)
                        }
                    },
                    playlistSortTemplate = settings.playlistSortTemplate,
                    playlistSortReverse = settings.playlistSortReverse,
                    onPlaylistSortChange = { template, reverse ->
                        container.settingsStore.update {
                            it.copy(
                                playlistSortTemplate = template,
                                playlistSortReverse = reverse,
                            )
                        }
                    },
                    onOpenQueueManager = { managerOverlay = "QUEUE" },
                    onOpenBookmarkManager = { managerOverlay = "BOOKMARKS" },
                    onCreateFromFolder = { callback ->
                        pendingFolderPlaylist = callback
                        playlistFolderLauncher.launch(null)
                    },
                    fetchPlaylistText = { url ->
                        fetchPlaylistTextFromUrl(
                            url,
                            userAgent = settings.userAgent.headerValue(),
                            proxyProvider = container.proxyProvider,
                        )
                    },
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
                        }.onFailure { firstError ->
                            Log.e("NavoraApp", "SAF write grant failed, retrying read", firstError)
                            runCatching {
                                context.contentResolver.takePersistableUriPermission(
                                    Uri.parse(root),
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                )
                            }.onFailure {
                                Log.e("NavoraApp", "SAF read grant failed", it)
                                showMessage(
                                    resources.getString(R.string.saf_permission_failed),
                                )
                            }
                        }
                        if (root !in settings.safRoots) {
                            container.settingsStore.update {
                                it.copy(safRoots = it.safRoots + root)
                            }
                        }
                        scope.launch {
                            runCatching { scanSafRoot(root, manual = true) }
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
                    onScanRoot = { root -> scanSafRoot(root, manual = true) },
                    requestedSourcesTab = filesTabRequest.first,
                    sourcesTabRequestNonce = filesTabRequest.second,
                    networkStore = container.networkStore,
                    networkTimeoutMs = settings.networkTimeoutSeconds * 1000,
                    showHiddenFolders = settings.showHiddenFolders,
                    skipShortTracksSeconds = settings.skipShortTracksSeconds,
                    userAgent = settings.userAgent.headerValue(),
                    proxyProvider = container.proxyProvider,
                    onTrackPlayed = { openPlayer() },
                    scanSubfolders = settings.scanSubfolders,
                    fileSort = settings.fileBrowserSort,
                    fileSortAscending = settings.fileBrowserSortAscending,
                    onFileSortChange = { sort, ascending ->
                        container.settingsStore.update {
                            it.copy(
                                fileBrowserSort = sort,
                                fileBrowserSortAscending = ascending,
                            )
                        }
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
                            val languageChanged = new.language != settings.language ||
                                new.languagePackCode != settings.languagePackCode
                            container.settingsStore.update { new }
                            if (languageChanged) onLanguageChanged()
                        },
                        folders = folders,
                        onRescan = { rescan(manual = true) },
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
                                installedThemes = withContext(Dispatchers.IO) {
                                    container.themeStore.delete(theme.id)
                                    container.themeStore.list()
                                }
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
                        onCheckUpdate = { checkForUpdate(manual = true) },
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
                                    }.onFailure {
                                        Log.e("NavoraApp", "Unknown-sources launch failed", it)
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
                            }.onFailure { firstError ->
                                Log.e("NavoraApp", "Battery settings failed", firstError)
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            android.provider.Settings
                                                .ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.parse("package:" + context.packageName),
                                        ),
                                    )
                                }.onFailure {
                                    Log.e("NavoraApp", "App details launch failed", it)
                                }
                            }
                        },
                        onRemoveMissing = { rescan(manual = true) },
                        onFlushCoverCache = {
                            scope.launch(Dispatchers.IO) {
                                runCatching { clearArtworkCache(context) }
                                    .onFailure {
                                        Log.e("NavoraApp", "Cover cache flush failed", it)
                                    }
                            }
                        },
                        proxyConfig = proxyConfig,
                        proxyHasPassword = proxyHasPassword,
                        onSaveProxy = { config, password ->
                            container.proxyStore.save(config, password)
                            proxyConfig = container.proxyStore.current()
                            proxyHasPassword = container.proxyStore.hasPassword()
                            if (proxyHasPassword) {
                                BackupMigration.clearProxyNeedsPassword(context)
                            }
                            proxyTestState = ProxyTestUiState.Idle
                        },
                        proxyTestState = proxyTestState,
                        deepLinkPageId = settingsDeepLink.first,
                        deepLinkLeafId = settingsDeepLink.second,
                        deepLinkNonce = settingsDeepLink.third,
                        languagePackState = languagePackState,
                        onFetchLanguageIndex = { fetchLanguageIndex() },
                        onDownloadLanguagePack = { entry ->
                            val current = languagePackState
                            if (current is LanguagePackUiState.Available) {
                                languagePackState = current.copy(
                                    downloadingCode = entry.code,
                                )
                                scope.launch {
                                    val downloader =
                                        LanguagePackDownloader(
                                            LanguagePackFiles
                                                .store(context),
                                        )
                                    val result = downloader
                                        .downloadAndInstall(entry)
                                    languagePackState = when (result) {
                                        is LanguagePackResult.Ok ->
                                            current.copy(
                                                installed = withContext(
                                                    Dispatchers.IO,
                                                ) {
                                                    languagePackInstalledVersions()
                                                },
                                                downloadingCode = null,
                                            )
                                        is LanguagePackResult.Failed ->
                                            LanguagePackUiState.Error(
                                                offline = result.error is
                                                    LanguagePackError.Offline,
                                            )
                                    }
                                }
                            }
                        },
                        onDeleteLanguagePack = { code ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    LanguagePackFiles.store(context)
                                        .delete(code)
                                }
                                if (settings.languagePackCode == code) {
                                    container.settingsStore.update {
                                        it.copy(languagePackCode = "")
                                    }
                                    onLanguageChanged()
                                }
                                val current = languagePackState
                                if (current is
                                    LanguagePackUiState.Available
                                ) {
                                    languagePackState = current.copy(
                                        installed = withContext(
                                            Dispatchers.IO,
                                        ) {
                                            languagePackInstalledVersions()
                                        },
                                    )
                                }
                            }
                        },
                        onTestProxy = { config, password ->
                            if (proxyTestState !is ProxyTestUiState.Testing) {
                                proxyTestState = ProxyTestUiState.Testing
                                scope.launch {
                                    // Blank password in the form means the
                                    // saved one (same rule as save).
                                    val effectivePassword = password
                                        ?: container.proxyStore.password()
                                    val outcome = testProxyConnection(
                                        config,
                                        effectivePassword,
                                        settings.networkTimeoutSeconds * 1000,
                                    )
                                    proxyTestState = if (outcome.success) {
                                        ProxyTestUiState.Success(outcome.latencyMs)
                                    } else {
                                        ProxyTestUiState.Failed
                                    }
                                }
                            }
                        },
                    )
                }
            }
            }
            }
            // W7 managers as a layer over the content (opened from
            // Playlists); system back closes the layer first.
            AnimatedOverlay(target = managerOverlay, modifier = Modifier.fillMaxSize()) { overlay ->
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    when (overlay) {
                        "QUEUE" -> QueueManagerScreen(
                            controller = container.controller,
                            repository = container.repository,
                            onBack = { managerOverlay = null },
                            trackActions = trackActions,
                        )
                        else -> BookmarkManagerScreen(
                            controller = container.controller,
                            repository = container.repository,
                            onBack = { managerOverlay = null },
                            trackActions = trackActions,
                        )
                    }
                }
            }
            // Edge-swipe opens the drawer (the reference player guide_mainmenu_gesture:
            // swipe right). ModalNavigationDrawer's own edge zone is
            // narrow and loses to list gestures on MIUI, so a physical
            // left-edge strip (drawer side in every language) claims a
            // rightward drag past 56dp / a rightward fling. Inactive
            // while the player/managers cover the content.
            if (!nowPlayingOpen && managerOverlay == null &&
                !drawerState.isOpen
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(24.dp)
                        .pointerInput(Unit) {
                            val threshold = 56.dp.toPx()
                            val flingMin = 24.dp.toPx()
                            val flingVelocity = 400.dp.toPx()
                            awaitEachGesture {
                                val down = awaitFirstDown(
                                    requireUnconsumed = false,
                                )
                                val tracker =
                                    androidx.compose.ui.input.pointer.util
                                        .VelocityTracker()
                                tracker.addPosition(
                                    down.uptimeMillis, down.position,
                                )
                                var totalDx = 0f
                                var totalDy = 0f
                                var fired = false
                                while (true) {
                                    val event = awaitPointerEvent(
                                        PointerEventPass.Main,
                                    )
                                    val change = event.changes
                                        .firstOrNull { it.id == down.id }
                                        ?: break
                                    tracker.addPosition(
                                        change.uptimeMillis,
                                        change.position,
                                    )
                                    if (!change.pressed) {
                                        if (!fired && totalDx > flingMin &&
                                            totalDx > kotlin.math.abs(totalDy) &&
                                            tracker.calculateVelocity().x >=
                                            flingVelocity
                                        ) {
                                            scope.launch { drawerState.open() }
                                        }
                                        break
                                    }
                                    val delta = change.positionChange()
                                    totalDx += delta.x
                                    totalDy += delta.y
                                    if (!fired && totalDx >= threshold &&
                                        totalDx > kotlin.math.abs(totalDy)
                                    ) {
                                        fired = true
                                        change.consume()
                                        scope.launch { drawerState.open() }
                                    } else if (
                                        totalDx > viewConfiguration.touchSlop &&
                                        totalDx > kotlin.math.abs(totalDy)
                                    ) {
                                        change.consume()
                                    }
                                }
                            }
                        },
                )
            }
            }
        }
    }
    // Player sheet over the whole shell: dragging it down reveals
    // the library, top bar and mini-player already in place behind
    // it (mock-approved close animation). Transform is graphicsLayer
    // only; insets pad the content, background covers the full sheet.
    if (nowPlayingOpen) {
        Box(Modifier.fillMaxSize().playerSheet(playerSheet)) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(
                    Modifier.fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    NowPlayingScreen(
                    controller = container.controller,
                    onToggleFavorite = { track ->
                        scope.launch {
                            runCatching {
                                container.repository.setFavorite(track.id, !track.isFavorite)
                            }.onSuccess {
                                // Flip the heart/menu/widget now, not on
                                // the next queue reload.
                                container.controller.onTrackFavoriteChanged(
                                    track.id, !track.isFavorite,
                                )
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
                    fullArtworkLoader = { track ->
                        fullArtworkUri(context, container, track)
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
                    tagEditor = container.tagEditor,
                    lyricsSidecarWriter = container.lyricsSidecarWriter,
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
                    onTempoSteps = { tempoSteps(it) },
                    gestureFeedback = gestureFeedback,
                    onGestureFeedback = { gestureFeedback = it },
                    seekStepSeconds = settings.seekStepSeconds,
                    dspSettings = settings.dsp,
                    onDspSettingsChange = { dsp ->
                        container.settingsStore.update { it.withDsp(dsp) }
                    },
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onGoToAlbum = { track -> goToCallbacks.onGoToAlbum(track) },
                    onGoToPlaylist = { openManager("QUEUE") },
                    onClosePlayer = { closePlayerAnimated() },
                    closeDrag = sheetCloseDrag,
                    horizontalCloseDrag = sheetHorizontalCloseDrag,
                    sheetState = playerSheet,
                    )
                    }
                }
        }
    }
    }
    }
    }
    }

    languagePromptCode?.let { code ->
        val nativeName = remember(code) {
            java.util.Locale(code).getDisplayLanguage(
                java.util.Locale(code),
            ).replaceFirstChar { it.titlecase(java.util.Locale(code)) }
        }
        fun dismissPrompt() {
            container.settingsStore.update {
                it.copy(
                    dismissedLanguagePrompts =
                        it.dismissedLanguagePrompts + code,
                )
            }
            languagePromptCode = null
            languagePromptMessage = null
        }
        NavoraDialog(
            onDismiss = { if (!languagePromptBusy) dismissPrompt() },
            title = stringResource(R.string.language_prompt_title),
            confirmText = if (languagePromptMessage == null) {
                stringResource(R.string.language_prompt_download, nativeName)
            } else {
                null
            },
            onConfirm = {
                            languagePromptBusy = true
                            scope.launch {
                                val downloader = LanguagePackDownloader(
                                    LanguagePackFiles.store(context),
                                )
                                val index = downloader.fetchIndex()
                                val entry = (index as?
                                    LanguagePackResult.Ok)
                                    ?.value?.firstOrNull { it.code == code }
                                when {
                                    entry != null -> {
                                        val installed = downloader
                                            .downloadAndInstall(entry)
                                        languagePromptBusy = false
                                        if (installed is
                                            LanguagePackResult.Ok
                                        ) {
                                            container.settingsStore
                                                .update {
                                                    it.copy(
                                                        languagePackCode =
                                                            code,
                                                    )
                                                }
                                            languagePromptCode = null
                                            onLanguageChanged()
                                        } else {
                                            languagePromptMessage =
                                                resources.getString(
                                                    R.string
                                                        .language_prompt_failed,
                                                )
                                        }
                                    }
                                    index is LanguagePackResult.Ok -> {
                                        languagePromptBusy = false
                                        languagePromptMessage =
                                            resources.getString(
                                                R.string
                                                    .language_prompt_not_available,
                                                nativeName,
                                            )
                                    }
                                    else -> {
                                        languagePromptBusy = false
                                        languagePromptMessage =
                                            resources.getString(
                                                R.string
                                                    .language_prompt_failed,
                                            )
                                    }
                                }
                            }
                        },
            confirmEnabled = !languagePromptBusy,
            dismissText = stringResource(R.string.language_prompt_english),
            onDismissButton = {
                if (!languagePromptBusy) {
                        if (languagePromptMessage == null) {
                            container.settingsStore.update {
                                it.copy(language = AppLanguage.ENGLISH)
                            }
                            languagePromptCode = null
                            onLanguageChanged()
                        } else {
                            dismissPrompt()
                        }
                }
            },
        ) {
                Column {
                    Text(
                        languagePromptMessage ?: stringResource(
                            R.string.language_prompt_body, nativeName,
                        ),
                    )
                    if (languagePromptBusy) {
                        Spacer(Modifier.size(12.dp))
                        CircularProgressIndicator(Modifier.size(20.dp))
                    }
                }
        }
    }

    pendingRestore?.let { backup ->
        // Selective merge restore (audit 9): choose sections and
        // merge-vs-replace; defaults are the historic full replace.
        val available = BackupRestoreOptions.availableSections(backup)
        var selectedSections by remember(backup.createdAtMs) {
            mutableStateOf(available.toSet())
        }
        var mergeMode by remember(backup.createdAtMs) {
            mutableStateOf(false)
        }
        NavoraDialog(
    onDismiss = { pendingRestore = null },
    title = stringResource(R.string.restore_confirm_title),
    confirmText = stringResource(R.string.restore_confirm_action),
    onConfirm = {
                            val options = BackupRestoreOptions(
                                sections = selectedSections,
                                mode = if (mergeMode) {
                                    BackupRestoreMode.MERGE
                                } else {
                                    BackupRestoreMode.REPLACE
                                },
                            )
                            pendingRestore = null
                            scope.launch {
                                // Database first (one transaction), then the
                                // migration sections (themes before settings,
                                // so the active file theme resolves), settings
                                // last: a database failure leaves data untouched.
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val report = container.repository
                                            .restoreBackupData(backup, options)
                                        val applied = BackupMigration.apply(
                                            context, backup,
                                            container.networkStore,
                                            container.themeStore,
                                            container.proxyStore,
                                            options,
                                        )
                                        report to applied
                                    }
                                }
                                result.onSuccess { (report, applied) ->
                                    val applySettings = options.includes(
                                        BackupSection.SETTINGS,
                                    )
                                    val restoredSettings =
                                        io.github.asterlywin.navora.core.settingsschema
                                            .NavoraSettings.fromMap(backup.settings)
                                    val languageChanged = applySettings &&
                                        restoredSettings.language != settings.language
                                    if (applySettings) {
                                        container.settingsStore.update {
                                            restoredSettings
                                        }
                                    }
                                    proxyConfig = container.proxyStore.current()
                                    proxyHasPassword = container.proxyStore.hasPassword()
                                    scope.launch {
                                        installedThemes = withContext(Dispatchers.IO) {
                                            container.themeStore.list()
                                        }
                                    }
                                    val message = buildString {
                                        append(
                                            resources.getString(
                                                R.string.restore_done,
                                                report.playlistsRestored,
                                                report.bookmarksRestored,
                                            ),
                                        )
                                        if (report.playlistsMerged > 0) {
                                            append('\n').append(
                                                resources.getString(
                                                    R.string.restore_merged_note,
                                                    report.playlistsMerged,
                                                ),
                                            )
                                        }
                                        if (applied.sourcesNeedingPassword > 0) {
                                            append('\n').append(
                                                resources.getString(
                                                    R.string.restore_passwords_needed,
                                                    applied.sourcesNeedingPassword,
                                                ),
                                            )
                                        }
                                        if (applied.proxyNeedsPassword) {
                                            append('\n').append(
                                                resources.getString(
                                                    R.string.restore_proxy_password_needed,
                                                ),
                                            )
                                        }
                                        if (applySettings &&
                                            restoredSettings.safRoots.isNotEmpty()
                                        ) {
                                            append('\n').append(
                                                resources.getString(
                                                    R.string.restore_saf_regrant,
                                                ),
                                            )
                                        }
                                    }
                                    showMessage(message)
                                    if (languageChanged) onLanguageChanged()
                                }.onFailure { error ->
                                    Log.e("NavoraApp", "Restore failed", error)
                                    showMessage(resources.getString(R.string.restore_failed))
                                }
                            }
                        },
    confirmEnabled = selectedSections.isNotEmpty(),
    dismissText = stringResource(R.string.restore_cancel),
    onDismissButton = { pendingRestore = null },
) {
Column(
                    Modifier
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(stringResource(R.string.restore_confirm_body))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.restore_choose_sections))
                    available.forEach { section ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = section in selectedSections,
                                onCheckedChange = { checked ->
                                    selectedSections = if (checked) {
                                        selectedSections + section
                                    } else {
                                        selectedSections - section
                                    }
                                },
                            )
                            Text(
                                text = restoreSectionLabel(backup, section),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    Spacer(Modifier.size(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = !mergeMode,
                            onClick = { mergeMode = false },
                        )
                        Text(
                            text = stringResource(
                                R.string.restore_mode_replace,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = mergeMode,
                            onClick = { mergeMode = true },
                        )
                        Text(
                            text = stringResource(
                                R.string.restore_mode_merge,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.backup_transfer_note))
                }
}
    }

    infoTrack?.let { track ->
        FileInfoDialog(
            track = track,
            tagEditor = container.tagEditor,
            controller = container.controller,
            onDismiss = { infoTrack = null },
            onSetGroupArtwork = { forArtist, uriString ->
                scope.launch {
                    val count = runCatching {
                        container.repository.setGroupArtwork(
                            album = track.album,
                            albumArtist = track.albumArtist,
                            artist = track.artistDisplay,
                            uri = uriString,
                            forArtist = forArtist,
                        )
                    }.onFailure {
                        Log.e("NavoraApp", "Group cover failed", it)
                    }.getOrNull()
                    if (count != null) {
                        withContext(Dispatchers.IO) {
                            runCatching { clearArtworkCache(context) }
                        }
                        showMessage(
                            resources.getString(
                                R.string.group_cover_done, count,
                            ),
                        )
                    } else {
                        showMessage(
                            resources.getString(R.string.group_cover_failed),
                        )
                    }
                }
            },
            onEdited = { tags, artworkChanged ->
                scope.launch {
                    val artworkUri = when {
                        !artworkChanged -> track.artworkUri
                        tags.artwork != null -> withContext(Dispatchers.IO) {
                            writeArtworkCacheFile(context, tags.artwork!!, track.uri)
                        }
                        else -> null
                    }
                    val updatedTrack = track.copy(
                        title = tags.title.ifBlank { track.title },
                        artist = tags.artist,
                        album = tags.album,
                        albumArtist = tags.albumArtist.ifBlank { tags.artist },
                        genre = tags.genre.takeIf { it.isNotBlank() },
                        year = tags.year,
                        trackNumber = tags.trackNumber,
                        discNumber = tags.discNumber,
                        artworkUri = artworkUri,
                    )
                    runCatching {
                        container.repository.updateTrackMetadata(updatedTrack)
                    }.onFailure {
                        Log.e("NavoraApp", "Tag edit library update failed", it)
                        showMessage(resources.getString(R.string.tag_edit_update_failed))
                    }
                    // Refresh queue snapshot + live media metadata so
                    // now-playing/mini/notification/widget/queue rows
                    // show the edit now, not the pre-edit snapshot.
                    container.controller.onTrackMetadataChanged(updatedTrack)
                    if (artworkChanged) {
                        withContext(Dispatchers.IO) {
                            runCatching { clearArtworkCache(context) }
                                .onFailure {
                                    Log.e("NavoraApp", "Artwork cache clear failed", it)
                                }
                        }
                    }
                }
            },
        )
    }

    if (addToPlaylistTracks.isNotEmpty()) {
        AddToPlaylistDialog(
            container = container,
            tracks = addToPlaylistTracks,
            askPlaylistName = settings.askPlaylistName,
            showMessage = ::showMessage,
            onDismiss = { addToPlaylistTracks = emptyList() },
        )
    }
}

/**
 * Drawer gesture gate: opening gestures are blocked while the player or
 * a manager layer covers the content (the explicit hamburger still
 * opens it), but an OPEN drawer must always be closable — scrim tap
 * and swipe-close stay live over every layer.
 */
internal fun drawerGesturesEnabled(
    drawerOpen: Boolean,
    nowPlayingOpen: Boolean,
    managerOpen: Boolean,
): Boolean = drawerOpen || (!nowPlayingOpen && !managerOpen)
