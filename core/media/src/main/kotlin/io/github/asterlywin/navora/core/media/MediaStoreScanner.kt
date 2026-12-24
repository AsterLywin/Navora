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
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ARTIST,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.GENRE,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val tracks = ArrayList<Track>()
        contentResolver.query(collection, projection, selection, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumArtistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
            val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val genreCol = cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
            val yearCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val trackCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
            val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(collection, id)
                val albumId = cursor.getLong(albumIdCol)
                val artworkUri = if (albumId > 0) {
                    ContentUris.withAppendedId(ALBUM_ART_URI, albumId).toString()
                } else {
                    null
                }
                val rawTrack = cursor.getInt(trackCol)
                tracks += Track(
                    id = id,
                    title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: UNKNOWN,
                    artist = cleanUnknown(cursor.getString(artistCol)),
                    album = cleanUnknown(cursor.getString(albumCol)),
                    albumArtist = cleanUnknown(
                        if (albumArtistCol >= 0) cursor.getString(albumArtistCol) else null,
                    ).ifBlank { cleanUnknown(cursor.getString(artistCol)) },
                    genre = if (genreCol >= 0) cursor.getString(genreCol) else null,
                    year = cursor.getInt(yearCol),
                    durationMs = cursor.getLong(durationCol),
                    // MediaStore packs disc*1000 + track into TRACK.
                    trackNumber = rawTrack % 1000,
                    discNumber = rawTrack / 1000,
                    uri = uri.toString(),
                    artworkUri = artworkUri,
                    folderPath = cursor.getString(pathCol)?.trimEnd('/') ?: "",
                    dateAddedSec = cursor.getLong(addedCol),
                    sizeBytes = cursor.getLong(sizeCol),
                    mimeType = cursor.getString(mimeCol),
                    source = TrackSource.MEDIASTORE,
                )
            }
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

    fun readReplayGainTags(uri: Uri): ReplayGainTags =
        try {
            contentResolver.openInputStream(uri)?.use { ReplayGainTagsReader.read(it) }
                ?: ReplayGainTags()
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
        private const val UNKNOWN = "<unknown>"
        private val ALBUM_ART_URI: Uri = Uri.parse("content://media/external/audio/albumart")
    }
}
