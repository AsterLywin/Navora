package io.github.asterlywin.navora.core.media

import io.github.asterlywin.navora.core.model.Track

/**
 * What a previous scan already learned about one file, keyed by URI in the
 * map handed to a scanner. Lets a rescan skip opening/probing files that
 * have not changed since: MediaStore scans reuse the ReplayGain values
 * instead of re-reading tags from every file on every cold start, SAF
 * scans reuse the tag metadata instead of creating a
 * MediaMetadataRetriever per file.
 *
 * Identity is (sizeBytes, dateModifiedMs) — the same file-version key the
 * embedded-artwork cache already trusts. A file re-tagged in a way that
 * preserves both size and mtime is therefore not re-probed until one of
 * them changes; that is the accepted incremental-scan tradeoff.
 */
data class KnownTrackFile(
    val sizeBytes: Long,
    val dateModifiedMs: Long,
    // ReplayGain from the previous scan (MediaStore reuse).
    val replayGainTrackDb: Float? = null,
    val replayGainAlbumDb: Float? = null,
    val replayGainTrackPeak: Float? = null,
    val replayGainAlbumPeak: Float? = null,
    // Tag metadata from the previous scan (SAF reuse).
    val title: String = "",
    val artist: String = "",
    val albumArtist: String = "",
    val album: String = "",
    val genre: String? = null,
    val year: Int = 0,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val durationMs: Long = 0L,
    /**
     * True when the known row is a CUE segment, not the whole file: its
     * duration/title are the segment's, so it must not stand in for the
     * file's tag metadata.
     */
    val isCueSegment: Boolean = false,
)

/** Pure skip decision + known-map building for incremental rescans. */
object IncrementalScan {

    /**
     * True only when [known] provably describes the same file version:
     * both size and mtime are known (non-zero) on the fresh listing and
     * equal to the stored ones. A provider reporting 0 size/mtime gives
     * no identity to trust, so those files are always re-probed.
     */
    fun isUnchanged(
        known: KnownTrackFile?,
        sizeBytes: Long,
        dateModifiedMs: Long,
    ): Boolean =
        known != null &&
            sizeBytes > 0L &&
            dateModifiedMs > 0L &&
            known.sizeBytes == sizeBytes &&
            known.dateModifiedMs == dateModifiedMs

    /**
     * Builds the URI -> known-file map from stored tracks. Callers pass
     * only the tracks of the source/root being rescanned. When several
     * rows share a URI (CUE segments), a whole-file row wins over a
     * segment row so metadata reuse stays valid.
     */
    fun knownByUri(tracks: List<Track>): Map<String, KnownTrackFile> {
        if (tracks.isEmpty()) return emptyMap()
        val known = HashMap<String, KnownTrackFile>(tracks.size)
        for (track in tracks) {
            val candidate = KnownTrackFile(
                sizeBytes = track.sizeBytes,
                dateModifiedMs = track.dateModifiedMs,
                replayGainTrackDb = track.replayGainTrackDb,
                replayGainAlbumDb = track.replayGainAlbumDb,
                replayGainTrackPeak = track.replayGainTrackPeak,
                replayGainAlbumPeak = track.replayGainAlbumPeak,
                title = track.title,
                artist = track.artist,
                albumArtist = track.albumArtist,
                album = track.album,
                genre = track.genre,
                year = track.year,
                trackNumber = track.trackNumber,
                discNumber = track.discNumber,
                durationMs = track.durationMs,
                isCueSegment = track.cueStartMs != 0L || track.cueEndMs != 0L,
            )
            val existing = known[track.uri]
            if (existing == null ||
                (existing.isCueSegment && !candidate.isCueSegment)
            ) {
                known[track.uri] = candidate
            }
        }
        return known
    }
}
