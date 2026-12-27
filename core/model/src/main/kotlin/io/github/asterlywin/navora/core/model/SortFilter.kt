package io.github.asterlywin.navora.core.model

import java.text.Collator
import java.util.Locale

/**
 * Reference-player playlist sorting templates (audit §4-1, 16 options). "(Default)" is
 * the caller's stored template, so it needs no entry of its own; the other
 * fifteen are all real since Room v6 stored the file mtime/name and the
 * playlist membership timestamp. [DATE_ADDED] is the library date-added,
 * [DATE_ADDED_TO_LIST] the per-playlist one — labelled distinctly in the
 * UI. See docs/SORT-FILTER-fa.md.
 */
enum class SortTemplate {
    /** (none): keep the current order; reverse flips it. */
    NONE,
    DISPLAYED_TEXT,
    TITLE,
    YEAR_ALBUM,
    YEAR_ALBUM_TRACK,
    ARTIST_YEAR_ALBUM,
    ARTIST_YEAR_ALBUM_TRACK,
    FOLDER_DISPLAYED,
    FILE_NAME,
    DATE_ADDED,
    DURATION,
    ALBUM,
    ALBUM_TRACK,
    /** File last-modified date ([Track.dateModifiedMs]). */
    DATE_MODIFIED,
    /** Date added to this list ([Track.playlistAddedAtMs]). */
    DATE_ADDED_TO_LIST,
    SHUFFLE,
}

/**
 * Reference-player grouping modes (audit §4-1, 9 options; "(Default)" is the caller's
 * stored choice, so 8 real modes). Used for library section headers and
 * available to any list that wants group keys.
 */
enum class TrackGrouping {
    NONE,
    ALBUM,
    ARTIST,
    GENRE,
    FOLDER,
    YEAR,
    GENRE_ARTIST,
    ARTIST_ALBUM,
}

/** Played-state arm of [TrackFilter]. */
enum class PlayedState { ANY, PLAYED, UNPLAYED }

/**
 * Library filter (pure model; application lives in core:domain).
 * Zero/empty/null fields mean "no constraint", so [TrackFilter] itself is
 * the cleared state and [isActive] is exact.
 *
 * [formats] holds normalized format keys ("mp3", "flac", …) as produced by
 * the domain format-key function; [genres] holds genre names matched
 * case-insensitively after trimming. [folderContains] is a
 * case-insensitive substring of [Track.folderPath].
 */
data class TrackFilter(
    val favoritesOnly: Boolean = false,
    /** Minimum star rating 1..5; 0 = any (unrated included). */
    val minRating: Int = 0,
    val genres: Set<String> = emptySet(),
    val formats: Set<String> = emptySet(),
    /** Inclusive duration bounds in ms; 0 = unbounded on that side. */
    val minDurationMs: Long = 0L,
    val maxDurationMs: Long = 0L,
    /** Inclusive year bounds; 0 = unbounded. Unknown year (0) never matches a bound. */
    val yearFrom: Int = 0,
    val yearTo: Int = 0,
    val folderContains: String = "",
    val playedState: PlayedState = PlayedState.ANY,
    /** true = only with cover, false = only without, null = any. */
    val hasCover: Boolean? = null,
) {
    val isActive: Boolean get() = sanitized() != EMPTY

    /** Number of constrained arms, for the active-filter badge. */
    val activeCount: Int
        get() {
            val f = sanitized()
            var count = 0
            if (f.favoritesOnly) count++
            if (f.minRating > 0) count++
            if (f.genres.isNotEmpty()) count++
            if (f.formats.isNotEmpty()) count++
            if (f.minDurationMs > 0 || f.maxDurationMs > 0) count++
            if (f.yearFrom > 0 || f.yearTo > 0) count++
            if (f.folderContains.isNotBlank()) count++
            if (f.playedState != PlayedState.ANY) count++
            if (f.hasCover != null) count++
            return count
        }

    /** Clamps ranges and normalizes sets so equality/active checks are stable. */
    fun sanitized(): TrackFilter {
        val minDur = minDurationMs.coerceAtLeast(0L)
        val maxDur = maxDurationMs.coerceAtLeast(0L)
        val from = yearFrom.coerceIn(0, 9999)
        val to = yearTo.coerceIn(0, 9999)
        return copy(
            minRating = minRating.coerceIn(0, 5),
            genres = genres.map { it.trim() }.filter { it.isNotEmpty() }
                .distinctBy { it.lowercase(Locale.ROOT) }.toSet(),
            formats = formats.map { it.trim().lowercase(Locale.ROOT).trimStart('.') }
                .filter { it.isNotEmpty() }.toSet(),
            // A swapped range is a user typo, not an empty result set.
            minDurationMs = if (maxDur > 0 && minDur > maxDur) maxDur else minDur,
            maxDurationMs = if (maxDur > 0 && minDur > maxDur) minDur else maxDur,
            yearFrom = if (to > 0 && from > to) to else from,
            yearTo = if (to > 0 && from > to) from else to,
            folderContains = folderContains.trim(),
        )
    }

    companion object {
        val EMPTY = TrackFilter()
    }
}

/**
 * Locale-aware natural text ordering: [Collator] for the letter order of
 * the given locale (Persian collation folds ي/ك variants correctly once
 * normalized), embedded digit runs compared numerically ("Track 2" before
 * "Track 10", Persian digits included). Pure JVM so the shared core, the
 * file browser and the future Windows build all order identically.
 */
object NaturalText {

    /**
     * Arabic/Persian letter variants folded to the Persian forms so titles
     * typed with either keyboard sort and match together:
     * ي/ى → ی, ك → ک, ة → ه, ؤ → و, إ/أ → ا.
     */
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

    /** Sort/search key: trimmed, lower-cased, leading "the " dropped, fa-folded. */
    fun sortKey(text: String): String {
        var s = text.trim().lowercase(Locale.ROOT)
        if (s.startsWith("the ")) s = s.substring(4)
        return normalizeFa(s)
    }

    fun collator(locale: Locale): Collator =
        Collator.getInstance(locale).apply { strength = Collator.SECONDARY }

    /**
     * Compares two already-[sortKey]ed strings. Digit runs (ASCII,
     * Arabic-Indic and Extended Arabic-Indic/Persian) compare by numeric
     * value; everything else goes through [collator]. A final code-point
     * comparison keeps the order total when the collator calls two
     * different strings equal (e.g. only case differs at SECONDARY).
     */
    fun compare(a: String, b: String, collator: Collator): Int {
        if (a === b) return 0
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (isDigit(ca) && isDigit(cb)) {
                var endA = i
                while (endA < a.length && isDigit(a[endA])) endA++
                var endB = j
                while (endB < b.length && isDigit(b[endB])) endB++
                val numA = digitRun(a, i, endA)
                val numB = digitRun(b, j, endB)
                // Numeric compare without overflow: strip leading zeros,
                // longer run wins, then lexicographic on equal length.
                val sigA = numA.trimStart('0')
                val sigB = numB.trimStart('0')
                if (sigA.length != sigB.length) return sigA.length - sigB.length
                val byDigits = sigA.compareTo(sigB)
                if (byDigits != 0) return byDigits
                // Same value: fewer leading zeros first ("2" before "02"),
                // but only as a tiebreak if the rest also matches — keep
                // scanning and let the final code-point compare decide.
                i = endA
                j = endB
            } else {
                // Compare the non-digit runs through the collator so locale
                // letter order (fa vs en) decides, not code points.
                var endA = i
                while (endA < a.length && !isDigit(a[endA])) endA++
                var endB = j
                while (endB < b.length && !isDigit(b[endB])) endB++
                val byCollator = collator.compare(
                    a.substring(i, endA),
                    b.substring(j, endB),
                )
                if (byCollator != 0) return byCollator
                i = endA
                j = endB
            }
        }
        val remaining = (a.length - i) - (b.length - j)
        if (remaining != 0) return remaining
        return a.compareTo(b)
    }

    private fun isDigit(c: Char): Boolean =
        c in '0'..'9' || c in '٠'..'٩' || c in '۰'..'۹'

    /** Digit run normalized to ASCII digits. */
    private fun digitRun(s: String, from: Int, to: Int): String = buildString(to - from) {
        for (k in from until to) {
            val c = s[k]
            append(
                when {
                    c in '0'..'9' -> c
                    c in '٠'..'٩' -> '0' + (c - '٠')
                    else -> '0' + (c - '۰')
                },
            )
        }
    }
}
