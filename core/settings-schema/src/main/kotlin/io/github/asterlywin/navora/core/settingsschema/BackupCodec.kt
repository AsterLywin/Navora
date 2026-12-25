package io.github.asterlywin.navora.core.settingsschema

import io.github.asterlywin.navora.core.model.BackupBookmark
import io.github.asterlywin.navora.core.model.BackupPlaylist
import io.github.asterlywin.navora.core.model.BackupTrackData
import io.github.asterlywin.navora.core.model.BackupTrackRef
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.model.PlaylistKind

/** Why a backup/settings file was refused. The UI maps each to fa/en text. */
enum class BackupError {
    /** Not a Navora backup at all, truncated, or internally inconsistent. */
    CORRUPT,

    /** Written by a newer Navora than this one understands. */
    UNSUPPORTED_VERSION,

    /** Larger than the safety cap; refused before parsing. */
    TOO_LARGE,
}

sealed interface BackupResult<out T> {
    data class Ok<T>(val value: T) : BackupResult<T>
    data class Failed(val error: BackupError) : BackupResult<Nothing>
}

/**
 * Versioned backup file format (phase 5). Plain JSON the user can inspect,
 * with a checksum over the payload so a truncated or edited file is refused
 * before anything is applied. Parsing is strict and bounded: size, depth,
 * counts and string lengths are capped, types and ranges are checked, and
 * any violation rejects the whole file — a restore never half-applies.
 */
object BackupCodec {

    const val FORMAT_BACKUP = "navora-backup"
    const val FORMAT_SETTINGS = "navora-settings"
    const val CURRENT_VERSION = 1

    /** Refuse absurd files before parsing (a real backup is far smaller). */
    const val MAX_BYTES = 25 * 1024 * 1024
    private const val MAX_PLAYLISTS = 2_000
    private const val MAX_TRACKS_PER_PLAYLIST = 100_000
    private const val MAX_TRACK_DATA = 200_000
    private const val MAX_BOOKMARKS = 100_000
    private const val MAX_SETTINGS = 500
    private const val MAX_TOTAL_PLAYLIST_TRACKS = 500_000
    private const val MAX_STRING = 4_096

    fun encodeBackup(backup: NavoraBackup): String {
        val payload = buildString {
            append("{\"createdAtMs\":").append(backup.createdAtMs)
            append(",\"settings\":").append(encodeSettingsMap(backup.settings))
            append(",\"playlists\":[")
            backup.playlists.forEachIndexed { i, playlist ->
                if (i > 0) append(',')
                append("{\"name\":").append(jsonString(playlist.name))
                append(",\"createdAtMs\":").append(playlist.createdAtMs)
                append(",\"kind\":").append(jsonString(playlist.kind.name))
                append(",\"autoUpdate\":").append(playlist.autoUpdate)
                append(",\"rules\":")
                val rules = playlist.rules
                if (rules == null) append("null") else append(jsonString(rules))
                append(",\"tracks\":[")
                playlist.tracks.forEachIndexed { j, ref ->
                    if (j > 0) append(',')
                    append(encodeRef(ref))
                }
                append("]}")
            }
            append("],\"trackData\":[")
            backup.trackData.forEachIndexed { i, data ->
                if (i > 0) append(',')
                append("{\"ref\":").append(encodeRef(data.ref))
                append(",\"favorite\":").append(data.isFavorite)
                append(",\"rating\":").append(data.rating.coerceIn(0, 5))
                append(",\"playCount\":").append(data.playCount.coerceAtLeast(0))
                append(",\"lastPlayedAtMs\":").append(data.lastPlayedAtMs.coerceAtLeast(0L))
                append(",\"totalListenedMs\":").append(data.totalListenedMs.coerceAtLeast(0L))
                append('}')
            }
            append("],\"bookmarks\":[")
            backup.bookmarks.forEachIndexed { i, bookmark ->
                if (i > 0) append(',')
                append("{\"ref\":").append(encodeRef(bookmark.ref))
                append(",\"positionMs\":").append(bookmark.positionMs.coerceAtLeast(0L))
                append(",\"label\":").append(jsonString(bookmark.label))
                append(",\"createdAtMs\":").append(bookmark.createdAtMs)
                append(",\"auto\":").append(bookmark.isAuto)
                append('}')
            }
            append("]}")
        }
        return envelope(FORMAT_BACKUP, payload)
    }

    fun encodeSettings(settings: NavoraSettings): String =
        envelope(FORMAT_SETTINGS, encodeSettingsMap(settings.toMap()))

    fun decodeBackup(text: String): BackupResult<NavoraBackup> {
        val payload = when (val result = openEnvelope(text, FORMAT_BACKUP)) {
            is BackupResult.Ok -> result.value
            is BackupResult.Failed -> return result
        }
        return try {
            val root = payload as? Map<*, *> ?: corrupt()
            val playlistsRaw = root.list("playlists", MAX_PLAYLISTS)
            // Per-playlist caps alone allow 2000 x 100k refs; the node cap
            // bounds parsing, this bounds restore work/memory.
            var totalPlaylistTracks = 0
            val trackDataRaw = root.list("trackData", MAX_TRACK_DATA)
            val bookmarksRaw = root.list("bookmarks", MAX_BOOKMARKS)
            BackupResult.Ok(
                NavoraBackup(
                    createdAtMs = root.long("createdAtMs").coerceAtLeast(0L),
                    settings = decodeSettingsMap(root["settings"]),
                    playlists = playlistsRaw.map { item ->
                        val obj = item as? Map<*, *> ?: corrupt()
                        val kind = PlaylistKind.entries
                            .firstOrNull { it.name == obj.string("kind") } ?: corrupt()
                        BackupPlaylist(
                            name = obj.string("name").take(MAX_STRING),
                            createdAtMs = obj.long("createdAtMs").coerceAtLeast(0L),
                            kind = kind,
                            autoUpdate = obj.bool("autoUpdate"),
                            rules = obj.nullableString("rules"),
                            tracks = obj.list("tracks", MAX_TRACKS_PER_PLAYLIST)
                                .also {
                                    totalPlaylistTracks += it.size
                                    if (totalPlaylistTracks > MAX_TOTAL_PLAYLIST_TRACKS) {
                                        corrupt()
                                    }
                                }
                                .map { decodeRef(it) },
                        )
                    },
                    trackData = trackDataRaw.map { item ->
                        val obj = item as? Map<*, *> ?: corrupt()
                        BackupTrackData(
                            ref = decodeRef(obj["ref"]),
                            isFavorite = obj.bool("favorite"),
                            rating = obj.long("rating").toInt().also {
                                if (it !in 0..5) corrupt()
                            },
                            playCount = obj.long("playCount").also {
                                if (it < 0 || it > Int.MAX_VALUE) corrupt()
                            }.toInt(),
                            lastPlayedAtMs = obj.long("lastPlayedAtMs").also {
                                if (it < 0) corrupt()
                            },
                            totalListenedMs = obj.long("totalListenedMs").also {
                                if (it < 0) corrupt()
                            },
                        )
                    },
                    bookmarks = bookmarksRaw.map { item ->
                        val obj = item as? Map<*, *> ?: corrupt()
                        BackupBookmark(
                            ref = decodeRef(obj["ref"]),
                            positionMs = obj.long("positionMs").also {
                                if (it < 0) corrupt()
                            },
                            label = obj.string("label").take(120),
                            createdAtMs = obj.long("createdAtMs").coerceAtLeast(0L),
                            isAuto = obj.bool("auto"),
                        )
                    },
                ),
            )
        } catch (e: CorruptException) {
            BackupResult.Failed(BackupError.CORRUPT)
        }
    }

    fun decodeSettings(text: String): BackupResult<NavoraSettings> {
        val payload = when (val result = openEnvelope(text, FORMAT_SETTINGS)) {
            is BackupResult.Ok -> result.value
            is BackupResult.Failed -> return result
        }
        return try {
            BackupResult.Ok(NavoraSettings.fromMap(decodeSettingsMap(payload)))
        } catch (e: CorruptException) {
            BackupResult.Failed(BackupError.CORRUPT)
        }
    }

    // Envelope ---------------------------------------------------------------

    private fun envelope(format: String, payloadJson: String): String {
        // Checksum over the canonical form, matching what decode recomputes.
        val payloadHash = canonicalChecksum(JsonParser(payloadJson).parse())
        return "{\"format\":${jsonString(format)},\"version\":$CURRENT_VERSION," +
            "\"checksum\":${jsonString(payloadHash)},\"payload\":$payloadJson}"
    }

    /** Parses and verifies the envelope; returns the payload value. */
    private fun openEnvelope(text: String, expectedFormat: String): BackupResult<Any?> {
        if (text.length > MAX_BYTES) return BackupResult.Failed(BackupError.TOO_LARGE)
        val root = try {
            JsonParser(text).parse()
        } catch (e: CorruptException) {
            return BackupResult.Failed(BackupError.CORRUPT)
        }
        val obj = root as? Map<*, *> ?: return BackupResult.Failed(BackupError.CORRUPT)
        if (obj["format"] != expectedFormat) return BackupResult.Failed(BackupError.CORRUPT)
        val version = (obj["version"] as? Number)?.toLong()
            ?: return BackupResult.Failed(BackupError.CORRUPT)
        if (version > CURRENT_VERSION) {
            return BackupResult.Failed(BackupError.UNSUPPORTED_VERSION)
        }
        if (version < 1) return BackupResult.Failed(BackupError.CORRUPT)
        val payload = obj["payload"] ?: return BackupResult.Failed(BackupError.CORRUPT)
        val storedChecksum = obj["checksum"] as? String
            ?: return BackupResult.Failed(BackupError.CORRUPT)
        // Re-serialize canonically: the checksum covers the canonical form,
        // so whitespace edits are fine but content edits are caught.
        if (canonicalChecksum(payload) != storedChecksum) {
            return BackupResult.Failed(BackupError.CORRUPT)
        }
        return BackupResult.Ok(payload)
    }

    /**
     * FNV-1a 64 over the canonical payload. This detects truncation and
     * accidental edits; it is an integrity check, not a signature.
     */
    internal fun checksum(text: String): String {
        var hash = -3750763034362895579L // FNV offset basis
        for (byte in text.encodeToByteArray()) {
            hash = hash xor (byte.toLong() and 0xFF)
            hash *= 1099511628211L // FNV prime
        }
        return hash.toULong().toString(16).padStart(16, '0')
    }

    /**
     * FNV-1a over the canonical form (sorted keys, minimal numbers),
     * streamed into the hash: building the canonical string first meant
     * two extra full copies of a payload that may be 25 MB, plus a third
     * as UTF-8 bytes for the checksum. Byte-identical to hashing
     * canonical-JSON.encodeToByteArray(), so existing files still verify.
     */
    private fun canonicalChecksum(value: Any?): String {
        var hash = -3750763034362895579L // FNV offset basis
        fun feed(text: String) {
            // UTF-8 encode on the fly, matching encodeToByteArray().
            var i = 0
            while (i < text.length) {
                val ch = text[i]
                when {
                    ch.code < 0x80 -> {
                        hash = (hash xor ch.code.toLong()) * 1099511628211L
                        i++
                    }
                    ch.code < 0x800 -> {
                        hash = (hash xor (0xC0 or (ch.code shr 6)).toLong()) * 1099511628211L
                        hash = (hash xor (0x80 or (ch.code and 0x3F)).toLong()) * 1099511628211L
                        i++
                    }
                    ch.isHighSurrogate() && i + 1 < text.length &&
                        text[i + 1].isLowSurrogate() -> {
                        val cp = Character.toCodePoint(ch, text[i + 1])
                        hash = (hash xor (0xF0 or (cp shr 18)).toLong()) * 1099511628211L
                        hash = (hash xor (0x80 or ((cp shr 12) and 0x3F)).toLong()) *
                            1099511628211L
                        hash = (hash xor (0x80 or ((cp shr 6) and 0x3F)).toLong()) *
                            1099511628211L
                        hash = (hash xor (0x80 or (cp and 0x3F)).toLong()) * 1099511628211L
                        i += 2
                    }
                    ch.isSurrogate() -> {
                        // encodeToByteArray() replaces lone surrogates with
                        // U+FFFD (EF BF BD); mirror it exactly.
                        hash = (hash xor 0xEFL) * 1099511628211L
                        hash = (hash xor 0xBFL) * 1099511628211L
                        hash = (hash xor 0xBDL) * 1099511628211L
                        i++
                    }
                    else -> {
                        hash = (hash xor (0xE0 or (ch.code shr 12)).toLong()) * 1099511628211L
                        hash = (hash xor (0x80 or ((ch.code shr 6) and 0x3F)).toLong()) *
                            1099511628211L
                        hash = (hash xor (0x80 or (ch.code and 0x3F)).toLong()) * 1099511628211L
                        i++
                    }
                }
            }
        }
        fun walk(v: Any?) {
            when (v) {
                null -> feed("null")
                is Boolean -> feed(v.toString())
                is Number -> feed(v.toLong().toString())
                is String -> feed(jsonString(v))
                is List<*> -> {
                    feed("[")
                    v.forEachIndexed { index, item ->
                        if (index > 0) feed(",")
                        walk(item)
                    }
                    feed("]")
                }
                is Map<*, *> -> {
                    feed("{")
                    v.entries.sortedBy { it.key.toString() }
                        .forEachIndexed { index, (key, item) ->
                            if (index > 0) feed(",")
                            feed(jsonString(key.toString()))
                            feed(":")
                            walk(item)
                        }
                    feed("}")
                }
                else -> corrupt()
            }
        }
        walk(value)
        return hash.toULong().toString(16).padStart(16, '0')
    }

    // Pieces -----------------------------------------------------------------

    private fun encodeSettingsMap(map: Map<String, String>): String = buildString {
        append('{')
        map.entries.sortedBy { it.key }.forEachIndexed { i, (key, value) ->
            if (i > 0) append(',')
            append(jsonString(key)).append(':').append(jsonString(value))
        }
        append('}')
    }

    private fun decodeSettingsMap(raw: Any?): Map<String, String> {
        val obj = raw as? Map<*, *> ?: corrupt()
        if (obj.size > MAX_SETTINGS) corrupt()
        return obj.entries.associate { (key, value) ->
            val k = key as? String ?: corrupt()
            val v = value as? String ?: corrupt()
            if (k.length > 128 || v.length > MAX_STRING * 4) corrupt()
            k to v
        }
    }

    private fun encodeRef(ref: BackupTrackRef): String = buildString {
        append("{\"uri\":").append(jsonString(ref.uri))
        append(",\"title\":").append(jsonString(ref.title))
        append(",\"artist\":").append(jsonString(ref.artist))
        append(",\"album\":").append(jsonString(ref.album))
        append(",\"durationMs\":").append(ref.durationMs.coerceAtLeast(0L))
        append(",\"cueStartMs\":").append(ref.cueStartMs.coerceAtLeast(0L))
        append('}')
    }

    private fun decodeRef(raw: Any?): BackupTrackRef {
        val obj = raw as? Map<*, *> ?: corrupt()
        return BackupTrackRef(
            uri = obj.string("uri"),
            title = obj.string("title"),
            artist = obj.string("artist"),
            album = obj.string("album"),
            durationMs = obj.long("durationMs").also { if (it < 0) corrupt() },
            cueStartMs = obj.long("cueStartMs").also { if (it < 0) corrupt() },
        )
    }

    internal fun jsonString(value: String): String = buildString {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '' -> append("\\f")
                else -> if (ch.code < 0x20) {
                    append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    append(ch)
                }
            }
        }
        append('"')
    }

    private class CorruptException : Exception()

    private fun corrupt(): Nothing = throw CorruptException()

    private fun Map<*, *>.string(key: String): String {
        val value = this[key] as? String ?: corrupt()
        if (value.length > MAX_STRING) corrupt()
        return value
    }

    private fun Map<*, *>.nullableString(key: String): String? {
        if (!containsKey(key)) corrupt()
        val value = this[key] ?: return null
        val text = value as? String ?: corrupt()
        if (text.length > MAX_STRING) corrupt()
        return text
    }

    private fun Map<*, *>.long(key: String): Long =
        (this[key] as? Number)?.toLong() ?: corrupt()

    private fun Map<*, *>.bool(key: String): Boolean =
        this[key] as? Boolean ?: corrupt()

    private fun Map<*, *>.list(key: String, max: Int): List<*> {
        val value = this[key] as? List<*> ?: corrupt()
        if (value.size > max) corrupt()
        return value
    }

    /**
     * Minimal strict JSON parser: objects, arrays, strings, integers,
     * booleans, null. Fractions/exponents are rejected (the format has
     * none), depth and total nodes are capped, trailing content is an error.
     */
    private class JsonParser(private val text: String) {
        private var pos = 0
        private var nodes = 0

        fun parse(): Any? {
            val value = parseValue(0)
            skipWhitespace()
            if (pos != text.length) corrupt()
            return value
        }

        private fun parseValue(depth: Int): Any? {
            if (depth > 32 || ++nodes > 2_000_000) corrupt()
            skipWhitespace()
            if (pos >= text.length) corrupt()
            return when (text[pos]) {
                '{' -> parseObject(depth)
                '[' -> parseArray(depth)
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> corrupt()
            }
        }

        private fun parseObject(depth: Int): Map<String, Any?> {
            pos++ // {
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (pos >= text.length || text[pos] != '"') corrupt()
                val key = parseString()
                if (key.length > 256 || map.containsKey(key)) corrupt()
                skipWhitespace()
                if (pos >= text.length || text[pos] != ':') corrupt()
                pos++
                map[key] = parseValue(depth + 1)
                skipWhitespace()
                if (pos >= text.length) corrupt()
                when (text[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> corrupt()
                }
            }
        }

        private fun parseArray(depth: Int): List<Any?> {
            pos++ // [
            val list = mutableListOf<Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue(depth + 1))
                if (list.size > 200_000) corrupt()
                skipWhitespace()
                if (pos >= text.length) corrupt()
                when (text[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> corrupt()
                }
            }
        }

        private fun parseString(): String {
            pos++ // opening quote
            val builder = StringBuilder()
            while (true) {
                if (pos >= text.length) corrupt()
                val ch = text[pos++]
                when {
                    ch == '"' -> return builder.toString()
                    ch == '\\' -> {
                        if (pos >= text.length) corrupt()
                        when (val esc = text[pos++]) {
                            '"' -> builder.append('"')
                            '\\' -> builder.append('\\')
                            '/' -> builder.append('/')
                            'b' -> builder.append('\b')
                            'f' -> builder.append('')
                            'n' -> builder.append('\n')
                            'r' -> builder.append('\r')
                            't' -> builder.append('\t')
                            'u' -> {
                                if (pos + 4 > text.length) corrupt()
                                val code = text.substring(pos, pos + 4)
                                    .toIntOrNull(16) ?: corrupt()
                                pos += 4
                                builder.append(code.toChar())
                            }
                            else -> corrupt()
                        }
                    }
                    ch.code < 0x20 -> corrupt()
                    else -> builder.append(ch)
                }
                if (builder.length > MAX_STRING * 4) corrupt()
            }
        }

        private fun parseNumber(): Long {
            val start = pos
            if (text[pos] == '-') pos++
            if (pos >= text.length || !text[pos].isDigit()) corrupt()
            if (text[pos] == '0') {
                pos++
            } else {
                while (pos < text.length && text[pos].isDigit()) pos++
            }
            // The backup format contains integers only.
            if (pos < text.length && (text[pos] == '.' || text[pos] == 'e' || text[pos] == 'E')) {
                corrupt()
            }
            return text.substring(start, pos).toLongOrNull() ?: corrupt()
        }

        private fun parseLiteral(word: String, value: Any?): Any? {
            if (!text.startsWith(word, pos)) corrupt()
            pos += word.length
            return value
        }

        private fun skipWhitespace() {
            while (pos < text.length &&
                (text[pos] == ' ' || text[pos] == '\n' || text[pos] == '\r' || text[pos] == '\t')
            ) {
                pos++
            }
        }
    }
}
