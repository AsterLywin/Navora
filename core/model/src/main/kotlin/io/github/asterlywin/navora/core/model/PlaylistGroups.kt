package io.github.asterlywin.navora.core.model

/**
 * Playlist grouping (the reference player playlist folders, audit §3-7) and the
 * per-playlist resume point, as pure logic over [Playlist] so the manager
 * UI, the repository and tests all agree on the rules.
 */

/** One manager section: a named group, or the ungrouped tail ([groupName] null). */
data class PlaylistSection(
    val groupName: String?,
    val playlists: List<Playlist>,
)

/**
 * Sections for the playlist manager: named groups first (natural name
 * order), the ungrouped section last, and no sections at all when nothing
 * is grouped — the caller then shows the flat list it always showed.
 * Playlists keep the caller's order inside their section (the manager
 * sort stays in charge there).
 */
fun playlistSections(playlists: List<Playlist>): List<PlaylistSection> {
    if (playlists.none { it.group != null }) return emptyList()
    val grouped = playlists.groupBy { it.group }
    val collator = NaturalText.collator(java.util.Locale.getDefault())
    val named = grouped.keys.filterNotNull().sortedWith { a, b ->
        NaturalText.compare(NaturalText.sortKey(a), NaturalText.sortKey(b), collator)
    }
    return named.map { PlaylistSection(it, grouped.getValue(it)) } +
        listOfNotNull(grouped[null]?.let { PlaylistSection(null, it) })
}

/** Every group name in use, natural order (for the move-to-group picker). */
fun playlistGroupNames(playlists: List<Playlist>): List<String> =
    playlistSections(playlists).mapNotNull { it.groupName }

/** A resolved resume point inside a concrete track list. */
data class PlaylistResumePoint(
    val index: Int,
    val positionMs: Long,
)

/**
 * Where "Resume" lands in [tracks] (the playlist's current order), or
 * null when the playlist has no resume point or is empty.
 *
 * The saved index wins when it still holds the saved track (duplicate
 * occurrences resume at the right copy). When the list changed under the
 * resume point, the first occurrence of the saved track is used. When the
 * track itself is gone, the saved index (clamped) restarts at position 0
 * rather than seeking into a different song. A position at/past the
 * track's known duration also restarts that track.
 */
fun resolvePlaylistResume(playlist: Playlist, tracks: List<Track>): PlaylistResumePoint? {
    if (!playlist.hasResume || tracks.isEmpty()) return null
    val trackId = playlist.resumeTrackId ?: return null
    val exact = playlist.resumeIndex
    val index = when {
        exact in tracks.indices && tracks[exact].id == trackId -> exact
        else -> tracks.indexOfFirst { it.id == trackId }
    }
    if (index < 0) {
        return PlaylistResumePoint(exact.coerceIn(0, tracks.lastIndex), 0L)
    }
    val duration = tracks[index].durationMs
    val position = playlist.resumePositionMs.coerceAtLeast(0L)
    return PlaylistResumePoint(
        index = index,
        positionMs = if (duration > 0 && position >= duration) 0L else position,
    )
}
