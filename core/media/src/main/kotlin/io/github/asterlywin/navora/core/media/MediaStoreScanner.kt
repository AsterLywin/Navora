package io.github.asterlywin.navora.core.media

import android.content.ContentResolver
import android.content.ContentUris
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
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

/**
 * Reads the device music library from MediaStore. Phase 1 scope: audio the system
 * indexes as music, with folder paths for include/exclude, album art URIs, and
 * ReplayGain tags read from the files themselves (MediaStore does not expose them).
 */
class MediaStoreScanner(private val contentResolver: ContentResolver) {

    suspend fun scan(readReplayGain: Boolean = true): List<Track> = withContext(Dispatchers.IO) {
        val tracks = try {
            queryTracks(FULL_PROJECTION)
        } catch (e: IllegalArgumentException) {
            // Some OEM MediaStore providers reject optional columns (genre /
            // album_artist) with "Invalid column". The library must still load:
            // retry once with only the columns every provider has.
            Log.w(TAG, "MediaStore rejected optional columns, retrying with core projection", e)
            queryTracks(CORE_PROJECTION)
        }
        if (!readReplayGain || tracks.isEmpty()) {
            tracks
        } else {
            // One file open per track: sequential probing made a large
            // library scan take minutes. Bounded parallelism (storage is
            // the bottleneck; more workers just thrash it), order preserved.
            // Chunked: one async per track materialised 10k+ deferreds
            // (and their closures) before the semaphore let 4 run.
            val gate = Semaphore(REPLAY_GAIN_WORKERS)
            val out = ArrayList<Track>(tracks.size)
            for (chunk in tracks.chunked(RG_CHUNK)) {
                currentCoroutineContext().ensureActive()
                out += coroutineScope {
                    chunk.map { track ->
                        async {
                            gate.withPermit {
                                val tags = readReplayGainTags(Uri.parse(track.uri))
                                if (tags.isEmpty) track
                                else track.copy(
                                    replayGainTrackDb = tags.trackGainDb,
                                    replayGainAlbumDb = tags.albumGainDb,
                                    replayGainTrackPeak = tags.trackPeak,
                                    replayGainAlbumPeak = tags.albumPeak,
                                )
                            }
                        }
                    }.awaitAll()
                }
            }
            out
        }
    }

    private suspend fun queryTracks(projection: Array<String>): List<Track> {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val tracks = ArrayList<Track>()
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
                    tracks += Track(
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
                        folderPath = str(pathCol)?.take(2_048)?.trimEnd('/') ?: "",
                        dateAddedSec = long(addedCol).coerceAtLeast(0L),
                        sizeBytes = long(sizeCol).coerceAtLeast(0L),
                        mimeType = str(mimeCol)?.take(128),
                        source = TrackSource.MEDIASTORE,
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
        )
        private val FULL_PROJECTION = CORE_PROJECTION + arrayOf(
            MediaStore.Audio.Media.ALBUM_ARTIST,
            MediaStore.Audio.Media.GENRE,
        )
        private val ALBUM_ART_URI: Uri = Uri.parse("content://media/external/audio/albumart")
    }
}
