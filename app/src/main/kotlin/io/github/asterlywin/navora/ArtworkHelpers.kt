package io.github.asterlywin.navora
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import android.os.Build
import androidx.compose.foundation.layout.size
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.ui.Artwork
import io.github.asterlywin.navora.sources.network.javaProxyFor
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal fun decodeCoverBitmap(context: Context, track: Track): Bitmap? {
    val sizePx = 96
    track.artworkUri?.let { artwork ->
        val uri = runCatching { Uri.parse(artwork) }.getOrNull()
        if (uri != null) {
            val bitmap = runCatching {
                if (Build.VERSION.SDK_INT >= 29) {
                    context.contentResolver.loadThumbnail(
                        uri, android.util.Size(sizePx, sizePx), null,
                    )
                } else {
                    null
                }
            }.getOrNull() ?: runCatching {
                val bounds = BitmapFactory.Options()
                    .apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    null
                } else {
                    var sample = 1
                    while (
                        bounds.outWidth / (sample * 2) >= sizePx &&
                        bounds.outHeight / (sample * 2) >= sizePx
                    ) {
                        sample *= 2
                    }
                    context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(
                            it, null,
                            BitmapFactory.Options()
                                .apply { inSampleSize = sample },
                        )
                    }
                }
            }.getOrNull()
            if (bitmap != null) return bitmap
        }
    }
    // No usable artwork URI: the embedded picture, sampled down.
    val uri = runCatching { Uri.parse(track.uri) }.getOrNull() ?: return null
    val bytes = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.embeddedPicture
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (
        bounds.outWidth / (sample * 2) >= sizePx &&
        bounds.outHeight / (sample * 2) >= sizePx
    ) {
        sample *= 2
    }
    return BitmapFactory.decodeByteArray(
        bytes, 0, bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    )
}

/**
 * Full-resolution embedded cover for the now-playing surface.
 * MediaStore's albumart URI is a downscaled thumbnail (the blurry-cover
 * report); the picture inside the file is the real source. Retriever
 * first (cheap), tag parser as fallback (FLAC/Opus etc.). IO only.
 */
internal suspend fun fullArtworkUri(
    context: Context,
    container: AppContainer,
    track: Track,
): String? = withContext(Dispatchers.IO) {
    val uri = runCatching { Uri.parse(track.uri) }.getOrNull()
        ?: return@withContext null
    val retrieverBytes = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.embeddedPicture
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull()
    val bytes = retrieverBytes?.takeIf { it.isNotEmpty() }
        ?: container.tagEditor.readTags(uri)?.artwork
    bytes?.takeIf { it.isNotEmpty() }?.let {
        writeArtworkCacheFile(context, it, track.uri)
    }
}

/**
 * Writes embedded artwork bytes to a downsampled (<=1600px) cache file and
 * returns its file:// URI. Call off the main thread.
 */
internal fun writeArtworkCacheFile(
    context: Context,
    bytes: ByteArray,
    keySeed: String,
): String? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sampleSize = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > 1600) {
        sampleSize *= 2
    }
    val bitmap = BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sampleSize },
    ) ?: return@runCatching null
    val dir = java.io.File(context.cacheDir, "artwork").apply { mkdirs() }
    val name = "cover-" + (keySeed.hashCode().toLong() and 0xFFFF_FFFFL) +
        "-" + bytes.size + "-" + bytes.contentHashCode() + "-1600.jpg"
    val file = java.io.File(dir, name)
    if (file.exists() && file.length() > 0) {
        // LRU touch, mirroring the service writer: active covers
        // survive pruning regardless of when they were first written.
        runCatching { file.setLastModified(System.currentTimeMillis()) }
    } else {
        java.io.FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        pruneArtworkCacheDir(dir, keep = file)
    }
    Uri.fromFile(file).toString()
}.onFailure { Log.e("NavoraApp", "Artwork cache write failed", it) }.getOrNull()

/** Cached-cover cap, matching the service writer's ArtworkCache. */
internal const val ARTWORK_CACHE_MAX_FILES = 200

/**
 * Bound the shared artwork cache dir (one <=1600px JPEG per track
 * ever played was unbounded): beyond the cap, delete oldest covers
 * by mtime, always keeping [keep]. Call off the main thread; the
 * extraction path that calls this already runs on IO.
 */
internal fun pruneArtworkCacheDir(dir: java.io.File, keep: java.io.File? = null) {
    runCatching {
        val covers = dir.listFiles { file ->
            file.isFile && file.name.startsWith("cover-") &&
                file.name.endsWith("-1600.jpg")
        } ?: return
        if (covers.size <= ARTWORK_CACHE_MAX_FILES) return
        covers.sortedBy { it.lastModified() }
            .dropLast(ARTWORK_CACHE_MAX_FILES)
            .forEach { file ->
                if (file != keep) file.delete()
            }
    }.onFailure { Log.w("NavoraApp", "Artwork cache prune failed", it) }
}

/**
 * W7 "Import playlist from URL…": one bounded HTTP(S) GET. Only http/https
 * with a real host, 10s connect/read timeouts, 2MB hard cap (declared and
 * streamed), non-2xx and every failure come back null — the caller shows
 * the import-failed message. Runs on IO; cancellation is rethrown.
 */
internal suspend fun fetchPlaylistTextFromUrl(
    rawUrl: String,
    userAgent: String,
    proxyProvider: () -> Pair<ProxyConfig, String?> = { ProxyConfig() to null },
): String? = withContext(Dispatchers.IO) {
    val url = runCatching { URL(rawUrl.trim()) }.getOrNull()
        ?: return@withContext null
    if (url.protocol != "http" && url.protocol != "https") {
        return@withContext null
    }
    if (url.host.isNullOrBlank()) return@withContext null
    val (proxyConfig, proxyPassword) = proxyProvider()
    val javaProxy = proxyConfig.javaProxyFor(url.host, proxyPassword)
    val connection = runCatching {
        (if (javaProxy == null) url.openConnection() else url.openConnection(javaProxy))
            as HttpURLConnection
    }.getOrNull() ?: return@withContext null
    try {
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", userAgent)
        connection.setRequestProperty(
            "Accept",
            "audio/x-mpegurl, application/x-mpegurl, text/plain, */*",
        )
        if (connection.responseCode !in 200..299) return@withContext null
        if (connection.contentLengthLong > PLAYLIST_FETCH_MAX_BYTES) {
            return@withContext null
        }
        val charset = connection.contentType
            ?.substringAfter("charset=", "")
            ?.substringBefore(';')
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.let { name -> runCatching { charset(name) }.getOrNull() }
            ?: Charsets.UTF_8
        val bytes = connection.inputStream.use { input ->
            val buffer = ByteArray(64 * 1024)
            val output = java.io.ByteArrayOutputStream()
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                if (output.size() + read > PLAYLIST_FETCH_MAX_BYTES) {
                    return@withContext null
                }
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
        bytes.toString(charset)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("NavoraApp", "Playlist URL fetch failed", e)
        null
    } finally {
        connection.disconnect()
    }
}

internal const val PLAYLIST_FETCH_MAX_BYTES = 2 * 1024 * 1024

/**
 * Display name of a picked SAF tree root for the suggested playlist name;
 * falls back to the last path segment of the tree document id. Call off
 * the main thread (provider query).
 */
