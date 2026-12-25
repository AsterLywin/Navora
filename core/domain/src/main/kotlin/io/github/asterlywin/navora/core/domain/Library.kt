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
        val byTitle = compareBy<Track> { sortKey(it.title) }
            .thenBy { sortKey(it.artistDisplay) }
            .thenBy { it.id }
        val comparator = when (sort) {
            TrackSort.TITLE -> byTitle
            TrackSort.ARTIST -> compareBy<Track> { sortKey(it.artistDisplay) }
                .thenBy { sortKey(it.album) }
                .thenBy { it.discNumber }
                .thenBy { it.trackNumber }
                .then(byTitle)
            TrackSort.ALBUM -> compareBy<Track> { sortKey(it.album) }
                .thenBy { it.discNumber }
                .thenBy { it.trackNumber }
                .then(byTitle)
            TrackSort.YEAR -> compareBy<Track> { if (it.year <= 0) Int.MAX_VALUE else it.year }
                .thenBy { sortKey(it.album) }
                .thenBy { it.trackNumber }
                .then(byTitle)
            TrackSort.DURATION -> compareBy<Track> { it.durationMs.coerceAtLeast(0L) }
                .then(byTitle)
            TrackSort.DATE_ADDED -> compareBy<Track> { it.dateAddedSec }
                .then(byTitle)
            TrackSort.RATING -> compareBy<Track> { it.rating.coerceIn(0, 5) }
                .then(byTitle)
            TrackSort.PLAY_COUNT -> compareBy<Track> { it.playCount.coerceAtLeast(0) }
                .then(byTitle)
        }
        val sorted = tracks.sortedWith(comparator)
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
                    artworkUri = albumTracks.firstNotNullOfOrNull { it.artworkUri },
                    trackIds = ordered.map { it.id },
                )
            }
            .sortedWith(compareBy({ sortKey(it.title) }, { sortKey(it.artist) }))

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
                    artworkUri = genreTracks.firstNotNullOfOrNull { it.artworkUri },
                    trackIds = sortTracks(genreTracks, TrackSort.ARTIST).map { it.id },
                )
            }
            .sortedWith(compareBy({ it.name.isBlank() }, { sortKey(it.name) }))

    /** Years, newest first; tracks without a year tag group under 0, last. */
    fun years(tracks: List<Track>): List<YearGroup> =
        tracks.groupBy { it.year.coerceIn(0, 9999) }
            .map { (year, yearTracks) ->
                YearGroup(
                    year = year,
                    trackCount = yearTracks.size,
                    artworkUri = yearTracks.firstNotNullOfOrNull { it.artworkUri },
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
                    artworkUri = folderTracks.firstNotNullOfOrNull { it.artworkUri },
                    trackIds = sortTracks(folderTracks, TrackSort.TITLE).map { it.id },
                )
            }
            .sortedBy { sortKey(it.path) }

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
                        (nowMs - it.dateAddedSec * 1000) in 0..NEW_WINDOW_MS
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

    fun counts(tracks: List<Track>, nowMs: Long): Map<TrackSubView, Int> =
        TrackSubView.entries.associateWith { tracks(tracks, it, nowMs).size }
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
