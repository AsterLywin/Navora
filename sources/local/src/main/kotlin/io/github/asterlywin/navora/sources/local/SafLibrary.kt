package io.github.asterlywin.navora.sources.local

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** One document inside a SAF tree: a folder or a file, as listed by [SafLibrary.children]. */
data class SafEntry(
    val uri: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0,
    val mimeType: String? = null,
    val lastModifiedMs: Long = 0,
)

/**
 * Outcome of [SafLibrary.scan]. [cueSheets] counts cue sheets that were actually
 * applied (their audio file was split into tracks), [skipped] counts files that
 * were seen but not turned into tracks (non-audio files, audio past the cap,
 * folders past the depth cap, duplicate cue claims), and [errors] counts
 * unreadable subfolders / broken cue sheets that were tolerated.
 */
data class SafScanResult(
    val rootUri: String,
    val tracks: List<Track>,
    val cueSheets: Int = 0,
    val skipped: Int = 0,
    val errors: Int = 0,
)

/**
 * Storage Access Framework library: browsing and scanning a user-picked folder
 * tree through [DocumentsContract] only (no DocumentFile dependency).
 *
 * Every entry point is guarded: a lost permission, a malformed URI or a hostile
 * provider comes back as [Result.failure] (or a counted error inside a scan),
 * never as a crash. Coroutine cancellation is always rethrown, never swallowed.
 *
 * Tags are read with [MediaMetadataRetriever]; embedded artwork is deliberately
 * not extracted here ([Track.artworkUri] stays null — the tag layer reads the
 * cover later). A `.cue` sheet next to an audio file (same base name, or named
 * by its `FILE` line) splits that file into one [Track] per cue track, and a
 * same-named `.lrc` / `.txt` next to a song is attached as [Track.lyricsUri].
 */
class SafLibrary(context: Context) {

    // Never retain an Activity: scans outlive screens.
    private val context: Context = context.applicationContext

    private val resolver get() = context.contentResolver

    /**
     * True when a persisted read grant covers [rootUri] — i.e. the tree the user
     * picked earlier is still readable after a reboot. A malformed URI or a
     * grant for a different tree is simply false.
     */
    fun hasPersistedPermission(rootUri: String): Boolean {
        val parsed = parseContentUri(rootUri) ?: return false
        val wantedTreeId = treeDocumentIdOf(parsed)
        return try {
            resolver.persistedUriPermissions.any { permission ->
                if (!permission.isReadPermission) return@any false
                val granted = permission.uri
                granted == parsed ||
                    (granted.authority == parsed.authority &&
                        wantedTreeId != null &&
                        treeDocumentIdOf(granted) == wantedTreeId)
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Direct children of a folder in the tree. [documentUri] null lists the tree
     * root; otherwise it is a folder [SafEntry.uri] from an earlier listing (any
     * document URI of the same provider works). Folders sort before files, then
     * by name. The listing is capped at [MAX_CHILDREN] entries.
     */
    suspend fun children(treeUri: String, documentUri: String? = null): Result<List<SafEntry>> =
        withContext(Dispatchers.IO) {
            try {
                val tree = normalizeTreeUri(treeUri)
                    ?: return@withContext Result.failure(
                        IllegalArgumentException("Not a SAF tree URI: $treeUri"),
                    )
                val parentId = if (documentUri == null) {
                    DocumentsContract.getTreeDocumentId(tree)
                } else {
                    val document = parseContentUri(documentUri)
                    if (document == null || document.authority != tree.authority) {
                        return@withContext Result.failure(
                            IllegalArgumentException("Not a document of this tree: $documentUri"),
                        )
                    }
                    documentIdOf(document) ?: return@withContext Result.failure(
                        IllegalArgumentException("Not a document URI: $documentUri"),
                    )
                }
                queryChildren(tree, parentId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Recursively scans [rootUri] for audio files and builds library tracks.
     *
     * Bounds: at most [maxFiles] audio files become tracks, folders deeper than
     * [MAX_DEPTH] are not entered, and the total number of visited entries is
     * capped so a pathological provider cannot keep the scan busy forever.
     * Only the root listing failing (lost permission, bad URI) fails the whole
     * scan; broken subfolders and cue sheets are counted in
     * [SafScanResult.errors] and the rest of the tree still scans.
     */
    suspend fun scan(
        rootUri: String,
        includeSubfolders: Boolean = true,
        maxFiles: Int = 20_000,
    ): Result<SafScanResult> = withContext(Dispatchers.IO) {
        try {
            val tree = normalizeTreeUri(rootUri)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Not a SAF tree URI: $rootUri"),
                )
            val fileCap = maxFiles.coerceIn(1, MAX_FILES_HARD_CAP)
            val visitedCap = fileCap * 4 + 4_096

            val audio = mutableListOf<CollectedFile>()
            val cueFiles = mutableListOf<CollectedFile>()
            // "folder/base-name" (lowercase) -> lyrics URI; .lrc wins over .txt.
            val lyricsByKey = mutableMapOf<String, String>()
            val lyricsIsLrc = mutableMapOf<String, Boolean>()
            var skipped = 0
            var errors = 0
            var visited = 0
            var foldersVisited = 0

            data class FolderTask(val documentId: String, val relativePath: String, val depth: Int)

            val stack = ArrayDeque<FolderTask>()
            stack.addLast(FolderTask(DocumentsContract.getTreeDocumentId(tree), "", 0))
            val seenFolders = mutableSetOf<String>()

            while (stack.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                val task = stack.removeLast()
                if (!seenFolders.add(task.documentId)) continue
                if (++foldersVisited > MAX_FOLDERS) {
                    skipped++
                    break
                }
                val listing = queryChildren(tree, task.documentId)
                if (listing.isFailure) {
                    if (task.depth == 0 && task.relativePath.isEmpty()) {
                        throw listing.exceptionOrNull() ?: IllegalStateException("Root listing failed")
                    }
                    errors++
                    continue
                }
                val entries = listing.getOrThrow()
                val subfolders = mutableListOf<FolderTask>()
                var visitedCapHit = false
                for (entry in entries) {
                    currentCoroutineContext().ensureActive()
                    if (++visited > visitedCap) {
                        skipped++
                        visitedCapHit = true
                        break
                    }
                    if (entry.isDirectory) {
                        when {
                            !includeSubfolders -> Unit // excluded by the caller, not "skipped"
                            task.depth >= MAX_DEPTH -> skipped++
                            else -> subfolders += FolderTask(
                                documentId = documentIdOf(Uri.parse(entry.uri)) ?: entry.uri,
                                relativePath = joinPath(task.relativePath, entry.name),
                                depth = task.depth + 1,
                            )
                        }
                        continue
                    }
                    val extension = extensionOf(entry.name)
                    when {
                        extension == "cue" -> cueFiles += CollectedFile(entry, task.relativePath)
                        extension == "lrc" || extension == "txt" -> {
                            val key = lyricsKey(task.relativePath, baseNameOf(entry.name))
                            val isLrc = extension == "lrc"
                            if (key !in lyricsByKey || (isLrc && lyricsIsLrc[key] != true)) {
                                lyricsByKey[key] = entry.uri
                                lyricsIsLrc[key] = isLrc
                            }
                        }
                        isAudio(entry, extension) -> {
                            if (audio.size < fileCap) {
                                audio += CollectedFile(entry, task.relativePath)
                            } else {
                                skipped++
                            }
                        }
                        else -> skipped++
                    }
                }
                if (visitedCapHit) break
                // Push reversed so the depth-first walk keeps the sorted order.
                for (folder in subfolders.asReversed()) stack.addLast(folder)
            }

            // Tags are read once per audio file, cue-split or not.
            // MediaMetadataRetriever probing is the scan's bottleneck and
            // was strictly sequential: prefetch with bounded parallelism.
            val metadataCache = mutableMapOf<String, FileMetadata>()
            run {
                // Chunked: one async per file materialised up to 20k
                // deferreds before the semaphore let 4 run.
                val gate = Semaphore(METADATA_WORKERS)
                for (chunk in audio.chunked(256)) {
                    currentCoroutineContext().ensureActive()
                    val probed = coroutineScope {
                        chunk.map { file ->
                            async {
                                gate.withPermit { file.entry.uri to readMetadata(file.entry) }
                            }
                        }.awaitAll()
                    }
                    metadataCache.putAll(probed)
                }
            }
            suspend fun metadataFor(file: CollectedFile): FileMetadata {
                currentCoroutineContext().ensureActive()
                return metadataCache.getOrPut(file.entry.uri) { readMetadata(file.entry) }
            }

            fun lyricsFor(file: CollectedFile, cue: CollectedFile?): String? =
                lyricsByKey[lyricsKey(file.folderPath, baseNameOf(file.entry.name))]
                    ?: cue?.let { lyricsByKey[lyricsKey(it.folderPath, baseNameOf(it.entry.name))] }

            // Cue sheets claim their audio file first; a claimed file is not also
            // added as one whole track.
            val cueTracksByAudioUri = mutableMapOf<String, List<Track>>()
            var appliedCueSheets = 0
            val audioByPath = audio.associateBy { pathKey(it.folderPath, it.entry.name) }
            for (cue in cueFiles.sortedWith(compareBy({ it.folderPath.lowercase(Locale.ROOT) }, { it.entry.name.lowercase(Locale.ROOT) }))) {
                currentCoroutineContext().ensureActive()
                val sheet = try {
                    val bytes = readBytesCapped(cue.entry.uri, MAX_CUE_BYTES)
                    if (bytes == null) {
                        errors++
                        continue
                    }
                    CueParser.parse(decodeText(bytes))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    errors++
                    continue
                }
                if (sheet == null || sheet.files.all { it.tracks.isEmpty() }) {
                    errors++
                    continue
                }
                var appliedHere = false
                for (section in sheet.files) {
                    if (section.tracks.isEmpty()) continue
                    val target = matchCueTarget(section.fileName, cue, audio, audioByPath)
                    if (target == null) {
                        errors++
                        continue
                    }
                    if (target.entry.uri in cueTracksByAudioUri) {
                        skipped++
                        continue
                    }
                    val metadata = metadataFor(target)
                    cueTracksByAudioUri[target.entry.uri] = buildCueTracks(
                        rootUri = rootUri,
                        file = target,
                        metadata = metadata,
                        sheet = sheet,
                        section = section,
                        lyricsUri = lyricsFor(target, cue),
                    )
                    appliedHere = true
                }
                if (appliedHere) appliedCueSheets++
            }

            val tracks = mutableListOf<Track>()
            for (file in audio) {
                currentCoroutineContext().ensureActive()
                val cueTracks = cueTracksByAudioUri[file.entry.uri]
                if (cueTracks != null) {
                    tracks += cueTracks
                } else {
                    tracks += buildTrack(
                        rootUri = rootUri,
                        file = file,
                        metadata = metadataFor(file),
                        lyricsUri = lyricsFor(file, null),
                    )
                }
            }

            Result.success(
                SafScanResult(
                    rootUri = rootUri,
                    tracks = tracks,
                    cueSheets = appliedCueSheets,
                    skipped = skipped,
                    errors = errors,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Reads a text document (lyrics, cue sheet) as UTF-8, at most [maxBytes]
     * bytes; longer documents are truncated at the cap instead of being loaded
     * whole. A leading BOM is stripped.
     */
    suspend fun readText(uri: String, maxBytes: Int = 1_000_000): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                if (maxBytes <= 0) {
                    return@withContext Result.failure(
                        IllegalArgumentException("maxBytes must be positive: $maxBytes"),
                    )
                }
                parseContentUri(uri) ?: return@withContext Result.failure(
                    IllegalArgumentException("Not a content URI: $uri"),
                )
                val bytes = readBytesCapped(uri, maxBytes.coerceAtMost(MAX_TEXT_BYTES))
                    ?: return@withContext Result.failure(
                        IllegalStateException("Provider returned no stream for $uri"),
                    )
                Result.success(decodeText(bytes))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    // ------------------------------------------------------------------ listing

    /** One folder listing; the caller must already be on a background dispatcher. */
    private suspend fun queryChildren(tree: Uri, parentDocumentId: String): Result<List<SafEntry>> {
        currentCoroutineContext().ensureActive()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocumentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val entries = mutableListOf<SafEntry>()
        try {
            // Bundle-args overload: DocumentsProvider rejects the pre-Android-O
            // selection-based query format outright.
            val cursor = resolver.query(childrenUri, projection, android.os.Bundle(), null)
                ?: return Result.failure(
                    IllegalStateException("Provider returned no cursor for $childrenUri"),
                )
            cursor.use {
                val idIndex = it.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                if (idIndex < 0) {
                    return Result.failure(
                        IllegalStateException("Provider omitted the document id column"),
                    )
                }
                val nameIndex = it.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIndex = it.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIndex = it.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modifiedIndex = it.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (it.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    if (entries.size >= MAX_CHILDREN) break
                    val entry = try {
                        val documentId = it.getString(idIndex)?.takeIf { id -> id.isNotBlank() }
                            ?: continue
                        val mime = if (mimeIndex >= 0) {
                            it.getString(mimeIndex)?.take(128)?.takeIf { m -> m.isNotBlank() }
                        } else {
                            null
                        }
                        val name = (if (nameIndex >= 0) it.getString(nameIndex) else null)
                            ?.take(1_024)?.takeIf { n -> n.isNotBlank() }
                            ?: documentId.substringAfterLast('/').take(1_024)
                                .ifBlank { documentId.take(1_024) }
                        SafEntry(
                            uri = DocumentsContract.buildDocumentUriUsingTree(tree, documentId).toString(),
                            name = name,
                            isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                            sizeBytes = longColumn(it, sizeIndex),
                            mimeType = mime,
                            lastModifiedMs = longColumn(it, modifiedIndex),
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        continue // one hostile row must not lose the whole folder
                    }
                    entries += entry
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Result.failure(e)
        }
        // Decorate-sort: lowercase() per comparison on 20k entries.
        val sorted = entries
            .map { Triple(if (it.isDirectory) 0 else 1, it.name.lowercase(Locale.ROOT), it.uri) to it }
            .sortedWith(compareBy({ it.first.first }, { it.first.second }, { it.first.third }))
            .map { it.second }
        entries.clear()
        entries.addAll(sorted)
        return Result.success(entries)
    }

    private fun longColumn(cursor: android.database.Cursor, index: Int): Long {
        if (index < 0 || cursor.isNull(index)) return 0L
        return try {
            cursor.getLong(index).coerceAtLeast(0L)
        } catch (e: Exception) {
            0L
        }
    }

    // ------------------------------------------------------------------ tracks

    private data class CollectedFile(val entry: SafEntry, val folderPath: String)

    private data class FileMetadata(
        val title: String? = null,
        val artist: String? = null,
        val albumArtist: String? = null,
        val album: String? = null,
        val genre: String? = null,
        val year: Int = 0,
        val trackNumber: Int = 0,
        val discNumber: Int = 0,
        val durationMs: Long = 0L,
    )

    /**
     * Tags via [MediaMetadataRetriever], fully guarded: a zero-size or huge file
     * is not probed at all, and any retriever failure yields empty metadata so
     * the track is still built from its file name.
     */
    private fun readMetadata(entry: SafEntry): FileMetadata {
        if (entry.sizeBytes <= 0L || entry.sizeBytes > MAX_METADATA_BYTES) return FileMetadata()
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(entry.uri))
            fun tag(key: Int): String? = try {
                retriever.extractMetadata(key)?.take(2_048)?.trim()
                    ?.takeIf { it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true) }
            } catch (e: Exception) {
                null
            }
            return FileMetadata(
                title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                albumArtist = tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                genre = tag(MediaMetadataRetriever.METADATA_KEY_GENRE),
                year = parseYear(
                    tag(MediaMetadataRetriever.METADATA_KEY_YEAR)
                        ?: tag(MediaMetadataRetriever.METADATA_KEY_DATE),
                ),
                trackNumber = parseLeadingInt(tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)),
                discNumber = parseLeadingInt(tag(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)),
                durationMs = tag(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
            )
        } catch (e: Exception) {
            return FileMetadata()
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                // Releasing a half-open retriever may throw; the scan goes on.
            }
        }
    }

    private fun buildTrack(
        rootUri: String,
        file: CollectedFile,
        metadata: FileMetadata,
        lyricsUri: String?,
    ): Track {
        val entry = file.entry
        val artist = metadata.artist.orEmpty()
        return Track(
            id = stableNegativeId(entry.uri),
            title = metadata.title ?: baseNameOf(entry.name).ifBlank { entry.name },
            artist = artist,
            album = metadata.album.orEmpty(),
            albumArtist = metadata.albumArtist ?: artist,
            genre = metadata.genre,
            year = metadata.year,
            durationMs = metadata.durationMs,
            trackNumber = metadata.trackNumber,
            discNumber = metadata.discNumber,
            uri = entry.uri,
            artworkUri = null,
            folderPath = file.folderPath,
            dateAddedSec = if (entry.lastModifiedMs > 0) entry.lastModifiedMs / 1000 else 0L,
            sizeBytes = entry.sizeBytes,
            mimeType = effectiveMime(entry),
            source = TrackSource.SAF,
            cueStartMs = 0L,
            cueEndMs = 0L,
            sourceRoot = rootUri,
            lyricsUri = lyricsUri,
        )
    }

    private fun buildCueTracks(
        rootUri: String,
        file: CollectedFile,
        metadata: FileMetadata,
        sheet: CueParser.Sheet,
        section: CueParser.FileSection,
        lyricsUri: String?,
    ): List<Track> {
        val entry = file.entry
        val cueTracks = section.tracks
        return cueTracks.mapIndexed { index, cueTrack ->
            val nextStart = cueTracks.getOrNull(index + 1)?.startMs
            val endMs = when {
                nextStart != null -> nextStart
                metadata.durationMs > cueTrack.startMs -> metadata.durationMs
                else -> 0L // open-ended: the file duration is unknown
            }
            val artist = cueTrack.performer ?: sheet.performer ?: metadata.artist.orEmpty()
            Track(
                id = stableNegativeId("${entry.uri}#${cueTrack.number}"),
                title = cueTrack.title
                    ?: metadata.title
                    ?: "${baseNameOf(entry.name)} ${cueTrack.number}",
                artist = artist,
                album = sheet.title ?: metadata.album.orEmpty(),
                albumArtist = sheet.performer ?: metadata.albumArtist ?: artist,
                genre = sheet.genre ?: metadata.genre,
                year = if (sheet.year > 0) sheet.year else metadata.year,
                durationMs = if (endMs > cueTrack.startMs) endMs - cueTrack.startMs else 0L,
                trackNumber = cueTrack.number,
                discNumber = metadata.discNumber,
                uri = entry.uri,
                artworkUri = null,
                folderPath = file.folderPath,
                dateAddedSec = if (entry.lastModifiedMs > 0) entry.lastModifiedMs / 1000 else 0L,
                sizeBytes = entry.sizeBytes,
                mimeType = effectiveMime(entry),
                source = TrackSource.SAF,
                cueStartMs = cueTrack.startMs,
                cueEndMs = endMs,
                sourceRoot = rootUri,
                lyricsUri = lyricsUri,
            )
        }
    }

    /**
     * Which collected audio file a cue `FILE` section refers to: the named file
     * (relative to the cue's folder, basename as a fallback for absolute paths
     * from another machine), or — with no usable `FILE` name — the same-named
     * audio file sitting next to the cue sheet.
     */
    private fun matchCueTarget(
        fileName: String?,
        cue: CollectedFile,
        audio: List<CollectedFile>,
        audioByPath: Map<String, CollectedFile>,
    ): CollectedFile? {
        if (!fileName.isNullOrBlank()) {
            val normalized = normalizeRelativePath(cue.folderPath, fileName)
            audioByPath[normalized.lowercase(Locale.ROOT)]?.let { return it }
            val base = fileName.replace('\\', '/').substringAfterLast('/')
            audio.firstOrNull {
                it.folderPath == cue.folderPath && it.entry.name.equals(base, ignoreCase = true)
            }?.let { return it }
        }
        val cueBase = baseNameOf(cue.entry.name)
        return audio.firstOrNull {
            it.folderPath == cue.folderPath &&
                baseNameOf(it.entry.name).equals(cueBase, ignoreCase = true)
        }
    }

    // ------------------------------------------------------------------ bytes/text

    /** At most [maxBytes] bytes of the document, or null when the provider has no stream. */
    private suspend fun readBytesCapped(uri: String, maxBytes: Int): ByteArray? {
        val stream = resolver.openInputStream(Uri.parse(uri)) ?: return null
        stream.use { input ->
            val out = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
            val buffer = ByteArray(16 * 1024)
            var remaining = maxBytes
            var zeroReads = 0
            while (remaining > 0) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer, 0, minOf(buffer.size, remaining))
                if (read < 0) break
                if (read == 0) {
                    if (++zeroReads > 100) break else continue
                }
                zeroReads = 0
                out.write(buffer, 0, read)
                remaining -= read
            }
            return out.toByteArray()
        }
    }

    /**
     * UTF-8 (BOM aware, UTF-16 BOMs honoured); bytes that are not valid UTF-8 —
     * old cue sheets are often Windows-1252 — fall back to Windows-1252 instead
     * of turning into replacement characters.
     */
    private fun decodeText(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: Exception) {
            try {
                String(bytes, charset("windows-1252"))
            } catch (e2: Exception) {
                String(bytes, Charsets.ISO_8859_1)
            }
        }
    }

    // ------------------------------------------------------------------ URI helpers

    private fun parseContentUri(value: String): Uri? {
        if (value.isBlank()) return null
        val uri = try {
            Uri.parse(value)
        } catch (e: Exception) {
            return null
        }
        return uri.takeIf { it.scheme == "content" && !it.authority.isNullOrBlank() }
    }

    /**
     * Normalizes a picked-folder URI to a tree URI. Accepts the usual
     * `content://authority/tree/<id>` from ACTION_OPEN_DOCUMENT_TREE (with or
     * without a trailing `/document/<id>`) and a plain document URI for a folder.
     * Parsed by path segments rather than [DocumentsContract.isDocumentUri],
     * which needs manifest metadata and is not reliable for every provider.
     */
    private fun normalizeTreeUri(value: String): Uri? {
        val uri = parseContentUri(value) ?: return null
        val segments = uri.pathSegments
        val treeId = when {
            segments.size >= 2 && segments[0] == "tree" -> segments[1]
            segments.size >= 2 && segments[0] == "document" -> segments[1]
            else -> return null
        }
        if (treeId.isBlank()) return null
        return DocumentsContract.buildTreeDocumentUri(uri.authority, treeId)
    }

    private fun treeDocumentIdOf(uri: Uri): String? {
        val segments = uri.pathSegments
        return when {
            segments.size >= 2 && segments[0] == "tree" -> segments[1]
            segments.size >= 2 && segments[0] == "document" -> segments[1]
            else -> null
        }?.takeIf { it.isNotBlank() }
    }

    private fun documentIdOf(uri: Uri): String? {
        val segments = uri.pathSegments
        val documentIndex = segments.indexOf("document")
        if (documentIndex >= 0 && documentIndex + 1 < segments.size) {
            return segments[documentIndex + 1].takeIf { it.isNotBlank() }
        }
        return treeDocumentIdOf(uri)
    }

    // ------------------------------------------------------------------ small helpers

    private fun extensionOf(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return ""
        return name.substring(dot + 1).lowercase(Locale.ROOT)
    }

    private fun baseNameOf(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }

    private fun joinPath(parent: String, child: String): String =
        if (parent.isEmpty()) child else "$parent/$child"

    private fun pathKey(folderPath: String, name: String): String =
        joinPath(folderPath, name).lowercase(Locale.ROOT)

    private fun lyricsKey(folderPath: String, baseName: String): String =
        pathKey(folderPath, baseName)

    /** Joins a cue `FILE` path onto the cue's folder, resolving `.` and `..`. */
    private fun normalizeRelativePath(folderPath: String, fileName: String): String {
        val parts = mutableListOf<String>()
        if (folderPath.isNotEmpty()) parts += folderPath.split('/')
        for (part in fileName.replace('\\', '/').split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts += part
            }
        }
        return parts.joinToString("/")
    }

    private fun isAudio(entry: SafEntry, extension: String): Boolean {
        if (extension in AUDIO_EXTENSIONS) return true
        val mime = entry.mimeType?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim() ?: return false
        return mime in AUDIO_MIME_TYPES
    }

    /** Provider mime wins when it is a real audio type; generic mimes
     *  (application/octet-stream for .fla) fall back to the extension. */
    private fun effectiveMime(entry: SafEntry): String? {
        val provider = entry.mimeType?.lowercase(Locale.ROOT)
            ?.substringBefore(';')?.trim()
        return if (provider != null && provider in AUDIO_MIME_TYPES) {
            entry.mimeType
        } else {
            mimeForExtension(extensionOf(entry.name)) ?: entry.mimeType
        }
    }

    private fun mimeForExtension(extension: String): String? = when (extension) {
        "mp3" -> "audio/mpeg"
        "m4a", "m4b", "mp4", "aac" -> "audio/mp4"
        "ogg", "oga" -> "audio/ogg"
        "opus" -> "audio/opus"
        "flac", "fla" -> "audio/flac"
        "wav" -> "audio/wav"
        "aiff", "aif" -> "audio/aiff"
        else -> null
    }

    private fun parseLeadingInt(value: String?): Int {
        if (value.isNullOrBlank()) return 0
        val digits = value.trim().takeWhile { it.isDigit() }
        return digits.toIntOrNull()?.coerceAtLeast(0) ?: 0
    }

    private fun parseYear(value: String?): Int {
        if (value.isNullOrBlank()) return 0
        val match = YEAR_REGEX.find(value) ?: return 0
        return match.value.toIntOrNull() ?: 0
    }

    /**
     * Stable negative id from the full URI (SHA-256, first 8 bytes). Negative so
     * SAF tracks never collide with MediaStore ids, which are positive.
     */
    private fun stableNegativeId(key: String): Long {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        var value = 0L
        for (i in 0 until 8) {
            value = (value shl 8) or (digest[i].toLong() and 0xFF)
        }
        return -(value and Long.MAX_VALUE) - 1L
    }

    private companion object {
        const val MAX_CHILDREN = 20_000
        private const val METADATA_WORKERS = 4
        private val YEAR_REGEX = Regex("""(1[0-9]{3}|2[0-9]{3})""")
        const val MAX_DEPTH = 32
        const val MAX_FOLDERS = 10_000
        const val MAX_FILES_HARD_CAP = 100_000
        const val MAX_TEXT_BYTES = 10_000_000
        const val MAX_CUE_BYTES = 1_000_000

        /** Files larger than this are not probed for tags; the track is still built. */
        const val MAX_METADATA_BYTES = 1_073_741_824L // 1 GiB

        val AUDIO_EXTENSIONS = setOf(
            "mp3", "m4a", "m4b", "mp4", "aac", "ogg", "oga", "opus",
            "flac", "fla", "wav", "aiff", "aif",
        )

        val AUDIO_MIME_TYPES = setOf(
            "audio/mpeg", "audio/mp3", "audio/x-mp3",
            "audio/mp4", "audio/x-m4a", "audio/m4a", "audio/aac", "audio/x-aac",
            "audio/ogg", "application/ogg", "audio/opus",
            "audio/flac", "audio/x-flac",
            "audio/wav", "audio/x-wav", "audio/vnd.wave",
            "audio/aiff", "audio/x-aiff",
        )
    }
}

/**
 * Minimal internal cue-sheet parser (no dependency on the lyrics module):
 * album/track `TITLE` and `PERFORMER`, `FILE` sections, `TRACK` + `INDEX 01`
 * start times (`mm:ss:ff`, 75 frames per second), and `REM DATE` / `REM GENRE`.
 * Returns null when the text has no usable track at all.
 */
private object CueParser {

    private const val MAX_CUE_TRACKS = 999
    private const val MAX_CUE_SECTIONS = 64

    private val WHITESPACE = Regex("\\s+")
    private val YEAR_REGEX = Regex("""(1[0-9]{3}|2[0-9]{3})""")

    data class CueTrack(
        val number: Int,
        val title: String?,
        val performer: String?,
        val startMs: Long,
    )

    data class FileSection(val fileName: String?, val tracks: List<CueTrack>)

    data class Sheet(
        val title: String?,
        val performer: String?,
        val genre: String?,
        val year: Int,
        val files: List<FileSection>,
    )

    private class TrackBuilder(val number: Int) {
        var title: String? = null
        var performer: String? = null
        var index00Ms: Long? = null
        var index01Ms: Long? = null
    }

    private class SectionBuilder(val fileName: String?) {
        val tracks = mutableListOf<CueTrack>()
    }

    fun parse(text: String): Sheet? {
        var albumTitle: String? = null
        var albumPerformer: String? = null
        var genre: String? = null
        var year = 0
        val sections = mutableListOf<SectionBuilder>()
        var section: SectionBuilder? = null
        var track: TrackBuilder? = null

        fun flushTrack() {
            val current = track ?: return
            val start = current.index01Ms ?: current.index00Ms
            val totalTracks = sections.sumOf { it.tracks.size }
            if (start != null && totalTracks < MAX_CUE_TRACKS) {
                val owner = section ?: SectionBuilder(null).also { sections += it; section = it }
                owner.tracks += CueTrack(current.number, current.title, current.performer, start)
            }
            track = null
        }

        for (rawLine in text.lineSequence()) {
            if (rawLine.length > 8_192) continue
            val line = rawLine.trim().trimStart('\uFEFF')
            if (line.isEmpty()) continue
            val command = line.substringBefore(' ').substringBefore('\t').uppercase(Locale.ROOT)
            val rest = line.substring(command.length).trim()
            when (command) {
                "FILE" -> {
                    flushTrack()
                    if (sections.size >= MAX_CUE_SECTIONS) {
                        section = null
                    } else {
                        section = SectionBuilder(parseFileName(rest)).also { sections += it }
                    }
                }
                "TRACK" -> {
                    flushTrack()
                    val number = rest.substringBefore(' ').toIntOrNull()
                    track = if (number != null && number in 1..999) {
                        TrackBuilder(number)
                    } else {
                        null
                    }
                }
                "TITLE" -> {
                    val value = unquote(rest)
                    if (track != null) track?.title = value else if (albumTitle == null) albumTitle = value
                }
                "PERFORMER" -> {
                    val value = unquote(rest)
                    if (track != null) track?.performer = value else if (albumPerformer == null) albumPerformer = value
                }
                "INDEX" -> {
                    val parts = rest.split(WHITESPACE)
                    if (parts.size >= 2 && track != null) {
                        val startMs = parseIndexTime(parts[1])
                        when (parts[0].toIntOrNull()) {
                            0 -> track?.index00Ms = startMs
                            1 -> track?.index01Ms = startMs
                        }
                    }
                }
                "REM" -> {
                    val remCommand = rest.substringBefore(' ').uppercase(Locale.ROOT)
                    val remRest = rest.substring(remCommand.length).trim()
                    when (remCommand) {
                        "DATE" -> year = YEAR_REGEX
                            .find(remRest)?.value?.toIntOrNull() ?: year
                        "GENRE" -> genre = unquote(remRest)
                    }
                }
            }
        }
        flushTrack()

        val files = sections.map { builder ->
            FileSection(
                fileName = builder.fileName,
                // Duplicate numbers collide on the derived track id
                // (uri#number): first wins, like the core cue parser.
                tracks = builder.tracks
                    .distinctBy { it.number }
                    .sortedWith(compareBy({ it.startMs }, { it.number })),
            )
        }.filter { it.tracks.isNotEmpty() || it.fileName != null }
        if (files.all { it.tracks.isEmpty() }) return null
        return Sheet(albumTitle, albumPerformer, genre, year, files)
    }

    /** `FILE "album.flac" WAVE` / `FILE album.flac WAVE` — the name, without the type. */
    private fun parseFileName(rest: String): String? {
        if (rest.startsWith("\"")) {
            val closing = rest.indexOf('"', 1)
            if (closing > 1) return rest.substring(1, closing)
        }
        return rest.substringBefore(' ').substringBefore('\t').takeIf { it.isNotBlank() }
    }

    private fun unquote(value: String): String? {
        val trimmed = value.trim()
        val unquoted = if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            trimmed.substring(1, trimmed.length - 1)
        } else {
            trimmed
        }
        return unquoted.trim().take(2_048).takeIf { it.isNotEmpty() }
    }

    /** `mm:ss:ff` with 75 frames per second; null when malformed. */
    private fun parseIndexTime(value: String): Long? {
        val parts = value.split(':')
        if (parts.size != 3) return null
        val minutes = parts[0].toLongOrNull() ?: return null
        val seconds = parts[1].toLongOrNull() ?: return null
        val frames = parts[2].toLongOrNull() ?: return null
        // mm:ss:ff validity (ss<60, ff<75) and a minutes cap: unchecked
        // values overflowed the multiplication into negative start times.
        if (minutes !in 0..100_000 || seconds !in 0..59 || frames !in 0..74) return null
        return ((minutes * 60 + seconds) * 1000) + frames * 1000 / 75
    }
}
