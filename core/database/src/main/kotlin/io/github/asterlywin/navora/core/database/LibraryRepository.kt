package io.github.asterlywin.navora.core.database

import io.github.asterlywin.navora.core.domain.SmartPlaylistEngine
import io.github.asterlywin.navora.core.model.BackupBookmark
import io.github.asterlywin.navora.core.model.BackupRestoreOptions
import io.github.asterlywin.navora.core.model.BackupSection
import io.github.asterlywin.navora.core.model.BackupQueue
import io.github.asterlywin.navora.core.model.BackupPlaylist
import io.github.asterlywin.navora.core.model.BackupTrackData
import io.github.asterlywin.navora.core.model.BackupTrackRef
import io.github.asterlywin.navora.core.model.Bookmark
import io.github.asterlywin.navora.core.model.FolderExclusions
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.model.RestoreReport
import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.PlaylistKind
import io.github.asterlywin.navora.core.model.SmartPlaylistRules
import io.github.asterlywin.navora.core.model.Track
import android.util.Log
import androidx.room.withTransaction
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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
    /** Membership timestamps parallel to [trackIds] (v6); empty = unknown. */
    val addedAtsMs: List<Long> = emptyList(),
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
class LibraryRepository(
    private val db: NavoraDatabase,
    /**
     * Where library mapping / smart-playlist evaluation runs. Collectors
     * are usually on Main (Compose), and mapping a whole library there
     * janked; injectable so tests can pin it instead of racing a real
     * background pool.
     */
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {

    /**
     * Live excluded-folder keys (settings), wired by the host. Applied
     * where the library is presented as a whole without the library UI's
     * own filter: the Android Auto snapshot and smart-playlist
     * evaluation. Manual playlist contents are NOT filtered here — the
     * user put those tracks there explicitly, and hiding them from the
     * playlist queries would let a reorder write the hidden rows away.
     * Defaults to nothing excluded (tests, cold service before the host
     * wires settings).
     */
    @Volatile
    var excludedFoldersProvider: () -> Set<String> = { emptySet() }

    private fun visibleTracks(tracks: List<Track>): List<Track> =
        FolderExclusions.filterVisible(tracks, excludedFoldersProvider())

    /**
     * Serializes smart-playlist refreshes: a favorite toggle and a counted
     * play racing used to evaluate against different library snapshots and
     * the slower (staler) replaceTracks could land last.
     */
    private val smartRefreshMutex = Mutex()

    /**
     * Coalescing for [refreshSmartPlaylists]: every request bumps
     * [smartRefreshRequested]; a refresh covers the generation it read
     * when it started (its library snapshot is taken after that read,
     * so it includes every change that bumped the counter first).
     * Callers queued on the mutex whose generation is already covered
     * skip their own pass instead of re-evaluating the whole library
     * once per favorite toggle / counted play in a burst. A caller
     * still only returns once a covering refresh has finished, so the
     * old "smart playlists are current when this returns" contract
     * holds. [smartRefreshCovered] is only touched under the mutex.
     */
    private val smartRefreshRequested = AtomicLong(0L)
    private var smartRefreshCovered = 0L

    private val trackDao get() = db.trackDao()
    private val playlistDao get() = db.playlistDao()
    private val queueDao get() = db.queueDao()
    private val bookmarkDao get() = db.bookmarkDao()
    private val lyricsTranslationDao get() = db.lyricsTranslationDao()
    private val userLyricsDao get() = db.userLyricsDao()

    fun observeTracks(): Flow<List<Track>> =
        trackDao.observeAll().map { list -> list.map { it.toTrack() } }
            .flowOn(computeDispatcher).safeList("tracks")

    fun observeFavorites(): Flow<List<Track>> =
        trackDao.observeFavorites().map { list -> list.map { it.toTrack() } }
            .flowOn(computeDispatcher).safeList("favorites")

    /** Drawer badge: COUNT query, no whole-list read/map per change. */
    fun observeFavoriteCount(): Flow<Int> = trackDao.observeFavoriteCount()

    /**
     * Excludable folder keys for settings: MediaStore paths as-is, SAF
     * folders as `saf:<root>#<relative>` (see [FolderExclusions]).
     */
    fun observeFolders(): Flow<List<String>> =
        trackDao.observeFolders().map { rows ->
            rows.mapNotNull { row ->
                when (row.source) {
                    TrackSource.MEDIASTORE.name -> row.folderPath
                    TrackSource.SAF.name ->
                        if (row.sourceRoot.isBlank()) null
                        else FolderExclusions.safKey(row.sourceRoot, row.folderPath)
                    else -> null
                }
            }.distinct()
        }.flowOn(computeDispatcher).safeList("folders")

    fun search(query: String): Flow<List<Track>> {
        val ftsQuery = toFtsQuery(query)
        return if (ftsQuery.isEmpty()) observeTracks()
        else trackDao.search(ftsQuery).map { list -> list.map { it.toTrack() } }
            .flowOn(computeDispatcher).safeList("search")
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

    /**
     * Insert/refresh one SAF/network track. A plain REPLACE upsert used
     * to wipe everything the user had attached to an already-known
     * track (favorite, rating, statistics, analyzed ReplayGain, custom
     * artwork) whenever the same file was opened again, because the
     * incoming [Track] is built fresh from the source with defaults.
     * Merge with the stored row in one transaction instead: metadata
     * updates, user data survives (same rules as a rescan merge).
     */
    suspend fun upsertExternal(track: Track) {
        db.withTransaction {
            val old = trackDao.byId(track.id)
            val merged = if (old == null) {
                TrackEntity.from(track.sanitized())
            } else {
                TrackEntity.from(mergeExternal(track, old).sanitized())
            }
            // Diff-only, like applyScan: re-opening an unchanged track
            // must not churn the FTS index or re-emit the library.
            if (merged != old) trackDao.upsert(merged)
        }
    }

    /**
     * Replace one SAF root's tracks with a fresh scan of that root. Favorites,
     * rating and statistics survive by track id; other roots and MediaStore
     * tracks are untouched. Callers only call this on scan success, but a
     * successful scan can still be empty (hidden/skip-short filters, a
     * provider listing nothing) — like [applyScan], an empty result never
     * deletes the root's stored tracks; removing a root is [removeSafRoot].
     */
    suspend fun applySafScan(rootUri: String, scanned: List<Track>) {
        val unique = scanned.distinctBy { it.id }
        db.withTransaction {
            // Snapshot inside the transaction (see applyScan).
            val existing = trackDao.allOnce().associateBy { it.id }
            val merged = mergeScan(unique, existing, withReplayGain = false) {
                it.source == "SAF" && it.sourceRoot == rootUri
            }
            merged.map { TrackEntity.from(it.sanitized()) }
                .filter { existing[it.id] != it }
                .chunked(CHUNK).forEach { trackDao.upsertAll(it) }
            if (merged.isNotEmpty()) {
                val keep = merged.mapTo(HashSet()) { it.id }
                val missing = existing.values
                    .filter { it.source == "SAF" && it.sourceRoot == rootUri && it.id !in keep }
                    .map { it.id }
                missing.chunked(CHUNK).forEach { trackDao.deleteByIds(it) }
            }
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

    /**
     * Persist an on-the-fly ReplayGain analysis (audit 12) so the gain
     * applies from the next queue load and survives rescans. Tag values
     * are never overwritten (the DAO guards on NULL).
     */
    suspend fun setAnalyzedReplayGain(id: Long, gainDb: Float, peak: Float) {
        if (!gainDb.isFinite() || !peak.isFinite()) return
        trackDao.setAnalyzedReplayGain(
            id,
            gainDb.coerceIn(-24f, 15f),
            peak.coerceIn(0f, 4f),
        )
    }

    /**
     * Custom album/artist thumbnail (audit 18): point every matching
     * track's artwork at [uri] (null resets; a rescan then restores the
     * MediaStore cover). Returns how many rows changed.
     */
    suspend fun setGroupArtwork(
        album: String,
        albumArtist: String,
        artist: String,
        uri: String?,
        forArtist: Boolean,
    ): Int = if (forArtist) {
        if (artist.isBlank()) 0 else trackDao.setArtworkForArtist(artist, uri)
    } else {
        if (album.isBlank()) {
            0
        } else {
            trackDao.setArtworkForAlbum(album, albumArtist, uri)
        }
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
        }.flowOn(computeDispatcher).safeList("playlists")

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
     * Save where playback from this playlist currently is (the reference player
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

    /** Per-playlist shuffle: playing this playlist shuffles it (v7). */
    suspend fun setPlaylistShuffle(id: Long, shuffle: Boolean) {
        playlistDao.setShuffle(id, shuffle, System.currentTimeMillis())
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
            val rows = playlistDao.playlistTrackRows(id)
            DeletedPlaylistSnapshot(
                entity,
                rows.map { it.trackId },
                rows.map { it.addedAtMs },
            )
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
            if (snapshot.addedAtsMs.size == snapshot.trackIds.size) {
                // Undo restores membership timestamps bit for bit too.
                playlistDao.insertTracks(
                    snapshot.trackIds.mapIndexed { index, trackId ->
                        PlaylistTrackEntity(
                            playlistId = id,
                            position = index,
                            trackId = trackId,
                            addedAtMs = snapshot.addedAtsMs[index]
                                .coerceAtLeast(0L),
                        )
                    },
                )
            } else {
                playlistDao.replaceTracks(id, snapshot.trackIds)
            }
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
            .map { list ->
                list.map { row ->
                    row.track.toTrack()
                        .copy(playlistAddedAtMs = row.addedAtMs.coerceAtLeast(0L))
                }
            }.flowOn(computeDispatcher).safeList("playlist tracks")

    /** All playlists once (Android Auto browse, backup). */
    suspend fun playlistsOnce(): List<Playlist> {
        val counts = playlistDao.allPlaylistTracksOnce().groupingBy { it.playlistId }
            .eachCount()
        return playlistDao.allPlaylistsOnce().map { entity ->
            entity.toPlaylist(counts[entity.id] ?: 0)
        }
    }

    suspend fun playlistTracksOnce(playlistId: Long): List<Track> {
        val rows = playlistDao.playlistTrackRows(playlistId)
        if (rows.isEmpty()) return emptyList()
        val byId = rows.map { it.trackId }.distinct().chunked(CHUNK)
            .flatMap { trackDao.byIds(it) }.associateBy { it.id }
        return rows.mapNotNull { row ->
            byId[row.trackId]?.toTrack()
                ?.copy(playlistAddedAtMs = row.addedAtMs.coerceAtLeast(0L))
        }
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
        // Android Auto snapshot: excluded folders stay out of browse,
        // search-by-snapshot and Auto playlist contents alike.
        val tracks = visibleTracks(trackDao.allOnce().map { it.toTrack() })
        val byId = tracks.associateBy { it.id }
        val grouped = playlistDao.allPlaylistTracksOnce()
            .groupBy { it.playlistId }
        val playlists = playlistDao.allPlaylistsOnce().map { entity ->
            entity.toPlaylist(
                grouped[entity.id]?.count { it.trackId in byId } ?: 0,
            )
        }
        val playlistTracks = grouped.mapValues { (_, rows) ->
            rows.mapNotNull { row ->
                byId[row.trackId]
                    ?.copy(playlistAddedAtMs = row.addedAtMs.coerceAtLeast(0L))
            }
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
    suspend fun refreshSmartPlaylists() {
        val generation = smartRefreshRequested.incrementAndGet()
        smartRefreshMutex.withLock {
            // Evaluation maps/filters the whole library; callers are
            // often on Main (favorite toggle, counted play), so the
            // work itself runs on the compute dispatcher. The mutex
            // stays held across the hop, keeping refreshes serial.
            withContext(computeDispatcher) {
                while (smartRefreshCovered < generation) {
                    val covering = smartRefreshRequested.get()
                    refreshSmartPlaylistsLocked()
                    // Even on failure (logged inside) this generation
                    // is done: retrying in a loop here would spin on a
                    // persistently failing database. The next change
                    // bumps the counter and refreshes again.
                    smartRefreshCovered = covering
                }
            }
        }
    }

    private suspend fun refreshSmartPlaylistsLocked() {
        runCatching {
            val smart = playlistDao.smartPlaylists().filter { it.autoUpdate }
            if (smart.isEmpty()) return@runCatching
            // Smart playlists respect excluded folders like the library does.
            val library = visibleTracks(trackDao.allOnce().map { it.toTrack() })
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
    suspend fun refreshSmartPlaylist(playlistId: Long) =
        smartRefreshMutex.withLock {
            withContext(computeDispatcher) {
                runCatching {
                    val entity = playlistDao.playlistById(playlistId)
                        ?: return@runCatching
                    if (entity.kind != PlaylistKind.SMART.name) {
                        return@runCatching
                    }
                    // Smart playlists respect excluded folders like the
                    // library does.
                    val library = visibleTracks(
                        trackDao.allOnce().map { it.toTrack() },
                    )
                    val rules = SmartPlaylistEngine.decode(entity.rules)
                    playlistDao.replaceTracks(
                        playlistId,
                        SmartPlaylistEngine.evaluate(library, rules)
                            .map { it.id },
                    )
                }.onFailure {
                    if (it is CancellationException) throw it
                    Log.e(TAG, "Smart playlist refresh failed", it)
                }
            }
        }

    // Bookmarks -------------------------------------------------------------

    /** Drawer badge: COUNT query (auto-bookmark writes every ~5s no
     *  longer re-read/re-map the whole bookmark list for a number). */
    fun observeBookmarkCount(): Flow<Int> = bookmarkDao.observeBookmarkCount()

    fun observeBookmarks(): Flow<List<Bookmark>> =
        bookmarkDao.observeAll().map { list -> list.map { it.toBookmark() } }
            .flowOn(computeDispatcher).safeList("bookmarks")

    /**
     * Pull-to-refresh for the bookmark manager: drop bookmarks whose
     * track left the library (the live flow re-emits on its own; this is
     * the real cleanup a manual refresh can do).
     */
    suspend fun refreshBookmarks() = bookmarkDao.pruneOrphans()

    fun observeBookmarksForTrack(trackId: Long): Flow<List<Bookmark>> =
        bookmarkDao.observeForTrack(trackId).map { list -> list.map { it.toBookmark() } }
            .flowOn(computeDispatcher).safeList("track bookmarks")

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

    // Lyrics translations ---------------------------------------------------

    fun observeLyricsTranslation(trackId: Long): Flow<LyricsTranslationEntity?> =
        lyricsTranslationDao.observe(trackId)

    suspend fun lyricsTranslation(trackId: Long): LyricsTranslationEntity? =
        lyricsTranslationDao.get(trackId)

    /** Blank text deletes — an empty paste never stores an empty row. */
    suspend fun saveLyricsTranslation(trackId: Long, text: String, shift: Int) {
        if (text.isBlank()) {
            lyricsTranslationDao.delete(trackId)
        } else {
            lyricsTranslationDao.upsert(
                LyricsTranslationEntity(
                    trackId = trackId,
                    text = text.take(MAX_TRANSLATION_CHARS),
                    shift = shift,
                    updatedAtMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    suspend fun deleteLyricsTranslation(trackId: Long) =
        lyricsTranslationDao.delete(trackId)

    // User-supplied lyrics (import / paste / sync editor) -----------

    fun observeUserLyrics(trackId: Long): Flow<UserLyricsEntity?> =
        userLyricsDao.observe(trackId)

    suspend fun userLyrics(trackId: Long): UserLyricsEntity? =
        userLyricsDao.get(trackId)

    /** Blank text deletes — never store an empty row. */
    suspend fun saveUserLyrics(trackId: Long, text: String) {
        if (text.isBlank()) {
            userLyricsDao.delete(trackId)
        } else {
            userLyricsDao.upsert(
                UserLyricsEntity(
                    trackId = trackId,
                    text = text.take(MAX_TRANSLATION_CHARS),
                    updatedAtMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    suspend fun deleteUserLyrics(trackId: Long) =
        userLyricsDao.delete(trackId)

    /**
     * Bookmark toggle-off: remove every USER bookmark of [trackId]
     * (auto resume point untouched) and return what was removed, so
     * the UI can offer undo. Empty = nothing was bookmarked.
     */
    suspend fun removeUserBookmarks(trackId: Long): List<Bookmark> =
        db.withTransaction {
            val removed = bookmarkDao.userForTrack(trackId)
            if (removed.isNotEmpty()) bookmarkDao.deleteUserForTrack(trackId)
            removed.map { it.toBookmark() }
        }

    /** Undo of [removeUserBookmarks]: restore exactly what was removed. */
    suspend fun restoreBookmarks(bookmarks: List<Bookmark>) {
        if (bookmarks.isEmpty()) return
        bookmarkDao.insertAll(
            bookmarks.map {
                BookmarkEntity(
                    trackId = it.trackId,
                    positionMs = it.positionMs.coerceAtLeast(0L),
                    label = it.label,
                    createdAtMs = it.createdAtMs,
                    isAuto = it.isAuto,
                )
            },
        )
    }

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
                shuffle = entity.shuffle,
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
     * Apply a validated backup in one transaction, honouring [options]:
     * only the chosen sections are touched, and in merge mode carried
     * playlists/bookmarks/queue fold into current data deduped by
     * identity instead of replacing it (audit 9). Track data in merge
     * mode keeps the better value of each side (favorite OR, rating /
     * play count / listened time max) so a merge never loses statistics.
     * The caller must have validated the file and confirmed with the user
     * first. Tracks that no longer exist are skipped and counted, never
     * invented.
     */
    suspend fun restoreBackupData(
        backup: NavoraBackup,
        options: BackupRestoreOptions = BackupRestoreOptions(),
    ): RestoreReport {
        // Matcher snapshot is taken inside the write transaction below, so
        // a track deleted concurrently cannot be matched into an orphan
        // playlist/bookmark row.
        lateinit var matcher: TrackMatcher
        var playlistsRestored = 0
        var playlistsMerged = 0
        var playlistTracksRestored = 0
        var playlistTracksSkipped = 0
        var trackDataApplied = 0
        var trackDataSkipped = 0
        var bookmarksRestored = 0
        var bookmarksSkipped = 0
        var bookmarksDuplicated = 0
        var queueTracksRestored = 0
        var queueTracksSkipped = 0
        db.withTransaction {
            val currentTracks = trackDao.allOnce().map { it.toTrack() }
            matcher = TrackMatcher(currentTracks)
            val trackById = currentTracks.associateBy { it.id }

            if (options.includes(BackupSection.PLAYLISTS)) {
                // Identity for merge dedupe: normalized name + group +
                // kind (+ rules for smart). Two playlists the user keeps
                // apart by group or rules never fold into each other.
                fun identity(
                    name: String,
                    groupName: String?,
                    kind: String,
                    rules: String?,
                ): String = listOf(
                    normalizeIdentity(name),
                    normalizeIdentity(groupName.orEmpty()),
                    kind,
                    if (kind == PlaylistKind.SMART.name) rules.orEmpty() else "",
                ).joinToString("\u0001")

                val existingByIdentity = HashMap<String, Long>()
                val existingTrackIds = HashMap<Long, MutableList<Long>>()
                if (options.merge) {
                    for (entity in playlistDao.allPlaylistsOnce()) {
                        existingByIdentity.putIfAbsent(
                            identity(
                                entity.name, entity.groupName,
                                entity.kind, entity.rules,
                            ),
                            entity.id,
                        )
                    }
                    for (row in playlistDao.allPlaylistTracksOnce()) {
                        existingTrackIds.getOrPut(row.playlistId) {
                            ArrayList()
                        }.add(row.trackId)
                    }
                } else {
                    playlistDao.clearAllTracks()
                    playlistDao.deleteAllPlaylists()
                }

                for (playlist in backup.playlists) {
                    val cleanName = playlist.name.trim()
                        .ifBlank { "Playlist" }.take(200)
                    val cleanGroup = playlist.groupName?.trim()?.take(120)
                        ?.takeIf { it.isNotEmpty() }
                    val rules = if (playlist.kind == PlaylistKind.SMART) {
                        playlist.rules
                    } else {
                        null
                    }
                    val key = identity(
                        cleanName, cleanGroup, playlist.kind.name, rules,
                    )
                    // In merge mode a same-identity playlist (existing, or
                    // an earlier duplicate inside this backup) absorbs
                    // the tracks; otherwise a fresh playlist is created.
                    val mergeTarget = if (options.merge) {
                        existingByIdentity[key]
                    } else {
                        null
                    }
                    val targetId = mergeTarget ?: playlistDao.insertPlaylist(
                        PlaylistEntity(
                            name = cleanName,
                            createdAtMs = playlist.createdAtMs,
                            kind = playlist.kind.name,
                            autoUpdate = playlist.autoUpdate,
                            modifiedAtMs = playlist.modifiedAtMs
                                .coerceAtLeast(0L),
                            rules = rules,
                            groupName = cleanGroup,
                            shuffle = playlist.shuffle,
                        ),
                    )
                    if (mergeTarget != null) {
                        playlistsMerged++
                    } else {
                        playlistsRestored++
                        if (options.merge) {
                            existingByIdentity[key] = targetId
                        }
                    }
                    // Keep each restored track's original index so the
                    // resume index can shift onto the survivors.
                    val matched = playlist.tracks.mapIndexedNotNull { index, ref ->
                        val track = matcher.match(ref)
                        if (track == null) {
                            playlistTracksSkipped++
                            null
                        } else {
                            index to track.id
                        }
                    }
                    val finalIds: List<Long>
                    if (mergeTarget != null) {
                        // Append only tracks not already members (by id,
                        // occurrence-blind: a merge must not duplicate a
                        // track the playlist already holds).
                        val current = existingTrackIds[targetId]
                            ?: ArrayList<Long>().also {
                                existingTrackIds[targetId] = it
                            }
                        val present = current.toHashSet()
                        var added = 0
                        for ((_, trackId) in matched) {
                            if (present.add(trackId)) {
                                current.add(trackId)
                                added++
                            }
                        }
                        playlistTracksRestored += added
                        finalIds = current.toList()
                    } else {
                        playlistTracksRestored += matched.size
                        finalIds = matched.map { it.second }
                        if (options.merge) {
                            existingTrackIds[targetId] =
                                finalIds.toMutableList()
                        }
                    }
                    playlistDao.replaceTracks(targetId, finalIds)
                    // Resume: only when its track matched on this install,
                    // and (merge) only when the target has none yet — a
                    // merge must not move a resume point the user set here.
                    val resumeTrack = playlist.resumeTrack
                        ?.let { matcher.match(it) }
                    val targetHasResume = mergeTarget != null &&
                        playlistDao.playlistById(targetId)
                            ?.resumeTrackId != null
                    if (resumeTrack != null && playlist.resumeIndex >= 0 &&
                        !targetHasResume
                    ) {
                        val occurrence = finalIds.indexOf(resumeTrack.id)
                        if (occurrence >= 0) {
                            playlistDao.saveResume(
                                targetId,
                                resumeTrack.id,
                                playlist.resumePositionMs.coerceAtLeast(0L),
                                occurrence,
                            )
                        }
                    }
                }
            }

            if (options.includes(BackupSection.TRACK_DATA)) {
                for (data in backup.trackData) {
                    val track = matcher.match(data.ref)
                    if (track == null) {
                        trackDataSkipped++
                    } else {
                        val current = trackById[track.id]
                        trackDao.restoreUserData(
                            id = track.id,
                            favorite = if (options.merge && current != null) {
                                current.isFavorite || data.isFavorite
                            } else {
                                data.isFavorite
                            },
                            rating = maxOf(
                                if (options.merge) current?.rating ?: 0 else 0,
                                data.rating.coerceIn(0, 5),
                            ),
                            playCount = maxOf(
                                if (options.merge) {
                                    current?.playCount ?: 0
                                } else {
                                    0
                                },
                                data.playCount.coerceAtLeast(0),
                            ),
                            lastPlayedAtMs = maxOf(
                                if (options.merge) {
                                    current?.lastPlayedAtMs ?: 0L
                                } else {
                                    0L
                                },
                                data.lastPlayedAtMs.coerceAtLeast(0L),
                            ),
                            totalListenedMs = maxOf(
                                if (options.merge) {
                                    current?.totalListenedMs ?: 0L
                                } else {
                                    0L
                                },
                                data.totalListenedMs.coerceAtLeast(0L),
                            ),
                        )
                        trackDataApplied++
                    }
                }
            }

            if (options.includes(BackupSection.BOOKMARKS)) {
                val existingKeys = HashSet<List<Any>>()
                if (options.merge) {
                    for (entity in bookmarkDao.allOnce()) {
                        existingKeys.add(
                            listOf(
                                entity.trackId, entity.positionMs,
                                entity.label, entity.isAuto,
                            ),
                        )
                    }
                } else {
                    bookmarkDao.deleteAll()
                }
                val restoredBookmarks =
                    ArrayList<BookmarkEntity>(backup.bookmarks.size)
                for (bookmark in backup.bookmarks) {
                    val track = matcher.match(bookmark.ref)
                    if (track == null) {
                        bookmarksSkipped++
                        continue
                    }
                    val entity = BookmarkEntity(
                        trackId = track.id,
                        positionMs = bookmark.positionMs.coerceAtLeast(0L),
                        label = bookmark.label.take(120),
                        createdAtMs = bookmark.createdAtMs,
                        isAuto = bookmark.isAuto,
                    )
                    val key = listOf<Any>(
                        entity.trackId, entity.positionMs,
                        entity.label, entity.isAuto,
                    )
                    if (options.merge && !existingKeys.add(key)) {
                        bookmarksDuplicated++
                        continue
                    }
                    restoredBookmarks += entity
                    bookmarksRestored++
                }
                restoredBookmarks.chunked(CHUNK).forEach {
                    bookmarkDao.insertAll(it)
                }
            }

            // Queue: only when the file carries one (v2) and the section
            // is chosen. Merge appends missing tracks to the current
            // queue (current index/meta stay); replace installs the
            // backup queue exactly as before.
            if (options.includes(BackupSection.QUEUE)) {
                backup.queue?.let { queue ->
                    val matched = queue.tracks.mapIndexedNotNull { index, ref ->
                        val track = matcher.match(ref)
                        if (track == null) {
                            queueTracksSkipped++
                            null
                        } else {
                            Triple(index, track, queue.originalPositions.getOrElse(index) { index })
                        }
                    }
                    val existingItems = if (options.merge) {
                        queueDao.items()
                    } else {
                        emptyList()
                    }
                    val existingMeta = if (options.merge) {
                        queueDao.meta()
                    } else {
                        null
                    }
                    if (options.merge && existingItems.isNotEmpty() &&
                        existingMeta != null
                    ) {
                        val present = existingItems.map { it.trackId }
                            .toHashSet()
                        val additions = matched.map { it.second }
                            .filter { present.add(it.id) }
                        queueTracksRestored += additions.size
                        if (additions.isNotEmpty()) {
                            val items = existingItems + additions
                                .mapIndexed { offset, track ->
                                    QueueItemEntity(
                                        position = existingItems.size + offset,
                                        trackId = track.id,
                                        originalPosition =
                                            existingItems.size + offset,
                                    )
                                }
                            queueDao.save(items, existingMeta)
                        }
                    } else if (matched.isEmpty()) {
                        if (!options.merge) queueDao.clear()
                    } else {
                        queueTracksRestored += matched.size
                        // Original order = survivors sorted by their saved
                        // pre-shuffle position; renumbered 0..n by
                        // saveQueue's occurrence mapping.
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
                                positionMs = queue.positionMs
                                    .coerceAtLeast(0L),
                                shuffle = queue.shuffle,
                                repeat = queue.repeat,
                                smartShuffle = queue.smartShuffle,
                                suspended = queue.suspended,
                            ),
                        )
                    }
                }
            }
        }
        refreshSmartPlaylists()
        return RestoreReport(
            playlistsRestored = playlistsRestored,
            playlistTracksRestored = playlistTracksRestored,
            playlistTracksSkipped = playlistTracksSkipped,
            trackDataApplied = trackDataApplied,
            trackDataSkipped = trackDataSkipped,
            bookmarksRestored = bookmarksRestored,
            bookmarksSkipped = bookmarksSkipped,
            queueTracksRestored = queueTracksRestored,
            queueTracksSkipped = queueTracksSkipped,
            playlistsMerged = playlistsMerged,
            bookmarksDuplicated = bookmarksDuplicated,
        )
    }

    private fun normalizeIdentity(value: String): String = value.trim()
        .lowercase().replace('ي', 'ی').replace('ك', 'ک')
        .replace(WHITESPACE, " ")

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
        private const val MAX_TRANSLATION_CHARS = 200_000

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
 * Merge one externally-opened track with its stored row: the incoming
 * metadata wins, user data (favorite/rating/statistics) always comes
 * from the stored row, ReplayGain tag values win over analyzed ones
 * but an absent tag never erases an analysis, and artwork follows the
 * rescan rule — a custom (non-MediaStore) cover survives, otherwise
 * the fresh cover wins and an absent one keeps the stored cover.
 * Blank/zero "unknown" metadata likewise never wipes known values.
 */
private fun mergeExternal(track: Track, old: TrackEntity): Track =
    track.copy(
        isFavorite = old.isFavorite,
        rating = old.rating,
        playCount = old.playCount,
        lastPlayedAtMs = old.lastPlayedAtMs,
        totalListenedMs = old.totalListenedMs,
        replayGainTrackDb = track.replayGainTrackDb ?: old.replayGainTrackDb,
        replayGainAlbumDb = track.replayGainAlbumDb ?: old.replayGainAlbumDb,
        replayGainTrackPeak = track.replayGainTrackPeak
            ?: old.replayGainTrackPeak,
        replayGainAlbumPeak = track.replayGainAlbumPeak
            ?: old.replayGainAlbumPeak,
        artworkUri = old.artworkUri?.takeIf { uri ->
            !uri.startsWith("content://media/")
        } ?: track.artworkUri ?: old.artworkUri,
        lyricsUri = track.lyricsUri ?: old.lyricsUri,
        fileName = track.fileName.ifBlank { old.fileName },
        dateModifiedMs = track.dateModifiedMs.takeIf { it > 0L }
            ?: old.dateModifiedMs,
        dateAddedSec = track.dateAddedSec.takeIf { it > 0L }
            ?: old.dateAddedSec,
    )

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
                // Tag values win when the scan read them; analyzed
                // values (audit 12) survive a scan that found no tag,
                // on SAF roots too (withReplayGain=false there only
                // means the scanner did not read tags at all).
                replayGainTrackDb = track.replayGainTrackDb
                    ?: old.replayGainTrackDb,
                replayGainAlbumDb = track.replayGainAlbumDb
                    ?: old.replayGainAlbumDb,
                replayGainTrackPeak = track.replayGainTrackPeak
                    ?: old.replayGainTrackPeak,
                replayGainAlbumPeak = track.replayGainAlbumPeak
                    ?: old.replayGainAlbumPeak,
                // A custom album/artist cover (SAF-picked content URI,
                // audit 18) or a tag-edit cache cover must not be wiped
                // back to the MediaStore thumbnail by a rescan.
                artworkUri = old.artworkUri?.takeIf { uri ->
                    !uri.startsWith("content://media/")
                } ?: track.artworkUri,
                // A scan that could not read DISPLAY_NAME/DATE_MODIFIED
                // (core-projection fallback) must not wipe known values.
                fileName = track.fileName.ifBlank { old.fileName },
                dateModifiedMs = track.dateModifiedMs.takeIf { it > 0L }
                    ?: old.dateModifiedMs,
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
    fileName = fileName.take(1_024),
    dateModifiedMs = dateModifiedMs.coerceAtLeast(0L),
    // Membership time lives on the join row, never on the track row.
    playlistAddedAtMs = 0L,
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
        shuffle = shuffle,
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
        shuffle = shuffle,
    )
}
