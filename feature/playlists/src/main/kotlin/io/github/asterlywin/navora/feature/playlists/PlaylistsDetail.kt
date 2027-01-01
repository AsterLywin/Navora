package io.github.asterlywin.navora.feature.playlists

import android.content.Intent
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.model.GoToCallbacks
import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.resolvePlaylistResume
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.playlistformat.M3u
import io.github.asterlywin.navora.core.playlistformat.Xspf
import io.github.asterlywin.navora.core.domain.TrackSorting
import io.github.asterlywin.navora.core.model.SortTemplate
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.core.ui.NavoraChoiceRow
import io.github.asterlywin.navora.core.ui.NavoraConfirmDialog
import io.github.asterlywin.navora.core.ui.NavoraDialog
import io.github.asterlywin.navora.core.ui.NavoraDropdownMenu
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.NavoraPullToRefresh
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

@Composable
internal fun PlaylistDetail(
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
    var modeName by rememberSaveable(playlist.id, key = "navora.playlists.PlaylistsDetail.modeName:${playlist.id}") {
        mutableStateOf(TrackListMode.NORMAL.name)
    }
    val mode = TrackListMode.entries.firstOrNull { it.name == modeName }
        ?: TrackListMode.NORMAL
    fun setMode(value: TrackListMode) {
        modeName = value.name
    }
    val selection = remember { TrackSelection() }
    var query by rememberSaveable(playlist.id, key = "navora.playlists.PlaylistsDetail.query:${playlist.id}") { mutableStateOf("") }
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
    var groupingName by rememberSaveable(playlist.id, key = "navora.playlists.PlaylistsDetail.groupingName:${playlist.id}") {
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
                    saveableKey = "navora.playlists.detail:${playlist.id}",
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
