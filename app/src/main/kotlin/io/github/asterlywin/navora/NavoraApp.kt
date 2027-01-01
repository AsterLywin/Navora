package io.github.asterlywin.navora
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.util.Log
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.DrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.asterlywin.navora.core.media.IncrementalScan
import io.github.asterlywin.navora.core.model.GoToTarget
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.core.settingsschema.BackupCodec
import io.github.asterlywin.navora.core.settingsschema.BackupError
import io.github.asterlywin.navora.core.settingsschema.BackupResult
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.settingsschema.tempoAfterSteps
import io.github.asterlywin.navora.core.ui.GestureFeedback
import io.github.asterlywin.navora.core.ui.formatDuration
import io.github.asterlywin.navora.core.ui.SelectionToolbarState
import io.github.asterlywin.navora.core.ui.CloseDragCallbacks
import io.github.asterlywin.navora.core.ui.HorizontalCloseDragCallbacks
import io.github.asterlywin.navora.core.ui.playerSheet
import io.github.asterlywin.navora.core.ui.rememberPlayerSheetState
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import io.github.asterlywin.navora.feature.library.LibraryTab
import io.github.asterlywin.navora.feature.playlists.ResumeOrigin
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
    val backStack = rememberSaveable(key = "navora.app.NavoraApp.backStack",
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
    var destination by rememberSaveable(key = "navora.app.NavoraApp.destination") { mutableStateOf(backStack.current) }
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
    val libraryTabState = rememberSaveable(key = "navora.app.NavoraApp.libraryTabState") { mutableStateOf(LibraryTab.SONGS) }
    var libraryTab by libraryTabState
    val requestedTabState = remember { mutableStateOf<LibraryTab?>(null) }
    var requestedTab by requestedTabState
    val shellActionState = remember { mutableStateOf<String?>(null) }
    var shellAction by shellActionState
    // Library multi-select bridge: the visible library track list
    // publishes its selection here; while active the shell top bar
    // becomes the selection header and the bottom toolbar becomes
    // the selection toolbar (the reference player), mini-player untouched between.
    val selectionToolbar = remember { SelectionToolbarState() }
    var nowPlayingOpen by rememberSaveable(key = "navora.app.NavoraApp.nowPlayingOpen") { mutableStateOf(false) }
    // Swipe-down-to-close sheet: offset is float state read only
    // in graphicsLayer lambdas, so dragging recomposes nothing.
    // sheetActive/drag bases are plain holders, NOT snapshot
    // state: flipping composition state at grab time invalidated
    // readers and hitched the first drag frames.
    val playerSheet = rememberPlayerSheetState()
    val sheetActive = remember { booleanArrayOf(false) }
    val sheetReducedMotion = rememberReducedMotion()
    val sheetDensity = LocalDensity.current.density
    val sheetDragBasePx = remember { floatArrayOf(0f) }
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
        if (!nowPlayingOpen || sheetActive[0]) return
        sheetActive[0] = true
        scope.launch {
            playerSheet.animateClose(sheetReducedMotion)
            nowPlayingOpen = false
            sheetActive[0] = false
        }
    }
    val sheetCloseDrag = remember(playerSheet, sheetReducedMotion) {
        CloseDragCallbacks(
            onStart = {
                sheetActive[0] = true
                sheetDragBasePx[0] = playerSheet.offsetPx.value
            },
            // Synchronous write in the pointer event — launching
            // a coroutine per move sample made the sheet trail
            // the finger (horizontal close lag on Redmi 9).
            onDrag = { dyPx ->
                playerSheet.dragTo(sheetDragBasePx[0] + dyPx)
            },
            onRelease = { _, velocityY ->
                scope.launch {
                    val closed = playerSheet.settle(
                        velocityYPxPerSec = velocityY,
                        density = sheetDensity,
                        reducedMotion = sheetReducedMotion,
                    )
                    if (closed) nowPlayingOpen = false
                    sheetActive[0] = false
                }
            },
        )
    }
    val sheetDragBaseXPx = remember { floatArrayOf(0f) }
    val sheetHorizontalCloseDrag = remember(
        playerSheet, sheetReducedMotion,
    ) {
        HorizontalCloseDragCallbacks(
            onStart = {
                sheetActive[0] = true
                sheetDragBaseXPx[0] = playerSheet.offsetXPx.value
            },
            onDrag = { dxPx ->
                playerSheet.dragToX(sheetDragBaseXPx[0] + dxPx)
            },
            onRelease = { _, velocityX ->
                scope.launch {
                    val closed = playerSheet.settleHorizontal(
                        velocityXPxPerSec = velocityX,
                        density = sheetDensity,
                        reducedMotion = sheetReducedMotion,
                    )
                    if (closed) nowPlayingOpen = false
                    sheetActive[0] = false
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
    val managerOverlayState = rememberSaveable(key = "navora.app.NavoraApp.managerOverlayState") { mutableStateOf<String?>(null) }
    var managerOverlay by managerOverlayState
    // Mirrored as Compose state: reading backStack.canGoBack alone would not
    // recompose this scope (destination is only read in Scaffold lambdas),
    // leaving BackHandler disabled.
    var canGoBack by rememberSaveable(key = "navora.app.NavoraApp.canGoBack") { mutableStateOf(backStack.canGoBack) }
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
    var filesTabRequest by rememberSaveable(key = "navora.app.NavoraApp.filesTabRequest") {
        mutableStateOf(0 to 0)
    }
    var settingsDeepLink by rememberSaveable(key = "navora.app.NavoraApp.settingsDeepLink") {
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
    val addToPlaylistTracksState = remember { mutableStateOf<List<Track>>(emptyList()) }
    var addToPlaylistTracks by addToPlaylistTracksState
    // Batch-3 gesture feedback flash: one host-owned state rendered over
    // both now-playing and the mini-player, auto-hidden here so every
    // surface shows the same pill for the same time.
    val gestureFeedbackState = remember { mutableStateOf<GestureFeedback?>(null) }
    var gestureFeedback by gestureFeedbackState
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
    val infoTrackState = remember { mutableStateOf<Track?>(null) }
    var infoTrack by infoTrackState
    val pendingRestoreState = remember { mutableStateOf<NavoraBackup?>(null) }
    var pendingRestore by pendingRestoreState
    // themeStore.list() reads + decodes every installed theme file; it
    // ran on the main thread in composition. Load/refresh on IO instead.
    val installedThemesState = remember { mutableStateOf<List<FileTheme>>(emptyList()) }
    var installedThemes by installedThemesState
    LaunchedEffect(Unit) {
        installedThemes = withContext(Dispatchers.IO) { container.themeStore.list() }
    }
    val updateStateState = remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    var updateState by updateStateState
    val languagePackStateState = remember {
        mutableStateOf<LanguagePackUiState>(LanguagePackUiState.Idle)
    }
    var languagePackState by languagePackStateState
    // First-run system-language prompt: shown once per language
    // code when the device language is neither built-in nor an
    // installed pack. The dialog itself does no network; only
    // tapping Download fetches the index, then the pack if present.
    val languagePromptCodeState = remember { mutableStateOf<String?>(null) }
    var languagePromptCode by languagePromptCodeState
    val languagePromptBusyState = remember { mutableStateOf(false) }
    var languagePromptBusy by languagePromptBusyState
    val languagePromptMessageState = remember { mutableStateOf<String?>(null) }
    var languagePromptMessage by languagePromptMessageState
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
    val proxyConfigState = remember { mutableStateOf(container.proxyStore.current()) }
    var proxyConfig by proxyConfigState
    val proxyHasPasswordState = remember { mutableStateOf(container.proxyStore.hasPassword()) }
    var proxyHasPassword by proxyHasPasswordState
    val proxyTestStateState = remember {
        mutableStateOf<ProxyTestUiState>(ProxyTestUiState.Idle)
    }
    var proxyTestState by proxyTestStateState
    val downloadedUpdateState = remember { mutableStateOf<java.io.File?>(null) }
    var downloadedUpdate by downloadedUpdateState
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

    NavoraExternalUrisEffect(
        container = container,
        context = context,
        resources = resources,
        scope = scope,
        snackbar = snackbar,
        externalUris = externalUris,
        onExternalConsumed = onExternalConsumed,
        settings = settings,
        openPlayer = ::openPlayer,
        navigate = ::navigate,
    )

    NavoraShortcutEffect(
        container = container,
        settings = settings,
        hasPermission = hasPermission,
        shortcut = shortcut,
        openPlayer = ::openPlayer,
        onShortcutConsumed = onShortcutConsumed,
    )

    NavoraPlaybackObserversEffect(
        container = container,
        context = context,
        scope = scope,
    )

    NavoraVoiceSearchEffect(
        container = container,
        settings = settings,
        hasPermission = hasPermission,
        voiceQuery = voiceQuery,
        openPlayer = ::openPlayer,
        onVoiceQueryConsumed = onVoiceQueryConsumed,
    )

    // Phase 5 backup / settings file flows. Writing goes through the system
    // file picker; reading validates fully before anything is applied, and
    // a restore always asks for confirmation first.
    fun showMessage(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    NavoraLanguagePackRecoveryEffect(
        container = container,
        context = context,
        resources = resources,
        showMessage = ::showMessage,
    )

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
    val goToRequestState = remember { mutableStateOf<GoToTarget?>(null) }
    var goToRequest by goToRequestState
    val goToCallbacks = rememberGoToCallbacks { target ->
        goToRequest = target
        navigate(Destination.LIBRARY)
    }
    // Per-playlist resume tracking at app level: PlaylistsScreen reports
    // the queue origin; this collector keeps the resume point current
    // even after leaving the playlists tab (background playback while
    // the app process lives; the service persists the queue itself).
    val playlistResumeOriginState = remember { mutableStateOf<ResumeOrigin?>(null) }
    var playlistResumeOrigin by playlistResumeOriginState
    NavoraPlaylistResumeEffect(
        container = container,
        playlistResumeOriginState = playlistResumeOriginState,
    )

    // W7 "Create playlist from folder…": SAF tree picker owned by the host.
    // The picked folder becomes a persisted SAF root (same grant flow as
    // Files) so its tracks are real library rows the playlist can point at
    // and auto-scan keeps them fresh; the scan result goes back to
    // PlaylistsScreen, which creates the playlist.
    val pendingFolderPlaylistState = remember {
        mutableStateOf<((List<Track>, String) -> Unit)?>(null)
    }
    var pendingFolderPlaylist by pendingFolderPlaylistState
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
    val themeExportTargetState = remember { mutableStateOf<FileTheme?>(null) }
    var themeExportTarget by themeExportTargetState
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
        NavoraPermissionGate(
            permissionLauncher = permissionLauncher,
            audioPermission = audioPermission,
        )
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
            NavoraDrawerContent(
                container = container,
                settings = settings,
                context = context,
                resources = resources,
                scope = scope,
                destination = destination,
                libraryTab = libraryTab,
                drawerState = drawerState,
                closeDrawer = ::closeDrawer,
                applyDrawerTarget = ::applyDrawerTarget,
                applyDrawerTargetResolved = ::applyDrawerTargetResolved,
                showMessage = ::showMessage,
                createPlaylistFromShell = ::createPlaylistFromShell,
            )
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
            NavoraShellTopBar(
                managerOverlay = managerOverlay,
                destination = destination,
                libraryTab = libraryTab,
                selectionToolbar = selectionToolbar,
                drawerState = drawerState,
                scope = scope,
                goLibraryTab = ::goLibraryTab,
            )
        },
        bottomBar = {
            NavoraShellBottomBar(
                container = container,
                settings = settings,
                destination = destination,
                managerOverlay = managerOverlay,
                nowPlayingOpen = nowPlayingOpen,
                playerSheet = playerSheet,
                selectionToolbar = selectionToolbar,
                gestureFeedback = gestureFeedback,
                shellActionState = shellActionState,
                openPlayer = ::openPlayer,
                navigate = ::navigate,
                openManager = ::openManager,
                gestureAction = ::gestureAction,
                volumeSteps = ::volumeSteps,
                tempoSteps = ::tempoSteps,
                createPlaylistFromShell = ::createPlaylistFromShell,
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            NavoraScanStatusStrip(
                scanning = scanning,
                scanFailed = scanFailed,
            )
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
            NavoraDestinationContent(
                dest = dest,
                container = container,
                settings = settings,
                context = context,
                resources = resources,
                scope = scope,
                selectionToolbar = selectionToolbar,
                scanning = scanning,
                filesTabRequest = filesTabRequest,
                settingsDeepLink = settingsDeepLink,
                playlistDeepLink = playlistDeepLink,
                playlistFolderLauncher = playlistFolderLauncher,
                backupCreateLauncher = backupCreateLauncher,
                backupRestoreLauncher = backupRestoreLauncher,
                settingsExportLauncher = settingsExportLauncher,
                settingsImportLauncher = settingsImportLauncher,
                themeImportLauncher = themeImportLauncher,
                themeExportLauncher = themeExportLauncher,
                trackActions = trackActions,
                goToCallbacks = goToCallbacks,
                openPlayer = ::openPlayer,
                navigate = ::navigate,
                showMessage = ::showMessage,
                checkForUpdate = ::checkForUpdate,
                fetchLanguageIndex = ::fetchLanguageIndex,
                languagePackInstalledVersions = ::languagePackInstalledVersions,
                rescan = ::rescan,
                rescanNow = ::rescanNow,
                scanSafRoot = ::scanSafRoot,
                onLanguageChanged = onLanguageChanged,
                libraryTabState = libraryTabState,
                requestedTabState = requestedTabState,
                shellActionState = shellActionState,
                managerOverlayState = managerOverlayState,
                addToPlaylistTracksState = addToPlaylistTracksState,
                installedThemesState = installedThemesState,
                updateStateState = updateStateState,
                languagePackStateState = languagePackStateState,
                proxyConfigState = proxyConfigState,
                proxyHasPasswordState = proxyHasPasswordState,
                proxyTestStateState = proxyTestStateState,
                downloadedUpdateState = downloadedUpdateState,
                goToRequestState = goToRequestState,
                playlistResumeOriginState = playlistResumeOriginState,
                pendingFolderPlaylistState = pendingFolderPlaylistState,
                themeExportTargetState = themeExportTargetState,
            )
            }
            }
            NavoraManagerOverlayAndEdgeSwipe(
                container = container,
                scope = scope,
                nowPlayingOpen = nowPlayingOpen,
                drawerState = drawerState,
                managerOverlayState = managerOverlayState,
                trackActions = trackActions,
            )
            }
        }
    }
    NavoraPlayerSheetOverlay(
        container = container,
        settings = settings,
        context = context,
        scope = scope,
        nowPlayingOpen = nowPlayingOpen,
        playerSheet = playerSheet,
        drawerState = drawerState,
        goToCallbacks = goToCallbacks,
        trackActions = trackActions,
        closePlayerAnimated = ::closePlayerAnimated,
        navigate = ::navigate,
        openFavorites = { goLibraryTab(LibraryTab.FAVORITES) },
        openManager = ::openManager,
        gestureAction = ::gestureAction,
        volumeSteps = ::volumeSteps,
        tempoSteps = ::tempoSteps,
        sheetCloseDrag = sheetCloseDrag,
        sheetHorizontalCloseDrag = sheetHorizontalCloseDrag,
        gestureFeedbackState = gestureFeedbackState,
        infoTrackState = infoTrackState,
    )
    }
    }
    }
    }

    NavoraLanguagePromptDialog(
        container = container,
        context = context,
        resources = resources,
        scope = scope,
        onLanguageChanged = onLanguageChanged,
        languagePromptCodeState = languagePromptCodeState,
        languagePromptBusyState = languagePromptBusyState,
        languagePromptMessageState = languagePromptMessageState,
    )

    NavoraRestoreDialog(
        container = container,
        settings = settings,
        context = context,
        resources = resources,
        scope = scope,
        showMessage = ::showMessage,
        onLanguageChanged = onLanguageChanged,
        pendingRestoreState = pendingRestoreState,
        installedThemesState = installedThemesState,
        proxyConfigState = proxyConfigState,
        proxyHasPasswordState = proxyHasPasswordState,
    )

    NavoraInfoTrackDialog(
        container = container,
        context = context,
        resources = resources,
        scope = scope,
        showMessage = ::showMessage,
        infoTrackState = infoTrackState,
    )

    NavoraAddToPlaylistOverlay(
        container = container,
        settings = settings,
        showMessage = ::showMessage,
        addToPlaylistTracksState = addToPlaylistTracksState,
    )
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
