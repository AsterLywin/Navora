package io.github.asterlywin.navora.core.media

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import io.github.asterlywin.navora.core.model.Track
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Outcome of writing a `.lrc` sidecar next to a track. Never a crash. */
sealed interface SidecarWriteOutcome {
    data class Success(val fileName: String, val uri: String) : SidecarWriteOutcome

    /** No writable route to the track's folder (e.g. a MediaStore track
     *  without a SAF grant): scoped storage forbids creating the sibling. */
    data object NotWritable : SidecarWriteOutcome

    data class Failed(val reason: String) : SidecarWriteOutcome
}

/**
 * Writes lyrics as a `.lrc` file next to the audio file, only where that
 * is honestly possible:
 *  - an existing sidecar ([Track.lyricsUri]) is overwritten in place;
 *  - a SAF tree track ([Track.sourceRoot] + tree document URI) gets the
 *    file created in its parent folder under the persisted write grant,
 *    overwriting a same-named `.lrc` already there instead of duplicating;
 *  - a `file://` track writes the sibling file directly;
 *  - anything else (a plain MediaStore track) reports
 *    [SidecarWriteOutcome.NotWritable] instead of pretending.
 *
 * Nothing is written without the caller asking: no auto-save anywhere.
 */
class LyricsSidecarWriter(private val contentResolver: ContentResolver) {

    /** The `.lrc` file name a write would target, for confirm dialogs. */
    suspend fun targetName(track: Track): String = withContext(Dispatchers.IO) {
        track.lyricsUri?.let { displayName(Uri.parse(it)) }?.takeIf { it.isNotBlank() }
            ?: sidecarName(displayName(Uri.parse(track.uri)), track.title)
    }

    suspend fun write(track: Track, lyricsText: String): SidecarWriteOutcome =
        withContext(Dispatchers.IO) {
            val bytes = lyricsText.trim().toByteArray(Charsets.UTF_8)
            if (bytes.isEmpty()) {
                return@withContext SidecarWriteOutcome.Failed("empty lyrics")
            }
            try {
                track.lyricsUri?.let { existing ->
                    return@withContext overwrite(Uri.parse(existing), bytes)
                }
                val trackUri = Uri.parse(track.uri)
                when {
                    trackUri.scheme == "file" -> writeSiblingFile(track, trackUri, bytes)
                    track.sourceRoot.isNotBlank() -> writeInSafTree(track, trackUri, bytes)
                    else -> SidecarWriteOutcome.NotWritable
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                Log.w(TAG, "Sidecar write permission lost", e)
                SidecarWriteOutcome.NotWritable
            } catch (e: Exception) {
                Log.e(TAG, "Sidecar write failed", e)
                SidecarWriteOutcome.Failed(e.message ?: "write failed")
            }
        }

    private fun overwrite(uri: Uri, bytes: ByteArray): SidecarWriteOutcome {
        val out = try {
            contentResolver.openOutputStream(uri, "wt")
        } catch (e: SecurityException) {
            return SidecarWriteOutcome.NotWritable
        } ?: return SidecarWriteOutcome.NotWritable
        out.use { it.write(bytes); it.flush() }
        return SidecarWriteOutcome.Success(
            displayName(uri) ?: uri.lastPathSegment ?: "lyrics.lrc",
            uri.toString(),
        )
    }

    private fun writeSiblingFile(
        track: Track,
        trackUri: Uri,
        bytes: ByteArray,
    ): SidecarWriteOutcome {
        val audioFile = File(trackUri.path ?: return SidecarWriteOutcome.NotWritable)
        val parent = audioFile.parentFile ?: return SidecarWriteOutcome.NotWritable
        if (!parent.canWrite()) return SidecarWriteOutcome.NotWritable
        val target = File(parent, sidecarName(audioFile.name, track.title))
        target.writeBytes(bytes)
        return SidecarWriteOutcome.Success(target.name, Uri.fromFile(target).toString())
    }

    private fun writeInSafTree(
        track: Track,
        trackUri: Uri,
        bytes: ByteArray,
    ): SidecarWriteOutcome {
        val treeUri = Uri.parse(track.sourceRoot)
        if (treeUri.authority == null || treeUri.authority != trackUri.authority) {
            return SidecarWriteOutcome.NotWritable
        }
        val documentId = try {
            DocumentsContract.getDocumentId(trackUri)
        } catch (e: Exception) {
            return SidecarWriteOutcome.NotWritable
        }
        val parentId = parentDocumentId(documentId)
            ?: return SidecarWriteOutcome.NotWritable
        if (!hasPersistedWrite(treeUri)) return SidecarWriteOutcome.NotWritable

        val name = sidecarName(displayName(trackUri), track.title)
        // A same-named .lrc already in the folder is overwritten, never
        // duplicated as "song (1).lrc" by the provider.
        findChild(treeUri, parentId, name)?.let { existing ->
            return overwrite(existing, bytes)
        }
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
        // "*/*": a text/plain create makes some providers append ".txt"
        // to the requested "song.lrc" name.
        val created = DocumentsContract.createDocument(
            contentResolver, parentUri, "*/*", name,
        ) ?: return SidecarWriteOutcome.Failed("createDocument refused")
        val out = contentResolver.openOutputStream(created, "wt")
            ?: return SidecarWriteOutcome.Failed("provider refused output stream")
        out.use { it.write(bytes); it.flush() }
        // Report (and, when the provider mangled it, repair) the real name.
        var actualName = displayName(created) ?: name
        if (!actualName.equals(name, ignoreCase = true)) {
            val renamed = runCatching {
                DocumentsContract.renameDocument(contentResolver, created, name)
            }.onFailure { Log.w(TAG, "Sidecar rename failed", it) }.getOrNull()
            if (renamed != null) actualName = displayName(renamed) ?: name
            return SidecarWriteOutcome.Success(actualName, (renamed ?: created).toString())
        }
        return SidecarWriteOutcome.Success(actualName, created.toString())
    }

    private fun findChild(treeUri: Uri, parentId: String, name: String): Uri? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        )
        return try {
            contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIndex = cursor.getColumnIndex(projection[0])
                val nameIndex = cursor.getColumnIndex(projection[1])
                if (idIndex < 0 || nameIndex < 0) return@use null
                var found: Uri? = null
                while (found == null && cursor.moveToNext()) {
                    val childName = if (cursor.isNull(nameIndex)) {
                        null
                    } else {
                        cursor.getString(nameIndex)
                    }
                    if (childName != null && childName.equals(name, ignoreCase = true)) {
                        val childId = if (cursor.isNull(idIndex)) {
                            null
                        } else {
                            cursor.getString(idIndex)
                        }
                        if (childId != null) {
                            found = DocumentsContract.buildDocumentUriUsingTree(
                                treeUri, childId,
                            )
                        }
                    }
                }
                found
            }
        } catch (e: Exception) {
            Log.w(TAG, "Sidecar sibling lookup failed", e)
            null
        }
    }

    private fun hasPersistedWrite(treeUri: Uri): Boolean = try {
        contentResolver.persistedUriPermissions.any { permission ->
            permission.isWritePermission &&
                permission.uri.authority == treeUri.authority &&
                runCatching {
                    DocumentsContract.getTreeDocumentId(permission.uri) ==
                        DocumentsContract.getTreeDocumentId(treeUri)
                }.getOrDefault(false)
        }
    } catch (e: Exception) {
        Log.w(
            TAG,
            "Sidecar write-permission check failed: " +
                e.javaClass.simpleName,
        )
        false
    }

    private fun displayName(uri: Uri): String? = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null }
    } catch (e: Exception) {
        Log.w(TAG, "Sidecar display-name read failed: " + e.javaClass.simpleName)
        null
    }

    companion object {
        private const val TAG = "LyricsSidecarWriter"

        /**
         * `song.mp3` -> `song.lrc`. Falls back to the (sanitized) title
         * when the file name is unknown, e.g. a MediaStore numeric id.
         */
        internal fun sidecarName(fileName: String?, title: String): String {
            val base = fileName
                ?.substringAfterLast('/')
                ?.substringBeforeLast('.', "")
                ?.trim()
                ?.takeIf { it.isNotEmpty() && !it.all { ch -> ch.isDigit() } }
                ?: title.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_")
                    .trim().trim('.', ' ').take(120).ifBlank { "lyrics" }
            return "$base.lrc"
        }

        /**
         * Parent folder document id of a SAF document id
         * (`primary:Music/song.mp3` -> `primary:Music`; a root-level
         * `primary:song.mp3` -> `primary:`). Null when there is no parent.
         */
        internal fun parentDocumentId(documentId: String): String? {
            val slash = documentId.lastIndexOf('/')
            if (slash > 0) return documentId.substring(0, slash)
            val colon = documentId.indexOf(':')
            if (colon >= 0 && documentId.length > colon + 1) {
                return documentId.substring(0, colon + 1)
            }
            return null
        }
    }
}
