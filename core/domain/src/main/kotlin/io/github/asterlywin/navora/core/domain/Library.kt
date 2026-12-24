package io.github.asterlywin.navora.core.domain

import io.github.asterlywin.navora.core.model.Album
import io.github.asterlywin.navora.core.model.Artist
import io.github.asterlywin.navora.core.model.Track

/** Phase 1 sort orders. The full AIMP set (year, duration, rating, play count) lands in phase 2. */
enum class TrackSort {
    TITLE,
    ARTIST,
    ALBUM,
    DATE_ADDED,
}

object LibraryGrouping {

    fun sortTracks(tracks: List<Track>, sort: TrackSort, ascending: Boolean = true): List<Track> {
        val comparator = when (sort) {
            TrackSort.TITLE -> compareBy<Track> { sortKey(it.title) }
                .thenBy { sortKey(it.artistDisplay) }
            TrackSort.ARTIST -> compareBy<Track> { sortKey(it.artistDisplay) }
                .thenBy { sortKey(it.album) }
                .thenBy { it.discNumber }
                .thenBy { it.trackNumber }
                .thenBy { sortKey(it.title) }
            TrackSort.ALBUM -> compareBy<Track> { sortKey(it.album) }
                .thenBy { it.discNumber }
                .thenBy { it.trackNumber }
                .thenBy { sortKey(it.title) }
            TrackSort.DATE_ADDED -> compareBy<Track> { it.dateAddedSec }
                .thenBy { sortKey(it.title) }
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
