package io.github.asterlywin.navora.core.media

import android.content.ContentResolver
import android.net.Uri
import android.util.Log
import io.github.asterlywin.navora.core.lyrics.LrcParser
import io.github.asterlywin.navora.core.lyrics.LyricsDocument
import io.github.asterlywin.navora.core.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Local lyrics only (online lyrics are phase 7): the sidecar .lrc/.txt next
 * to the file and the embedded USLT/Vorbis lyrics inside it. Whichever the
 * user prefers is tried first; the other is the fallback. Hostile or missing
 * files yield null, never a crash.
 */
class LyricsLoader(
    private val contentResolver: ContentResolver,
    private val tagEditor: TagEditor,
) {

    suspend fun load(track: Track, preferSidecar: Boolean = true): LyricsDocument? =
        withContext(Dispatchers.IO) {
            val sidecar: suspend () -> LyricsDocument? = {
                track.lyricsUri?.let { readSidecar(Uri.parse(it)) }
            }
            val embedded: suspend () -> LyricsDocument? = {
                val tags = tagEditor.readTags(Uri.parse(track.uri))
                tags?.lyrics?.takeIf { it.isNotBlank() }?.let { LrcParser.parse(it) }
                    ?.takeIf { it.lines.isNotEmpty() }
            }
            try {
                if (preferSidecar) sidecar() ?: embedded() else embedded() ?: sidecar()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Lyrics load failed", e)
                null
            }
        }

    private fun readSidecar(uri: Uri): LyricsDocument? {
        val bytes = try {
            contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(64 * 1024)
                val out = java.io.ByteArrayOutputStream()
                var zeroReads = 0
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (n == 0) {
                        if (++zeroReads > 100) break else continue
                    }
                    zeroReads = 0
                    if (out.size() + n > MAX_LYRICS_BYTES) return null
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Sidecar lyrics unreadable", e)
            null
        } ?: return null
        // LRC files in the wild are UTF-8, sometimes with BOM, sometimes
        // legacy Windows-1256 for Persian. Try UTF-8 strictly, then fall back.
        val text = decodeText(bytes) ?: return null
        return LrcParser.parse(text).takeIf { it.lines.isNotEmpty() }
    }

    private fun decodeText(bytes: ByteArray): String? {
        val stripped = if (
            bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            bytes.copyOfRange(3, bytes.size)
        } else {
            bytes
        }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(stripped)).toString()
        } catch (e: Exception) {
            runCatching { String(stripped, charset("windows-1256")) }.getOrNull()
        }
    }

    companion object {
        private const val TAG = "LyricsLoader"
        const val MAX_LYRICS_BYTES = 1024 * 1024
    }
}
