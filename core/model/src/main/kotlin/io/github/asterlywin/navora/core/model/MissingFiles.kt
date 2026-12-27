package io.github.asterlywin.navora.core.model

/**
 * Find-missing-files matching (the reference player audit §3-4), pure so it is unit
 * tested without Android: a library track whose file moved is relinked
 * to a candidate found by scanning MediaStore / SAF roots again.
 *
 * A candidate matches when the file name agrees AND the size agrees
 * (duration too, when both sides know it). Name alone never relinks a
 * track that knows its size/duration — two different rips of one song
 * share a name too easily. Ambiguity is reported, never guessed.
 */

/** One audio file found while scanning for relink targets. */
data class RelinkCandidate(
    val uri: String,
    /** File display name with extension, e.g. "Song.mp3". */
    val displayName: String,
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    /** Tag title when the scan knows it (MediaStore), else null. */
    val title: String? = null,
    /** Folder the candidate lives in, in the track row's own format. */
    val folderPath: String? = null,
    /** SAF tree root the candidate was found under; "" for MediaStore. */
    val sourceRoot: String? = null,
    /** Which scan found it; a relinked row adopts this source. */
    val origin: TrackSource = TrackSource.MEDIASTORE,
)

sealed interface MissingMatch {
    data class Found(val candidate: RelinkCandidate) : MissingMatch
    /** More than one equally good candidate: the user must decide, we don't. */
    data class Ambiguous(val count: Int) : MissingMatch
    data object None : MissingMatch
}

/** Local files only: network/radio tracks have nothing on disk to find. */
fun isLocalTrack(track: Track): Boolean = when (track.source) {
    TrackSource.MEDIASTORE, TrackSource.SAF, TrackSource.EXTERNAL -> true
    TrackSource.NETWORK, TrackSource.RADIO -> false
}

/**
 * The file name a track's URI still remembers, when it remembers one:
 * SAF document URIs and external file URIs carry the real name,
 * MediaStore URIs end in a numeric id and return null here (those tracks
 * match by title + size + duration instead).
 */
fun trackUriFileName(track: Track): String? {
    val decoded = percentDecode(track.uri.substringBefore('?').substringBefore('#'))
    val tail = decoded.substringAfterLast('/').substringAfterLast(':')
    val extension = tail.substringAfterLast('.', "")
    if (extension.isEmpty() || extension.length > 5) return null
    if (!extension.all { it.isLetterOrDigit() }) return null
    if (tail.substringBeforeLast('.').isBlank()) return null
    return tail
}

fun matchMissingTrack(track: Track, candidates: List<RelinkCandidate>): MissingMatch {
    val names = trackMatchNames(track)
    if (names.isEmpty()) return MissingMatch.None
    val matches = candidates
        .filter { it.uri != track.uri }
        .distinctBy { it.uri }
        .filter { candidate ->
            candidateNames(candidate).any { it in names } &&
                evidenceAgrees(track, candidate)
        }
    return when (matches.size) {
        0 -> MissingMatch.None
        1 -> MissingMatch.Found(matches.single())
        else -> MissingMatch.Ambiguous(matches.size)
    }
}

/**
 * Size/duration agreement with honest unknowns: a known value that
 * disagrees rejects the candidate; at least one of size/duration must
 * actually verify when the track knows either (name-only relink is only
 * for tracks that know neither, and even then uniqueness is required).
 */
private fun evidenceAgrees(track: Track, candidate: RelinkCandidate): Boolean {
    val sizeVerified = track.sizeBytes > 0 && candidate.sizeBytes > 0 &&
        track.sizeBytes == candidate.sizeBytes
    if (track.sizeBytes > 0 && candidate.sizeBytes > 0 && !sizeVerified) return false
    val durationVerified = track.durationMs > 0 && candidate.durationMs > 0 &&
        kotlin.math.abs(track.durationMs - candidate.durationMs) <= DURATION_TOLERANCE_MS
    if (track.durationMs > 0 && candidate.durationMs > 0 && !durationVerified) {
        return false
    }
    if (sizeVerified || durationVerified) return true
    return track.sizeBytes <= 0 && track.durationMs <= 0
}

/** Names a track can be recognized by: URI file name, its base, and the title. */
private fun trackMatchNames(track: Track): Set<String> {
    val names = mutableSetOf<String>()
    trackUriFileName(track)?.let { fileName ->
        names += normalizeName(fileName)
        names += normalizeName(fileName.substringBeforeLast('.'))
    }
    if (track.title.isNotBlank()) names += normalizeName(track.title)
    return names
}

private fun candidateNames(candidate: RelinkCandidate): Set<String> {
    val names = mutableSetOf<String>()
    if (candidate.displayName.isNotBlank()) {
        names += normalizeName(candidate.displayName)
        names += normalizeName(candidate.displayName.substringBeforeLast('.'))
    }
    candidate.title?.takeIf { it.isNotBlank() }?.let { names += normalizeName(it) }
    return names
}

/** Case/space/Persian-letter folded comparison key (same folds as sorting). */
private fun normalizeName(value: String): String =
    NaturalText.sortKey(value.trim()).lowercase()
        .replace(WHITESPACE, " ")

private val WHITESPACE = Regex("\\s+")

/** MediaStore durations of the same file can differ by container rounding. */
private const val DURATION_TOLERANCE_MS = 3_000L

/** Minimal UTF-8 percent-decoding for URI tails (no Android Uri in the model). */
private fun percentDecode(value: String): String {
    if ('%' !in value) return value
    val bytes = java.io.ByteArrayOutputStream(value.length)
    var index = 0
    while (index < value.length) {
        val char = value[index]
        if (char == '%' && index + 2 < value.length) {
            val hex = value.substring(index + 1, index + 3).toIntOrNull(16)
            if (hex != null) {
                bytes.write(hex)
                index += 3
                continue
            }
        }
        bytes.write(char.toString().toByteArray(Charsets.UTF_8))
        index++
    }
    return String(bytes.toByteArray(), Charsets.UTF_8)
}
