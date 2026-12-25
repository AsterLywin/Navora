package io.github.asterlywin.navora.feature.playlists

import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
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
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.PlaylistKind
import io.github.asterlywin.navora.core.model.SmartPlaylistRules
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.playlistformat.M3u
import io.github.asterlywin.navora.core.playlistformat.Xspf
import io.github.asterlywin.navora.core.ui.ProfessionalTrackList
import io.github.asterlywin.navora.core.ui.SelectionActionBar
import io.github.asterlywin.navora.core.ui.SortingActionBar
import io.github.asterlywin.navora.core.ui.TrackListMode
import io.github.asterlywin.navora.core.ui.TrackMenuActions
import io.github.asterlywin.navora.core.ui.TrackSelection
import io.github.asterlywin.navora.core.ui.formatDuration
import io.github.asterlywin.navora.player.api.PlaybackController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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
) {
    val playlists by repository.observePlaylists()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val playback by controller.state.collectAsStateWithLifecycle()
    var openPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var createOpen by remember { mutableStateOf(false) }
    var createMenuOpen by remember { mutableStateOf(false) }
    var smartCreateOpen by remember { mutableStateOf(false) }
    var smartEditTarget by remember { mutableStateOf<Playlist?>(null) }
    var renameTarget by remember { mutableStateOf<Playlist?>(null) }
    var deleteTarget by remember { mutableStateOf<Playlist?>(null) }
    val library by repository.observeTracks()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val bookmarks by repository.observeBookmarks()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val importDoneMessage = stringResource(R.string.playlists_import_done)
    val importFailedMessage = stringResource(R.string.playlists_import_failed)
    val exportDoneMessage = stringResource(R.string.export_done)
    val exportFailedMessage = stringResource(R.string.export_failed)
    val copySuffix = stringResource(R.string.copy_suffix)
    val createLabel = stringResource(R.string.playlists_create)
    var pendingExport by remember { mutableStateOf<Pair<Playlist, Boolean>?>(null) }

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
                }.isSuccess
            }
            snackbar.showSnackbar(if (ok) exportDoneMessage else exportFailedMessage)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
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
            val count = result.getOrNull()
            snackbar.showSnackbar(
                if (count != null) importDoneMessage.format(count) else importFailedMessage,
            )
        }
    }

    val current = openPlaylist
    if (current != null) {
        PlaylistDetail(
            playlist = current,
            repository = repository,
            controller = controller,
            currentTrackId = playback.currentTrack?.id,
            onBack = { openPlaylist = null },
            trackActions = trackActions,
            showNumbers = showNumbers,
            modifier = modifier,
        )
        return
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            Box {
                FloatingActionButton(onClick = { createMenuOpen = true }) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = stringResource(R.string.playlists_create),
                    )
                }
                DropdownMenu(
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
                                // Auto name: "<New playlist> N", N from the
                                // existing count, bumped past name collisions.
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
                TextButton(onClick = {
                    importLauncher.launch(
                        arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/x-mpegurl", "*/*"),
                    )
                }) {
                    Icon(Icons.Filled.FileOpen, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.playlists_import_m3u))
                }
            }
            if (playlists.isEmpty() && bookmarks.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.playlists_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(playlists, key = { it.id }) { playlist ->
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
                                Icon(
                                    if (playlist.isSmart) {
                                        Icons.Filled.AutoAwesome
                                    } else {
                                        Icons.Filled.QueueMusic
                                    },
                                    contentDescription = null,
                                )
                            },
                            trailingContent = {
                                Box {
                                    IconButton(onClick = { menuOpen = true }) {
                                        Icon(
                                            Icons.Filled.MoreVert,
                                            contentDescription = stringResource(R.string.playlists_more),
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = menuOpen,
                                        onDismissRequest = { menuOpen = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.playlists_rename)) },
                                            onClick = { renameTarget = playlist; menuOpen = false },
                                            leadingIcon = {
                                                Icon(Icons.Filled.Edit, contentDescription = null)
                                            },
                                        )
                                        if (playlist.isSmart) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(stringResource(R.string.smart_edit_title))
                                                },
                                                onClick = {
                                                    smartEditTarget = playlist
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
                                                    Text(stringResource(R.string.action_refresh))
                                                },
                                                onClick = {
                                                    scope.launch {
                                                        runCatching {
                                                            repository
                                                                .refreshSmartPlaylist(playlist.id)
                                                        }.onFailure {
                                                            Log.e(TAG, "Refresh failed", it)
                                                        }
                                                    }
                                                    menuOpen = false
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
                                                    Text(
                                                        stringResource(
                                                            R.string.smart_auto_update,
                                                        ) + if (playlist.autoUpdate) {
                                                            " ✓"
                                                        } else {
                                                            ""
                                                        },
                                                    )
                                                },
                                                onClick = {
                                                    scope.launch {
                                                        runCatching {
                                                            repository.setPlaylistAutoUpdate(
                                                                playlist.id,
                                                                !playlist.autoUpdate,
                                                            )
                                                        }.onFailure {
                                                            Log.e(TAG, "Auto-update toggle failed", it)
                                                        }
                                                    }
                                                    menuOpen = false
                                                },
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.action_duplicate)) },
                                            onClick = {
                                                scope.launch {
                                                    runCatching {
                                                        repository.duplicatePlaylist(
                                                            playlist.id,
                                                            copySuffix.format(playlist.name),
                                                        )
                                                    }.onFailure {
                                                        Log.e(TAG, "Duplicate failed", it)
                                                    }
                                                }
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
                                            text = { Text(stringResource(R.string.playlists_delete)) },
                                            onClick = { deleteTarget = playlist; menuOpen = false },
                                            leadingIcon = {
                                                Icon(Icons.Filled.Delete, contentDescription = null)
                                            },
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.clickable { openPlaylist = playlist },
                        )
                    }
                    item(key = "bookmarks-header") {
                        Text(
                            text = stringResource(R.string.bookmarks_title),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    if (bookmarks.isEmpty()) {
                        item(key = "bookmarks-empty") {
                            Text(
                                text = stringResource(R.string.bookmarks_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    }
                    items(bookmarks, key = { "bookmark-" + it.id }) { bookmark ->
                        val track = library.firstOrNull { it.id == bookmark.trackId }
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = track?.title ?: bookmark.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            supportingContent = {
                                Text(
                                    text = listOfNotNull(
                                        if (bookmark.isAuto) {
                                            stringResource(R.string.bookmark_auto)
                                        } else {
                                            bookmark.label.ifBlank { null }
                                        },
                                        formatDuration(bookmark.positionMs),
                                    ).joinToString(" • "),
                                )
                            },
                            leadingContent = {
                                Icon(Icons.Filled.Bookmark, contentDescription = null)
                            },
                            trailingContent = {
                                IconButton(onClick = {
                                    scope.launch {
                                        runCatching { repository.deleteBookmark(bookmark.id) }
                                            .onFailure { Log.e(TAG, "Delete bookmark failed", it) }
                                    }
                                }) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = stringResource(
                                            R.string.bookmark_delete,
                                        ),
                                    )
                                }
                            },
                            modifier = Modifier.clickable(enabled = track != null) {
                                if (track != null) {
                                    controller.playQueue(
                                        listOf(track),
                                        0,
                                        bookmark.positionMs,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (createOpen) {
        NameDialog(
            title = stringResource(R.string.playlists_create),
            initial = "",
            onDismiss = { createOpen = false },
            onConfirm = { name ->
                scope.launch { runCatching { repository.createPlaylist(name) }.onFailure { Log.e(TAG, "Create playlist failed", it) } }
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
    smartEditTarget?.let { target ->
        SmartPlaylistEditor(
            initialName = target.name,
            initialRules = target.rules ?: SmartPlaylistRules(),
            initialAutoUpdate = target.autoUpdate,
            library = library,
            onDismiss = { smartEditTarget = null },
            onConfirm = { name, rules, autoUpdate ->
                scope.launch {
                    runCatching {
                        repository.updateSmartPlaylist(target.id, name, rules, autoUpdate)
                    }.onFailure { Log.e(TAG, "Edit smart playlist failed", it) }
                }
                smartEditTarget = null
            },
        )
    }
    renameTarget?.let { target ->
        NameDialog(
            title = stringResource(R.string.playlists_rename),
            initial = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                scope.launch { runCatching { repository.renamePlaylist(target.id, name) }.onFailure { Log.e(TAG, "Rename playlist failed", it) } }
                renameTarget = null
            },
        )
    }
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.playlists_delete)) },
            text = { Text(stringResource(R.string.playlists_delete_confirm, target.name)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { runCatching { repository.deletePlaylist(target.id) }.onFailure { Log.e(TAG, "Delete playlist failed", it) } }
                    deleteTarget = null
                }) { Text(stringResource(R.string.playlists_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.playlists_cancel))
                }
            },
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
    modifier: Modifier = Modifier,
) {
    val tracks by repository.observePlaylistTracks(playlist.id)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(TrackListMode.NORMAL) }
    val selection = remember { TrackSelection() }
    var query by remember { mutableStateOf("") }
    var localOrder by remember(playlist.id) { mutableStateOf<List<Track>?>(null) }
    val ordered = localOrder ?: tracks
    val shown = if (query.isBlank()) {
        ordered
    } else {
        ordered.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.artistDisplay.contains(query, ignoreCase = true) ||
                it.album.contains(query, ignoreCase = true)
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
                            io.github.asterlywin.navora.core.ui.R.string.action_manual_sort,
                        ),
                    )
                }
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
                        io.github.asterlywin.navora.core.ui.R.string.selection_mode,
                    ),
                )
            }
            IconButton(
                onClick = { if (shown.isNotEmpty()) controller.playQueue(shown, 0) },
                enabled = shown.isNotEmpty(),
            ) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = stringResource(R.string.playlists_play_all),
                )
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                if (mode == TrackListMode.NORMAL) {
                    mode = if (it.isBlank()) TrackListMode.NORMAL else TrackListMode.SEARCH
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
                        if (mode == TrackListMode.SEARCH) mode = TrackListMode.NORMAL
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
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.playlists_detail_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Box(Modifier.weight(1f)) {
                ProfessionalTrackList(
                    tracks = shown,
                    showQueueNumbers = showNumbers,
                    currentTrackId = currentTrackId,
                    mode = mode,
                    selection = selection,
                    onModeChange = { mode = it },
                    onPlay = { index -> controller.playQueue(shown, index) },
                    menuActions = { selected ->
                        val track = selected.first()
                        TrackMenuActions(
                            play = {
                                val index = shown.indexOfFirst { it.id == track.id }
                                if (index >= 0) controller.playQueue(shown, index)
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
                    modifier = Modifier.fillMaxSize(),
                )
                if (mode == TrackListMode.SELECTION) {
                    SelectionActionBar(
                        count = selection.count,
                        onClose = {
                            selection.clear()
                            mode = TrackListMode.NORMAL
                        },
                        onSelectAll = { selection.selectAll(shown.map { it.id }) },
                        onInvert = { selection.invert(shown.map { it.id }) },
                        onAddToQueue = {
                            controller.addAllToQueue(
                                shown.filter { it.id in selection.selectedIds },
                            )
                            selection.clear()
                            mode = TrackListMode.NORMAL
                        },
                        onSendToPlaylists = trackActions?.let { actions ->
                            {
                                actions.onSendToPlaylists(
                                    shown.filter { it.id in selection.selectedIds },
                                )
                                selection.clear()
                                mode = TrackListMode.NORMAL
                            }
                        },
                        onDelete = if (playlist.isSmart) {
                            null
                        } else {
                            {
                                val kept = ordered.filter {
                                    it.id !in selection.selectedIds
                                }
                                localOrder = kept
                                persist(kept)
                                selection.clear()
                                mode = TrackListMode.NORMAL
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
                        onDone = { mode = TrackListMode.NORMAL },
                        onSortAsc = {
                            val sorted = ordered.sortedBy { it.title.lowercase() }
                            localOrder = sorted
                            persist(sorted)
                        },
                        onSortDesc = {
                            val sorted = ordered.sortedByDescending { it.title.lowercase() }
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

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.playlists_name_label)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
            ) { Text(stringResource(R.string.playlists_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.playlists_cancel))
            }
        },
    )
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
