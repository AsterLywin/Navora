package io.github.asterlywin.navora.core.model

/**
 * Phase 5 backup model. A track is referenced by everything that can identify
 * it again on a fresh install: its URI first, then title/artist/album/duration
 * (MediaStore ids change between devices, the music itself does not).
 */
data class BackupTrackRef(
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val cueStartMs: Long = 0L,
) {
    companion object {
        fun of(track: Track): BackupTrackRef = BackupTrackRef(
            uri = track.uri,
            title = track.title,
            artist = track.artistDisplay,
            album = track.album,
            durationMs = track.durationMs,
            cueStartMs = track.cueStartMs,
        )
    }
}

/** Per-track user data: favorite, rating and play statistics. */
data class BackupTrackData(
    val ref: BackupTrackRef,
    val isFavorite: Boolean,
    val rating: Int,
    val playCount: Int,
    val lastPlayedAtMs: Long,
    val totalListenedMs: Long,
)

data class BackupPlaylist(
    val name: String,
    val createdAtMs: Long,
    val kind: PlaylistKind,
    val autoUpdate: Boolean,
    /** Encoded smart rules (SmartPlaylistEngine format), null for manual. */
    val rules: String?,
    val tracks: List<BackupTrackRef>,
)

data class BackupBookmark(
    val ref: BackupTrackRef,
    val positionMs: Long,
    val label: String,
    val createdAtMs: Long,
    val isAuto: Boolean,
)

/** A complete Navora backup: settings map + playlists + user data + bookmarks. */
data class NavoraBackup(
    val createdAtMs: Long,
    val settings: Map<String, String>,
    val playlists: List<BackupPlaylist>,
    val trackData: List<BackupTrackData>,
    val bookmarks: List<BackupBookmark>,
)

/** What a restore did, for the user-facing report. */
data class RestoreReport(
    val playlistsRestored: Int,
    val playlistTracksRestored: Int,
    val playlistTracksSkipped: Int,
    val trackDataApplied: Int,
    val trackDataSkipped: Int,
    val bookmarksRestored: Int,
    val bookmarksSkipped: Int,
)
