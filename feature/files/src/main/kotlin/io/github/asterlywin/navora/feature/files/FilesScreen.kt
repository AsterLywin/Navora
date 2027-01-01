package io.github.asterlywin.navora.feature.files

import android.util.Log
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.media.TagEditor
import io.github.asterlywin.navora.core.model.FileBrowserSort
import io.github.asterlywin.navora.core.model.NaturalText
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.core.ui.animateItemUnlessReducedMotion
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.MaskDiscEmblem
import io.github.asterlywin.navora.core.ui.NavoraPullToRefresh
import io.github.asterlywin.navora.core.ui.clearArtworkCache
import io.github.asterlywin.navora.core.ui.NavoraDialog
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.sources.local.SafEntry
import io.github.asterlywin.navora.sources.local.SafLibrary
import io.github.asterlywin.navora.sources.network.NetworkSourceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val AUDIO_EXTENSIONS = setOf(
    "mp3", "m4a", "m4b", "mp4", "aac", "ogg", "oga", "opus", "flac", "fla",
    "wav", "aiff", "aif",
)

internal fun SafEntry.isAudio(): Boolean =
    !isDirectory && (
        mimeType?.startsWith("audio/") == true ||
            name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS
        )

private data class BrowseLevel(val rootUri: String, val documentUri: String?, val title: String)

/**
 * Free file browser over SAF roots (internal storage, SD, any provider):
 * add folders with persisted permission, browse, play, scan into the library,
 * and open file info / tag editing. Shadow-mask identity throughout.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(
    roots: List<String>,
    safLibrary: SafLibrary,
    repository: LibraryRepository,
    controller: PlaybackController,
    tagEditor: TagEditor,
    onAddRoot: (String) -> Unit,
    onRemoveRoot: (String) -> Unit,
    onScanRoot: suspend (String) -> Result<Int>,
    modifier: Modifier = Modifier,
    networkStore: NetworkSourceStore? = null,
    networkTimeoutMs: Int = 15_000,
    /** W5: false hides dot-entries in the file browser. */
    showHiddenFolders: Boolean = true,
    /** W5 skip-short, forwarded to the network scan. */
    skipShortTracksSeconds: Int = 0,
    /** W5: User-Agent for WebDAV/radio HTTP requests. */
    userAgent: String = "Navora",
    /** Current proxy (config + Keystore password), read at connect time. */
    proxyProvider: () -> Pair<ProxyConfig, String?> = { ProxyConfig() to null },
    /** Opens Now Playing after a track/folder tap (host navigation). */
    onTrackPlayed: () -> Unit = {},
    /** Folder play includes subfolders only when this setting is on. */
    scanSubfolders: Boolean = false,
    /** Persisted file-browser order (audit §3-10 + size), host-stored. */
    fileSort: FileBrowserSort = FileBrowserSort.NAME,
    fileSortAscending: Boolean = true,
    onFileSortChange: (FileBrowserSort, Boolean) -> Unit = { _, _ -> },
    /** Deep link: sources tab to show (0 files, 1 radio, 2 network). */
    requestedSourcesTab: Int = 0,
    /** Bump to re-apply [requestedSourcesTab] (drawer Radio entry). */
    sourcesTabRequestNonce: Int = 0,
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    // Browse stack survives rotation (was plain remember: rotating in a
    // deep folder dumped the user back at the roots list).
    var stack by rememberSaveable(key = "navora.files.FilesScreen.stack",
        stateSaver = listSaver<List<BrowseLevel>, String>(
            save = { levels ->
                levels.flatMap { listOf(it.rootUri, it.documentUri ?: "", it.title) }
            },
            restore = { flat ->
                flat.chunked(3).mapNotNull { parts ->
                    if (parts.size < 3) {
                        null
                    } else {
                        BrowseLevel(parts[0], parts[1].ifEmpty { null }, parts[2])
                    }
                }
            },
        ),
    ) { mutableStateOf<List<BrowseLevel>>(emptyList()) }
    var entries by remember { mutableStateOf<List<SafEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    var scanningRoot by remember { mutableStateOf<String?>(null) }
    var infoTrack by remember { mutableStateOf<Track?>(null) }
    var sourcesTab by rememberSaveable(key = "navora.files.FilesScreen.sourcesTab") { mutableStateOf(0) }
    LaunchedEffect(sourcesTabRequestNonce) {
        if (sourcesTabRequestNonce > 0) {
            sourcesTab = requestedSourcesTab.coerceIn(0, 2)
            // Radio/network tabs only exist at the roots level.
            stack = emptyList()
        }
    }
    val libraryTracks by repository.observeTracks()
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val scanDoneText = stringResource(R.string.files_scan_done, 0)
    val scanFailedText = stringResource(R.string.files_scan_failed)
    val playFolderFailedText = stringResource(R.string.files_play_folder_failed)
    val playFolderEmptyText = stringResource(R.string.files_play_folder_empty)
    val tagUpdateFailedText = stringResource(R.string.files_tag_update_failed)
    val context = LocalContext.current
    var playingFolder by remember { mutableStateOf(false) }

    val addFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> if (uri != null) onAddRoot(uri.toString()) }

    val level = stack.lastOrNull()
    var sortMenuOpen by remember { mutableStateOf(false) }
    val visibleEntries = remember(
        entries, showHiddenFolders, fileSort, fileSortAscending,
    ) {
        val visible = if (showHiddenFolders) {
            entries
        } else {
            entries.filterNot { it.name.startsWith(".") }
        }
        sortSafEntries(visible, fileSort, fileSortAscending)
    }
    // Lookup maps instead of firstOrNull/count scans over the whole
    // library per root row / tap.
    val libraryByUri = remember(libraryTracks) { libraryTracks.associateBy { it.uri } }
    val rootCounts = remember(libraryTracks) {
        libraryTracks.groupingBy { it.sourceRoot }.eachCount()
    }
    // Persisted-permission state: checked off the main thread (it is a
    // ContentResolver IPC) and refreshed on resume — remember(root) in
    // composition both blocked the UI and went stale when the grant was
    // revoked/re-granted in system settings.
    var rootPermissions by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var permissionRefresh by remember { mutableStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissionRefresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(roots, permissionRefresh) {
        rootPermissions = withContext(Dispatchers.IO) {
            roots.associateWith { safLibrary.hasPersistedPermission(it) }
        }
    }
    var reloadCounter by remember { mutableStateOf(0) }
    LaunchedEffect(level, reloadCounter) {
        if (level == null) {
            entries = emptyList()
            return@LaunchedEffect
        }
        loading = true
        loadFailed = false
        safLibrary.children(level.rootUri, level.documentUri)
            .onSuccess { entries = it }
            .onFailure {
                Log.e(TAG, "Folder listing failed", it)
                loadFailed = true
                entries = emptyList()
            }
        loading = false
    }

    fun scan(root: String) {
        scope.launch {
            scanningRoot = root
            onScanRoot(root)
                .onSuccess { count ->
                    snackbar.showSnackbar(scanDoneText.format(count))
                }
                .onFailure {
                    Log.e(TAG, "SAF scan failed", it)
                    snackbar.showSnackbar(scanFailedText)
                }
            scanningRoot = null
        }
    }

    fun entryTrackId(entry: SafEntry): Long =
        -(entry.uri.hashCode().toLong() and 0x7FFF_FFFFL) - 1

    suspend fun entryTrack(entry: SafEntry, root: String): Track {
        libraryByUri[entry.uri]?.let { return it }
        val tags = tagEditor.readTags(Uri.parse(entry.uri), entry.name)
        val artworkUri = tags?.artwork?.let { bytes ->
            withContext(Dispatchers.IO) {
                writeArtworkCacheFile(context, bytes, entry.uri)
            }
        }
        return Track(
            id = entryTrackId(entry),
            title = tags?.title?.takeIf { it.isNotBlank() }
                ?: entry.name.substringBeforeLast('.'),
            artist = tags?.artist ?: "",
            album = tags?.album ?: "",
            albumArtist = tags?.albumArtist ?: tags?.artist ?: "",
            genre = tags?.genre?.takeIf { it.isNotBlank() },
            year = tags?.year ?: 0,
            durationMs = tags?.durationMs ?: 0L,
            trackNumber = tags?.trackNumber ?: 0,
            discNumber = tags?.discNumber ?: 0,
            uri = entry.uri,
            artworkUri = artworkUri,
            sizeBytes = entry.sizeBytes,
            mimeType = entry.mimeType,
            source = TrackSource.SAF,
            sourceRoot = root,
            fileName = entry.name,
            dateModifiedMs = entry.lastModifiedMs.coerceAtLeast(0L),
            dateAddedSec = if (entry.lastModifiedMs > 0) {
                entry.lastModifiedMs / 1000
            } else {
                0L
            },
        )
    }

    var playingEntryUri by remember { mutableStateOf<String?>(null) }
    fun playEntry(entry: SafEntry, root: String) {
        // Tag reading can take a while over SAF; a double tap used to
        // queue the whole play twice.
        if (playingEntryUri == entry.uri) return
        val known = libraryByUri[entry.uri]
        val tappedId = known?.id ?: entryTrackId(entry)
        if (controller.state.value.currentTrack?.id == tappedId) {
            controller.togglePlayPause()
            onTrackPlayed()
            return
        }
        playingEntryUri = entry.uri
        scope.launch {
            try {
                val track = known ?: entryTrack(entry, root)
                runCatching { repository.upsertExternal(track) }
                    .onFailure { Log.e(TAG, "External track upsert failed", it) }
                controller.playQueue(listOf(track), 0)
                onTrackPlayed()
            } finally {
                playingEntryUri = null
            }
        }
    }

    /**
     * Plays the folder on screen: audio at the current level, plus subfolder
     * audio only when the scan-subfolders setting allows it. Never scans the
     * whole SAF root from a deep folder. Loading and failures are surfaced.
     */
    fun playCurrentFolder(level: BrowseLevel) {
        if (playingFolder) return
        scope.launch {
            playingFolder = true
            try {
                val audioEntries = mutableListOf<SafEntry>()
                var failures = 0
                // Breadth-first over the visible level; bounded so a hostile
                // provider cannot keep folder-play busy forever.
                val queue = ArrayDeque<Pair<List<SafEntry>, Int>>()
                queue.addLast(visibleEntries to 0)
                val seenFolders = mutableSetOf<String>()
                while (queue.isNotEmpty() && audioEntries.size < MAX_FOLDER_PLAY_TRACKS) {
                    val (levelEntries, depth) = queue.removeFirst()
                    for (entry in levelEntries) {
                        when {
                            entry.isAudio() -> audioEntries += entry
                            entry.isDirectory && scanSubfolders &&
                                depth < MAX_FOLDER_PLAY_DEPTH &&
                                seenFolders.add(entry.uri) -> {
                                val children = safLibrary.children(
                                    level.rootUri,
                                    entry.uri,
                                )
                                children.onSuccess { childEntries ->
                                    val visible = if (showHiddenFolders) {
                                        childEntries
                                    } else {
                                        childEntries.filterNot {
                                            it.name.startsWith(".")
                                        }
                                    }
                                    queue.addLast(visible to depth + 1)
                                }
                                    .onFailure {
                                        failures++
                                        Log.e(TAG, "Subfolder listing failed", it)
                                    }
                            }
                        }
                        if (audioEntries.size >= MAX_FOLDER_PLAY_TRACKS) break
                    }
                }
                if (audioEntries.isEmpty()) {
                    snackbar.showSnackbar(
                        if (failures > 0) playFolderFailedText else playFolderEmptyText,
                    )
                    return@launch
                }
                // Bounded-parallel tag reads: sequential SAF reads made
                // folder-play wait for every file before starting.
                val tracks = coroutineScope {
                    val gate = Semaphore(4)
                    audioEntries.map { entry ->
                        async { gate.withPermit { entryTrack(entry, level.rootUri) } }
                    }.awaitAll()
                }
                tracks.forEach { track ->
                    runCatching { repository.upsertExternal(track) }
                        .onFailure { Log.e(TAG, "External track upsert failed", it) }
                }
                controller.playQueue(tracks, 0)
                onTrackPlayed()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Folder play failed", e)
                snackbar.showSnackbar(playFolderFailedText)
            } finally {
                playingFolder = false
            }
        }
    }

    // ---- Multi-select (long-press an entry): batch play/queue/playlist/
    // delete. Selection is per-folder; navigating away clears it.
    var selectedUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var batchBusy by remember { mutableStateOf(false) }
    var showCreateFolder by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    val playlists by repository.observePlaylists()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    LaunchedEffect(level) { selectedUris = emptySet() }
    val selectionMode = selectedUris.isNotEmpty()
    BackHandler(enabled = selectionMode) { selectedUris = emptySet() }
    val selectedEntries = visibleEntries.filter { it.uri in selectedUris }
    val selectedAudio = selectedEntries.filter { it.isAudio() }

    val batchFailedText = stringResource(R.string.files_batch_failed)
    val deleteDoneText = stringResource(R.string.files_delete_done, 0)
    val deleteFailedText = stringResource(R.string.files_delete_failed)
    val folderCreatedText = stringResource(R.string.files_folder_created)
    val folderCreateFailedText =
        stringResource(R.string.files_folder_create_failed)
    val addedToQueueText = stringResource(R.string.files_added_to_queue, 0)
    val addedToPlaylistText =
        stringResource(R.string.files_added_to_playlist, 0)

    fun toggleSelection(entry: SafEntry) {
        selectedUris = toggleSelected(selectedUris, entry.uri)
    }

    /** Selected audio as library tracks (upserted), tag reads bounded. */
    suspend fun selectedTracks(root: String): List<Track> {
        val tracks = coroutineScope {
            val gate = Semaphore(4)
            selectedAudio.map { entry ->
                async { gate.withPermit { entryTrack(entry, root) } }
            }.awaitAll()
        }
        tracks.forEach { track ->
            runCatching { repository.upsertExternal(track) }
                .onFailure { Log.e(TAG, "Batch track upsert failed", it) }
        }
        return tracks
    }

    fun batchAction(root: String, action: suspend (List<Track>) -> Unit) {
        if (batchBusy || selectedAudio.isEmpty()) return
        batchBusy = true
        scope.launch {
            try {
                action(selectedTracks(root))
                selectedUris = emptySet()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Batch action failed", e)
                snackbar.showSnackbar(batchFailedText)
            } finally {
                batchBusy = false
            }
        }
    }

    fun deleteSelected() {
        if (batchBusy || selectedEntries.isEmpty()) return
        batchBusy = true
        val targets = selectedEntries
        scope.launch {
            var deleted = 0
            try {
                for (entry in targets) {
                    val ok = safLibrary.deleteDocument(entry.uri)
                        .getOrDefault(false)
                    if (ok) {
                        deleted++
                        // Drop the library row too, or the next scan
                        // resurrects a ghost until it prunes it.
                        libraryByUri[entry.uri]?.let { track ->
                            runCatching { repository.deleteTracks(listOf(track.id)) }
                        }
                    }
                }
                selectedUris = emptySet()
                reloadCounter++
                snackbar.showSnackbar(
                    if (deleted == targets.size) {
                        deleteDoneText.format(deleted)
                    } else {
                        deleteFailedText
                    },
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Batch delete failed", e)
                snackbar.showSnackbar(deleteFailedText)
            } finally {
                batchBusy = false
            }
        }
    }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (level != null) {
                    IconButton(onClick = {
                        if (selectionMode) {
                            selectedUris = emptySet()
                        } else {
                            stack = stack.dropLast(1)
                        }
                    }) {
                        Icon(
                            Icons.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.files_back),
                        )
                    }
                }
                Text(
                    text = level?.title ?: stringResource(R.string.files_title),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (level != null) {
                    IconButton(onClick = { showCreateFolder = true }) {
                        Icon(
                            Icons.Filled.CreateNewFolder,
                            contentDescription = stringResource(
                                R.string.files_create_folder,
                            ),
                        )
                    }
                    Box {
                        IconButton(onClick = { sortMenuOpen = true }) {
                            Icon(
                                Icons.AutoMirrored.Filled.Sort,
                                contentDescription = stringResource(
                                    R.string.files_sort,
                                ),
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuOpen,
                            onDismissRequest = { sortMenuOpen = false },
                        ) {
                            listOf(
                                FileBrowserSort.NAME to R.string.files_sort_name,
                                FileBrowserSort.MODIFIED to
                                    R.string.files_sort_modified,
                                FileBrowserSort.SIZE to R.string.files_sort_size,
                            ).forEach { (value, labelRes) ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(labelRes)) },
                                    onClick = {
                                        onFileSortChange(value, fileSortAscending)
                                        sortMenuOpen = false
                                    },
                                    trailingIcon = {
                                        if (value == fileSort) {
                                            Icon(
                                                Icons.Filled.PlayArrow,
                                                contentDescription = null,
                                            )
                                        }
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (fileSortAscending) {
                                                R.string.files_sort_descending
                                            } else {
                                                R.string.files_sort_ascending
                                            },
                                        ),
                                    )
                                },
                                onClick = {
                                    onFileSortChange(fileSort, !fileSortAscending)
                                    sortMenuOpen = false
                                },
                            )
                        }
                    }
                    IconButton(
                        onClick = { playCurrentFolder(level) },
                        enabled = !playingFolder,
                    ) {
                        if (playingFolder) {
                            CircularProgressIndicator(Modifier.size(20.dp))
                        } else {
                            Icon(
                                Icons.Filled.PlayArrow,
                                contentDescription = stringResource(
                                    R.string.files_play_folder,
                                ),
                            )
                        }
                    }
                }
            }
            CrackDivider()
            if (level != null && selectionMode) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            R.string.files_selected_count,
                            selectedEntries.size,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(
                        onClick = {
                            batchAction(level.rootUri) { tracks ->
                                controller.playQueue(tracks, 0)
                                onTrackPlayed()
                            }
                        },
                        enabled = !batchBusy && selectedAudio.isNotEmpty(),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Text(stringResource(R.string.files_select_play))
                    }
                    TextButton(
                        onClick = {
                            batchAction(level.rootUri) { tracks ->
                                controller.addAllToQueue(tracks)
                                snackbar.showSnackbar(
                                    addedToQueueText.format(tracks.size),
                                )
                            }
                        },
                        enabled = !batchBusy && selectedAudio.isNotEmpty(),
                    ) {
                        Icon(Icons.Filled.QueueMusic, contentDescription = null)
                        Text(stringResource(R.string.files_select_queue))
                    }
                    TextButton(
                        onClick = { showPlaylistPicker = true },
                        enabled = !batchBusy && selectedAudio.isNotEmpty(),
                    ) {
                        Icon(Icons.Filled.PlaylistAdd, contentDescription = null)
                        Text(stringResource(R.string.files_select_playlist))
                    }
                    TextButton(
                        onClick = { showDeleteConfirm = true },
                        enabled = !batchBusy,
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null)
                        Text(stringResource(R.string.files_select_delete))
                    }
                    IconButton(
                        onClick = { selectedUris = emptySet() },
                        enabled = !batchBusy,
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(
                                R.string.files_select_clear,
                            ),
                        )
                    }
                    if (batchBusy) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                    }
                }
            }
            Spacer(Modifier.size(12.dp))

            if (networkStore != null && level == null) {
                TabRow(selectedTabIndex = sourcesTab) {
                    Tab(
                        selected = sourcesTab == 0,
                        onClick = { sourcesTab = 0 },
                        text = { Text(stringResource(R.string.sources_tab_files)) },
                    )
                    Tab(
                        selected = sourcesTab == 1,
                        onClick = { sourcesTab = 1 },
                        text = { Text(stringResource(R.string.sources_tab_radio)) },
                    )
                    Tab(
                        selected = sourcesTab == 2,
                        onClick = { sourcesTab = 2 },
                        text = { Text(stringResource(R.string.sources_tab_network)) },
                    )
                }
                Spacer(Modifier.size(12.dp))
            }

            // Folder/tab navigation: directional slide+fade by
            // stack depth (tab order at roots), mirrored in RTL.
            val filesReducedMotion = rememberReducedMotion()
            val filesRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            AnimatedContent(
                targetState = Triple(stack.size, sourcesTab, level?.documentUri),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    if (filesReducedMotion) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else {
                        val forward = if (targetState.first != initialState.first) {
                            targetState.first > initialState.first
                        } else {
                            targetState.second > initialState.second
                        }
                        val dir = if (forward xor filesRtl) 1 else -1
                        (slideInHorizontally(tween(220)) { dir * it / 6 } +
                            fadeIn(tween(200))) togetherWith
                            (slideOutHorizontally(tween(220)) { -dir * it / 6 } +
                                fadeOut(tween(170)))
                    }
                },
                label = "filesFolder",
            ) { target ->
            // Retained for the exit frame when returning to roots.
            val shownLevel = level
            Column(Modifier.fillMaxSize()) {
            if (networkStore != null && target.first == 0 &&
                target.second == 1
            ) {
                RadioContent(
                    store = networkStore,
                    controller = controller,
                    timeoutMs = networkTimeoutMs,
                    userAgent = userAgent,
                    proxyProvider = proxyProvider,
                    showMessage = { message ->
                        scope.launch { snackbar.showSnackbar(message) }
                    },
                )
            } else if (networkStore != null && target.first == 0 &&
                target.second == 2
            ) {
                NetworkContent(
                    store = networkStore,
                    controller = controller,
                    repository = repository,
                    timeoutMs = networkTimeoutMs,
                    showHiddenFolders = showHiddenFolders,
                    skipShortTracksSeconds = skipShortTracksSeconds,
                    userAgent = userAgent,
                    proxyProvider = proxyProvider,
                    showMessage = { message ->
                        scope.launch { snackbar.showSnackbar(message) }
                    },
                )
            } else if (target.first == 0) {
                Button(onClick = { addFolderLauncher.launch(null) }) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.files_add_folder))
                }
                Spacer(Modifier.size(12.dp))
                if (roots.isEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        MaskDiscEmblem(Modifier.size(96.dp))
                        Spacer(Modifier.size(16.dp))
                        Text(
                            text = stringResource(R.string.files_no_roots),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                NavoraPullToRefresh(
                    isRefreshing = false,
                    onRefresh = { permissionRefresh++ },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(roots, key = { _, it -> it }) { _, root ->
                        val hasPermission = rootPermissions[root] ?: true
                        val count = rootCounts[root] ?: 0
                        Row(
                            animateItemUnlessReducedMotion(filesReducedMotion)
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline,
                                    RoundedCornerShape(6.dp),
                                )
                                .clickable {
                                    stack = listOf(
                                        BrowseLevel(root, null, rootDisplayName(root)),
                                    )
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Folder, contentDescription = null)
                            Spacer(Modifier.size(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = rootDisplayName(root),
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (hasPermission) {
                                        stringResource(R.string.files_root_tracks, count)
                                    } else {
                                        stringResource(R.string.files_permission_lost)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (hasPermission) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                )
                            }
                            if (scanningRoot == root) {
                                CircularProgressIndicator(Modifier.size(20.dp))
                            } else {
                                IconButton(onClick = { scan(root) }) {
                                    Icon(
                                        Icons.Filled.Refresh,
                                        contentDescription = stringResource(R.string.files_scan),
                                    )
                                }
                            }
                            IconButton(onClick = { onRemoveRoot(root) }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = stringResource(
                                        R.string.files_remove_root,
                                    ),
                                )
                            }
                        }
                    }
                }
                }
            } else {
                // Pull reloads the current folder listing from SAF.
                NavoraPullToRefresh(
                    isRefreshing = loading,
                    onRefresh = { reloadCounter++ },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                when {
                    loading && entries.isEmpty() ->
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    loadFailed -> LazyColumn(Modifier.fillMaxSize()) {
                        item {
                            Text(
                                text = stringResource(
                                    R.string.files_load_failed,
                                ),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                    visibleEntries.isEmpty() ->
                        LazyColumn(Modifier.fillMaxSize()) {
                            item {
                                Text(
                                    text = stringResource(
                                        R.string.files_empty_folder,
                                    ),
                                    style = MaterialTheme.typography
                                        .bodyLarge,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                )
                            }
                        }
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        itemsIndexed(visibleEntries, key = { _, it -> it.uri }) { _, entry ->
                            val selected = entry.uri in selectedUris
                            Row(
                                animateItemUnlessReducedMotion(filesReducedMotion)
                                    .fillMaxWidth()
                                    .background(
                                        if (selected) {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.background
                                        },
                                    )
                                    .combinedClickable(
                                        onClick = {
                                            when {
                                                selectionMode ->
                                                    toggleSelection(entry)
                                                entry.isDirectory ->
                                                    stack = stack + BrowseLevel(
                                                        shownLevel?.rootUri.orEmpty(),
                                                        entry.uri,
                                                        entry.name,
                                                    )
                                                entry.isAudio() ->
                                                    playEntry(entry, shownLevel?.rootUri.orEmpty())
                                            }
                                        },
                                        onLongClick = { toggleSelection(entry) },
                                    )
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (selectionMode) {
                                    Checkbox(
                                        checked = selected,
                                        onCheckedChange = {
                                            toggleSelection(entry)
                                        },
                                    )
                                }
                                Icon(
                                    if (entry.isDirectory) {
                                        Icons.Filled.Folder
                                    } else {
                                        Icons.Filled.AudioFile
                                    },
                                    contentDescription = null,
                                    tint = if (entry.isAudio() || entry.isDirectory) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                Spacer(Modifier.size(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = entry.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!entry.isDirectory &&
                                        (entry.sizeBytes > 0 ||
                                            entry.lastModifiedMs > 0)
                                    ) {
                                        Text(
                                            text = listOf(
                                                if (entry.sizeBytes > 0) {
                                                    formatSize(entry.sizeBytes)
                                                } else {
                                                    ""
                                                },
                                                if (entry.lastModifiedMs > 0) {
                                                    java.text.DateFormat
                                                        .getDateInstance()
                                                        .format(
                                                            java.util.Date(
                                                                entry.lastModifiedMs,
                                                            ),
                                                        )
                                                } else {
                                                    ""
                                                },
                                            ).filter { it.isNotEmpty() }
                                                .joinToString(" • "),
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (entry.isAudio()) {
                                    IconButton(onClick = {
                                        val known = libraryByUri[entry.uri]
                                        infoTrack = known ?: Track(
                                            id = -(entry.uri.hashCode().toLong() and
                                                0x7FFF_FFFFL) - 1,
                                            title = entry.name.substringBeforeLast('.'),
                                            artist = "",
                                            album = "",
                                            uri = entry.uri,
                                            sizeBytes = entry.sizeBytes,
                                            mimeType = entry.mimeType,
                                            source = TrackSource.SAF,
                                            sourceRoot = shownLevel?.rootUri.orEmpty(),
                                        )
                                    }) {
                                        Icon(
                                            Icons.Filled.Info,
                                            contentDescription = stringResource(
                                                R.string.files_info,
                                            ),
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
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    if (showCreateFolder && level != null) {
        var folderName by remember { mutableStateOf("") }
        NavoraDialog(
    onDismiss = { showCreateFolder = false },
    title = stringResource(R.string.files_create_folder),
    confirmText = stringResource(R.string.files_create),
    onConfirm = {
                            val name = folderName
                            showCreateFolder = false
                            scope.launch {
                                safLibrary.createDirectory(
                                    level.rootUri,
                                    level.documentUri,
                                    name,
                                ).onSuccess {
                                    reloadCounter++
                                    snackbar.showSnackbar(folderCreatedText)
                                }.onFailure { error ->
                                    Log.e(TAG, "Create folder failed", error)
                                    snackbar.showSnackbar(folderCreateFailedText)
                                }
                            }
                        },
    confirmEnabled = folderName.isNotBlank(),
    dismissText = stringResource(R.string.files_recent_cancel),
    onDismissButton = { showCreateFolder = false },
) {
OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text(stringResource(R.string.files_folder_name)) },
                    singleLine = true,
                )
}
    }

    if (showDeleteConfirm) {
        NavoraDialog(
    onDismiss = { showDeleteConfirm = false },
    title = stringResource(R.string.files_delete_confirm_title),
    confirmText = stringResource(R.string.files_select_delete),
    onConfirm = {
                        showDeleteConfirm = false
                        deleteSelected()
                    },
    dismissText = stringResource(R.string.files_recent_cancel),
    onDismissButton = { showDeleteConfirm = false },
) {
Text(
                    stringResource(
                        R.string.files_delete_confirm_text,
                        selectedEntries.size,
                    ),
                )
}
    }

    if (showPlaylistPicker && level != null) {
        var newPlaylistName by remember { mutableStateOf("") }
        NavoraDialog(
    onDismiss = { showPlaylistPicker = false },
    title = stringResource(R.string.files_select_playlist),
    dismissText = stringResource(R.string.files_recent_cancel),
    onDismissButton = { showPlaylistPicker = false },
) {
Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    playlists.filter { !it.isSmart }.forEach { playlist ->
                        TextButton(
                            onClick = {
                                showPlaylistPicker = false
                                batchAction(level.rootUri) { tracks ->
                                    repository.addToPlaylist(
                                        playlist.id,
                                        tracks.map { it.id },
                                    )
                                    snackbar.showSnackbar(
                                        addedToPlaylistText.format(tracks.size),
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                playlist.name,
                                Modifier.fillMaxWidth(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = {
                            Text(stringResource(R.string.files_playlist_name))
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        onClick = {
                            val name = newPlaylistName.trim()
                            showPlaylistPicker = false
                            batchAction(level.rootUri) { tracks ->
                                val playlistId = repository.createPlaylist(name)
                                repository.addToPlaylist(
                                    playlistId,
                                    tracks.map { it.id },
                                )
                                snackbar.showSnackbar(
                                    addedToPlaylistText.format(tracks.size),
                                )
                            }
                        },
                        enabled = newPlaylistName.isNotBlank(),
                    ) { Text(stringResource(R.string.files_new_playlist)) }
                }
}
    }

    infoTrack?.let { track ->
        FileInfoDialog(
            track = track,
            tagEditor = tagEditor,
            controller = controller,
            onDismiss = { infoTrack = null },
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
                        repository.updateTrackMetadata(updatedTrack)
                    }.onFailure {
                        Log.e(TAG, "Tag edit library update failed", it)
                        snackbar.showSnackbar(tagUpdateFailedText)
                    }
                    // Refresh queue snapshot + live media metadata so
                    // now-playing/mini/notification/widget/queue rows
                    // show the edit now, not the pre-edit snapshot.
                    controller.onTrackMetadataChanged(updatedTrack)
                    if (artworkChanged) {
                        withContext(Dispatchers.IO) {
                            runCatching { clearArtworkCache(context) }
                                .onFailure { Log.e(TAG, "Artwork cache clear failed", it) }
                        }
                    }
                }
            },
        )
    }
}

private fun rootDisplayName(rootUri: String): String {
    val decoded = runCatching { Uri.decode(rootUri) }.getOrDefault(rootUri)
    return decoded.substringAfterLast('/').substringAfterLast(':')
        .ifBlank { decoded }
}

internal fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
}

internal const val TAG = "FilesScreen"
private const val MAX_FOLDER_PLAY_TRACKS = 2_000
private const val MAX_FOLDER_PLAY_DEPTH = 10

/**
 * File-browser ordering (audit §3-10 displayed text / last modified, plus
 * size): folders always first, then the chosen field with natural
 * locale-aware names; unknown size/date (0) last in both directions and
 * name as the stable tiebreak. Pure so it is unit-testable.
 */
/** Multi-select toggle: pure so the selection logic is unit-testable. */
internal fun toggleSelected(selected: Set<String>, uri: String): Set<String> =
    if (uri in selected) selected - uri else selected + uri

internal fun sortSafEntries(
    entries: List<SafEntry>,
    sort: FileBrowserSort,
    ascending: Boolean,
    locale: java.util.Locale = java.util.Locale.getDefault(),
): List<SafEntry> {
    if (entries.size < 2) return entries
    val collator = NaturalText.collator(locale)
    val direction = if (ascending) 1 else -1
    fun nameCompare(a: SafEntry, b: SafEntry): Int = NaturalText.compare(
        NaturalText.sortKey(a.name),
        NaturalText.sortKey(b.name),
        collator,
    )
    fun numberCompare(a: Long, b: Long): Int = when {
        a <= 0 && b <= 0 -> 0
        a <= 0 -> 1
        b <= 0 -> -1
        else -> direction * a.compareTo(b)
    }
    return entries.sortedWith { a, b ->
        if (a.isDirectory != b.isDirectory) {
            if (a.isDirectory) -1 else 1
        } else {
            val primary = when (sort) {
                FileBrowserSort.NAME -> direction * nameCompare(a, b)
                FileBrowserSort.MODIFIED ->
                    numberCompare(a.lastModifiedMs, b.lastModifiedMs)
                FileBrowserSort.SIZE -> numberCompare(a.sizeBytes, b.sizeBytes)
            }
            if (primary != 0) {
                primary
            } else {
                val byName = nameCompare(a, b)
                if (byName != 0) byName else a.uri.compareTo(b.uri)
            }
        }
    }
}
