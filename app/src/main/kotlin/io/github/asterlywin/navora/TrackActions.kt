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
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.core.ui.TrackActionCallbacks
import io.github.asterlywin.navora.player.api.PlaybackController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun rememberTrackActions(
    repository: LibraryRepository,
    controller: PlaybackController,
    onFileInfo: (Track) -> Unit,
    onSendToPlaylists: (List<Track>) -> Unit,
    onOpenQueue: () -> Unit,
    showMessage: (String) -> Unit,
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

    var pendingCopy by remember { mutableStateOf<Pair<List<Track>, Boolean>?>(null) }
    val treeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        val pending = pendingCopy
        pendingCopy = null
        if (treeUri == null || pending == null) return@rememberLauncherForActivityResult
        val (tracks, move) = pending
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    tracks.forEach { track -> copyTrackToTree(context, track, treeUri) }
                    if (move) {
                        tracks.forEach { track ->
                            runCatching {
                                context.contentResolver.delete(Uri.parse(track.uri), null, null)
                            }
                        }
                        repository.deleteTracks(tracks.map { it.id })
                    }
                }.isSuccess
            }
            showMessage(if (ok) (if (move) moveMsg else copyMsg) else failedMsg)
        }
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
                showMessage(doneMsg)
            }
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
                }.getOrNull()
                if (sender != null) {
                    pendingDelete = local
                    deleteRequestLauncher.launch(IntentSenderRequest.Builder(sender).build())
                    return@launch
                }
            }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    uris.forEach { context.contentResolver.delete(it, null, null) }
                }.onFailure { error ->
                    if (Build.VERSION.SDK_INT == 29 &&
                        error is RecoverableSecurityException
                    ) {
                        pendingDelete = local
                        deleteRequestLauncher.launch(
                            IntentSenderRequest.Builder(
                                error.userAction.actionIntent.intentSender,
                            ).build(),
                        )
                    }
                }.isSuccess
            }
            if (ok) {
                runCatching { repository.deleteTracks(local.map { it.id }) }
                showMessage(doneMsg)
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

    return remember(repository, controller) {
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
                    }.isSuccess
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
                }.onFailure { showMessage(failedMsg) }
            },
            onCopyTo = { tracks ->
                pendingCopy = tracks to false
                treeLauncher.launch(null)
            },
            onMoveTo = { tracks ->
                pendingCopy = tracks to true
                treeLauncher.launch(null)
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
                    }
                } else {
                    val ok = runCatching { setRingtone(context, track) }.isSuccess
                    showMessage(if (ok) ringtoneMsg else failedMsg)
                }
            },
            onRemoveFromDevice = { tracks -> confirmDelete = tracks },
            onSendToPlaylists = onSendToPlaylists,
            onOpenQueue = onOpenQueue,
        )
    }
}

private fun copyTrackToTree(context: Context, track: Track, treeUri: Uri) {
    val resolver = context.contentResolver
    val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
    val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
    val name = track.uri.substringAfterLast('/').substringBefore('?')
        .ifBlank { track.title }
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
    runCatching { context.contentResolver.update(uri, values, null, null) }
    android.media.RingtoneManager.setActualDefaultRingtoneUri(
        context,
        android.media.RingtoneManager.TYPE_RINGTONE,
        uri,
    )
    Log.i("TrackActions", "Ringtone set: ${track.title}")
}
