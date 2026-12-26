package io.github.asterlywin.navora.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {

    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE")
    fun observeAll(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks")
    suspend fun allOnce(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE id IN (:ids)")
    suspend fun byIds(ids: List<Long>): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE id = :id")
    suspend fun byId(id: Long): TrackEntity?

    @Query("SELECT * FROM tracks WHERE isFavorite = 1 ORDER BY title COLLATE NOCASE")
    fun observeFavorites(): Flow<List<TrackEntity>>

    @Query(
        """
        SELECT tracks.* FROM tracks
        JOIN tracks_fts ON tracks.id = tracks_fts.rowid
        WHERE tracks_fts MATCH :query
        ORDER BY tracks.title COLLATE NOCASE
        LIMIT 1000
        """,
    )
    fun search(query: String): Flow<List<TrackEntity>>

    @Query("SELECT DISTINCT folderPath FROM tracks WHERE source = 'MEDIASTORE' ORDER BY folderPath")
    fun observeFolders(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tracks: List<TrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(track: TrackEntity)

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM tracks WHERE source = 'SAF' AND sourceRoot = :root")
    suspend fun deleteBySourceRoot(root: String)

    @Query("UPDATE tracks SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE tracks SET rating = :rating WHERE id = :id")
    suspend fun setRating(id: Long, rating: Int)

    /**
     * Find-missing-files relink: point the row at the file's new location.
     * Only the locator columns change — rating, statistics, favorite and
     * playlist membership (keyed by track id) all survive untouched.
     */
    @Query(
        """UPDATE tracks SET uri = :uri, folderPath = :folderPath,
           sourceRoot = :sourceRoot, source = :source WHERE id = :id""",
    )
    suspend fun relink(
        id: Long,
        uri: String,
        folderPath: String,
        sourceRoot: String,
        source: String,
    ): Int

    @Query(
        """UPDATE tracks SET playCount = playCount + 1, lastPlayedAtMs = :atMs,
           totalListenedMs = totalListenedMs + :listenedMs WHERE id = :id""",
    )
    suspend fun recordPlay(id: Long, atMs: Long, listenedMs: Long)

    @Query("UPDATE tracks SET totalListenedMs = totalListenedMs + :listenedMs WHERE id = :id")
    suspend fun addListened(id: Long, listenedMs: Long)

    @Query("SELECT COUNT(*) FROM tracks")
    fun observeCount(): Flow<Int>

    /** Restore: write back favorite/rating/statistics for one matched track. */
    @Query(
        """UPDATE tracks SET isFavorite = :favorite, rating = :rating,
           playCount = :playCount, lastPlayedAtMs = :lastPlayedAtMs,
           totalListenedMs = :totalListenedMs WHERE id = :id""",
    )
    suspend fun restoreUserData(
        id: Long,
        favorite: Boolean,
        rating: Int,
        playCount: Int,
        lastPlayedAtMs: Long,
        totalListenedMs: Long,
    )
}

data class PlaylistWithCount(
    val id: Long,
    val name: String,
    val createdAtMs: Long,
    val trackCount: Int,
    val kind: String,
    val autoUpdate: Boolean,
    val rules: String?,
    val modifiedAtMs: Long = 0L,
    val groupName: String? = null,
    val resumeTrackId: Long? = null,
    val resumePositionMs: Long = 0L,
    val resumeIndex: Int = -1,
)

@Dao
interface PlaylistDao {

    @Query(
        """
        SELECT p.id, p.name, p.createdAtMs, COUNT(pt.trackId) AS trackCount, p.kind, p.autoUpdate, p.rules, p.modifiedAtMs, p.groupName, p.resumeTrackId, p.resumePositionMs, p.resumeIndex
        FROM playlists p LEFT JOIN playlist_tracks pt ON pt.playlistId = p.id
        GROUP BY p.id ORDER BY p.name COLLATE NOCASE
        """,
    )
    fun observePlaylists(): Flow<List<PlaylistWithCount>>

    @Insert
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, modifiedAtMs = :modifiedAtMs WHERE id = :id")
    suspend fun rename(id: Long, name: String, modifiedAtMs: Long)

    /** W7: stamp a content change for the manager's modified sort. */
    @Query("UPDATE playlists SET modifiedAtMs = :modifiedAtMs WHERE id = :id")
    suspend fun touch(id: Long, modifiedAtMs: Long)

    /** Move a playlist into a group (folder); null ungroups it. */
    @Query(
        "UPDATE playlists SET groupName = :groupName, modifiedAtMs = :modifiedAtMs WHERE id = :id",
    )
    suspend fun setGroup(id: Long, groupName: String?, modifiedAtMs: Long)

    /**
     * Save the per-playlist resume point. Deliberately does NOT stamp
     * modifiedAtMs: playback progress is not a content change and must
     * not reshuffle the manager's modified sort every few seconds.
     */
    @Query(
        """UPDATE playlists SET resumeTrackId = :trackId,
           resumePositionMs = :positionMs, resumeIndex = :index WHERE id = :id""",
    )
    suspend fun saveResume(id: Long, trackId: Long, positionMs: Long, index: Int)

    @Query(
        """UPDATE playlists SET resumeTrackId = NULL,
           resumePositionMs = 0, resumeIndex = -1 WHERE id = :id""",
    )
    suspend fun clearResume(id: Long)

    /** A deleted track must not leave a resume point pointing at nothing. */
    @Query(
        """UPDATE playlists SET resumeTrackId = NULL,
           resumePositionMs = 0, resumeIndex = -1 WHERE resumeTrackId IN (:trackIds)""",
    )
    suspend fun clearResumeForTracks(trackIds: List<Long>)

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun playlistById(id: Long): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE kind = 'SMART'")
    suspend fun smartPlaylists(): List<PlaylistEntity>

    @Query("SELECT * FROM playlists ORDER BY id")
    suspend fun allPlaylistsOnce(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_tracks ORDER BY playlistId, position")
    suspend fun allPlaylistTracksOnce(): List<PlaylistTrackEntity>

    @Query("DELETE FROM playlist_tracks")
    suspend fun clearAllTracks()

    @Query("DELETE FROM playlists")
    suspend fun deleteAllPlaylists()

    @Query(
        """UPDATE playlists SET name = :name, kind = :kind, autoUpdate = :autoUpdate,
           rules = :rules WHERE id = :id""",
    )
    suspend fun updatePlaylist(
        id: Long,
        name: String,
        kind: String,
        autoUpdate: Boolean,
        rules: String?,
    )

    @Query("DELETE FROM playlist_tracks WHERE trackId NOT IN (SELECT id FROM tracks)")
    suspend fun pruneOrphanTracks()

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearTracks(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTracks(items: List<PlaylistTrackEntity>)

    @Query(
        """
        SELECT tracks.* FROM playlist_tracks
        JOIN tracks ON tracks.id = playlist_tracks.trackId
        WHERE playlist_tracks.playlistId = :playlistId
        ORDER BY playlist_tracks.position
        """,
    )
    fun observePlaylistTracks(playlistId: Long): Flow<List<TrackEntity>>

    @Query("SELECT trackId FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position")
    suspend fun playlistTrackIds(playlistId: Long): List<Long>

    /** Every smart playlist's track ids in one query (refresh must not N+1). */
    @Query(
        """SELECT playlist_tracks.* FROM playlist_tracks
           JOIN playlists ON playlists.id = playlist_tracks.playlistId
           WHERE playlists.kind = 'SMART'
           ORDER BY playlist_tracks.playlistId, playlist_tracks.position""",
    )
    suspend fun smartPlaylistTracks(): List<PlaylistTrackEntity>

    @Transaction
    suspend fun replaceTracks(playlistId: Long, trackIds: List<Long>) {
        clearTracks(playlistId)
        insertTracks(trackIds.mapIndexed { index, trackId ->
            PlaylistTrackEntity(playlistId = playlistId, position = index, trackId = trackId)
        })
    }
}

@Dao
interface QueueDao {

    @Query("SELECT * FROM queue_items ORDER BY position")
    suspend fun items(): List<QueueItemEntity>

    @Query("SELECT * FROM queue_meta WHERE id = 1")
    suspend fun meta(): QueueMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<QueueItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMeta(meta: QueueMetaEntity)

    /**
     * Meta-only update (position/index/shuffle/repeat) without rewriting the
     * queue items. Returns rows updated: 0 means no persisted queue exists
     * yet and the caller must do a full save instead.
     */
    @Query(
        """UPDATE queue_meta SET currentIndex = :currentIndex,
           positionMs = :positionMs, shuffle = :shuffle, repeat = :repeat,
           smartShuffle = :smartShuffle WHERE id = 1""",
    )
    suspend fun updateMeta(
        currentIndex: Int,
        positionMs: Long,
        shuffle: Boolean,
        repeat: String,
        smartShuffle: Boolean,
    ): Int

    @Query("DELETE FROM queue_items")
    suspend fun clearItems()

    @Query("DELETE FROM queue_meta")
    suspend fun clearMeta()

    @Transaction
    suspend fun save(items: List<QueueItemEntity>, meta: QueueMetaEntity) {
        clearItems()
        insertItems(items)
        insertMeta(meta)
    }

    @Transaction
    suspend fun clear() {
        clearItems()
        clearMeta()
    }
}

@Dao
interface BookmarkDao {

    @Query("SELECT * FROM bookmarks ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE trackId = :trackId ORDER BY isAuto DESC, positionMs")
    fun observeForTrack(trackId: Long): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE trackId = :trackId AND isAuto = 1 LIMIT 1")
    suspend fun autoForTrack(trackId: Long): BookmarkEntity?

    @Insert
    suspend fun insert(bookmark: BookmarkEntity): Long

    @Insert
    suspend fun insertAll(bookmarks: List<BookmarkEntity>)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun delete(id: Long)

    /** W7 bookmark manager: rename / move the resume point. */
    @Query("UPDATE bookmarks SET label = :label WHERE id = :id")
    suspend fun rename(id: Long, label: String)

    @Query("UPDATE bookmarks SET positionMs = :positionMs WHERE id = :id")
    suspend fun setPosition(id: Long, positionMs: Long)

    @Query("DELETE FROM bookmarks WHERE trackId = :trackId AND isAuto = 1")
    suspend fun deleteAuto(trackId: Long)

    @Query("DELETE FROM bookmarks WHERE trackId NOT IN (SELECT id FROM tracks)")
    suspend fun pruneOrphans()

    @Query("SELECT * FROM bookmarks ORDER BY id")
    suspend fun allOnce(): List<BookmarkEntity>

    @Query("DELETE FROM bookmarks")
    suspend fun deleteAll()
}
