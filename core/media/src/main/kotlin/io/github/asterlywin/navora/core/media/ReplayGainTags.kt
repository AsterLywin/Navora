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

    private const val MAX_HEADER_BYTES = 16 * 1024 * 1024
    private const val MAX_TXXX_BYTES = 64 * 1024
    private const val MAX_COMMENT_BYTES = 1024 * 1024
    private const val MAX_OGG_WINDOW_BYTES = 512 * 1024

    fun read(input: InputStream): ReplayGainTags {
        return try {
            val magic = ByteArray(4)
            if (readFully(input, magic) < 4) return ReplayGainTags()
            when {
                magic.startsWith("ID3") -> {
                    val head = ByteArray(10)
                    magic.copyInto(head)
                    if (readFully(input, head, offset = 4) < 6) {
                        ReplayGainTags()
                    } else {
                        readId3(input, head)
                    }
                }
                magic.startsWith("fLaC") -> readFlac(input)
                magic.startsWith("OggS") -> readOgg(input, magic)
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
        var trackGain: Float? = null
        var albumGain: Float? = null
        var trackPeak: Float? = null
        var albumPeak: Float? = null

        // Stream the frames: non-TXXX payloads (embedded artwork is usually
        // the bulk of the tag) are skipped, never loaded into memory. This
        // runs once per file during a library scan.
        var remaining = size
        var frames = 0
        val frameHeader = ByteArray(10)
        while (remaining >= 10 && frames < 10_000) {
            if (readFully(input, frameHeader) < 10) break
            remaining -= 10
            frames++
            val id = String(frameHeader, 0, 4, Charsets.US_ASCII)
            if (!id.all { it.isLetterOrDigit() }) break
            val frameSize = if (major == 4) syncSafe(frameHeader, 4) else beInt(frameHeader, 4)
            if (frameSize < 0 || frameSize > remaining) break // overflow-safe
            remaining -= frameSize
            if (id == "TXXX" && frameSize in 2..MAX_TXXX_BYTES) {
                val payload = ByteArray(frameSize)
                if (readFully(input, payload) < frameSize) break
                val encoding = payload[0].toInt() and 0xFF
                val (description, value) = splitEncoded(
                    payload.copyOfRange(1, payload.size), encoding,
                )
                when (description?.lowercase()) {
                    "replaygain_track_gain" -> trackGain = parseGain(value)
                    "replaygain_album_gain" -> albumGain = parseGain(value)
                    "replaygain_track_peak" -> trackPeak = parsePeak(value)
                    "replaygain_album_peak" -> albumPeak = parsePeak(value)
                }
                if (trackGain != null && albumGain != null &&
                    trackPeak != null && albumPeak != null
                ) {
                    break
                }
            } else if (!skipFully(input, frameSize.toLong())) {
                break
            }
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
        // Walk the metadata blocks and read only the Vorbis comment block
        // (type 4). The old code loaded a flat 2 MB window per file, so a
        // FLAC library scan read ~2 MB x track count of mostly artwork.
        val blockHeader = ByteArray(4)
        var blocks = 0
        while (blocks < 64) {
            if (readFully(input, blockHeader) < 4) return ReplayGainTags()
            blocks++
            val last = blockHeader[0].toInt() and 0x80 != 0
            val type = blockHeader[0].toInt() and 0x7F
            val length = ((blockHeader[1].toInt() and 0xFF) shl 16) or
                ((blockHeader[2].toInt() and 0xFF) shl 8) or
                (blockHeader[3].toInt() and 0xFF)
            if (type == 4) {
                val toRead = minOf(length, MAX_COMMENT_BYTES)
                val window = ByteArray(toRead)
                val got = readFully(input, window)
                return scanVorbisComments(window, got)
            }
            if (last || !skipFully(input, length.toLong())) return ReplayGainTags()
        }
        return ReplayGainTags()
    }

    private fun readOgg(input: InputStream, head: ByteArray): ReplayGainTags {
        val window = ByteArray(MAX_OGG_WINDOW_BYTES)
        head.copyInto(window)
        val got = head.size + readFully(input, window, offset = head.size)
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

    private fun skipFully(input: InputStream, count: Long): Boolean {
        var remaining = count
        val scratch = ByteArray(8 * 1024)
        while (remaining > 0) {
            val skipped = try {
                input.skip(remaining)
            } catch (e: Exception) {
                0L
            }
            if (skipped > 0) {
                remaining -= skipped
                continue
            }
            val read = input.read(scratch, 0, minOf(scratch.size.toLong(), remaining).toInt())
            if (read <= 0) return false
            remaining -= read
        }
        return true
    }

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
