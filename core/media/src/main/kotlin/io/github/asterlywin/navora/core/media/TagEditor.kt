package io.github.asterlywin.navora.core.media

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Outcome of a tag edit on the user's real file. Never a crash. */
sealed interface TagEditOutcome {
    data class Success(val tags: AudioTags) : TagEditOutcome
    data class Unsupported(val format: AudioTagFormat) : TagEditOutcome
    data object ReadOnly : TagEditOutcome
    data object TooLarge : TagEditOutcome
    data object PermissionLost : TagEditOutcome
    data class Failed(val reason: String) : TagEditOutcome
}

/**
 * Reads tags independently of MediaStore and writes them back atomically:
 * the original is copied to a private backup, the edited bytes are built and
 * re-parsed in memory, written over the document, then read back and hash
 * checked. Any failure restores the backup before reporting. The user's file
 * is never left half-written by a parse error.
 */
class TagEditor(
    private val contentResolver: ContentResolver,
    private val cacheDir: File,
) {

    suspend fun readTags(uri: Uri, fileName: String? = null): AudioTags? =
        withContext(Dispatchers.IO) {
            try {
                val bytes = readCapped(uri, MAX_TAG_READ_BYTES) ?: return@withContext null
                AudioTagCodec.read(bytes, fileName ?: displayName(uri), mimeType(uri))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Tag read failed", e)
                null
            }
        }

    suspend fun editTags(
        uri: Uri,
        changes: TagChanges,
        fileName: String? = null,
    ): TagEditOutcome = withContext(Dispatchers.IO) {
        val name = fileName ?: displayName(uri)
        val mime = mimeType(uri)
        var backup: File? = null
        try {
            val size = documentSize(uri)
            if (size != null && size > MAX_EDIT_BYTES) return@withContext TagEditOutcome.TooLarge
            if (!isWritable(uri)) return@withContext TagEditOutcome.ReadOnly

            val original = readCapped(uri, MAX_EDIT_BYTES)
                ?: return@withContext TagEditOutcome.TooLarge
            if (original.isEmpty()) return@withContext TagEditOutcome.Failed("empty file")

            when (val result = AudioTagCodec.write(original, changes, name, mime)) {
                is TagWriteResult.Unsupported ->
                    return@withContext TagEditOutcome.Unsupported(result.format)
                is TagWriteResult.Invalid ->
                    return@withContext TagEditOutcome.Failed(result.reason)
                is TagWriteResult.Success -> {
                    if (result.bytes.contentEquals(original)) {
                        return@withContext TagEditOutcome.Success(
                            AudioTagCodec.read(original, name, mime),
                        )
                    }
                    // Backup first: only then touch the user's file.
                    backup = File(cacheDir, "tag-backup-${System.nanoTime()}.bin")
                    FileOutputStream(backup).use { it.write(original) }

                    writeDocument(uri, result.bytes)

                    // Verify what actually landed; restore on any mismatch.
                    val landed = readCapped(uri, MAX_EDIT_BYTES)
                    if (landed == null || !sha256(landed).contentEquals(sha256(result.bytes))) {
                        restore(uri, backup)
                        return@withContext TagEditOutcome.Failed("verify failed, restored")
                    }
                    TagEditOutcome.Success(AudioTagCodec.read(result.bytes, name, mime))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            Log.w(TAG, "Tag edit permission lost", e)
            backup?.let { runCatching { restore(uri, it) } }
            TagEditOutcome.PermissionLost
        } catch (e: Exception) {
            Log.e(TAG, "Tag edit failed", e)
            backup?.let { runCatching { restore(uri, it) } }
            TagEditOutcome.Failed(e.message ?: "write failed")
        } finally {
            backup?.delete()
        }
    }

    private fun writeDocument(uri: Uri, bytes: ByteArray) {
        // "wt" truncates then writes; the backup above is the safety net.
        val out = contentResolver.openOutputStream(uri, "wt")
            ?: throw IllegalStateException("provider refused output stream")
        out.use { it.write(bytes); it.flush() }
    }

    private fun restore(uri: Uri, backup: File) {
        val bytes = backup.readBytes()
        writeDocument(uri, bytes)
    }

    private fun readCapped(uri: Uri, cap: Int): ByteArray? {
        val input = contentResolver.openInputStream(uri) ?: return null
        return input.use { readCapped(it, cap) }
    }

    private fun readCapped(input: InputStream, cap: Int): ByteArray? {
        val buffer = ByteArray(64 * 1024)
        val out = java.io.ByteArrayOutputStream()
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (n == 0) continue
            if (out.size() + n > cap) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun displayName(uri: Uri): String? = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null }
            ?: uri.lastPathSegment
    } catch (e: Exception) {
        uri.lastPathSegment
    }

    private fun documentSize(uri: Uri): Long? = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
    } catch (e: Exception) {
        null
    }

    private fun mimeType(uri: Uri): String? = try {
        contentResolver.getType(uri)
    } catch (e: Exception) {
        null
    }

    private fun isWritable(uri: Uri): Boolean {
        // Persisted SAF grants carry the write flag; MediaStore audio on
        // Android 11+ needs user consent we do not fake here.
        val persisted = contentResolver.persistedUriPermissions
        val match = persisted.firstOrNull { uri.toString().startsWith(it.uri.toString()) }
        if (match != null) return match.isWritePermission
        return try {
            // Probe without truncating: "wa" appends nothing on open.
            contentResolver.openOutputStream(uri, "wa")?.use { } != null
        } catch (e: Exception) {
            false
        }
    }

    private fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    companion object {
        private const val TAG = "TagEditor"

        /** Tag headers live at the start; reading more is waste. */
        const val MAX_TAG_READ_BYTES = 8 * 1024 * 1024

        /** Whole-file edit cap: beyond this we refuse instead of risking OOM. */
        const val MAX_EDIT_BYTES = 256 * 1024 * 1024
    }
}
