package io.github.asterlywin.navora.core.domain

import io.github.asterlywin.navora.core.model.Album
import io.github.asterlywin.navora.core.model.Artist
import io.github.asterlywin.navora.core.model.FolderGroup
import io.github.asterlywin.navora.core.model.Genre
import io.github.asterlywin.navora.core.model.NaturalText
import io.github.asterlywin.navora.core.model.PlayedState
import io.github.asterlywin.navora.core.model.SortTemplate
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackFilter
import io.github.asterlywin.navora.core.model.TrackGrouping
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.model.YearGroup
import java.text.Collator
import java.util.Locale
import kotlin.random.Random

/**
 * Sorting + filtering engine (the reference player audit §4-1).
 *
 * Comparator contract, every order and template:
 * - Text compares through a locale [Collator] with natural (numeric-aware)
 *   ordering, on fa-folded sort keys.
 * - Missing values (blank text, 0 year/duration/date/rating/count/size,
 *   no disc+track number) sort LAST in both directions — descending is
 *   never a plain list reversal, which used to float unknowns to the top.
 * - Descending/reverse flips the value comparison of the sort keys only;
 *   the final title/artist/id tiebreak stays ascending so equal rows keep
 *   a stable, predictable order either way.
 */
object TrackSorting {

    /** One comparable field of a track; chains of these form every order. */
    private enum class Field {
        TITLE, ARTIST, ALBUM_ARTIST, ALBUM, GENRE, FOLDER, FILE_NAME, DISPLAYED,
        YEAR, DURATION, DATE_ADDED, RATING, PLAY_COUNT, LAST_PLAYED, SIZE,
        DISC_TRACK, DATE_MODIFIED, DATE_ADDED_TO_LIST,
    }

    /** Precomputed sort keys: one pass per track, never per comparison. */
    private class Keyed(val track: Track) {
        val title: String = NaturalText.sortKey(track.title)
        val artist: String = NaturalText.sortKey(track.artistDisplay)
        val albumArtist: String = NaturalText.sortKey(track.albumArtist)
        val album: String = NaturalText.sortKey(track.album)
        val genre: String = NaturalText.sortKey(track.genre.orEmpty())
        val folder: String = NaturalText.sortKey(track.folderPath.trim().trimEnd('/'))
        val fileName: String = NaturalText.sortKey(fileNameOf(track))
        val displayed: String = NaturalText.sortKey(
            listOf(track.artistDisplay, track.title)
                .filter { it.isNotBlank() }.joinToString(" - "),
        )

        fun text(field: Field): String = when (field) {
            Field.TITLE -> title
            Field.ARTIST -> artist
            Field.ALBUM_ARTIST -> albumArtist
            Field.ALBUM -> album
            Field.GENRE -> genre
            Field.FOLDER -> folder
            Field.FILE_NAME -> fileName
            Field.DISPLAYED -> displayed
            else -> ""
        }

        /** Numeric value; <= 0 means missing for every numeric field. */
        fun number(field: Field): Long = when (field) {
            Field.YEAR -> track.year.coerceIn(0, 9999).toLong()
            Field.DURATION -> track.durationMs.coerceAtLeast(0L)
            Field.DATE_ADDED -> track.dateAddedSec.coerceAtLeast(0L)
            Field.RATING -> track.rating.coerceIn(0, 5).toLong()
            Field.PLAY_COUNT -> track.playCount.coerceAtLeast(0).toLong()
            Field.LAST_PLAYED -> track.lastPlayedAtMs.coerceAtLeast(0L)
            Field.SIZE -> track.sizeBytes.coerceAtLeast(0L)
            Field.DATE_MODIFIED -> track.dateModifiedMs.coerceAtLeast(0L)
            Field.DATE_ADDED_TO_LIST -> track.playlistAddedAtMs.coerceAtLeast(0L)
            else -> 0L
        }

        val discTrackMissing: Boolean
            get() = track.discNumber <= 0 && track.trackNumber <= 0
    }

    private fun chain(sort: TrackSort): List<Field> = when (sort) {
        TrackSort.TITLE -> listOf(Field.TITLE)
        TrackSort.ARTIST ->
            listOf(Field.ARTIST, Field.ALBUM, Field.DISC_TRACK)
        TrackSort.ALBUM -> listOf(Field.ALBUM, Field.DISC_TRACK)
        TrackSort.YEAR -> listOf(Field.YEAR, Field.ALBUM, Field.DISC_TRACK)
        TrackSort.DURATION -> listOf(Field.DURATION)
        TrackSort.DATE_ADDED -> listOf(Field.DATE_ADDED)
        TrackSort.RATING -> listOf(Field.RATING)
        TrackSort.PLAY_COUNT -> listOf(Field.PLAY_COUNT)
        TrackSort.GENRE ->
            listOf(Field.GENRE, Field.ARTIST, Field.ALBUM, Field.DISC_TRACK)
        TrackSort.ALBUM_ARTIST ->
            listOf(Field.ALBUM_ARTIST, Field.YEAR, Field.ALBUM, Field.DISC_TRACK)
        TrackSort.FILE_NAME -> listOf(Field.FILE_NAME, Field.FOLDER)
        TrackSort.FOLDER -> listOf(Field.FOLDER, Field.DISPLAYED)
        TrackSort.LAST_PLAYED -> listOf(Field.LAST_PLAYED)
        TrackSort.SIZE -> listOf(Field.SIZE)
        TrackSort.TRACK_NUMBER -> listOf(Field.DISC_TRACK, Field.ALBUM)
        TrackSort.DATE_MODIFIED -> listOf(Field.DATE_MODIFIED)
        TrackSort.DATE_ADDED_TO_PLAYLIST -> listOf(Field.DATE_ADDED_TO_LIST)
    }

    private fun chain(template: SortTemplate): List<Field> = when (template) {
        SortTemplate.NONE, SortTemplate.SHUFFLE -> emptyList()
        SortTemplate.DISPLAYED_TEXT -> listOf(Field.DISPLAYED)
        SortTemplate.TITLE -> listOf(Field.TITLE)
        SortTemplate.YEAR_ALBUM -> listOf(Field.YEAR, Field.ALBUM)
        SortTemplate.YEAR_ALBUM_TRACK ->
            listOf(Field.YEAR, Field.ALBUM, Field.DISC_TRACK)
        SortTemplate.ARTIST_YEAR_ALBUM ->
            listOf(Field.ARTIST, Field.YEAR, Field.ALBUM)
        SortTemplate.ARTIST_YEAR_ALBUM_TRACK ->
            listOf(Field.ARTIST, Field.YEAR, Field.ALBUM, Field.DISC_TRACK)
        SortTemplate.FOLDER_DISPLAYED -> listOf(Field.FOLDER, Field.DISPLAYED)
        SortTemplate.FILE_NAME -> listOf(Field.FILE_NAME, Field.FOLDER)
        SortTemplate.DATE_ADDED -> listOf(Field.DATE_ADDED)
        SortTemplate.DURATION -> listOf(Field.DURATION)
        SortTemplate.ALBUM -> listOf(Field.ALBUM)
        SortTemplate.ALBUM_TRACK -> listOf(Field.ALBUM, Field.DISC_TRACK)
        SortTemplate.DATE_MODIFIED -> listOf(Field.DATE_MODIFIED)
        SortTemplate.DATE_ADDED_TO_LIST -> listOf(Field.DATE_ADDED_TO_LIST)
    }

    private fun compareField(
        a: Keyed,
        b: Keyed,
        field: Field,
        ascending: Boolean,
        collator: Collator,
    ): Int {
        val direction = if (ascending) 1 else -1
        return when (field) {
            Field.TITLE, Field.ARTIST, Field.ALBUM_ARTIST, Field.ALBUM,
            Field.GENRE, Field.FOLDER, Field.FILE_NAME, Field.DISPLAYED,
            -> {
                val textA = a.text(field)
                val textB = b.text(field)
                when {
                    textA.isBlank() && textB.isBlank() -> 0
                    textA.isBlank() -> 1 // missing last, both directions
                    textB.isBlank() -> -1
                    else -> direction * NaturalText.compare(textA, textB, collator)
                }
            }
            Field.DISC_TRACK -> when {
                a.discTrackMissing && b.discTrackMissing -> 0
                a.discTrackMissing -> 1
                b.discTrackMissing -> -1
                else -> {
                    val byDisc = a.track.discNumber.compareTo(b.track.discNumber)
                    val raw = if (byDisc != 0) {
                        byDisc
                    } else {
                        a.track.trackNumber.compareTo(b.track.trackNumber)
                    }
                    direction * raw
                }
            }
            else -> {
                val numA = a.number(field)
                val numB = b.number(field)
                when {
                    numA <= 0 && numB <= 0 -> 0
                    numA <= 0 -> 1
                    numB <= 0 -> -1
                    else -> direction * numA.compareTo(numB)
                }
            }
        }
    }

    private fun comparator(
        fields: List<Field>,
        ascending: Boolean,
        collator: Collator,
    ): Comparator<Keyed> = Comparator { a, b ->
        for (field in fields) {
            val result = compareField(a, b, field, ascending, collator)
            if (result != 0) return@Comparator result
        }
        // Stable tiebreak, never reversed: title, artist, id. Blank titles
        // still go last here so untitled rows never lead a tied group.
        val byTitle = when {
            a.title.isBlank() && b.title.isBlank() -> 0
            a.title.isBlank() -> 1
            b.title.isBlank() -> -1
            else -> NaturalText.compare(a.title, b.title, collator)
        }
        if (byTitle != 0) return@Comparator byTitle
        val byArtist = NaturalText.compare(a.artist, b.artist, collator)
        if (byArtist != 0) return@Comparator byArtist
        a.track.id.compareTo(b.track.id)
    }

    fun sort(
        tracks: List<Track>,
        sort: TrackSort,
        ascending: Boolean = true,
        locale: Locale = Locale.getDefault(),
    ): List<Track> {
        if (tracks.size < 2) return tracks.toList()
        val collator = NaturalText.collator(locale)
        return tracks.map { Keyed(it) }
            .sortedWith(comparator(chain(sort), ascending, collator))
            .map { it.track }
    }

    /**
     * Applies an the reference player [SortTemplate]. [reverse] is the reference player's "Reverse order"
     * checkbox. [SortTemplate.SHUFFLE] ignores reverse (a reversed shuffle
     * is still a shuffle); [random] is injectable for tests.
     */
    fun sortByTemplate(
        tracks: List<Track>,
        template: SortTemplate,
        reverse: Boolean = false,
        locale: Locale = Locale.getDefault(),
        random: Random = Random.Default,
    ): List<Track> = when (template) {
        SortTemplate.NONE -> if (reverse) tracks.reversed() else tracks.toList()
        SortTemplate.SHUFFLE -> tracks.shuffled(random)
        else -> {
            if (tracks.size < 2) {
                tracks.toList()
            } else {
                val collator = NaturalText.collator(locale)
                tracks.map { Keyed(it) }
                    .sortedWith(comparator(chain(template), !reverse, collator))
                    .map { it.track }
            }
        }
    }

    /**
     * The stored real file name ([Track.fileName], Room v6) when the scan
     * knew it; otherwise best-effort from the track URI. SAF document URIs
     * decode to a path whose last segment is the real name; file/http URIs
     * likewise. A bare numeric MediaStore id is NOT a name, so pre-v6
     * MediaStore rows report "" (missing, sorts last) instead of
     * pretending the row id is a file name — until the next rescan fills
     * DISPLAY_NAME in.
     */
    fun fileNameOf(track: Track): String {
        val stored = track.fileName.trim()
        if (stored.isNotEmpty()) return stored
        val raw = track.uri.substringBefore('?').substringBefore('#')
        val decoded = percentDecode(raw)
        val last = decoded.trimEnd('/').substringAfterLast('/')
            .substringAfterLast(':').trim()
        if (last.isBlank()) return ""
        if (last.all { it.isDigit() }) return ""
        // content://…/audio/media/42 style tails are ids, not names.
        if (!last.contains('.') && decoded.contains("/media/")) return ""
        return last
    }

    private fun percentDecode(raw: String): String {
        if (!raw.contains('%')) return raw
        val bytes = ArrayList<Byte>(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '%' && i + 2 < raw.length) {
                val value = raw.substring(i + 1, i + 3).toIntOrNull(16)
                if (value != null) {
                    bytes.add(value.toByte())
                    i += 3
                    continue
                }
            }
            c.toString().encodeToByteArray().forEach { bytes.add(it) }
            i++
        }
        return runCatching {
            ByteArray(bytes.size) { bytes[it] }
                .decodeToString(throwOnInvalidSequence = false)
        }.getOrDefault(raw)
    }

    /**
     * Normalized format key ("mp3", "flac", …): file extension when the
     * URI carries one, else the MIME subtype mapped to the common
     * extension. "" when neither is known.
     */
    fun formatKeyOf(track: Track): String {
        val name = fileNameOf(track)
        val ext = name.substringAfterLast('.', "")
            .lowercase(Locale.ROOT).trim()
        if (ext.isNotEmpty() && ext.length <= 5 && ext.all { it.isLetterOrDigit() }) {
            return ext
        }
        val mime = track.mimeType?.substringBefore(';')?.trim()
            ?.lowercase(Locale.ROOT).orEmpty()
        return when (mime) {
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/flac", "audio/x-flac" -> "flac"
            "audio/mp4", "audio/x-m4a", "audio/m4a" -> "m4a"
            "audio/aac", "audio/x-aac" -> "aac"
            "audio/ogg", "application/ogg" -> "ogg"
            "audio/opus" -> "opus"
            "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
            "audio/aiff", "audio/x-aiff" -> "aiff"
            "audio/amr" -> "amr"
            "audio/midi", "audio/x-midi" -> "mid"
            else -> mime.substringAfter('/', "").removePrefix("x-")
                .takeIf { it.length in 2..5 && it.all { c -> c.isLetterOrDigit() } }
                .orEmpty()
        }
    }

    /** Group header key for [grouping]; "" means the unknown group. */
    fun groupKey(track: Track, grouping: TrackGrouping): String = when (grouping) {
        TrackGrouping.NONE -> ""
        TrackGrouping.ALBUM -> track.album.trim()
        TrackGrouping.ARTIST -> track.artistDisplay.trim()
        TrackGrouping.GENRE -> track.genre?.trim().orEmpty()
        TrackGrouping.FOLDER -> track.folderPath.trim().trimEnd('/')
        TrackGrouping.YEAR -> if (track.year > 0) track.year.toString() else ""
        TrackGrouping.GENRE_ARTIST -> listOf(
            track.genre?.trim().orEmpty(),
            track.artistDisplay.trim(),
        ).filter { it.isNotEmpty() }.joinToString(" / ")
        TrackGrouping.ARTIST_ALBUM -> listOf(
            track.artistDisplay.trim(),
            track.album.trim(),
        ).filter { it.isNotEmpty() }.joinToString(" / ")
    }

    /** The grouping that matches a sort, for section headers; null = none. */
    fun groupingFor(sort: TrackSort): TrackGrouping? = when (sort) {
        TrackSort.ARTIST, TrackSort.ALBUM_ARTIST -> TrackGrouping.ARTIST
        TrackSort.ALBUM -> TrackGrouping.ALBUM
        TrackSort.GENRE -> TrackGrouping.GENRE
        TrackSort.FOLDER -> TrackGrouping.FOLDER
        TrackSort.YEAR -> TrackGrouping.YEAR
        else -> null
    }

    /**
     * Moves that turn [current] into the order [target] (a permutation of
     * the same tracks, occurrence-aware for duplicate ids) using only
     * remove-and-insert moves — the one queue operation the playback
     * controller exposes. Applying the moves in order yields [target].
     */
    fun reorderMoves(current: List<Track>, target: List<Track>): List<Pair<Int, Int>> {
        require(current.size == target.size) { "target must permute current" }
        // Tag each occurrence so duplicates stay distinguishable.
        val tagged = current.mapIndexed { index, track -> track.id to index }
        val wanted = run {
            val queues = HashMap<Long, ArrayDeque<Int>>()
            tagged.forEach { (id, index) ->
                queues.getOrPut(id) { ArrayDeque() }.addLast(index)
            }
            target.map { track ->
                queues[track.id]?.removeFirstOrNull()
                    ?: error("target is not a permutation of current")
            }
        }
        val simulation = tagged.map { it.second }.toMutableList()
        val moves = mutableListOf<Pair<Int, Int>>()
        for (i in wanted.indices) {
            val from = simulation.indexOf(wanted[i])
            if (from != i) {
                moves += from to i
                simulation.add(i, simulation.removeAt(from))
            }
        }
        return moves
    }
}

/** [TrackFilter] application. Pure; the library VM and tests share it. */
object TrackFiltering {

    fun matches(track: Track, rawFilter: TrackFilter): Boolean {
        val filter = rawFilter.sanitized()
        if (filter.favoritesOnly && !track.isFavorite) return false
        if (filter.minRating > 0 && track.rating.coerceIn(0, 5) < filter.minRating) {
            return false
        }
        if (filter.genres.isNotEmpty()) {
            val genre = track.genre?.trim().orEmpty()
            if (filter.genres.none { it.equals(genre, ignoreCase = true) }) return false
        }
        if (filter.formats.isNotEmpty()) {
            if (TrackSorting.formatKeyOf(track) !in filter.formats) return false
        }
        if (filter.minDurationMs > 0 && track.durationMs < filter.minDurationMs) {
            return false
        }
        if (filter.maxDurationMs > 0 &&
            (track.durationMs <= 0 || track.durationMs > filter.maxDurationMs)
        ) {
            return false
        }
        if (filter.yearFrom > 0 && track.year < filter.yearFrom) return false
        if (filter.yearTo > 0 && (track.year <= 0 || track.year > filter.yearTo)) {
            return false
        }
        if (filter.folderContains.isNotBlank() &&
            !track.folderPath.contains(filter.folderContains, ignoreCase = true)
        ) {
            return false
        }
        when (filter.playedState) {
            PlayedState.ANY -> Unit
            PlayedState.PLAYED ->
                if (track.playCount <= 0 && track.lastPlayedAtMs <= 0) return false
            PlayedState.UNPLAYED ->
                if (track.playCount > 0 || track.lastPlayedAtMs > 0) return false
        }
        filter.hasCover?.let { wanted ->
            if ((track.artworkUri != null) != wanted) return false
        }
        return true
    }

    fun apply(tracks: List<Track>, filter: TrackFilter): List<Track> {
        val safe = filter.sanitized()
        if (!safe.isActive) return tracks
        return tracks.filter { matches(it, safe) }
    }

    /** Distinct genre names present, natural order, for filter chips. */
    fun availableGenres(tracks: List<Track>, locale: Locale = Locale.getDefault()): List<String> {
        val collator = NaturalText.collator(locale)
        return tracks.mapNotNull { it.genre?.trim()?.takeIf { g -> g.isNotEmpty() } }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .sortedWith { a, b ->
                NaturalText.compare(NaturalText.sortKey(a), NaturalText.sortKey(b), collator)
            }
    }

    /** Distinct format keys present, alphabetical, for filter chips. */
    fun availableFormats(tracks: List<Track>): List<String> =
        tracks.map { TrackSorting.formatKeyOf(it) }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
}

/**
 * Per-view group ordering: the library sort chosen on a group tab orders
 * the groups themselves. Fields a group does not have fall back to its
 * name; missing (blank/0) is last in both directions, same contract as
 * track sorting.
 */
object GroupSorting {

    private fun textCompare(
        a: String,
        b: String,
        ascending: Boolean,
        collator: Collator,
    ): Int {
        val keyA = NaturalText.sortKey(a)
        val keyB = NaturalText.sortKey(b)
        return when {
            keyA.isBlank() && keyB.isBlank() -> 0
            keyA.isBlank() -> 1
            keyB.isBlank() -> -1
            else -> (if (ascending) 1 else -1) *
                NaturalText.compare(keyA, keyB, collator)
        }
    }

    private fun numberCompare(a: Long, b: Long, ascending: Boolean): Int = when {
        a <= 0 && b <= 0 -> 0
        a <= 0 -> 1
        b <= 0 -> -1
        else -> (if (ascending) 1 else -1) * a.compareTo(b)
    }

    fun albums(
        albums: List<Album>,
        sort: TrackSort,
        ascending: Boolean,
        locale: Locale = Locale.getDefault(),
    ): List<Album> {
        val collator = NaturalText.collator(locale)
        return albums.sortedWith { a, b ->
            val primary = when (sort) {
                TrackSort.ARTIST, TrackSort.ALBUM_ARTIST ->
                    textCompare(a.artist, b.artist, ascending, collator)
                TrackSort.YEAR ->
                    numberCompare(a.year.toLong(), b.year.toLong(), ascending)
                TrackSort.PLAY_COUNT, TrackSort.TRACK_NUMBER ->
                    numberCompare(
                        a.trackCount.toLong(), b.trackCount.toLong(), ascending,
                    )
                else -> textCompare(a.title, b.title, ascending, collator)
            }
            if (primary != 0) {
                primary
            } else {
                val byTitle = textCompare(a.title, b.title, true, collator)
                if (byTitle != 0) {
                    byTitle
                } else {
                    textCompare(a.artist, b.artist, true, collator)
                }
            }
        }
    }

    fun artists(
        artists: List<Artist>,
        sort: TrackSort,
        ascending: Boolean,
        locale: Locale = Locale.getDefault(),
    ): List<Artist> {
        val collator = NaturalText.collator(locale)
        return artists.sortedWith { a, b ->
            val primary = when (sort) {
                TrackSort.PLAY_COUNT, TrackSort.TRACK_NUMBER ->
                    numberCompare(
                        a.trackCount.toLong(), b.trackCount.toLong(), ascending,
                    )
                TrackSort.ALBUM ->
                    numberCompare(
                        a.albumCount.toLong(), b.albumCount.toLong(), ascending,
                    )
                else -> textCompare(a.name, b.name, ascending, collator)
            }
            if (primary != 0) primary
            else textCompare(a.name, b.name, true, collator)
        }
    }

    fun genres(
        genres: List<Genre>,
        sort: TrackSort,
        ascending: Boolean,
        locale: Locale = Locale.getDefault(),
    ): List<Genre> {
        val collator = NaturalText.collator(locale)
        return genres.sortedWith { a, b ->
            val primary = when (sort) {
                TrackSort.PLAY_COUNT, TrackSort.TRACK_NUMBER ->
                    numberCompare(
                        a.trackCount.toLong(), b.trackCount.toLong(), ascending,
                    )
                else -> textCompare(a.name, b.name, ascending, collator)
            }
            if (primary != 0) primary
            else textCompare(a.name, b.name, true, collator)
        }
    }

    fun years(
        years: List<YearGroup>,
        sort: TrackSort,
        ascending: Boolean,
        locale: Locale = Locale.getDefault(),
    ): List<YearGroup> {
        val collator = NaturalText.collator(locale)
        return years.sortedWith { a, b ->
            val primary = when (sort) {
                TrackSort.PLAY_COUNT, TrackSort.TRACK_NUMBER ->
                    numberCompare(
                        a.trackCount.toLong(), b.trackCount.toLong(), ascending,
                    )
                // Any other field still orders by the year value itself
                // (the view default is YEAR descending = newest first).
                else -> numberCompare(a.year.toLong(), b.year.toLong(), ascending)
            }
            if (primary != 0) {
                primary
            } else {
                textCompare(
                    a.year.toString(), b.year.toString(), true, collator,
                )
            }
        }
    }

    fun folders(
        folders: List<FolderGroup>,
        sort: TrackSort,
        ascending: Boolean,
        locale: Locale = Locale.getDefault(),
    ): List<FolderGroup> {
        val collator = NaturalText.collator(locale)
        return folders.sortedWith { a, b ->
            val primary = when (sort) {
                TrackSort.PLAY_COUNT, TrackSort.TRACK_NUMBER ->
                    numberCompare(
                        a.trackCount.toLong(), b.trackCount.toLong(), ascending,
                    )
                else -> textCompare(a.path, b.path, ascending, collator)
            }
            if (primary != 0) primary
            else textCompare(a.path, b.path, true, collator)
        }
    }
}
