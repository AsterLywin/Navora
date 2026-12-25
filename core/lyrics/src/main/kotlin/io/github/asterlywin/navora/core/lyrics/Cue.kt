package io.github.asterlywin.navora.core.lyrics

/**
 * One CUE track. [startMs] is the INDEX 01 position. [pregapMs] is the
 * pregap *duration* (from a PREGAP command, or INDEX 01 − INDEX 00 when both
 * indexes are present), or null when the sheet declares no pregap.
 * [performer] falls back to the sheet performer when the track has none.
 */
data class CueTrack(
    val number: Int,
    val title: String,
    val performer: String,
    val startMs: Long,
    val pregapMs: Long? = null,
)

/** A parsed CUE sheet for a single audio file. */
data class CueSheet(
    val title: String,
    val performer: String,
    val fileName: String,
    val tracks: List<CueTrack>,
)

/**
 * CUE sheet parser. Never throws on hostile input.
 *
 * Multi-FILE policy (documented choice): only the tracks of the *first*
 * valid FILE are returned; everything from a second FILE command onward is
 * ignored. A CUE sheet describes one album image in Navora's model, and
 * silently merging tracks that point into different audio files would
 * produce wrong seek positions — so extra files are dropped, not merged,
 * and the sheet as a whole is not rejected either.
 *
 * Broken input is sanitized, not trusted: tracks without a valid INDEX 01,
 * duplicate track numbers (first one wins), non-AUDIO tracks, invalid
 * mm:ss:ff times (ss >= 60 or ff >= 75) and tracks before any FILE are
 * dropped. Returns null when there is no valid FILE or no valid track.
 */
object CueParser {

    const val MAX_INPUT_CHARS: Int = 1_000_000
    const val MAX_TRACKS: Int = 999
    const val MAX_FIELD_CHARS: Int = 1_000
    private const val MAX_LINE_CHARS: Int = 8_192

    // mm:ss:ff — ff is CD frames, 75 per second.
    private val timeRegex = Regex("""^(\d{1,6}):(\d{2}):(\d{2})$""")
    private val WHITESPACE = Regex("""\s+""")

    private class TrackBuilder(val number: Int) {
        var title: String = ""
        var performer: String = ""
        var index00Ms: Long? = null
        var index01Ms: Long? = null
        var pregapMs: Long? = null
    }

    fun parse(raw: String): CueSheet? {
        if (raw.isBlank()) return null
        val capped = if (raw.length > MAX_INPUT_CHARS) raw.substring(0, MAX_INPUT_CHARS) else raw
        val text = capped.removePrefix("\uFEFF")

        var sheetTitle = ""
        var sheetPerformer = ""
        var fileName: String? = null
        val tracks = ArrayList<TrackBuilder>()
        val seenNumbers = HashSet<Int>()
        var current: TrackBuilder? = null
        var skippingTrack = false

        for (rawLine in text.split('\n')) {
            if (rawLine.length > MAX_LINE_CHARS) continue
            val line = rawLine.trimEnd('\r').trim()
            if (line.isEmpty()) continue

            val commandEnd = line.indexOfFirst { it == ' ' || it == '\t' }
            val command = (if (commandEnd < 0) line else line.substring(0, commandEnd))
                .uppercase()
            val argument = if (commandEnd < 0) "" else line.substring(commandEnd + 1).trim()

            when (command) {
                "REM" -> Unit // comments / REM DATE, REM GENRE, ... ignored.
                "FILE" -> {
                    if (fileName != null) {
                        // Second FILE: stop — only first file's tracks count.
                        break
                    }
                    val name = parseFileName(argument)
                    if (name.isNotEmpty()) {
                        fileName = name
                        current = null
                        skippingTrack = false
                    }
                    // A malformed FILE (no name) does not count as the first
                    // file; a later valid FILE may still start the sheet.
                }
                "TRACK" -> {
                    current = null
                    skippingTrack = true
                    if (fileName == null) continue // tracks before FILE: drop.
                    if (tracks.size >= MAX_TRACKS) continue
                    val parts = argument.split(WHITESPACE).filter { it.isNotEmpty() }
                    val number = parts.getOrNull(0)?.toIntOrNull() ?: continue
                    val type = parts.getOrNull(1)?.uppercase()
                    if (number !in 1..MAX_TRACKS) continue
                    if (type != null && type != "AUDIO") continue
                    if (!seenNumbers.add(number)) continue // duplicate: first wins.
                    val builder = TrackBuilder(number)
                    tracks.add(builder)
                    current = builder
                    skippingTrack = false
                }
                "TITLE" -> {
                    val value = parseValue(argument)
                    when {
                        skippingTrack -> Unit
                        current != null -> current.title = value
                        fileName == null -> sheetTitle = value
                        else -> if (sheetTitle.isEmpty()) sheetTitle = value
                    }
                }
                "PERFORMER" -> {
                    val value = parseValue(argument)
                    when {
                        skippingTrack -> Unit
                        current != null -> current.performer = value
                        fileName == null -> sheetPerformer = value
                        else -> if (sheetPerformer.isEmpty()) sheetPerformer = value
                    }
                }
                "INDEX" -> {
                    val track = current ?: continue
                    val parts = argument.split(WHITESPACE).filter { it.isNotEmpty() }
                    if (parts.size < 2) continue
                    val indexNumber = parts[0].toIntOrNull() ?: continue
                    val timeMs = parseCueTime(parts[1]) ?: continue
                    when (indexNumber) {
                        0 -> if (track.index00Ms == null) track.index00Ms = timeMs
                        1 -> if (track.index01Ms == null) track.index01Ms = timeMs
                        else -> Unit
                    }
                }
                "PREGAP" -> {
                    val track = current ?: continue
                    val timeMs = parseCueTime(argument.substringBefore(' ').trim())
                    if (timeMs != null && track.pregapMs == null) track.pregapMs = timeMs
                }
                else -> Unit // CATALOG, ISRC, FLAGS, SONGWRITER, POSTGAP, ...
            }
        }

        val validFileName = fileName ?: return null
        val resultTracks = tracks.mapNotNull { builder ->
            val start = builder.index01Ms ?: return@mapNotNull null
            val pregap = builder.pregapMs
                ?: builder.index00Ms?.let { index00 ->
                    (start - index00).takeIf { it > 0L }
                }
            CueTrack(
                number = builder.number,
                title = builder.title,
                performer = builder.performer.ifEmpty { sheetPerformer },
                startMs = start,
                pregapMs = pregap,
            )
        }
        if (resultTracks.isEmpty()) return null
        return CueSheet(
            title = sheetTitle,
            performer = sheetPerformer,
            fileName = validFileName,
            tracks = resultTracks,
        )
    }

    /** "name.ext" WAVE / 'name.ext' WAVE / name.ext WAVE -> name.ext */
    private fun parseFileName(argument: String): String {
        if (argument.isEmpty()) return ""
        val first = argument[0]
        if (first == '"' || first == '\'') {
            val close = argument.indexOf(first, startIndex = 1)
            if (close > 1) return sanitize(argument.substring(1, close))
            if (close == 1) return ""
            // Unterminated quote: take the rest as the name.
            return sanitize(argument.substring(1))
        }
        return sanitize(argument.substringBefore(' ').substringBefore('\t'))
    }

    /** Quoted ("..." with \" or "" escapes) or bare rest-of-line value. */
    private fun parseValue(argument: String): String {
        if (argument.isEmpty()) return ""
        if (argument[0] != '"') return sanitize(argument)
        val out = StringBuilder()
        var i = 1
        while (i < argument.length) {
            val c = argument[i]
            when {
                c == '\\' && i + 1 < argument.length && argument[i + 1] == '"' -> {
                    out.append('"')
                    i += 2
                }
                c == '"' && i + 1 < argument.length && argument[i + 1] == '"' -> {
                    out.append('"')
                    i += 2
                }
                c == '"' -> return sanitize(out.toString())
                else -> {
                    if (out.length < MAX_FIELD_CHARS) out.append(c)
                    i++
                }
            }
        }
        return sanitize(out.toString()) // unterminated quote: keep what we have.
    }

    private fun sanitize(value: String): String =
        value.filter { it >= ' ' || it == '\t' }
            .trim()
            .take(MAX_FIELD_CHARS)

    /** mm:ss:ff (75 frames/second) -> milliseconds, or null if invalid. */
    private fun parseCueTime(value: String): Long? {
        val match = timeRegex.matchEntire(value) ?: return null
        val minutes = match.groupValues[1].toLong()
        val seconds = match.groupValues[2].toLong()
        val frames = match.groupValues[3].toLong()
        if (seconds > 59L || frames > 74L) return null
        return (minutes * 60L + seconds) * 1000L + frames * 1000L / 75L
    }
}
