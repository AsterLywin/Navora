package io.github.asterlywin.navora.desktop

import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

/**
 * Bounded recursive folder scan for the desktop library. Hostile trees are
 * capped (files, depth), symlinks are never followed into loops, unreadable
 * entries are skipped, and one bad file never kills the scan.
 */
object LibraryScanner {

    const val MAX_FILES = 100_000
    const val MAX_DEPTH = 32
    // Visited caps: MAX_FILES alone let a tree of endless empty folders /
    // non-audio files keep the scan (and its stack) growing forever.
    const val MAX_VISITED = 500_000
    const val MAX_DIRS = 50_000

    data class Result(val tracks: List<Track>, val truncated: Boolean)

    fun scan(roots: List<File>): Result {
        val tracks = ArrayList<Track>()
        var truncated = false
        var visited = 0
        var dirs = 0
        val seen = HashSet<String>()
        for (root in roots) {
            val canonical = runCatching { root.canonicalFile }.getOrNull() ?: continue
            if (!canonical.exists()) continue
            // The root is canonicalised once; children of a canonical,
            // non-symlink directory already have canonical paths, so the
            // per-file canonicalPath() filesystem resolve is skipped.
            val stack = ArrayDeque<Triple<File, String, Int>>()
            stack.add(Triple(canonical, canonical.path, 0))
            while (stack.isNotEmpty()) {
                val (dir, dirPath, depth) = stack.removeLast()
                if (depth > MAX_DEPTH) continue
                if (++dirs > MAX_DIRS) {
                    truncated = true
                    break
                }
                // Directory stream, not listFiles(): a folder with a
                // million entries materialised a million File objects.
                val stream = runCatching {
                    java.nio.file.Files.newDirectoryStream(dir.toPath())
                }.getOrNull() ?: continue
                stream.use { entries ->
                    for (entry in entries) {
                        val child = entry.toFile()
                        if (tracks.size >= MAX_FILES || ++visited > MAX_VISITED) {
                            truncated = true
                            break
                        }
                    runCatching {
                        when {
                            Files.isSymbolicLink(child.toPath()) -> Unit // never follow
                            child.isDirectory -> stack.add(
                                Triple(child, dirPath + File.separator + child.name, depth + 1),
                            )
                            child.isFile &&
                                Formats.extensionOf(child) in Formats.libraryExtensions -> {
                                val path = dirPath + File.separator + child.name
                                if (seen.add(path)) tracks += trackOf(child, path, dirPath)
                            }
                        }
                    }
                    }
                }
                if (truncated) break
            }
            if (truncated) break
        }
        // Decorate-sort: lowercase keys computed once per track, not per
        // comparison.
        val sorted = tracks
            .map { Triple(it.artist.lowercase(), it.album.lowercase(), it.title.lowercase()) to it }
            .sortedWith(compareBy({ it.first.first }, { it.first.second }, { it.first.third }))
            .map { it.second }
        return Result(sorted, truncated)
    }

    fun trackOf(
        file: File,
        canonicalPath: String = file.canonicalPath,
        folderPath: String? = null,
    ): Track {
        // Pure-Kotlin header tags for every listed format (MP3/FLAC/OGG/
        // M4A/WAV/AIFF/AU) incl. duration + ReplayGain before first play.
        val tags = TagReader.read(file)
        val fallbackTitle = file.nameWithoutExtension.ifBlank { file.name }
        return Track(
            id = stableId(canonicalPath),
            title = tags.title?.ifBlank { null } ?: fallbackTitle,
            artist = tags.artist ?: "",
            album = tags.album ?: (file.parentFile?.name ?: ""),
            albumArtist = tags.albumArtist ?: tags.artist ?: "",
            genre = tags.genre,
            year = tags.year,
            durationMs = tags.durationMs,
            trackNumber = tags.trackNumber,
            discNumber = tags.discNumber,
            uri = canonicalPath,
            folderPath = folderPath ?: file.parentFile?.canonicalPath ?: "",
            dateAddedSec = runCatching { file.lastModified() / 1000 }.getOrDefault(0L),
            sizeBytes = runCatching { file.length() }.getOrDefault(0L),
            mimeType = Formats.extensionOf(file),
            source = TrackSource.EXTERNAL,
            replayGainTrackDb = tags.replayGainTrackDb,
            replayGainAlbumDb = tags.replayGainAlbumDb,
            replayGainTrackPeak = tags.replayGainTrackPeak,
            replayGainAlbumPeak = tags.replayGainAlbumPeak,
            lyricsUri = TagReader.sidecarLyrics(file)?.canonicalPath,
        )
    }

    /** Stable positive id from the canonical path (same file, same id). */
    fun stableId(path: String): Long {
        var hash = -3750763034362895579L // FNV-1a offset basis
        for (c in path.lowercase()) {
            hash = hash xor c.code.toLong()
            hash *= 1099511628211L
        }
        return hash and Long.MAX_VALUE
    }
}

/**
 * Minimal bounded ID3v2.3/2.4 + ID3v1 reader for desktop scan titles.
 * Read-only, size-capped, never throws: a corrupt tag means "no tags".
 */
object Id3Tags {

    data class Tags(
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val genre: String? = null,
        val year: Int = 0,
        val trackNumber: Int = 0,
    )

    val EMPTY = Tags()

    private const val MAX_TAG_BYTES = 2 * 1024 * 1024
    private const val MAX_TEXT_CHARS = 512

    fun read(file: File): Tags = runCatching { readUnsafe(file) }.getOrDefault(EMPTY)

    private fun readUnsafe(file: File): Tags {
        RandomAccessFile(file, "r").use { raf ->
            if (raf.length() < 10) return EMPTY
            val head = ByteArray(10)
            raf.readFully(head)
            if (head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() &&
                head[2] == '3'.code.toByte()
            ) {
                val major = head[3].toInt() and 0xFF
                val size = synchsafe(head, 6)
                if (size in 1..MAX_TAG_BYTES && (major == 3 || major == 4)) {
                    val body = ByteArray(size)
                    raf.readFully(body)
                    return parseFrames(body, major)
                }
                return EMPTY
            }
            // ID3v1 fallback: last 128 bytes starting with TAG.
            if (raf.length() >= 128) {
                raf.seek(raf.length() - 128)
                val tail = ByteArray(128)
                raf.readFully(tail)
                if (tail[0] == 'T'.code.toByte() && tail[1] == 'A'.code.toByte() &&
                    tail[2] == 'G'.code.toByte()
                ) {
                    fun field(from: Int, len: Int) =
                        String(tail, from, len, Charsets.ISO_8859_1)
                            .trim('\u0000', ' ').take(MAX_TEXT_CHARS).ifEmpty { null }
                    return Tags(
                        title = field(3, 30),
                        artist = field(33, 30),
                        album = field(63, 30),
                        year = field(93, 4)?.toIntOrNull() ?: 0,
                    )
                }
            }
            return EMPTY
        }
    }

    private fun synchsafe(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun parseFrames(body: ByteArray, major: Int): Tags {
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var genre: String? = null
        var year = 0
        var track = 0
        var pos = 0
        var frames = 0
        while (pos + 10 <= body.size && frames < 512) {
            val id = String(body, pos, 4, Charsets.US_ASCII)
            if (!id.all { it.isUpperCase() || it.isDigit() }) break
            val frameSize = if (major == 4) synchsafe(body, pos + 4) else
                ((body[pos + 4].toInt() and 0xFF) shl 24) or
                    ((body[pos + 5].toInt() and 0xFF) shl 16) or
                    ((body[pos + 6].toInt() and 0xFF) shl 8) or
                    (body[pos + 7].toInt() and 0xFF)
            // Overflow-safe: frameSize near Int.MAX_VALUE wrapped the sum.
            if (frameSize < 0 || frameSize > body.size - pos - 10) break
            val payload = body.copyOfRange(pos + 10, pos + 10 + frameSize)
            when (id) {
                "TIT2" -> title = decodeText(payload)
                "TPE1" -> artist = decodeText(payload)
                "TALB" -> album = decodeText(payload)
                "TCON" -> genre = decodeText(payload)
                "TYER", "TDRC" -> year = decodeText(payload)
                    ?.take(4)?.toIntOrNull() ?: year
                "TRCK" -> track = decodeText(payload)
                    ?.substringBefore('/')?.trim()?.toIntOrNull() ?: track
            }
            pos += 10 + frameSize
            frames++
        }
        return Tags(title, artist, album, genre, year, track)
    }

    private fun decodeText(payload: ByteArray): String? {
        if (payload.isEmpty()) return null
        val text = when (payload[0].toInt()) {
            0 -> String(payload, 1, payload.size - 1, Charsets.ISO_8859_1)
            1 -> String(payload, 1, payload.size - 1, Charsets.UTF_16)
            2 -> String(payload, 1, payload.size - 1, Charsets.UTF_16BE)
            3 -> String(payload, 1, payload.size - 1, Charsets.UTF_8)
            else -> return null
        }
        return text.trim('\u0000', ' ', '\uFEFF')
            .substringBefore('\u0000')
            .take(MAX_TEXT_CHARS)
            .ifEmpty { null }
    }
}
