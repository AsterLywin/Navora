package io.github.asterlywin.navora.desktop

import io.github.asterlywin.navora.core.dspmath.ReplayGainMath
import java.io.File
import java.io.RandomAccessFile

/**
 * Pure-Kotlin desktop tag + duration reader (bounded, never throws).
 *
 * Why not `core:media`? That module is an Android library (MediaStore,
 * androidx) — the desktop JVM cannot depend on it. So the header formats
 * are parsed here directly, bounded like the Android reader:
 * MP3 (ID3v2.3/2.4 incl. TXXX ReplayGain + USLT lyrics + TLEN, ID3v1),
 * FLAC (STREAMINFO duration + Vorbis comment), OGG Vorbis/Opus (comment
 * packet + last-page granule duration), M4A/MP4 (mvhd duration + ilst
 * atoms incl. `----` ReplayGain), WAV (fmt/data + LIST INFO), AIFF
 * (COMM/SSND + NAME/AUTH), AU (header). Playback support is unchanged
 * (Formats.kt): reading a FLAC tag does not claim FLAC decoding.
 */
object TagReader {

    data class Tags(
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val albumArtist: String? = null,
        val genre: String? = null,
        val year: Int = 0,
        val trackNumber: Int = 0,
        val discNumber: Int = 0,
        val durationMs: Long = 0L,
        val replayGainTrackDb: Float? = null,
        val replayGainAlbumDb: Float? = null,
        val replayGainTrackPeak: Float? = null,
        val replayGainAlbumPeak: Float? = null,
        /** Embedded lyrics text (USLT / LYRICS / ©lyr), capped. */
        val lyrics: String? = null,
    ) {
        val isEmpty: Boolean
            get() = title == null && artist == null && album == null &&
                durationMs == 0L && replayGainTrackDb == null && lyrics == null
    }

    val EMPTY = Tags()

    private const val MAX_TAG_BYTES = 4 * 1024 * 1024
    private const val MAX_TEXT_CHARS = 512
    private const val MAX_LYRICS_CHARS = 100_000
    private const val MAX_SCAN_BYTES = 1024 * 1024

    fun read(file: File): Tags = runCatching { readUnsafe(file) }.getOrDefault(EMPTY)

    private fun readUnsafe(file: File): Tags {
        if (!file.isFile || file.length() < 12) return EMPTY
        return when (Formats.extensionOf(file)) {
            "mp3" -> readMp3(file)
            "flac", "fla" -> readFlac(file)
            "ogg", "oga", "opus" -> readOgg(file)
            "m4a", "m4b", "mp4", "aac" -> readMp4(file)
            "wav", "wave" -> readWav(file)
            "aiff", "aif" -> readAiff(file)
            "au", "snd" -> readAu(file)
            else -> EMPTY
        }
    }

    /** Duration from headers only (no decode); 0 = honestly unknown. */
    fun probeDurationMs(file: File): Long = read(file).durationMs

    // ------------------------------------------------------------- MP3

    private fun readMp3(file: File): Tags {
        RandomAccessFile(file, "r").use { raf ->
            var tags = EMPTY
            var audioStart = 0L
            val head = ByteArray(10)
            raf.readFully(head)
            if (head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() &&
                head[2] == '3'.code.toByte()
            ) {
                val major = head[3].toInt() and 0xFF
                val size = synchsafe(head, 6)
                audioStart = 10L + size
                if (size in 1..MAX_TAG_BYTES && (major == 3 || major == 4)) {
                    val body = ByteArray(size)
                    raf.readFully(body)
                    tags = parseId3Frames(body, major)
                }
            } else if (raf.length() >= 128) {
                raf.seek(raf.length() - 128)
                val tail = ByteArray(128)
                raf.readFully(tail)
                if (tail[0] == 'T'.code.toByte() && tail[1] == 'A'.code.toByte() &&
                    tail[2] == 'G'.code.toByte()
                ) {
                    fun field(from: Int, len: Int) =
                        String(tail, from, len, Charsets.ISO_8859_1)
                            .trim('\u0000', ' ').take(MAX_TEXT_CHARS).ifEmpty { null }
                    tags = Tags(
                        title = field(3, 30), artist = field(33, 30),
                        album = field(63, 30),
                        year = field(93, 4)?.toIntOrNull() ?: 0,
                    )
                }
            }
            if (tags.durationMs <= 0) {
                val estimated = mp3DurationFromFrame(raf, audioStart, file.length())
                if (estimated > 0) tags = tags.copy(durationMs = estimated)
            }
            return tags
        }
    }

    /**
     * First MPEG frame header -> bitrate -> duration estimate from file
     * size. Exact for CBR; an estimate for VBR without Xing (TLEN wins
     * when present). Bounded scan for the sync word.
     */
    private fun mp3DurationFromFrame(raf: RandomAccessFile, start: Long, fileSize: Long): Long {
        val scanLimit = minOf(fileSize, start + 64 * 1024)
        var pos = start
        val buf = ByteArray(4)
        while (pos + 4 <= scanLimit) {
            raf.seek(pos)
            raf.readFully(buf)
            val h = ((buf[0].toInt() and 0xFF) shl 24) or ((buf[1].toInt() and 0xFF) shl 16) or
                ((buf[2].toInt() and 0xFF) shl 8) or (buf[3].toInt() and 0xFF)
            val bitrateKbps = mp3BitrateKbps(h)
            if (bitrateKbps > 0) {
                val audioBytes = (fileSize - pos).coerceAtLeast(0)
                return audioBytes * 8 / bitrateKbps // bytes*8 / (kbps) = ms
            }
            pos++
        }
        return 0L
    }

    private fun mp3BitrateKbps(header: Int): Int {
        if (header ushr 21 != 0x7FF) return 0 // sync
        val version = (header ushr 19) and 0x3 // 3=MPEG1, 2=MPEG2, 0=MPEG2.5
        val layer = (header ushr 17) and 0x3 // 1=Layer III
        if (version == 1 || layer != 1) return 0
        val bitrateIndex = (header ushr 12) and 0xF
        val sampleRateIndex = (header ushr 10) and 0x3
        if (bitrateIndex == 0 || bitrateIndex == 15 || sampleRateIndex == 3) return 0
        val mpeg1L3 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
        val mpeg2L3 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
        return if (version == 3) mpeg1L3[bitrateIndex] else mpeg2L3[bitrateIndex]
    }

    private fun synchsafe(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun parseId3Frames(body: ByteArray, major: Int): Tags {
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var albumArtist: String? = null
        var genre: String? = null
        var year = 0
        var track = 0
        var disc = 0
        var durationMs = 0L
        var rgTrack: Float? = null
        var rgAlbum: Float? = null
        var rgTrackPeak: Float? = null
        var rgAlbumPeak: Float? = null
        var lyrics: String? = null
        var pos = 0
        var frames = 0
        while (pos + 10 <= body.size && frames < 1024) {
            val id = String(body, pos, 4, Charsets.US_ASCII)
            if (!id.all { it.isUpperCase() || it.isDigit() }) break
            val frameSize = if (major == 4) synchsafe(body, pos + 4) else
                ((body[pos + 4].toInt() and 0xFF) shl 24) or
                    ((body[pos + 5].toInt() and 0xFF) shl 16) or
                    ((body[pos + 6].toInt() and 0xFF) shl 8) or
                    (body[pos + 7].toInt() and 0xFF)
            if (frameSize < 0 || frameSize > body.size - pos - 10) break
            val payload = body.copyOfRange(pos + 10, pos + 10 + frameSize)
            when (id) {
                "TIT2" -> title = decodeId3Text(payload)
                "TPE1" -> artist = decodeId3Text(payload)
                "TPE2" -> albumArtist = decodeId3Text(payload)
                "TALB" -> album = decodeId3Text(payload)
                "TCON" -> genre = decodeId3Text(payload)
                "TYER", "TDRC" -> year = decodeId3Text(payload)
                    ?.take(4)?.toIntOrNull() ?: year
                "TRCK" -> track = decodeId3Text(payload)
                    ?.substringBefore('/')?.trim()?.toIntOrNull() ?: track
                "TPOS" -> disc = decodeId3Text(payload)
                    ?.substringBefore('/')?.trim()?.toIntOrNull() ?: disc
                "TLEN" -> durationMs = decodeId3Text(payload)
                    ?.trim()?.toLongOrNull()?.coerceIn(0L, 7L * 24 * 3600 * 1000) ?: durationMs
                "TXXX" -> {
                    val (desc, value) = splitId3Pair(payload)
                    when (desc?.lowercase()) {
                        "replaygain_track_gain" -> rgTrack = ReplayGainMath.parseGainTag(value)
                        "replaygain_album_gain" -> rgAlbum = ReplayGainMath.parseGainTag(value)
                        "replaygain_track_peak" -> rgTrackPeak = ReplayGainMath.parsePeakTag(value)
                        "replaygain_album_peak" -> rgAlbumPeak = ReplayGainMath.parsePeakTag(value)
                    }
                }
                "USLT" -> lyrics = decodeUslt(payload)
            }
            pos += 10 + frameSize
            frames++
        }
        return Tags(
            title, artist, album, albumArtist, genre, year, track, disc,
            durationMs, rgTrack, rgAlbum, rgTrackPeak, rgAlbumPeak, lyrics,
        )
    }

    private fun id3Charset(encoding: Int): java.nio.charset.Charset? = when (encoding) {
        0 -> Charsets.ISO_8859_1
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> null
    }

    private fun decodeId3Text(payload: ByteArray): String? {
        if (payload.isEmpty()) return null
        val charset = id3Charset(payload[0].toInt()) ?: return null
        return String(payload, 1, payload.size - 1, charset)
            .trim('\u0000', ' ', '\uFEFF')
            .substringBefore('\u0000')
            .take(MAX_TEXT_CHARS)
            .ifEmpty { null }
    }

    /** TXXX: encoding byte, description, terminator, value. */
    private fun splitId3Pair(payload: ByteArray): Pair<String?, String?> {
        if (payload.size < 2) return null to null
        val encoding = payload[0].toInt()
        val charset = id3Charset(encoding) ?: return null to null
        val wide = encoding == 1 || encoding == 2
        var i = 1
        while (i < payload.size) {
            if (wide) {
                if (i + 1 < payload.size && payload[i] == 0.toByte() &&
                    payload[i + 1] == 0.toByte() && (i - 1) % 2 == 0
                ) break
                i += 2
            } else {
                if (payload[i] == 0.toByte()) break
                i++
            }
        }
        if (i >= payload.size) return null to null
        val desc = String(payload, 1, i - 1, charset).trim('\u0000', ' ', '\uFEFF')
        val valueStart = i + if (wide) 2 else 1
        if (valueStart > payload.size) return desc to null
        val value = String(payload, valueStart, payload.size - valueStart, charset)
            .trim('\u0000', ' ', '\uFEFF').substringBefore('\u0000')
        return desc to value.ifEmpty { null }
    }

    /** USLT: encoding, language(3), description, terminator, text. */
    private fun decodeUslt(payload: ByteArray): String? {
        if (payload.size < 5) return null
        val encoding = payload[0].toInt()
        val charset = id3Charset(encoding) ?: return null
        val wide = encoding == 1 || encoding == 2
        var i = 4
        while (i < payload.size) {
            if (wide) {
                if (i + 1 < payload.size && payload[i] == 0.toByte() &&
                    payload[i + 1] == 0.toByte() && (i - 4) % 2 == 0
                ) break
                i += 2
            } else {
                if (payload[i] == 0.toByte()) break
                i++
            }
        }
        val start = i + if (wide) 2 else 1
        if (start >= payload.size) return null
        return String(payload, start, payload.size - start, charset)
            .trim('\u0000', ' ', '\uFEFF')
            .take(MAX_LYRICS_CHARS)
            .ifEmpty { null }
    }

    // ------------------------------------------------------------ FLAC

    private fun readFlac(file: File): Tags {
        RandomAccessFile(file, "r").use { raf ->
            val magic = ByteArray(4)
            raf.readFully(magic)
            if (String(magic, Charsets.US_ASCII) != "fLaC") return EMPTY
            var durationMs = 0L
            var comment: Map<String, String> = emptyMap()
            var blocks = 0
            while (blocks < 64) {
                val header = raf.read()
                if (header < 0) break
                val last = header and 0x80 != 0
                val type = header and 0x7F
                val lenBytes = ByteArray(3)
                raf.readFully(lenBytes)
                val length = ((lenBytes[0].toInt() and 0xFF) shl 16) or
                    ((lenBytes[1].toInt() and 0xFF) shl 8) or
                    (lenBytes[2].toInt() and 0xFF)
                if (length < 0 || raf.filePointer + length > raf.length()) break
                when (type) {
                    0 -> { // STREAMINFO (34 bytes)
                        val info = ByteArray(minOf(length, 34))
                        raf.readFully(info)
                        if (info.size >= 18) {
                            val sampleRate = ((info[10].toInt() and 0xFF) shl 12) or
                                ((info[11].toInt() and 0xFF) shl 4) or
                                ((info[12].toInt() and 0xF0) ushr 4)
                            val totalSamples = ((info[13].toLong() and 0x0F) shl 32) or
                                ((info[14].toLong() and 0xFF) shl 24) or
                                ((info[15].toLong() and 0xFF) shl 16) or
                                ((info[16].toLong() and 0xFF) shl 8) or
                                (info[17].toLong() and 0xFF)
                            if (sampleRate > 0 && totalSamples > 0) {
                                durationMs = totalSamples * 1000 / sampleRate
                            }
                        }
                        raf.seek(raf.filePointer + (length - info.size))
                    }
                    4 -> { // Vorbis comment
                        if (length in 1..MAX_TAG_BYTES) {
                            val data = ByteArray(length)
                            raf.readFully(data)
                            comment = parseVorbisComment(data, 0)
                        } else {
                            raf.seek(raf.filePointer + length)
                        }
                    }
                    else -> raf.seek(raf.filePointer + length)
                }
                blocks++
                if (last) break
            }
            return tagsFromVorbis(comment, durationMs)
        }
    }

    /** Vorbis comment block: vendor len+string, count, then len+key=value. */
    private fun parseVorbisComment(data: ByteArray, offset: Int): Map<String, String> {
        val result = HashMap<String, String>()
        var pos = offset
        fun le32(): Int {
            if (pos + 4 > data.size) return -1
            val v = (data[pos].toInt() and 0xFF) or ((data[pos + 1].toInt() and 0xFF) shl 8) or
                ((data[pos + 2].toInt() and 0xFF) shl 16) or
                ((data[pos + 3].toInt() and 0xFF) shl 24)
            pos += 4
            return v
        }
        val vendorLen = le32()
        if (vendorLen < 0 || pos + vendorLen > data.size) return result
        pos += vendorLen
        val count = le32()
        if (count < 0 || count > 4096) return result
        repeat(count) {
            val len = le32()
            if (len < 0 || pos + len > data.size) return result
            val entry = String(data, pos, len, Charsets.UTF_8)
            pos += len
            val eq = entry.indexOf('=')
            if (eq > 0) {
                val key = entry.substring(0, eq).uppercase()
                val value = entry.substring(eq + 1)
                if (key !in result) {
                    result[key] = if (key == "LYRICS" || key == "UNSYNCEDLYRICS") {
                        value.take(MAX_LYRICS_CHARS)
                    } else {
                        value.take(MAX_TEXT_CHARS)
                    }
                }
            }
        }
        return result
    }

    private fun tagsFromVorbis(comment: Map<String, String>, durationMs: Long): Tags {
        fun first(vararg keys: String): String? =
            keys.firstNotNullOfOrNull { comment[it]?.ifBlank { null } }
        return Tags(
            title = first("TITLE"),
            artist = first("ARTIST"),
            album = first("ALBUM"),
            albumArtist = first("ALBUMARTIST", "ALBUM ARTIST"),
            genre = first("GENRE"),
            year = first("DATE", "YEAR")?.take(4)?.toIntOrNull() ?: 0,
            trackNumber = first("TRACKNUMBER")?.substringBefore('/')
                ?.trim()?.toIntOrNull() ?: 0,
            discNumber = first("DISCNUMBER")?.substringBefore('/')
                ?.trim()?.toIntOrNull() ?: 0,
            durationMs = durationMs,
            replayGainTrackDb = ReplayGainMath.parseGainTag(comment["REPLAYGAIN_TRACK_GAIN"]),
            replayGainAlbumDb = ReplayGainMath.parseGainTag(comment["REPLAYGAIN_ALBUM_GAIN"]),
            replayGainTrackPeak = ReplayGainMath.parsePeakTag(comment["REPLAYGAIN_TRACK_PEAK"]),
            replayGainAlbumPeak = ReplayGainMath.parsePeakTag(comment["REPLAYGAIN_ALBUM_PEAK"]),
            lyrics = first("LYRICS", "UNSYNCEDLYRICS"),
        )
    }

    // ------------------------------------------------------------- OGG

    private fun readOgg(file: File): Tags {
        RandomAccessFile(file, "r").use { raf ->
            val headSize = minOf(raf.length(), MAX_SCAN_BYTES.toLong()).toInt()
            val head = ByteArray(headSize)
            raf.readFully(head)
            var comment: Map<String, String> = emptyMap()
            var sampleRate = 0
            var isOpus = false
            // Walk Ogg pages in the head; packets may span pages — for the
            // comment packet (2nd) a bounded concatenation is enough here.
            val packets = ArrayList<ByteArray>()
            var pos = 0
            var current = java.io.ByteArrayOutputStream()
            while (pos + 27 <= head.size && packets.size < 4) {
                if (!(head[pos] == 'O'.code.toByte() && head[pos + 1] == 'g'.code.toByte() &&
                        head[pos + 2] == 'g'.code.toByte() && head[pos + 3] == 'S'.code.toByte())
                ) break
                val segments = head[pos + 26].toInt() and 0xFF
                if (pos + 27 + segments > head.size) break
                var dataPos = pos + 27 + segments
                for (s in 0 until segments) {
                    val segLen = head[pos + 27 + s].toInt() and 0xFF
                    if (dataPos + segLen > head.size) break
                    current.write(head, dataPos, segLen)
                    dataPos += segLen
                    if (segLen < 255) {
                        packets += current.toByteArray()
                        current = java.io.ByteArrayOutputStream()
                        if (packets.size >= 4) break
                    }
                }
                pos = dataPos
            }
            for (packet in packets) {
                when {
                    packet.size > 16 &&
                        String(packet, 1, 6, Charsets.US_ASCII) == "vorbis" &&
                        packet[0] == 1.toByte() -> {
                        // ID header: rate at offset 12 (LE32)
                        sampleRate = le32At(packet, 12)
                    }
                    packet.size > 8 &&
                        String(packet, 0, 8, Charsets.US_ASCII) == "OpusHead" -> {
                        isOpus = true
                        sampleRate = 48_000 // Opus granules are always 48 kHz
                    }
                    packet.size > 7 &&
                        String(packet, 1, 6, Charsets.US_ASCII) == "vorbis" &&
                        packet[0] == 3.toByte() -> {
                        comment = parseVorbisComment(packet, 7)
                    }
                    packet.size > 8 &&
                        String(packet, 0, 8, Charsets.US_ASCII) == "OpusTags" -> {
                        comment = parseVorbisComment(packet, 8)
                    }
                }
            }
            // Duration: granule position of the last page in the tail.
            var durationMs = 0L
            if (sampleRate > 0) {
                val tailSize = minOf(raf.length(), 64 * 1024L).toInt()
                val tail = ByteArray(tailSize)
                raf.seek(raf.length() - tailSize)
                raf.readFully(tail)
                var lastGranule = -1L
                var i = 0
                while (i + 27 <= tail.size) {
                    if (tail[i] == 'O'.code.toByte() && tail[i + 1] == 'g'.code.toByte() &&
                        tail[i + 2] == 'g'.code.toByte() && tail[i + 3] == 'S'.code.toByte()
                    ) {
                        var granule = 0L
                        for (b in 0 until 8) {
                            granule = granule or
                                ((tail[i + 6 + b].toLong() and 0xFF) shl (8 * b))
                        }
                        if (granule > 0) lastGranule = granule
                    }
                    i++
                }
                if (lastGranule > 0) {
                    durationMs = lastGranule * 1000 / sampleRate
                    if (isOpus) durationMs = durationMs.coerceAtLeast(0)
                }
            }
            return tagsFromVorbis(comment, durationMs)
        }
    }

    private fun le32At(data: ByteArray, offset: Int): Int {
        if (offset + 4 > data.size) return 0
        return (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)
    }

    // ------------------------------------------------------------- MP4

    private fun readMp4(file: File): Tags {
        RandomAccessFile(file, "r").use { raf ->
            var durationMs = 0L
            val atoms = HashMap<String, String>()
            var track = 0
            var disc = 0
            var lyrics: String? = null
            val rg = HashMap<String, String>()

            fun readAtomHeader(pos: Long, end: Long): Triple<String, Long, Long>? {
                if (pos + 8 > end) return null
                raf.seek(pos)
                val header = ByteArray(8)
                raf.readFully(header)
                var size = be32(header, 0).toLong() and 0xFFFFFFFFL
                val type = String(header, 4, 4, Charsets.ISO_8859_1)
                var headerSize = 8L
                if (size == 1L) { // 64-bit size
                    val ext = ByteArray(8)
                    raf.readFully(ext)
                    size = be64(ext, 0)
                    headerSize = 16L
                } else if (size == 0L) {
                    size = end - pos
                }
                if (size < headerSize || pos + size > end + 8) return null
                return Triple(type, pos + headerSize, pos + size)
            }

            fun walk(start: Long, end: Long, depth: Int) {
                if (depth > 6) return
                var pos = start
                var guard = 0
                while (pos + 8 <= end && guard++ < 512) {
                    val (type, contentStart, atomEnd) = readAtomHeader(pos, end) ?: break
                    val contentLen = (atomEnd - contentStart).coerceAtLeast(0)
                    when (type) {
                        "moov", "udta", "ilst" -> walk(contentStart, atomEnd, depth + 1)
                        "meta" -> walk(contentStart + 4, atomEnd, depth + 1) // version/flags
                        "mvhd" -> {
                            if (contentLen >= 20) {
                                val data = ByteArray(minOf(contentLen, 32L).toInt())
                                raf.seek(contentStart)
                                raf.readFully(data)
                                val version = data[0].toInt() and 0xFF
                                if (version == 1 && data.size >= 32) {
                                    val timescale = be32(data, 20).toLong() and 0xFFFFFFFFL
                                    val duration = be64(data, 24)
                                    if (timescale > 0) durationMs = duration * 1000 / timescale
                                } else if (version == 0 && data.size >= 20) {
                                    val timescale = be32(data, 12).toLong() and 0xFFFFFFFFL
                                    val duration = be32(data, 16).toLong() and 0xFFFFFFFFL
                                    if (timescale > 0) durationMs = duration * 1000 / timescale
                                }
                            }
                        }
                        "----" -> {
                            // Freeform: mean/name/data sub-atoms (ReplayGain).
                            var name: String? = null
                            var value: String? = null
                            var sub = contentStart
                            var subGuard = 0
                            while (sub + 8 <= atomEnd && subGuard++ < 16) {
                                val (subType, subStart, subEnd) =
                                    readAtomHeader(sub, atomEnd) ?: break
                                val len = (subEnd - subStart).toInt()
                                if (len in 0..MAX_TAG_BYTES) {
                                    val data = ByteArray(len)
                                    raf.seek(subStart)
                                    raf.readFully(data)
                                    when (subType) {
                                        "name" -> name = String(
                                            data, 4, maxOf(0, len - 4), Charsets.UTF_8,
                                        ).trim('\u0000', ' ')
                                        "data" -> value = decodeMp4Data(data)
                                    }
                                }
                                sub = subEnd
                            }
                            if (name != null && value != null) rg[name.lowercase()] = value
                        }
                        else -> {
                            // ilst item: contains a single 'data' atom.
                            var sub = contentStart
                            var subGuard = 0
                            while (sub + 8 <= atomEnd && subGuard++ < 8) {
                                val (subType, subStart, subEnd) =
                                    readAtomHeader(sub, atomEnd) ?: break
                                if (subType == "data") {
                                    val len = (subEnd - subStart).toInt()
                                    if (len in 8..MAX_TAG_BYTES) {
                                        val data = ByteArray(len)
                                        raf.seek(subStart)
                                        raf.readFully(data)
                                        when (type) {
                                            "trkn" -> if (len >= 12) {
                                                track = ((data[10].toInt() and 0xFF) shl 8) or
                                                    (data[11].toInt() and 0xFF)
                                            }
                                            "disk" -> if (len >= 12) {
                                                disc = ((data[10].toInt() and 0xFF) shl 8) or
                                                    (data[11].toInt() and 0xFF)
                                            }
                                            "©lyr" -> lyrics = decodeMp4Data(data)
                                                ?.take(MAX_LYRICS_CHARS)
                                            else -> decodeMp4Data(data)?.let {
                                                atoms[type] = it.take(MAX_TEXT_CHARS)
                                            }
                                        }
                                    }
                                }
                                sub = subEnd
                            }
                        }
                    }
                    pos = atomEnd
                }
            }
            walk(0, raf.length(), 0)
            return Tags(
                title = atoms["©nam"],
                artist = atoms["©ART"] ?: atoms["aART"],
                album = atoms["©alb"],
                albumArtist = atoms["aART"],
                genre = atoms["©gen"],
                year = atoms["©day"]?.take(4)?.toIntOrNull() ?: 0,
                trackNumber = track,
                discNumber = disc,
                durationMs = durationMs,
                replayGainTrackDb = ReplayGainMath.parseGainTag(rg["replaygain_track_gain"]),
                replayGainAlbumDb = ReplayGainMath.parseGainTag(rg["replaygain_album_gain"]),
                replayGainTrackPeak = ReplayGainMath.parsePeakTag(rg["replaygain_track_peak"]),
                replayGainAlbumPeak = ReplayGainMath.parsePeakTag(rg["replaygain_album_peak"]),
                lyrics = lyrics,
            )
        }
    }

    /** MP4 'data' atom payload: type(4) + locale(4) + value. */
    private fun decodeMp4Data(data: ByteArray): String? {
        if (data.size <= 8) return null
        val type = be32(data, 0)
        val charset = if (type == 2) Charsets.UTF_16BE else Charsets.UTF_8
        return String(data, 8, data.size - 8, charset)
            .trim('\u0000', ' ', '\uFEFF')
            .ifEmpty { null }
    }

    private fun be32(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)

    private fun be64(data: ByteArray, offset: Int): Long {
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (data[offset + i].toLong() and 0xFF)
        return v
    }

    // ------------------------------------------------- WAV / AIFF / AU

    private fun readWav(file: File): Tags {
        RandomAccessFile(file, "r").use { raf ->
            val riff = ByteArray(12)
            raf.readFully(riff)
            if (String(riff, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                String(riff, 8, 4, Charsets.US_ASCII) != "WAVE"
            ) return EMPTY
            var byteRate = 0L
            var dataBytes = 0L
            val info = HashMap<String, String>()
            var pos = 12L
            var guard = 0
            while (pos + 8 <= raf.length() && guard++ < 256) {
                raf.seek(pos)
                val header = ByteArray(8)
                raf.readFully(header)
                val id = String(header, 0, 4, Charsets.US_ASCII)
                val size = le32At(header, 4).toLong() and 0xFFFFFFFFL
                val content = pos + 8
                when (id) {
                    "fmt " -> {
                        if (size >= 16) {
                            val fmt = ByteArray(16)
                            raf.seek(content)
                            raf.readFully(fmt)
                            byteRate = le32At(fmt, 8).toLong() and 0xFFFFFFFFL
                        }
                    }
                    "data" -> dataBytes = minOf(size, raf.length() - content)
                    "LIST" -> {
                        if (size in 4..MAX_TAG_BYTES) {
                            val data = ByteArray(size.toInt())
                            raf.seek(content)
                            raf.readFully(data)
                            if (String(data, 0, 4, Charsets.US_ASCII) == "INFO") {
                                var p = 4
                                var subGuard = 0
                                while (p + 8 <= data.size && subGuard++ < 64) {
                                    val subId = String(data, p, 4, Charsets.US_ASCII)
                                    val subSize = le32At(data, p + 4)
                                    if (subSize < 0 || p + 8 + subSize > data.size) break
                                    info[subId] = String(
                                        data, p + 8, subSize, Charsets.UTF_8,
                                    ).trim('\u0000', ' ').take(MAX_TEXT_CHARS)
                                    p += 8 + subSize + (subSize and 1)
                                }
                            }
                        }
                    }
                }
                if (size < 0) break
                pos = content + size + (size and 1)
            }
            val durationMs = if (byteRate > 0 && dataBytes > 0) {
                dataBytes * 1000 / byteRate
            } else {
                0L
            }
            return Tags(
                title = info["INAM"]?.ifBlank { null },
                artist = info["IART"]?.ifBlank { null },
                album = info["IPRD"]?.ifBlank { null },
                genre = info["IGNR"]?.ifBlank { null },
                year = info["ICRD"]?.take(4)?.toIntOrNull() ?: 0,
                trackNumber = info["ITRK"]?.substringBefore('/')
                    ?.trim()?.toIntOrNull() ?: 0,
                durationMs = durationMs,
            )
        }
    }

    private fun readAiff(file: File): Tags {
        RandomAccessFile(file, "r").use { raf ->
            val form = ByteArray(12)
            raf.readFully(form)
            if (String(form, 0, 4, Charsets.US_ASCII) != "FORM" ||
                !String(form, 8, 4, Charsets.US_ASCII).startsWith("AIF")
            ) return EMPTY
            var frames = 0L
            var sampleRate = 0.0
            var title: String? = null
            var artist: String? = null
            var pos = 12L
            var guard = 0
            while (pos + 8 <= raf.length() && guard++ < 256) {
                raf.seek(pos)
                val header = ByteArray(8)
                raf.readFully(header)
                val id = String(header, 0, 4, Charsets.US_ASCII)
                val size = be32(header, 4).toLong() and 0xFFFFFFFFL
                val content = pos + 8
                when (id) {
                    "COMM" -> {
                        if (size >= 18) {
                            val comm = ByteArray(18)
                            raf.seek(content)
                            raf.readFully(comm)
                            frames = be32(comm, 2).toLong() and 0xFFFFFFFFL
                            sampleRate = extended80(comm, 8)
                        }
                    }
                    "NAME", "AUTH" -> {
                        if (size in 1..MAX_TEXT_CHARS * 2L) {
                            val data = ByteArray(size.toInt())
                            raf.seek(content)
                            raf.readFully(data)
                            val text = String(data, Charsets.UTF_8)
                                .trim('\u0000', ' ').take(MAX_TEXT_CHARS)
                                .ifEmpty { null }
                            if (id == "NAME") title = text else artist = text
                        }
                    }
                }
                pos = content + size + (size and 1)
            }
            val durationMs = if (sampleRate > 0 && frames > 0) {
                (frames * 1000 / sampleRate).toLong()
            } else {
                0L
            }
            return Tags(title = title, artist = artist, durationMs = durationMs)
        }
    }

    /** IEEE 754 80-bit extended (AIFF sample rate). */
    private fun extended80(data: ByteArray, offset: Int): Double {
        if (offset + 10 > data.size) return 0.0
        val exponent = (((data[offset].toInt() and 0x7F) shl 8) or
            (data[offset + 1].toInt() and 0xFF)) - 16383
        var mantissa = 0.0
        for (i in 0 until 8) {
            mantissa = mantissa * 256.0 + (data[offset + 2 + i].toInt() and 0xFF)
        }
        if (mantissa == 0.0) return 0.0
        return mantissa / 9223372036854775808.0 * Math.pow(2.0, exponent.toDouble())
    }

    private fun readAu(file: File): Tags {
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(24)
            raf.readFully(header)
            if (String(header, 0, 4, Charsets.US_ASCII) != ".snd") return EMPTY
            val dataOffset = be32(header, 4).toLong() and 0xFFFFFFFFL
            val dataSize = be32(header, 8).toLong() and 0xFFFFFFFFL
            val encoding = be32(header, 12)
            val sampleRate = be32(header, 16).toLong() and 0xFFFFFFFFL
            val channels = be32(header, 20).toLong() and 0xFFFFFFFFL
            val bytesPerSample = when (encoding) {
                2 -> 1; 3 -> 2; 4 -> 3; 5 -> 4; 6 -> 4; 7 -> 8; else -> 0
            }
            val bytes = if (dataSize == 0xFFFFFFFFL) {
                (raf.length() - dataOffset).coerceAtLeast(0)
            } else {
                dataSize
            }
            val durationMs = if (sampleRate > 0 && channels > 0 && bytesPerSample > 0) {
                bytes * 1000 / (sampleRate * channels * bytesPerSample)
            } else {
                0L
            }
            return Tags(durationMs = durationMs)
        }
    }

    /** Sidecar lyrics next to [file]: same basename .lrc then .txt. */
    fun sidecarLyrics(file: File): File? {
        val parent = file.parentFile ?: return null
        val base = file.nameWithoutExtension
        for (ext in listOf("lrc", "txt")) {
            val candidate = File(parent, "$base.$ext")
            if (candidate.isFile && candidate.length() in 1..2_000_000L) return candidate
        }
        return null
    }
}
