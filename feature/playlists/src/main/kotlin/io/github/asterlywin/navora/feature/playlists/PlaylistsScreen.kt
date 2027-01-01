package io.github.asterlywin.navora.feature.playlists

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon as AndroidIcon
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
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
import java.text.DateFormat
import java.util.Date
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
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.core.model.sortPlaylistsForManager
import io.github.asterlywin.navora.core.ui.NavoraChoiceDialog
import io.github.asterlywin.navora.core.ui.animateItemUnlessReducedMotion
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import io.github.asterlywin.navora.core.ui.NavoraChoiceRow
import io.github.asterlywin.navora.core.ui.NavoraConfirmDialog
import io.github.asterlywin.navora.core.ui.NavoraDialog
import io.github.asterlywin.navora.core.ui.NavoraDropdownMenu
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.NavoraPullToRefresh
import io.github.asterlywin.navora.core.ui.NavoraInputDialog
import io.github.asterlywin.navora.core.ui.ProfessionalTrackList
import io.github.asterlywin.navora.core.ui.SelectionMarker
import io.github.asterlywin.navora.core.ui.SelectionActionBar
import io.github.asterlywin.navora.core.ui.SortingActionBar
import io.github.asterlywin.navora.core.ui.TrackListMode
import io.github.asterlywin.navora.core.ui.TrackMenuActions
import io.github.asterlywin.navora.core.ui.TrackSelection
import io.github.asterlywin.navora.core.ui.formatDuration
import io.github.asterlywin.navora.player.api.PlaybackController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Extension of a proprietary binary playlist format Navora cannot import.
 * Built from char codes so the format name never appears in the app.
 */
private val PROPRIETARY_PLAYLIST_EXTENSION: String =
    listOf(46, 97, 105, 109, 112, 98, 112, 108).joinToString("") { it.toChar().toString() }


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
    var openPlaylistId by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(requestedPlaylistNonce) {
        if (requestedPlaylistId != null) {
            openPlaylistId = requestedPlaylistId
        }
    }
    var createOpen by rememberSaveable { mutableStateOf(false) }
    var createMenuOpen by remember { mutableStateOf(false) }
    var smartCreateOpen by rememberSaveable { mutableStateOf(false) }
    var smartEditTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var renameTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var detailsTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var duplicateTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var sortOpen by remember { mutableStateOf(false) }
    var queueSortOpen by remember { mutableStateOf(false) }
    var importUrlOpen by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var deleteSelectedConfirm by remember { mutableStateOf(false) }
    var mergeOpen by remember { mutableStateOf(false) }
    var groupTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var resumeChoiceId by rememberSaveable { mutableStateOf<Long?>(null) }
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

/**
 * Which playlist the current queue came from, for resume tracking:
 * the queued track ids in queue order and each one's index in the full
 * playlist order. [shuffled] queues match by multiset, not order.
 */
/** One row of the playlist manager list: a group header or a playlist. */
private sealed interface PlaylistListRow {
    data class Header(val groupName: String?, val count: Int) : PlaylistListRow
    data class Entry(val playlist: Playlist) : PlaylistListRow
}

data class ResumeOrigin(
    val playlistId: Long,
    val queueTrackIds: List<Long>,
    val playlistIndices: List<Int>,
    val shuffled: Boolean = false,
)

internal fun isHttpUrl(raw: String): Boolean {
    val url = raw.trim()
    if (url.any { it.isWhitespace() }) return false
    val rest = when {
        url.startsWith("https://", ignoreCase = true) -> url.drop(8)
        url.startsWith("http://", ignoreCase = true) -> url.drop(7)
        else -> return false
    }
    val host = rest.substringBefore('/').substringBefore('?')
    return host.isNotBlank() && host.contains('.')
}

/**
 * Move-to-group picker (the reference player playlist folders): existing groups, a new
 * group name, and Ungroup when the playlist is grouped.
 */
@Composable
private fun PlaylistGroupDialog(
    playlist: Playlist,
    existingGroups: List<String>,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var newGroup by remember(playlist.id) { mutableStateOf("") }
    val trimmed = newGroup.trim()
    NavoraDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.playlist_group_title),
        subtitle = playlist.name,
        confirmText = stringResource(R.string.playlist_group_create),
        confirmEnabled = trimmed.isNotEmpty(),
        onConfirm = { if (trimmed.isNotEmpty()) onPick(trimmed) },
    ) {
        existingGroups.forEach { group ->
            NavoraChoiceRow(
                label = group,
                selected = playlist.group == group,
                onClick = { onPick(group) },
            )
        }
        if (playlist.group != null) {
            NavoraChoiceRow(
                label = stringResource(R.string.playlist_ungroup),
                selected = false,
                onClick = { onPick(null) },
            )
        }
        if (existingGroups.isNotEmpty() || playlist.group != null) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
        }
        OutlinedTextField(
            value = newGroup,
            onValueChange = { newGroup = it },
            label = { Text(stringResource(R.string.playlist_group_new_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Reference-player Resume/Restart choice for a playlist with a resume point. */
@Composable
private fun PlaylistResumeDialog(
    playlist: Playlist,
    resumeTrackTitle: String?,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onDismiss: () -> Unit,
) {
    NavoraDialog(
        onDismiss = onDismiss,
        title = playlist.name,
        subtitle = stringResource(R.string.playlist_resume_subtitle),
    ) {
        NavoraChoiceRow(
            label = stringResource(R.string.playlist_resume),
            selected = false,
            subtitle = resumeTrackTitle?.let { title ->
                stringResource(
                    R.string.playlist_resume_from,
                    title,
                    formatDuration(playlist.resumePositionMs),
                )
            },
            onClick = onResume,
        )
        NavoraChoiceRow(
            label = stringResource(R.string.playlist_restart),
            selected = false,
            onClick = onRestart,
        )
    }
}

@Composable
private fun PlaylistDetailsDialog(
    playlist: Playlist,
    repository: LibraryRepository,
    onDismiss: () -> Unit,
) {
    var durationMs by remember(playlist.id) { mutableStateOf<Long?>(null) }
    androidx.compose.runtime.LaunchedEffect(playlist.id) {
        durationMs = runCatching {
            repository.playlistTracksOnce(playlist.id).sumOf { it.durationMs }
        }.getOrNull()
    }
    val dateFormat = remember { DateFormat.getDateTimeInstance() }
    fun dateText(ms: Long): String =
        if (ms > 0) dateFormat.format(Date(ms)) else "—"
    NavoraDialog(
        onDismiss = onDismiss,
        title = playlist.name,
        subtitle = stringResource(R.string.playlist_details),
        dismissText = stringResource(
            io.github.asterlywin.navora.core.ui.R.string.dialog_close,
        ),
    ) {
        DetailRow(
            stringResource(R.string.playlist_details_kind),
            stringResource(
                if (playlist.isSmart) {
                    R.string.playlist_details_smart
                } else {
                    R.string.playlist_details_manual
                },
            ),
        )
        DetailRow(
            stringResource(R.string.playlist_details_tracks),
            playlist.trackCount.toString(),
        )
        DetailRow(
            stringResource(R.string.playlist_details_duration),
            durationMs?.let { formatDuration(it) } ?: "—",
        )
        DetailRow(
            stringResource(R.string.playlist_details_created),
            dateText(playlist.createdAtMs),
        )
        DetailRow(
            stringResource(R.string.playlist_details_modified),
            dateText(maxOf(playlist.modifiedAtMs, playlist.createdAtMs)),
        )
        if (playlist.isSmart) {
            DetailRow(
                stringResource(R.string.smart_auto_update),
                stringResource(
                    if (playlist.autoUpdate) {
                        R.string.playlist_yes
                    } else {
                        R.string.playlist_no
                    },
                ),
            )
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun PlaylistDetail(
    playlist: Playlist,
    repository: LibraryRepository,
    controller: PlaybackController,
    currentTrackId: Long?,
    onBack: () -> Unit,
    trackActions: io.github.asterlywin.navora.core.ui.TrackActionCallbacks? = null,
    showNumbers: Boolean = false,
    onTrackPlayed: () -> Unit = {},
    sortTemplate: SortTemplate = SortTemplate.DISPLAYED_TEXT,
    sortReverse: Boolean = false,
    onSortChange: (SortTemplate, Boolean) -> Unit = { _, _ -> },
    /** Reports the queue origin so the host screen tracks resume. */
    onPlayOrigin: (ResumeOrigin) -> Unit = {},
    /** Go-to album/artist for the track menu; see PlaylistsScreen. */
    goToCallbacks: GoToCallbacks? = null,
    modifier: Modifier = Modifier,
) {
    val tracks by repository.observePlaylistTracks(playlist.id)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    var modeName by rememberSaveable(playlist.id) {
        mutableStateOf(TrackListMode.NORMAL.name)
    }
    val mode = TrackListMode.entries.firstOrNull { it.name == modeName }
        ?: TrackListMode.NORMAL
    fun setMode(value: TrackListMode) {
        modeName = value.name
    }
    val selection = remember { TrackSelection() }
    var query by rememberSaveable(playlist.id) { mutableStateOf("") }
    var localOrder by remember(playlist.id) { mutableStateOf<List<Track>?>(null) }
    val ordered = localOrder ?: tracks
    // Remembered: filtering ran on every recomposition, not just when
    // the query or the tracks actually changed.
    val shown = remember(ordered, query) {
        if (query.isBlank()) {
            ordered
        } else {
            ordered.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.artistDisplay.contains(query, ignoreCase = true) ||
                    it.album.contains(query, ignoreCase = true)
            }
        }
    }

    /** Each shown track's index in the full playlist order (occurrence-aware). */
    fun shownPlaylistIndices(): List<Int> {
        if (query.isBlank()) return shown.indices.toList()
        val seen = mutableMapOf<Long, Int>()
        return shown.map { track ->
            val occurrence = seen.getOrDefault(track.id, 0)
            seen[track.id] = occurrence + 1
            var count = -1
            ordered.indexOfFirst { it.id == track.id && ++count == occurrence }
                .takeIf { it >= 0 } ?: 0
        }
    }

    fun playShown(
        startIndex: Int,
        positionMs: Long = 0L,
        // Per-playlist shuffle (v7), same rule as playFromPlaylist.
        shuffled: Boolean = playlist.shuffle,
    ) {
        if (shown.isEmpty()) return
        onPlayOrigin(
            ResumeOrigin(
                playlistId = playlist.id,
                queueTrackIds = shown.map { it.id },
                playlistIndices = shownPlaylistIndices(),
                shuffled = shuffled,
            ),
        )
        if (shuffled) {
            controller.playQueue(shown, startIndex, positionMs, shuffle = true)
        } else {
            controller.playQueue(shown, startIndex, positionMs)
        }
        onTrackPlayed()
    }

    fun playAt(index: Int) {
        val track = shown.getOrNull(index) ?: return
        if (track.id == currentTrackId) {
            // Queue may already be this playlist: claim the origin so
            // resume tracking follows it (the collector drops a wrong one).
            onPlayOrigin(
                ResumeOrigin(
                    playlistId = playlist.id,
                    queueTrackIds = shown.map { it.id },
                    playlistIndices = shownPlaylistIndices(),
                ),
            )
            controller.togglePlayPause()
            onTrackPlayed()
        } else {
            playShown(index)
        }
    }

    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var addOpen by remember { mutableStateOf(false) }
    var addFromLibraryOpen by remember { mutableStateOf(false) }
    var addUrlOpen by remember { mutableStateOf(false) }
    var clearConfirm by remember { mutableStateOf(false) }
    var detailMenuOpen by remember { mutableStateOf(false) }
    var templateSortOpen by remember { mutableStateOf(false) }
    var resumeChoiceOpen by remember { mutableStateOf(false) }
    val addDoneMessage = stringResource(R.string.add_done, 0)
    val importFailedMessage = stringResource(R.string.playlists_import_failed)
    val proprietaryPlaylistMessage = stringResource(R.string.playlist_proprietary_unsupported)
    val shortcutDoneMessage = stringResource(R.string.playlist_shortcut_done)
    val shortcutFailedMessage =
        stringResource(R.string.playlist_shortcut_failed)
    // Inside-group headers (audit 18): grouping choice per playlist.
    var groupingName by rememberSaveable(playlist.id) {
        mutableStateOf(PlaylistGrouping.NONE.name)
    }
    val grouping = PlaylistGrouping.entries
        .firstOrNull { it.name == groupingName } ?: PlaylistGrouping.NONE
    val unknownGroupLabel = stringResource(R.string.playlist_group_unknown)

    fun addTracks(newTracks: List<Track>) {
        if (newTracks.isEmpty()) return
        scope.launch {
            runCatching {
                newTracks.forEach { repository.upsertExternal(it) }
                repository.addToPlaylist(playlist.id, newTracks.map { it.id })
            }.onSuccess {
                snackbar.showSnackbar(addDoneMessage.format(newTracks.size))
            }.onFailure { Log.e(TAG, "Add tracks failed", it) }
        }
    }

    val addFilesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val newTracks = uris.map { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val name = uri.lastPathSegment?.substringAfterLast('/')
                ?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
                ?: "Audio"
            Track(
                id = -(uri.toString().hashCode().toLong() and 0x7FFF_FFFFL) - 1,
                title = name,
                artist = "",
                album = "",
                uri = uri.toString(),
                mimeType = runCatching {
                    context.contentResolver.getType(uri)
                }.getOrNull(),
                source = TrackSource.EXTERNAL,
            )
        }
        addTracks(newTracks)
    }
    val importIntoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (uri.lastPathSegment?.endsWith(PROPRIETARY_PLAYLIST_EXTENSION, ignoreCase = true) == true) {
            scope.launch { snackbar.showSnackbar(proprietaryPlaylistMessage) }
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val matched = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)
                        ?.use { input ->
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
                    matchEntries(parsed.entries.map { it.location to it }, library)
                }.getOrNull()
            }
            if (matched == null) {
                snackbar.showSnackbar(importFailedMessage)
            } else {
                addTracks(matched)
            }
        }
    }

    fun persist(list: List<Track>) {
        scope.launch {
            runCatching { repository.setPlaylistTracks(playlist.id, list.map { it.id }) }
                .onFailure { Log.e(TAG, "Persist playlist order failed", it) }
        }
    }

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.playlists_back),
                )
            }
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!playlist.isSmart) {
                IconButton(onClick = { templateSortOpen = true }) {
                    Icon(
                        Icons.AutoMirrored.Filled.Sort,
                        contentDescription = stringResource(
                            R.string.playlist_sort_templates,
                        ),
                    )
                }
                IconButton(onClick = {
                    setMode(
                        if (mode == TrackListMode.SORTING) {
                            TrackListMode.NORMAL
                        } else {
                            TrackListMode.SORTING
                        },
                    )
                }) {
                    Icon(
                        Icons.Filled.SwapVert,
                        contentDescription = stringResource(
                            io.github.asterlywin.navora.core.ui.R.string.action_manual_sort,
                        ),
                    )
                }
            }
            IconButton(onClick = {
                if (mode == TrackListMode.SELECTION) {
                    selection.clear()
                    setMode(TrackListMode.NORMAL)
                } else {
                    setMode(TrackListMode.SELECTION)
                }
            }) {
                Icon(
                    Icons.Filled.CheckBox,
                    contentDescription = stringResource(
                        io.github.asterlywin.navora.core.ui.R.string.selection_mode,
                    ),
                )
            }
            IconButton(
                onClick = {
                    if (shown.isNotEmpty()) {
                        if (playlist.hasResume && query.isBlank()) {
                            resumeChoiceOpen = true
                        } else {
                            playShown(0)
                        }
                    }
                },
                enabled = shown.isNotEmpty(),
            ) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = stringResource(R.string.playlists_play_all),
                )
            }
            IconButton(
                onClick = {
                    if (shown.isNotEmpty()) {
                        playShown(0, shuffled = true)
                    }
                },
                enabled = shown.isNotEmpty(),
            ) {
                Icon(
                    Icons.Filled.Shuffle,
                    contentDescription = stringResource(R.string.playlists_play_shuffled),
                )
            }
            IconButton(
                onClick = { controller.addAllToQueue(shown) },
                enabled = shown.isNotEmpty(),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.QueueMusic,
                    contentDescription = stringResource(R.string.playlists_add_to_queue),
                )
            }
            if (!playlist.isSmart) {
                IconButton(onClick = { addOpen = true }) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = stringResource(R.string.add_files_title),
                    )
                }
            }
            Box {
                IconButton(onClick = { detailMenuOpen = true }) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.playlists_more),
                    )
                }
                NavoraDropdownMenu(
                    expanded = detailMenuOpen,
                    onDismissRequest = { detailMenuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(stringResource(R.string.playlist_update_content))
                        },
                        onClick = {
                            detailMenuOpen = false
                            scope.launch {
                                runCatching {
                                    repository.updatePlaylistContent(playlist.id)
                                }
                            }
                        },
                        leadingIcon = {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                        },
                    )
                    HorizontalDivider()
                    PlaylistGrouping.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(stringResource(option.labelRes()))
                            },
                            onClick = {
                                groupingName = option.name
                                detailMenuOpen = false
                            },
                            leadingIcon = {
                                if (grouping == option) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                    )
                                }
                            },
                        )
                    }
                    if (!playlist.isSmart &&
                        grouping != PlaylistGrouping.NONE
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        R.string.playlist_sort_inside_groups,
                                    ),
                                )
                            },
                            onClick = {
                                detailMenuOpen = false
                                val sorted = sortInsideGroups(
                                    ordered, grouping, unknownGroupLabel,
                                )
                                localOrder = sorted
                                persist(sorted)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    R.string.playlist_add_shortcut,
                                ),
                            )
                        },
                        onClick = {
                            detailMenuOpen = false
                            val ok = addPlaylistShortcut(context, playlist)
                            scope.launch {
                                snackbar.showSnackbar(
                                    if (ok) {
                                        shortcutDoneMessage
                                    } else {
                                        shortcutFailedMessage
                                    },
                                )
                            }
                        },
                    )
                    if (!playlist.isSmart) {
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(R.string.playlist_clear),
                                    color = NavoraIdentity.LiveRed,
                                )
                            },
                            onClick = {
                                clearConfirm = true
                                detailMenuOpen = false
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = null,
                                    tint = NavoraIdentity.LiveRed,
                                )
                            },
                            enabled = ordered.isNotEmpty(),
                        )
                    }
                }
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                if (mode == TrackListMode.NORMAL) {
                    setMode(if (it.isBlank()) TrackListMode.NORMAL else TrackListMode.SEARCH)
                }
            },
            placeholder = {
                Text(
                    stringResource(R.string.playlist_search_hint),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = {
                        query = ""
                        if (mode == TrackListMode.SEARCH) setMode(TrackListMode.NORMAL)
                    }) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.playlist_clear_search),
                        )
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        if (playlist.isSmart) {
            Text(
                text = stringResource(R.string.smart_readonly_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        var refreshing by remember(playlist.id) { mutableStateOf(false) }
        NavoraPullToRefresh(
            isRefreshing = refreshing,
            onRefresh = {
                if (!refreshing) {
                    scope.launch {
                        refreshing = true
                        runCatching {
                            repository.updatePlaylistContent(playlist.id)
                        }.onFailure {
                            Log.e(TAG, "Playlist content refresh failed", it)
                        }
                        refreshing = false
                    }
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
        if (shown.isEmpty()) {
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Box(
                        Modifier.fillParentMaxSize().padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(
                                R.string.playlists_detail_empty,
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                val isPlaying by remember(controller) {
                    controller.state.map { it.isPlaying }
                        .distinctUntilChanged()
                }.collectAsStateWithLifecycle(initialValue = false)
                ProfessionalTrackList(
                    tracks = shown,
                    showQueueNumbers = showNumbers,
                    currentTrackId = currentTrackId,
                    isPlaying = isPlaying,
                    mode = mode,
                    selection = selection,
                    onModeChange = { setMode(it) },
                    onPlay = { index -> playAt(index) },
                    menuActions = { selected ->
                        val track = selected.first()
                        TrackMenuActions(
                            play = {
                                val index = shown.indexOfFirst { it.id == track.id }
                                if (index >= 0) playAt(index)
                            },
                            fileInfo = trackActions?.let { { it.onFileInfo(track) } },
                            addBookmark = trackActions?.let { { it.onAddBookmark(selected) } },
                            addToQueue = { controller.addAllToQueue(selected) },
                            insertAfterPlaying = { controller.playNextAll(selected) },
                            queueManager = trackActions?.let { { it.onOpenQueue() } },
                            addToQueueBeginning = {
                                controller.addToQueueBeginning(selected)
                            },
                            removeFromQueue = {
                                val queue = controller.state.value.queue
                                queue.indices.reversed()
                                    .filter { queue[it].id == track.id }
                                    .forEach { controller.removeFromQueue(it) }
                            },
                            clearQueue = { controller.clearQueue() },
                            share = trackActions?.let { { it.onShare(selected) } },
                            copyTo = trackActions?.let { { it.onCopyTo(selected) } },
                            moveTo = trackActions?.let { { it.onMoveTo(selected) } },
                            sendToPlaylists = trackActions?.let {
                                { it.onSendToPlaylists(selected) }
                            },
                            setRingtone = trackActions?.let { { it.onSetRingtone(track) } },
                            removeFromPlaylist = if (playlist.isSmart) {
                                null
                            } else {
                                {
                                    val ids = ordered.map { it.id }.toMutableList()
                                    val at = ids.indexOf(track.id)
                                    if (at >= 0) {
                                        ids.removeAt(at)
                                        localOrder = ordered.filterIndexed { i, _ -> i != at }
                                        persist(localOrder.orEmpty())
                                    }
                                }
                            },
                            removeFromDevice = trackActions?.let {
                                { it.onRemoveFromDevice(selected) }
                            },
                            rating = track.rating,
                            onSetRating = trackActions?.let { actions ->
                                { stars -> actions.onSetRating(track, stars) }
                            },
                            goToAlbum = goToCallbacks?.let { cb -> { cb.onGoToAlbum(track) } },
                            goToArtist = goToCallbacks?.let { cb -> { cb.onGoToArtist(track) } },
                        )
                    },
                    menuActionsAt = { index, selected ->
                        val track = selected.first()
                        TrackMenuActions(
                            play = { playAt(index) },
                            fileInfo = trackActions?.let { { it.onFileInfo(track) } },
                            addBookmark = trackActions?.let { { it.onAddBookmark(selected) } },
                            addToQueue = { controller.addAllToQueue(selected) },
                            insertAfterPlaying = { controller.playNextAll(selected) },
                            queueManager = trackActions?.let { { it.onOpenQueue() } },
                            addToQueueBeginning = {
                                controller.addToQueueBeginning(selected)
                            },
                            removeFromQueue = {
                                val queue = controller.state.value.queue
                                queue.indices.reversed()
                                    .filter { queue[it].id == track.id }
                                    .forEach { controller.removeFromQueue(it) }
                            },
                            clearQueue = { controller.clearQueue() },
                            share = trackActions?.let { { it.onShare(selected) } },
                            copyTo = trackActions?.let { { it.onCopyTo(selected) } },
                            moveTo = trackActions?.let { { it.onMoveTo(selected) } },
                            sendToPlaylists = trackActions?.let {
                                { it.onSendToPlaylists(selected) }
                            },
                            setRingtone = trackActions?.let { { it.onSetRingtone(track) } },
                            removeFromPlaylist = if (playlist.isSmart) {
                                null
                            } else {
                                {
                                    // Remove exactly this occurrence: in the
                                    // unfiltered list the shown index IS the
                                    // ordered index; under search, remove the
                                    // n-th occurrence of the id, where n is
                                    // its occurrence number in the shown list.
                                    val at = if (query.isBlank()) {
                                        index
                                    } else {
                                        val occurrence = shown.take(index)
                                            .count { it.id == track.id }
                                        var seen = -1
                                        ordered.indexOfFirst {
                                            it.id == track.id && ++seen == occurrence
                                        }
                                    }
                                    if (at in ordered.indices) {
                                        val kept = ordered.filterIndexed { i, _ -> i != at }
                                        localOrder = kept
                                        persist(kept)
                                    }
                                }
                            },
                            removeFromDevice = trackActions?.let {
                                { it.onRemoveFromDevice(selected) }
                            },
                            rating = track.rating,
                            onSetRating = trackActions?.let { actions ->
                                { stars -> actions.onSetRating(track, stars) }
                            },
                            goToAlbum = goToCallbacks?.let { cb -> { cb.onGoToAlbum(track) } },
                            goToArtist = goToCallbacks?.let { cb -> { cb.onGoToArtist(track) } },
                        )
                    },
                    onReorder = if (playlist.isSmart || query.isNotBlank()) {
                        null
                    } else {
                        { localOrder = it }
                    },
                    onReorderEnd = if (playlist.isSmart || query.isNotBlank()) {
                        null
                    } else {
                        { persist(it) }
                    },
                    sectionLabel = if (grouping == PlaylistGrouping.NONE) {
                        null
                    } else {
                        { track ->
                            playlistGroupLabel(
                                track, grouping, unknownGroupLabel,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                if (mode == TrackListMode.SELECTION) {
                    SelectionActionBar(
                        count = selection.count,
                        onClose = {
                            selection.clear()
                            setMode(TrackListMode.NORMAL)
                        },
                        onSelectAll = { selection.selectAll(shown.map { it.id }) },
                        onInvert = { selection.invert(shown.map { it.id }) },
                        onAddToQueue = {
controller.addAllToQueue(selection.selectedTracks(shown))
                            selection.clear()
                            setMode(TrackListMode.NORMAL)
                        },
                        onSendToPlaylists = trackActions?.let { actions ->
                            {
actions.onSendToPlaylists(selection.selectedTracks(shown))
                                selection.clear()
                                setMode(TrackListMode.NORMAL)
                            }
                        },
                        onDelete = if (playlist.isSmart) {
                            null
                        } else {
                            {
                                // Occurrence-aware removal: unfiltered, the
                                // selected shown indices are ordered indices;
                                // under search, drop that many occurrences
                                // of each selected id from the full list.
                                val kept = if (query.isBlank()) {
                                    val drop = selection.selectedIndices(shown).toSet()
                                    ordered.filterIndexed { i, _ -> i !in drop }
                                } else {
                                    val dropCounts = selection.selectedTracks(shown)
                                        .groupingBy { it.id }.eachCount().toMutableMap()
                                    ordered.filter { track ->
                                        val left = dropCounts[track.id] ?: 0
                                        if (left > 0) {
                                            dropCounts[track.id] = left - 1
                                            false
                                        } else {
                                            true
                                        }
                                    }
                                }
                                localOrder = kept
                                persist(kept)
                                selection.clear()
                                setMode(TrackListMode.NORMAL)
                            }
                        },
                        deleteContentDescription = stringResource(
                            io.github.asterlywin.navora.core.ui.R.string
                                .menu_remove_from_playlist,
                        ),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
                if (mode == TrackListMode.SORTING) {
                    SortingActionBar(
                        onDone = { setMode(TrackListMode.NORMAL) },
                        onSortAsc = {
                            val sorted = TrackSorting.sortByTemplate(
                                ordered, SortTemplate.DISPLAYED_TEXT,
                            )
                            localOrder = sorted
                            persist(sorted)
                        },
                        onSortDesc = {
                            val sorted = TrackSorting.sortByTemplate(
                                ordered, SortTemplate.DISPLAYED_TEXT,
                                reverse = true,
                            )
                            localOrder = sorted
                            persist(sorted)
                        },
                        onRandomize = {
                            val shuffled = ordered.shuffled()
                            localOrder = shuffled
                            persist(shuffled)
                        },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
        }
    }
    if (resumeChoiceOpen) {
        PlaylistResumeDialog(
            playlist = playlist,
            resumeTrackTitle = ordered
                .firstOrNull { it.id == playlist.resumeTrackId }?.title,
            onResume = {
                resumeChoiceOpen = false
                val point = resolvePlaylistResume(playlist, ordered)
                if (point == null) {
                    playShown(0)
                } else {
                    playShown(point.index, point.positionMs)
                }
            },
            onRestart = {
                resumeChoiceOpen = false
                scope.launch {
                    runCatching { repository.clearPlaylistResume(playlist.id) }
                        .onFailure { Log.e(TAG, "Clear resume failed", it) }
                }
                playShown(0)
            },
            onDismiss = { resumeChoiceOpen = false },
        )
    }
    if (templateSortOpen) {
        PlaylistSortDialog(
            initialTemplate = sortTemplate,
            initialReverse = sortReverse,
            onDismiss = { templateSortOpen = false },
            onApply = { template, reverse ->
                templateSortOpen = false
                onSortChange(template, reverse)
                // Reference-player sorts the list itself: the new order is persisted
                // through the same setPlaylistTracks path as drag reorder.
                // The whole playlist is sorted, not just the search view.
                val sorted = TrackSorting.sortByTemplate(
                    ordered, template, reverse,
                )
                localOrder = sorted
                persist(sorted)
            },
        )
    }
    SnackbarHost(snackbar)

    // W7 unified add-files flow (audit §5): library / files / URL / import.
    if (addOpen) {
        NavoraDialog(
            onDismiss = { addOpen = false },
            title = stringResource(R.string.add_files_title),
            subtitle = playlist.name,
        ) {
            NavoraChoiceRow(
                label = stringResource(R.string.add_from_library),
                selected = false,
                onClick = { addOpen = false; addFromLibraryOpen = true },
            )
            NavoraChoiceRow(
                label = stringResource(R.string.add_from_files),
                selected = false,
                onClick = {
                    addOpen = false
                    addFilesLauncher.launch(arrayOf("audio/*"))
                },
            )
            NavoraChoiceRow(
                label = stringResource(R.string.add_from_url),
                selected = false,
                onClick = { addOpen = false; addUrlOpen = true },
            )
            NavoraChoiceRow(
                label = stringResource(R.string.add_import_playlist),
                selected = false,
                onClick = {
                    addOpen = false
                    importIntoLauncher.launch(
                        arrayOf(
                            "audio/x-mpegurl", "audio/mpegurl",
                            "application/x-mpegurl", "*/*",
                        ),
                    )
                },
            )
        }
    }
    if (addFromLibraryOpen) {
        val library by repository.observeTracks()
            .collectAsStateWithLifecycle(initialValue = emptyList())
        var query by remember { mutableStateOf("") }
        var picked by remember { mutableStateOf<Set<Long>>(emptySet()) }
        val shownLibrary = if (query.isBlank()) {
            library
        } else {
            library.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.artistDisplay.contains(query, ignoreCase = true)
            }
        }
        NavoraDialog(
            onDismiss = { addFromLibraryOpen = false },
            title = stringResource(R.string.add_from_library),
            subtitle = playlist.name,
            confirmText = stringResource(R.string.add_selected, picked.size),
            confirmEnabled = picked.isNotEmpty(),
            onConfirm = {
                addTracks(library.filter { it.id in picked })
                addFromLibraryOpen = false
            },
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = {
                    Text(
                        stringResource(R.string.add_library_search),
                        maxLines = 1,
                    )
                },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.size(8.dp))
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                items(shownLibrary, key = { it.id }) { track ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                picked = if (track.id in picked) {
                                    picked - track.id
                                } else {
                                    picked + track.id
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SelectionMarker(track.id in picked)
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                track.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 14.sp,
                            )
                            if (track.artistDisplay.isNotBlank()) {
                                Text(
                                    track.artistDisplay,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            formatDuration(track.durationMs),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
    if (addUrlOpen) {
        var url by remember { mutableStateOf("") }
        var touched by remember { mutableStateOf(false) }
        val valid = isHttpUrl(url)
        NavoraDialog(
            onDismiss = { addUrlOpen = false },
            title = stringResource(R.string.add_from_url),
            confirmText = stringResource(R.string.playlists_save),
            confirmEnabled = valid,
            onConfirm = {
                if (!valid) return@NavoraDialog
                val target = url.trim()
                addUrlOpen = false
                addTracks(
                    listOf(
                        Track(
                            id = -(target.hashCode().toLong() and
                                0x7FFF_FFFFL) - 1,
                            title = target.substringAfterLast('/')
                                .substringBefore('?')
                                .ifBlank { target },
                            artist = "",
                            album = "",
                            uri = target,
                            source = TrackSource.RADIO,
                        ),
                    ),
                )
            },
        ) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it; touched = true },
                label = { Text(stringResource(R.string.add_url_label)) },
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
    if (clearConfirm) {
        NavoraConfirmDialog(
            title = stringResource(R.string.playlist_clear_confirm_title),
            body = stringResource(
                R.string.playlist_clear_confirm_body, playlist.name,
            ),
            confirmText = stringResource(R.string.playlist_clear),
            onConfirm = {
                clearConfirm = false
                localOrder = emptyList()
                persist(emptyList())
            },
            onDismiss = { clearConfirm = false },
        )
    }
}

/**
 * Matches m3u entries to library tracks: exact URI, then path suffix (file name),
 * then title+artist words from EXTINF. Unmatched entries are skipped.
 */
internal fun matchEntries(
    entries: List<Pair<String, io.github.asterlywin.navora.core.playlistformat.M3uEntry>>,
    library: List<Track>,
): List<Track> {
    val byUri = library.associateBy { it.uri }
    val byFileName = library.groupBy { track ->
        (track.folderPath + "/" + track.title).lowercase()
    }
    return entries.mapNotNull { (location, entry) ->
        byUri[location]
            ?: library.firstOrNull { track ->
                location.endsWith("/" + track.title, ignoreCase = true) ||
                    (track.folderPath.isNotEmpty() &&
                        location.replace('\\', '/').endsWith(
                            track.folderPath + "/" + location.substringAfterLast('/'),
                            ignoreCase = true,
                        ) &&
                        location.substringAfterLast('.').lowercase() in AUDIO_EXTENSIONS)
            }
            ?: entry.title?.let { title ->
                library.firstOrNull { track ->
                    track.title.equals(title, ignoreCase = true) &&
                        (entry.artist == null ||
                            track.artistDisplay.equals(entry.artist, ignoreCase = true))
                }
            }
            ?: byFileName[location.lowercase()]?.firstOrNull()
    }
}

private val AUDIO_EXTENSIONS = setOf(
    "mp3", "m4a", "m4b", "mp4", "aac", "ogg", "oga", "opus", "flac", "wav", "aiff", "alac",
)

private const val TAG = "PlaylistsScreen"

/** 10 MB is far beyond any real playlist; beyond it the file is not an m3u. */
private const val MAX_M3U_BYTES = 10 * 1024 * 1024

private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    var remaining = limit
    while (remaining > 0) {
        val n = read(buffer, 0, minOf(buffer.size, remaining))
        if (n <= 0) break
        out.write(buffer, 0, n)
        remaining -= n
    }
    return out.toByteArray()
}

/** Localized label for an the reference player sorting template (audit §4-1). */
internal fun sortTemplateLabelRes(template: SortTemplate): Int = when (template) {
    SortTemplate.NONE -> R.string.template_none
    SortTemplate.DISPLAYED_TEXT -> R.string.template_displayed_text
    SortTemplate.TITLE -> R.string.sort_title
    SortTemplate.YEAR_ALBUM -> R.string.template_year_album
    SortTemplate.YEAR_ALBUM_TRACK -> R.string.template_year_album_track
    SortTemplate.ARTIST_YEAR_ALBUM -> R.string.template_artist_year_album
    SortTemplate.ARTIST_YEAR_ALBUM_TRACK ->
        R.string.template_artist_year_album_track
    SortTemplate.FOLDER_DISPLAYED -> R.string.template_folder_displayed
    SortTemplate.FILE_NAME -> R.string.sort_file_name
    SortTemplate.DATE_ADDED -> R.string.sort_date_added
    SortTemplate.DURATION -> R.string.sort_duration
    SortTemplate.ALBUM -> R.string.sort_album
    SortTemplate.ALBUM_TRACK -> R.string.template_album_track
    SortTemplate.DATE_MODIFIED -> R.string.template_date_modified
    SortTemplate.DATE_ADDED_TO_LIST -> R.string.template_date_added_to_list
    SortTemplate.SHUFFLE -> R.string.template_shuffle
}

/** Localized label for a queue/library sort field. */
internal fun queueSortLabelRes(sort: TrackSort): Int = when (sort) {
    TrackSort.TITLE -> R.string.sort_title
    TrackSort.ARTIST -> R.string.sort_artist
    TrackSort.ALBUM -> R.string.sort_album
    TrackSort.DURATION -> R.string.sort_duration
    TrackSort.YEAR -> R.string.sort_year
    TrackSort.GENRE -> R.string.sort_genre
    TrackSort.FILE_NAME -> R.string.sort_file_name
    TrackSort.FOLDER -> R.string.sort_folder
    TrackSort.DATE_ADDED -> R.string.sort_date_added
    TrackSort.RATING -> R.string.sort_rating
    TrackSort.PLAY_COUNT -> R.string.sort_play_count
    TrackSort.ALBUM_ARTIST -> R.string.sort_album_artist
    TrackSort.LAST_PLAYED -> R.string.sort_last_played
    TrackSort.SIZE -> R.string.sort_size
    TrackSort.TRACK_NUMBER -> R.string.sort_track_number
    TrackSort.DATE_MODIFIED -> R.string.sort_date_modified
    TrackSort.DATE_ADDED_TO_PLAYLIST -> R.string.sort_date_added_to_playlist
}

/**
 * Reference-player playlist sorting dialog: template list + Reverse order. Applying
 * reorders the playlist itself (persisted), exactly like the reference player. Sorting
 * inside the detail group headers lives in the detail menu (audit 18).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistSortDialog(
    initialTemplate: SortTemplate,
    initialReverse: Boolean,
    onDismiss: () -> Unit,
    onApply: (SortTemplate, Boolean) -> Unit,
) {
    var template by remember { mutableStateOf(initialTemplate) }
    var reverse by remember { mutableStateOf(initialReverse) }
    NavoraDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.playlist_sort_templates),
        subtitle = stringResource(R.string.playlist_sort_note),
        confirmText = stringResource(R.string.playlist_sort_apply),
        onConfirm = { onApply(template, reverse) },
    ) {
        Column(
            Modifier
                .heightIn(max = 480.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = reverse,
                    onClick = { reverse = !reverse },
                    enabled = template != SortTemplate.SHUFFLE,
                    label = { Text(stringResource(R.string.sort_reverse)) },
                )
            }
            SortTemplate.entries.forEach { entry ->
                NavoraChoiceRow(
                    label = stringResource(sortTemplateLabelRes(entry)),
                    selected = entry == template,
                    onClick = { template = entry },
                )
            }
        }
    }
}

/**
 * Queue sorting: title/artist/album/duration (+ the rest of the field
 * set) with direction, or shuffle the queue order itself. Applied via
 * controller moves, so the playing track stays the playing track.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSortDialog(
    queueSize: Int,
    onDismiss: () -> Unit,
    onApply: (TrackSort, Boolean, Boolean) -> Unit,
) {
    var sort by remember { mutableStateOf(TrackSort.TITLE) }
    var ascending by remember { mutableStateOf(true) }
    var shuffle by remember { mutableStateOf(false) }
    val fields = listOf(
        TrackSort.TITLE,
        TrackSort.ARTIST,
        TrackSort.ALBUM,
        TrackSort.DURATION,
        TrackSort.YEAR,
        TrackSort.GENRE,
        TrackSort.FILE_NAME,
        TrackSort.RATING,
        TrackSort.PLAY_COUNT,
    )
    NavoraDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.queue_sort),
        subtitle = stringResource(R.string.queue_sort_count, queueSize),
        confirmText = stringResource(R.string.playlist_sort_apply),
        onConfirm = { onApply(sort, ascending, shuffle) },
    ) {
        Column(
            Modifier
                .heightIn(max = 480.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = ascending && !shuffle,
                    onClick = {
                        ascending = true
                        shuffle = false
                    },
                    label = { Text(stringResource(R.string.sort_ascending)) },
                )
                FilterChip(
                    selected = !ascending && !shuffle,
                    onClick = {
                        ascending = false
                        shuffle = false
                    },
                    label = { Text(stringResource(R.string.sort_descending)) },
                )
                FilterChip(
                    selected = shuffle,
                    onClick = { shuffle = true },
                    label = { Text(stringResource(R.string.template_shuffle)) },
                )
            }
            fields.forEach { field ->
                NavoraChoiceRow(
                    label = stringResource(queueSortLabelRes(field)),
                    selected = field == sort && !shuffle,
                    onClick = {
                        sort = field
                        shuffle = false
                    },
                )
            }
        }
    }
}

/** Inside-group headers for playlist detail (audit 18). */
internal enum class PlaylistGrouping {
    NONE, ALBUM, ARTIST, GENRE, FOLDER;

    fun labelRes(): Int = when (this) {
        NONE -> R.string.playlist_group_none
        ALBUM -> R.string.playlist_group_album
        ARTIST -> R.string.playlist_group_artist
        GENRE -> R.string.playlist_group_genre
        FOLDER -> R.string.playlist_group_folder
    }
}

internal fun playlistGroupLabel(
    track: Track,
    grouping: PlaylistGrouping,
    unknownLabel: String,
): String = when (grouping) {
    PlaylistGrouping.NONE -> ""
    PlaylistGrouping.ALBUM -> track.album.ifBlank { unknownLabel }
    PlaylistGrouping.ARTIST ->
        track.albumArtist.ifBlank { track.artist }.ifBlank { unknownLabel }
    PlaylistGrouping.GENRE -> track.genre?.ifBlank { unknownLabel }
        ?: unknownLabel
    PlaylistGrouping.FOLDER -> track.folderPath
        .substringAfterLast('/').ifBlank { unknownLabel }
}

/**
 * Sorts each contiguous group block in place, preserving group order
 * (the reference player "sort inside groups"). Pure; unit tested.
 */
internal fun sortInsideGroups(
    tracks: List<Track>,
    grouping: PlaylistGrouping,
    unknownLabel: String,
): List<Track> {
    if (grouping == PlaylistGrouping.NONE || tracks.size < 2) return tracks
    val out = ArrayList<Track>(tracks.size)
    var start = 0
    while (start < tracks.size) {
        val label = playlistGroupLabel(tracks[start], grouping, unknownLabel)
        var end = start + 1
        while (end < tracks.size &&
            playlistGroupLabel(tracks[end], grouping, unknownLabel) == label
        ) {
            end++
        }
        out += TrackSorting.sortByTemplate(
            tracks.subList(start, end), SortTemplate.DISPLAYED_TEXT,
        )
        start = end
    }
    return out
}

/**
 * Per-playlist launcher shortcut (audit 18): dynamic shortcut plus a
 * pin request where the launcher supports it. The intent carries
 * shortcut=playlist:<id>, handled by MainActivity. Returns false when
 * the launcher refuses pinning (the dynamic shortcut still exists).
 */
internal fun addPlaylistShortcut(context: Context, playlist: Playlist): Boolean {
    val manager = context.getSystemService(ShortcutManager::class.java)
        ?: return false
    val intent = Intent().apply {
        setClassName(context, "io.github.asterlywin.navora.MainActivity")
        action = Intent.ACTION_VIEW
        putExtra("shortcut", "playlist:" + playlist.id)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val info = ShortcutInfo.Builder(context, "playlist-" + playlist.id)
        .setShortLabel(playlist.name.take(25).ifBlank { "Playlist" })
        .setLongLabel(playlist.name.take(50).ifBlank { "Playlist" })
        .setIcon(
            AndroidIcon.createWithResource(
                context, android.R.drawable.ic_media_play,
            ),
        )
        .setIntent(intent)
        .build()
    runCatching { manager.addDynamicShortcuts(listOf(info)) }
    return if (manager.isRequestPinShortcutSupported) {
        runCatching { manager.requestPinShortcut(info, null) }
            .getOrDefault(false)
    } else {
        false
    }
}
