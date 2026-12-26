package io.github.asterlywin.navora.core.database

import io.github.asterlywin.navora.core.domain.SmartPlaylistEngine
import io.github.asterlywin.navora.core.model.BackupBookmark
import io.github.asterlywin.navora.core.model.BackupQueue
import io.github.asterlywin.navora.core.model.BackupPlaylist
import io.github.asterlywin.navora.core.model.BackupTrackData
import io.github.asterlywin.navora.core.model.BackupTrackRef
import io.github.asterlywin.navora.core.model.Bookmark
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.model.RestoreReport
import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.PlaylistKind
import io.github.asterlywin.navora.core.model.SmartPlaylistRules
import io.github.asterlywin.navora.core.model.Track
import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Persisted queue snapshot, restored on the next launch. */
data class PersistedQueue(
    val tracks: List<Track>,
    val originalTracks: List<Track>,
    val currentIndex: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeat: String,
    val smartShuffle: Boolean = true,
    /** W7: queue was suspended when persisted (audit §3-8). */
    val suspended: Boolean = false,
)

/**
 * A deleted playlist exactly as it was — the raw row (name, kind, rules,
 * group, resume, timestamps) plus its ordered track ids — so undo
 * restores it bit for bit instead of approximating it from the UI model.
 */
data class DeletedPlaylistSnapshot(
    val entity: PlaylistEntity,
    val trackIds: List<Long>,
)

/** Everything a backup carries from the database side, one snapshot. */
data class BackupDbData(
    val playlists: List<BackupPlaylist>,
    val trackData: List<BackupTrackData>,
    val bookmarks: List<BackupBookmark>,
    val queue: BackupQueue?,
)

/**
 * Library, playlists and the persistent queue over Room. The persistent-queue design
 * (queue in the database, restored after the app closes) follows Podium (GPL-3.0,
 * credited in NOTICE).
 */
class LibraryRepository(private val db: NavoraDatabase) {

    /**
     * Serializes smart-playlist refreshes: a favorite toggle and a counted
     * play racing used to evaluate against different library snapshots and
     * the slower (staler) replaceTracks could land last.
     */
    private val smartRefreshMutex = Mutex()

    private val trackDao get() = db.trackDao()
    private val playlistDao get() = db.playlistDao()
    private val queueDao get() = db.queueDao()
    private val bookmarkDao get() = db.bookmarkDao()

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

    /** Remove tracks from the library database (device file already deleted). */
    suspend fun deleteTracks(ids: List<Long>) {
        if (ids.isEmpty()) return
        // Prune in the same transaction: orphan playlist_tracks rows used
        // to survive, inflating playlist counts (COUNT over the join table)
        // and leaving bookmarks pointing at nothing.
        db.withTransaction {
            ids.chunked(CHUNK).forEach { trackDao.deleteByIds(it) }
            playlistDao.pruneOrphanTracks()
            ids.chunked(CHUNK).forEach { playlistDao.clearResumeForTracks(it) }
            bookmarkDao.pruneOrphans()
        }
        refreshSmartPlaylists()
    }

    /**
     * Find-missing-files relink: the same library row now points at the
     * file's new location. Rating, statistics, favorite, bookmarks and
     * playlist membership are keyed by track id and survive untouched.
     * [folderPath]/[sourceRoot] null keeps the stored value (a MediaStore
     * relink knows the new folder; a SAF relink knows both). False when
     * the track row no longer exists.
     */
    suspend fun relinkTrack(
        trackId: Long,
        newUri: String,
        folderPath: String? = null,
        sourceRoot: String? = null,
        source: io.github.asterlywin.navora.core.model.TrackSource? = null,
    ): Boolean {
        if (newUri.isBlank()) return false
        return db.withTransaction {
            val old = trackDao.byId(trackId) ?: return@withTransaction false
            trackDao.relink(
                id = trackId,
                uri = newUri.take(8_192),
                folderPath = (folderPath ?: old.folderPath).take(2_048),
                sourceRoot = (sourceRoot ?: old.sourceRoot).take(8_192),
                // Adopting the candidate's source keeps the row consistent
                // with the scan that owns that location, so the next
                // rescan keeps (and uri-adopts) it instead of pruning it.
                source = source?.name ?: old.source,
            ) > 0
        }
    }

    suspend fun setFavorite(id: Long, favorite: Boolean) {
        trackDao.setFavorite(id, favorite)
        refreshSmartPlaylists()
    }

    suspend fun setRating(id: Long, rating: Int) {
        trackDao.setRating(id, rating.coerceIn(0, 5))
        refreshSmartPlaylists()
    }

    /** One counted play: count, last-played time and listened time together. */
    suspend fun recordPlay(id: Long, listenedMs: Long, atMs: Long = System.currentTimeMillis()) {
        trackDao.recordPlay(id, atMs, listenedMs.coerceAtLeast(0L))
        refreshSmartPlaylists()
    }

    /** Listened time that did not reach the play threshold still counts as time. */
    suspend fun addListened(id: Long, listenedMs: Long) {
        if (listenedMs > 0) trackDao.addListened(id, listenedMs)
    }

    /**
     * Replace the MediaStore part of the library with a fresh scan. Favorites and
     * ReplayGain values already known survive; external tracks are untouched.
     */
    suspend fun applyScan(scanned: List<Track>) {
        // Duplicate ids in one scan would fight over the same primary key.
        val unique = scanned.distinctBy { it.id }
        db.withTransaction {
            // Snapshot INSIDE the transaction: reading `existing` before it
            // let a favorite/rating/play landing between the read and the
            // REPLACE upsert be silently overwritten by the stale copy.
            val existing = trackDao.allOnce().associateBy { it.id }
            val merged = mergeScan(unique, existing, withReplayGain = true) {
                it.source == "MEDIASTORE"
            }
            // Diff-only upsert: a rescan that changed nothing must not rewrite
            // every row (REPLACE also churns the FTS index and re-emits the
            // whole library flow). Deletes are chunked because a NOT IN (:ids)
            // with a large library exceeds SQLite's variable limit (999 on
            // Android 12) and throws.
            merged.map { TrackEntity.from(it.sanitized()) }
                .filter { existing[it.id] != it }
                .chunked(CHUNK).forEach { trackDao.upsertAll(it) }
            if (merged.isNotEmpty()) {
                val keep = merged.mapTo(HashSet()) { it.id }
                val missing = existing.values
                    .filter { it.source == "MEDIASTORE" && it.id !in keep }
                    .map { it.id }
                missing.chunked(CHUNK).forEach { trackDao.deleteByIds(it) }
            }
            // Auto-update: playlists and bookmarks never point at deleted tracks.
            playlistDao.pruneOrphanTracks()
            bookmarkDao.pruneOrphans()
        }
        refreshSmartPlaylists()
    }

    suspend fun upsertExternal(track: Track) = trackDao.upsert(TrackEntity.from(track.sanitized()))

    /**
     * Replace one SAF root's tracks with a fresh scan of that root. Favorites,
     * rating and statistics survive by track id; other roots and MediaStore
     * tracks are untouched. An empty scan of a root whose permission was lost
     * must NOT wipe the library, so callers only call this on success.
     */
    suspend fun applySafScan(rootUri: String, scanned: List<Track>) {
        val unique = scanned.distinctBy { it.id }
        db.withTransaction {
            // Snapshot inside the transaction (see applyScan).
            val existing = trackDao.allOnce().associateBy { it.id }
            val merged = mergeScan(unique, existing, withReplayGain = false) {
                it.source == "SAF" && it.sourceRoot == rootUri
            }
            val keep = merged.mapTo(HashSet()) { it.id }
            val missing = existing.values
                .filter { it.source == "SAF" && it.sourceRoot == rootUri && it.id !in keep }
                .map { it.id }
            merged.map { TrackEntity.from(it.sanitized()) }
                .filter { existing[it.id] != it }
                .chunked(CHUNK).forEach { trackDao.upsertAll(it) }
            missing.chunked(CHUNK).forEach { trackDao.deleteByIds(it) }
            playlistDao.pruneOrphanTracks()
            bookmarkDao.pruneOrphans()
        }
        refreshSmartPlaylists()
    }

    /** Removing a SAF root removes its tracks (playlists/bookmarks pruned). */
    suspend fun removeSafRoot(rootUri: String) {
        db.withTransaction {
            trackDao.deleteBySourceRoot(rootUri)
            playlistDao.pruneOrphanTracks()
            bookmarkDao.pruneOrphans()
        }
        refreshSmartPlaylists()
    }

    /** After a tag edit: update the library row, keeping user data. */
    suspend fun updateTrackMetadata(track: Track) {
        db.withTransaction {
            val old = trackDao.byId(track.id)
            if (old == null) {
                trackDao.upsert(TrackEntity.from(track.sanitized()))
            } else {
                trackDao.upsert(
                    TrackEntity.from(
                        track.copy(
                            isFavorite = old.isFavorite,
                            rating = old.rating,
                            playCount = old.playCount,
                            lastPlayedAtMs = old.lastPlayedAtMs,
                            totalListenedMs = old.totalListenedMs,
                        ).sanitized(),
                    ),
                )
            }
        }
        refreshSmartPlaylists()
    }

    // Playlists -------------------------------------------------------------

    fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylists().map { list ->
            list.map { it.toPlaylist() }
        }.safeList("playlists")

    suspend fun createPlaylist(
        name: String,
        kind: PlaylistKind = PlaylistKind.MANUAL,
        rules: SmartPlaylistRules? = null,
        autoUpdate: Boolean = true,
    ): Long {
        val now = System.currentTimeMillis()
        val id = playlistDao.insertPlaylist(
            PlaylistEntity(
                name = name.trim().ifBlank { "Playlist" },
                createdAtMs = now,
                modifiedAtMs = now,
                kind = kind.name,
                autoUpdate = autoUpdate,
                rules = if (kind == PlaylistKind.SMART) {
                    SmartPlaylistEngine.encode(rules ?: SmartPlaylistRules())
                } else {
                    null
                },
            ),
        )
        if (kind == PlaylistKind.SMART) refreshSmartPlaylist(id)
        return id
    }

    suspend fun renamePlaylist(id: Long, name: String) =
        playlistDao.rename(
            id, name.trim().ifBlank { "Playlist" }, System.currentTimeMillis(),
        )

    /** Edit a smart playlist's name/rules/auto-update, then re-evaluate it. */
    suspend fun updateSmartPlaylist(
        id: Long,
        name: String,
        rules: SmartPlaylistRules,
        autoUpdate: Boolean,
    ) {
        playlistDao.updatePlaylist(
            id = id,
            name = name.trim().ifBlank { "Playlist" },
            kind = PlaylistKind.SMART.name,
            autoUpdate = autoUpdate,
            rules = SmartPlaylistEngine.encode(rules),
        )
        playlistDao.touch(id, System.currentTimeMillis())
        refreshSmartPlaylist(id)
    }

    suspend fun setPlaylistAutoUpdate(id: Long, autoUpdate: Boolean) {
        db.withTransaction {
            val entity = playlistDao.playlistById(id) ?: return@withTransaction
            playlistDao.updatePlaylist(id, entity.name, entity.kind, autoUpdate, entity.rules)
        }
        if (autoUpdate) refreshSmartPlaylist(id)
    }

    /** Manager action: an independent copy (smart copies stay smart). */
    suspend fun duplicatePlaylist(id: Long, copyName: String): Long? =
        db.withTransaction {
            val entity = playlistDao.playlistById(id) ?: return@withTransaction null
            val now = System.currentTimeMillis()
            val newId = playlistDao.insertPlaylist(
                entity.copy(
                    id = 0, name = copyName, createdAtMs = now, modifiedAtMs = now,
                    // The copy keeps the group but starts with no resume
                    // point: it has never been played from.
                    resumeTrackId = null, resumePositionMs = 0L, resumeIndex = -1,
                ),
            )
            playlistDao.replaceTracks(newId, playlistDao.playlistTrackIds(id))
            newId
        }

    suspend fun deletePlaylist(id: Long) {
        db.withTransaction {
            playlistDao.clearTracks(id)
            playlistDao.deletePlaylist(id)
        }
    }

    /** W7 manager multi-select delete (confirmed in the UI first). */
    suspend fun deletePlaylists(ids: List<Long>) {
        ids.forEach { deletePlaylist(it) }
    }

    /** Move a playlist into group [groupName] (blank/null ungroups it). */
    suspend fun setPlaylistGroup(id: Long, groupName: String?) {
        playlistDao.setGroup(
            id,
            groupName?.trim()?.take(120)?.takeIf { it.isNotEmpty() },
            System.currentTimeMillis(),
        )
    }

    /**
     * Save where playback from this playlist currently is (AIMP
     * Resume/Restart). Called by the playlists UI while its queue plays;
     * the playback service can call the same method once it tracks queue
     * origin. Cheap single-row update, no modified-time stamp.
     */
    suspend fun savePlaylistResume(
        playlistId: Long,
        trackId: Long,
        positionMs: Long,
        index: Int,
    ) {
        if (index < 0) return
        playlistDao.saveResume(
            playlistId, trackId, positionMs.coerceAtLeast(0L), index,
        )
    }

    /** Restart-from-beginning: drop the resume point. */
    suspend fun clearPlaylistResume(playlistId: Long) =
        playlistDao.clearResume(playlistId)

    /**
     * Exact snapshot of a playlist (row + ordered track ids) taken before
     * a delete, for the undo snackbar. Null when it does not exist.
     */
    suspend fun snapshotPlaylist(id: Long): DeletedPlaylistSnapshot? =
        db.withTransaction {
            val entity = playlistDao.playlistById(id)
                ?: return@withTransaction null
            DeletedPlaylistSnapshot(entity, playlistDao.playlistTrackIds(id))
        }

    /**
     * Undo a playlist delete: re-insert the snapshot under its original
     * id (AUTOINCREMENT never reissues it, so nothing can collide) with
     * tracks, order, group and resume exactly as they were. If the id is
     * somehow taken again, the playlist comes back under a fresh id
     * instead of failing. Returns the restored playlist id.
     */
    suspend fun restorePlaylist(snapshot: DeletedPlaylistSnapshot): Long =
        db.withTransaction {
            val taken = playlistDao.playlistById(snapshot.entity.id) != null
            val entity = if (taken) snapshot.entity.copy(id = 0) else snapshot.entity
            val id = playlistDao.insertPlaylist(entity)
            playlistDao.replaceTracks(id, snapshot.trackIds)
            id
        }

    /**
     * W7 "Update content" (audit §3-7): smart playlists re-evaluate; manual
     * playlists drop entries whose track left the library. Returns how many
     * entries the playlist holds afterwards, or null when it does not exist.
     */
    suspend fun updatePlaylistContent(id: Long): Int? {
        val entity = playlistDao.playlistById(id) ?: return null
        if (entity.kind == PlaylistKind.SMART.name) {
            refreshSmartPlaylist(id)
            return playlistDao.playlistTrackIds(id).size
        }
        val ids = playlistDao.playlistTrackIds(id)
        val existing = ids.distinct().chunked(CHUNK)
            .flatMap { trackDao.byIds(it) }.map { it.id }.toSet()
        val kept = ids.filter { it in existing }
        if (kept != ids) {
            playlistDao.replaceTracks(id, kept)
            playlistDao.touch(id, System.currentTimeMillis())
        }
        return kept.size
    }

    fun observePlaylistTracks(playlistId: Long): Flow<List<Track>> =
        playlistDao.observePlaylistTracks(playlistId)
            .map { list -> list.map { it.toTrack() } }.safeList("playlist tracks")

    /** All playlists once (Android Auto browse, backup). */
    suspend fun playlistsOnce(): List<Playlist> {
        val counts = playlistDao.allPlaylistTracksOnce().groupingBy { it.playlistId }
            .eachCount()
        return playlistDao.allPlaylistsOnce().map { entity ->
            entity.toPlaylist(counts[entity.id] ?: 0)
        }
    }

    suspend fun playlistTracksOnce(playlistId: Long): List<Track> {
        val ids = playlistDao.playlistTrackIds(playlistId)
        if (ids.isEmpty()) return emptyList()
        val byId = ids.distinct().chunked(CHUNK)
            .flatMap { trackDao.byIds(it) }.associateBy { it.id }
        return ids.mapNotNull { byId[it]?.toTrack() }
    }

    /**
     * Playlists + their tracks + the whole library in three queries total.
     * Android Auto's snapshot used to run playlistTracksOnce per playlist
     * (2 queries each) on every browse/item call.
     */
    suspend fun libraryWithPlaylistsOnce(): Triple<List<Track>, List<Playlist>, Map<Long, List<Track>>> =
        // One read transaction so counts/tracks cannot straddle a write.
        db.withTransaction { libraryWithPlaylistsOnceLocked() }

    private suspend fun libraryWithPlaylistsOnceLocked(): Triple<List<Track>, List<Playlist>, Map<Long, List<Track>>> {
        val tracks = trackDao.allOnce().map { it.toTrack() }
        val byId = tracks.associateBy { it.id }
        val grouped = playlistDao.allPlaylistTracksOnce()
            .groupBy({ it.playlistId }, { it.trackId })
        val playlists = playlistDao.allPlaylistsOnce().map { entity ->
            entity.toPlaylist(grouped[entity.id]?.size ?: 0)
        }
        val playlistTracks = grouped.mapValues { (_, ids) ->
            ids.mapNotNull { byId[it] }
        }
        return Triple(tracks, playlists, playlistTracks)
    }

    suspend fun setPlaylistTracks(playlistId: Long, trackIds: List<Long>) {
        db.withTransaction {
            playlistDao.replaceTracks(playlistId, trackIds)
            playlistDao.touch(playlistId, System.currentTimeMillis())
        }
    }

    suspend fun addToPlaylist(playlistId: Long, trackIds: List<Long>) {
        // Smart playlists own their contents; manual additions would be
        // wiped by the next refresh, so they are refused here.
        // Read-modify-write in one transaction: two concurrent adds used
        // to read the same current list and the second erased the first.
        db.withTransaction {
            val entity = playlistDao.playlistById(playlistId)
            if (entity?.kind == PlaylistKind.SMART.name) return@withTransaction
            val current = playlistDao.playlistTrackIds(playlistId)
            playlistDao.replaceTracks(playlistId, current + trackIds)
            playlistDao.touch(playlistId, System.currentTimeMillis())
        }
    }

    /**
     * Re-evaluate every auto-updating smart playlist against the current
     * library. Called after scans, rating/favorite changes and counted
     * plays, so a smart playlist is never stale. Failures log, never crash.
     */
    suspend fun refreshSmartPlaylists() = smartRefreshMutex.withLock {
        runCatching {
            val smart = playlistDao.smartPlaylists().filter { it.autoUpdate }
            if (smart.isEmpty()) return@runCatching
            val library = trackDao.allOnce().map { it.toTrack() }
            val currentByPlaylist = playlistDao.smartPlaylistTracks()
                .groupBy({ it.playlistId }, { it.trackId })
            for (entity in smart) {
                val rules = SmartPlaylistEngine.decode(entity.rules)
                val ids = SmartPlaylistEngine.evaluate(library, rules).map { it.id }
                if (ids != currentByPlaylist[entity.id].orEmpty()) {
                    playlistDao.replaceTracks(entity.id, ids)
                }
            }
        }.onFailure {
            if (it is CancellationException) throw it
            Log.e(TAG, "Smart playlist refresh failed", it)
        }
    }

    /** Manual refresh of one smart playlist (also when auto-update is off). */
    suspend fun refreshSmartPlaylist(playlistId: Long) = smartRefreshMutex.withLock {
        runCatching {
            val entity = playlistDao.playlistById(playlistId) ?: return@runCatching
            if (entity.kind != PlaylistKind.SMART.name) return@runCatching
            val library = trackDao.allOnce().map { it.toTrack() }
            val rules = SmartPlaylistEngine.decode(entity.rules)
            playlistDao.replaceTracks(
                playlistId,
                SmartPlaylistEngine.evaluate(library, rules).map { it.id },
            )
        }.onFailure {
            if (it is CancellationException) throw it
            Log.e(TAG, "Smart playlist refresh failed", it)
        }
    }

    // Bookmarks -------------------------------------------------------------

    fun observeBookmarks(): Flow<List<Bookmark>> =
        bookmarkDao.observeAll().map { list -> list.map { it.toBookmark() } }
            .safeList("bookmarks")

    /**
     * Pull-to-refresh for the bookmark manager: drop bookmarks whose
     * track left the library (the live flow re-emits on its own; this is
     * the real cleanup a manual refresh can do).
     */
    suspend fun refreshBookmarks() = bookmarkDao.pruneOrphans()

    fun observeBookmarksForTrack(trackId: Long): Flow<List<Bookmark>> =
        bookmarkDao.observeForTrack(trackId).map { list -> list.map { it.toBookmark() } }
            .safeList("track bookmarks")

    suspend fun addBookmark(trackId: Long, positionMs: Long, label: String = ""): Long =
        bookmarkDao.insert(
            BookmarkEntity(
                trackId = trackId,
                positionMs = positionMs.coerceAtLeast(0L),
                label = label.trim().take(120),
                createdAtMs = System.currentTimeMillis(),
                isAuto = false,
            ),
        )

    /** The single automatic resume point of a track, refreshed in place. */
    suspend fun saveAutoBookmark(trackId: Long, positionMs: Long) {
        db.withTransaction {
            bookmarkDao.deleteAuto(trackId)
            bookmarkDao.insert(
                BookmarkEntity(
                    trackId = trackId,
                    positionMs = positionMs.coerceAtLeast(0L),
                    createdAtMs = System.currentTimeMillis(),
                    isAuto = true,
                ),
            )
        }
    }

    suspend fun clearAutoBookmark(trackId: Long) = bookmarkDao.deleteAuto(trackId)

    suspend fun autoBookmark(trackId: Long): Bookmark? =
        bookmarkDao.autoForTrack(trackId)?.toBookmark()

    suspend fun deleteBookmark(id: Long) = bookmarkDao.delete(id)

    /** W7 bookmark manager rename (audit §3-9). */
    suspend fun renameBookmark(id: Long, label: String) =
        bookmarkDao.rename(id, label.trim().take(120))

    /** W7 bookmark manager: move the resume point (edit position). */
    suspend fun setBookmarkPosition(id: Long, positionMs: Long) =
        bookmarkDao.setPosition(id, positionMs.coerceAtLeast(0L))

    // Persistent queue --------------------------------------------------------

    suspend fun saveQueue(
        tracks: List<Track>,
        originalTracks: List<Track>,
        currentIndex: Int,
        positionMs: Long,
        shuffle: Boolean,
        repeat: String,
        smartShuffle: Boolean = true,
        suspended: Boolean = false,
    ) {
        if (tracks.isEmpty()) {
            queueDao.clear()
            return
        }
        // Occurrence-aware: duplicate ids map to successive original
        // positions, not all to the first copy's position.
        val originalPositions = HashMap<Long, ArrayDeque<Int>>()
        originalTracks.forEachIndexed { index, track ->
            originalPositions.getOrPut(track.id) { ArrayDeque() }.addLast(index)
        }
        val items = tracks.mapIndexed { index, track ->
            QueueItemEntity(
                position = index,
                trackId = track.id,
                originalPosition = originalPositions[track.id]
                    ?.removeFirstOrNull() ?: index,
            )
        }
        queueDao.save(
            items,
            QueueMetaEntity(
                currentIndex = currentIndex,
                positionMs = positionMs,
                shuffle = shuffle,
                repeat = repeat,
                smartShuffle = smartShuffle,
                suspended = suspended,
            ),
        )
    }

    suspend fun loadQueue(): PersistedQueue? {
        val meta = queueDao.meta() ?: return null
        val items = queueDao.items()
        if (items.isEmpty()) return null
        val byId = items.map { it.trackId }.distinct().chunked(CHUNK)
            .flatMap { trackDao.byIds(it) }.associateBy { it.id }
        val kept = items.mapNotNull { item ->
            byId[item.trackId]?.toTrack()?.let { item.position to it }
        }
        if (kept.isEmpty()) return null
        val tracks = kept.map { it.second }
        val original = items.sortedBy { it.originalPosition }
            .mapNotNull { byId[it.trackId]?.toTrack() }
        // Deleted tracks before the saved index shift it: count only the
        // surviving items that sat before it.
        val adjustedIndex = kept.count { it.first < meta.currentIndex }
            .coerceIn(0, tracks.lastIndex)
        return PersistedQueue(
            tracks = tracks,
            originalTracks = original,
            currentIndex = adjustedIndex,
            positionMs = meta.positionMs,
            shuffle = meta.shuffle,
            repeat = meta.repeat,
            smartShuffle = meta.smartShuffle,
            suspended = meta.suspended,
        )
    }

    suspend fun clearQueue() = queueDao.clear()

    /**
     * Meta-only queue persist (index/position/shuffle/repeat): one row
     * update instead of rewriting every queue item. False when no queue is
     * persisted yet — the caller must fall back to a full [saveQueue].
     */
    suspend fun updateQueueMeta(
        currentIndex: Int,
        positionMs: Long,
        shuffle: Boolean,
        repeat: String,
        smartShuffle: Boolean = true,
    ): Boolean = queueDao.updateMeta(
        currentIndex, positionMs, shuffle, repeat, smartShuffle,
    ) > 0

    /** Batch lookup by id (chunked under SQLite's variable limit). */
    suspend fun tracksByIds(ids: Collection<Long>): Map<Long, Track> =
        ids.distinct().chunked(CHUNK)
            .flatMap { trackDao.byIds(it) }
            .associate { it.id to it.toTrack() }

    suspend fun allTracksOnce(): List<Track> =
        trackDao.allOnce().map { it.toTrack() }

    // Phase 5 backup ---------------------------------------------------------

    /**
     * Snapshot everything a backup carries from the database side: playlists
     * (with smart rules), per-track favorite/rating/statistics, bookmarks
     * and the persistent queue. Settings and the non-database sections
     * (network sources, radio, themes, widgets) are added by the caller.
     */
    suspend fun exportBackupData(): BackupDbData =
        // One read transaction: loose queries could snapshot a playlist
        // whose tracks were deleted between query 1 and 2.
        db.withTransaction { exportBackupDataLocked() }

    private suspend fun exportBackupDataLocked(): BackupDbData {
        val tracks = trackDao.allOnce().map { it.toTrack() }
        val byId = tracks.associateBy { it.id }
        val playlistTracks = playlistDao.allPlaylistTracksOnce()
            .groupBy({ it.playlistId }, { it.trackId })
        val playlists = playlistDao.allPlaylistsOnce().map { entity ->
            BackupPlaylist(
                name = entity.name,
                createdAtMs = entity.createdAtMs,
                kind = runCatching {
                    io.github.asterlywin.navora.core.model.PlaylistKind.valueOf(entity.kind)
                }.getOrDefault(io.github.asterlywin.navora.core.model.PlaylistKind.MANUAL),
                autoUpdate = entity.autoUpdate,
                modifiedAtMs = entity.modifiedAtMs,
                rules = entity.rules,
                tracks = playlistTracks[entity.id].orEmpty()
                    .mapNotNull { byId[it] }
                    .map { BackupTrackRef.of(it) },
                groupName = entity.groupName,
                // Resume rides as a track ref; a resume track that left
                // the library exports as no resume point, not a dangling one.
                resumeTrack = entity.resumeTrackId
                    ?.let { byId[it] }
                    ?.let { BackupTrackRef.of(it) },
                resumePositionMs = if (entity.resumeTrackId != null &&
                    byId[entity.resumeTrackId] != null
                ) {
                    entity.resumePositionMs.coerceAtLeast(0L)
                } else {
                    0L
                },
                resumeIndex = if (entity.resumeTrackId != null &&
                    byId[entity.resumeTrackId] != null
                ) {
                    entity.resumeIndex
                } else {
                    -1
                },
            )
        }
        val trackData = tracks
            .filter {
                it.isFavorite || it.rating > 0 || it.playCount > 0 || it.totalListenedMs > 0
            }
            .map { track ->
                BackupTrackData(
                    ref = BackupTrackRef.of(track),
                    isFavorite = track.isFavorite,
                    rating = track.rating,
                    playCount = track.playCount,
                    lastPlayedAtMs = track.lastPlayedAtMs,
                    totalListenedMs = track.totalListenedMs,
                )
            }
        val bookmarks = bookmarkDao.allOnce().mapNotNull { entity ->
            val track = byId[entity.trackId] ?: return@mapNotNull null
            BackupBookmark(
                ref = BackupTrackRef.of(track),
                positionMs = entity.positionMs,
                label = entity.label,
                createdAtMs = entity.createdAtMs,
                isAuto = entity.isAuto,
            )
        }
        // Queue: refs in play order, originalPositions keep the
        // pre-shuffle order. Items whose track row is gone are dropped
        // and the current index shifts onto the survivors, exactly like
        // loadQueue. No persisted queue exports as an empty carried
        // queue (a restore then clears the target queue).
        val meta = queueDao.meta()
        val items = if (meta == null) emptyList() else queueDao.items()
        val kept = items.mapNotNull { item ->
            byId[item.trackId]?.let { item to it }
        }
        val queue = BackupQueue(
            tracks = kept.map { BackupTrackRef.of(it.second) },
            originalPositions = kept.map { it.first.originalPosition },
            currentIndex = if (meta == null || kept.isEmpty()) {
                0
            } else {
                kept.count { it.first.position < meta.currentIndex }
                    .coerceIn(0, kept.lastIndex)
            },
            positionMs = meta?.positionMs?.coerceAtLeast(0L) ?: 0L,
            shuffle = meta?.shuffle ?: false,
            repeat = meta?.repeat ?: "OFF",
            smartShuffle = meta?.smartShuffle ?: true,
            suspended = meta?.suspended ?: false,
        )
        return BackupDbData(playlists, trackData, bookmarks, queue)
    }

    /**
     * Apply a validated backup in one transaction: playlists and bookmarks
     * are replaced, user data is written onto matched tracks. The caller
     * must have validated the file and confirmed with the user first —
     * this replaces current playlists/bookmarks by design. Tracks that no
     * longer exist are skipped and counted, never invented.
     */
    suspend fun restoreBackupData(backup: NavoraBackup): RestoreReport {
        // Matcher snapshot is taken inside the write transaction below, so
        // a track deleted concurrently cannot be matched into an orphan
        // playlist/bookmark row.
        lateinit var matcher: TrackMatcher
        var playlistTracksRestored = 0
        var playlistTracksSkipped = 0
        var trackDataApplied = 0
        var trackDataSkipped = 0
        var bookmarksRestored = 0
        var bookmarksSkipped = 0
        var queueTracksRestored = 0
        var queueTracksSkipped = 0
        db.withTransaction {
            matcher = TrackMatcher(trackDao.allOnce().map { it.toTrack() })
            playlistDao.clearAllTracks()
            playlistDao.deleteAllPlaylists()
            for (playlist in backup.playlists) {
                val newId = playlistDao.insertPlaylist(
                    PlaylistEntity(
                        name = playlist.name.trim().ifBlank { "Playlist" }.take(200),
                        createdAtMs = playlist.createdAtMs,
                        kind = playlist.kind.name,
                        autoUpdate = playlist.autoUpdate,
                        modifiedAtMs = playlist.modifiedAtMs.coerceAtLeast(0L),
                        rules = if (playlist.kind ==
                            io.github.asterlywin.navora.core.model.PlaylistKind.SMART
                        ) {
                            playlist.rules
                        } else {
                            null
                        },
                        groupName = playlist.groupName?.trim()?.take(120)
                            ?.takeIf { it.isNotEmpty() },
                    ),
                )
                // Keep each restored track's original index so the resume
                // index can shift onto the survivors like the queue's does.
                val matched = playlist.tracks.mapIndexedNotNull { index, ref ->
                    val track = matcher.match(ref)
                    if (track == null) {
                        playlistTracksSkipped++
                        null
                    } else {
                        playlistTracksRestored++
                        index to track.id
                    }
                }
                playlistDao.replaceTracks(newId, matched.map { it.second })
                // Resume: only when its track matched on this install.
                // The index is recomputed from the matched occurrence at
                // (or nearest before) the saved index; position survives.
                val resumeTrack = playlist.resumeTrack?.let { matcher.match(it) }
                if (resumeTrack != null && playlist.resumeIndex >= 0) {
                    val occurrence = matched.indexOfLast { (originalIndex, trackId) ->
                        trackId == resumeTrack.id &&
                            originalIndex <= playlist.resumeIndex
                    }.takeIf { it >= 0 }
                        ?: matched.indexOfFirst { it.second == resumeTrack.id }
                    if (occurrence >= 0) {
                        playlistDao.saveResume(
                            newId,
                            resumeTrack.id,
                            playlist.resumePositionMs.coerceAtLeast(0L),
                            occurrence,
                        )
                    }
                }
            }
            for (data in backup.trackData) {
                val track = matcher.match(data.ref)
                if (track == null) {
                    trackDataSkipped++
                } else {
                    trackDao.restoreUserData(
                        id = track.id,
                        favorite = data.isFavorite,
                        rating = data.rating.coerceIn(0, 5),
                        playCount = data.playCount.coerceAtLeast(0),
                        lastPlayedAtMs = data.lastPlayedAtMs.coerceAtLeast(0L),
                        totalListenedMs = data.totalListenedMs.coerceAtLeast(0L),
                    )
                    trackDataApplied++
                }
            }
            bookmarkDao.deleteAll()
            val restoredBookmarks = ArrayList<BookmarkEntity>(backup.bookmarks.size)
            for (bookmark in backup.bookmarks) {
                val track = matcher.match(bookmark.ref)
                if (track == null) {
                    bookmarksSkipped++
                } else {
                    restoredBookmarks += BookmarkEntity(
                        trackId = track.id,
                        positionMs = bookmark.positionMs.coerceAtLeast(0L),
                        label = bookmark.label.take(120),
                        createdAtMs = bookmark.createdAtMs,
                        isAuto = bookmark.isAuto,
                    )
                    bookmarksRestored++
                }
            }
            restoredBookmarks.chunked(CHUNK).forEach { bookmarkDao.insertAll(it) }
            // Queue: only when the file carries one (v2). A v1 backup
            // leaves the current queue alone instead of wiping it.
            backup.queue?.let { queue ->
                val matched = queue.tracks.mapIndexedNotNull { index, ref ->
                    val track = matcher.match(ref)
                    if (track == null) {
                        queueTracksSkipped++
                        null
                    } else {
                        queueTracksRestored++
                        Triple(index, track, queue.originalPositions[index])
                    }
                }
                if (matched.isEmpty()) {
                    queueDao.clear()
                } else {
                    // Original order = survivors sorted by their saved
                    // pre-shuffle position; renumbered 0..n by saveQueue's
                    // occurrence mapping.
                    val original = matched.sortedBy { it.third }
                        .map { it.second }
                    val currentIndex = matched
                        .count { it.first < queue.currentIndex }
                        .coerceIn(0, matched.lastIndex)
                    val items = run {
                        val positions = HashMap<Long, ArrayDeque<Int>>()
                        original.forEachIndexed { index, track ->
                            positions.getOrPut(track.id) { ArrayDeque() }
                                .addLast(index)
                        }
                        matched.mapIndexed { index, (_, track, _) ->
                            QueueItemEntity(
                                position = index,
                                trackId = track.id,
                                originalPosition = positions[track.id]
                                    ?.removeFirstOrNull() ?: index,
                            )
                        }
                    }
                    queueDao.save(
                        items,
                        QueueMetaEntity(
                            currentIndex = currentIndex,
                            positionMs = queue.positionMs.coerceAtLeast(0L),
                            shuffle = queue.shuffle,
                            repeat = queue.repeat,
                            smartShuffle = queue.smartShuffle,
                            suspended = queue.suspended,
                        ),
                    )
                }
            }
        }
        refreshSmartPlaylists()
        return RestoreReport(
            playlistsRestored = backup.playlists.size,
            playlistTracksRestored = playlistTracksRestored,
            playlistTracksSkipped = playlistTracksSkipped,
            trackDataApplied = trackDataApplied,
            trackDataSkipped = trackDataSkipped,
            bookmarksRestored = bookmarksRestored,
            bookmarksSkipped = bookmarksSkipped,
            queueTracksRestored = queueTracksRestored,
            queueTracksSkipped = queueTracksSkipped,
        )
    }

    /**
     * Matches backup track references to library tracks: exact URI + CUE
     * start first, then title/artist/album with a duration tolerance, so a
     * backup from another device (different MediaStore ids) still lands.
     */
    private class TrackMatcher(tracks: List<Track>) {
        private val byUri = tracks.groupBy { it.uri to it.cueStartMs }
        private val byMeta = tracks.groupBy {
            Triple(normalize(it.title), normalize(it.artistDisplay), normalize(it.album))
        }

        fun match(ref: BackupTrackRef): Track? {
            byUri[ref.uri to ref.cueStartMs]?.firstOrNull()?.let { return it }
            val candidates = byMeta[
                Triple(normalize(ref.title), normalize(ref.artist), normalize(ref.album))
            ].orEmpty()
            if (candidates.isEmpty()) return null
            if (candidates.size == 1) return candidates.first()
            // Several pressings of the same song: nearest duration wins,
            // and only within a sane tolerance.
            val best = candidates.minByOrNull {
                kotlin.math.abs(it.durationMs - ref.durationMs)
            } ?: return null
            return best.takeIf {
                ref.durationMs == 0L ||
                    kotlin.math.abs(it.durationMs - ref.durationMs) <= 5_000L
            }
        }

        private fun normalize(value: String): String = value.trim().lowercase()
            .replace('ي', 'ی').replace('ك', 'ک')
            .replace(WHITESPACE, " ")
    }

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

        private val WHITESPACE = Regex("\\s+")

        /** Turns free text into a prefix FTS query: `love song` -> `love* song*`. */
        fun toFtsQuery(raw: String): String =
            raw.trim().take(512)
                .split(WHITESPACE)
                .take(16)
                // Keep only letters/digits: a token of pure punctuation inside
                // quotes ("!!!") is a malformed FTS MATCH and SQLite throws,
                // which used to crash the app from the search box.
                .map { token -> token.filter { it.isLetterOrDigit() }.take(64) }
                .filter { it.isNotEmpty() }
                .joinToString(" ") { "\"$it\"*" }
    }
}

/**
 * Merge a fresh scan with stored rows. User data (favorite/rating/stats)
 * follows the track id as before — and, since find-missing-files relink,
 * also the URI: a relinked row keeps its old id but points at the file's
 * new location, so the next scan sees that URI under a NEW id. Without
 * adoption the scan would insert a duplicate row and prune the relinked
 * one (rating and playlist membership with it). Adoption only fires when
 * exactly one adoptable stored row carries the URI and that row's id is
 * not itself in the scan; ambiguity keeps the old behavior.
 */
private fun mergeScan(
    scanned: List<Track>,
    existing: Map<Long, TrackEntity>,
    withReplayGain: Boolean,
    adoptable: (TrackEntity) -> Boolean,
): List<Track> {
    val scannedIds = scanned.mapTo(HashSet()) { it.id }
    val adoptByUri = existing.values
        .filter { adoptable(it) && it.id !in scannedIds }
        .groupBy { it.uri }
        .filterValues { it.size == 1 }
        .mapValues { it.value.single() }
        .toMutableMap()
    return scanned.map { track ->
        val byId = existing[track.id]
        val old = byId ?: adoptByUri.remove(track.uri)
        if (old == null) {
            track
        } else {
            track.copy(
                id = old.id,
                isFavorite = old.isFavorite,
                rating = old.rating,
                playCount = old.playCount,
                lastPlayedAtMs = old.lastPlayedAtMs,
                totalListenedMs = old.totalListenedMs,
                replayGainTrackDb = if (withReplayGain) {
                    track.replayGainTrackDb ?: old.replayGainTrackDb
                } else {
                    track.replayGainTrackDb
                },
                replayGainAlbumDb = if (withReplayGain) {
                    track.replayGainAlbumDb ?: old.replayGainAlbumDb
                } else {
                    track.replayGainAlbumDb
                },
                replayGainTrackPeak = if (withReplayGain) {
                    track.replayGainTrackPeak ?: old.replayGainTrackPeak
                } else {
                    track.replayGainTrackPeak
                },
                replayGainAlbumPeak = if (withReplayGain) {
                    track.replayGainAlbumPeak ?: old.replayGainAlbumPeak
                } else {
                    track.replayGainAlbumPeak
                },
            )
        }
    }
}

/** 30 days: beyond any real track, below every overflow in position math. */
private const val MAX_DURATION_MS: Long = 30L * 24 * 60 * 60 * 1000

/** Drops non-finite ReplayGain values a hostile tag/scan could carry (NaN breaks DSP/UI). */
private fun Track.sanitized(): Track = copy(
    // Bounded text: one hostile tag must not store megabytes per row (the
    // FTS index and every library emission would carry it forever).
    title = title.take(2_048),
    artist = artist.take(2_048),
    album = album.take(2_048),
    albumArtist = albumArtist.take(2_048),
    genre = genre?.take(512),
    uri = uri.take(8_192),
    artworkUri = artworkUri?.take(8_192),
    folderPath = folderPath.take(2_048),
    mimeType = mimeType?.take(128),
    sourceRoot = sourceRoot.take(8_192),
    lyricsUri = lyricsUri?.take(8_192),
    durationMs = durationMs.coerceIn(0L, MAX_DURATION_MS),
    year = year.coerceIn(0, 9999),
    trackNumber = trackNumber.coerceIn(0, 9999),
    discNumber = discNumber.coerceIn(0, 9999),
    dateAddedSec = dateAddedSec.coerceAtLeast(0L),
    sizeBytes = sizeBytes.coerceAtLeast(0L),
    cueStartMs = cueStartMs.coerceIn(0L, MAX_DURATION_MS),
    cueEndMs = if (cueEndMs > cueStartMs) cueEndMs.coerceIn(0L, MAX_DURATION_MS) else 0L,
    rating = rating.coerceIn(0, 5),
    playCount = playCount.coerceAtLeast(0),
    lastPlayedAtMs = lastPlayedAtMs.coerceAtLeast(0L),
    totalListenedMs = totalListenedMs.coerceAtLeast(0L),
    replayGainTrackDb = replayGainTrackDb?.takeIf { it.isFinite() },
    replayGainAlbumDb = replayGainAlbumDb?.takeIf { it.isFinite() },
    replayGainTrackPeak = replayGainTrackPeak?.takeIf { it.isFinite() && it > 0f },
    replayGainAlbumPeak = replayGainAlbumPeak?.takeIf { it.isFinite() && it > 0f },
)

private fun PlaylistWithCount.toPlaylist(): Playlist {
    val playlistKind = runCatching { PlaylistKind.valueOf(kind) }
        .getOrDefault(PlaylistKind.MANUAL)
    return Playlist(
        id = id,
        name = name,
        createdAtMs = createdAtMs,
        modifiedAtMs = modifiedAtMs,
        trackCount = trackCount,
        kind = playlistKind,
        autoUpdate = autoUpdate,
        rules = if (playlistKind == PlaylistKind.SMART) {
            SmartPlaylistEngine.decode(rules)
        } else {
            null
        },
        groupName = groupName,
        resumeTrackId = resumeTrackId,
        resumePositionMs = resumePositionMs.coerceAtLeast(0L),
        resumeIndex = resumeIndex,
    )
}

private fun PlaylistEntity.toPlaylist(trackCount: Int): Playlist {
    val playlistKind = runCatching { PlaylistKind.valueOf(kind) }
        .getOrDefault(PlaylistKind.MANUAL)
    return Playlist(
        id = id,
        name = name,
        createdAtMs = createdAtMs,
        modifiedAtMs = modifiedAtMs,
        trackCount = trackCount,
        kind = playlistKind,
        autoUpdate = autoUpdate,
        rules = if (playlistKind == PlaylistKind.SMART) {
            SmartPlaylistEngine.decode(rules)
        } else {
            null
        },
        groupName = groupName,
        resumeTrackId = resumeTrackId,
        resumePositionMs = resumePositionMs.coerceAtLeast(0L),
        resumeIndex = resumeIndex,
    )
}
