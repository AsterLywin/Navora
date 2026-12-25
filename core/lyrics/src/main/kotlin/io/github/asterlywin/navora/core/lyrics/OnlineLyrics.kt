package io.github.asterlywin.navora.core.lyrics

import io.github.asterlywin.navora.core.json.BoundedJson
import io.github.asterlywin.navora.core.json.asJsonArray
import io.github.asterlywin.navora.core.json.asJsonObject
import io.github.asterlywin.navora.core.json.jsonBoolean
import io.github.asterlywin.navora.core.json.jsonDouble
import io.github.asterlywin.navora.core.json.jsonLong
import io.github.asterlywin.navora.core.json.jsonString

/**
 * Online lyrics (phase 7): LRCLIB candidates, precise matching that rejects
 * the wrong song, and TTML word timing. Pure Kotlin; the HTTP client and
 * cache live in the app layer. Matching ideas (duration + normalized
 * title/artist/album, never attach a doubtful result) follow Podium's
 * core/lyrics approach, adapted under GPL-3.0 (see NOTICE).
 */

/** What we know about the local track we want lyrics for. */
data class LyricsQuery(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
)

/** One LRCLIB result. [syncedLyrics] is LRC text, [plainLyrics] plain text. */
data class OnlineLyricsCandidate(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSec: Double,
    val instrumental: Boolean,
    val plainLyrics: String?,
    val syncedLyrics: String?,
) {
    val hasLyrics: Boolean
        get() = !syncedLyrics.isNullOrBlank() || !plainLyrics.isNullOrBlank()

    /** Parsed document: synced (with word timing when present) preferred. */
    fun document(): LyricsDocument? {
        val synced = syncedLyrics?.takeIf { it.isNotBlank() }
        if (synced != null) {
            val doc = LrcParser.parse(synced)
            if (doc.lines.isNotEmpty()) return doc
        }
        val plain = plainLyrics?.takeIf { it.isNotBlank() } ?: return null
        return LrcParser.parse(plain).takeIf { it.lines.isNotEmpty() }
    }
}

object LrclibCodec {

    const val MAX_CANDIDATES: Int = 50
    private const val MAX_FIELD_CHARS: Int = 512
    private const val MAX_LYRICS_CHARS: Int = 1_000_000

    /** Parses one LRCLIB track object (the /api/get response). Null = refuse. */
    fun parseTrack(json: String): OnlineLyricsCandidate? {
        val root = when (val result = BoundedJson.parse(json)) {
            is BoundedJson.Result.Ok -> result.value.asJsonObject()
            else -> null
        } ?: return null
        return candidate(root)
    }

    /** Parses the /api/search array. Bad entries are skipped, never fatal. */
    fun parseSearch(json: String): List<OnlineLyricsCandidate> {
        val root = when (val result = BoundedJson.parse(json)) {
            is BoundedJson.Result.Ok -> result.value.asJsonArray()
            else -> null
        } ?: return emptyList()
        return root.take(MAX_CANDIDATES).mapNotNull { it.asJsonObject()?.let(::candidate) }
    }

    private fun candidate(obj: Map<String, Any?>): OnlineLyricsCandidate? {
        val title = obj.jsonString("trackName")?.trim()?.take(MAX_FIELD_CHARS)
            ?.takeIf { it.isNotEmpty() } ?: return null
        val artist = obj.jsonString("artistName")?.trim()?.take(MAX_FIELD_CHARS) ?: ""
        val album = obj.jsonString("albumName")?.trim()?.take(MAX_FIELD_CHARS) ?: ""
        val duration = obj.jsonDouble("duration")?.takeIf { it in 0.0..86_400.0 } ?: 0.0
        fun lyrics(key: String): String? = obj.jsonString(key)
            ?.takeIf { it.length <= MAX_LYRICS_CHARS }
            ?.takeIf { it.isNotBlank() }
        return OnlineLyricsCandidate(
            id = obj.jsonLong("id") ?: 0L,
            trackName = title,
            artistName = artist,
            albumName = album,
            durationSec = duration,
            instrumental = obj.jsonBoolean("instrumental") ?: false,
            plainLyrics = lyrics("plainLyrics"),
            syncedLyrics = lyrics("syncedLyrics"),
        )
    }
}

/**
 * Precise matching: a candidate is accepted only when title and artist match
 * (after normalization) and the duration is close. Anything doubtful is
 * rejected so wrong lyrics never stick to a song; the user can still pick a
 * candidate by hand from search results.
 */
object LyricsMatcher {

    /** Duration may differ by at most this (intro/outro trims, rounding). */
    const val MAX_DURATION_DIFF_SEC: Double = 12.0

    /** Score at/above which an automatic match is trusted. */
    const val ACCEPT_SCORE: Int = 80

    /**
     * Normalizes for comparison: lowercase, Arabic ي/ك folded to Persian,
     * diacritics and punctuation removed, featuring/remaster noise stripped,
     * whitespace collapsed.
     */
    fun normalize(raw: String): String {
        var text = raw.lowercase()
            .replace('ي', 'ی')
            .replace('ك', 'ک')
            .replace('ة', 'ه')
            .replace('\u200C', ' ')
        // Drop bracketed noise: (feat. X), [remastered], (live), ...
        text = text.replace(Regex("""[\(\[][^\)\]]*[\)\]]"""), " ")
        text = text.replace(
            Regex("""\b(feat|ft|featuring|remaster(ed)?|live|acoustic|version|edit|mix)\b.*$"""),
            " ",
        )
        val builder = StringBuilder()
        for (ch in text) {
            when {
                ch.isLetterOrDigit() -> builder.append(ch)
                ch.isWhitespace() -> builder.append(' ')
                // Arabic/Persian diacritics and tatweel vanish.
                ch in '\u064B'..'\u065F' || ch == '\u0640' || ch == '\u0670' -> Unit
                else -> builder.append(' ')
            }
        }
        return builder.toString().replace(Regex("""\s+"""), " ").trim()
    }

    /**
     * 0..100. Title exact = 40, artist exact = 35, album exact = 10,
     * duration within 2s = 15 (scaled down to 0 at [MAX_DURATION_DIFF_SEC]).
     * A hard mismatch of title or artist, or a far duration, scores low
     * enough to never be auto-accepted.
     */
    fun score(query: LyricsQuery, candidate: OnlineLyricsCandidate): Int {
        if (candidate.instrumental || !candidate.hasLyrics) return 0
        val titleQ = normalize(query.title)
        val titleC = normalize(candidate.trackName)
        if (titleQ.isEmpty() || titleC.isEmpty()) return 0
        var score = 0
        score += when {
            titleQ == titleC -> 40
            titleC.startsWith(titleQ) || titleQ.startsWith(titleC) -> 28
            else -> return 0 // different song title: never attach
        }
        val artistQ = normalize(query.artist)
        val artistC = normalize(candidate.artistName)
        score += when {
            artistQ.isEmpty() || artistC.isEmpty() -> 10 // unknown: weak evidence
            artistQ == artistC -> 35
            artistC.contains(artistQ) || artistQ.contains(artistC) -> 24
            else -> return 0 // same title, different artist: wrong song
        }
        val albumQ = normalize(query.album)
        val albumC = normalize(candidate.albumName)
        if (albumQ.isNotEmpty() && albumQ == albumC) score += 10
        val querySec = query.durationMs / 1000.0
        if (querySec > 0 && candidate.durationSec > 0) {
            val diff = kotlin.math.abs(querySec - candidate.durationSec)
            if (diff > MAX_DURATION_DIFF_SEC) return 0 // different recording
            score += (15.0 * (1.0 - diff / MAX_DURATION_DIFF_SEC)).toInt()
        } else {
            score += 5
        }
        return score.coerceAtMost(100)
    }

    /** Best candidate at/above [ACCEPT_SCORE], or null (reject, don't guess). */
    fun bestMatch(
        query: LyricsQuery,
        candidates: List<OnlineLyricsCandidate>,
    ): OnlineLyricsCandidate? = candidates
        .map { it to score(query, it) }
        .filter { it.second >= ACCEPT_SCORE }
        .maxByOrNull { it.second }
        ?.first
}

/**
 * TTML word-timed lyrics (the format word-by-word providers use). Bounded
 * hand parser: no XML engine, no entity expansion — DOCTYPE is refused
 * outright, tags/attributes are scanned with caps, hostile input yields an
 * empty document instead of a crash.
 */
object TtmlParser {

    const val MAX_INPUT_CHARS: Int = 2_000_000
    private const val MAX_LINES: Int = 20_000
    private const val MAX_WORDS_PER_LINE: Int = 200

    private val paragraphRegex = Regex(
        """<p\b[^>]*\bbegin="([^"]+)"[^>]*>(.*?)</p>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val spanRegex = Regex(
        """<span\b[^>]*\bbegin="([^"]+)"[^>]*>(.*?)</span>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val tagRegex = Regex("""<[^>]+>""")

    fun parse(raw: String): LyricsDocument {
        if (raw.length > MAX_INPUT_CHARS || raw.contains("<!DOCTYPE", ignoreCase = true)) {
            return LyricsDocument(emptyList(), "", isSynced = false)
        }
        val lines = ArrayList<LyricLine>()
        for (match in paragraphRegex.findAll(raw)) {
            if (lines.size >= MAX_LINES) break
            val lineTime = parseTime(match.groupValues[1]) ?: continue
            val inner = match.groupValues[2]
            val words = ArrayList<LyricWord>()
            for (span in spanRegex.findAll(inner)) {
                if (words.size >= MAX_WORDS_PER_LINE) break
                val wordTime = parseTime(span.groupValues[1]) ?: continue
                val wordText = decodeEntities(tagRegex.replace(span.groupValues[2], ""))
                    .trim().take(200)
                if (wordText.isNotEmpty()) words.add(LyricWord(wordTime, wordText))
            }
            val text = if (words.isNotEmpty()) {
                words.joinToString(" ") { it.text }
            } else {
                decodeEntities(tagRegex.replace(inner, "")).replace(Regex("""\s+"""), " ")
                    .trim().take(5_000)
            }
            if (text.isEmpty()) continue
            words.sortBy { it.timeMs }
            lines.add(LyricLine(lineTime, text, words))
        }
        lines.sortBy { it.timeMs }
        return LyricsDocument(
            lines,
            lines.joinToString("\n") { it.text },
            isSynced = lines.isNotEmpty(),
        )
    }

    /** TTML time: "mm:ss.fff", "hh:mm:ss.fff" or offset "12.5s" / "500ms". */
    internal fun parseTime(raw: String): Long? {
        val text = raw.trim()
        if (text.isEmpty() || text.length > 32) return null
        if (text.endsWith("ms")) {
            return text.dropLast(2).toDoubleOrNull()
                ?.takeIf { it.isFinite() && it >= 0 }?.toLong()
        }
        if (text.endsWith("s")) {
            return text.dropLast(1).toDoubleOrNull()
                ?.takeIf { it.isFinite() && it >= 0 }?.let { (it * 1000).toLong() }
        }
        val parts = text.split(":")
        if (parts.size !in 2..3) return null
        val seconds = parts.last().toDoubleOrNull()
            ?.takeIf { it.isFinite() && it in 0.0..60.0 } ?: return null
        var total = seconds
        var multiplier = 60.0
        for (index in parts.size - 2 downTo 0) {
            val value = parts[index].toLongOrNull()?.takeIf { it in 0..10_000 } ?: return null
            total += value * multiplier
            multiplier *= 60.0
        }
        return (total * 1000).toLong()
    }

    private fun decodeEntities(raw: String): String = raw
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&amp;", "&")
}

enum class OnlineLyricsError { OFFLINE, NOT_FOUND, RATE_LIMITED, SERVER, BAD_RESPONSE }

sealed interface OnlineLyricsResult {
    data class Found(
        val document: LyricsDocument,
        val candidate: OnlineLyricsCandidate,
        val fromCache: Boolean,
    ) : OnlineLyricsResult

    /** No precise match; [candidates] are for the user to pick by hand. */
    data class Choose(val candidates: List<OnlineLyricsCandidate>) : OnlineLyricsResult

    data class Failed(val error: OnlineLyricsError) : OnlineLyricsResult
}
