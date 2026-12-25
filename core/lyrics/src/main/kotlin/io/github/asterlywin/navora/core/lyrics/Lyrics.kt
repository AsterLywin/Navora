package io.github.asterlywin.navora.core.lyrics

/** One word of a synced line with its own start time (word-by-word lyrics). */
data class LyricWord(val timeMs: Long, val text: String)

/**
 * One lyric line. [timeMs] is null for plain (unsynced) lyrics. [words]
 * carries per-word timing when the source has it (enhanced LRC `<mm:ss.xx>`
 * tags or TTML word spans); empty for line-timed lyrics, where the UI
 * interpolates word highlighting across the line instead.
 */
data class LyricLine(
    val timeMs: Long?,
    val text: String,
    val words: List<LyricWord> = emptyList(),
) {
    /**
     * How many words are already sung at [positionMs]. With real word
     * timing this is exact; with line timing only, words light up evenly
     * between this line's start and [nextLineTimeMs] (or the track end).
     */
    fun sungWordCount(positionMs: Long, nextLineTimeMs: Long?): Int {
        val start = timeMs ?: return 0
        if (positionMs < start) return 0
        if (words.isNotEmpty()) {
            var count = 0
            for (word in words) {
                if (word.timeMs <= positionMs) count++ else break
            }
            return count
        }
        // Count words without split()/Regex: this runs per position tick
        // and used to compile a regex + allocate a list every call.
        var wordCount = 0
        var inWord = false
        for (ch in text) {
            if (ch.isWhitespace()) {
                inWord = false
            } else if (!inWord) {
                inWord = true
                wordCount++
            }
        }
        if (wordCount == 0) return 0
        val end = nextLineTimeMs?.takeIf { it > start } ?: return wordCount
        if (positionMs >= end) return wordCount
        val fraction = (positionMs - start).toDouble() / (end - start).toDouble()
        return (fraction * wordCount).toInt().coerceIn(0, wordCount)
    }
}

/**
 * Parsed lyrics.
 *
 * [lines] is ordered for display: synced lines sorted ascending by time
 * (stable for equal times), followed by any plain lines in file order.
 * [plainText] is the line texts joined with '\n' in that same order.
 * [isSynced] is true when at least one line carries a timestamp.
 */
data class LyricsDocument(
    val lines: List<LyricLine>,
    val plainText: String,
    val isSynced: Boolean,
) {
    /**
     * Index of the line active at [positionMs]: the last synced line whose
     * time is <= [positionMs] (so at an exact timestamp that line is active,
     * and among duplicate timestamps the last one wins). Returns -1 when the
     * document is not synced, is empty, or [positionMs] is before the first
     * synced line.
     *
     * Assumes [lines] follows the ordering produced by [LrcParser] (synced
     * lines first, ascending). Runs in O(log n) via binary search; plain
     * lines (null time) sort after every synced line.
     */
    fun activeIndex(positionMs: Long): Int {
        if (!isSynced || lines.isEmpty()) return -1
        var lo = 0
        var hi = lines.size - 1
        var result = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val time = lines[mid].timeMs
            if (time == null || time > positionMs) {
                hi = mid - 1
            } else {
                result = mid
                lo = mid + 1
            }
        }
        return result
    }
}

/**
 * LRC / plain-lyrics parser. Never throws on hostile input: oversized input
 * is truncated to a safe cap, broken lines are dropped or kept as plain text,
 * and metadata tags ([ti:], [ar:], [offset:], ...) never become lyric lines.
 *
 * Supported timestamps: [mm:ss], [mm:ss.x], [mm:ss.xx], [mm:ss.xxx] and
 * [hh:mm:ss.xx] (also with '.' or ':' before the fraction). Several
 * timestamps may prefix one line; the text is repeated at each time.
 * Minutes may exceed 59 when no hour part is present (long mixes).
 *
 * [offset:] follows the LRC convention: a positive offset makes lyrics
 * appear earlier, i.e. effective time = timestamp - offset, clamped at 0.
 * The first valid offset tag in the file wins, wherever it appears.
 */
object LrcParser {

    /** Hard cap on input size; anything beyond is ignored. */
    const val MAX_INPUT_CHARS: Int = 2_000_000

    /** Hard cap on produced lines (after multi-timestamp expansion). */
    const val MAX_LINES: Int = 20_000

    /** Hard cap on one line's text length. */
    const val MAX_LINE_CHARS: Int = 5_000

    private const val MAX_TIMESTAMPS_PER_LINE: Int = 100
    private const val MAX_WORDS_PER_LINE: Int = 200
    private const val MAX_WORD_CHARS: Int = 200
    private const val MAX_RAW_LINE_CHARS: Int = 64_000

    // [mm:ss(.ff)] or [hh:mm:ss(.ff)]
    private val timestampRegex =
        Regex("""^(?:(\d{1,2}):)?(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?$""")

    // Metadata tag content such as "ti:Title" or "offset:+250".
    private val metadataRegex = Regex("""^([A-Za-z][A-Za-z0-9_]*)\s*:(.*)$""")

    // Looks like a (broken) timestamp: only digits, ':' and '.'.
    private val timestampLikeRegex = Regex("""^[\d:.]+$""")

    fun parse(raw: String): LyricsDocument {
        if (raw.isEmpty()) return LyricsDocument(emptyList(), "", isSynced = false)

        val capped = if (raw.length > MAX_INPUT_CHARS) raw.substring(0, MAX_INPUT_CHARS) else raw
        val text = capped.removePrefix("\uFEFF")
        val rawLines = text.split('\n')

        val offsetMs = findOffset(rawLines)

        val synced = ArrayList<LyricLine>()
        val plain = ArrayList<LyricLine>()

        for (rawLine in rawLines) {
            if (synced.size + plain.size >= MAX_LINES) break
            val line = rawLine.trimEnd('\r')
            if (line.isBlank()) continue
            val bounded = if (line.length > MAX_RAW_LINE_CHARS) {
                line.substring(0, MAX_RAW_LINE_CHARS)
            } else {
                line
            }
            parseLine(bounded, offsetMs, synced, plain)
        }

        // Stable sort keeps file order among equal timestamps.
        synced.sortBy { it.timeMs }
        val lines: List<LyricLine> = synced + plain
        val plainText = lines.joinToString("\n") { it.text }
        return LyricsDocument(lines, plainText, isSynced = synced.isNotEmpty())
    }

    private fun findOffset(rawLines: List<String>): Long {
        for (rawLine in rawLines) {
            val line = rawLine.trim()
            if (!line.startsWith("[offset", ignoreCase = true)) continue
            val close = line.indexOf(']')
            if (close < 0) continue
            val content = line.substring(1, close)
            val match = metadataRegex.matchEntire(content) ?: continue
            if (!match.groupValues[1].equals("offset", ignoreCase = true)) continue
            val value = match.groupValues[2].trim().removePrefix("+")
            // Accept plain signed milliseconds only; ignore junk.
            val parsed = value.toLongOrNull() ?: continue
            // Clamp absurd offsets (±1 hour) instead of trusting them.
            return parsed.coerceIn(-3_600_000L, 3_600_000L)
        }
        return 0L
    }

    private fun parseLine(
        line: String,
        offsetMs: Long,
        synced: MutableList<LyricLine>,
        plain: MutableList<LyricLine>,
    ) {
        var rest = line.trimStart()
        val times = ArrayList<Long>()
        var sawBrokenTimestamp = false
        var sawMetadata = false

        // Consume leading [ ... ] groups.
        while (rest.startsWith("[")) {
            val close = rest.indexOf(']')
            if (close < 0) break
            val content = rest.substring(1, close).trim()

            val time = parseTimestamp(content)
            when {
                time != null -> {
                    if (times.size < MAX_TIMESTAMPS_PER_LINE) times.add(time)
                    rest = rest.substring(close + 1).trimStart()
                }
                metadataRegex.matches(content) -> {
                    sawMetadata = true
                    rest = rest.substring(close + 1).trimStart()
                }
                timestampLikeRegex.matches(content) -> {
                    // e.g. [12:99.00] or [1:2] — a broken timestamp, not text.
                    sawBrokenTimestamp = true
                    rest = rest.substring(close + 1).trimStart()
                }
                else -> break // e.g. "[Chorus] ..." — literal text.
            }
        }

        val (lyricText, words) = extractWords(rest.trim(), offsetMs)

        when {
            times.isNotEmpty() -> {
                // A timestamped empty line is kept: it marks an instrumental
                // break and must still become the active line.
                for (time in times) {
                    if (synced.size + plain.size >= MAX_LINES) break
                    val effective = (time - offsetMs).coerceAtLeast(0L)
                    // Word timing only fits the first timestamp of the line;
                    // repeated lines keep the words as plain text timing.
                    synced.add(
                        LyricLine(
                            effective,
                            lyricText,
                            if (time == times.first()) words else emptyList(),
                        ),
                    )
                }
            }
            lyricText.isEmpty() -> Unit // metadata-only / broken / blank line.
            sawBrokenTimestamp && !sawMetadata -> {
                // Text whose only timing was broken: keep the words as plain
                // lyrics rather than losing them, but only when the file is
                // otherwise unsynced is decided by the caller ordering —
                // plain lines always sort after synced ones.
                plain.add(LyricLine(null, lyricText))
            }
            else -> plain.add(LyricLine(null, lyricText))
        }
    }

    // Enhanced-LRC word tag: <mm:ss.xx>word
    private val wordTagRegex = Regex("""<(\d{1,3}:\d{2}(?:[.:]\d{1,3})?)>""")

    /**
     * Splits enhanced-LRC word tags out of a line: returns the clean text and
     * the timed words. A line without valid word tags returns its text and
     * no words. Broken tags stay literal text; word count is capped.
     */
    private fun extractWords(
        rawText: String,
        offsetMs: Long,
    ): Pair<String, List<LyricWord>> {
        if (!rawText.contains('<')) {
            return rawText.take(MAX_LINE_CHARS) to emptyList()
        }
        val matches = wordTagRegex.findAll(rawText).take(MAX_WORDS_PER_LINE + 1).toList()
        if (matches.isEmpty()) return rawText.take(MAX_LINE_CHARS) to emptyList()
        val words = ArrayList<LyricWord>()
        val clean = StringBuilder()
        var cursor = 0
        for ((index, match) in matches.withIndex()) {
            val time = parseTimestamp(match.groupValues[1]) ?: continue
            // Text before the first tag (untimed lead-in) stays in the line.
            if (index == 0 && match.range.first > 0) {
                clean.append(rawText.substring(0, match.range.first).trim()).append(' ')
            }
            val wordEnd = matches.getOrNull(index + 1)?.range?.first ?: rawText.length
            val wordText = rawText.substring(match.range.last + 1, wordEnd).trim()
            cursor = wordEnd
            if (wordText.isEmpty()) continue
            val bounded = wordText.take(MAX_WORD_CHARS)
            words.add(
                LyricWord(
                    (time - offsetMs).coerceAtLeast(0L),
                    bounded,
                ),
            )
            if (clean.isNotEmpty() && clean.last() != ' ') clean.append(' ')
            clean.append(bounded)
            if (words.size >= MAX_WORDS_PER_LINE) break
        }
        if (words.isEmpty()) return rawText.take(MAX_LINE_CHARS) to emptyList()
        words.sortBy { it.timeMs }
        return clean.toString().trim().take(MAX_LINE_CHARS) to words
    }

    /** Parses "mm:ss(.fff)" / "hh:mm:ss(.fff)" content, or null if invalid. */
    private fun parseTimestamp(content: String): Long? {
        val match = timestampRegex.matchEntire(content) ?: return null
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val minutes = match.groupValues[2].toLong()
        val seconds = match.groupValues[3].toLong()
        if (seconds > 59L) return null
        if (match.groupValues[1].isNotEmpty() && minutes > 59L) return null
        val fraction = match.groupValues[4]
        val fractionMs = when (fraction.length) {
            0 -> 0L
            1 -> fraction.toLong() * 100L
            2 -> fraction.toLong() * 10L
            else -> fraction.toLong()
        }
        return ((hours * 60L + minutes) * 60L + seconds) * 1000L + fractionMs
    }
}
