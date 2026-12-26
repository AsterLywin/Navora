package io.github.asterlywin.navora.feature.files

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.media.AudioTags
import io.github.asterlywin.navora.core.media.TagChanges
import io.github.asterlywin.navora.core.media.TagEditOutcome
import io.github.asterlywin.navora.core.media.TagEditor
import io.github.asterlywin.navora.core.model.FileBrowserSort
import io.github.asterlywin.navora.core.model.NaturalText
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.DiscEmblem
import io.github.asterlywin.navora.core.ui.MaskDiscEmblem
import io.github.asterlywin.navora.core.ui.NavoraPullToRefresh
import io.github.asterlywin.navora.core.ui.clearArtworkCache
import io.github.asterlywin.navora.core.ui.formatDuration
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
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
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    // Browse stack survives rotation (was plain remember: rotating in a
    // deep folder dumped the user back at the roots list).
    var stack by rememberSaveable(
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
    var sourcesTab by rememberSaveable { mutableStateOf(0) }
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

            if (networkStore != null && level == null && sourcesTab == 1) {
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
            } else if (networkStore != null && level == null && sourcesTab == 2) {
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
            } else if (level == null) {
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
                            Modifier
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
                                Modifier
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
                                                        level.rootUri,
                                                        entry.uri,
                                                        entry.name,
                                                    )
                                                entry.isAudio() ->
                                                    playEntry(entry, level.rootUri)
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
                                            sourceRoot = level.rootUri,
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
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    if (showCreateFolder && level != null) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFolder = false },
            title = { Text(stringResource(R.string.files_create_folder)) },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text(stringResource(R.string.files_folder_name)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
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
                    enabled = folderName.isNotBlank(),
                ) { Text(stringResource(R.string.files_create)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolder = false }) {
                    Text(stringResource(R.string.files_recent_cancel))
                }
            },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.files_delete_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.files_delete_confirm_text,
                        selectedEntries.size,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    deleteSelected()
                }) { Text(stringResource(R.string.files_select_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.files_recent_cancel))
                }
            },
        )
    }

    if (showPlaylistPicker && level != null) {
        var newPlaylistName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPlaylistPicker = false },
            title = { Text(stringResource(R.string.files_select_playlist)) },
            text = {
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
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showPlaylistPicker = false }) {
                    Text(stringResource(R.string.files_recent_cancel))
                }
            },
        )
    }

    infoTrack?.let { track ->
        FileInfoDialog(
            track = track,
            tagEditor = tagEditor,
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
                    runCatching {
                        repository.updateTrackMetadata(
                            track.copy(
                                title = tags.title.ifBlank { track.title },
                                artist = tags.artist,
                                album = tags.album,
                                albumArtist = tags.albumArtist.ifBlank { tags.artist },
                                genre = tags.genre.takeIf { it.isNotBlank() },
                                year = tags.year,
                                trackNumber = tags.trackNumber,
                                discNumber = tags.discNumber,
                                artworkUri = artworkUri,
                            ),
                        )
                    }.onFailure {
                        Log.e(TAG, "Tag edit library update failed", it)
                        snackbar.showSnackbar(tagUpdateFailedText)
                    }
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

/**
 * File information with tag / lyrics / file tabs, AIMP-style. Only fields the
 * user actually changed are written; existing title/artist are never touched
 * unless the user edits them in this form.
 */
@Composable
fun FileInfoDialog(
    track: Track,
    tagEditor: TagEditor,
    onDismiss: () -> Unit,
    onEdited: (AudioTags, Boolean) -> Unit = { _, _ -> },
    /**
     * Custom album/artist thumbnail (audit 18): (forArtist, imageUri)
     * with null uri resetting to the scanned cover. Null hides the
     * buttons (host without a repository).
     */
    onSetGroupArtwork: ((Boolean, String?) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tags by remember(track.uri) { mutableStateOf<AudioTags?>(null) }
    var loadFailed by remember(track.uri) { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    var title by remember(track.uri) { mutableStateOf("") }
    var artist by remember(track.uri) { mutableStateOf("") }
    var album by remember(track.uri) { mutableStateOf("") }
    var albumArtist by remember(track.uri) { mutableStateOf("") }
    var genre by remember(track.uri) { mutableStateOf("") }
    var composer by remember(track.uri) { mutableStateOf("") }
    var lyricist by remember(track.uri) { mutableStateOf("") }
    var year by remember(track.uri) { mutableStateOf("") }
    var trackNumber by remember(track.uri) { mutableStateOf("") }
    var discNumber by remember(track.uri) { mutableStateOf("") }
    var lyrics by remember(track.uri) { mutableStateOf("") }
    var newArtwork by remember(track.uri) { mutableStateOf<ByteArray?>(null) }
    var newArtworkMime by remember(track.uri) { mutableStateOf<String?>(null) }
    var removeArtwork by remember(track.uri) { mutableStateOf(false) }

    val savedText = stringResource(R.string.info_saved)
    val unsupportedText = stringResource(R.string.info_unsupported)
    val readOnlyText = stringResource(R.string.info_read_only)
    val tooLargeText = stringResource(R.string.info_too_large)
    val permissionText = stringResource(R.string.info_permission_lost)
    val failedText = stringResource(R.string.info_save_failed)

    LaunchedEffect(track.uri) {
        val loaded = tagEditor.readTags(Uri.parse(track.uri))
        if (loaded == null) {
            loadFailed = true
        } else {
            tags = loaded
            title = loaded.title
            artist = loaded.artist
            album = loaded.album
            albumArtist = loaded.albumArtist
            genre = loaded.genre
            composer = loaded.composer
            lyricist = loaded.lyricist
            year = if (loaded.year > 0) loaded.year.toString() else ""
            trackNumber = if (loaded.trackNumber > 0) loaded.trackNumber.toString() else ""
            discNumber = if (loaded.discNumber > 0) loaded.discNumber.toString() else ""
            lyrics = loaded.lyrics
        }
    }

    val coverTooLargeText = stringResource(R.string.tag_cover_too_large)
    val coverFailedText = stringResource(R.string.tag_cover_failed)
    val coverLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                // Stream with a hard cap: abort as soon as the image passes
                // 8 MB instead of reading a huge file whole into memory.
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val output = ByteArrayOutputStream()
                            val buffer = ByteArray(64 * 1024)
                            var total = 0
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                total += read
                                if (total > MAX_COVER_BYTES) {
                                    error("cover too large")
                                }
                                output.write(buffer, 0, read)
                            }
                            output.toByteArray()
                        } ?: error("cover unreadable")
                    }
                }
                result.onSuccess { bytes ->
                    newArtwork = bytes
                    newArtworkMime = runCatching {
                        context.contentResolver.getType(uri)
                    }.onFailure {
                        Log.e(TAG, "Cover mime lookup failed", it)
                    }.getOrNull() ?: "image/jpeg"
                    removeArtwork = false
                }.onFailure { error ->
                    Log.e(TAG, "Cover pick failed", error)
                    message = if (error.message == "cover too large") {
                        coverTooLargeText
                    } else {
                        coverFailedText
                    }
                }
            }
        }
    }

    fun save() {
        val original = tags ?: return
        // Only changed fields go into TagChanges; null = leave untouched.
        fun changed(new: String, old: String): String? =
            new.trim().takeIf { it != old }
        val changes = TagChanges(
            title = changed(title, original.title),
            artist = changed(artist, original.artist),
            album = changed(album, original.album),
            albumArtist = changed(albumArtist, original.albumArtist),
            genre = changed(genre, original.genre),
            composer = changed(composer, original.composer),
            lyricist = changed(lyricist, original.lyricist),
            year = year.trim().toIntOrNull()?.takeIf { it != original.year }
                ?: if (year.isBlank() && original.year != 0) 0 else null,
            trackNumber = trackNumber.trim().toIntOrNull()
                ?.takeIf { it != original.trackNumber }
                ?: if (trackNumber.isBlank() && original.trackNumber != 0) 0 else null,
            discNumber = discNumber.trim().toIntOrNull()
                ?.takeIf { it != original.discNumber }
                ?: if (discNumber.isBlank() && original.discNumber != 0) 0 else null,
            lyrics = lyrics.takeIf { it != original.lyrics },
            artwork = newArtwork,
            artworkMimeType = newArtworkMime,
            removeArtwork = removeArtwork,
        )
        saving = true
        message = null
        scope.launch {
            when (val outcome = tagEditor.editTags(Uri.parse(track.uri), changes)) {
                is TagEditOutcome.Success -> {
                    val artworkChanged = newArtwork != null || removeArtwork
                    tags = outcome.tags
                    newArtwork = null
                    removeArtwork = false
                    message = savedText
                    onEdited(outcome.tags, artworkChanged)
                }
                is TagEditOutcome.Unsupported -> message = unsupportedText
                TagEditOutcome.ReadOnly -> message = readOnlyText
                TagEditOutcome.TooLarge -> message = tooLargeText
                TagEditOutcome.PermissionLost -> message = permissionText
                is TagEditOutcome.Failed -> {
                    Log.e(TAG, "Tag edit failed: ${outcome.reason}")
                    message = failedText
                }
            }
            saving = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.info_title)) },
        text = {
            Column {
                TabRow(selectedTabIndex = tab) {
                    Tab(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        text = { Text(stringResource(R.string.info_tab_tags)) },
                    )
                    Tab(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        text = { Text(stringResource(R.string.info_tab_lyrics)) },
                    )
                    Tab(
                        selected = tab == 2,
                        onClick = { tab = 2 },
                        text = { Text(stringResource(R.string.info_tab_file)) },
                    )
                }
                Spacer(Modifier.size(12.dp))
                when {
                    loadFailed -> Text(
                        text = stringResource(R.string.info_read_failed),
                        color = MaterialTheme.colorScheme.error,
                    )
                    tags == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                        Spacer(Modifier.size(12.dp))
                        Text(stringResource(R.string.info_loading))
                    }
                    tab == 0 -> Column(
                        Modifier
                            // Fixed 420dp overflowed short landscape
                            // screens (title+tabs+buttons on top).
                            .heightIn(
                                max = minOf(
                                    420.dp,
                                    (LocalConfiguration.current.screenHeightDp * 0.5f).dp,
                                ),
                            )
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (track.cueStartMs > 0 || track.cueEndMs > 0) {
                            Text(
                                text = stringResource(R.string.tag_cue_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        CoverEditor(
                            artwork = newArtwork ?: if (removeArtwork) null else tags?.artwork,
                            artworkMimeType = newArtworkMime
                                ?: tags?.artworkMimeType,
                            onChange = { coverLauncher.launch("image/*") },
                            onRemove = {
                                removeArtwork = true
                                newArtwork = null
                            },
                            onMessage = { message = it },
                            onSetGroupArtwork = onSetGroupArtwork,
                        )
                        TagField(R.string.tag_title, title) { title = it }
                        TagField(R.string.tag_artist, artist) { artist = it }
                        TagField(R.string.tag_album, album) { album = it }
                        TagField(R.string.tag_album_artist, albumArtist) { albumArtist = it }
                        TagField(R.string.tag_genre, genre) { genre = it }
                        TagField(R.string.tag_composer, composer) { composer = it }
                        TagField(R.string.tag_lyricist, lyricist) { lyricist = it }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.weight(1f)) {
                                TagField(R.string.tag_year, year) { year = it }
                            }
                            Box(Modifier.weight(1f)) {
                                TagField(R.string.tag_track, trackNumber) { trackNumber = it }
                            }
                            Box(Modifier.weight(1f)) {
                                TagField(R.string.tag_disc, discNumber) { discNumber = it }
                            }
                        }
                    }
                    tab == 1 -> OutlinedTextField(
                        value = lyrics,
                        onValueChange = { lyrics = it },
                        label = { Text(stringResource(R.string.tag_lyrics_hint)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(
                                min = minOf(
                                    240.dp,
                                    (LocalConfiguration.current.screenHeightDp * 0.35f).dp,
                                ),
                                max = minOf(
                                    420.dp,
                                    (LocalConfiguration.current.screenHeightDp * 0.5f).dp,
                                ),
                            ),
                    )
                    else -> Column(
                        Modifier
                            .heightIn(
                                max = minOf(
                                    420.dp,
                                    (LocalConfiguration.current.screenHeightDp * 0.5f).dp,
                                ),
                            )
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        InfoRow(R.string.file_name, track.title)
                        InfoRow(R.string.file_path, Uri.decode(track.uri))
                        if (track.sizeBytes > 0) {
                            InfoRow(R.string.file_size, formatSize(track.sizeBytes))
                        }
                        InfoRow(
                            R.string.file_format,
                            tags?.format?.name ?: track.mimeType ?: "",
                        )
                        if (track.durationMs > 0) {
                            InfoRow(R.string.file_duration, formatDuration(track.durationMs))
                        }
                        if ((tags?.bitrateKbps ?: 0) > 0) {
                            InfoRow(
                                R.string.file_bitrate,
                                stringResource(
                                    R.string.file_bitrate_value,
                                    tags?.bitrateKbps ?: 0,
                                ),
                            )
                        }
                        if ((tags?.sampleRateHz ?: 0) > 0) {
                            InfoRow(
                                R.string.file_sample_rate,
                                stringResource(
                                    R.string.file_sample_rate_value,
                                    tags?.sampleRateHz ?: 0,
                                ),
                            )
                        }
                        if ((tags?.bitDepth ?: 0) > 0) {
                            InfoRow(
                                R.string.file_bit_depth,
                                stringResource(
                                    R.string.file_bit_depth_value,
                                    tags?.bitDepth ?: 0,
                                ),
                            )
                        }
                        if ((tags?.channels ?: 0) > 0) {
                            InfoRow(
                                R.string.file_channels,
                                (tags?.channels ?: 0).toString(),
                            )
                        }
                        InfoRow(
                            R.string.file_editable,
                            stringResource(
                                if (tags?.editable == true) {
                                    R.string.file_editable_yes
                                } else {
                                    R.string.file_editable_no
                                },
                            ),
                        )
                    }
                }
                if (tags != null && tags?.editable != true) {
                    Spacer(Modifier.size(12.dp))
                    Text(
                        text = stringResource(R.string.info_not_editable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                message?.let {
                    Spacer(Modifier.size(12.dp))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        confirmButton = {
            // Disabled upfront for formats whose tags cannot be written
            // safely (audit 11), not only after a failed attempt.
            Button(
                onClick = { save() },
                enabled = tags?.editable == true && !saving,
            ) {
                if (saving) {
                    CircularProgressIndicator(Modifier.size(16.dp))
                    Spacer(Modifier.size(8.dp))
                }
                Text(stringResource(R.string.info_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.info_close))
            }
        },
    )
}

@Composable
private fun CoverEditor(
    artwork: ByteArray?,
    artworkMimeType: String?,
    onChange: () -> Unit,
    onRemove: () -> Unit,
    onMessage: (String) -> Unit,
    onSetGroupArtwork: ((Boolean, String?) -> Unit)?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedMessage = stringResource(R.string.tag_cover_saved)
    val copiedMessage = stringResource(R.string.tag_cover_copied)
    val failedMessage = stringResource(R.string.tag_cover_save_failed)
    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        val bytes = artwork
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri, "wt")
                        ?.use { it.write(bytes) } != null
                }.getOrDefault(false)
            }
            onMessage(if (ok) savedMessage else failedMessage)
        }
    }
    var groupForArtist by remember { mutableStateOf(false) }
    val groupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        onSetGroupArtwork?.invoke(groupForArtist, uri.toString())
    }
    Column {
        Text(
            text = stringResource(R.string.tag_cover),
            style = MaterialTheme.typography.labelLarge,
        )
        Spacer(Modifier.size(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val bitmap = remember(artwork) {
                artwork?.let {
                    runCatching {
                        BitmapFactory.decodeByteArray(it, 0, it.size)
                    }.getOrNull()
                }
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.tag_cover),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(8.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.tag_no_cover),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            Spacer(Modifier.size(12.dp))
            Column {
                TextButton(onClick = onChange) {
                    Text(stringResource(R.string.tag_change_cover))
                }
                if (artwork != null) {
                    TextButton(onClick = onRemove) {
                        Text(stringResource(R.string.tag_remove_cover))
                    }
                }
            }
        }
        if (artwork != null) {
            // Save cover to a file / copy it to the clipboard (audit 18).
            Row {
                TextButton(onClick = {
                    val ext = when (artworkMimeType?.lowercase()) {
                        "image/png" -> "png"
                        "image/webp" -> "webp"
                        else -> "jpg"
                    }
                    saveLauncher.launch("cover.$ext")
                }) {
                    Text(stringResource(R.string.tag_save_cover))
                }
                TextButton(onClick = {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching {
                                val ext = when (artworkMimeType?.lowercase()) {
                                    "image/png" -> "png"
                                    "image/webp" -> "webp"
                                    else -> "jpg"
                                }
                                val dir = File(context.cacheDir, "covers")
                                    .apply { mkdirs() }
                                val file = File(
                                    dir,
                                    "cover-" + artwork.contentHashCode()
                                        .toString(16) + "." + ext,
                                )
                                file.writeBytes(artwork)
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    context.packageName + ".fileprovider",
                                    file,
                                )
                                val clipboard = context.getSystemService(
                                    Context.CLIPBOARD_SERVICE,
                                ) as ClipboardManager
                                clipboard.setPrimaryClip(
                                    ClipData.newUri(
                                        context.contentResolver,
                                        "cover",
                                        uri,
                                    ),
                                )
                                true
                            }.getOrDefault(false)
                        }
                        onMessage(if (ok) copiedMessage else failedMessage)
                    }
                }) {
                    Text(stringResource(R.string.tag_copy_cover))
                }
            }
        }
        if (onSetGroupArtwork != null) {
            // Custom album/artist thumbnail (audit 18): applies to every
            // track of the album/artist and survives rescans.
            Row {
                TextButton(onClick = {
                    groupForArtist = false
                    groupLauncher.launch("image/*")
                }) {
                    Text(stringResource(R.string.tag_album_cover))
                }
                TextButton(onClick = {
                    groupForArtist = true
                    groupLauncher.launch("image/*")
                }) {
                    Text(stringResource(R.string.tag_artist_cover))
                }
            }
            TextButton(onClick = {
                onSetGroupArtwork(false, null)
                onSetGroupArtwork(true, null)
            }) {
                Text(stringResource(R.string.tag_reset_group_covers))
            }
        }
    }
}

@Composable
private fun TagField(labelRes: Int, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(labelRes)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun InfoRow(labelRes: Int, value: String) {
    Column {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private const val TAG = "FilesScreen"
private const val MAX_COVER_BYTES = 8 * 1024 * 1024
private const val MAX_FOLDER_PLAY_TRACKS = 2_000
private const val MAX_FOLDER_PLAY_DEPTH = 10
private const val MAX_ARTWORK_PX = 1600

/** Decodes [bytes] sampled so neither side exceeds [MAX_ARTWORK_PX]. */
private fun decodeSampledArtwork(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sampleSize = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > MAX_ARTWORK_PX) {
        sampleSize *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

/**
 * Writes embedded artwork to a downsampled cache file and returns its file://
 * URI (Coil cannot load raw tag bytes). Call off the main thread.
 */
private fun writeArtworkCacheFile(
    context: Context,
    bytes: ByteArray,
    keySeed: String,
): String? = runCatching {
    val dir = File(context.cacheDir, "artwork").apply { mkdirs() }
    val name = "cover-" + (keySeed.hashCode().toLong() and 0xFFFF_FFFFL) +
        "-" + bytes.size + "-" + bytes.contentHashCode() + "-1600.jpg"
    val file = File(dir, name)
    if (file.exists() && file.length() > 0) {
        return@runCatching Uri.fromFile(file).toString()
    }
    val bitmap = decodeSampledArtwork(bytes) ?: return@runCatching null
    FileOutputStream(file).use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
    }
    Uri.fromFile(file).toString()
}.onFailure { Log.e(TAG, "Artwork cache write failed", it) }.getOrNull()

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
