package io.github.asterlywin.navora.feature.library

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.model.MissingMatch
import io.github.asterlywin.navora.core.model.RelinkCandidate
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.core.model.isLocalTrack
import io.github.asterlywin.navora.core.model.matchMissingTrack
import io.github.asterlywin.navora.core.ui.NavoraConfirmDialog
import io.github.asterlywin.navora.core.ui.NavoraDialog
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Library maintenance: find tracks whose file moved/was deleted and
 * relink them (the reference player "Find missed files", audit §3-4). Detection checks
 * every local track's URI on IO with progress + cancel; relink targets
 * come from a fresh MediaStore query and a bounded walk of the SAF
 * roots the library already knows. Network/radio tracks are skipped —
 * there is no local file to find. Matching itself is pure
 * ([matchMissingTrack]): name + size (+ duration), ambiguity reported.
 */

private const val TAG = "MissingFiles"

/** Bounded SAF walk: a huge tree must not turn maintenance into a hang. */
private const val MAX_SAF_ENTRIES = 20_000
private const val MAX_SAF_DEPTH = 16

private val AUDIO_EXTENSIONS = setOf(
    "mp3", "flac", "ogg", "oga", "opus", "m4a", "m4b", "aac", "wav", "wave",
    "aif", "aiff", "wma", "ape", "mpc", "wv", "tta", "dsf", "dff", "mid",
    "midi", "amr", "3gp", "mp4", "mkv", "webm", "fla",
)

private data class MissingItem(
    val track: Track,
    val match: MissingMatch,
)

private sealed interface MissingPhase {
    data class Scanning(val done: Int, val total: Int, val searching: Boolean) :
        MissingPhase

    data class Done(
        val items: List<MissingItem>,
        val networkSkipped: Int,
        /** Result line as (string res, count), rendered with the real count. */
        val message: Pair<Int, Int>? = null,
    ) : MissingPhase

    data object Failed : MissingPhase
}

@Composable
internal fun MissingFilesDialog(
    repository: LibraryRepository,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf<MissingPhase>(MissingPhase.Scanning(0, 0, false)) }
    var scanJob by remember { mutableStateOf<Job?>(null) }
    var removeConfirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(repository) {
        scanJob = scope.launch {
            phase = try {
                val tracks = repository.allTracksOnce()
                val local = tracks.filter { isLocalTrack(it) }
                val missing = findMissingTracks(context, local) { done, total ->
                    phase = MissingPhase.Scanning(done, total, searching = false)
                }
                if (missing.isEmpty()) {
                    MissingPhase.Done(emptyList(), tracks.size - local.size)
                } else {
                    phase = MissingPhase.Scanning(0, 0, searching = true)
                    val claimedUris = tracks.mapTo(HashSet()) { it.uri } -
                        missing.mapTo(HashSet()) { it.uri }
                    val candidates = scanRelinkCandidates(
                        context, tracks, claimedUris,
                    )
                    val items = missing.map { track ->
                        // A row relinks inside its own scan's world (an
                        // external row may adopt either): crossing sources
                        // would let the next rescan prune the row again.
                        val pool = candidates.filter { candidate ->
                            track.source == TrackSource.EXTERNAL ||
                                candidate.origin == track.source
                        }
                        MissingItem(track, matchMissingTrack(track, pool))
                    }
                    MissingPhase.Done(items, tracks.size - local.size)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Missing-files scan failed", e)
                MissingPhase.Failed
            }
        }
    }

    NavoraDialog(
        onDismiss = {
            scanJob?.cancel()
            onDismiss()
        },
        title = stringResource(R.string.missing_title),
        dismissText = stringResource(
            io.github.asterlywin.navora.core.ui.R.string.dialog_close,
        ),
    ) {
        when (val current = phase) {
            is MissingPhase.Scanning -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                    Spacer(Modifier.size(12.dp))
                    Text(
                        text = if (current.searching) {
                            stringResource(R.string.missing_searching)
                        } else {
                            stringResource(
                                R.string.missing_checking,
                                current.done,
                                current.total,
                            )
                        },
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        scanJob?.cancel()
                        onDismiss()
                    }) {
                        Text(stringResource(R.string.missing_cancel))
                    }
                }
            }
            MissingPhase.Failed -> Text(
                text = stringResource(R.string.missing_failed),
                fontSize = 14.sp,
                color = NavoraIdentity.LiveRed,
            )
            is MissingPhase.Done -> {
                if (current.items.isEmpty()) {
                    Text(
                        text = stringResource(R.string.missing_none),
                        fontSize = 14.sp,
                    )
                } else {
                    Text(
                        text = stringResource(
                            R.string.missing_found_count, current.items.size,
                        ),
                        fontSize = 14.sp,
                    )
                }
                if (current.networkSkipped > 0) {
                    Text(
                        text = stringResource(
                            R.string.missing_network_skipped,
                            current.networkSkipped,
                        ),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                current.message?.let { (messageRes, messageCount) ->
                    Text(
                        text = stringResource(messageRes, messageCount),
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                if (current.items.isNotEmpty()) {
                    LazyColumn(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .padding(top = 8.dp),
                    ) {
                        items(current.items, key = { it.track.id }) { item ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 5.dp),
                            ) {
                                Text(
                                    text = item.track.title,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = listOf(
                                        item.track.artistDisplay,
                                        item.track.folderPath,
                                    ).filter { it.isNotBlank() }
                                        .joinToString(" • "),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = when (val match = item.match) {
                                        is MissingMatch.Found -> stringResource(
                                            R.string.missing_relinkable,
                                            match.candidate.displayName,
                                        )
                                        is MissingMatch.Ambiguous -> stringResource(
                                            R.string.missing_ambiguous, match.count,
                                        )
                                        MissingMatch.None -> stringResource(
                                            R.string.missing_no_match,
                                        )
                                    },
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (item.match is MissingMatch.Found) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    val relinkable = current.items.count {
                        it.match is MissingMatch.Found
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = {
                                busy = true
                                scope.launch {
                                    var relinked = 0
                                    val remaining = mutableListOf<MissingItem>()
                                    for (item in current.items) {
                                        val match = item.match
                                        if (match is MissingMatch.Found) {
                                            val ok = runCatching {
                                                repository.relinkTrack(
                                                    trackId = item.track.id,
                                                    newUri = match.candidate.uri,
                                                    folderPath = match.candidate
                                                        .folderPath,
                                                    sourceRoot = match.candidate
                                                        .sourceRoot,
                                                    source = match.candidate.origin,
                                                )
                                            }.onFailure {
                                                Log.e(TAG, "Relink failed", it)
                                            }.getOrDefault(false)
                                            if (ok) {
                                                relinked++
                                                continue
                                            }
                                        }
                                        remaining += item
                                    }
                                    phase = current.copy(
                                        items = remaining,
                                        message = R.string.missing_relinked to
                                            relinked,
                                    )
                                    busy = false
                                }
                            },
                            enabled = relinkable > 0 && !busy,
                        ) {
                            Text(
                                stringResource(
                                    R.string.missing_relink, relinkable,
                                ),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = { removeConfirm = true },
                            enabled = !busy,
                        ) {
                            Text(
                                stringResource(R.string.missing_remove),
                                color = NavoraIdentity.LiveRed,
                            )
                        }
                    }
                }
            }
        }
    }

    if (removeConfirm) {
        val done = phase as? MissingPhase.Done
        NavoraConfirmDialog(
            title = stringResource(R.string.missing_remove_title),
            body = stringResource(
                R.string.missing_remove_body, done?.items?.size ?: 0,
            ),
            confirmText = stringResource(R.string.missing_remove),
            onConfirm = {
                removeConfirm = false
                if (done != null) {
                    busy = true
                    scope.launch {
                        val ids = done.items.map { it.track.id }
                        val ok = runCatching { repository.deleteTracks(ids) }
                            .onFailure { Log.e(TAG, "Remove missing failed", it) }
                            .isSuccess
                        phase = done.copy(
                            items = if (ok) emptyList() else done.items,
                            message = if (ok) {
                                R.string.missing_removed to ids.size
                            } else {
                                null
                            },
                        )
                        busy = false
                    }
                }
            },
            onDismiss = { removeConfirm = false },
        )
    }
}

/**
 * Which of [tracks] no longer resolve to a readable file. Sequential on
 * IO (a content-resolver probe per track), progress every chunk, and
 * cancellable between tracks. A lost SAF grant reads as missing here —
 * honestly, because the file is unreachable either way; relink can still
 * find it under a root that is granted.
 */
private suspend fun findMissingTracks(
    context: Context,
    tracks: List<Track>,
    onProgress: (done: Int, total: Int) -> Unit,
): List<Track> = withContext(Dispatchers.IO) {
    val missing = mutableListOf<Track>()
    tracks.forEachIndexed { index, track ->
        if (index % 25 == 0) {
            currentCoroutineContext().ensureActive()
            withContext(Dispatchers.Main) { onProgress(index, tracks.size) }
        }
        if (!trackFileExists(context, track)) missing += track
    }
    withContext(Dispatchers.Main) { onProgress(tracks.size, tracks.size) }
    missing
}

private fun trackFileExists(context: Context, track: Track): Boolean {
    val uri = runCatching { Uri.parse(track.uri) }.getOrNull() ?: return false
    return when (uri.scheme?.lowercase()) {
        "file" -> uri.path?.let { File(it).isFile } ?: false
        "content" -> runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { true }
                ?: false
        }.getOrDefault(false)
        // A local row with a non-local URI is broken data, not a file.
        else -> false
    }
}

/**
 * Every audio file MediaStore and the known SAF roots can see right now,
 * minus URIs already claimed by a living library row (relinking onto a
 * file another row owns would duplicate it).
 */
private suspend fun scanRelinkCandidates(
    context: Context,
    tracks: List<Track>,
    claimedUris: Set<String>,
): List<RelinkCandidate> = withContext(Dispatchers.IO) {
    val candidates = mutableListOf<RelinkCandidate>()
    candidates += mediaStoreCandidates(context)
    currentCoroutineContext().ensureActive()
    val roots = (
        tracks.map { it.sourceRoot } +
            context.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri.toString() }
        ).filter { it.isNotBlank() }.distinct()
    for (root in roots) {
        currentCoroutineContext().ensureActive()
        candidates += safCandidates(context, root)
    }
    candidates.filter { it.uri !in claimedUris }.distinctBy { it.uri }
}

private fun mediaStoreCandidates(context: Context): List<RelinkCandidate> {
    val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val projection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.SIZE,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.RELATIVE_PATH,
    )
    val result = mutableListOf<RelinkCandidate>()
    runCatching {
        context.contentResolver.query(collection, projection, null, null, null)
            ?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(
                    MediaStore.Audio.Media.DISPLAY_NAME,
                )
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val durationCol = cursor.getColumnIndexOrThrow(
                    MediaStore.Audio.Media.DURATION,
                )
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val pathCol = cursor.getColumnIndexOrThrow(
                    MediaStore.Audio.Media.RELATIVE_PATH,
                )
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameCol)?.takeIf { it.isNotBlank() }
                        ?: continue
                    result += RelinkCandidate(
                        uri = ContentUris.withAppendedId(
                            collection, cursor.getLong(idCol),
                        ).toString(),
                        displayName = name,
                        sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L),
                        durationMs = cursor.getLong(durationCol).coerceAtLeast(0L),
                        title = cursor.getString(titleCol),
                        folderPath = cursor.getString(pathCol)
                            ?.trimEnd('/') ?: "",
                        sourceRoot = "",
                        origin = TrackSource.MEDIASTORE,
                    )
                }
            }
    }.onFailure { Log.e(TAG, "MediaStore candidate scan failed", it) }
    return result
}

private suspend fun safCandidates(
    context: Context,
    root: String,
): List<RelinkCandidate> {
    val rootUri = runCatching { Uri.parse(root) }.getOrNull() ?: return emptyList()
    val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(rootUri) }
        .getOrNull() ?: return emptyList()
    val resolver = context.contentResolver
    val result = mutableListOf<RelinkCandidate>()
    // (documentId, relative folder path, depth)
    val stack = ArrayDeque<Triple<String, String, Int>>()
    stack.addLast(Triple(rootDocId, "", 0))
    var visited = 0
    while (stack.isNotEmpty() && visited < MAX_SAF_ENTRIES) {
        currentCoroutineContext().ensureActive()
        val (docId, folderPath, depth) = stack.removeLast()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            rootUri, docId,
        )
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        runCatching {
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                )
                val nameCol = cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                )
                val mimeCol = cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                )
                val sizeCol = cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_SIZE,
                )
                while (cursor.moveToNext() && visited < MAX_SAF_ENTRIES) {
                    visited++
                    val childId = cursor.getString(idCol) ?: continue
                    val name = cursor.getString(nameCol)
                        ?.takeIf { it.isNotBlank() } ?: continue
                    val mime = cursor.getString(mimeCol).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (depth < MAX_SAF_DEPTH) {
                            stack.addLast(
                                Triple(
                                    childId,
                                    if (folderPath.isEmpty()) {
                                        name
                                    } else {
                                        "$folderPath/$name"
                                    },
                                    depth + 1,
                                ),
                            )
                        }
                    } else if (
                        mime.startsWith("audio/") ||
                        name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS
                    ) {
                        result += RelinkCandidate(
                            uri = DocumentsContract.buildDocumentUriUsingTree(
                                rootUri, childId,
                            ).toString(),
                            displayName = name,
                            sizeBytes = if (cursor.isNull(sizeCol)) {
                                0L
                            } else {
                                cursor.getLong(sizeCol).coerceAtLeast(0L)
                            },
                            folderPath = folderPath,
                            sourceRoot = root,
                            origin = TrackSource.SAF,
                        )
                    }
                }
            }
        }.onFailure { Log.e(TAG, "SAF candidate scan failed for a folder", it) }
    }
    return result
}
