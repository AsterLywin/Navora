package io.github.asterlywin.navora.feature.nowplaying

import android.content.Intent
import android.util.Log
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.model.Bookmark
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.playlistformat.M3u
import io.github.asterlywin.navora.core.playlistformat.Xspf
import io.github.asterlywin.navora.core.ui.NavoraChoiceRow
import io.github.asterlywin.navora.core.ui.animateItemUnlessReducedMotion
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import io.github.asterlywin.navora.core.ui.NavoraConfirmDialog
import io.github.asterlywin.navora.core.ui.NavoraDialog
import io.github.asterlywin.navora.core.ui.NavoraDropdownMenu
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.NavoraInputDialog
import io.github.asterlywin.navora.core.ui.NavoraPullToRefresh
import io.github.asterlywin.navora.core.ui.ProfessionalTrackList
import io.github.asterlywin.navora.core.ui.SelectionActionBar
import io.github.asterlywin.navora.core.ui.SelectionMarker
import io.github.asterlywin.navora.core.ui.TrackActionCallbacks
import io.github.asterlywin.navora.core.ui.TrackListMode
import io.github.asterlywin.navora.core.ui.TrackMenuActions
import io.github.asterlywin.navora.core.ui.TrackSelection
import io.github.asterlywin.navora.core.ui.formatDuration
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.SleepEvent
import io.github.asterlywin.navora.player.api.SleepTimerLogic
import io.github.asterlywin.navora.player.api.SleepTimerPlan
import io.github.asterlywin.navora.player.api.SleepTimerState
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * W7 dedicated manager surfaces (audit G12, §3-8/§3-9): the queue and the
 * bookmarks are full screens with complete menus, not sheets inside the
 * playing screen. Every action is wired to a real capability.
 */

@Composable
private fun ManagerHeader(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
    actions: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.manager_back),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        actions()
    }
}

private data class QueueManagerUiState(
    val queue: List<Track>,
    val currentTrackId: Long?,
    val isPlaying: Boolean = false,
    val currentTitle: String?,
    val queueSuspended: Boolean,
)

/** Queue manager (audit §3-8): suspend/resume, export, send, item menu, clear. */
@Composable
fun QueueManagerScreen(
    controller: PlaybackController,
    repository: LibraryRepository?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trackActions: TrackActionCallbacks? = null,
) {
    // Scoped collection: only queue/current/suspended, so the 500ms
    // position tick does not recompose the whole manager (lag fix).
    val initialState = remember(controller) {
        controller.state.value.let {
            QueueManagerUiState(
                queue = it.queue,
                currentTrackId = it.currentTrack?.id,
                isPlaying = it.isPlaying,
                currentTitle = it.currentTrack?.title,
                queueSuspended = it.queueSuspended,
            )
        }
    }
    val state by remember(controller) {
        controller.state
            .map {
                QueueManagerUiState(
                    queue = it.queue,
                    currentTrackId = it.currentTrack?.id,
                isPlaying = it.isPlaying,
                    currentTitle = it.currentTrack?.title,
                    queueSuspended = it.queueSuspended,
                )
            }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = initialState)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var mode by remember { mutableStateOf(TrackListMode.NORMAL) }
    val selection = remember { TrackSelection() }
    var menuOpen by remember { mutableStateOf(false) }
    var clearConfirm by remember { mutableStateOf(false) }
    var saveOpen by remember { mutableStateOf(false) }
    var pendingExportXspf by remember { mutableStateOf<Boolean?>(null) }
    val playlists by (repository?.observePlaylists()
        ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val exportDone = stringResource(R.string.queue_export_done)
    val exportFailed = stringResource(R.string.queue_export_failed)
    val savedMessage = stringResource(R.string.queue_saved_as_playlist)
    val saveFailedMessage = stringResource(R.string.queue_save_failed)

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*"),
    ) { uri: Uri? ->
        val asXspf = pendingExportXspf
        pendingExportXspf = null
        if (uri == null || asXspf == null) return@rememberLauncherForActivityResult
        val tracks = controller.state.value.queue
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val text = if (asXspf) {
                        Xspf.write("Queue", tracks) { it.uri }
                    } else {
                        M3u.write("Queue", tracks) { it.uri }
                    }
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(text.toByteArray(Charsets.UTF_8))
                    } ?: error("unwritable")
                }.isSuccess
            }
            snackbar.showSnackbar(if (ok) exportDone else exportFailed)
        }
    }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ManagerHeader(
                title = stringResource(R.string.queue_manager_title),
                subtitle = stringResource(
                    R.string.queue_summary,
                    state.queue.size,
                    formatDuration(state.queue.sumOf { it.durationMs }),
                ),
                onBack = onBack,
            ) {
                IconButton(onClick = {
                    mode = if (mode == TrackListMode.SORTING) {
                        TrackListMode.NORMAL
                    } else {
                        TrackListMode.SORTING
                    }
                }) {
                    Icon(
                        Icons.Filled.SwapVert,
                        contentDescription = stringResource(
                            io.github.asterlywin.navora.core.ui.R.string
                                .action_manual_sort,
                        ),
                    )
                }
                IconButton(onClick = {
                    mode = if (mode == TrackListMode.SELECTION) {
                        selection.clear()
                        TrackListMode.NORMAL
                    } else {
                        TrackListMode.SELECTION
                    }
                }) {
                    Icon(
                        Icons.Filled.CheckBox,
                        contentDescription = stringResource(
                            io.github.asterlywin.navora.core.ui.R.string
                                .selection_mode,
                        ),
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.manager_more),
                        )
                    }
                    NavoraDropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (state.queueSuspended) {
                                            R.string.queue_resume
                                        } else {
                                            R.string.queue_suspend
                                        },
                                    ),
                                )
                            },
                            onClick = {
                                controller.setQueueSuspended(!state.queueSuspended)
                                menuOpen = false
                            },
                            leadingIcon = {
                                Icon(
                                    if (state.queueSuspended) {
                                        Icons.Filled.PlayCircle
                                    } else {
                                        Icons.Filled.PauseCircle
                                    },
                                    contentDescription = null,
                                )
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.queue_export_m3u)) },
                            onClick = {
                                pendingExportXspf = false
                                exportLauncher.launch("queue.m3u8")
                                menuOpen = false
                            },
                            leadingIcon = {
                                Icon(Icons.Filled.FileDownload, contentDescription = null)
                            },
                            enabled = state.queue.isNotEmpty(),
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.queue_export_xspf)) },
                            onClick = {
                                pendingExportXspf = true
                                exportLauncher.launch("queue.xspf")
                                menuOpen = false
                            },
                            leadingIcon = {
                                Icon(Icons.Filled.FileDownload, contentDescription = null)
                            },
                            enabled = state.queue.isNotEmpty(),
                        )
                        if (trackActions != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            R.string.queue_send_to_playlists,
                                        ),
                                    )
                                },
                                onClick = {
                                    trackActions.onSendToPlaylists(state.queue)
                                    menuOpen = false
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.AutoMirrored.Filled.PlaylistAdd,
                                        contentDescription = null,
                                    )
                                },
                                enabled = state.queue.isNotEmpty(),
                            )
                        }
                        if (repository != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(stringResource(R.string.queue_save_playlist))
                                },
                                onClick = { saveOpen = true; menuOpen = false },
                                leadingIcon = {
                                    Icon(
                                        Icons.AutoMirrored.Filled.PlaylistAdd,
                                        contentDescription = null,
                                    )
                                },
                                enabled = state.queue.isNotEmpty(),
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        io.github.asterlywin.navora.core.ui.R.string
                                            .menu_clear_queue,
                                    ),
                                    color = NavoraIdentity.LiveRed,
                                )
                            },
                            onClick = { clearConfirm = true; menuOpen = false },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.DeleteSweep,
                                    contentDescription = null,
                                    tint = NavoraIdentity.LiveRed,
                                )
                            },
                            enabled = state.queue.isNotEmpty(),
                        )
                    }
                }
            }

            if (state.queueSuspended) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .border(1.dp, NavoraIdentity.LiveRed, RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.queue_suspended_warning),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = NavoraIdentity.LiveRed,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { controller.setQueueSuspended(false) }) {
                        Text(stringResource(R.string.queue_resume))
                    }
                }
            }

            if (state.queue.isEmpty()) {
                Box(
                    Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.queue_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Box(Modifier.weight(1f)) {
                    ProfessionalTrackList(
                        saveableKey = "navora.nowplaying.queue",
                        tracks = state.queue,
                        currentTrackId = state.currentTrackId,
                        isPlaying = state.isPlaying,
                        mode = mode,
                        selection = selection,
                        onModeChange = { mode = it },
                        onPlay = { index -> controller.seekToIndex(index) },
                        showQueueNumbers = true,
                        menuActions = { selected ->
                            val item = selected.first()
                            // Audit §3-8 item menu: File info + Remove.
                            TrackMenuActions(
                                play = {
                                    val index = state.queue
                                        .indexOfFirst { it.id == item.id }
                                    if (index >= 0) controller.seekToIndex(index)
                                },
                                fileInfo = trackActions?.let {
                                    { it.onFileInfo(item) }
                                },
                                queueRemove = {
                                    state.queue.indices.reversed()
                                        .filter { state.queue[it].id == item.id }
                                        .forEach { controller.removeFromQueue(it) }
                                },
                                rating = item.rating,
                                onSetRating = trackActions?.let { actions ->
                                    { stars -> actions.onSetRating(item, stars) }
                                },
                            )
                        },
                        onReorder = { order ->
                            val currentIds = controller.state.value.queue
                                .map { it.id }
                            val targetIds = order.map { it.id }
                            if (currentIds.size == targetIds.size &&
                                currentIds.toSet() == targetIds.toSet()
                            ) {
                                val from = currentIds.indices.firstOrNull {
                                    currentIds[it] != targetIds[it]
                                }
                                if (from != null) {
                                    val to = targetIds.indexOf(currentIds[from])
                                    if (to >= 0) controller.moveInQueue(from, to)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (mode == TrackListMode.SELECTION) {
                        SelectionActionBar(
                            count = selection.count,
                            onClose = {
                                selection.clear()
                                mode = TrackListMode.NORMAL
                            },
                            onSelectAll = {
                                selection.selectAll(state.queue.map { it.id })
                            },
                            onInvert = {
                                selection.invert(state.queue.map { it.id })
                            },
                            onSendToPlaylists = trackActions?.let { actions ->
                                {
                                    actions.onSendToPlaylists(
                                        state.queue.filter {
                                            it.id in selection.selectedIds
                                        },
                                    )
                                    selection.clear()
                                    mode = TrackListMode.NORMAL
                                }
                            },
                            onDelete = {
                                val ids = selection.selectedIds
                                controller.state.value.queue.indices.reversed()
                                    .filter {
                                        controller.state.value.queue[it].id in ids
                                    }
                                    .forEach { controller.removeFromQueue(it) }
                                selection.clear()
                                mode = TrackListMode.NORMAL
                            },
                            deleteContentDescription = stringResource(
                                io.github.asterlywin.navora.core.ui.R.string
                                    .menu_remove_from_queue,
                            ),
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    if (clearConfirm) {
        NavoraConfirmDialog(
            title = stringResource(R.string.queue_clear_confirm_title),
            body = stringResource(
                R.string.queue_clear_confirm_body, state.queue.size,
            ),
            confirmText = stringResource(
                io.github.asterlywin.navora.core.ui.R.string.menu_clear_queue,
            ),
            onConfirm = {
                controller.clearQueue()
                clearConfirm = false
            },
            onDismiss = { clearConfirm = false },
        )
    }
    if (saveOpen && repository != null) {
        NavoraInputDialog(
            title = stringResource(R.string.queue_save_playlist),
            label = stringResource(R.string.queue_save_playlist),
            initial = state.currentTitle ?: "",
            confirmText = stringResource(
                io.github.asterlywin.navora.core.ui.R.string.dialog_save,
            ),
            existingNames = playlists.map { it.name },
            onConfirm = { name ->
                saveOpen = false
                scope.launch {
                    runCatching {
                        // Radio/network entries carry negative ids and
                        // cannot join a playlist.
                        val ids = controller.state.value.queue
                            .map { it.id }.filter { it > 0 }
                        if (ids.isNotEmpty()) {
                            val id = repository.createPlaylist(name)
                            repository.addToPlaylist(id, ids)
                        }
                    }.onSuccess { snackbar.showSnackbar(savedMessage) }
                        .onFailure {
                            Log.w(
                                "QueueManager",
                                "Save queue as playlist failed: " +
                                    it.javaClass.simpleName,
                            )
                            snackbar.showSnackbar(saveFailedMessage)
                        }
                }
            },
            onDismiss = { saveOpen = false },
        )
    }
}

/** Bookmark manager (audit §3-9): auto/user groups, full item menu. */
@Composable
fun BookmarkManagerScreen(
    controller: PlaybackController,
    repository: LibraryRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trackActions: TrackActionCallbacks? = null,
) {
    val bookmarks by repository.observeBookmarks()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val library by repository.observeTracks()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var renameTarget by remember { mutableStateOf<Bookmark?>(null) }
    var editTarget by remember { mutableStateOf<Bookmark?>(null) }
    var deleteTarget by remember { mutableStateOf<Bookmark?>(null) }
    var deleteSelectedConfirm by remember { mutableStateOf(false) }
    val shareTextTemplate = stringResource(R.string.bookmark_share_text)
    // Manual bookmark edits surface failures here, never silently.
    val snackbar = remember { SnackbarHostState() }
    val bookmarkUpdateFailedMessage =
        stringResource(R.string.bookmark_update_failed)
    val bookmarkRemoveFailedMessage =
        stringResource(R.string.bookmark_remove_failed)
    val bookmarksReducedMotion = rememberReducedMotion()

    // Indexed once per library emission: a linear scan per bookmark
    // row was O(bookmarks x library) on every recomposition.
    val tracksById = remember(library) { library.associateBy { it.id } }

    fun trackOf(bookmark: Bookmark): Track? = tracksById[bookmark.trackId]

    Column(modifier.fillMaxSize()) {
        ManagerHeader(
            title = stringResource(R.string.bookmarks_manager_title),
            subtitle = null,
            onBack = onBack,
        ) {
            IconButton(onClick = {
                selectionMode = !selectionMode
                selectedIds = emptySet()
            }) {
                Icon(
                    Icons.Filled.CheckBox,
                    contentDescription = stringResource(
                        io.github.asterlywin.navora.core.ui.R.string.selection_mode,
                    ),
                )
            }
            if (selectionMode) {
                IconButton(
                    onClick = { deleteSelectedConfirm = true },
                    enabled = selectedIds.isNotEmpty(),
                ) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.bookmark_remove),
                        tint = NavoraIdentity.LiveRed,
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
                        runCatching { repository.refreshBookmarks() }
                            .onFailure {
                                Log.e("BookmarkManager", "Refresh failed", it)
                            }
                        refreshing = false
                    }
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
        if (bookmarks.isEmpty()) {
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Box(
                        Modifier.fillParentMaxSize().padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.bookmarks_none),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                val groups = listOf(
                    false to R.string.bookmarks_group_user,
                    true to R.string.bookmarks_group_auto,
                )
                groups.forEach { (isAuto, labelRes) ->
                    val group = bookmarks.filter { it.isAuto == isAuto }
                    if (group.isNotEmpty()) {
                        item(key = "group-$isAuto") {
                            Text(
                                text = stringResource(labelRes),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(
                                    horizontal = 16.dp, vertical = 10.dp,
                                ),
                            )
                        }
                        items(group, key = { it.id }) { bookmark ->
                            val track = trackOf(bookmark)
                            var menuOpen by remember(bookmark.id) {
                                mutableStateOf(false)
                            }
                            Row(
                                animateItemUnlessReducedMotion(bookmarksReducedMotion)
                                    .fillMaxWidth()
                                    .clickable {
                                        if (selectionMode) {
                                            selectedIds = if (bookmark.id in selectedIds) {
                                                selectedIds - bookmark.id
                                            } else {
                                                selectedIds + bookmark.id
                                            }
                                        } else if (track != null) {
                                            controller.playQueue(
                                                listOf(track), 0, bookmark.positionMs,
                                            )
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (selectionMode) {
                                    SelectionMarker(bookmark.id in selectedIds)
                                    Spacer(Modifier.size(12.dp))
                                } else {
                                    Icon(
                                        Icons.Filled.Bookmark,
                                        contentDescription = null,
                                    )
                                    Spacer(Modifier.size(12.dp))
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = bookmark.label.ifBlank {
                                            track?.title ?: ""
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontSize = 15.sp,
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            track?.title?.takeIf {
                                                bookmark.label.isNotBlank()
                                            },
                                            track?.artistDisplay?.takeIf {
                                                it.isNotBlank()
                                            },
                                            formatDuration(bookmark.positionMs),
                                        ).joinToString(" • "),
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (!selectionMode) {
                                    Box {
                                        IconButton(onClick = { menuOpen = true }) {
                                            Icon(
                                                Icons.Filled.MoreVert,
                                                contentDescription = stringResource(
                                                    R.string.manager_more,
                                                ),
                                            )
                                        }
                                        NavoraDropdownMenu(
                                            expanded = menuOpen,
                                            onDismissRequest = { menuOpen = false },
                                        ) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(
                                                            R.string.bookmark_play,
                                                        ),
                                                    )
                                                },
                                                onClick = {
                                                    menuOpen = false
                                                    if (track != null) {
                                                        controller.playQueue(
                                                            listOf(track), 0,
                                                            bookmark.positionMs,
                                                        )
                                                    }
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Filled.PlayArrow,
                                                        contentDescription = null,
                                                    )
                                                },
                                                enabled = track != null,
                                            )
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(
                                                            R.string.bookmark_edit,
                                                        ),
                                                    )
                                                },
                                                onClick = {
                                                    editTarget = bookmark
                                                    menuOpen = false
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Filled.Edit,
                                                        contentDescription = null,
                                                    )
                                                },
                                                enabled = bookmark.positionMs > 0,
                                            )
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(
                                                            R.string.bookmark_rename,
                                                        ),
                                                    )
                                                },
                                                onClick = {
                                                    renameTarget = bookmark
                                                    menuOpen = false
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Filled.Edit,
                                                        contentDescription = null,
                                                    )
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(
                                                            R.string.bookmark_share,
                                                        ),
                                                    )
                                                },
                                                onClick = {
                                                    menuOpen = false
                                                    val text = shareTextTemplate.format(
                                                        track?.title ?: bookmark.label,
                                                        track?.artistDisplay ?: "",
                                                        formatDuration(
                                                            bookmark.positionMs,
                                                        ),
                                                    )
                                                    runCatching {
                                                        context.startActivity(
                                                            Intent.createChooser(
                                                                Intent(Intent.ACTION_SEND)
                                                                    .apply {
                                                                        type = "text/plain"
                                                                        putExtra(
                                                                            Intent.EXTRA_TEXT,
                                                                            text,
                                                                        )
                                                                    },
                                                                null,
                                                            ),
                                                        )
                                                    }
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Filled.Share,
                                                        contentDescription = null,
                                                    )
                                                },
                                            )
                                            if (trackActions != null && track != null) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            stringResource(
                                                                R.string
                                                                    .bookmark_send_to_playlist,
                                                            ),
                                                        )
                                                    },
                                                    onClick = {
                                                        menuOpen = false
                                                        trackActions
                                                            .onSendToPlaylists(
                                                                listOf(track),
                                                            )
                                                    },
                                                    leadingIcon = {
                                                        Icon(
                                                            Icons.AutoMirrored.Filled
                                                                .PlaylistAdd,
                                                            contentDescription = null,
                                                        )
                                                    },
                                                )
                                            }
                                            HorizontalDivider()
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(
                                                            R.string.bookmark_remove,
                                                        ),
                                                        color = NavoraIdentity.LiveRed,
                                                    )
                                                },
                                                onClick = {
                                                    deleteTarget = bookmark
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
                            }
                            HorizontalDivider(
                                Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }
            }
        }
        }
        SnackbarHost(snackbar)
    }

    renameTarget?.let { target ->
        NavoraInputDialog(
            title = stringResource(R.string.bookmark_rename),
            label = stringResource(R.string.bookmark_name_label),
            initial = target.label,
            confirmText = stringResource(
                io.github.asterlywin.navora.core.ui.R.string.dialog_save,
            ),
            onConfirm = { name ->
                renameTarget = null
                scope.launch {
                    runCatching { repository.renameBookmark(target.id, name) }
                        .onFailure {
                            Log.w(
                                "BookmarkManager",
                                "Rename bookmark failed: " +
                                    it.javaClass.simpleName,
                            )
                            snackbar.showSnackbar(
                                bookmarkUpdateFailedMessage,
                            )
                        }
                }
            },
            onDismiss = { renameTarget = null },
        )
    }
    editTarget?.let { target ->
        val track = trackOf(target)
        BookmarkPositionDialog(
            bookmark = target,
            durationMs = track?.durationMs ?: 0L,
            onConfirm = { positionMs ->
                editTarget = null
                scope.launch {
                    runCatching {
                        repository.setBookmarkPosition(target.id, positionMs)
                    }.onFailure {
                        Log.w(
                            "BookmarkManager",
                            "Bookmark position save failed: " +
                                it.javaClass.simpleName,
                        )
                        snackbar.showSnackbar(bookmarkUpdateFailedMessage)
                    }
                }
            },
            onDismiss = { editTarget = null },
        )
    }
    deleteTarget?.let { target ->
        NavoraConfirmDialog(
            title = stringResource(R.string.bookmark_remove_confirm_title),
            body = stringResource(
                R.string.bookmark_remove_confirm_body,
                formatDuration(target.positionMs),
            ),
            confirmText = stringResource(R.string.bookmark_remove),
            onConfirm = {
                deleteTarget = null
                scope.launch {
                    runCatching { repository.deleteBookmark(target.id) }
                        .onFailure {
                            Log.w(
                                "BookmarkManager",
                                "Delete bookmark failed: " +
                                    it.javaClass.simpleName,
                            )
                            snackbar.showSnackbar(
                                bookmarkRemoveFailedMessage,
                            )
                        }
                }
            },
            onDismiss = { deleteTarget = null },
        )
    }
    if (deleteSelectedConfirm) {
        NavoraConfirmDialog(
            title = stringResource(R.string.bookmark_remove_selected_title),
            body = stringResource(
                R.string.bookmark_remove_selected_body, selectedIds.size,
            ),
            confirmText = stringResource(R.string.bookmark_remove),
            onConfirm = {
                val ids = selectedIds
                deleteSelectedConfirm = false
                selectedIds = emptySet()
                selectionMode = false
                scope.launch {
                    var failures = 0
                    ids.forEach { id ->
                        runCatching { repository.deleteBookmark(id) }
                            .onFailure {
                                failures++
                                Log.w(
                                    "BookmarkManager",
                                    "Delete bookmark failed: " +
                                        it.javaClass.simpleName,
                                )
                            }
                    }
                    if (failures > 0) {
                        snackbar.showSnackbar(bookmarkRemoveFailedMessage)
                    }
                }
            },
            onDismiss = { deleteSelectedConfirm = false },
        )
    }
}

@Composable
private fun BookmarkPositionDialog(
    bookmark: Bookmark,
    durationMs: Long,
    onConfirm: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var minutes by remember {
        mutableStateOf((bookmark.positionMs / 60_000L).toString())
    }
    var seconds by remember {
        mutableStateOf(((bookmark.positionMs / 1_000L) % 60L).toString())
    }
    val positionMs = ((minutes.toLongOrNull() ?: -1L) * 60L +
        (seconds.toLongOrNull() ?: -1L)) * 1_000L
    val valid = positionMs >= 0L &&
        (seconds.toLongOrNull() ?: 99L) in 0L..59L &&
        (durationMs <= 0L || positionMs <= durationMs)
    NavoraDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.bookmark_edit),
        subtitle = formatDuration(bookmark.positionMs) +
            if (durationMs > 0) " / " + formatDuration(durationMs) else "",
        confirmText = stringResource(
            io.github.asterlywin.navora.core.ui.R.string.dialog_save,
        ),
        onConfirm = { if (valid) onConfirm(positionMs) },
        confirmEnabled = valid,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = minutes,
                onValueChange = { minutes = it.filter { c -> c.isDigit() }.take(4) },
                label = { Text(stringResource(R.string.bookmark_position_minutes)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = seconds,
                onValueChange = { seconds = it.filter { c -> c.isDigit() }.take(2) },
                label = { Text(stringResource(R.string.bookmark_position_seconds)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
        if (!valid) {
            Text(
                text = stringResource(R.string.bookmark_position_invalid),
                fontSize = 12.sp,
                color = NavoraIdentity.LiveRed,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/**
 * Sleep-timer dialog (audit §4-4): five the reference player events minus the playlist one
 * Navora cannot distinguish from the queue (documented), wait-for-finish,
 * and an active state with Stop/Edit.
 */
@Composable
fun SleepTimerDialog(
    active: SleepTimerState?,
    onArm: (SleepTimerPlan) -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit,
) {
    var editing by remember(active) { mutableStateOf(active == null) }
    if (active != null && !editing) {
        val nowMs = System.currentTimeMillis()
        val status = when {
            active.waitingForTrackFinish ->
                stringResource(R.string.sleep_active_waiting)
            active.plan.event == SleepEvent.END_OF_TRACKS -> stringResource(
                R.string.sleep_active_tracks, active.tracksRemaining ?: 0,
            )
            active.plan.event == SleepEvent.END_OF_QUEUE -> stringResource(
                R.string.sleep_active_queue, active.tracksRemaining ?: 0,
            )
            else -> stringResource(
                R.string.sleep_active_elapsed,
                (SleepTimerLogic.remainingMinutes(active, nowMs) ?: 0L).toInt(),
                active.endsAtMs?.let {
                    SleepTimerLogic.fireTimeText(it, ZoneId.systemDefault())
                } ?: "",
            )
        }
        NavoraDialog(
            onDismiss = onDismiss,
            title = stringResource(R.string.nowplaying_sleep_timer),
            confirmText = stringResource(R.string.sleep_edit),
            onConfirm = { editing = true },
            extraActions = {
                TextButton(onClick = {
                    onStop()
                    onDismiss()
                }) {
                    Text(
                        stringResource(R.string.sleep_stop),
                        color = NavoraIdentity.LiveRed,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
        ) {
            Text(
                text = status,
                fontSize = 15.sp,
                fontFamily = FontFamily.Monospace,
            )
            if (active.plan.waitForTrackFinish &&
                !active.waitingForTrackFinish
            ) {
                Text(
                    text = stringResource(R.string.sleep_wait_finish),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        return
    }

    var event by remember {
        mutableStateOf(active?.plan?.event ?: SleepEvent.ELAPSED)
    }
    var minutes by remember {
        mutableIntStateOf(active?.plan?.minutes ?: 30)
    }
    var clockHour by remember {
        mutableIntStateOf(active?.plan?.clockHour ?: 23)
    }
    var clockMinute by remember {
        mutableIntStateOf(active?.plan?.clockMinute ?: 0)
    }
    var trackCount by remember {
        mutableIntStateOf(active?.plan?.trackCount ?: 1)
    }
    var waitForFinish by remember {
        mutableStateOf(active?.plan?.waitForTrackFinish ?: false)
    }

    NavoraDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.nowplaying_sleep_timer),
        confirmText = stringResource(R.string.sleep_start),
        onConfirm = {
            onArm(
                SleepTimerPlan(
                    event = event,
                    minutes = minutes,
                    clockHour = clockHour,
                    clockMinute = clockMinute,
                    trackCount = trackCount,
                    waitForTrackFinish = waitForFinish &&
                        (event == SleepEvent.ELAPSED ||
                            event == SleepEvent.CLOCK_TIME),
                ),
            )
            onDismiss()
        },
    ) {
        Column(Modifier.heightIn(max = 460.dp)) {
            NavoraChoiceRow(
                label = stringResource(R.string.sleep_event_elapsed),
                selected = event == SleepEvent.ELAPSED,
                onClick = { event = SleepEvent.ELAPSED },
            )
            NavoraChoiceRow(
                label = stringResource(R.string.sleep_event_clock),
                selected = event == SleepEvent.CLOCK_TIME,
                onClick = { event = SleepEvent.CLOCK_TIME },
            )
            NavoraChoiceRow(
                label = stringResource(R.string.sleep_event_tracks),
                selected = event == SleepEvent.END_OF_TRACKS,
                onClick = { event = SleepEvent.END_OF_TRACKS },
            )
            NavoraChoiceRow(
                label = stringResource(R.string.sleep_event_queue),
                selected = event == SleepEvent.END_OF_QUEUE,
                onClick = { event = SleepEvent.END_OF_QUEUE },
            )
            Spacer(Modifier.size(10.dp))
            when (event) {
                SleepEvent.ELAPSED -> StepperRow(
                    label = stringResource(R.string.sleep_minutes_label),
                    valueText = minutes.toString(),
                    onDecrease = { minutes = (minutes - 5).coerceAtLeast(5) },
                    onIncrease = { minutes = (minutes + 5).coerceAtMost(24 * 60) },
                )
                SleepEvent.CLOCK_TIME -> Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    StepperRow(
                        label = stringResource(R.string.sleep_minutes_label),
                        valueText = "%02d".format(clockMinute),
                        onDecrease = { clockMinute = (clockMinute + 55) % 60 },
                        onIncrease = { clockMinute = (clockMinute + 5) % 60 },
                        modifier = Modifier.weight(1f),
                    )
                    StepperRow(
                        label = stringResource(R.string.sleep_hour_label),
                        valueText = "%02d".format(clockHour),
                        onDecrease = { clockHour = (clockHour + 23) % 24 },
                        onIncrease = { clockHour = (clockHour + 1) % 24 },
                        modifier = Modifier.weight(1f),
                    )
                }
                SleepEvent.END_OF_TRACKS -> StepperRow(
                    label = stringResource(R.string.sleep_tracks_label),
                    valueText = trackCount.toString(),
                    onDecrease = { trackCount = (trackCount - 1).coerceAtLeast(1) },
                    onIncrease = { trackCount = (trackCount + 1).coerceAtMost(99) },
                )
                SleepEvent.END_OF_QUEUE -> Unit
            }
            if (event == SleepEvent.ELAPSED || event == SleepEvent.CLOCK_TIME) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { waitForFinish = !waitForFinish }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = waitForFinish,
                        onCheckedChange = { waitForFinish = it },
                    )
                    Text(
                        text = stringResource(R.string.sleep_wait_finish),
                        fontSize = 14.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    valueText: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onDecrease) {
            Text(
                "−",
                fontSize = 20.sp,
                modifier = Modifier.semanticsLabel(
                    stringResource(R.string.sleep_decrease),
                ),
            )
        }
        Text(
            text = valueText,
            fontSize = 18.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
        TextButton(onClick = onIncrease) {
            Text(
                "+",
                fontSize = 20.sp,
                modifier = Modifier.semanticsLabel(
                    stringResource(R.string.sleep_increase),
                ),
            )
        }
    }
}

private fun Modifier.semanticsLabel(label: String): Modifier =
    this.then(
        Modifier.semantics {
            contentDescription = label
        },
    )
