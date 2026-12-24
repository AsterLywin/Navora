package io.github.asterlywin.navora.core.database

import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.Track
import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/** Persisted queue snapshot, restored on the next launch. */
data class PersistedQueue(
    val tracks: List<Track>,
    val originalTracks: List<Track>,
    val currentIndex: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeat: String,
)

/**
 * Library, playlists and the persistent queue over Room. The persistent-queue design
 * (queue in the database, restored after the app closes) follows Podium (GPL-3.0,
 * credited in NOTICE).
 */
class LibraryRepository(private val db: NavoraDatabase) {

    private val trackDao get() = db.trackDao()
    private val playlistDao get() = db.playlistDao()
    private val queueDao get() = db.queueDao()

    fun observeTracks(): Flow<List<Track>> =
        trackDao.observeAll().map { list -> list.map { it.toTrack() } }.safeList("tracks")

    fun observeFavorites(): Flow<List<Track>> =
        trackDao.observeFavorites().map { list -> list.map { it.toTrack() } }.safeList("favorites")

    fun observeFolders(): Flow<List<String>> = trackDao.observeFolders().safeList("folders")

    fun search(query: String): Flow<List<Track>> {
        val ftsQuery = toFtsQuery(query)
        return if (ftsQuery.isEmpty()) observeTracks()
        else trackDao.search(ftsQuery).map { list -> list.map { it.toTrack() } }.safeList("search")
    }

    suspend fun trackById(id: Long): Track? = trackDao.byId(id)?.toTrack()

    suspend fun setFavorite(id: Long, favorite: Boolean) = trackDao.setFavorite(id, favorite)

    /**
     * Replace the MediaStore part of the library with a fresh scan. Favorites and
     * ReplayGain values already known survive; external tracks are untouched.
     */
    suspend fun applyScan(scanned: List<Track>) {
        // Duplicate ids in one scan would fight over the same primary key.
        val unique = scanned.distinctBy { it.id }
        val existing = trackDao.allOnce().associateBy { it.id }
        val merged = unique.map { track ->
            val old = existing[track.id]
            if (old == null) {
                track
            } else {
                track.copy(
                    isFavorite = old.isFavorite,
                    replayGainTrackDb = track.replayGainTrackDb ?: old.replayGainTrackDb,
                    replayGainAlbumDb = track.replayGainAlbumDb ?: old.replayGainAlbumDb,
                    replayGainTrackPeak = track.replayGainTrackPeak ?: old.replayGainTrackPeak,
                    replayGainAlbumPeak = track.replayGainAlbumPeak ?: old.replayGainAlbumPeak,
                )
            }
        }
        db.withTransaction {
            // Room chunks inserts itself; deletes are chunked here because a
            // NOT IN (:ids) with a large library exceeds SQLite's variable
            // limit (999 on Android 12) and throws.
            merged.chunked(CHUNK).forEach { chunk ->
                trackDao.upsertAll(chunk.map { TrackEntity.from(it.sanitized()) })
            }
            if (merged.isNotEmpty()) {
                val keep = merged.mapTo(HashSet()) { it.id }
                val missing = existing.values
                    .filter { it.source == "MEDIASTORE" && it.id !in keep }
                    .map { it.id }
                missing.chunked(CHUNK).forEach { trackDao.deleteByIds(it) }
            }
        }
    }

    suspend fun upsertExternal(track: Track) = trackDao.upsert(TrackEntity.from(track.sanitized()))

    // Playlists -------------------------------------------------------------

    fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylists().map { list ->
            list.map { Playlist(it.id, it.name, it.createdAtMs, it.trackCount) }
        }.safeList("playlists")

    suspend fun createPlaylist(name: String): Long =
        playlistDao.insertPlaylist(PlaylistEntity(name = name, createdAtMs = System.currentTimeMillis()))

    suspend fun renamePlaylist(id: Long, name: String) = playlistDao.rename(id, name)

    suspend fun deletePlaylist(id: Long) {
        playlistDao.clearTracks(id)
        playlistDao.deletePlaylist(id)
    }

    fun observePlaylistTracks(playlistId: Long): Flow<List<Track>> =
        playlistDao.observePlaylistTracks(playlistId)
            .map { list -> list.map { it.toTrack() } }.safeList("playlist tracks")

    suspend fun setPlaylistTracks(playlistId: Long, trackIds: List<Long>) =
        playlistDao.replaceTracks(playlistId, trackIds)

    suspend fun addToPlaylist(playlistId: Long, trackIds: List<Long>) {
        val current = playlistDao.playlistTrackIds(playlistId)
        playlistDao.replaceTracks(playlistId, current + trackIds)
    }

    // Persistent queue --------------------------------------------------------

    suspend fun saveQueue(
        tracks: List<Track>,
        originalTracks: List<Track>,
        currentIndex: Int,
        positionMs: Long,
        shuffle: Boolean,
        repeat: String,
    ) {
        if (tracks.isEmpty()) {
            queueDao.clear()
            return
        }
        val originalPositions = originalTracks.mapIndexed { index, track -> track.id to index }.toMap()
        val items = tracks.mapIndexed { index, track ->
            QueueItemEntity(
                position = index,
                trackId = track.id,
                originalPosition = originalPositions[track.id] ?: index,
            )
        }
        queueDao.save(
            items,
            QueueMetaEntity(
                currentIndex = currentIndex,
                positionMs = positionMs,
                shuffle = shuffle,
                repeat = repeat,
            ),
        )
    }

    suspend fun loadQueue(): PersistedQueue? {
        val meta = queueDao.meta() ?: return null
        val items = queueDao.items()
        if (items.isEmpty()) return null
        val byId = items.map { it.trackId }.distinct().chunked(CHUNK)
            .flatMap { trackDao.byIds(it) }.associateBy { it.id }
        val tracks = items.mapNotNull { byId[it.trackId]?.toTrack() }
        if (tracks.isEmpty()) return null
        val original = items.sortedBy { it.originalPosition }
            .mapNotNull { byId[it.trackId]?.toTrack() }
        return PersistedQueue(
            tracks = tracks,
            originalTracks = original,
            currentIndex = meta.currentIndex.coerceIn(0, tracks.lastIndex),
            positionMs = meta.positionMs,
            shuffle = meta.shuffle,
            repeat = meta.repeat,
        )
    }

    suspend fun clearQueue() = queueDao.clear()

    /** A database flow error must surface as an empty list + log, never a crash. */
    private fun <T> Flow<List<T>>.safeList(what: String): Flow<List<T>> =
        catch { e ->
            if (e is CancellationException) throw e
            Log.e(TAG, "Library flow failed: $what", e)
            emit(emptyList())
        }

    companion object {
        private const val TAG = "LibraryRepository"

        /** Safely under SQLite's 999-variable limit on Android 12. */
        private const val CHUNK = 400

        /** Turns free text into a prefix FTS query: `love song` -> `love* song*`. */
        fun toFtsQuery(raw: String): String =
            raw.trim()
                .split(Regex("\\s+"))
                // Keep only letters/digits: a token of pure punctuation inside
                // quotes ("!!!") is a malformed FTS MATCH and SQLite throws,
                // which used to crash the app from the search box.
                .map { token -> token.filter { it.isLetterOrDigit() } }
                .filter { it.isNotEmpty() }
                .joinToString(" ") { "\"$it\"*" }
    }
}

/** Drops non-finite ReplayGain values a hostile tag/scan could carry (NaN breaks DSP/UI). */
private fun Track.sanitized(): Track = copy(
    durationMs = durationMs.coerceAtLeast(0L),
    replayGainTrackDb = replayGainTrackDb?.takeIf { it.isFinite() },
    replayGainAlbumDb = replayGainAlbumDb?.takeIf { it.isFinite() },
    replayGainTrackPeak = replayGainTrackPeak?.takeIf { it.isFinite() && it > 0f },
    replayGainAlbumPeak = replayGainAlbumPeak?.takeIf { it.isFinite() && it > 0f },
)
