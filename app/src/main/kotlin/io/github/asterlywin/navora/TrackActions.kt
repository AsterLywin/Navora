package io.github.asterlywin.navora

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.model.GoToCallbacks
import io.github.asterlywin.navora.core.model.GoToTarget
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.goToAlbumTarget
import io.github.asterlywin.navora.core.model.goToArtistTarget
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.core.ui.TrackActionCallbacks
import io.github.asterlywin.navora.feature.files.RecentDestinationsDialog
import io.github.asterlywin.navora.feature.files.isRecentDestinationUsable
import io.github.asterlywin.navora.feature.files.recentDestinationUri
import io.github.asterlywin.navora.feature.files.updatedRecentDestinations
import io.github.asterlywin.navora.player.api.PlaybackController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Go to album/artist" navigation for track menus (the reference player §3-5), as one
 * holder the host passes to the playlists screen: the host switches to
 * the library destination and hands [GoToTarget] to LibraryScreen's
 * goToRequest. A track without the tag resolves to no target and the
 * callback does nothing (the menu item hides for those tracks once
 * core-ui's TrackMenuActions grows the go-to slots).
 */
@Composable
fun rememberGoToCallbacks(
    onGoTo: (GoToTarget) -> Unit,
): GoToCallbacks = remember(onGoTo) {
    GoToCallbacks(
        onGoToAlbum = { track -> goToAlbumTarget(track)?.let(onGoTo) },
        onGoToArtist = { track -> goToArtistTarget(track)?.let(onGoTo) },
    )
}

@Composable
fun rememberTrackActions(
    repository: LibraryRepository,
    controller: PlaybackController,
    onFileInfo: (Track) -> Unit,
    onSendToPlaylists: (List<Track>) -> Unit,
    onOpenQueue: () -> Unit,
    showMessage: (String) -> Unit,
    recentDestinations: List<String> = emptyList(),
    onRecentDestinationsChange: (List<String>) -> Unit = {},
): TrackActionCallbacks {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val doneMsg = stringResource(R.string.track_action_done)
    val failedMsg = stringResource(R.string.track_action_failed)
    val bookmarkMsg = stringResource(R.string.bookmark_added)
    val ringtoneMsg = stringResource(R.string.ringtone_set)
    val ringtonePermMsg = stringResource(R.string.ringtone_permission)
    val copyMsg = stringResource(R.string.copy_done)
    val moveMsg = stringResource(R.string.move_done)
    val moveDeleteFailedMsg = stringResource(R.string.move_delete_failed)

    var pendingCopy by remember { mutableStateOf<Pair<List<Track>, Boolean>?>(null) }
    var showRecentDestinations by remember { mutableStateOf(false) }
    val recentGoneMsg = stringResource(
        io.github.asterlywin.navora.feature.files.R.string.files_recent_destination_gone,
    )

    fun executeCopy(tracks: List<Track>, move: Boolean, treeUri: Uri) {
        scope.launch {
            // Copy first; a move only counts as moved when the original was
            // actually deleted. Repository rows go only for deleted originals.
            val outcome = withContext(Dispatchers.IO) {
                var copied = 0
                val deleted = mutableListOf<Track>()
                var failure: Throwable? = null
                for (track in tracks) {
                    val copyResult = runCatching {
                        copyTrackToTree(context, track, treeUri)
                    }
                    if (copyResult.isFailure) {
                        failure = copyResult.exceptionOrNull()
                        Log.e(TAG, "Copy failed for ${track.title}", failure)
                        break
                    }
                    copied++
                    if (move) {
                        val rows = runCatching {
                            context.contentResolver.delete(Uri.parse(track.uri), null, null)
                        }.onFailure {
                            Log.e(TAG, "Move: original delete failed", it)
                        }.getOrDefault(0)
                        if (rows > 0) deleted += track
                    }
                }
                if (move && deleted.isNotEmpty()) {
                    runCatching { repository.deleteTracks(deleted.map { it.id }) }
                        .onFailure { Log.e(TAG, "Move: library cleanup failed", it) }
                }
                Triple(copied, deleted.size, failure)
            }
            val (copied, deletedCount, failure) = outcome
            showMessage(
                when {
                    failure != null || copied < tracks.size -> failedMsg
                    move && deletedCount < tracks.size -> moveDeleteFailedMsg
                    move -> moveMsg
                    else -> copyMsg
                },
            )
        }
    }

    val treeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        val pending = pendingCopy
        pendingCopy = null
        if (treeUri == null || pending == null) return@rememberLauncherForActivityResult
        // Persist read+write so this destination stays usable as a
        // recent destination in later sessions.
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }.onFailure { Log.e(TAG, "Persistable destination grant failed", it) }
        onRecentDestinationsChange(
            updatedRecentDestinations(recentDestinations, treeUri.toString()),
        )
        executeCopy(pending.first, pending.second, treeUri)
    }

    if (showRecentDestinations) {
        RecentDestinationsDialog(
            destinations = recentDestinations,
            onPick = { destination ->
                showRecentDestinations = false
                val pending = pendingCopy
                val uri = recentDestinationUri(destination)
                val usable = uri != null && isRecentDestinationUsable(
                    destination,
                    context.contentResolver.persistedUriPermissions
                        .filter { it.isWritePermission }
                        .map { it.uri.toString() },
                )
                if (pending != null && usable && uri != null) {
                    pendingCopy = null
                    onRecentDestinationsChange(
                        updatedRecentDestinations(recentDestinations, destination),
                    )
                    executeCopy(pending.first, pending.second, uri)
                } else {
                    showMessage(recentGoneMsg)
                    treeLauncher.launch(null)
                }
            },
            onPickNew = {
                showRecentDestinations = false
                treeLauncher.launch(null)
            },
            onDismiss = {
                showRecentDestinations = false
                pendingCopy = null
            },
        )
    }

    var pendingDelete by remember { mutableStateOf<List<Track>?>(null) }
    var confirmDelete by remember { mutableStateOf<List<Track>?>(null) }
    val deleteRequestLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val tracks = pendingDelete
        pendingDelete = null
        if (tracks != null && result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                runCatching { repository.deleteTracks(tracks.map { it.id }) }
                    .onFailure { Log.e(TAG, "Delete: library cleanup failed", it) }
                showMessage(doneMsg)
            }
        } else if (tracks != null) {
            Log.e(TAG, "Delete request declined or failed")
            showMessage(failedMsg)
        }
    }

    fun deleteFromDevice(tracks: List<Track>) {
        val local = tracks.filter {
            it.source == TrackSource.MEDIASTORE || it.source == TrackSource.SAF ||
                it.source == TrackSource.EXTERNAL
        }
        if (local.isEmpty()) {
            showMessage(failedMsg)
            return
        }
        scope.launch {
            val uris = local.map { Uri.parse(it.uri) }
            if (Build.VERSION.SDK_INT >= 30) {
                val sender = runCatching {
                    MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender
                }.onFailure {
                    Log.e(TAG, "Delete request creation failed", it)
                }.getOrNull()
                if (sender != null) {
                    pendingDelete = local
                    deleteRequestLauncher.launch(IntentSenderRequest.Builder(sender).build())
                    return@launch
                }
            }
            var recoverable = false
            val deletedCount = withContext(Dispatchers.IO) {
                runCatching {
                    uris.count { context.contentResolver.delete(it, null, null) > 0 }
                }.onFailure { error ->
                    Log.e(TAG, "Delete from device failed", error)
                    if (Build.VERSION.SDK_INT == 29 &&
                        error is RecoverableSecurityException
                    ) {
                        recoverable = true
                        pendingDelete = local
                        deleteRequestLauncher.launch(
                            IntentSenderRequest.Builder(
                                error.userAction.actionIntent.intentSender,
                            ).build(),
                        )
                    }
                }.getOrDefault(0)
            }
            when {
                recoverable -> Unit // system dialog decides; launcher reports
                deletedCount >= local.size -> {
                    runCatching { repository.deleteTracks(local.map { it.id }) }
                        .onFailure { Log.e(TAG, "Delete: library cleanup failed", it) }
                    showMessage(doneMsg)
                }
                else -> {
                    Log.e(TAG, "Delete removed $deletedCount of ${local.size} files")
                    showMessage(failedMsg)
                }
            }
        }
    }

    confirmDelete?.let { tracks ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.delete_device_title)) },
            text = { Text(stringResource(R.string.delete_device_body, tracks.size)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    deleteFromDevice(tracks)
                }) { Text(stringResource(R.string.delete_device_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) {
                    Text(stringResource(R.string.nav_library))
                }
            },
        )
    }

    return remember(repository, controller, recentDestinations) {
        TrackActionCallbacks(
            onFileInfo = onFileInfo,
            onAddBookmark = { tracks ->
                scope.launch {
                    val state = controller.state.value
                    val ok = runCatching {
                        tracks.forEach { track ->
                            val position = if (state.currentTrack?.id == track.id) {
                                state.positionMs
                            } else {
                                0L
                            }
                            repository.addBookmark(track.id, position, track.title)
                        }
                    }.onFailure { Log.e(TAG, "Add bookmark failed", it) }.isSuccess
                    showMessage(if (ok) bookmarkMsg else failedMsg)
                }
            },
            onShare = { tracks ->
                runCatching {
                    val uris = tracks.map { Uri.parse(it.uri) }
                    val intent = if (uris.size == 1) {
                        Intent(Intent.ACTION_SEND).apply {
                            type = tracks.first().mimeType ?: "audio/*"
                            putExtra(Intent.EXTRA_STREAM, uris.first())
                        }
                    } else {
                        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                            type = "audio/*"
                            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                        }
                    }
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(intent, null))
                }.onFailure {
                    Log.e(TAG, "Share failed", it)
                    showMessage(failedMsg)
                }
            },
            onCopyTo = { tracks ->
                pendingCopy = tracks to false
                if (recentDestinations.isEmpty()) {
                    treeLauncher.launch(null)
                } else {
                    showRecentDestinations = true
                }
            },
            onMoveTo = { tracks ->
                pendingCopy = tracks to true
                if (recentDestinations.isEmpty()) {
                    treeLauncher.launch(null)
                } else {
                    showRecentDestinations = true
                }
            },
            onSetRingtone = { track ->
                if (!Settings.System.canWrite(context)) {
                    showMessage(ringtonePermMsg)
                    runCatching {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                                Uri.parse("package:" + context.packageName),
                            ),
                        )
                    }.onFailure { Log.e(TAG, "Write-settings launch failed", it) }
                } else {
                    val ok = runCatching { setRingtone(context, track) }
                        .onFailure { Log.e(TAG, "Set ringtone failed", it) }.isSuccess
                    showMessage(if (ok) ringtoneMsg else failedMsg)
                }
            },
            onRemoveFromDevice = { tracks -> confirmDelete = tracks },
            onSendToPlaylists = onSendToPlaylists,
            onOpenQueue = onOpenQueue,
            onSetRating = { track, stars ->
                scope.launch {
                    runCatching { repository.setRating(track.id, stars) }
                        .onSuccess { controller.onTrackRated(track.id, stars) }
                        .onFailure { Log.e(TAG, "Rating failed", it) }
                }
            },
        )
    }
}

private fun copyTrackToTree(context: Context, track: Track, treeUri: Uri) {
    val resolver = context.contentResolver
    val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
    val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
    val name = copyFileName(track)
    val mime = track.mimeType ?: "audio/*"
    val created = DocumentsContract.createDocument(resolver, parentDocUri, mime, name)
        ?: error("createDocument failed")
    val input = resolver.openInputStream(Uri.parse(track.uri)) ?: error("unreadable")
    val output = resolver.openOutputStream(created) ?: error("unwritable")
    input.use { ins -> output.use { outs -> ins.copyTo(outs) } }
}

private fun setRingtone(context: Context, track: Track) {
    val uri = Uri.parse(track.uri)
    val values = ContentValues().apply {
        put(MediaStore.Audio.Media.IS_RINGTONE, true)
        put(MediaStore.Audio.Media.IS_NOTIFICATION, false)
        put(MediaStore.Audio.Media.IS_ALARM, false)
    }
    val updated = runCatching { context.contentResolver.update(uri, values, null, null) }
        .onFailure { Log.e(TAG, "Ringtone MediaStore update failed", it) }
        .getOrDefault(0)
    if (updated <= 0) Log.e(TAG, "Ringtone MediaStore update touched no rows")
    android.media.RingtoneManager.setActualDefaultRingtoneUri(
        context,
        android.media.RingtoneManager.TYPE_RINGTONE,
        uri,
    )
    Log.i("TrackActions", "Ringtone set: ${track.title}")
}

private const val TAG = "TrackActions"

/**
 * Destination file name for copy/move: the track title (sanitized for the
 * file system) plus an extension from the mime type, falling back to the
 * source URI's extension. MediaStore/SAF URIs end in a numeric id, so the
 * old URI-tail name produced files literally named e.g. "12345".
 */
private fun copyFileName(track: Track): String {
    val base = track.title
        .replace(Regex("[\\\\/:*?\"<>|\u0000-\u001F]"), "_")
        .trim().trim('.', ' ')
        .take(120)
        .ifBlank { "track" }
    val mimeExtension = track.mimeType
        ?.substringBefore(';')?.trim()?.lowercase()
        ?.takeIf { it.contains('/') && !it.endsWith("/*") }
        ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
    val uriExtension = Uri.decode(track.uri)
        .substringBefore('?').substringAfterLast('/', "")
        .substringAfterLast('.', "")
        .lowercase()
        .takeIf { it.length in 1..5 && it.all { c -> c.isLetterOrDigit() } }
    val extension = (mimeExtension ?: uriExtension ?: "mp3").lowercase()
    return if (base.lowercase().endsWith(".$extension")) base else "$base.$extension"
}
