@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import io.github.asterlywin.navora.core.media.ArtworkReloadSignal
import java.io.File
import java.io.FileOutputStream

/**
 * Full-resolution embedded-artwork cache shared with the app UI.
 *
 * MediaStore's albumart URI is a downscaled thumbnail (the blurry-cover
 * report), so the notification must prefer the picture inside the file.
 * The app already writes those pictures to `cacheDir/artwork/` as
 * `cover-<unsigned uri hash>-<byte size>-<byte hash>-1600.jpg`
 * (<=1600px, JPEG 92); this object reads and writes exactly that scheme
 * so both sides share one cache instead of extracting twice.
 */
internal object ArtworkCache {

    private const val TAG = "ArtworkCache"
    private const val DIR_NAME = "artwork"
    private const val SUFFIX = "-1600.jpg"

    /** Embedded pictures larger than this are not decoded (hostile tags). */
    private const val MAX_EMBEDDED_BYTES = 32 * 1024 * 1024

    /** Longest edge of a cached cover, matching the app UI's writer. */
    const val MAX_CACHED_EDGE_PX = 1600

    /** Cached-cover cap; oldest by mtime are pruned beyond it. */
    const val MAX_CACHED_FILES = 200

    fun dir(context: Context): File = File(context.cacheDir, DIR_NAME)

    /** File-name prefix every cached cover of [trackUri] shares. */
    fun keyPrefix(trackUri: String): String =
        "cover-" + (trackUri.hashCode().toLong() and 0xFFFF_FFFFL) + "-"

    /** Exact cache file name for [bytes] extracted from [keySeed] (a track URI). */
    fun cacheFileName(keySeed: String, bytes: ByteArray): String =
        keyPrefix(keySeed) + bytes.size + "-" + bytes.contentHashCode() + SUFFIX

    /**
     * Negative-cache marker for a file version with no usable
     * embedded cover (missing or corrupt picture, diagnostic log
     * 2027-01-01). Same name the app UI writes
     * (`cover-<hash>-<file size>-1600.none`), so both sides share
     * one verdict: a tag edit changes the size, misses the marker
     * and re-extracts; an explicit artwork reload purges markers.
     */
    fun noneMarkerName(trackUri: String, sizeBytes: Long): String =
        keyPrefix(trackUri) + sizeBytes + "-1600.none"

    @Volatile
    private var noneMarkersPurgedForGeneration: Long =
        ArtworkReloadSignal.currentGeneration()

    /** True when this file version is already known to have no usable cover. */
    fun hasKnownNone(dir: File, trackUri: String, sizeBytes: Long): Boolean {
        val generation = ArtworkReloadSignal.currentGeneration()
        if (generation != noneMarkersPurgedForGeneration) {
            noneMarkersPurgedForGeneration = generation
            dir.listFiles { file ->
                file.isFile && file.name.endsWith("-1600.none")
            }?.forEach { it.delete() }
            return false
        }
        return File(dir, noneMarkerName(trackUri, sizeBytes)).isFile
    }

    /**
     * Record the no-usable-cover verdict. Returns true only for the
     * first recording, so callers log the corrupt cover once.
     */
    fun markKnownNone(dir: File, trackUri: String, sizeBytes: Long): Boolean =
        runCatching {
            dir.mkdirs()
            val marker = File(dir, noneMarkerName(trackUri, sizeBytes))
            if (marker.isFile) {
                false
            } else {
                marker.writeBytes(ByteArray(0))
                true
            }
        }.getOrDefault(false)

    /**
     * Artwork URIs whose notification decode already failed in this
     * process (corrupt MediaStore thumbnail etc.). Without this,
     * every notification repaint re-ran the failing decode.
     * Cleared when the artwork reload generation changes.
     */
    private val failedDecodeUris: MutableSet<String> =
        java.util.Collections.synchronizedSet(LinkedHashSet())

    @Volatile
    private var failedDecodesClearedForGeneration: Long =
        ArtworkReloadSignal.currentGeneration()

    fun isDecodeKnownFailed(uri: String): Boolean {
        val generation = ArtworkReloadSignal.currentGeneration()
        if (generation != failedDecodesClearedForGeneration) {
            failedDecodesClearedForGeneration = generation
            failedDecodeUris.clear()
            return false
        }
        return uri in failedDecodeUris
    }

    /** Returns true only the first time [uri] is recorded. */
    fun markDecodeFailed(uri: String): Boolean = synchronized(failedDecodeUris) {
        if (failedDecodeUris.size >= 512) failedDecodeUris.clear()
        failedDecodeUris.add(uri)
    }

    /** The track prefix a cache file name belongs to, or null if not a cover. */
    fun prefixOf(fileName: String): String? {
        if (!fileName.startsWith("cover-") || !fileName.endsWith(SUFFIX)) return null
        // cover-<unsigned>-<size>-<hash>-1600.jpg; the hash may be negative,
        // so the prefix ends at the second '-' from the left.
        val secondDash = fileName.indexOf('-', startIndex = "cover-".length)
        if (secondDash < 0) return null
        return fileName.substring(0, secondDash + 1)
    }

    /**
     * Index a directory listing by track prefix. When several covers exist
     * for one track (the file's picture changed), the newest wins; empty
     * files (interrupted writes) never count.
     */
    fun buildIndex(files: List<File>): Map<String, File> {
        val index = mutableMapOf<String, File>()
        for (file in files) {
            if (file.length() <= 0L) continue
            val prefix = prefixOf(file.name) ?: continue
            val existing = index[prefix]
            if (existing == null || file.lastModified() >= existing.lastModified()) {
                index[prefix] = file
            }
        }
        return index
    }

    /** Newest cached cover for [trackUri] in [dir], or null. Lists [dir] once. */
    fun findCached(dir: File, trackUri: String): File? {
        val files = dir.listFiles() ?: return null
        return buildIndex(files.asList())[keyPrefix(trackUri)]
    }

    /**
     * Write embedded [bytes] to the shared cache (downsampled to
     * <=[MAX_CACHED_EDGE_PX], JPEG 92) and return the file. IO only.
     * The write goes through a temp file + rename so a concurrent reader
     * (toMediaItem's glob) never sees a half-written cover.
     */
    fun writeCacheFile(dir: File, bytes: ByteArray, keySeed: String): File? =
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize >
                MAX_CACHED_EDGE_PX
            ) {
                sampleSize *= 2
            }
            val bitmap = BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sampleSize },
            ) ?: return@runCatching null
            dir.mkdirs()
            val file = File(dir, cacheFileName(keySeed, bytes))
            if (file.exists() && file.length() > 0L) {
                // LRU touch: a cover in active use must not be the
                // next prune victim just because it was written early.
                file.setLastModified(System.currentTimeMillis())
                return@runCatching file
            }
            val temp = File(dir, file.name + ".tmp")
            FileOutputStream(temp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            if (!temp.renameTo(file)) {
                temp.delete()
                return@runCatching null
            }
            // A usable cover supersedes any earlier none verdict for
            // this track (markers are size-keyed; drop them all).
            dir.listFiles { candidate ->
                candidate.isFile &&
                    candidate.name.startsWith(keyPrefix(keySeed)) &&
                    candidate.name.endsWith("-1600.none")
            }?.forEach { it.delete() }
            pruneDir(dir, keep = file)
            file
        }.onFailure { Log.e(TAG, "Artwork cache write failed", it) }.getOrNull()

    /**
     * Bound the shared artwork dir: beyond [MAX_CACHED_FILES] covers,
     * delete oldest by mtime (the just-written [keep] always stays).
     * The dir was unbounded — one <=1600px JPEG per track ever
     * played. IO only; called from the extraction write path.
     */
    fun pruneDir(dir: File, keep: File? = null) {
        val covers = dir.listFiles { file ->
            file.isFile && (prefixOf(file.name) != null ||
                file.name.endsWith("-1600.none"))
        } ?: return
        if (covers.size <= MAX_CACHED_FILES) return
        covers.sortedBy { it.lastModified() }
            .dropLast(MAX_CACHED_FILES)
            .forEach { file ->
                if (file != keep) file.delete()
            }
    }

    /** True for track URIs whose embedded picture can be read locally. */
    fun isLocalTrackUri(trackUri: String): Boolean {
        val scheme = runCatching { Uri.parse(trackUri).scheme }.getOrNull()
        // null scheme = plain file path; http/navora-net streams have no
        // local embedded picture to extract.
        return scheme == null || scheme == "content" || scheme == "file"
    }

    /**
     * Extract the embedded picture of [trackUri] into the shared cache.
     * Bounded (local URIs only, size cap) and fully guarded: artwork must
     * never crash playback. IO only; returns the cache file or null.
     */
    fun extractEmbeddedArtwork(
        context: Context,
        trackUri: String,
        sizeBytes: Long = 0L,
    ): File? {
        if (!isLocalTrackUri(trackUri)) return null
        val dir = dir(context)
        // Known missing/corrupt cover for this file version: never
        // re-open the audio file or re-run the failing decode.
        if (hasKnownNone(dir, trackUri, sizeBytes)) return null
        val bytes = runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                val uri = Uri.parse(trackUri)
                if (uri.scheme == null) {
                    retriever.setDataSource(trackUri)
                } else {
                    retriever.setDataSource(context, uri)
                }
                retriever.embeddedPicture
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrNull()
            ?.takeIf { it.isNotEmpty() && it.size <= MAX_EMBEDDED_BYTES }
        if (bytes == null) {
            // Missing or unreadable picture: remember the verdict
            // for this file version and log it once, instead of
            // re-opening the file on every track change.
            if (markKnownNone(dir, trackUri, sizeBytes)) {
                Log.w(TAG, "No usable embedded artwork; not retrying this file version")
            }
            return null
        }
        val written = writeCacheFile(dir, bytes, trackUri)
        if (written == null && markKnownNone(dir, trackUri, sizeBytes)) {
            Log.w(TAG, "Embedded artwork undecodable; not retrying this file version")
        }
        return written
    }

    /**
     * Decode [file] downsampled so its longest edge is <= [maxEdgePx]
     * (notification large icon). Null on any failure.
     */
    fun decodeDownsampled(file: File, maxEdgePx: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > maxEdgePx) {
            sampleSize *= 2
        }
        BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sampleSize },
        )
    }.getOrNull()

    /**
     * Decode the artwork at [uri] (e.g. a MediaStore albumart thumbnail)
     * downsampled to <= [maxEdgePx]. The stream is opened twice (bounds,
     * then pixels) so a huge source is never decoded at full size.
     */
    fun decodeDownsampled(context: Context, uri: Uri, maxEdgePx: Int): Bitmap? =
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            } ?: return@runCatching null
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > maxEdgePx) {
                sampleSize *= 2
            }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(
                    input,
                    null,
                    BitmapFactory.Options().apply { inSampleSize = sampleSize },
                )
            }
        }.getOrNull()
}
