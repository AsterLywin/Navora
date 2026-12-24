package io.github.asterlywin.navora.core.model

/** Where a track came from. Phase 1: the device media store or a file opened from outside. */
enum class TrackSource {
    MEDIASTORE,
    EXTERNAL,
    // Later phases: SAF, NETWORK, RADIO.
}

/**
 * One song in the library. Pure Kotlin: [uri] and [artworkUri] are opaque strings here so the
 * shared core never depends on Android types (the Windows version reuses this model as-is).
 */
data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String = artist,
    val genre: String? = null,
    val year: Int = 0,
    val durationMs: Long = 0L,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val uri: String,
    val artworkUri: String? = null,
    val folderPath: String = "",
    val dateAddedSec: Long = 0L,
    val sizeBytes: Long = 0L,
    val mimeType: String? = null,
    val source: TrackSource = TrackSource.MEDIASTORE,
    val isFavorite: Boolean = false,
    /** ReplayGain values read from the file's tags, in dB. Null when the tag is absent. */
    val replayGainTrackDb: Float? = null,
    val replayGainAlbumDb: Float? = null,
    val replayGainTrackPeak: Float? = null,
    val replayGainAlbumPeak: Float? = null,
) {
    val artistDisplay: String get() = artist.ifBlank { albumArtist }
}

/** An album as grouped from tracks (phase 1 grouping key: album + album artist). */
data class Album(
    val title: String,
    val artist: String,
    val year: Int,
    val trackCount: Int,
    val artworkUri: String?,
    val trackIds: List<Long>,
)

/** An artist as grouped from tracks. */
data class Artist(
    val name: String,
    val trackCount: Int,
    val albumCount: Int,
    val trackIds: List<Long>,
)

data class Playlist(
    val id: Long,
    val name: String,
    val createdAtMs: Long,
    val trackCount: Int = 0,
)
