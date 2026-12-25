package io.github.asterlywin.navora.core.domain

import io.github.asterlywin.navora.core.model.Album
import io.github.asterlywin.navora.core.model.Artist
import io.github.asterlywin.navora.core.model.FolderGroup
import io.github.asterlywin.navora.core.model.Genre
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.model.YearGroup

object LibraryGrouping {

    /**
     * Every phase 2 sort order. Ties always fall back to title so the order
     * is stable and total; unknown year (0) sorts last ascending.
     */
    fun sortTracks(tracks: List<Track>, sort: TrackSort, ascending: Boolean = true): List<Track> {
        // Decorate-sort-undecorate: sortKey() lowercases + normalizes, and
        // a comparator calling it per comparison made a 10k-track sort do
        // ~10^5 string rebuilds (smart-playlist refresh after every play).
        // Keys are computed once per track here.
        class Keyed(val track: Track) {
            val title: String = sortKey(track.title)
            val artist: String = sortKey(track.artistDisplay)
            val album: String = sortKey(track.album)
        }
        val byTitle = compareBy<Keyed> { it.title }
            .thenBy { it.artist }
            .thenBy { it.track.id }
        val comparator = when (sort) {
            TrackSort.TITLE -> byTitle
            TrackSort.ARTIST -> compareBy<Keyed> { it.artist }
                .thenBy { it.album }
                .thenBy { it.track.discNumber }
                .thenBy { it.track.trackNumber }
                .then(byTitle)
            TrackSort.ALBUM -> compareBy<Keyed> { it.album }
                .thenBy { it.track.discNumber }
                .thenBy { it.track.trackNumber }
                .then(byTitle)
            TrackSort.YEAR -> compareBy<Keyed> {
                if (it.track.year <= 0) Int.MAX_VALUE else it.track.year
            }
                .thenBy { it.album }
                .thenBy { it.track.trackNumber }
                .then(byTitle)
            TrackSort.DURATION -> compareBy<Keyed> { it.track.durationMs.coerceAtLeast(0L) }
                .then(byTitle)
            TrackSort.DATE_ADDED -> compareBy<Keyed> { it.track.dateAddedSec }
                .then(byTitle)
            TrackSort.RATING -> compareBy<Keyed> { it.track.rating.coerceIn(0, 5) }
                .then(byTitle)
            TrackSort.PLAY_COUNT -> compareBy<Keyed> { it.track.playCount.coerceAtLeast(0) }
                .then(byTitle)
        }
        val sorted = tracks.map { Keyed(it) }.sortedWith(comparator).map { it.track }
        return if (ascending) sorted else sorted.reversed()
    }

    fun albums(tracks: List<Track>): List<Album> =
        tracks.groupBy { it.album to it.albumArtist }
            .map { (key, albumTracks) ->
                val ordered = sortTracks(albumTracks, TrackSort.ALBUM)
                Album(
                    title = key.first,
                    artist = key.second,
                    year = albumTracks.maxOf { it.year },
                    trackCount = albumTracks.size,
                    artworkUri = coverUri(albumTracks),
                    trackIds = ordered.map { it.id },
                )
            }
            .sortedBy { sortKey(it.title) + "\u0000" + sortKey(it.artist) }

    fun artists(tracks: List<Track>): List<Artist> =
        tracks.groupBy { it.artistDisplay }
            .map { (name, artistTracks) ->
                Artist(
                    name = name,
                    trackCount = artistTracks.size,
                    albumCount = artistTracks.map { it.album }.distinct().size,
                    trackIds = sortTracks(artistTracks, TrackSort.ARTIST).map { it.id },
                )
            }
            .sortedBy { sortKey(it.name) }

    /** Genres, alphabetical; tracks without a genre tag group under a blank name, last. */
    fun genres(tracks: List<Track>): List<Genre> =
        tracks.groupBy { it.genre?.trim().orEmpty() }
            .map { (name, genreTracks) ->
                Genre(
                    name = name,
                    trackCount = genreTracks.size,
                    artworkUri = coverUri(genreTracks),
                    trackIds = sortTracks(genreTracks, TrackSort.ARTIST).map { it.id },
                )
            }
            .sortedBy { (if (it.name.isBlank()) "1" else "0") + sortKey(it.name) }

    /** Years, newest first; tracks without a year tag group under 0, last. */
    fun years(tracks: List<Track>): List<YearGroup> =
        tracks.groupBy { it.year.coerceIn(0, 9999) }
            .map { (year, yearTracks) ->
                YearGroup(
                    year = year,
                    trackCount = yearTracks.size,
                    artworkUri = coverUri(yearTracks),
                    trackIds = sortTracks(yearTracks, TrackSort.ALBUM).map { it.id },
                )
            }
            .sortedWith(compareBy({ it.year == 0 }, { -it.year }))

    /** Folders by path; the storage root (blank path) comes first. */
    fun folders(tracks: List<Track>): List<FolderGroup> =
        tracks.groupBy { it.folderPath.trim().trimEnd('/') }
            .map { (path, folderTracks) ->
                FolderGroup(
                    path = path,
                    trackCount = folderTracks.size,
                    artworkUri = coverUri(folderTracks),
                    trackIds = sortTracks(folderTracks, TrackSort.TITLE).map { it.id },
                )
            }
            .sortedBy { sortKey(it.path) }

    /**
     * Group cover: prefer a track that has artwork AND a real album name —
     * a stray cover on an untagged track (blank album) must not become the
     * face of the whole group when a properly tagged cover exists.
     */
    fun coverUri(tracks: List<Track>): String? =
        tracks.firstOrNull { it.artworkUri != null && it.album.isNotBlank() }?.artworkUri
            ?: tracks.firstNotNullOfOrNull { it.artworkUri }

    /**
     * Sort/search key: lower-cased, leading "the " dropped, Arabic/Persian letter variants
     * folded (ي/ى → ی, ك → ک, ة → ه) so Persian titles sort and match consistently.
     */
    fun sortKey(text: String): String {
        var s = text.trim().lowercase()
        if (s.startsWith("the ")) s = s.substring(4)
        return normalizeFa(s)
    }

    fun normalizeFa(text: String): String = buildString(text.length) {
        for (c in text) {
            append(
                when (c) {
                    'ي', 'ى' -> 'ی'
                    'ك' -> 'ک'
                    'ة' -> 'ه'
                    'ؤ' -> 'و'
                    'إ', 'أ' -> 'ا'
                    else -> c
                },
            )
        }
    }
}

/** AIMP Tracks sub-views (audit appendix 2 §3-6). */
enum class TrackSubView { ALL, NEW, NOT_PLAYED, RECENTLY_PLAYED, FORGOTTEN, TOP_100 }

object LibrarySubViews {
    const val NEW_WINDOW_MS = 30L * 24 * 60 * 60 * 1000
    const val FORGOTTEN_WINDOW_MS = 90L * 24 * 60 * 60 * 1000
    const val TOP_LIMIT = 100

    /**
     * Sub-view membership + its natural order (audit: per-view sort not fully
     * extracted, so each view uses the order its name implies; ALL keeps the
     * caller's sort). [nowMs] is injected for tests.
     */
    fun tracks(tracks: List<Track>, view: TrackSubView, nowMs: Long): List<Track> =
        when (view) {
            TrackSubView.ALL -> tracks
            TrackSubView.NEW -> tracks
                .filter {
                    it.dateAddedSec > 0 &&
                        (nowMs - it.dateAddedSec.coerceAtMost(Long.MAX_VALUE / 1000) * 1000) in
                        0..NEW_WINDOW_MS
                }
                .sortedByDescending { it.dateAddedSec }
            TrackSubView.NOT_PLAYED -> tracks
                .filter { it.playCount <= 0 && it.lastPlayedAtMs <= 0 }
            TrackSubView.RECENTLY_PLAYED -> tracks
                .filter { it.lastPlayedAtMs > 0 }
                .sortedByDescending { it.lastPlayedAtMs }
            TrackSubView.FORGOTTEN -> tracks
                .filter {
                    it.lastPlayedAtMs > 0 && nowMs - it.lastPlayedAtMs >= FORGOTTEN_WINDOW_MS
                }
                .sortedBy { it.lastPlayedAtMs }
            TrackSubView.TOP_100 -> tracks
                .filter { it.playCount > 0 }
                .sortedWith(
                    compareByDescending<Track> { it.playCount }
                        .thenByDescending { it.lastPlayedAtMs }
                        .thenBy { LibraryGrouping.sortKey(it.title) },
                )
                .take(TOP_LIMIT)
        }

    fun counts(tracks: List<Track>, nowMs: Long): Map<TrackSubView, Int> {
        // Count in one pass: the old form ran tracks() per view, sorting
        // the whole library several times just to read .size.
        var newCount = 0
        var notPlayed = 0
        var recentlyPlayed = 0
        var forgotten = 0
        var played = 0
        for (track in tracks) {
            if (track.dateAddedSec > 0 &&
                (nowMs - track.dateAddedSec.coerceAtMost(Long.MAX_VALUE / 1000) * 1000) in
                0..NEW_WINDOW_MS
            ) {
                newCount++
            }
            if (track.playCount <= 0 && track.lastPlayedAtMs <= 0) notPlayed++
            if (track.lastPlayedAtMs > 0) {
                recentlyPlayed++
                if (nowMs - track.lastPlayedAtMs >= FORGOTTEN_WINDOW_MS) forgotten++
            }
            if (track.playCount > 0) played++
        }
        return mapOf(
            TrackSubView.ALL to tracks.size,
            TrackSubView.NEW to newCount,
            TrackSubView.NOT_PLAYED to notPlayed,
            TrackSubView.RECENTLY_PLAYED to recentlyPlayed,
            TrackSubView.FORGOTTEN to forgotten,
            TrackSubView.TOP_100 to minOf(TOP_LIMIT, played),
        )
    }
}

/** Library / group statistics (audit: Statistics… in page and group menus). */
data class LibraryStats(
    val trackCount: Int = 0,
    val albumCount: Int = 0,
    val artistCount: Int = 0,
    val totalDurationMs: Long = 0L,
    val totalSizeBytes: Long = 0L,
    val favoriteCount: Int = 0,
    val playedCount: Int = 0,
    val totalPlays: Int = 0,
    val totalListenedMs: Long = 0L,
)

object LibraryStatistics {
    fun of(tracks: List<Track>): LibraryStats = LibraryStats(
        trackCount = tracks.size,
        albumCount = tracks.map { it.album to it.albumArtist }.distinct().size,
        artistCount = tracks.map { it.artistDisplay }.distinct().size,
        totalDurationMs = tracks.sumOf { it.durationMs.coerceAtLeast(0L) },
        totalSizeBytes = tracks.sumOf { it.sizeBytes.coerceAtLeast(0L) },
        favoriteCount = tracks.count { it.isFavorite },
        playedCount = tracks.count { it.playCount > 0 },
        totalPlays = tracks.sumOf { it.playCount.coerceAtLeast(0) },
        totalListenedMs = tracks.sumOf { it.totalListenedMs.coerceAtLeast(0L) },
    )
}
