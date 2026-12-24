package io.github.asterlywin.navora.core.database

import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.Track
import kotlinx.coroutines.flow.Flow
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
        trackDao.observeAll().map { list -> list.map { it.toTrack() } }

    fun observeFavorites(): Flow<List<Track>> =
        trackDao.observeFavorites().map { list -> list.map { it.toTrack() } }

    fun observeFolders(): Flow<List<String>> = trackDao.observeFolders()

    fun search(query: String): Flow<List<Track>> {
        val ftsQuery = toFtsQuery(query)
        return if (ftsQuery.isEmpty()) observeTracks()
        else trackDao.search(ftsQuery).map { list -> list.map { it.toTrack() } }
    }

    suspend fun trackById(id: Long): Track? = trackDao.byId(id)?.toTrack()

    suspend fun setFavorite(id: Long, favorite: Boolean) = trackDao.setFavorite(id, favorite)

    /**
     * Replace the MediaStore part of the library with a fresh scan. Favorites and
     * ReplayGain values already known survive; external tracks are untouched.
     */
    suspend fun applyScan(scanned: List<Track>) {
        val existing = trackDao.allOnce().associateBy { it.id }
        val merged = scanned.map { track ->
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
        trackDao.upsertAll(merged.map { TrackEntity.from(it) })
        if (merged.isNotEmpty()) {
            trackDao.deleteMissingMediaStore(merged.map { it.id })
        }
    }

    suspend fun upsertExternal(track: Track) = trackDao.upsert(TrackEntity.from(track))

    // Playlists -------------------------------------------------------------

    fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylists().map { list ->
            list.map { Playlist(it.id, it.name, it.createdAtMs, it.trackCount) }
        }

    suspend fun createPlaylist(name: String): Long =
        playlistDao.insertPlaylist(PlaylistEntity(name = name, createdAtMs = System.currentTimeMillis()))

    suspend fun renamePlaylist(id: Long, name: String) = playlistDao.rename(id, name)

    suspend fun deletePlaylist(id: Long) {
        playlistDao.clearTracks(id)
        playlistDao.deletePlaylist(id)
    }

    fun observePlaylistTracks(playlistId: Long): Flow<List<Track>> =
        playlistDao.observePlaylistTracks(playlistId).map { list -> list.map { it.toTrack() } }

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
        val byId = trackDao.byIds(items.map { it.trackId }).associateBy { it.id }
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

    companion object {
        /** Turns free text into a prefix FTS query: `love song` -> `love* song*`. */
        fun toFtsQuery(raw: String): String =
            raw.trim()
                .split(Regex("\\s+"))
                .map { it.replace("\"", "") }
                .filter { it.isNotEmpty() }
                .joinToString(" ") { "\"$it\"*" }
    }
}
