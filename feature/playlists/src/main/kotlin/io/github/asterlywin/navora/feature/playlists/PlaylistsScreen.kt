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
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.playlistformat.M3u
import io.github.asterlywin.navora.core.ui.TrackRow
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
) {
    val playlists by repository.observePlaylists()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val playback by controller.state.collectAsStateWithLifecycle()
    var openPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var createOpen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Playlist?>(null) }
    var deleteTarget by remember { mutableStateOf<Playlist?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val importDoneMessage = stringResource(R.string.playlists_import_done)
    val importFailedMessage = stringResource(R.string.playlists_import_failed)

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
                    val parsed = M3u.read(text)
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
            modifier = modifier,
        )
        return
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(onClick = { createOpen = true }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.playlists_create))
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
            if (playlists.isEmpty()) {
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
                                    pluralStringResource(
                                        R.plurals.playlists_track_count,
                                        playlist.trackCount,
                                        playlist.trackCount,
                                    ),
                                )
                            },
                            leadingContent = {
                                Icon(Icons.Filled.QueueMusic, contentDescription = null)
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
    modifier: Modifier = Modifier,
) {
    val tracks by repository.observePlaylistTracks(playlist.id)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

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
            IconButton(
                onClick = { if (tracks.isNotEmpty()) controller.playQueue(tracks, 0) },
                enabled = tracks.isNotEmpty(),
            ) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = stringResource(R.string.playlists_play_all),
                )
            }
        }
        if (tracks.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.playlists_detail_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(tracks, key = { index, t -> "$index-${t.id}" }) { index, track ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            TrackRow(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                onClick = { controller.playQueue(tracks, index) },
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        val ids = tracks.map { it.id }.toMutableList()
                                        if (index in 1..ids.lastIndex) {
                                            val item = ids.removeAt(index)
                                            ids.add(index - 1, item)
                                            repository.setPlaylistTracks(playlist.id, ids)
                                        }
                                    }.onFailure { Log.e(TAG, "Move playlist track failed", it) }
                                }
                            },
                            enabled = index > 0,
                        ) {
                            Icon(
                                Icons.Filled.KeyboardArrowUp,
                                contentDescription = stringResource(R.string.playlists_move_up),
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        val ids = tracks.map { it.id }.toMutableList()
                                        if (index in 0 until ids.lastIndex) {
                                            val item = ids.removeAt(index)
                                            ids.add(index + 1, item)
                                            repository.setPlaylistTracks(playlist.id, ids)
                                        }
                                    }.onFailure { Log.e(TAG, "Move playlist track failed", it) }
                                }
                            },
                            enabled = index < tracks.lastIndex,
                        ) {
                            Icon(
                                Icons.Filled.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.playlists_move_down),
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        val ids = tracks.map { it.id }.toMutableList()
                                        if (index in ids.indices) {
                                            ids.removeAt(index)
                                            repository.setPlaylistTracks(playlist.id, ids)
                                        }
                                    }.onFailure { Log.e(TAG, "Remove playlist track failed", it) }
                                }
                            },
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.playlists_remove_track),
                            )
                        }
                    }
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
