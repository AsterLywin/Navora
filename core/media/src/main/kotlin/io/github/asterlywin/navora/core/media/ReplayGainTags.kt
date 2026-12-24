package io.github.asterlywin.navora.core.media

import java.io.InputStream

/** ReplayGain values found in a file's tags. */
data class ReplayGainTags(
    val trackGainDb: Float? = null,
    val albumGainDb: Float? = null,
    val trackPeak: Float? = null,
    val albumPeak: Float? = null,
) {
    val isEmpty: Boolean
        get() = trackGainDb == null && albumGainDb == null && trackPeak == null && albumPeak == null
}

/**
 * Minimal, defensive ReplayGain tag reader for the formats phase 1 plays:
 * ID3v2.3/2.4 `TXXX` frames (MP3), Vorbis comments (FLAC, Ogg Vorbis/Opus).
 * Full tag reading/editing is phase 4; this only reads the four ReplayGain fields.
 * Never throws on hostile input: any parse problem returns what was found so far.
 */
object ReplayGainTagsReader {

    private const val MAX_HEADER_BYTES = 2 * 1024 * 1024

    fun read(input: InputStream): ReplayGainTags {
        return try {
            val head = ByteArray(10)
            val read = readFully(input, head)
            if (read < 4) return ReplayGainTags()
            when {
                head.startsWith("ID3") -> readId3(input, head)
                head.startsWith("fLaC") -> readFlac(input)
                head.startsWith("OggS") -> readOgg(input, head)
                else -> ReplayGainTags()
            }
        } catch (e: Exception) {
            ReplayGainTags()
        }
    }

    // ID3v2 -------------------------------------------------------------------

    private fun readId3(input: InputStream, header: ByteArray): ReplayGainTags {
        val major = header[3].toInt() and 0xFF
        if (major != 3 && major != 4) return ReplayGainTags()
        val size = syncSafe(header, 6)
        if (size <= 0 || size > MAX_HEADER_BYTES) return ReplayGainTags()
        val body = ByteArray(size)
        val got = readFully(input, body)
        var trackGain: Float? = null
        var albumGain: Float? = null
        var trackPeak: Float? = null
        var albumPeak: Float? = null

        var pos = 0
        while (pos + 10 <= got) {
            val id = String(body, pos, 4, Charsets.US_ASCII)
            if (!id.all { it.isLetterOrDigit() }) break
            val frameSize = if (major == 4) syncSafe(body, pos + 4) else beInt(body, pos + 4)
            if (frameSize < 0 || frameSize > got - pos - 10) break // overflow-safe
            if (id == "TXXX" && frameSize >= 2) {
                val encoding = body[pos + 10].toInt() and 0xFF
                val payload = body.copyOfRange(pos + 11, pos + 10 + frameSize)
                val (description, value) = splitEncoded(payload, encoding)
                when (description?.lowercase()) {
                    "replaygain_track_gain" -> trackGain = parseGain(value)
                    "replaygain_album_gain" -> albumGain = parseGain(value)
                    "replaygain_track_peak" -> trackPeak = parsePeak(value)
                    "replaygain_album_peak" -> albumPeak = parsePeak(value)
                }
            }
            pos += 10 + frameSize
        }
        return ReplayGainTags(trackGain, albumGain, trackPeak, albumPeak)
    }

    /** Splits a TXXX payload into description and value for the given text encoding. */
    private fun splitEncoded(payload: ByteArray, encoding: Int): Pair<String?, String?> {
        return when (encoding) {
            0 -> { // ISO-8859-1, NUL separated
                val sep = payload.indexOf(0)
                if (sep < 0) null to null
                else String(payload, 0, sep, Charsets.ISO_8859_1) to
                    String(payload, sep + 1, payload.size - sep - 1, Charsets.ISO_8859_1)
            }
            3 -> { // UTF-8, NUL separated
                val sep = payload.indexOf(0)
                if (sep < 0) null to null
                else String(payload, 0, sep, Charsets.UTF_8) to
                    String(payload, sep + 1, payload.size - sep - 1, Charsets.UTF_8)
            }
            1, 2 -> { // UTF-16 with BOM / UTF-16BE, double-NUL separated
                var sep = -1
                var i = 0
                while (i + 1 < payload.size) {
                    if (payload[i] == 0.toByte() && payload[i + 1] == 0.toByte() && i % 2 == 0) {
                        sep = i
                        break
                    }
                    i += 2
                }
                if (sep < 0) {
                    null to null
                } else {
                    val charset = if (encoding == 1) Charsets.UTF_16 else Charsets.UTF_16BE
                    String(payload, 0, sep, charset) to
                        String(payload, sep + 2, payload.size - sep - 2, charset)
                }
            }
            else -> null to null
        }
    }

    // FLAC / Ogg Vorbis comments ----------------------------------------------

    private fun readFlac(input: InputStream): ReplayGainTags {
        // The Vorbis comment block sits near the start of a FLAC file; scan the header
        // window for its REPLAYGAIN_* keys (values must parse as plain numbers).
        val window = ByteArray(MAX_HEADER_BYTES)
        val got = readFully(input, window)
        return scanVorbisComments(window, got)
    }

    private fun readOgg(input: InputStream, head: ByteArray): ReplayGainTags {
        val window = ByteArray(MAX_HEADER_BYTES)
        head.copyInto(window)
        val got = 10 + readFully(input, window, offset = 10)
        return scanVorbisComments(window, got)
    }

    /**
     * Finds `REPLAYGAIN_*=` strings inside a Vorbis comment area. The comment format is
     * length-prefixed UTF-8 `KEY=value`; scanning for the keys is safe because values we
     * accept must parse as plain numbers.
     */
    internal fun scanVorbisComments(bytes: ByteArray, length: Int): ReplayGainTags {
        val text = String(bytes, 0, length, Charsets.ISO_8859_1)
        fun find(key: String): String? {
            val idx = text.indexOf(key, ignoreCase = true)
            if (idx < 0) return null
            val start = idx + key.length
            var end = start
            while (end < text.length && text[end] in "+-0123456789.dB ") end++
            return text.substring(start, end).trim()
        }
        return ReplayGainTags(
            trackGainDb = parseGain(find("REPLAYGAIN_TRACK_GAIN=")),
            albumGainDb = parseGain(find("REPLAYGAIN_ALBUM_GAIN=")),
            trackPeak = parsePeak(find("REPLAYGAIN_TRACK_PEAK=")),
            albumPeak = parsePeak(find("REPLAYGAIN_ALBUM_PEAK=")),
        )
    }

    // Helpers -------------------------------------------------------------------

    private fun parseGain(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().removeSuffix("dB").removeSuffix("db").trim()
        return cleaned.toFloatOrNull()?.takeIf { it.isFinite() && it in -60f..60f }
    }

    private fun parsePeak(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        return raw.trim().toFloatOrNull()?.takeIf { it.isFinite() && it > 0f && it <= 4f }
    }

    private fun ByteArray.startsWith(prefix: String): Boolean {
        if (size < prefix.length) return false
        for (i in prefix.indices) if (this[i] != prefix[i].code.toByte()) return false
        return true
    }

    private fun syncSafe(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun beInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    private fun readFully(input: InputStream, buffer: ByteArray, offset: Int = 0): Int {
        var total = 0
        while (offset + total < buffer.size) {
            val n = input.read(buffer, offset + total, buffer.size - offset - total)
            if (n <= 0) break // a stream returning 0 forever must not spin the scan
            total += n
        }
        return total
    }
}
