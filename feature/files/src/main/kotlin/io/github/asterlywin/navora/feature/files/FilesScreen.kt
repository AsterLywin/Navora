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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import io.github.asterlywin.navora.core.media.MusicBrainz
import io.github.asterlywin.navora.core.media.MusicBrainzClient
import io.github.asterlywin.navora.core.media.MusicBrainzResult
import io.github.asterlywin.navora.core.media.TagField
import io.github.asterlywin.navora.core.media.TagSuggestion
import io.github.asterlywin.navora.core.media.CoverArtClient
import io.github.asterlywin.navora.core.media.CoverCandidate
import io.github.asterlywin.navora.core.media.CoverSearchResult
import io.github.asterlywin.navora.core.media.YoutubeThumbnail
import io.github.asterlywin.navora.core.model.FileBrowserSort
import io.github.asterlywin.navora.core.model.NaturalText
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.core.ui.Artwork
import io.github.asterlywin.navora.core.ui.animateItemUnlessReducedMotion
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import io.github.asterlywin.navora.core.ui.ArtworkPlaceholder
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.DiscEmblem
import io.github.asterlywin.navora.core.ui.MaskDiscEmblem
import io.github.asterlywin.navora.core.ui.NavoraPullToRefresh
import io.github.asterlywin.navora.core.ui.clearArtworkCache
import io.github.asterlywin.navora.core.ui.formatDuration
import io.github.asterlywin.navora.core.ui.rememberTagEditWithConsent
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
    /** Deep link: sources tab to show (0 files, 1 radio, 2 network). */
    requestedSourcesTab: Int = 0,
    /** Bump to re-apply [requestedSourcesTab] (drawer Radio entry). */
    sourcesTabRequestNonce: Int = 0,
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

/**
 * Track information page (the reference player layout): cover + stream facts, icon rows
 * for the tags, file path at the bottom; the pencil switches the rows
 * to outlined labeled fields and the save icon writes them through
 * [TagEditor]. Only fields the user actually changed are written;
 * existing title/artist are never touched unless edited here. The
 * extra tag fields the old tabbed dialog had (composer, lyricist,
 * disc, lyrics, cover actions) stay reachable in edit mode.
 */
@Composable
fun FileInfoDialog(
    track: Track,
    tagEditor: TagEditor,
    onDismiss: () -> Unit,
    /** Guards playback when the edited file is the playing track. */
    controller: PlaybackController? = null,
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
    var editing by rememberSaveable(track.uri) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    // Online lookup for empty fields: explicit tap only, suggestions
    // fill the editor fields; nothing is written until save().
    var onlineSearching by remember(track.uri) { mutableStateOf(false) }
    var onlineSuggestions by remember(track.uri) {
        mutableStateOf<List<TagSuggestion>>(emptyList())
    }
    var onlineAlternatives by remember(track.uri) {
        mutableStateOf<List<TagSuggestion>>(emptyList())
    }

    var title by remember(track.uri) { mutableStateOf(track.title) }
    var artist by remember(track.uri) { mutableStateOf(track.artist) }
    var album by remember(track.uri) { mutableStateOf(track.album) }
    var albumArtist by remember(track.uri) { mutableStateOf(track.albumArtist) }
    var genre by remember(track.uri) { mutableStateOf(track.genre.orEmpty()) }
    var composer by remember(track.uri) { mutableStateOf("") }
    var lyricist by remember(track.uri) { mutableStateOf("") }
    var year by remember(track.uri) {
        mutableStateOf(if (track.year > 0) track.year.toString() else "")
    }
    var trackNumber by remember(track.uri) {
        mutableStateOf(
            if (track.trackNumber > 0) track.trackNumber.toString() else "",
        )
    }
    var discNumber by remember(track.uri) {
        mutableStateOf(
            if (track.discNumber > 0) track.discNumber.toString() else "",
        )
    }
    var lyrics by remember(track.uri) { mutableStateOf("") }
    var newArtwork by remember(track.uri) { mutableStateOf<ByteArray?>(null) }
    var newArtworkMime by remember(track.uri) { mutableStateOf<String?>(null) }
    var removeArtwork by remember(track.uri) { mutableStateOf(false) }

    val savedText = stringResource(R.string.info_saved)
    val unsupportedText = stringResource(R.string.info_unsupported)
    val readOnlyText = stringResource(R.string.info_read_only)
    val tooLargeText = stringResource(R.string.info_too_large)
    val permissionText = stringResource(R.string.info_permission_lost)
    val consentDeniedText = stringResource(R.string.info_consent_denied)
    val failedText = stringResource(R.string.info_save_failed)
    val invalidNumberText = stringResource(R.string.info_invalid_number)
    // Tag saves go through the MediaStore write-consent flow (system
    // dialog + automatic retry) instead of failing ReadOnly.
    val consentEditor = rememberTagEditWithConsent(tagEditor)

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
        // A non-blank invalid year/track/disc aborts the whole save:
        // it used to fall through as "unchanged" and report success
        // while silently dropping the edit (and saving the rest).
        if (!isValidTagNumber(year) || !isValidTagNumber(trackNumber) ||
            !isValidTagNumber(discNumber)
        ) {
            message = invalidNumberText
            return
        }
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
            year = tagNumberChange(year, original.year),
            trackNumber = tagNumberChange(trackNumber, original.trackNumber),
            discNumber = tagNumberChange(discNumber, original.discNumber),
            lyrics = lyrics.takeIf { it != original.lyrics },
            artwork = newArtwork,
            artworkMimeType = newArtworkMime,
            removeArtwork = removeArtwork,
        )
        saving = true
        message = null
        scope.launch {
            when (
                val outcome = consentEditor.edit(
                    Uri.parse(track.uri),
                    changes,
                    onRewriteStarted = {
                        controller?.onTrackFileRewriteStarted(track.id)
                    },
                    onRewriteFinished = { rewritten ->
                        controller?.onTrackFileRewriteFinished(track.id, rewritten)
                    },
                )
            ) {
                is TagEditOutcome.Success -> {
                    val artworkChanged = newArtwork != null || removeArtwork
                    tags = outcome.tags
                    newArtwork = null
                    removeArtwork = false
                    message = savedText
                    editing = false
                    onEdited(outcome.tags, artworkChanged)
                }
                is TagEditOutcome.Unsupported -> message = unsupportedText
                TagEditOutcome.ReadOnly -> message = readOnlyText
                TagEditOutcome.TooLarge -> message = tooLargeText
                TagEditOutcome.PermissionLost -> message = permissionText
                TagEditOutcome.ConsentDenied -> message = consentDeniedText
                is TagEditOutcome.NeedsConsent -> message = consentDeniedText
                is TagEditOutcome.Failed -> {
                    Log.e(TAG, "Tag edit failed: ${outcome.reason}")
                    message = failedText
                }
            }
            saving = false
        }
    }

    val locale = LocalConfiguration.current.locales[0]
    val fileName = track.fileName.ifBlank {
        Uri.decode(track.uri).substringAfterLast('/')
    }
    val filePath = when {
        track.folderPath.isNotBlank() && track.fileName.isNotBlank() ->
            track.folderPath.trimEnd('/') + "/" + track.fileName
        else -> Uri.decode(track.uri)
    }
    val formatName = track.fileName.substringAfterLast('.', "")
        .takeIf { it.isNotBlank() }?.uppercase()
        ?: tags?.format?.name?.substringBefore('_')
        ?: track.mimeType?.substringAfter('/')?.uppercase().orEmpty()
    val streamLine = listOfNotNull(
        (tags?.sampleRateHz ?: 0).takeIf { it > 0 }?.let { hz ->
            if (hz % 1000 == 0) "${hz / 1000} kHz"
            else "%.1f kHz".format(java.util.Locale.US, hz / 1000.0)
        },
        (tags?.bitrateKbps ?: 0).takeIf { it > 0 }?.let { "$it kbps" },
        when (tags?.channels ?: 0) {
            1 -> stringResource(R.string.info_mono)
            2 -> stringResource(R.string.info_stereo)
            in 3..Int.MAX_VALUE -> stringResource(
                R.string.info_channels_value, tags?.channels ?: 0,
            )
            else -> null
        },
        (tags?.bitDepth ?: 0).takeIf { it > 0 }?.let {
            stringResource(R.string.file_bit_depth_value, it)
        },
    )
    val streamLineText = trackStreamLine(streamLine, locale.language)
    val lastPlayedText = if (track.lastPlayedAtMs > 0) {
        stringResource(
            R.string.info_last_played,
            java.text.DateFormat.getDateTimeInstance(
                java.text.DateFormat.MEDIUM,
                java.text.DateFormat.SHORT,
                locale,
            ).format(java.util.Date(track.lastPlayedAtMs)),
        )
    } else {
        stringResource(R.string.info_never_played)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                Modifier.fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                // Top bar, physical order like the reference: back at
                // the left, title + file name, pencil/save at the right.
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Ltr,
                ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.files_back),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.info_track_title),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = fileName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (editing) {
                        IconButton(
                            onClick = { save() },
                            enabled = tags?.editable == true && !saving,
                        ) {
                            if (saving) {
                                CircularProgressIndicator(Modifier.size(22.dp))
                            } else {
                                Icon(
                                    Icons.Filled.Save,
                                    contentDescription = stringResource(
                                        R.string.info_save,
                                    ),
                                )
                            }
                        }
                    } else {
                        IconButton(
                            onClick = { editing = true },
                            enabled = tags?.editable == true,
                        ) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = stringResource(
                                    R.string.info_edit,
                                ),
                                tint = if (tags?.editable == true) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                        .copy(alpha = 0.4f)
                                },
                            )
                        }
                    }
                }
                }
                Column(
                    Modifier.weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                ) {
                    // Cover + facts.
                    Row(Modifier.fillMaxWidth()) {
                        val coverBytes = newArtwork
                            ?: if (removeArtwork) null else tags?.artwork
                        // Sampled (<=512px) decode off the main thread:
                        // a full-size embedded cover decoded in
                        // composition janked opening this sheet.
                        val coverBitmap by produceState<Bitmap?>(
                            initialValue = null,
                            coverBytes,
                        ) {
                            value = coverBytes?.let { bytes ->
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        decodeSampledArtwork(bytes, 512)
                                    }.getOrNull()
                                }
                            }
                        }
                        val shownCover = coverBitmap
                        if (shownCover != null) {
                            Image(
                                bitmap = shownCover.asImageBitmap(),
                                contentDescription = stringResource(R.string.tag_cover),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth(0.38f)
                                    .aspectRatio(1f)
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline,
                                    ),
                            )
                        } else {
                            Artwork(
                                artworkUri = if (removeArtwork) {
                                    null
                                } else {
                                    track.artworkUri
                                },
                                contentDescription = stringResource(R.string.tag_cover),
                                modifier = Modifier
                                    .fillMaxWidth(0.38f)
                                    .aspectRatio(1f),
                                placeholder = ArtworkPlaceholder.MaskDisc,
                                requestSizePx = 512,
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = localizeInfoDigits(
                                    formatDuration(
                                        track.durationMs.takeIf { it > 0 }
                                            ?: tags?.durationMs ?: 0L,
                                    ),
                                    locale.language,
                                ),
                                fontSize = 24.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (streamLineText.isNotBlank()) {
                                Text(
                                    text = streamLineText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                )
                            }
                            if (track.sizeBytes > 0) {
                                Text(
                                    text = formatSize(track.sizeBytes),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                )
                            }
                            if (formatName.isNotBlank()) {
                                Text(
                                    text = formatName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = stringResource(
                                    R.string.info_play_count,
                                    java.text.NumberFormat
                                        .getInstance(locale)
                                        .format(track.playCount),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = lastPlayedText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    if (loadFailed) {
                        Text(
                            text = stringResource(R.string.info_read_failed),
                            color = MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.height(12.dp))
                    } else if (tags == null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(R.string.info_loading))
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (track.cueStartMs > 0 || track.cueEndMs > 0) {
                        Text(
                            text = stringResource(R.string.tag_cue_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    // Icon rows (view) / outlined labeled fields (edit),
                    // physical LTR like the reference: icon at the left.
                    CompositionLocalProvider(
                        LocalLayoutDirection provides LayoutDirection.Ltr,
                    ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(
                            if (editing) 14.dp else 4.dp,
                        ),
                    ) {
                        TrackInfoField(
                            icon = Icons.Filled.TextFields,
                            labelRes = R.string.tag_title,
                            value = title,
                            editing = editing,
                        ) { title = it }
                        TrackInfoField(
                            icon = Icons.Filled.Person,
                            labelRes = R.string.tag_artist,
                            value = artist,
                            editing = editing,
                        ) { artist = it }
                        TrackInfoField(
                            icon = Icons.Filled.Album,
                            labelRes = R.string.tag_album,
                            value = album,
                            editing = editing,
                        ) { album = it }
                        TrackInfoField(
                            icon = Icons.Filled.People,
                            labelRes = R.string.tag_album_artist,
                            value = albumArtist,
                            editing = editing,
                        ) { albumArtist = it }
                        TrackInfoField(
                            icon = Icons.Filled.MusicNote,
                            labelRes = R.string.tag_genre,
                            value = genre,
                            editing = editing,
                        ) { genre = it }
                        TrackInfoField(
                            icon = Icons.Filled.CalendarMonth,
                            labelRes = R.string.tag_year,
                            value = year,
                            editing = editing,
                            numeric = true,
                            errorText = if (editing && !isValidTagNumber(year)) {
                                stringResource(R.string.info_invalid_number_field)
                            } else {
                                null
                            },
                        ) { year = it }
                        TrackInfoField(
                            icon = Icons.Filled.Tag,
                            labelRes = R.string.tag_track,
                            value = trackNumber,
                            editing = editing,
                            numeric = true,
                            errorText = if (editing &&
                                !isValidTagNumber(trackNumber)
                            ) {
                                stringResource(R.string.info_invalid_number_field)
                            } else {
                                null
                            },
                        ) { trackNumber = it }
                        // Extra fields from the old tabbed dialog stay
                        // reachable: shown in edit mode, and in view
                        // mode whenever they carry a value.
                        if (editing || composer.isNotBlank()) {
                            TrackInfoField(
                                icon = Icons.Filled.Person,
                                labelRes = R.string.tag_composer,
                                value = composer,
                                editing = editing,
                            ) { composer = it }
                        }
                        if (editing || lyricist.isNotBlank()) {
                            TrackInfoField(
                                icon = Icons.Filled.TextFields,
                                labelRes = R.string.tag_lyricist,
                                value = lyricist,
                                editing = editing,
                            ) { lyricist = it }
                        }
                        if (editing || discNumber.isNotBlank()) {
                            TrackInfoField(
                                icon = Icons.Filled.Album,
                                labelRes = R.string.tag_disc,
                                value = discNumber,
                                editing = editing,
                                numeric = true,
                                errorText = if (editing &&
                                    !isValidTagNumber(discNumber)
                                ) {
                                    stringResource(
                                        R.string.info_invalid_number_field,
                                    )
                                } else {
                                    null
                                },
                            ) { discNumber = it }
                        }
                    }
                    }
                    // Online lookup sits by the (empty) rows: offered
                    // only when a target field is empty and title +
                    // artist are known. Tap-only network.
                    val emptyTagFields = buildSet {
                        if (album.isBlank()) add(TagField.ALBUM)
                        if (albumArtist.isBlank()) add(TagField.ALBUM_ARTIST)
                        if (genre.isBlank()) add(TagField.GENRE)
                        if (year.isBlank()) add(TagField.YEAR)
                        if (trackNumber.isBlank()) add(TagField.TRACK_NUMBER)
                        if (discNumber.isBlank()) add(TagField.DISC_NUMBER)
                    }
                    if (tags?.editable == true &&
                        emptyTagFields.isNotEmpty() &&
                        title.isNotBlank() && artist.isNotBlank()
                    ) {
                        val noMatchText = stringResource(
                            R.string.info_online_no_match,
                        )
                        val offlineText = stringResource(
                            R.string.info_online_offline,
                        )
                        val rateText = stringResource(
                            R.string.info_online_rate_limited,
                        )
                        val failedOnlineText = stringResource(
                            R.string.info_online_failed,
                        )
                        val appliedText = stringResource(
                            R.string.info_online_applied,
                        )
                        fun applySuggestions(
                            accepted: List<TagSuggestion>,
                        ) {
                            val updated = MusicBrainz.applyAccepted(
                                mapOf(
                                    TagField.ALBUM to album,
                                    TagField.ALBUM_ARTIST to albumArtist,
                                    TagField.GENRE to genre,
                                    TagField.YEAR to year,
                                    TagField.TRACK_NUMBER to trackNumber,
                                    TagField.DISC_NUMBER to discNumber,
                                ),
                                accepted,
                            )
                            album = updated[TagField.ALBUM].orEmpty()
                            albumArtist =
                                updated[TagField.ALBUM_ARTIST].orEmpty()
                            genre = updated[TagField.GENRE].orEmpty()
                            year = updated[TagField.YEAR].orEmpty()
                            trackNumber =
                                updated[TagField.TRACK_NUMBER].orEmpty()
                            discNumber =
                                updated[TagField.DISC_NUMBER].orEmpty()
                            onlineSuggestions = onlineSuggestions.filter {
                                it !in accepted
                            }
                            if (accepted.any {
                                    it.field == TagField.ALBUM
                                }
                            ) {
                                onlineAlternatives = emptyList()
                            }
                            editing = true
                            message = appliedText
                        }
                        Spacer(Modifier.height(12.dp))
                        if (onlineSearching) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    stringResource(
                                        R.string.info_online_searching,
                                    ),
                                )
                            }
                        } else if (onlineSuggestions.isEmpty() &&
                            onlineAlternatives.isEmpty()
                        ) {
                            OutlinedButton(onClick = {
                                onlineSearching = true
                                message = null
                                val version = runCatching {
                                    context.packageManager
                                        .getPackageInfo(
                                            context.packageName, 0,
                                        ).versionName
                                }.getOrNull() ?: "0"
                                scope.launch {
                                    val result = MusicBrainzClient(version)
                                        .search(title, artist)
                                    onlineSearching = false
                                    when (result) {
                                        is MusicBrainzResult.Found -> {
                                            onlineSuggestions =
                                                MusicBrainz.suggestions(
                                                    emptyTagFields,
                                                    result.recordings,
                                                )
                                            onlineAlternatives =
                                                if (TagField.ALBUM in
                                                    emptyTagFields
                                                ) {
                                                    MusicBrainz
                                                        .alternativeAlbums(
                                                            result.recordings,
                                                        )
                                                } else {
                                                    emptyList()
                                                }
                                            if (onlineSuggestions.isEmpty()) {
                                                message = noMatchText
                                            }
                                        }
                                        MusicBrainzResult.NoMatch ->
                                            message = noMatchText
                                        MusicBrainzResult.Offline ->
                                            message = offlineText
                                        MusicBrainzResult.RateLimited ->
                                            message = rateText
                                        else -> message = failedOnlineText
                                    }
                                }
                            }) {
                                Text(
                                    stringResource(
                                        R.string.info_online_search,
                                    ),
                                )
                            }
                        }
                        if (onlineSuggestions.isNotEmpty() ||
                            onlineAlternatives.isNotEmpty()
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.info_online_suggestions,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            onlineSuggestions.forEach { suggestion ->
                                OnlineSuggestionRow(
                                    suggestion = suggestion,
                                    onAccept = {
                                        applySuggestions(listOf(suggestion))
                                    },
                                )
                            }
                            if (onlineAlternatives.isNotEmpty()) {
                                Text(
                                    text = stringResource(
                                        R.string.info_online_alternatives,
                                    ),
                                    style =
                                        MaterialTheme.typography.titleSmall,
                                )
                                onlineAlternatives.forEach { suggestion ->
                                    OnlineSuggestionRow(
                                        suggestion = suggestion,
                                        onAccept = {
                                            applySuggestions(
                                                listOf(suggestion),
                                            )
                                        },
                                    )
                                }
                            }
                            Row {
                                if (onlineSuggestions.size > 1) {
                                    TextButton(onClick = {
                                        applySuggestions(onlineSuggestions)
                                    }) {
                                        Text(
                                            stringResource(
                                                R.string.info_online_accept_all,
                                            ),
                                        )
                                    }
                                }
                                TextButton(onClick = {
                                    onlineSuggestions = emptyList()
                                    onlineAlternatives = emptyList()
                                }) {
                                    Text(
                                        stringResource(
                                            R.string.info_online_dismiss,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    if (editing) {
                        Spacer(Modifier.height(16.dp))
                        CoverEditor(
                            artwork = newArtwork
                                ?: if (removeArtwork) null else tags?.artwork,
                            artworkMimeType = newArtworkMime
                                ?: tags?.artworkMimeType,
                            onChange = { coverLauncher.launch("image/*") },
                            onRemove = {
                                removeArtwork = true
                                newArtwork = null
                            },
                            onMessage = { message = it },
                            onSetGroupArtwork = onSetGroupArtwork,
                            youtubeVideoId = YoutubeThumbnail.videoIdIn(
                                tags?.comment,
                            ),
                            coverSearchTitle = title,
                            coverSearchArtist = artist,
                            onFetchedCover = { bytes, mime ->
                                newArtwork = bytes
                                newArtworkMime = mime
                                removeArtwork = false
                            },
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = lyrics,
                            onValueChange = { lyrics = it },
                            label = {
                                Text(stringResource(R.string.tag_lyrics_hint))
                            },
                            shape = RectangleShape,
                            modifier = Modifier.fillMaxWidth()
                                .heightIn(min = 160.dp, max = 320.dp),
                        )
                    }
                    if (tags != null && tags?.editable != true) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.info_not_editable),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    message?.let {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                }
                // File path pinned at the bottom, like the reference.
                Text(
                    text = filePath,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

/** Persian/Arabic digits + decimal separator for the info page. */
internal fun localizeInfoDigits(text: String, language: String): String {
    val zero = when (language) {
        "fa" -> '\u06F0'
        "ar" -> '\u0660'
        else -> return text
    }
    return buildString(text.length) {
        for (ch in text) {
            append(
                when {
                    ch in '0'..'9' -> zero + (ch - '0')
                    ch == '.' -> if (language == "fa") '\u066B' else '\u066B'
                    else -> ch
                },
            )
        }
    }
}

/**
 * Technical line (sample rate, bitrate, channels, bit depth) with
 * each part bidi-isolated so mixed Latin units and Persian words
 * keep their order in RTL (Aster screenshot: parts scrambled and
 * "16 بیت" split across lines).
 */
internal fun trackStreamLine(parts: List<String>, language: String): String {
    val separator = if (language == "fa" || language == "ar") {
        "\u060C "
    } else {
        ", "
    }
    return parts.joinToString(separator) { part ->
        "\u2066" + localizeInfoDigits(part, language) + "\u2069"
    }
}

/** One MusicBrainz suggestion: field, value, source, accept. */
@Composable
private fun OnlineSuggestionRow(
    suggestion: TagSuggestion,
    onAccept: () -> Unit,
) {
    val labelRes = when (suggestion.field) {
        TagField.ALBUM -> R.string.tag_album
        TagField.ALBUM_ARTIST -> R.string.tag_album_artist
        TagField.GENRE -> R.string.tag_genre
        TagField.YEAR -> R.string.tag_year
        TagField.TRACK_NUMBER -> R.string.tag_track
        TagField.DISC_NUMBER -> R.string.tag_disc
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(labelRes) + ": " + suggestion.value,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(
                    R.string.info_online_source,
                    suggestion.sourceRelease,
                    suggestion.sourceYear?.let { " · $it" }.orEmpty(),
                    suggestion.score,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onAccept) {
            Text(stringResource(R.string.info_online_accept))
        }
    }
}

/**
 * One tag row on the info page: icon + value in view mode; an outlined
 * field with the label cut into its top edge (label side follows the
 * app direction, icon stays at the physical left) in edit mode.
 */
@Composable
private fun TrackInfoField(
    icon: ImageVector,
    labelRes: Int,
    value: String,
    editing: Boolean,
    numeric: Boolean = false,
    /** Shown under the field (error border/label) while editing. */
    errorText: String? = null,
    onChange: (String) -> Unit,
) {
    val label = stringResource(labelRes)
    if (!editing) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(26.dp),
            )
            Spacer(Modifier.width(16.dp))
            Text(
                text = value.ifBlank { stringResource(R.string.info_empty) },
                fontSize = 17.sp,
                color = if (value.isBlank()) {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        return
    }
    // The rows are composed LTR (icon left); the label side is the
    // app locale's: end (right) for fa, start (left) otherwise.
    val labelAtEnd = LocalConfiguration.current.locales[0]?.language == "fa"
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Box(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth()
                    .border(
                        1.dp,
                        if (errorText != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                    )
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(Modifier.width(14.dp))
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 17.sp,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (numeric) {
                            KeyboardType.Number
                        } else {
                            KeyboardType.Text
                        },
                    ),
                    modifier = Modifier.weight(1f).semantics {
                        contentDescription = label
                    },
                )
            }
            Text(
                text = "$label:",
                style = MaterialTheme.typography.bodySmall,
                color = if (errorText != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .align(
                        if (labelAtEnd) Alignment.TopEnd else Alignment.TopStart,
                    )
                    .padding(horizontal = 12.dp)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = 4.dp),
            )
        }
        if (errorText != null) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun CoverEditor(
    artwork: ByteArray?,
    artworkMimeType: String?,
    onChange: () -> Unit,
    onRemove: () -> Unit,
    onMessage: (String) -> Unit,
    onSetGroupArtwork: ((Boolean, String?) -> Unit)?,
    /** Set when the comment tag carries a YouTube watch URL (rips
     *  whose only cover was Telegram's thumbnail): explicit-tap fetch,
     *  like online lyrics — never a silent network call. */
    youtubeVideoId: String? = null,
    /** Track title/artist for the explicit-tap internet cover
     *  search (MusicBrainz + Cover Art Archive); blank hides it. */
    coverSearchTitle: String = "",
    coverSearchArtist: String = "",
    onFetchedCover: (ByteArray, String) -> Unit = { _, _ -> },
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
    // Internet cover search (explicit tap only): picker state.
    var showCoverPicker by remember { mutableStateOf(false) }
    var coverSearching by remember { mutableStateOf(false) }
    var coverCandidates by remember {
        mutableStateOf<List<CoverCandidate>?>(null)
    }
    var coverSearchErrorRes by remember { mutableStateOf<Int?>(null) }
    var coverDownloading by remember { mutableStateOf(false) }
    val coverClient = remember {
        val version = runCatching {
            context.packageManager
                .getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "0"
        CoverArtClient(version)
    }
    val coverDoneMessage = stringResource(R.string.tag_internet_cover_done)
    val coverDownloadFailedMessage = stringResource(
        R.string.tag_internet_cover_download_failed,
    )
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
            // Sampled (<=512px) decode off the main thread, as above.
            val bitmap by produceState<Bitmap?>(
                initialValue = null,
                artwork,
            ) {
                value = artwork?.let { bytes ->
                    withContext(Dispatchers.IO) {
                        runCatching {
                            decodeSampledArtwork(bytes, 512)
                        }.getOrNull()
                    }
                }
            }
            val shownBitmap = bitmap
            if (shownBitmap != null) {
                Image(
                    bitmap = shownBitmap.asImageBitmap(),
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
                if (youtubeVideoId != null) {
                    val doneMessage = stringResource(
                        R.string.tag_fetch_youtube_cover_done,
                    )
                    val failedMessage = stringResource(
                        R.string.tag_fetch_youtube_cover_failed,
                    )
                    var fetching by remember { mutableStateOf(false) }
                    TextButton(
                        enabled = !fetching,
                        onClick = {
                            fetching = true
                            scope.launch {
                                val bytes = withContext(Dispatchers.IO) {
                                    YoutubeThumbnail.fetchSquareJpeg(
                                        youtubeVideoId,
                                    )
                                }
                                fetching = false
                                if (bytes != null) {
                                    onFetchedCover(bytes, "image/jpeg")
                                    onMessage(doneMessage)
                                } else {
                                    onMessage(failedMessage)
                                }
                            }
                        },
                    ) {
                        Text(stringResource(R.string.tag_fetch_youtube_cover))
                    }
                }
                if (coverSearchTitle.isNotBlank() &&
                    coverSearchArtist.isNotBlank()
                ) {
                    TextButton(
                        enabled = !coverSearching,
                        onClick = {
                            showCoverPicker = true
                            coverSearching = true
                            coverCandidates = null
                            coverSearchErrorRes = null
                            val version = runCatching {
                                context.packageManager
                                    .getPackageInfo(
                                        context.packageName, 0,
                                    ).versionName
                            }.getOrNull() ?: "0"
                            scope.launch {
                                val mb = MusicBrainzClient(version)
                                    .search(
                                        coverSearchTitle,
                                        coverSearchArtist,
                                    )
                                when (mb) {
                                    is MusicBrainzResult.Found -> {
                                        when (
                                            val result = coverClient
                                                .search(mb.recordings)
                                        ) {
                                            is CoverSearchResult.Found ->
                                                coverCandidates =
                                                    result.candidates
                                            CoverSearchResult.NoCover ->
                                                coverCandidates = emptyList()
                                            CoverSearchResult.Offline ->
                                                coverSearchErrorRes =
                                                    R.string
                                                        .tag_internet_cover_offline
                                            CoverSearchResult.Failed ->
                                                coverSearchErrorRes =
                                                    R.string
                                                        .tag_internet_cover_failed
                                        }
                                    }
                                    MusicBrainzResult.NoMatch ->
                                        coverCandidates = emptyList()
                                    MusicBrainzResult.Offline ->
                                        coverSearchErrorRes =
                                            R.string.tag_internet_cover_offline
                                    else -> coverSearchErrorRes =
                                        R.string.tag_internet_cover_failed
                                }
                                coverSearching = false
                            }
                        },
                    ) {
                        Text(
                            stringResource(
                                R.string.tag_search_internet_cover,
                            ),
                        )
                    }
                }
            }
        }
        if (showCoverPicker) {
            InternetCoverPickerDialog(
                searching = coverSearching,
                candidates = coverCandidates,
                errorRes = coverSearchErrorRes,
                downloading = coverDownloading,
                client = coverClient,
                onDismiss = { showCoverPicker = false },
                onPick = { candidate ->
                    coverDownloading = true
                    scope.launch {
                        val downloaded = coverClient.downloadCover(candidate)
                        coverDownloading = false
                        if (downloaded != null) {
                            onFetchedCover(downloaded.first, downloaded.second)
                            onMessage(coverDoneMessage)
                            showCoverPicker = false
                        } else {
                            onMessage(coverDownloadFailedMessage)
                        }
                    }
                },
            )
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

/**
 * Internet cover picker: candidates from Cover Art Archive with
 * loading / empty / error states. Picking downloads the full cover;
 * nothing is written until the editor's normal save.
 */
@Composable
private fun InternetCoverPickerDialog(
    searching: Boolean,
    candidates: List<CoverCandidate>?,
    errorRes: Int?,
    downloading: Boolean,
    client: CoverArtClient,
    onDismiss: () -> Unit,
    onPick: (CoverCandidate) -> Unit,
) {
    NavoraDialog(
    onDismiss = onDismiss,
    title = stringResource(R.string.tag_internet_cover_title),
    dismissText = stringResource(R.string.info_close),
    onDismissButton = onDismiss,
) {
Column(
                Modifier.fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                when {
                    searching || downloading -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(
                                R.string.tag_internet_cover_searching,
                            ),
                        )
                    }
                    errorRes != null -> Text(stringResource(errorRes))
                    candidates.isNullOrEmpty() -> Text(
                        stringResource(R.string.tag_internet_cover_empty),
                    )
                    else -> candidates.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { candidate ->
                                Column(
                                    Modifier.weight(1f)
                                        .padding(4.dp)
                                        .clickable { onPick(candidate) },
                                ) {
                                    val bitmap by produceState<Bitmap?>(
                                        initialValue = null,
                                        candidate.thumbnailUrl,
                                    ) {
                                        val bytes = client
                                            .downloadThumbnail(candidate)
                                        value = bytes?.let {
                                            withContext(Dispatchers.IO) {
                                                runCatching {
                                                    decodeSampledArtwork(
                                                        it, 512,
                                                    )
                                                }.getOrNull()
                                            }
                                        }
                                    }
                                    val shown = bitmap
                                    if (shown != null) {
                                        Image(
                                            bitmap = shown.asImageBitmap(),
                                            contentDescription =
                                                candidate.releaseTitle,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxWidth()
                                                .aspectRatio(1f)
                                                .clip(
                                                    RoundedCornerShape(8.dp),
                                                ),
                                        )
                                    } else {
                                        Box(
                                            Modifier.fillMaxWidth()
                                                .aspectRatio(1f)
                                                .background(
                                                    MaterialTheme.colorScheme
                                                        .surfaceVariant,
                                                    RoundedCornerShape(8.dp),
                                                ),
                                            contentAlignment =
                                                Alignment.Center,
                                        ) {
                                            CircularProgressIndicator(
                                                Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = stringResource(
                                            R.string
                                                .tag_internet_cover_source,
                                            candidate.releaseTitle,
                                            candidate.releaseYear
                                                ?.let { " · $it" }
                                                .orEmpty(),
                                            candidate.score,
                                        ),
                                        style = MaterialTheme.typography
                                            .bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
}
}

private const val TAG = "FilesScreen"
private const val MAX_COVER_BYTES = 8 * 1024 * 1024
private const val MAX_FOLDER_PLAY_TRACKS = 2_000
private const val MAX_FOLDER_PLAY_DEPTH = 10
private const val MAX_ARTWORK_PX = 1600

/**
 * Decodes [bytes] sampled so neither side exceeds [maxPx]
 * ([MAX_ARTWORK_PX] for the cache file, 512 for on-screen previews).
 */
private fun decodeSampledArtwork(
    bytes: ByteArray,
    maxPx: Int = MAX_ARTWORK_PX,
): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sampleSize = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > maxPx) {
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
