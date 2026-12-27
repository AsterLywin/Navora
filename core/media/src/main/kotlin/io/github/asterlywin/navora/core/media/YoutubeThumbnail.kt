package io.github.asterlywin.navora.core.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * YouTube-thumbnail cover fallback.
 *
 * YouTube rips (the common Telegram-bot download) often carry no
 * embedded cover at all — the picture shown in Telegram is its own
 * audio thumbnail, not part of the file — but the comment tag holds
 * the watch URL. The cover editor offers an explicit "fetch YouTube
 * thumbnail" action for exactly those tracks (explicit tap, like the
 * online-lyrics fetch: no silent network calls, nothing fetched
 * during scans). The fetched image becomes the pending cover in the
 * editor; saving embeds it into the file like any picked cover.
 */
object YoutubeThumbnail {

    private val ID_PATTERN = Regex("[A-Za-z0-9_-]{11}")

    private val URL_PATTERNS = listOf(
        // youtube.com/watch?v=ID (also music./m./www., extra params)
        Regex(
            """(?:youtube\.com|youtube-nocookie\.com)/watch\?[^ \t\r\n]*?\bv=([A-Za-z0-9_-]{11})""",
            RegexOption.IGNORE_CASE,
        ),
        // youtu.be/ID
        Regex("""youtu\.be/([A-Za-z0-9_-]{11})""", RegexOption.IGNORE_CASE),
        // youtube.com/shorts/ID, /embed/ID, /live/ID, /v/ID
        Regex(
            """youtube\.com/(?:shorts|embed|live|v)/([A-Za-z0-9_-]{11})""",
            RegexOption.IGNORE_CASE,
        ),
    )

    /** Video id from a comment/description text, or null. */
    fun videoIdIn(text: String?): String? {
        if (text.isNullOrBlank()) return null
        for (pattern in URL_PATTERNS) {
            val id = pattern.find(text)?.groupValues?.getOrNull(1) ?: continue
            if (ID_PATTERN.matches(id)) return id
        }
        return null
    }

    /** Thumbnail URLs in preference order (maxres may not exist). */
    fun thumbnailUrls(videoId: String): List<String> = listOf(
        "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg",
        "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
    )

    /**
     * Download the thumbnail and center-crop the 16:9 frame to a
     * square JPEG (covers are square everywhere in the app). Blocking
     * IO — call from Dispatchers.IO. Null on any failure; the 120x90
     * placeholder YouTube serves for a missing maxres is rejected by
     * size so the hq fallback gets its chance.
     */
    fun fetchSquareJpeg(videoId: String): ByteArray? {
        for (url in thumbnailUrls(videoId)) {
            val bytes = download(url) ?: continue
            val bitmap = runCatching {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull() ?: continue
            if (bitmap.width < 320 || bitmap.height < 180) continue
            val side = minOf(bitmap.width, bitmap.height)
            val cropped = Bitmap.createBitmap(
                bitmap,
                (bitmap.width - side) / 2,
                (bitmap.height - side) / 2,
                side,
                side,
            )
            val out = ByteArrayOutputStream()
            val ok = cropped.compress(Bitmap.CompressFormat.JPEG, 90, out)
            if (ok && out.size() > 0) return out.toByteArray()
        }
        return null
    }

    private fun download(url: String): ByteArray? = try {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("User-Agent", "Navora")
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                null
            } else {
                connection.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(64 * 1024)
                    var total = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_THUMBNAIL_BYTES) return null
                        out.write(buffer, 0, read)
                    }
                    out.toByteArray().takeIf { it.isNotEmpty() }
                }
            }
        } finally {
            connection.disconnect()
        }
    } catch (e: Exception) {
        Log.w(TAG, "YouTube thumbnail download failed for $url", e)
        null
    }

    private const val TAG = "YoutubeThumbnail"
    private const val MAX_THUMBNAIL_BYTES = 8 * 1024 * 1024
}
