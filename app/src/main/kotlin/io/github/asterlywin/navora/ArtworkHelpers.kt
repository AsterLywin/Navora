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

/**
 * Tracks whose cover already failed to decode in this process
 * (corrupt embedded JPEG etc.). Without this, every track change
 * back to such a track re-ran the failing decode and re-logged
 * "Corrupt JPEG data" (diagnostic log 2027-01-01). Keyed by file
 * version + artwork URI + reload generation, so a tag edit or an
 * explicit artwork reload retries. Bounded; oldest entries drop.
 */
private val undecodableCoverKeys =
    java.util.Collections.synchronizedSet(
        object : LinkedHashSet<String>() {
            override fun add(element: String): Boolean {
                if (size >= 512) clear()
                return super.add(element)
            }
        },
    )

internal fun decodeCoverBitmap(context: Context, track: Track): Bitmap? {
    val key = track.uri + "|" + track.sizeBytes + "|" +
        track.artworkUri + "|" +
        io.github.asterlywin.navora.core.media.ArtworkReloadSignal
            .currentGeneration()
    if (key in undecodableCoverKeys) return null
    val bitmap = decodeCoverBitmapUncached(context, track)
    if (bitmap == null) undecodableCoverKeys.add(key)
    return bitmap
}

private fun decodeCoverBitmapUncached(context: Context, track: Track): Bitmap? {
    val sizePx = 96
    track.artworkUri?.let { artwork ->
        val uri = Uri.parse(artwork)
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
    // No usable artwork URI: the embedded picture, sampled down.
    val uri = Uri.parse(track.uri)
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
/** Process-wide full-cover cache: track uri+size -> cache file uri. */
private val fullArtworkMemoryCache =
    java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(64, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, String>,
            ): Boolean = size > 64
        },
    )

internal fun artworkCachePrefix(keySeed: String): String =
    "cover-" + (keySeed.hashCode().toLong() and 0xFFFF_FFFFL) + "-"

internal fun artworkCacheFileName(keySeed: String, sizeBytes: Long): String =
    artworkCachePrefix(keySeed) + sizeBytes + "-1600.jpg"

/**
 * Negative-cache marker for a file version with no usable embedded
 * cover (missing or corrupt picture). Same keying as the cache file:
 * a tag edit changes the size and therefore the marker name, so a
 * fixed cover is picked up without any manual clearing.
 */
internal fun artworkNoneMarkerName(keySeed: String, sizeBytes: Long): String =
    artworkCachePrefix(keySeed) + sizeBytes + "-1600.none"

private fun artworkCacheDir(context: Context): java.io.File =
    java.io.File(context.cacheDir, "artwork")

/**
 * Reload generation the .none markers were last purged for. An
 * explicit artwork reload must retry even a known-corrupt cover
 * (the user may have fixed the file externally at the same size),
 * so the first lookup after a generation change drops all markers.
 */
@Volatile
private var noneMarkersPurgedForGeneration: Long =
    io.github.asterlywin.navora.core.media.ArtworkReloadSignal
        .currentGeneration()

internal fun hasKnownNoFullArtwork(context: Context, track: Track): Boolean {
    val generation =
        io.github.asterlywin.navora.core.media.ArtworkReloadSignal
            .currentGeneration()
    if (generation != noneMarkersPurgedForGeneration) {
        noneMarkersPurgedForGeneration = generation
        runCatching {
            artworkCacheDir(context).listFiles { file ->
                file.isFile && file.name.endsWith("-1600.none")
            }?.forEach { it.delete() }
        }
        return false
    }
    return java.io.File(
        artworkCacheDir(context),
        artworkNoneMarkerName(track.uri, track.sizeBytes),
    ).isFile
}

internal fun markNoFullArtwork(context: Context, track: Track) {
    runCatching {
        val dir = artworkCacheDir(context).apply { mkdirs() }
        java.io.File(
            dir, artworkNoneMarkerName(track.uri, track.sizeBytes),
        ).writeBytes(ByteArray(0))
    }
}

/**
 * Already-extracted full cover for [track], or null. Checked BEFORE
 * opening the audio file: extraction (retriever + embedded bytes +
 * up-to-1600px decode) used to run on every track change and for
 * both carousel neighbors even when the cache file already existed,
 * competing with the transition animation on weak devices. The
 * size-aware name misses after a tag edit changes the file size;
 * legacy names (bytes-derived) are honoured as a fallback.
 */
internal fun cachedFullArtworkUri(context: Context, track: Track): String? {
    val memoryKey = track.uri + "|" + track.sizeBytes
    fullArtworkMemoryCache[memoryKey]?.let { return it }
    val dir = java.io.File(context.cacheDir, "artwork")
    val exact = java.io.File(
        dir, artworkCacheFileName(track.uri, track.sizeBytes),
    )
    val hit = when {
        exact.isFile && exact.length() > 0 -> exact
        else -> dir.listFiles { file ->
            file.isFile &&
                file.name.startsWith(artworkCachePrefix(track.uri)) &&
                file.name.endsWith("-1600.jpg") && file.length() > 0
        }?.maxByOrNull { it.lastModified() }
    } ?: return null
    runCatching { hit.setLastModified(System.currentTimeMillis()) }
    return Uri.fromFile(hit).toString().also {
        fullArtworkMemoryCache[memoryKey] = it
    }
}

internal suspend fun fullArtworkUri(
    context: Context,
    container: AppContainer,
    track: Track,
): String? = withContext(Dispatchers.IO) {
    cachedFullArtworkUri(context, track)?.let { return@withContext it }
    // Known missing/corrupt embedded cover for this file version:
    // do not re-open the audio file and re-run the failing decode
    // on every track change / carousel neighbour (the repeated
    // "Corrupt JPEG data" of the 2027-01-01 diagnostic log).
    if (hasKnownNoFullArtwork(context, track)) return@withContext null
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
    val written = bytes?.takeIf { it.isNotEmpty() }?.let {
        writeArtworkCacheFile(context, it, track.uri, track.sizeBytes)
            ?.also { uriString ->
                fullArtworkMemoryCache[
                    track.uri + "|" + track.sizeBytes
                ] = uriString
            }
    }
    if (written == null) markNoFullArtwork(context, track)
    written
}

/**
 * Writes embedded artwork bytes to a downsampled (<=1600px) cache file and
 * returns its file:// URI. Call off the main thread.
 */
internal fun writeArtworkCacheFile(
    context: Context,
    bytes: ByteArray,
    keySeed: String,
    sizeBytes: Long = 0L,
): String? = runCatching {
    // Existence first: decoding up to 1600px only to discover the
    // cache file already exists was pure transition-time waste.
    val dir = java.io.File(context.cacheDir, "artwork").apply { mkdirs() }
    val file = java.io.File(dir, artworkCacheFileName(keySeed, sizeBytes))
    if (file.exists() && file.length() > 0) {
        runCatching { file.setLastModified(System.currentTimeMillis()) }
        java.io.File(dir, artworkNoneMarkerName(keySeed, sizeBytes)).delete()
        return@runCatching Uri.fromFile(file).toString()
    }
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
    java.io.FileOutputStream(file).use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
    }
    java.io.File(dir, artworkNoneMarkerName(keySeed, sizeBytes)).delete()
    pruneArtworkCacheDir(dir, keep = file)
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
                (file.name.endsWith("-1600.jpg") ||
                    file.name.endsWith("-1600.none"))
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
