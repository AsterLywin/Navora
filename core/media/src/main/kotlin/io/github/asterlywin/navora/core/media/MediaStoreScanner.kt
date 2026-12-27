package io.github.asterlywin.navora.core.media

import android.content.ContentResolver
import android.content.ContentUris
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import io.github.asterlywin.navora.core.model.ScanRules
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Reads the device music library from MediaStore. Phase 1 scope: audio the system
 * indexes as music, with folder paths for include/exclude, album art URIs, and
 * ReplayGain tags read from the files themselves (MediaStore does not expose them).
 *
 * Cover art is per-track like the reference player ("Find in tags", then album art, then
 * "Find in file folder"): when [cacheDir] is given, each track's embedded
 * picture is extracted once per file version into [EmbeddedArtworkCache]
 * and stored as the track's artworkUri; the MediaStore albumart thumbnail
 * (album-keyed, wrong-album art possible) and folder cover images are
 * only fallbacks. Without [cacheDir] the scan keeps the old
 * albumart-only behaviour.
 */
class MediaStoreScanner(
    private val contentResolver: ContentResolver,
    private val cacheDir: File? = null,
) {

    private val artworkCache: EmbeddedArtworkCache? =
        cacheDir?.let { EmbeddedArtworkCache(EmbeddedArtworkCache.dirIn(it, "mediastore")) }
    private val artworkExtractor = EmbeddedArtworkExtractor(contentResolver)

    // Last ArtworkReloadSignal generation this scanner honoured; a newer
    // generation ("reload album artwork") forces re-extraction.
    @Volatile
    private var honouredReloadGeneration: Long = ArtworkReloadSignal.currentGeneration()

    suspend fun scan(
        readReplayGain: Boolean = true,
        forceArtworkReload: Boolean = false,
        /** W5 hidden folders: false drops dot-folder/dot-file tracks. */
        showHiddenFolders: Boolean = true,
        /**
         * Previous scan's tracks by URI (see [IncrementalScan.knownByUri]).
         * A file whose size+mtime still match is not opened at all: its
         * stored ReplayGain values are reused instead of re-reading tags
         * from every file on every cold start. Empty = probe everything.
         */
        known: Map<String, KnownTrackFile> = emptyMap(),
    ): List<Track> = withContext(Dispatchers.IO) {
        val scanned = try {
            queryTracks(FULL_PROJECTION, showHiddenFolders)
        } catch (e: IllegalArgumentException) {
            // Some OEM MediaStore providers reject optional columns (genre /
            // album_artist) with "Invalid column". The library must still load:
            // retry once with only the columns every provider has.
            Log.w(TAG, "MediaStore rejected optional columns, retrying with core projection", e)
            queryTracks(CORE_PROJECTION, showHiddenFolders)
        }
        val tracks = scanned.map { it.track }
        val enrichArtwork = artworkCache != null
        if ((!readReplayGain && !enrichArtwork) || tracks.isEmpty()) {
            tracks
        } else {
            val generation = ArtworkReloadSignal.currentGeneration()
            val forceArtwork = forceArtworkReload ||
                generation != honouredReloadGeneration
            honouredReloadGeneration = generation
            val folderCovers = if (enrichArtwork) queryFolderCovers() else emptyMap()
            // One file open per track: sequential probing made a large
            // library scan take minutes. Bounded parallelism (storage is
            // the bottleneck; more workers just thrash it), order preserved.
            // Chunked: one async per track materialised 10k+ deferreds
            // (and their closures) before the semaphore let 4 run.
            val gate = Semaphore(REPLAY_GAIN_WORKERS)
            val out = ArrayList<Track>(tracks.size)
            for (chunk in scanned.chunked(RG_CHUNK)) {
                currentCoroutineContext().ensureActive()
                out += coroutineScope {
                    chunk.map { entry ->
                        async {
                            gate.withPermit {
                                var track = entry.track
                                if (readReplayGain) {
                                    val prior = known[track.uri]
                                    if (IncrementalScan.isUnchanged(
                                            prior,
                                            track.sizeBytes,
                                            entry.modifiedMs,
                                        )
                                    ) {
                                        // Unchanged file: reuse the stored
                                        // values (all-null means the last
                                        // probe found no tag) and never
                                        // open the stream.
                                        track = track.copy(
                                            replayGainTrackDb =
                                                prior!!.replayGainTrackDb,
                                            replayGainAlbumDb =
                                                prior.replayGainAlbumDb,
                                            replayGainTrackPeak =
                                                prior.replayGainTrackPeak,
                                            replayGainAlbumPeak =
                                                prior.replayGainAlbumPeak,
                                        )
                                    } else {
                                        val tags =
                                            readReplayGainTags(Uri.parse(track.uri))
                                        if (!tags.isEmpty) {
                                            track = track.copy(
                                                replayGainTrackDb = tags.trackGainDb,
                                                replayGainAlbumDb = tags.albumGainDb,
                                                replayGainTrackPeak = tags.trackPeak,
                                                replayGainAlbumPeak = tags.albumPeak,
                                            )
                                        }
                                    }
                                }
                                if (enrichArtwork) {
                                    track = track.copy(
                                        artworkUri = resolveArtworkUri(
                                            track = track,
                                            modifiedMs = entry.modifiedMs,
                                            folderCoverUri = folderCovers[
                                                folderKey(track.folderPath)
                                            ],
                                            force = forceArtwork,
                                        ),
                                    )
                                }
                                track
                            }
                        }
                    }.awaitAll()
                }
            }
            // Drop cache entries for tracks/versions no longer scanned.
            artworkCache?.prune(
                scanned.mapTo(HashSet()) { entry ->
                    artworkCache.key(
                        entry.track.uri,
                        entry.modifiedMs,
                        entry.track.sizeBytes,
                    )
                },
            )
            out
        }
    }

    /**
     * Embedded picture first (cached per file version; extracted on a
     * miss or forced reload), then the MediaStore albumart thumbnail
     * already on the track, then the folder cover. See [ArtworkChoice].
     */
    private fun resolveArtworkUri(
        track: Track,
        modifiedMs: Long,
        folderCoverUri: String?,
        force: Boolean,
    ): String? {
        val cache = artworkCache ?: return track.artworkUri
        val embeddedUri = try {
            when (val lookup = if (force) {
                EmbeddedArtworkCache.Lookup.Unknown
            } else {
                cache.lookup(track.uri, modifiedMs, track.sizeBytes)
            }) {
                is EmbeddedArtworkCache.Lookup.Hit ->
                    Uri.fromFile(lookup.file).toString()
                EmbeddedArtworkCache.Lookup.KnownNone -> null
                EmbeddedArtworkCache.Lookup.Unknown -> {
                    val bytes = artworkExtractor.extract(
                        Uri.parse(track.uri),
                        track.sizeBytes,
                        track.mimeType,
                    )
                    val stored = bytes?.let {
                        cache.store(track.uri, modifiedMs, track.sizeBytes, it)
                    }
                    if (stored == null) {
                        cache.storeNone(track.uri, modifiedMs, track.sizeBytes)
                    }
                    stored?.let { Uri.fromFile(it).toString() }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Embedded artwork resolve failed for ${track.uri}", e)
            null
        }
        return ArtworkChoice.choose(embeddedUri, track.artworkUri, folderCoverUri)
    }

    /**
     * Cover images sitting in album folders, keyed by lowercase relative
     * path. Needs image access the app may not hold (no
     * READ_MEDIA_IMAGES; READ_EXTERNAL_STORAGE only up to API 32), so
     * any failure simply means no folder-cover fallback this scan.
     */
    private fun queryFolderCovers(): Map<String, String> {
        val names = ArtworkChoice.FOLDER_COVER_NAMES
        val selection = "LOWER(${MediaStore.Images.Media.DISPLAY_NAME}) IN (" +
            names.joinToString(",") { "?" } + ")"
        val best = HashMap<String, Pair<Int, String>>()
        try {
            contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.RELATIVE_PATH,
                ),
                selection,
                names.toTypedArray(),
                null,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                val pathCol = cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                if (idCol < 0 || nameCol < 0 || pathCol < 0) return emptyMap()
                while (cursor.moveToNext()) {
                    val rank = ArtworkChoice.folderCoverRank(
                        cursor.getString(nameCol) ?: continue,
                    ) ?: continue
                    val key = folderKey(cursor.getString(pathCol) ?: continue)
                    val uri = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        cursor.getLong(idCol),
                    ).toString()
                    val existing = best[key]
                    if (existing == null || rank < existing.first) {
                        best[key] = rank to uri
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Folder cover query unavailable", e)
            return emptyMap()
        }
        return best.mapValues { it.value.second }
    }

    private fun folderKey(relativePath: String): String =
        relativePath.trim().trimEnd('/').lowercase()

    private data class ScannedTrack(val track: Track, val modifiedMs: Long)

    private suspend fun queryTracks(
        projection: Array<String>,
        showHiddenFolders: Boolean,
    ): List<ScannedTrack> {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val tracks = ArrayList<ScannedTrack>()
        val seenIds = HashSet<Long>()
        contentResolver.query(collection, projection, selection, null, null)?.use { cursor ->
            // Optional columns may be absent; core columns are read defensively too,
            // so a provider that omits one degrades a field instead of killing the scan.
            fun col(name: String) = cursor.getColumnIndex(name)
            val idCol = col(MediaStore.Audio.Media._ID)
            val titleCol = col(MediaStore.Audio.Media.TITLE)
            val artistCol = col(MediaStore.Audio.Media.ARTIST)
            val albumCol = col(MediaStore.Audio.Media.ALBUM)
            val albumArtistCol = col(MediaStore.Audio.Media.ALBUM_ARTIST)
            val albumIdCol = col(MediaStore.Audio.Media.ALBUM_ID)
            val genreCol = col(MediaStore.Audio.Media.GENRE)
            val yearCol = col(MediaStore.Audio.Media.YEAR)
            val durationCol = col(MediaStore.Audio.Media.DURATION)
            val trackCol = col(MediaStore.Audio.Media.TRACK)
            val pathCol = col(MediaStore.Audio.Media.RELATIVE_PATH)
            val addedCol = col(MediaStore.Audio.Media.DATE_ADDED)
            val sizeCol = col(MediaStore.Audio.Media.SIZE)
            val mimeCol = col(MediaStore.Audio.Media.MIME_TYPE)
            val modifiedCol = col(MediaStore.Audio.Media.DATE_MODIFIED)
            val displayNameCol = col(MediaStore.Audio.Media.DISPLAY_NAME)
            if (idCol < 0) return emptyList()

            fun str(c: Int): String? =
                if (c < 0 || cursor.isNull(c)) null else cursor.getString(c)
            fun long(c: Int): Long =
                if (c < 0 || cursor.isNull(c)) 0L else cursor.getLong(c)
            fun int(c: Int): Int =
                if (c < 0 || cursor.isNull(c)) 0 else cursor.getInt(c)

            var rows = 0
            while (cursor.moveToNext()) {
                // A cancelled scan must stop walking a huge cursor.
                if (++rows % 1024 == 0) currentCoroutineContext().ensureActive()
                // One hostile row (bad type, huge blob, duplicate id) must not
                // take the whole library down with it.
                try {
                    val id = long(idCol)
                    if (id <= 0 || !seenIds.add(id)) continue
                    val uri = ContentUris.withAppendedId(collection, id)
                    val albumId = long(albumIdCol)
                    val album = cleanUnknown(str(albumCol))
                    // No known album means no trustworthy cover: MediaStore
                    // still hands out an albumart URI for the shared
                    // "<unknown>" album bucket, which loads as a broken or
                    // wrong image. Null lets the emblem placeholder show.
                    val artworkUri = if (albumId > 0 && album.isNotEmpty()) {
                        ContentUris.withAppendedId(ALBUM_ART_URI, albumId).toString()
                    } else {
                        null
                    }
                    val rawTrack = int(trackCol).coerceAtLeast(0)
                    val artist = cleanUnknown(str(artistCol))
                    val folderPath = str(pathCol)?.take(2_048)?.trimEnd('/') ?: ""
                    val fileName = str(displayNameCol)?.take(1_024)
                        ?.trim().orEmpty()
                    // Hidden folders/files stay out of the library when
                    // the setting is off (same rule as SAF/network scan).
                    if (!showHiddenFolders &&
                        (ScanRules.isHiddenPath(folderPath) ||
                            ScanRules.isHiddenName(fileName))
                    ) {
                        continue
                    }
                    tracks += ScannedTrack(
                        modifiedMs = long(modifiedCol).coerceAtLeast(0L) * 1000L,
                        track = Track(
                            id = id,
                            title = str(titleCol)?.take(2_048)?.takeIf { it.isNotBlank() } ?: UNKNOWN,
                            artist = artist,
                            album = album,
                            albumArtist = cleanUnknown(str(albumArtistCol)).ifBlank { artist },
                            genre = str(genreCol)?.take(512)?.takeIf { it.isNotBlank() },
                            year = int(yearCol).coerceIn(0, 9999),
                            durationMs = long(durationCol).coerceAtLeast(0L),
                            // MediaStore packs disc*1000 + track into TRACK.
                            trackNumber = rawTrack % 1000,
                            discNumber = rawTrack / 1000,
                            uri = uri.toString(),
                            artworkUri = artworkUri,
                            folderPath = folderPath,
                            dateAddedSec = long(addedCol).coerceAtLeast(0L),
                            sizeBytes = long(sizeCol).coerceAtLeast(0L),
                            mimeType = str(mimeCol)?.take(128),
                            source = TrackSource.MEDIASTORE,
                            fileName = fileName,
                            dateModifiedMs =
                                long(modifiedCol).coerceAtLeast(0L) * 1000L,
                        ),
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Skipping unreadable MediaStore row", e)
                }
            }
        }
        return tracks
    }

    fun readReplayGainTags(uri: Uri): ReplayGainTags =
        try {
            contentResolver.openInputStream(uri)?.use { ReplayGainTagsReader.read(it) }
                ?: ReplayGainTags()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ReplayGainTags()
        }

    /** Emits whenever the audio collection changes, so the library can rescan. */
    fun observeChanges(): Flow<Unit> = callbackFlow {
        // CONFLATED: a slow collector (rescan running) keeps the latest
        // change pending instead of trySend dropping it once the default
        // buffer filled, which left the library stale.
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            true,
            observer,
        )
        awaitClose { contentResolver.unregisterContentObserver(observer) }
    }.buffer(Channel.CONFLATED)

    private fun cleanUnknown(value: String?): String =
        value?.take(2_048)?.takeIf { it.isNotBlank() && it != UNKNOWN } ?: ""

    companion object {
        private const val TAG = "MediaStoreScanner"
        private const val REPLAY_GAIN_WORKERS = 4
        private const val RG_CHUNK = 256
        private const val UNKNOWN = "<unknown>"

        private val CORE_PROJECTION = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            // Sort data (v6) + embedded-cover cache key. DISPLAY_NAME and
            // DATE_MODIFIED are basic MediaColumns every provider has,
            // unlike the genre/album_artist pair below.
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATE_MODIFIED,
        )
        private val FULL_PROJECTION = CORE_PROJECTION + arrayOf(
            MediaStore.Audio.Media.ALBUM_ARTIST,
            MediaStore.Audio.Media.GENRE,
        )
        private val ALBUM_ART_URI: Uri = Uri.parse("content://media/external/audio/albumart")
    }
}
