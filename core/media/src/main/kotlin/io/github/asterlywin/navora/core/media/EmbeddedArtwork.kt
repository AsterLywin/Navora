package io.github.asterlywin.navora.core.media

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong

/**
 * Per-track cover detection, classic-style ("Find in tags" + "Find in file
 * folder", audit UI-UX-AUDIT-fa.md Album Arts section):
 *
 *  1. the picture embedded in the track file itself (front cover,
 *     picture type 3, when several are embedded) — the source of truth,
 *     because MediaStore's albumart thumbnail is keyed by album id and
 *     shows the wrong album's art whenever albums collide or a track
 *     carries its own cover;
 *  2. the MediaStore albumart URI (album-level thumbnail);
 *  3. a cover image sitting in the track's folder
 *     (cover.jpg / folder.jpg / front.jpg / …);
 *  4. null — the UI emblem placeholder.
 *
 * Embedded pictures are extracted once per file version into a bounded
 * row-sized cache (<= [EmbeddedArtworkCache.MAX_EDGE_PX]px JPEG); the
 * stored [io.github.asterlywin.navora.core.model.Track.artworkUri]
 * points at that cache file. The full-resolution now-playing cover
 * keeps its separate 1600px cache (player/service ArtworkCache).
 */

/** Pure precedence + folder-cover naming rules (unit-testable). */
object ArtworkChoice {

    fun choose(
        embeddedUri: String?,
        mediaStoreUri: String?,
        folderCoverUri: String?,
    ): String? = embeddedUri ?: mediaStoreUri ?: folderCoverUri

    /**
     * Folder-cover file names in preference order. the reference player's "Find in file
     * folder" has no published name list in the audit; these are the
     * names taggers/rippers actually leave next to albums.
     */
    val FOLDER_COVER_NAMES: List<String> = listOf(
        "cover.jpg", "cover.jpeg", "cover.png", "cover.webp",
        "folder.jpg", "folder.jpeg", "folder.png", "folder.webp",
        "front.jpg", "front.jpeg", "front.png", "front.webp",
        "album.jpg", "album.jpeg", "album.png", "album.webp",
        "albumart.jpg", "albumart.jpeg", "albumart.png", "albumart.webp",
        "artwork.jpg", "artwork.jpeg", "artwork.png", "artwork.webp",
    )

    /** Preference rank of [fileName] as a folder cover, or null if it is not one. */
    fun folderCoverRank(fileName: String): Int? {
        val index = FOLDER_COVER_NAMES.indexOf(fileName.trim().lowercase())
        return if (index >= 0) index else null
    }
}

/**
 * "Reload album artwork" signal. The refresh sheet (and the flush-cover
 * -cache setting / artwork tag edits) already funnel through
 * `clearArtworkCache(context)` in core/ui, which bumps this generation;
 * the next MediaStore and SAF scans then re-extract every embedded
 * cover instead of trusting the incremental cache. A generation counter
 * (not a boolean) so both scanners observe the same reload request —
 * whichever scans first must not consume it for the other.
 */
object ArtworkReloadSignal {
    private val generation = AtomicLong(0L)

    fun requestReload() {
        generation.incrementAndGet()
    }

    fun currentGeneration(): Long = generation.get()
}

/**
 * Incremental on-disk cache of row-sized embedded covers.
 *
 * Keyed by track URI + file mtime + file size, so an unchanged file is
 * never re-parsed on rescan and a re-tagged file (new mtime/size)
 * re-extracts automatically. Tracks with no embedded picture get a
 * `.none` marker for the same reason — without it every rescan would
 * reopen every coverless file. MediaStore/folder fallbacks are NOT
 * cached here; they are recomputed cheaply on each scan, so a folder
 * cover added later still appears.
 */
class EmbeddedArtworkCache(private val dir: File) {

    sealed interface Lookup {
        /** Cached cover file, ready to store as artworkUri. */
        data class Hit(val file: File) : Lookup

        /** This file version is known to carry no usable embedded picture. */
        data object KnownNone : Lookup

        /** Never extracted (or forced reload): extraction is needed. */
        data object Unknown : Lookup
    }

    fun lookup(trackUri: String, modifiedMs: Long, sizeBytes: Long): Lookup {
        val key = key(trackUri, modifiedMs, sizeBytes)
        val file = File(dir, "$PREFIX$key$SUFFIX")
        if (file.isFile && file.length() > 0L) return Lookup.Hit(file)
        if (File(dir, "$PREFIX$key$NONE_SUFFIX").isFile) return Lookup.KnownNone
        return Lookup.Unknown
    }

    /**
     * Decode [bytes] bounds-first, downsample to <= [MAX_EDGE_PX] and
     * store as JPEG via temp file + rename. Null when the bytes are not
     * a decodable image (caller then records [storeNone]).
     */
    fun store(
        trackUri: String,
        modifiedMs: Long,
        sizeBytes: Long,
        bytes: ByteArray,
    ): File? {
        if (bytes.isEmpty() || bytes.size > MAX_EMBEDDED_BYTES) return null
        if (!hasImageMagic(bytes)) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > MAX_EDGE_PX) {
                sampleSize *= 2
            }
            val bitmap = BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sampleSize },
            ) ?: return@runCatching null
            dir.mkdirs()
            val key = key(trackUri, modifiedMs, sizeBytes)
            val file = File(dir, "$PREFIX$key$SUFFIX")
            val temp = File(dir, file.name + ".tmp")
            FileOutputStream(temp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            if (!temp.renameTo(file)) {
                // Rename over an existing file can fail on some filesystems;
                // the old cover is for the same file version, keep it.
                temp.delete()
                if (!(file.isFile && file.length() > 0L)) return@runCatching null
            }
            File(dir, "$PREFIX$key$NONE_SUFFIX").delete()
            file
        }.onFailure { Log.w(TAG, "Embedded artwork cache write failed", it) }
            .getOrNull()
    }

    /** Remember that this file version has no usable embedded picture. */
    fun storeNone(trackUri: String, modifiedMs: Long, sizeBytes: Long) {
        runCatching {
            dir.mkdirs()
            val key = key(trackUri, modifiedMs, sizeBytes)
            File(dir, "$PREFIX$key$SUFFIX").delete()
            File(dir, "$PREFIX$key$NONE_SUFFIX").writeBytes(ByteArray(0))
        }.onFailure { Log.w(TAG, "Embedded artwork none-marker write failed", it) }
    }

    /**
     * Delete cache entries whose key is not in [liveKeys] (tracks removed
     * from the library, superseded file versions). Bounded by the
     * directory listing; call once per scan, off the main thread.
     */
    fun prune(liveKeys: Set<String>) {
        val files = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (file in files) {
            val key = keyOf(file.name) ?: continue
            if (key !in liveKeys) runCatching { file.delete() }
        }
    }

    fun key(trackUri: String, modifiedMs: Long, sizeBytes: Long): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$trackUri|$modifiedMs|$sizeBytes".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(KEY_HEX_LENGTH)
    }

    private fun keyOf(fileName: String): String? {
        if (!fileName.startsWith(PREFIX)) return null
        val rest = fileName.removePrefix(PREFIX)
        val key = when {
            rest.endsWith(SUFFIX) -> rest.removeSuffix(SUFFIX)
            rest.endsWith(NONE_SUFFIX) -> rest.removeSuffix(NONE_SUFFIX)
            else -> return null
        }
        return key.takeIf { it.length == KEY_HEX_LENGTH }
    }

    /** JPEG/PNG/WebP/GIF/BMP magic — garbage tag payloads never cache. */
    private fun hasImageMagic(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b = { i: Int -> bytes[i].toInt() and 0xFF }
        return (b(0) == 0xFF && b(1) == 0xD8) || // JPEG
            (b(0) == 0x89 && b(1) == 0x50 && b(2) == 0x4E && b(3) == 0x47) || // PNG
            (bytes.size >= 12 && bytes.decodeToString(0, 4) == "RIFF" &&
                bytes.decodeToString(8, 12) == "WEBP") ||
            bytes.decodeToString(0, 3) == "GIF" ||
            (b(0) == 0x42 && b(1) == 0x4D) // BMP
    }

    companion object {
        private const val TAG = "EmbeddedArtworkCache"
        private const val PREFIX = "row-"
        private const val SUFFIX = "-384.jpg"
        private const val NONE_SUFFIX = ".none"
        private const val KEY_HEX_LENGTH = 32
        private const val JPEG_QUALITY = 85

        /** Longest edge of a cached row cover (grid cells decode ~512px). */
        const val MAX_EDGE_PX = 384

        /** Embedded pictures larger than this are not decoded (hostile tags). */
        const val MAX_EMBEDDED_BYTES = 32 * 1024 * 1024

        /**
         * Cache directory under the app cache dir. One bucket per source
         * ("mediastore", "saf") so each scanner's [prune] only ever
         * deletes its own entries.
         */
        fun dirIn(cacheDir: File, bucket: String): File =
            File(File(cacheDir, "artwork-rows"), bucket)
    }
}

/**
 * Extracts the embedded picture bytes of one track, bounded so a scan
 * never reads whole audio files:
 *
 *  1. a format-aware head read parsed by [AudioTagCodec] (ID3 APIC and
 *     FLAC PICTURE / Ogg METADATA_BLOCK_PICTURE prefer picture type 3,
 *     MP4 covr, WAV embedded ID3) — PNG/WebP payloads pass through;
 *  2. [MediaMetadataRetriever] as fallback when the head read was
 *     truncated (MP4 moov at end of file, oversized tag) or the format
 *     is unknown to the parser.
 *
 * Returns null when the file carries no embedded picture. Never throws
 * for unreadable/corrupt input; cancellation is the caller's concern
 * (this is blocking IO, call it from a bounded worker).
 */
class EmbeddedArtworkExtractor(private val contentResolver: ContentResolver) {

    fun extract(uri: Uri, sizeBytes: Long, mimeType: String?): ByteArray? {
        val head = readHead(uri, sizeBytes)
        if (head != null) {
            val tags = AudioTagCodec.read(head.bytes, mimeType = mimeType)
            val artwork = tags.artwork
            if (artwork != null && artwork.isNotEmpty() &&
                artwork.size <= EmbeddedArtworkCache.MAX_EMBEDDED_BYTES
            ) {
                return artwork
            }
            // The parser saw the whole file (or the whole tag): its
            // "no picture" verdict is authoritative, no retriever pass.
            if (!head.truncated && tags.format != AudioTagFormat.UNKNOWN) {
                return null
            }
        }
        return extractViaRetriever(uri)
    }

    private class Head(val bytes: ByteArray, val truncated: Boolean)

    private fun readHead(uri: Uri, sizeBytes: Long): Head? = try {
        contentResolver.openInputStream(uri)?.use { input ->
            val probe = readUpTo(input, PROBE_BYTES)
            if (probe.isEmpty()) return@use null
            val wanted = headLengthFor(probe, sizeBytes)
            val bytes = if (wanted <= probe.size) {
                probe
            } else {
                val out = ByteArrayOutputStream()
                out.write(probe)
                val buffer = ByteArray(64 * 1024)
                var remaining = wanted - probe.size
                while (remaining > 0) {
                    val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    remaining -= read
                }
                out.toByteArray()
            }
            // Truncated = the file continues past what we read AND the
            // tag structure said the metadata may continue too. A known
            // ID3/FLAC tag fully inside the head is not truncated even
            // though audio follows it.
            val tagComplete = tagLengthFor(probe)?.let { it <= bytes.size } ?: false
            Head(
                bytes,
                truncated = !tagComplete && (sizeBytes <= 0L || sizeBytes > bytes.size),
            )
        }
    } catch (e: Exception) {
        Log.w(TAG, "Embedded artwork head read failed for $uri", e)
        null
    }

    private fun readUpTo(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(minOf(64 * 1024, maxBytes))
        var remaining = maxBytes
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size, remaining))
            if (read < 0) break
            out.write(buffer, 0, read)
            remaining -= read
        }
        return out.toByteArray()
    }

    private fun extractViaRetriever(uri: Uri): ByteArray? = try {
        val retriever = MediaMetadataRetriever()
        try {
            contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                retriever.setDataSource(descriptor.fileDescriptor)
                retriever.embeddedPicture
            }
        } finally {
            runCatching { retriever.release() }
        }?.takeIf {
            it.isNotEmpty() && it.size <= EmbeddedArtworkCache.MAX_EMBEDDED_BYTES
        }
    } catch (e: Exception) {
        Log.w(TAG, "Embedded artwork retriever read failed for $uri", e)
        null
    }

    companion object {
        private const val TAG = "EmbeddedArtwork"
        private const val PROBE_BYTES = 128 * 1024

        /** Hard cap on the head read (a 32MB picture plus tag overhead). */
        private const val MAX_HEAD_BYTES = 36L * 1024 * 1024

        /** Head read for formats whose tag length is not in the probe. */
        private const val DEFAULT_HEAD_BYTES = 16L * 1024 * 1024

        /**
         * Exact metadata length when the probe reveals it: ID3v2 header
         * (synchsafe size + optional footer) or the FLAC metadata block
         * chain. Null when unknown / the chain runs past the probe.
         */
        fun tagLengthFor(probe: ByteArray): Long? {
            if (probe.size >= 10 && probe.ascii(0, 3) == "ID3") {
                var size = 0L
                for (i in 6 until 10) {
                    val byte = probe[i].toInt() and 0xFF
                    if (byte and 0x80 != 0) return null
                    size = (size shl 7) or (byte and 0x7F).toLong()
                }
                val footer = if (probe[5].toInt() and 0x10 != 0) 10L else 0L
                return 10L + size + footer
            }
            if (probe.size >= 8 && probe.ascii(0, 4) == "fLaC") {
                var pos = 4
                while (pos + 4 <= probe.size) {
                    val header = probe[pos].toInt() and 0xFF
                    val length = ((probe[pos + 1].toInt() and 0xFF) shl 16) or
                        ((probe[pos + 2].toInt() and 0xFF) shl 8) or
                        (probe[pos + 3].toInt() and 0xFF)
                    pos += 4 + length
                    if (header and 0x80 != 0) return pos.toLong()
                }
                return null
            }
            return null
        }

        /** How many head bytes to read for a file starting with [probe]. */
        fun headLengthFor(probe: ByteArray, sizeBytes: Long): Long {
            val wanted = tagLengthFor(probe) ?: DEFAULT_HEAD_BYTES
            val capped = wanted.coerceAtMost(MAX_HEAD_BYTES)
            return if (sizeBytes > 0) minOf(capped, sizeBytes) else capped
        }

        private fun ByteArray.ascii(offset: Int, length: Int): String =
            String(this, offset, length, Charsets.US_ASCII)
    }
}
