package io.github.asterlywin.navora.core.ui

import android.app.Activity
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.github.asterlywin.navora.core.media.TagChanges
import io.github.asterlywin.navora.core.media.TagEditOutcome
import io.github.asterlywin.navora.core.media.TagEditor
import io.github.asterlywin.navora.core.media.editTagsWithConsent
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * A tag edit that can ask Android for MediaStore write consent and
 * retry itself on grant (see editTagsWithConsent in core/media).
 * [onRewriteStarted]/[onRewriteFinished] bracket the whole attempt so
 * the player can guard the currently-playing file; the finished flag
 * says whether bytes were actually rewritten (false = consent denied
 * or refused before any write, playback needs no reopen).
 */
class TagEditWithConsent internal constructor(
    private val run: suspend (
        uri: Uri,
        changes: TagChanges,
        onRewriteStarted: () -> Unit,
        onRewriteFinished: (fileRewritten: Boolean) -> Unit,
    ) -> TagEditOutcome,
) {
    suspend fun edit(
        uri: Uri,
        changes: TagChanges,
        onRewriteStarted: () -> Unit = {},
        onRewriteFinished: (fileRewritten: Boolean) -> Unit = {},
    ): TagEditOutcome = run(uri, changes, onRewriteStarted, onRewriteFinished)
}

@Composable
fun rememberTagEditWithConsent(editor: TagEditor?): TagEditWithConsent {
    val context = LocalContext.current
    // One consent dialog at a time: the continuation of the edit that
    // launched it. A second launch while one is pending is refused
    // (returns false) rather than orphaning the first edit.
    val pending = remember { arrayOfNulls<(Boolean) -> Unit>(1) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val resume = pending[0]
        pending[0] = null
        resume?.invoke(result.resultCode == Activity.RESULT_OK)
    }
    return remember(editor, context) {
        TagEditWithConsent { uri, changes, onRewriteStarted, onRewriteFinished ->
            var writeStarted = false
            onRewriteStarted()
            try {
                if (editor == null) {
                    return@TagEditWithConsent TagEditOutcome.Failed("no tag editor")
                }
                editTagsWithConsent(
                    uri = uri,
                    sdkInt = Build.VERSION.SDK_INT,
                    edit = {
                        editor.editTags(uri, changes) { writeStarted = true }
                    },
                    createWriteRequest = { target ->
                        if (Build.VERSION.SDK_INT >= 30) {
                            runCatching {
                                MediaStore.createWriteRequest(
                                    context.contentResolver,
                                    listOf(target),
                                ).intentSender
                            }.onFailure {
                                Log.e(TAG, "createWriteRequest failed", it)
                            }.getOrNull()
                        } else {
                            null
                        }
                    },
                    launchConsent = { sender: IntentSender ->
                        suspendCancellableCoroutine { continuation ->
                            if (pending[0] != null) {
                                continuation.resume(false)
                                return@suspendCancellableCoroutine
                            }
                            pending[0] = { granted ->
                                if (continuation.isActive) {
                                    continuation.resume(granted)
                                }
                            }
                            continuation.invokeOnCancellation {
                                if (pending[0] != null) pending[0] = null
                            }
                            runCatching {
                                launcher.launch(
                                    IntentSenderRequest.Builder(sender).build(),
                                )
                            }.onFailure {
                                Log.e(TAG, "Consent launch failed", it)
                                pending[0] = null
                                if (continuation.isActive) {
                                    continuation.resume(false)
                                }
                            }
                        }
                    },
                )
            } finally {
                onRewriteFinished(writeStarted)
            }
        }
    }
}

private const val TAG = "TagEditConsent"
