package io.github.asterlywin.navora.feature.files

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.media.AudioTags
import io.github.asterlywin.navora.core.media.TagChanges
import io.github.asterlywin.navora.core.media.TagEditOutcome
import io.github.asterlywin.navora.core.media.TagEditor
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.DiscEmblem
import io.github.asterlywin.navora.core.ui.MaskDiscEmblem
import io.github.asterlywin.navora.core.ui.formatDuration
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.sources.local.SafEntry
import io.github.asterlywin.navora.sources.local.SafLibrary
import io.github.asterlywin.navora.sources.network.NetworkSourceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val AUDIO_EXTENSIONS = setOf(
    "mp3", "m4a", "m4b", "mp4", "aac", "ogg", "oga", "opus", "flac", "wav", "aiff", "aif",
)

private fun SafEntry.isAudio(): Boolean =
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
    /** W5: User-Agent for WebDAV/radio HTTP requests. */
    userAgent: String = "Navora",
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var stack by remember { mutableStateOf<List<BrowseLevel>>(emptyList()) }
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

    val addFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> if (uri != null) onAddRoot(uri.toString()) }

    val level = stack.lastOrNull()
    val visibleEntries = if (showHiddenFolders) {
        entries
    } else {
        entries.filterNot { it.name.startsWith(".") }
    }
    LaunchedEffect(level) {
        if (level == null) {
            entries = emptyList()
            return@LaunchedEffect
        }
        loading = true
        loadFailed = false
        safLibrary.children(level.rootUri, level.documentUri)
            .onSuccess { entries = it }
            .onFailure { loadFailed = true; entries = emptyList() }
        loading = false
    }

    fun scan(root: String) {
        scope.launch {
            scanningRoot = root
            onScanRoot(root)
                .onSuccess { count ->
                    snackbar.showSnackbar(scanDoneText.format(count))
                }
                .onFailure { snackbar.showSnackbar(scanFailedText) }
            scanningRoot = null
        }
    }

    fun playEntry(entry: SafEntry, root: String) {
        val known = libraryTracks.firstOrNull { it.uri == entry.uri }
        if (known != null) {
            controller.playQueue(listOf(known), 0)
            return
        }
        scope.launch {
            val tags = tagEditor.readTags(Uri.parse(entry.uri), entry.name)
            val track = Track(
                id = -(entry.uri.hashCode().toLong() and 0x7FFF_FFFFL) - 1,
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
                sizeBytes = entry.sizeBytes,
                mimeType = entry.mimeType,
                source = TrackSource.SAF,
                sourceRoot = root,
            )
            runCatching { repository.upsertExternal(track) }
            controller.playQueue(listOf(track), 0)
        }
    }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (level != null) {
                    IconButton(onClick = { stack = stack.dropLast(1) }) {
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
                    IconButton(onClick = {
                        val root = level.rootUri
                        scope.launch {
                            val result = safLibrary.scan(root)
                            result.onSuccess { scanResult ->
                                if (scanResult.tracks.isNotEmpty()) {
                                    controller.playQueue(scanResult.tracks, 0)
                                }
                            }
                        }
                    }) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.files_play_folder),
                        )
                    }
                }
            }
            CrackDivider()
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
                    userAgent = userAgent,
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
                LazyColumn(Modifier.fillMaxSize()) {
                    items(roots, key = { it }) { root ->
                        val hasPermission = remember(root) {
                            safLibrary.hasPersistedPermission(root)
                        }
                        val count = libraryTracks.count { it.sourceRoot == root }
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
            } else {
                when {
                    loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    loadFailed -> Text(
                        text = stringResource(R.string.files_load_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    visibleEntries.isEmpty() -> Text(
                        text = stringResource(R.string.files_empty_folder),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        items(visibleEntries, key = { it.uri }) { entry ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        when {
                                            entry.isDirectory -> stack = stack + BrowseLevel(
                                                level.rootUri, entry.uri, entry.name,
                                            )
                                            entry.isAudio() -> playEntry(entry, level.rootUri)
                                        }
                                    }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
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
                                    if (!entry.isDirectory && entry.sizeBytes > 0) {
                                        Text(
                                            text = formatSize(entry.sizeBytes),
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (entry.isAudio()) {
                                    IconButton(onClick = {
                                        val known = libraryTracks.firstOrNull {
                                            it.uri == entry.uri
                                        }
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
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    infoTrack?.let { track ->
        FileInfoDialog(
            track = track,
            tagEditor = tagEditor,
            onDismiss = { infoTrack = null },
            onEdited = { tags ->
                scope.launch {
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
                            ),
                        )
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
    onEdited: (AudioTags) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tags by remember(track.uri) { mutableStateOf<AudioTags?>(null) }
    var loadFailed by remember(track.uri) { mutableStateOf(false) }
    var tab by remember { mutableStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    var title by remember(track.uri) { mutableStateOf("") }
    var artist by remember(track.uri) { mutableStateOf("") }
    var album by remember(track.uri) { mutableStateOf("") }
    var albumArtist by remember(track.uri) { mutableStateOf("") }
    var genre by remember(track.uri) { mutableStateOf("") }
    var composer by remember(track.uri) { mutableStateOf("") }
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
            year = if (loaded.year > 0) loaded.year.toString() else ""
            trackNumber = if (loaded.trackNumber > 0) loaded.trackNumber.toString() else ""
            discNumber = if (loaded.discNumber > 0) loaded.discNumber.toString() else ""
            lyrics = loaded.lyrics
        }
    }

    val coverLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val data = input.readBytes()
                            data.takeIf { it.size <= 8 * 1024 * 1024 }
                        }
                    }.getOrNull()
                }
                if (bytes != null) {
                    newArtwork = bytes
                    newArtworkMime = runCatching {
                        context.contentResolver.getType(uri)
                    }.getOrNull() ?: "image/jpeg"
                    removeArtwork = false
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
                    tags = outcome.tags
                    newArtwork = null
                    removeArtwork = false
                    message = savedText
                    onEdited(outcome.tags)
                }
                is TagEditOutcome.Unsupported -> message = unsupportedText
                TagEditOutcome.ReadOnly -> message = readOnlyText
                TagEditOutcome.TooLarge -> message = tooLargeText
                TagEditOutcome.PermissionLost -> message = permissionText
                is TagEditOutcome.Failed -> message = failedText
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
                            .heightIn(max = 420.dp)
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
                            onChange = { coverLauncher.launch("image/*") },
                            onRemove = {
                                removeArtwork = true
                                newArtwork = null
                            },
                        )
                        TagField(R.string.tag_title, title) { title = it }
                        TagField(R.string.tag_artist, artist) { artist = it }
                        TagField(R.string.tag_album, album) { album = it }
                        TagField(R.string.tag_album_artist, albumArtist) { albumArtist = it }
                        TagField(R.string.tag_genre, genre) { genre = it }
                        TagField(R.string.tag_composer, composer) { composer = it }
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
                            .heightIn(min = 240.dp, max = 420.dp),
                    )
                    else -> Column(
                        Modifier.verticalScroll(rememberScrollState()),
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
            Button(onClick = { save() }, enabled = tags != null && !saving) {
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
private fun CoverEditor(artwork: ByteArray?, onChange: () -> Unit, onRemove: () -> Unit) {
    val bitmap = remember(artwork) {
        artwork?.let {
            runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull()
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.tag_cover),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                DiscEmblem(Modifier.size(56.dp))
            }
        }
        Spacer(Modifier.size(12.dp))
        Column {
            Text(
                text = if (bitmap == null) {
                    stringResource(R.string.tag_no_cover)
                } else {
                    stringResource(R.string.tag_cover)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Row {
                TextButton(onClick = onChange) {
                    Text(stringResource(R.string.tag_change_cover))
                }
                if (bitmap != null) {
                    TextButton(onClick = onRemove) {
                        Text(stringResource(R.string.tag_remove_cover))
                    }
                }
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
