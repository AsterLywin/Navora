package io.github.asterlywin.navora.feature.playlists
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.model.GoToCallbacks
import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.playlistGroupNames
import io.github.asterlywin.navora.core.model.playlistSections
import io.github.asterlywin.navora.core.model.resolvePlaylistResume
import io.github.asterlywin.navora.core.model.PlaylistKind
import io.github.asterlywin.navora.core.model.SmartPlaylistRules
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.playlistformat.M3u
import io.github.asterlywin.navora.core.playlistformat.Xspf
import io.github.asterlywin.navora.core.domain.TrackSorting
import io.github.asterlywin.navora.core.model.PlaylistManagerSort
import io.github.asterlywin.navora.core.model.SortTemplate
import io.github.asterlywin.navora.core.model.sortPlaylistsForManager
import io.github.asterlywin.navora.core.ui.NavoraChoiceDialog
import io.github.asterlywin.navora.core.ui.animateItemUnlessReducedMotion
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import io.github.asterlywin.navora.core.ui.NavoraConfirmDialog
import io.github.asterlywin.navora.core.ui.NavoraDialog
import io.github.asterlywin.navora.core.ui.NavoraDropdownMenu
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.NavoraPullToRefresh
import io.github.asterlywin.navora.core.ui.NavoraInputDialog
import io.github.asterlywin.navora.core.ui.SelectionMarker
import io.github.asterlywin.navora.player.api.PlaybackController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
@Composable
fun PlaylistsScreen(
    repository: LibraryRepository,
    controller: PlaybackController,
    modifier: Modifier = Modifier,
    smartAutoUpdateDefault: Boolean = true,
    trackActions: io.github.asterlywin.navora.core.ui.TrackActionCallbacks? = null,
    /** W5: false creates directly with an auto name, no name dialog. */
    askPlaylistName: Boolean = true,
    /** W5: number tracks in the playlist detail list. */
    showNumbers: Boolean = false,
    /** Opens Now Playing after a track tap / play action (host navigation). */
    onTrackPlayed: () -> Unit = {},
    /** W7 manager sort (persisted by the host in settings). */
    managerSort: PlaylistManagerSort = PlaylistManagerSort.NAME,
    onManagerSortChange: (PlaylistManagerSort) -> Unit = {},
    /** Last the reference player sorting template + Reverse (persisted by the host). */
    playlistSortTemplate: SortTemplate = SortTemplate.DISPLAYED_TEXT,
    playlistSortReverse: Boolean = false,
    onPlaylistSortChange: (SortTemplate, Boolean) -> Unit = { _, _ -> },
    /** W7 dedicated managers (audit G12); null hides the entry points. */
    onOpenQueueManager: (() -> Unit)? = null,
    onOpenBookmarkManager: (() -> Unit)? = null,
    /**
     * Host folder picker + scan for "Create playlist from folder…":
     * calls back with the folder's tracks and a suggested name.
     */
    onCreateFromFolder: (((List<Track>, String) -> Unit) -> Unit)? = null,
    /** Host HTTP fetch for "Import playlist from URL…"; null hides it. */
    fetchPlaylistText: (suspend (String) -> String?)? = null,
    /**
     * "Go to album/artist" for the track menu (the reference player §3-5): the host
     * switches to the library and lands on the target. Wired into the
     * detail track menu once core-ui's TrackMenuActions grows the two
     * go-to slots; null hides the items.
     */
    goToCallbacks: GoToCallbacks? = null,
    /** Host mirrors resume tracking app-wide (survives leaving this tab). */
    onResumeOriginChange: (ResumeOrigin?) -> Unit = {},
    /**
     * Sidebar deep link: open this playlist's detail. Applied on
     * every [requestedPlaylistNonce] change (and on first
     * composition, when the host navigates here with a request
     * already set), so re-tapping the same sidebar playlist after
     * backing out of its detail reopens it. A null id is no request.
     */
    requestedPlaylistId: Long? = null,
    requestedPlaylistNonce: Int = 0,
) {
    val playlists by repository.observePlaylists()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    // Only the current id is needed; whole-state collection recomposed
    // this screen on every 500ms position tick.
    val currentTrackId by remember(controller) {
        controller.state.map { it.currentTrack?.id }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)
    // Open/target playlists are stored by id and derived from the live
    // list: rotation keeps the detail open, renames/rules show fresh
    // values instead of a stale snapshot, and a deleted playlist closes
    // its detail instead of lingering.
    var openPlaylistId by rememberSaveable(key = "navora.playlists.PlaylistsScreen.openPlaylistId") { mutableStateOf<Long?>(null) }
    LaunchedEffect(requestedPlaylistNonce) {
        if (requestedPlaylistId != null) {
            openPlaylistId = requestedPlaylistId
        }
    }
    var createOpen by rememberSaveable(key = "navora.playlists.PlaylistsScreen.createOpen") { mutableStateOf(false) }
    var createMenuOpen by remember { mutableStateOf(false) }
    var smartCreateOpen by rememberSaveable(key = "navora.playlists.PlaylistsScreen.smartCreateOpen") { mutableStateOf(false) }
    var smartEditTargetId by rememberSaveable(key = "navora.playlists.PlaylistsScreen.smartEditTargetId") { mutableStateOf<Long?>(null) }
    var renameTargetId by rememberSaveable(key = "navora.playlists.PlaylistsScreen.renameTargetId") { mutableStateOf<Long?>(null) }
    var deleteTargetId by rememberSaveable(key = "navora.playlists.PlaylistsScreen.deleteTargetId") { mutableStateOf<Long?>(null) }
    var detailsTargetId by rememberSaveable(key = "navora.playlists.PlaylistsScreen.detailsTargetId") { mutableStateOf<Long?>(null) }
    var duplicateTargetId by rememberSaveable(key = "navora.playlists.PlaylistsScreen.duplicateTargetId") { mutableStateOf<Long?>(null) }
    var sortOpen by remember { mutableStateOf(false) }
    var queueSortOpen by remember { mutableStateOf(false) }
    var importUrlOpen by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var deleteSelectedConfirm by remember { mutableStateOf(false) }
    var mergeOpen by remember { mutableStateOf(false) }
    var groupTargetId by rememberSaveable(key = "navora.playlists.PlaylistsScreen.groupTargetId") { mutableStateOf<Long?>(null) }
    var resumeChoiceId by rememberSaveable(key = "navora.playlists.PlaylistsScreen.resumeChoiceId") { mutableStateOf<Long?>(null) }
    var collapsedGroups by remember { mutableStateOf<Set<String>>(emptySet()) }
    // Per-playlist resume: which playlist the current queue came from.
    // The host (NavoraApp) owns the single collector mirroring playback
    // into that playlist's resume point; this screen only reports the
    // origin. (A duplicate collector here used to double every resume
    // write and re-sort the queue ids on every position tick.)
    var resumeOrigin by remember { mutableStateOf<ResumeOrigin?>(null) }
    val library by repository.observeTracks()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val importDoneMessage = stringResource(R.string.playlists_import_done)
    val proprietaryPlaylistMessage = stringResource(R.string.playlist_proprietary_unsupported)
    val importFailedMessage = stringResource(R.string.playlists_import_failed)
    val exportDoneMessage = stringResource(R.string.export_done)
    val exportFailedMessage = stringResource(R.string.export_failed)
    val copySuffix = stringResource(R.string.copy_suffix)
    val updatedMessage = stringResource(R.string.playlist_updated, 0)
    val sortedPlaylists = sortPlaylistsForManager(playlists, managerSort)
    val createLabel = stringResource(R.string.playlists_create)
    var pendingExport by remember { mutableStateOf<Pair<Playlist, Boolean>?>(null) }
    val emptyPlaylistMessage = stringResource(R.string.playlists_detail_empty)
    val actionFailedMessage = stringResource(R.string.playlists_action_failed)
    val undoLabel = stringResource(R.string.playlist_undo)
    val resources = LocalResources.current

    /** Playlist list-menu actions run on the playlist's real tracks. */
    fun playlistAction(playlist: Playlist, action: (List<Track>) -> Unit) {
        scope.launch {
            val result = runCatching { repository.playlistTracksOnce(playlist.id) }
            result.onFailure { Log.e(TAG, "Load playlist tracks failed", it) }
            val tracks = result.getOrNull()
            when {
                tracks == null -> snackbar.showSnackbar(actionFailedMessage)
                tracks.isEmpty() -> snackbar.showSnackbar(emptyPlaylistMessage)
                else -> action(tracks)
            }
        }
    }

    /**
     * Play [tracks] as this playlist's queue and remember the origin, so
     * the host collector keeps the playlist's resume point current.
     * [playlistIndices] maps each queued track back to its index in the
     * full playlist order (search views queue a subset).
     */
    fun playFromPlaylist(
        playlist: Playlist,
        tracks: List<Track>,
        startIndex: Int,
        positionMs: Long = 0L,
        // Per-playlist shuffle (v7): the flag is the default; the
        // explicit "Play shuffled" item passes true regardless.
        shuffled: Boolean = playlist.shuffle,
        playlistIndices: List<Int> = tracks.indices.toList(),
    ) {
        if (tracks.isEmpty()) return
        resumeOrigin = ResumeOrigin(
            playlistId = playlist.id,
            queueTrackIds = tracks.map { it.id },
            playlistIndices = playlistIndices,
            shuffled = shuffled,
        )
        onResumeOriginChange(resumeOrigin)
        if (shuffled) {
            controller.playQueue(tracks, startIndex, positionMs, shuffle = true)
        } else {
            controller.playQueue(tracks, startIndex, positionMs)
        }
        onTrackPlayed()
    }

    /**
     * Delete with undo: snapshot first, delete, then a long snackbar
     * whose Undo restores playlist + tracks + order + group + resume
     * exactly (snapshot restore in the repository).
     */
    fun deleteWithUndo(targets: List<Playlist>) {
        if (targets.isEmpty()) return
        scope.launch {
            val snapshots = targets.mapNotNull { target ->
                runCatching { repository.snapshotPlaylist(target.id) }
                    .onFailure { Log.e(TAG, "Snapshot playlist failed", it) }
                    .getOrNull()
            }
            val ok = runCatching {
                repository.deletePlaylists(targets.map { it.id })
            }.onFailure { Log.e(TAG, "Delete playlist failed", it) }.isSuccess
            if (!ok || snapshots.isEmpty()) return@launch
            if (targets.any { it.id == resumeOrigin?.playlistId }) {
                resumeOrigin = null
                onResumeOriginChange(null)
            }
            val message = if (targets.size == 1) {
                resources.getString(
                    R.string.playlist_deleted, targets.first().name,
                )
            } else {
                resources.getString(
                    R.string.playlist_deleted_count, targets.size,
                )
            }
            val result = snackbar.showSnackbar(
                message,
                actionLabel = undoLabel,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                snapshots.forEach { snapshot ->
                    runCatching { repository.restorePlaylist(snapshot) }
                        .onFailure {
                            Log.e(TAG, "Undo playlist delete failed", it)
                        }
                }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*"),
    ) { uri: Uri? ->
        val pending = pendingExport
        pendingExport = null
        if (uri == null || pending == null) return@rememberLauncherForActivityResult
        val (playlist, asXspf) = pending
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val tracks = repository.playlistTracksOnce(playlist.id)
                    val text = if (asXspf) {
                        Xspf.write(playlist.name, tracks) { it.uri }
                    } else {
                        M3u.write(playlist.name, tracks) { it.uri }
                    }
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(text.toByteArray(Charsets.UTF_8))
                    } ?: error("unwritable")
                }.onFailure { Log.e(TAG, "Export playlist failed", it) }.isSuccess
            }
            snackbar.showSnackbar(if (ok) exportDoneMessage else exportFailedMessage)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        // .referencebpl is the reference player's proprietary binary playlist; its format is
        // not documented in the audit or source, so it is refused with
        // an honest message instead of a guessed parser (audit 20).
        if (uri.lastPathSegment?.endsWith(PROPRIETARY_PLAYLIST_EXTENSION, ignoreCase = true) == true) {
            scope.launch { snackbar.showSnackbar(proprietaryPlaylistMessage) }
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    // Cap the read: a huge/hostile file must not OOM the app.
                    val text = context.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readNBytesCompat(MAX_M3U_BYTES + 1)
                        if (bytes.size > MAX_M3U_BYTES) error("too large")
                        String(bytes, Charsets.UTF_8)
                    } ?: error("unreadable")
                    val parsed = if (Xspf.looksLike(text, uri.lastPathSegment)) {
                        Xspf.read(text)
                    } else {
                        M3u.read(text)
                    }
                    val library = repository.observeTracks().first()
                    val matched = matchEntries(parsed.entries.map { it.location to it }, library)
                    val name = parsed.name?.takeIf { it.isNotBlank() }
                        ?: uri.lastPathSegment?.substringAfterLast('/')
                            ?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
                        ?: "Playlist"
                    val playlistId = repository.createPlaylist(name)
                    repository.setPlaylistTracks(playlistId, matched.map { it.id })
                    matched.size
                }
            }
            result.onFailure { Log.e(TAG, "Import playlist failed", it) }
            val count = result.getOrNull()
            snackbar.showSnackbar(
                if (count != null) importDoneMessage.format(count) else importFailedMessage,
            )
        }
    }

    fun importFromText(text: String, fallbackName: String) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val parsed = if (Xspf.looksLike(text, null)) {
                        Xspf.read(text)
                    } else {
                        M3u.read(text)
                    }
                    val matched = matchEntries(
                        parsed.entries.map { it.location to it }, library,
                    )
                    val name = parsed.name?.takeIf { it.isNotBlank() }
                        ?: fallbackName
                    val playlistId = repository.createPlaylist(name)
                    repository.setPlaylistTracks(playlistId, matched.map { it.id })
                    matched.size
                }
            }
            val count = result.getOrNull()
            snackbar.showSnackbar(
                if (count != null) {
                    importDoneMessage.format(count)
                } else {
                    importFailedMessage
                },
            )
        }
    }

    val current = playlists.firstOrNull { it.id == openPlaylistId }
    // Detail slides in over the list (directional, RTL-mirrored)
    // and reverses on back; the list stays composed underneath so
    // its scroll position survives. Last playlist retained for exit.
    val retainedPlaylist = remember { mutableStateOf(current) }
    if (current != null) retainedPlaylist.value = current
    val playlistsReducedMotion = rememberReducedMotion()
    val playlistsRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(modifier.fillMaxSize()) {
    if (current == null) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            Box {
                FloatingActionButton(onClick = { createMenuOpen = true }) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = stringResource(R.string.playlists_create),
                    )
                }
                NavoraDropdownMenu(
                    expanded = createMenuOpen,
                    onDismissRequest = { createMenuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.playlists_create)) },
                        onClick = {
                            createMenuOpen = false
                            if (askPlaylistName) {
                                createOpen = true
                            } else {
                                var number = playlists.size + 1
                                val existing = playlists.map { it.name }.toSet()
                                while ("$createLabel $number" in existing) number++
                                val name = "$createLabel $number"
                                scope.launch {
                                    runCatching { repository.createPlaylist(name) }
                                        .onFailure {
                                            Log.e(TAG, "Create playlist failed", it)
                                        }
                                }
                            }
                        },
                        leadingIcon = { Icon(Icons.Filled.QueueMusic, contentDescription = null) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.create_smart)) },
                        onClick = { smartCreateOpen = true; createMenuOpen = false },
                        leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
                    )
                    if (onCreateFromFolder != null) {
                        DropdownMenuItem(
                            text = {
                                Text(stringResource(R.string.playlist_create_from_folder))
                            },
                            onClick = {
                                createMenuOpen = false
                                onCreateFromFolder { tracks, suggestedName ->
                                    scope.launch {
                                        runCatching {
                                            val base = suggestedName.ifBlank {
                                                createLabel
                                            }
                                            var name = base
                                            var number = 2
                                            val existing = playlists
                                                .map { it.name.lowercase() }.toSet()
                                            while (name.lowercase() in existing) {
                                                name = "$base $number"
                                                number++
                                            }
                                            val id = repository.createPlaylist(name)
                                            repository.addToPlaylist(
                                                id, tracks.map { it.id },
                                            )
                                        }.onFailure {
                                            Log.e(TAG, "Create from folder failed", it)
                                        }
                                    }
                                }
                            },
                            leadingIcon = {
                                Icon(Icons.Filled.FolderOpen, contentDescription = null)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.playlist_import)) },
                        onClick = {
                            createMenuOpen = false
                            importLauncher.launch(
                                arrayOf(
                                    "audio/x-mpegurl", "audio/mpegurl",
                                    "application/x-mpegurl", "*/*",
                                ),
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Filled.FileOpen, contentDescription = null)
                        },
                    )
                    if (fetchPlaylistText != null) {
                        DropdownMenuItem(
                            text = {
                                Text(stringResource(R.string.playlist_import_url))
                            },
                            onClick = {
                                createMenuOpen = false
                                importUrlOpen = true
                            },
                            leadingIcon = {
                                Icon(Icons.Filled.Link, contentDescription = null)
                            },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.playlists_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { queueSortOpen = true }) {
                    Icon(
                        Icons.Filled.SwapVert,
                        contentDescription = stringResource(R.string.queue_sort),
                    )
                }
                if (onOpenQueueManager != null) {
                    IconButton(onClick = onOpenQueueManager) {
                        Icon(
                            Icons.Filled.QueueMusic,
                            contentDescription = stringResource(
                                R.string.open_queue_manager,
                            ),
                        )
                    }
                }
                if (onOpenBookmarkManager != null) {
                    IconButton(onClick = onOpenBookmarkManager) {
                        Icon(
                            Icons.Filled.Bookmark,
                            contentDescription = stringResource(
                                R.string.open_bookmark_manager,
                            ),
                        )
                    }
                }
                IconButton(onClick = { sortOpen = true }) {
                    Icon(
                        Icons.AutoMirrored.Filled.Sort,
                        contentDescription = stringResource(R.string.manager_sort),
                    )
                }
                IconButton(onClick = {
                    selectionMode = !selectionMode
                    selectedIds = emptySet()
                }) {
                    Icon(
                        Icons.Filled.CheckBox,
                        contentDescription = stringResource(
                            io.github.asterlywin.navora.core.ui.R.string
                                .selection_mode,
                        ),
                    )
                }
            }
            if (selectionMode) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .border(
                            1.dp, MaterialTheme.colorScheme.outline,
                            androidx.compose.foundation.shape.RoundedCornerShape(4.dp),
                        )
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            io.github.asterlywin.navora.core.ui.R.string
                                .selection_count,
                            selectedIds.size,
                        ),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            val ids = selectedIds
                            scope.launch {
                                ids.forEach { id ->
                                    runCatching {
                                        repository.updatePlaylistContent(id)
                                    }
                                }
                            }
                        },
                        enabled = selectedIds.isNotEmpty(),
                    ) { Text(stringResource(R.string.playlist_update_content)) }
                    TextButton(
                        onClick = {
                            val ids = selectedIds
                            scope.launch {
                                val tracks = ids.flatMap { id ->
                                    runCatching {
                                        repository.playlistTracksOnce(id)
                                    }.getOrDefault(emptyList())
                                }
                                if (tracks.isNotEmpty()) {
                                    controller.addAllToQueue(tracks)
                                }
                            }
                        },
                        enabled = selectedIds.isNotEmpty(),
                    ) { Text(stringResource(R.string.playlist_add_to_queue)) }
                    TextButton(
                        onClick = { mergeOpen = true },
                        enabled = selectedIds.isNotEmpty(),
                    ) { Text(stringResource(R.string.playlist_send_to_new)) }
                    TextButton(
                        onClick = { deleteSelectedConfirm = true },
                        enabled = selectedIds.isNotEmpty(),
                    ) {
                        Text(
                            stringResource(R.string.playlists_delete),
                            color = NavoraIdentity.LiveRed,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            var refreshing by remember { mutableStateOf(false) }
            NavoraPullToRefresh(
                isRefreshing = refreshing,
                onRefresh = {
                    if (!refreshing) {
                        scope.launch {
                            refreshing = true
                            runCatching { repository.refreshSmartPlaylists() }
                                .onFailure {
                                    Log.e(TAG, "Playlist refresh failed", it)
                                }
                            refreshing = false
                        }
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
            if (playlists.isEmpty()) {
                LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        Box(
                            Modifier.fillParentMaxSize().padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.playlists_empty),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                // Group sections (the reference player folders) flatten into header + entry
                // rows; with nothing grouped this is the old flat list.
                val sections = playlistSections(sortedPlaylists)
                val listRows: List<PlaylistListRow> = if (sections.isEmpty()) {
                    sortedPlaylists.map { PlaylistListRow.Entry(it) }
                } else {
                    sections.flatMap { section ->
                        val header = PlaylistListRow.Header(
                            section.groupName, section.playlists.size,
                        )
                        if (section.groupName != null &&
                            section.groupName in collapsedGroups
                        ) {
                            listOf(header)
                        } else {
                            listOf(header) +
                                section.playlists.map { PlaylistListRow.Entry(it) }
                        }
                    }
                }
                LazyColumn(Modifier.fillMaxSize()) {
                    items(
                        listRows,
                        key = { row ->
                            when (row) {
                                is PlaylistListRow.Header ->
                                    "group:" + (row.groupName ?: "")
                                is PlaylistListRow.Entry ->
                                    "playlist:" + row.playlist.id
                            }
                        },
                    ) { row ->
                      Box(animateItemUnlessReducedMotion(playlistsReducedMotion)) {
                      when (row) {
                        is PlaylistListRow.Header -> {
                            val groupName = row.groupName
                            val collapsed = groupName != null &&
                                groupName in collapsedGroups
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = groupName != null) {
                                        if (groupName != null) {
                                            collapsedGroups =
                                                if (collapsed) {
                                                    collapsedGroups - groupName
                                                } else {
                                                    collapsedGroups + groupName
                                                }
                                        }
                                    }
                                    .background(
                                        MaterialTheme.colorScheme.surfaceVariant,
                                    )
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Filled.Folder,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    text = stringResource(
                                        R.string.playlist_group_header,
                                        groupName ?: stringResource(
                                            R.string.playlist_group_ungrouped,
                                        ),
                                        row.count,
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                if (groupName != null) {
                                    Icon(
                                        if (collapsed) {
                                            Icons.Filled.ExpandMore
                                        } else {
                                            Icons.Filled.ExpandLess
                                        },
                                        contentDescription = null,
                                    )
                                }
                            }
                        }
                        is PlaylistListRow.Entry -> {
                        val playlist = row.playlist
                        var menuOpen by remember(playlist.id) { mutableStateOf(false) }
                        ListItem(
                            headlineContent = {
                                Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            supportingContent = {
                                Text(
                                    text = listOfNotNull(
                                        if (playlist.isSmart) {
                                            stringResource(R.string.smart_badge)
                                        } else {
                                            null
                                        },
                                        pluralStringResource(
                                            R.plurals.playlists_track_count,
                                            playlist.trackCount,
                                            playlist.trackCount,
                                        ),
                                    ).joinToString(" • "),
                                )
                            },
                            leadingContent = {
                                if (selectionMode) {
                                    SelectionMarker(playlist.id in selectedIds)
                                } else {
                                    Icon(
                                        if (playlist.isSmart) {
                                            Icons.Filled.AutoAwesome
                                        } else {
                                            Icons.Filled.QueueMusic
                                        },
                                        contentDescription = null,
                                    )
                                }
                            },
                            trailingContent = {
                                if (!selectionMode) {
                                Box {
                                    IconButton(onClick = { menuOpen = true }) {
                                        Icon(
                                            Icons.Filled.MoreVert,
                                            contentDescription = stringResource(R.string.playlists_more),
                                        )
                                    }
                                    NavoraDropdownMenu(
                                        expanded = menuOpen,
                                        onDismissRequest = { menuOpen = false },
                                    ) {
                                        // Full manager menu (audit §3-7).
                                        DropdownMenuItem(
                                            text = {
                                                Text(stringResource(R.string.playlists_play_all))
                                            },
                                            onClick = {
                                                menuOpen = false
                                                if (playlist.hasResume) {
                                                    resumeChoiceId = playlist.id
                                                } else {
                                                    playlistAction(playlist) { tracks ->
                                                        playFromPlaylist(
                                                            playlist, tracks, 0,
                                                        )
                                                    }
                                                }
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Filled.PlayArrow,
                                                    contentDescription = null,
                                                )
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(
                                                        R.string.playlists_play_shuffled,
                                                    ),
                                                )
                                            },
                                            onClick = {
                                                menuOpen = false
                                                playlistAction(playlist) { tracks ->
                                                    playFromPlaylist(
                                                        playlist, tracks, 0,
                                                        shuffled = true,
                                                    )
                                                }
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Filled.Shuffle,
                                                    contentDescription = null,
                                                )
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    verticalAlignment =
                                                        Alignment.CenterVertically,
                                                ) {
                                                    SelectionMarker(
                                                        playlist.shuffle,
                                                    )
                                                    Spacer(Modifier.size(10.dp))
                                                    Text(
                                                        stringResource(
                                                            R.string
                                                                .playlist_shuffle_always,
                                                        ),
                                                    )
                                                }
                                            },
                                            onClick = {
                                                scope.launch {
                                                    runCatching {
                                                        repository
                                                            .setPlaylistShuffle(
                                                                playlist.id,
                                                                !playlist.shuffle,
                                                            )
                                                    }.onFailure {
                                                        Log.e(
                                                            TAG,
                                                            "Shuffle toggle failed",
                                                            it,
                                                        )
                                                    }
                                                }
                                                menuOpen = false
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(stringResource(R.string.playlist_details))
                                            },
                                            onClick = {
                                                detailsTargetId = playlist.id
                                                menuOpen = false
                                            },
                                            leadingIcon = {
                                                Icon(Icons.Filled.Info, contentDescription = null)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(
                                                        R.string.playlist_update_content,
                                                    ),
                                                )
                                            },
                                            onClick = {
                                                menuOpen = false
                                                scope.launch {
                                                    val count = runCatching {
                                                        repository
                                                            .updatePlaylistContent(
                                                                playlist.id,
                                                            )
                                                    }.getOrNull()
                                                    if (count != null) {
                                                        snackbar.showSnackbar(
                                                            updatedMessage.format(count),
                                                        )
                                                    }
                                                }
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Filled.Refresh,
                                                    contentDescription = null,
                                                )
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(stringResource(R.string.action_export_m3u))
                                            },
                                            onClick = {
                                                pendingExport = playlist to false
                                                exportLauncher.launch(
                                                    playlist.name + ".m3u8",
                                                )
                                                menuOpen = false
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Filled.FileDownload,
                                                    contentDescription = null,
                                                )
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(stringResource(R.string.action_export_xspf))
                                            },
                                            onClick = {
                                                pendingExport = playlist to true
                                                exportLauncher.launch(
                                                    playlist.name + ".xspf",
                                                )
                                                menuOpen = false
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Filled.FileDownload,
                                                    contentDescription = null,
                                                )
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(
                                                        R.string.playlist_send_to_new,
                                                    ),
                                                )
                                            },
                                            onClick = {
                                                duplicateTargetId = playlist.id
                                                menuOpen = false
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Filled.ContentCopy,
                                                    contentDescription = null,
                                                )
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(
                                                        R.string.playlist_add_to_queue,
                                                    ),
                                                )
                                            },
                                            onClick = {
                                                menuOpen = false
                                                playlistAction(playlist) { tracks ->
                                                    controller.addAllToQueue(tracks)
                                                }
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Filled.QueueMusic,
                                                    contentDescription = null,
                                                )
                                            },
                                        )
                                        if (playlist.isSmart) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(
                                                            R.string.smart_edit_title,
                                                        ),
                                                    )
                                                },
                                                onClick = {
                                                    smartEditTargetId = playlist.id
                                                    menuOpen = false
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Filled.AutoAwesome,
                                                        contentDescription = null,
                                                    )
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = {
                                                    Row(
                                                        verticalAlignment =
                                                            Alignment.CenterVertically,
                                                    ) {
                                                        SelectionMarker(
                                                            playlist.autoUpdate,
                                                        )
                                                        Spacer(Modifier.size(10.dp))
                                                        Text(
                                                            stringResource(
                                                                R.string.smart_auto_update,
                                                            ),
                                                        )
                                                    }
                                                },
                                                onClick = {
                                                    scope.launch {
                                                        runCatching {
                                                            repository
                                                                .setPlaylistAutoUpdate(
                                                                    playlist.id,
                                                                    !playlist.autoUpdate,
                                                                )
                                                        }.onFailure {
                                                            Log.e(
                                                                TAG,
                                                                "Auto-update toggle failed",
                                                                it,
                                                            )
                                                        }
                                                    }
                                                    menuOpen = false
                                                },
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(
                                                        R.string.playlist_group_move,
                                                    ),
                                                )
                                            },
                                            onClick = {
                                                groupTargetId = playlist.id
                                                menuOpen = false
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Filled.Folder,
                                                    contentDescription = null,
                                                )
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(stringResource(R.string.playlists_rename))
                                            },
                                            onClick = {
                                                renameTargetId = playlist.id
                                                menuOpen = false
                                            },
                                            leadingIcon = {
                                                Icon(Icons.Filled.Edit, contentDescription = null)
                                            },
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(R.string.playlists_delete),
                                                    color = NavoraIdentity.LiveRed,
                                                )
                                            },
                                            onClick = {
                                                deleteTargetId = playlist.id
                                                menuOpen = false
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Filled.Delete,
                                                    contentDescription = null,
                                                    tint = NavoraIdentity.LiveRed,
                                                )
                                            },
                                        )
                                    }
                                }
                                }
                            },
                            modifier = Modifier.clickable {
                                if (selectionMode) {
                                    selectedIds = if (playlist.id in selectedIds) {
                                        selectedIds - playlist.id
                                    } else {
                                        selectedIds + playlist.id
                                    }
                                } else {
                                    openPlaylistId = playlist.id
                                }
                            },
                        )
                        }
                      }
                      }
                    }
                }
            }
            }
        }
    }

    if (createOpen) {
        NavoraInputDialog(
            title = stringResource(R.string.playlists_create),
            label = stringResource(R.string.playlists_name_label),
            initial = "",
            confirmText = stringResource(R.string.playlists_save),
            existingNames = playlists.map { it.name },
            onDismiss = { createOpen = false },
            onConfirm = { name ->
                scope.launch {
                    runCatching { repository.createPlaylist(name) }
                        .onFailure { Log.e(TAG, "Create playlist failed", it) }
                }
                createOpen = false
            },
        )
    }
    if (smartCreateOpen) {
        SmartPlaylistEditor(
            initialName = "",
            initialRules = SmartPlaylistRules(),
            initialAutoUpdate = smartAutoUpdateDefault,
            library = library,
            existingNames = playlists.map { it.name },
            onDismiss = { smartCreateOpen = false },
            onConfirm = { name, rules, autoUpdate ->
                scope.launch {
                    runCatching {
                        repository.createPlaylist(
                            name,
                            PlaylistKind.SMART,
                            rules,
                            autoUpdate,
                        )
                    }.onFailure { Log.e(TAG, "Create smart playlist failed", it) }
                }
                smartCreateOpen = false
            },
        )
    }
    playlists.firstOrNull { it.id == smartEditTargetId }?.let { target ->
        SmartPlaylistEditor(
            initialName = target.name,
            initialRules = target.rules ?: SmartPlaylistRules(),
            initialAutoUpdate = target.autoUpdate,
            library = library,
            existingNames = playlists.map { it.name },
            onDismiss = { smartEditTargetId = null },
            onConfirm = { name, rules, autoUpdate ->
                scope.launch {
                    runCatching {
                        repository.updateSmartPlaylist(target.id, name, rules, autoUpdate)
                    }.onFailure { Log.e(TAG, "Edit smart playlist failed", it) }
                }
                smartEditTargetId = null
            },
        )
    }
    playlists.firstOrNull { it.id == renameTargetId }?.let { target ->
        NavoraInputDialog(
            title = stringResource(R.string.playlists_rename),
            label = stringResource(R.string.playlists_name_label),
            initial = target.name,
            confirmText = stringResource(R.string.playlists_save),
            existingNames = playlists.map { it.name },
            excludeName = target.name,
            onDismiss = { renameTargetId = null },
            onConfirm = { name ->
                scope.launch {
                    runCatching { repository.renamePlaylist(target.id, name) }
                        .onFailure { Log.e(TAG, "Rename playlist failed", it) }
                }
                renameTargetId = null
            },
        )
    }
    playlists.firstOrNull { it.id == duplicateTargetId }?.let { target ->
        NavoraInputDialog(
            title = stringResource(R.string.playlist_send_to_new),
            label = stringResource(R.string.playlist_new_name_label),
            initial = copySuffix.format(target.name),
            confirmText = stringResource(R.string.playlists_save),
            existingNames = playlists.map { it.name },
            onDismiss = { duplicateTargetId = null },
            onConfirm = { name ->
                duplicateTargetId = null
                scope.launch {
                    runCatching { repository.duplicatePlaylist(target.id, name) }
                        .onFailure { Log.e(TAG, "Duplicate failed", it) }
                }
            },
        )
    }
    if (mergeOpen) {
        NavoraInputDialog(
            title = stringResource(R.string.playlist_send_to_new),
            label = stringResource(R.string.playlist_new_name_label),
            initial = "",
            confirmText = stringResource(R.string.playlists_save),
            existingNames = playlists.map { it.name },
            onDismiss = { mergeOpen = false },
            onConfirm = { name ->
                mergeOpen = false
                val ids = selectedIds
                selectedIds = emptySet()
                selectionMode = false
                scope.launch {
                    runCatching {
                        val tracks = ids.flatMap { id ->
                            repository.playlistTracksOnce(id)
                        }
                        val newId = repository.createPlaylist(name)
                        repository.addToPlaylist(newId, tracks.map { it.id })
                    }.onFailure { Log.e(TAG, "Merge playlists failed", it) }
                }
            },
        )
    }
    playlists.firstOrNull { it.id == deleteTargetId }?.let { target ->
        NavoraConfirmDialog(
            title = stringResource(R.string.playlists_delete),
            body = stringResource(R.string.playlists_delete_confirm, target.name),
            confirmText = stringResource(R.string.playlists_delete),
            onConfirm = {
                deleteWithUndo(listOf(target))
                deleteTargetId = null
            },
            onDismiss = { deleteTargetId = null },
        )
    }
    if (deleteSelectedConfirm) {
        NavoraConfirmDialog(
            title = stringResource(R.string.playlist_delete_selected_title),
            body = stringResource(
                R.string.playlist_delete_selected_body, selectedIds.size,
            ),
            confirmText = stringResource(R.string.playlists_delete),
            onConfirm = {
                val targets = playlists.filter { it.id in selectedIds }
                deleteSelectedConfirm = false
                selectedIds = emptySet()
                selectionMode = false
                deleteWithUndo(targets)
            },
            onDismiss = { deleteSelectedConfirm = false },
        )
    }
    if (sortOpen) {
        NavoraChoiceDialog(
            title = stringResource(R.string.manager_sort),
            options = listOf(
                PlaylistManagerSort.NAME to
                    stringResource(R.string.manager_sort_name),
                PlaylistManagerSort.CREATED to
                    stringResource(R.string.manager_sort_created),
                PlaylistManagerSort.MODIFIED to
                    stringResource(R.string.manager_sort_modified),
            ),
            selected = managerSort,
            onPick = {
                onManagerSortChange(it)
                sortOpen = false
            },
            onDismiss = { sortOpen = false },
        )
    }
    if (queueSortOpen) {
        val queueSortedMessage = stringResource(R.string.queue_sorted)
        val queueEmptyMessage = stringResource(R.string.queue_sort_empty)
        val queueState by controller.state.collectAsStateWithLifecycle()
        QueueSortDialog(
            queueSize = queueState.queue.size,
            onDismiss = { queueSortOpen = false },
            onApply = { sort, ascending, shuffle ->
                queueSortOpen = false
                val queue = controller.state.value.queue
                if (queue.size < 2) {
                    scope.launch { snackbar.showSnackbar(queueEmptyMessage) }
                } else {
                    // The controller exposes only remove-and-insert moves;
                    // TrackSorting.reorderMoves turns the sorted order
                    // into that move sequence (occurrence-aware).
                    val target = if (shuffle) {
                        TrackSorting.sortByTemplate(queue, SortTemplate.SHUFFLE)
                    } else {
                        TrackSorting.sort(queue, sort, ascending)
                    }
                    TrackSorting.reorderMoves(queue, target).forEach { (from, to) ->
                        controller.moveInQueue(from, to)
                    }
                    scope.launch { snackbar.showSnackbar(queueSortedMessage) }
                }
            },
        )
    }
    playlists.firstOrNull { it.id == detailsTargetId }?.let { target ->
        PlaylistDetailsDialog(
            playlist = target,
            repository = repository,
            onDismiss = { detailsTargetId = null },
        )
    }
    playlists.firstOrNull { it.id == groupTargetId }?.let { target ->
        PlaylistGroupDialog(
            playlist = target,
            existingGroups = playlistGroupNames(playlists),
            onPick = { group ->
                groupTargetId = null
                scope.launch {
                    runCatching { repository.setPlaylistGroup(target.id, group) }
                        .onFailure { Log.e(TAG, "Set playlist group failed", it) }
                }
            },
            onDismiss = { groupTargetId = null },
        )
    }
    playlists.firstOrNull { it.id == resumeChoiceId }?.let { target ->
        PlaylistResumeDialog(
            playlist = target,
            resumeTrackTitle = library
                .firstOrNull { it.id == target.resumeTrackId }?.title,
            onResume = {
                resumeChoiceId = null
                playlistAction(target) { tracks ->
                    val point = resolvePlaylistResume(target, tracks)
                    if (point == null) {
                        playFromPlaylist(target, tracks, 0)
                    } else {
                        playFromPlaylist(
                            target, tracks, point.index, point.positionMs,
                        )
                    }
                }
            },
            onRestart = {
                resumeChoiceId = null
                scope.launch {
                    runCatching { repository.clearPlaylistResume(target.id) }
                        .onFailure { Log.e(TAG, "Clear resume failed", it) }
                }
                playlistAction(target) { tracks ->
                    playFromPlaylist(target, tracks, 0)
                }
            },
            onDismiss = { resumeChoiceId = null },
        )
    }
    if (importUrlOpen && fetchPlaylistText != null) {
        var url by remember { mutableStateOf("") }
        var touched by remember { mutableStateOf(false) }
        val valid = isHttpUrl(url)
        NavoraDialog(
            onDismiss = { importUrlOpen = false },
            title = stringResource(R.string.playlist_import_url),
            confirmText = stringResource(R.string.playlist_import),
            confirmEnabled = valid,
            onConfirm = {
                if (!valid) return@NavoraDialog
                importUrlOpen = false
                val target = url.trim()
                scope.launch {
                    val text = runCatching { fetchPlaylistText(target) }
                        .getOrNull()
                    if (text == null) {
                        snackbar.showSnackbar(importFailedMessage)
                    } else {
                        importFromText(
                            text,
                            target.substringAfterLast('/')
                                .substringBeforeLast('.')
                                .ifBlank { "Playlist" },
                        )
                    }
                }
            },
        ) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it; touched = true },
                label = { Text(stringResource(R.string.playlist_import_url_label)) },
                singleLine = true,
                isError = touched && !valid,
                modifier = Modifier.fillMaxWidth(),
            )
            if (touched && !valid) {
                Text(
                    text = stringResource(R.string.playlist_url_invalid),
                    fontSize = 12.sp,
                    color = NavoraIdentity.LiveRed,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
    }
    AnimatedVisibility(
        visible = current != null,
        modifier = Modifier.fillMaxSize(),
        enter = if (playlistsReducedMotion) fadeIn(tween(0)) else
            slideInHorizontally(tween(220)) {
                if (playlistsRtl) -it / 3 else it / 3
            } + fadeIn(tween(200)),
        exit = if (playlistsReducedMotion) fadeOut(tween(0)) else
            slideOutHorizontally(tween(220)) {
                if (playlistsRtl) -it / 3 else it / 3
            } + fadeOut(tween(170)),
    ) {
        retainedPlaylist.value?.let { shownPlaylist ->
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        PlaylistDetail(
            playlist = shownPlaylist,
            repository = repository,
            controller = controller,
            currentTrackId = currentTrackId,
            onBack = { openPlaylistId = null },
            trackActions = trackActions,
            showNumbers = showNumbers,
            onTrackPlayed = onTrackPlayed,
            sortTemplate = playlistSortTemplate,
            sortReverse = playlistSortReverse,
            onSortChange = onPlaylistSortChange,
            onPlayOrigin = { resumeOrigin = it },
            goToCallbacks = goToCallbacks,
            modifier = Modifier.fillMaxSize(),
        )
        }
        }
    }
    }
}
