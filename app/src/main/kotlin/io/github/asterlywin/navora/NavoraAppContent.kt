package io.github.asterlywin.navora

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.DrawerState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.asterlywin.navora.core.model.GoToTarget
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.spec
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.ui.clearArtworkCache
import io.github.asterlywin.navora.core.ui.MaskEmblem
import io.github.asterlywin.navora.core.ui.GestureFeedback
import io.github.asterlywin.navora.core.ui.SelectionActionBar
import io.github.asterlywin.navora.core.ui.SelectionHeader
import io.github.asterlywin.navora.core.ui.SelectionToolbarState
import io.github.asterlywin.navora.core.ui.playerSheet
import io.github.asterlywin.navora.core.ui.playerSheetMini
import io.github.asterlywin.navora.core.ui.AnimatedOverlay
import io.github.asterlywin.navora.feature.dsp.DspScreen
import io.github.asterlywin.navora.feature.library.LibraryScreen
import io.github.asterlywin.navora.feature.library.LibraryTab
import io.github.asterlywin.navora.feature.library.LibraryViewModel
import io.github.asterlywin.navora.feature.nowplaying.BookmarkManagerScreen
import io.github.asterlywin.navora.feature.nowplaying.QueueManagerScreen
import io.github.asterlywin.navora.feature.playlists.PlaylistsScreen
import io.github.asterlywin.navora.feature.playlists.ResumeOrigin
import io.github.asterlywin.navora.feature.files.FilesScreen
import io.github.asterlywin.navora.feature.settings.SettingsScreen
import io.github.asterlywin.navora.feature.settings.ProxyTestUiState
import io.github.asterlywin.navora.core.media.LanguagePackDownloader
import io.github.asterlywin.navora.core.media.LanguagePackError
import io.github.asterlywin.navora.core.media.LanguagePackResult
import io.github.asterlywin.navora.feature.settings.LanguagePackUiState
import io.github.asterlywin.navora.feature.settings.UpdateUiState
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import io.github.asterlywin.navora.sources.network.testProxyConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.MutableState
import io.github.asterlywin.navora.core.model.GoToCallbacks
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.ui.PlayerSheetState
import io.github.asterlywin.navora.core.ui.TrackActionCallbacks
import kotlinx.coroutines.CoroutineScope

@Composable
internal fun NavoraPermissionGate(
    permissionLauncher: ActivityResultLauncher<String>,
    audioPermission: String,
) {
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
}

@Composable
internal fun NavoraDrawerContent(
    container: AppContainer,
    settings: io.github.asterlywin.navora.core.settingsschema.NavoraSettings,
    context: Context,
    resources: android.content.res.Resources,
    scope: CoroutineScope,
    destination: Destination,
    libraryTab: LibraryTab,
    drawerState: DrawerState,
    closeDrawer: () -> Unit,
    applyDrawerTarget: (DrawerEntry) -> Unit,
    applyDrawerTargetResolved: (DrawerTarget) -> Unit,
    showMessage: (String) -> Unit,
    createPlaylistFromShell: () -> Unit,
) {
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
}

@Composable
internal fun NavoraShellTopBar(
    managerOverlay: String?,
    destination: Destination,
    libraryTab: LibraryTab,
    selectionToolbar: SelectionToolbarState,
    drawerState: DrawerState,
    scope: CoroutineScope,
    goLibraryTab: (LibraryTab) -> Unit,
) {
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
}

@Composable
internal fun NavoraShellBottomBar(
    container: AppContainer,
    settings: io.github.asterlywin.navora.core.settingsschema.NavoraSettings,
    destination: Destination,
    managerOverlay: String?,
    nowPlayingOpen: Boolean,
    playerSheet: PlayerSheetState,
    selectionToolbar: SelectionToolbarState,
    gestureFeedback: GestureFeedback?,
    shellActionState: MutableState<String?>,
    openPlayer: () -> Unit,
    navigate: (Destination) -> Unit,
    openManager: (String) -> Unit,
    gestureAction: (GestureAction) -> Unit,
    volumeSteps: (Int) -> Unit,
    tempoSteps: (Int) -> Unit,
    createPlaylistFromShell: () -> Unit,
) {
    var shellAction by shellActionState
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
}

@Composable
internal fun NavoraScanStatusStrip(
    scanning: Boolean,
    scanFailed: Boolean,
) {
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
}

@Composable
internal fun NavoraDestinationContent(
    dest: Destination,
    container: AppContainer,
    settings: io.github.asterlywin.navora.core.settingsschema.NavoraSettings,
    context: Context,
    resources: android.content.res.Resources,
    scope: CoroutineScope,
    selectionToolbar: SelectionToolbarState,
    scanning: Boolean,
    filesTabRequest: Pair<Int, Int>,
    settingsDeepLink: Triple<String?, String?, Int>,
    playlistDeepLink: Pair<Long?, Int>,
    playlistFolderLauncher: ActivityResultLauncher<Uri?>,
    backupCreateLauncher: ActivityResultLauncher<String>,
    backupRestoreLauncher: ActivityResultLauncher<Array<String>>,
    settingsExportLauncher: ActivityResultLauncher<String>,
    settingsImportLauncher: ActivityResultLauncher<Array<String>>,
    themeImportLauncher: ActivityResultLauncher<Array<String>>,
    themeExportLauncher: ActivityResultLauncher<String>,
    trackActions: TrackActionCallbacks,
    goToCallbacks: GoToCallbacks,
    openPlayer: () -> Unit,
    navigate: (Destination) -> Unit,
    showMessage: (String) -> Unit,
    checkForUpdate: (Boolean) -> Unit,
    fetchLanguageIndex: () -> Unit,
    languagePackInstalledVersions: () -> Map<String, Int>,
    rescan: (Boolean) -> Unit,
    rescanNow: suspend (Boolean) -> Unit,
    scanSafRoot: suspend (String, Boolean) -> Result<Int>,
    onLanguageChanged: () -> Unit,
    libraryTabState: MutableState<LibraryTab>,
    requestedTabState: MutableState<LibraryTab?>,
    shellActionState: MutableState<String?>,
    managerOverlayState: MutableState<String?>,
    addToPlaylistTracksState: MutableState<List<Track>>,
    installedThemesState: MutableState<List<FileTheme>>,
    updateStateState: MutableState<UpdateUiState>,
    languagePackStateState: MutableState<LanguagePackUiState>,
    proxyConfigState: MutableState<ProxyConfig>,
    proxyHasPasswordState: MutableState<Boolean>,
    proxyTestStateState: MutableState<ProxyTestUiState>,
    downloadedUpdateState: MutableState<java.io.File?>,
    goToRequestState: MutableState<GoToTarget?>,
    playlistResumeOriginState: MutableState<ResumeOrigin?>,
    pendingFolderPlaylistState: MutableState<((List<Track>, String) -> Unit)?>,
    themeExportTargetState: MutableState<FileTheme?>,
) {
    var libraryTab by libraryTabState
    var requestedTab by requestedTabState
    var shellAction by shellActionState
    var managerOverlay by managerOverlayState
    var addToPlaylistTracks by addToPlaylistTracksState
    var installedThemes by installedThemesState
    var updateState by updateStateState
    var languagePackState by languagePackStateState
    var proxyConfig by proxyConfigState
    var proxyHasPassword by proxyHasPasswordState
    var proxyTestState by proxyTestStateState
    var downloadedUpdate by downloadedUpdateState
    var goToRequest by goToRequestState
    var playlistResumeOrigin by playlistResumeOriginState
    var pendingFolderPlaylist by pendingFolderPlaylistState
    var themeExportTarget by themeExportTargetState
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
                onRefresh = { rescanNow(true) },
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
                    runCatching { scanSafRoot(root, true) }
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
            onScanRoot = { root -> scanSafRoot(root, true) },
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
                onRescan = { rescan(true) },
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
                onCheckUpdate = { checkForUpdate(true) },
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
                onRemoveMissing = { rescan(true) },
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

@Composable
internal fun BoxScope.NavoraManagerOverlayAndEdgeSwipe(
    container: AppContainer,
    scope: CoroutineScope,
    nowPlayingOpen: Boolean,
    drawerState: DrawerState,
    managerOverlayState: MutableState<String?>,
    trackActions: TrackActionCallbacks,
) {
    var managerOverlay by managerOverlayState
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
