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
import kotlinx.coroutines.flow.callbackFlow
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
        if (!readReplayGain) {
            tracks
        } else {
            tracks.map { track ->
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
    }

    private fun queryTracks(projection: Array<String>): List<Track> {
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

            while (cursor.moveToNext()) {
                // One hostile row (bad type, huge blob, duplicate id) must not
                // take the whole library down with it.
                try {
                    val id = long(idCol)
                    if (id <= 0 || !seenIds.add(id)) continue
                    val uri = ContentUris.withAppendedId(collection, id)
                    val albumId = long(albumIdCol)
                    val artworkUri = if (albumId > 0) {
                        ContentUris.withAppendedId(ALBUM_ART_URI, albumId).toString()
                    } else {
                        null
                    }
                    val rawTrack = int(trackCol).coerceAtLeast(0)
                    val artist = cleanUnknown(str(artistCol))
                    tracks += Track(
                        id = id,
                        title = str(titleCol)?.takeIf { it.isNotBlank() } ?: UNKNOWN,
                        artist = artist,
                        album = cleanUnknown(str(albumCol)),
                        albumArtist = cleanUnknown(str(albumArtistCol)).ifBlank { artist },
                        genre = str(genreCol)?.takeIf { it.isNotBlank() },
                        year = int(yearCol).coerceIn(0, 9999),
                        durationMs = long(durationCol).coerceAtLeast(0L),
                        // MediaStore packs disc*1000 + track into TRACK.
                        trackNumber = rawTrack % 1000,
                        discNumber = rawTrack / 1000,
                        uri = uri.toString(),
                        artworkUri = artworkUri,
                        folderPath = str(pathCol)?.trimEnd('/') ?: "",
                        dateAddedSec = long(addedCol).coerceAtLeast(0L),
                        sizeBytes = long(sizeCol).coerceAtLeast(0L),
                        mimeType = str(mimeCol),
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
    }

    private fun cleanUnknown(value: String?): String =
        value?.takeIf { it.isNotBlank() && it != UNKNOWN } ?: ""

    companion object {
        private const val TAG = "MediaStoreScanner"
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
