package io.github.asterlywin.navora.core.database

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource

@Entity(
    tableName = "tracks",
    indices = [Index("album"), Index("artist"), Index("folderPath"), Index("source")],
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
    val replayGainTrackDb: Float?,
    val replayGainAlbumDb: Float?,
    val replayGainTrackPeak: Float?,
    val replayGainAlbumPeak: Float?,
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
        replayGainTrackDb = replayGainTrackDb,
        replayGainAlbumDb = replayGainAlbumDb,
        replayGainTrackPeak = replayGainTrackPeak,
        replayGainAlbumPeak = replayGainAlbumPeak,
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
            replayGainTrackDb = track.replayGainTrackDb,
            replayGainAlbumDb = track.replayGainAlbumDb,
            replayGainTrackPeak = track.replayGainTrackPeak,
            replayGainAlbumPeak = track.replayGainAlbumPeak,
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
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "position"],
    indices = [Index("playlistId"), Index("trackId")],
)
data class PlaylistTrackEntity(
    val playlistId: Long,
    val position: Int,
    val trackId: Long,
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
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}
