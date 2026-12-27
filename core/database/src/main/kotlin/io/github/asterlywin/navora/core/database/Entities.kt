package io.github.asterlywin.navora.core.database

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.asterlywin.navora.core.model.Bookmark
import io.github.asterlywin.navora.core.model.PlaylistKind
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource

@Entity(
    tableName = "tracks",
    // Only indices a real query uses: (source, folderPath) serves the
    // folder list, (source, sourceRoot) the SAF-root delete. Album/artist
    // grouping happens in memory, so indices on them only taxed every
    // scan upsert. Favorites are a small subset filtered by scan + sort.
    indices = [Index("source", "folderPath"), Index("source", "sourceRoot")],
)
data class TrackEntity(
    @PrimaryKey val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val genre: String?,
    val year: Int,
    val durationMs: Long,
    val trackNumber: Int,
    val discNumber: Int,
    val uri: String,
    val artworkUri: String?,
    val folderPath: String,
    val dateAddedSec: Long,
    val sizeBytes: Long,
    val mimeType: String?,
    val source: String,
    val isFavorite: Boolean,
    val rating: Int = 0,
    val playCount: Int = 0,
    val lastPlayedAtMs: Long = 0L,
    val totalListenedMs: Long = 0L,
    val replayGainTrackDb: Float?,
    val replayGainAlbumDb: Float?,
    val replayGainTrackPeak: Float?,
    val replayGainAlbumPeak: Float?,
    val cueStartMs: Long = 0L,
    val cueEndMs: Long = 0L,
    val sourceRoot: String = "",
    val lyricsUri: String? = null,
    /** v6: real file name (DISPLAY_NAME/document name); "" until rescanned. */
    val fileName: String = "",
    /** v6: file last-modified ms; 0 = unknown. */
    val dateModifiedMs: Long = 0L,
) {
    fun toTrack(): Track = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumArtist = albumArtist,
        genre = genre,
        year = year,
        durationMs = durationMs,
        trackNumber = trackNumber,
        discNumber = discNumber,
        uri = uri,
        artworkUri = artworkUri,
        folderPath = folderPath,
        dateAddedSec = dateAddedSec,
        sizeBytes = sizeBytes,
        mimeType = mimeType,
        source = runCatching { TrackSource.valueOf(source) }.getOrDefault(TrackSource.MEDIASTORE),
        isFavorite = isFavorite,
        rating = rating.coerceIn(0, 5),
        playCount = playCount.coerceAtLeast(0),
        lastPlayedAtMs = lastPlayedAtMs.coerceAtLeast(0L),
        totalListenedMs = totalListenedMs.coerceAtLeast(0L),
        replayGainTrackDb = replayGainTrackDb,
        replayGainAlbumDb = replayGainAlbumDb,
        replayGainTrackPeak = replayGainTrackPeak,
        replayGainAlbumPeak = replayGainAlbumPeak,
        cueStartMs = cueStartMs.coerceAtLeast(0L),
        cueEndMs = cueEndMs.coerceAtLeast(0L),
        sourceRoot = sourceRoot,
        lyricsUri = lyricsUri,
        fileName = fileName,
        dateModifiedMs = dateModifiedMs.coerceAtLeast(0L),
    )

    companion object {
        fun from(track: Track): TrackEntity = TrackEntity(
            id = track.id,
            title = track.title,
            artist = track.artist,
            album = track.album,
            albumArtist = track.albumArtist,
            genre = track.genre,
            year = track.year,
            durationMs = track.durationMs,
            trackNumber = track.trackNumber,
            discNumber = track.discNumber,
            uri = track.uri,
            artworkUri = track.artworkUri,
            folderPath = track.folderPath,
            dateAddedSec = track.dateAddedSec,
            sizeBytes = track.sizeBytes,
            mimeType = track.mimeType,
            source = track.source.name,
            isFavorite = track.isFavorite,
            rating = track.rating.coerceIn(0, 5),
            playCount = track.playCount.coerceAtLeast(0),
            lastPlayedAtMs = track.lastPlayedAtMs.coerceAtLeast(0L),
            totalListenedMs = track.totalListenedMs.coerceAtLeast(0L),
            replayGainTrackDb = track.replayGainTrackDb,
            replayGainAlbumDb = track.replayGainAlbumDb,
            replayGainTrackPeak = track.replayGainTrackPeak,
            replayGainAlbumPeak = track.replayGainAlbumPeak,
            cueStartMs = track.cueStartMs.coerceAtLeast(0L),
            cueEndMs = track.cueEndMs.coerceAtLeast(0L),
            sourceRoot = track.sourceRoot,
            lyricsUri = track.lyricsUri,
            fileName = track.fileName,
            dateModifiedMs = track.dateModifiedMs.coerceAtLeast(0L),
        )
    }
}

/** Full-text search over title/artist/album (Podium uses FTS5; Room FTS4 is the portable twin). */
@Fts4(contentEntity = TrackEntity::class)
@Entity(tableName = "tracks_fts")
data class TrackFts(
    val title: String,
    val artist: String,
    val album: String,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAtMs: Long,
    /** PlaylistKind name; unknown values read back as MANUAL. */
    val kind: String = PlaylistKind.MANUAL.name,
    val autoUpdate: Boolean = true,
    /** W7: last name/content change; 0 on pre-W7 rows (sort falls back to created). */
    val modifiedAtMs: Long = 0L,
    /** Encoded SmartPlaylistRules for smart playlists, null for manual ones. */
    val rules: String? = null,
    /** Reference-player playlist group (folder) name; null = ungrouped (v5). */
    val groupName: String? = null,
    /**
     * Per-playlist resume point (v5): track id + its playlist index +
     * position inside it. Null track / -1 index = no resume point.
     */
    val resumeTrackId: Long? = null,
    val resumePositionMs: Long = 0L,
    val resumeIndex: Int = -1,
    /** Per-playlist shuffle (v7): playing this playlist shuffles it. */
    val shuffle: Boolean = false,
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "position"],
    // No playlistId index: the (playlistId, position) PK already covers
    // that prefix; a second index only slowed bulk replaceTracks writes.
    indices = [Index("trackId")],
)
data class PlaylistTrackEntity(
    val playlistId: Long,
    val position: Int,
    val trackId: Long,
    /**
     * v6: when this membership was added (ms). 0 = added before v6 (or by
     * a restore that did not carry it); date-added-to-list sort puts
     * those last instead of inventing a time.
     */
    val addedAtMs: Long = 0L,
)

/** One row per queued track, in play order. [originalPosition] keeps the pre-shuffle order. */
@Entity(tableName = "queue_items")
data class QueueItemEntity(
    @PrimaryKey val position: Int,
    val trackId: Long,
    val originalPosition: Int,
)

/** Single-row queue metadata: where we are, and how playback was left. */
@Entity(tableName = "queue_meta")
data class QueueMetaEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val currentIndex: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeat: String,
    val smartShuffle: Boolean = true,
    /** W7: queue suspended (audit §3-8) — survives restart with the queue. */
    val suspended: Boolean = false,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

/** A resume point inside a track; the automatic one is unique per track by repository rule. */
@Entity(tableName = "bookmarks", indices = [Index("trackId", "isAuto")])
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val positionMs: Long,
    val label: String = "",
    val createdAtMs: Long = 0L,
    val isAuto: Boolean = false,
) {
    fun toBookmark(): Bookmark = Bookmark(
        id = id,
        trackId = trackId,
        positionMs = positionMs.coerceAtLeast(0L),
        label = label,
        createdAtMs = createdAtMs,
        isAuto = isAuto,
    )
}

/**
 * User-pasted lyrics translation for one track (plain lines or timed
 * LRC, exactly as pasted) plus the alignment shift. Separate table
 * keyed by track id so rescans never touch it; embedding into file
 * tags is deliberately not done (no clean cross-format field —
 * ID3 USLT language variants are player-inconsistent).
 */
@Entity(tableName = "lyrics_translations")
data class LyricsTranslationEntity(
    @PrimaryKey val trackId: Long,
    val text: String,
    val shift: Int = 0,
    val updatedAtMs: Long = 0L,
)

/**
 * User-supplied lyrics for one track (imported .lrc, pasted text or
 * in-app sync editor), stored exactly as LRC/plain text. Takes
 * precedence over embedded/sidecar lyrics; embedding into the file
 * stays an explicit separate action.
 */
@Entity(tableName = "user_lyrics")
data class UserLyricsEntity(
    @PrimaryKey val trackId: Long,
    val text: String,
    val updatedAtMs: Long = 0L,
)
