package io.github.asterlywin.navora.core.media

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Base64
import io.github.asterlywin.navora.core.lyrics.LrcParser

/**
 * Independent audio tag reading/writing (no third-party tag library).
 *
 * Reading: MP3 ID3v2.3/2.4 (plus ID3v1 fallback), FLAC Vorbis comment +
 * PICTURE, Ogg Vorbis/Opus comments, MP4/M4A metadata atoms, WAV LIST INFO
 * and/or embedded ID3 chunk. [AudioTagCodec.read] never throws: corrupt,
 * truncated or hostile input yields whatever could be parsed safely.
 *
 * Writing is preservation-first and only for MP3, FLAC and WAV:
 *  - a null field in [TagChanges] is left byte-for-byte untouched (existing
 *    title/artist are never changed without an explicit value);
 *  - unknown ID3 frames, unknown FLAC metadata blocks, unknown WAV chunks
 *    and the audio payload itself are preserved exactly;
 *  - lyrics: LRC-synced text written to MP3 becomes a SYLT frame
 *    (millisecond timestamps, word tags stripped) plus a USLT frame with
 *    the plain text; plain text becomes USLT only and any old SYLT/USLT
 *    is removed either way. FLAC keeps the LRC text as-is in its LYRICS
 *    field, and WAV keeps it as-is in the embedded ID3 USLT frame;
 *  - Ogg/MP4/unknown formats return [TagWriteResult.Unsupported] instead of
 *    risking corruption;
 *  - the produced bytes are re-parsed and validated before success is
 *    reported; on any mismatch [TagWriteResult.Invalid] is returned and the
 *    caller keeps the untouched original;
 *  - no effective change returns the original bytes unchanged.
 */
enum class AudioTagFormat { MP3_ID3, FLAC, OGG_VORBIS, OGG_OPUS, MP4, WAV, UNKNOWN }

data class AudioTags(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val genre: String = "",
    val composer: String = "",
    val year: Int = 0,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val lyrics: String = "",
    val artwork: ByteArray? = null,
    val artworkMimeType: String? = null,
    val format: AudioTagFormat = AudioTagFormat.UNKNOWN,
    val editable: Boolean = false,
    val durationMs: Long = 0,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudioTags) return false
        return title == other.title && artist == other.artist && album == other.album &&
            albumArtist == other.albumArtist && genre == other.genre &&
            composer == other.composer && year == other.year &&
            trackNumber == other.trackNumber && discNumber == other.discNumber &&
            lyrics == other.lyrics &&
            (artwork?.contentEquals(other.artwork) ?: (other.artwork == null)) &&
            artworkMimeType == other.artworkMimeType && format == other.format &&
            editable == other.editable && durationMs == other.durationMs
    }

    override fun hashCode(): Int {
        var result = title.hashCode()
        result = 31 * result + artist.hashCode()
        result = 31 * result + album.hashCode()
        result = 31 * result + albumArtist.hashCode()
        result = 31 * result + genre.hashCode()
        result = 31 * result + composer.hashCode()
        result = 31 * result + year
        result = 31 * result + trackNumber
        result = 31 * result + discNumber
        result = 31 * result + lyrics.hashCode()
        result = 31 * result + (artwork?.contentHashCode() ?: 0)
        result = 31 * result + (artworkMimeType?.hashCode() ?: 0)
        result = 31 * result + format.hashCode()
        result = 31 * result + editable.hashCode()
        result = 31 * result + durationMs.hashCode()
        return result
    }
}

/**
 * Requested tag edits. Null means "do not touch this field"; an empty string
 * (or 0 for numeric fields) means "delete this field". [removeArtwork]
 * deletes the cover and wins over [artwork]. Text values are trimmed.
 */
data class TagChanges(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val genre: String? = null,
    val composer: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val lyrics: String? = null,
    val artwork: ByteArray? = null,
    val artworkMimeType: String? = null,
    val removeArtwork: Boolean = false,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TagChanges) return false
        return title == other.title && artist == other.artist && album == other.album &&
            albumArtist == other.albumArtist && genre == other.genre &&
            composer == other.composer && year == other.year &&
            trackNumber == other.trackNumber && discNumber == other.discNumber &&
            lyrics == other.lyrics &&
            (artwork?.contentEquals(other.artwork) ?: (other.artwork == null)) &&
            artworkMimeType == other.artworkMimeType &&
            removeArtwork == other.removeArtwork
    }

    override fun hashCode(): Int {
        var result = title?.hashCode() ?: 0
        result = 31 * result + (artist?.hashCode() ?: 0)
        result = 31 * result + (album?.hashCode() ?: 0)
        result = 31 * result + (albumArtist?.hashCode() ?: 0)
        result = 31 * result + (genre?.hashCode() ?: 0)
        result = 31 * result + (composer?.hashCode() ?: 0)
        result = 31 * result + (year ?: 0)
        result = 31 * result + (trackNumber ?: 0)
        result = 31 * result + (discNumber ?: 0)
        result = 31 * result + (lyrics?.hashCode() ?: 0)
        result = 31 * result + (artwork?.contentHashCode() ?: 0)
        result = 31 * result + (artworkMimeType?.hashCode() ?: 0)
        result = 31 * result + removeArtwork.hashCode()
        return result
    }
}

sealed interface TagWriteResult {
    data class Success(val bytes: ByteArray) : TagWriteResult {
        override fun equals(other: Any?): Boolean =
            other is Success && bytes.contentEquals(other.bytes)

        override fun hashCode(): Int = bytes.contentHashCode()
    }

    data class Unsupported(val format: AudioTagFormat) : TagWriteResult
    data class Invalid(val reason: String) : TagWriteResult
}

object AudioTagCodec {

    private const val MAX_TEXT_CHARS: Int = 100_000
    private const val MAX_LYRICS_CHARS: Int = 1_000_000
    private const val MAX_ARTWORK_BYTES: Int = 32 * 1024 * 1024
    private const val MAX_FRAMES: Int = 10_000
    private const val MAX_METADATA_BYTES: Long = 64L * 1024 * 1024

    // ------------------------------------------------------------------ read

    fun read(bytes: ByteArray, fileName: String? = null, mimeType: String? = null): AudioTags {
        return try {
            when (val format = detectFormat(bytes, fileName, mimeType)) {
                AudioTagFormat.MP3_ID3 -> readMp3(bytes)
                AudioTagFormat.FLAC -> readFlac(bytes)
                AudioTagFormat.OGG_VORBIS, AudioTagFormat.OGG_OPUS -> readOgg(bytes, format)
                AudioTagFormat.MP4 -> readMp4(bytes)
                AudioTagFormat.WAV -> readWav(bytes)
                AudioTagFormat.UNKNOWN -> AudioTags(format = AudioTagFormat.UNKNOWN)
            }
        } catch (e: Exception) {
            AudioTags(format = detectFormat(bytes, fileName, mimeType))
        }
    }

    // ----------------------------------------------------------------- write

    fun write(
        original: ByteArray,
        changes: TagChanges,
        fileName: String? = null,
        mimeType: String? = null,
    ): TagWriteResult {
        val normalized = normalize(changes)
        if (isEmptyChange(normalized)) {
            return TagWriteResult.Success(original.copyOf())
        }
        validateChanges(normalized)?.let { return TagWriteResult.Invalid(it) }

        val format = detectFormat(original, fileName, mimeType)
        return try {
            val current = read(original, fileName, mimeType)
            if (matchesCurrent(current, normalized, format)) {
                return TagWriteResult.Success(original.copyOf())
            }
            if (normalized.artwork == null && !normalized.removeArtwork &&
                normalized.artworkMimeType != null && current.artwork == null
            ) {
                return TagWriteResult.Invalid("artworkMimeType without artwork")
            }
            val output: ByteArray = when (format) {
                AudioTagFormat.MP3_ID3 -> writeMp3(original, normalized, current)
                    ?: return TagWriteResult.Invalid("invalid or unsupported MP3/ID3 structure")
                AudioTagFormat.FLAC -> writeFlac(original, normalized, current)
                    ?: return TagWriteResult.Invalid("invalid FLAC structure")
                AudioTagFormat.WAV -> writeWav(original, normalized, current)
                    ?: return TagWriteResult.Invalid("invalid WAV structure")
                else -> return TagWriteResult.Unsupported(format)
            }
            if (!validateOutput(output, format, current, normalized)) {
                return TagWriteResult.Invalid("written tags failed re-parse validation")
            }
            TagWriteResult.Success(output)
        } catch (e: Exception) {
            TagWriteResult.Invalid("write failed: ${e.javaClass.simpleName}")
        }
    }

    private fun normalize(changes: TagChanges): TagChanges = changes.copy(
        title = changes.title?.trim(),
        artist = changes.artist?.trim(),
        album = changes.album?.trim(),
        albumArtist = changes.albumArtist?.trim(),
        genre = changes.genre?.trim(),
        composer = changes.composer?.trim(),
        lyrics = changes.lyrics?.trim(),
        artworkMimeType = changes.artworkMimeType?.trim()?.lowercase(),
    )

    private fun isEmptyChange(c: TagChanges): Boolean =
        c.title == null && c.artist == null && c.album == null && c.albumArtist == null &&
            c.genre == null && c.composer == null && c.year == null &&
            c.trackNumber == null && c.discNumber == null && c.lyrics == null &&
            c.artwork == null && c.artworkMimeType == null && !c.removeArtwork

    private fun validateChanges(c: TagChanges): String? {
        val texts = listOf(c.title, c.artist, c.album, c.albumArtist, c.genre, c.composer)
        if (texts.any { it != null && it.length > MAX_TEXT_CHARS }) return "text field too long"
        if (c.lyrics != null && c.lyrics.length > MAX_LYRICS_CHARS) return "lyrics too long"
        if (c.year != null && c.year !in 0..9999) return "year out of range"
        if (c.trackNumber != null && c.trackNumber !in 0..9999) return "track number out of range"
        if (c.discNumber != null && c.discNumber !in 0..9999) return "disc number out of range"
        if (c.artwork != null && c.artwork.isEmpty()) return "artwork is empty"
        if (c.artwork != null && c.artwork.size > MAX_ARTWORK_BYTES) return "artwork too large"
        if (c.artworkMimeType != null &&
            !Regex("""^[a-z0-9!#$&^_.+-]+/[a-z0-9!#$&^_.+-]+$""").matches(c.artworkMimeType)
        ) {
            return "invalid artwork MIME type"
        }
        return null
    }

    private fun matchesCurrent(
        current: AudioTags,
        c: TagChanges,
        format: AudioTagFormat,
    ): Boolean {
        fun textEq(change: String?, value: String) = change == null || change == value
        fun intEq(change: Int?, value: Int) = change == null || change == value
        if (!textEq(c.title, current.title) || !textEq(c.artist, current.artist) ||
            !textEq(c.album, current.album) || !textEq(c.albumArtist, current.albumArtist) ||
            !textEq(c.genre, current.genre) || !textEq(c.composer, current.composer) ||
            !(c.lyrics == null || lyricsMatch(c.lyrics, current.lyrics, format)) ||
            !intEq(c.year, current.year) || !intEq(c.trackNumber, current.trackNumber) ||
            !intEq(c.discNumber, current.discNumber)
        ) {
            return false
        }
        if (c.removeArtwork) return current.artwork == null && c.artwork == null
        if (c.artwork != null) {
            if (current.artwork == null || !c.artwork.contentEquals(current.artwork)) return false
            if (c.artworkMimeType != null && c.artworkMimeType != current.artworkMimeType) {
                return false
            }
        } else if (c.artworkMimeType != null && c.artworkMimeType != current.artworkMimeType) {
            return false
        }
        return true
    }

    /** Re-parses [output] and checks changed fields landed and others survived. */
    private fun validateOutput(
        output: ByteArray,
        format: AudioTagFormat,
        before: AudioTags,
        c: TagChanges,
    ): Boolean {
        val after = read(output)
        if (after.format != format) return false
        fun textOk(change: String?, old: String, new: String) =
            if (change == null) new == old else new == change
        fun intOk(change: Int?, old: Int, new: Int) =
            if (change == null) new == old else new == change
        if (!textOk(c.title, before.title, after.title) ||
            !textOk(c.artist, before.artist, after.artist) ||
            !textOk(c.album, before.album, after.album) ||
            !textOk(c.albumArtist, before.albumArtist, after.albumArtist) ||
            !textOk(c.genre, before.genre, after.genre) ||
            !textOk(c.composer, before.composer, after.composer) ||
            !(if (c.lyrics == null) {
                after.lyrics == before.lyrics
            } else {
                lyricsMatch(c.lyrics, after.lyrics, format)
            }) ||
            !intOk(c.year, before.year, after.year) ||
            !intOk(c.trackNumber, before.trackNumber, after.trackNumber) ||
            !intOk(c.discNumber, before.discNumber, after.discNumber)
        ) {
            return false
        }
        return when {
            c.removeArtwork -> after.artwork == null
            c.artwork != null -> after.artwork != null &&
                c.artwork.contentEquals(after.artwork) &&
                (c.artworkMimeType == null || c.artworkMimeType == after.artworkMimeType)
            c.artworkMimeType != null -> after.artwork != null &&
                before.artwork != null && before.artwork.contentEquals(after.artwork) &&
                c.artworkMimeType == after.artworkMimeType
            else -> (before.artwork == null && after.artwork == null) ||
                (before.artwork != null && after.artwork != null &&
                    before.artwork.contentEquals(after.artwork))
        }
    }

    // ------------------------------------------------------- lyrics (LRC)

    /** Synced lines (millisecond time to clean text) plus the plain text. */
    private class SyncedLyrics(
        val lines: List<Pair<Long, String>>,
        val plainText: String,
    )

    /**
     * Parses [lyrics] as LRC; null when it carries no usable synced line
     * (plain text). Metadata tags and enhanced-LRC word tags are stripped,
     * `[offset:]` is applied, repeated timestamps expand — exactly what
     * [LrcParser] already does for display, so what is embedded is what
     * the user saw. Empty timed lines (instrumental breaks) have no SYLT
     * text and are dropped.
     */
    private fun parseSyncedLyrics(lyrics: String): SyncedLyrics? {
        if (!lyrics.contains('[')) return null
        val document = LrcParser.parse(lyrics)
        val lines = document.lines.mapNotNull { line ->
            val timeMs = line.timeMs ?: return@mapNotNull null
            val text = line.text.trim()
            if (text.isEmpty()) null else timeMs to text
        }
        if (lines.isEmpty()) return null
        return SyncedLyrics(lines, document.plainText.trim())
    }

    /** `[mm:ss.cc]`, or `[mm:ss.ccc]` when the millisecond value needs it. */
    private fun formatLrcTime(timeMs: Long): String {
        val minutes = timeMs / 60_000
        val seconds = (timeMs % 60_000) / 1_000
        val fraction = if (timeMs % 10L == 0L) {
            ((timeMs % 1_000) / 10).toString().padStart(2, '0')
        } else {
            (timeMs % 1_000).toString().padStart(3, '0')
        }
        return minutes.toString().padStart(2, '0') + ":" +
            seconds.toString().padStart(2, '0') + "." + fraction
    }

    /**
     * The form synced lyrics take after a SYLT write + read round trip:
     * one `[mm:ss.cc]text` line per synced line. Plain text is itself.
     */
    private fun canonicalLyrics(lyrics: String): String {
        val synced = parseSyncedLyrics(lyrics) ?: return lyrics.trim()
        return synced.lines.joinToString("\n") { (timeMs, text) ->
            "[" + formatLrcTime(timeMs) + "]" + text
        }
    }

    /**
     * True when [value] (read back from the file) represents the requested
     * [change]. MP3 synced lyrics round-trip through SYLT, so both sides
     * compare in canonical LRC form; every other format stores the text
     * as-is and compares exactly.
     */
    private fun lyricsMatch(
        change: String,
        value: String,
        format: AudioTagFormat,
    ): Boolean = if (format == AudioTagFormat.MP3_ID3) {
        canonicalLyrics(change) == canonicalLyrics(value)
    } else {
        change.trim() == value.trim()
    }

    // ------------------------------------------------------------- detection

    private fun detectFormat(
        bytes: ByteArray,
        fileName: String?,
        mimeType: String?,
    ): AudioTagFormat {
        if (bytes.size >= 4 && bytes.ascii(0, 4) == "fLaC") return AudioTagFormat.FLAC
        if (bytes.size >= 4 && bytes.ascii(0, 4) == "OggS") {
            return when (oggCodec(bytes)) {
                OggCodec.VORBIS -> AudioTagFormat.OGG_VORBIS
                OggCodec.OPUS -> AudioTagFormat.OGG_OPUS
                OggCodec.UNKNOWN -> AudioTagFormat.UNKNOWN
            }
        }
        if (bytes.size >= 12 && bytes.ascii(0, 4) == "RIFF" && bytes.ascii(8, 4) == "WAVE") {
            return AudioTagFormat.WAV
        }
        if (bytes.size >= 8 && (bytes.ascii(4, 4) == "ftyp" || bytes.ascii(4, 4) == "styp")) {
            return AudioTagFormat.MP4
        }
        if (bytes.size >= 3 && bytes.ascii(0, 3) == "ID3") return AudioTagFormat.MP3_ID3
        if (isMp3FrameSync(bytes, 0)) return AudioTagFormat.MP3_ID3

        // Magic wins; extension/MIME only as a hint for headerless files.
        val ext = fileName?.substringAfterLast('.', "")?.lowercase()
        val mime = mimeType?.lowercase()?.substringBefore(';')?.trim()
        return when {
            ext == "mp3" || mime == "audio/mpeg" -> AudioTagFormat.MP3_ID3
            ext == "flac" || mime == "audio/flac" || mime == "audio/x-flac" ->
                AudioTagFormat.FLAC
            ext == "opus" || mime == "audio/opus" -> AudioTagFormat.OGG_OPUS
            ext == "ogg" || ext == "oga" || mime == "audio/ogg" -> AudioTagFormat.OGG_VORBIS
            ext == "m4a" || ext == "mp4" || ext == "aac" || mime == "audio/mp4" ||
                mime == "audio/x-m4a" -> AudioTagFormat.MP4
            ext == "wav" || ext == "wave" || mime == "audio/wav" || mime == "audio/x-wav" ->
                AudioTagFormat.WAV
            else -> AudioTagFormat.UNKNOWN
        }
    }

    private fun isMp3FrameSync(bytes: ByteArray, offset: Int): Boolean {
        if (offset + 3 >= bytes.size) return false
        val b0 = bytes[offset].toInt() and 0xFF
        val b1 = bytes[offset + 1].toInt() and 0xFF
        val b2 = bytes[offset + 2].toInt() and 0xFF
        if (b0 != 0xFF || (b1 and 0xE0) != 0xE0) return false
        val layer = (b1 shr 1) and 0x03
        val bitrateIndex = (b2 shr 4) and 0x0F
        val sampleRateIndex = (b2 shr 2) and 0x03
        return layer != 0 && bitrateIndex != 0 && bitrateIndex != 15 && sampleRateIndex != 3
    }

    // ------------------------------------------------------------ field bag

    private class Fields {
        var title: String = ""
        var artist: String = ""
        var album: String = ""
        var albumArtist: String = ""
        var genre: String = ""
        var composer: String = ""
        var year: Int = 0
        var trackNumber: Int = 0
        var discNumber: Int = 0
        var lyrics: String = ""
        var artwork: ByteArray? = null
        var artworkMimeType: String? = null
        var durationMs: Long = 0

        fun toTags(format: AudioTagFormat, editable: Boolean): AudioTags = AudioTags(
            title = title, artist = artist, album = album, albumArtist = albumArtist,
            genre = genre, composer = composer, year = year, trackNumber = trackNumber,
            discNumber = discNumber, lyrics = lyrics, artwork = artwork,
            artworkMimeType = artworkMimeType, format = format, editable = editable,
            // Hostile TLEN/mvhd/granule values overflowed into negative or
            // absurd durations; 30 days bounds every downstream computation.
            durationMs = durationMs.coerceIn(0L, 30L * 24 * 60 * 60 * 1000),
        )

        /** Fills still-empty fields from [other] (lower-priority source). */
        fun fillFrom(other: Fields) {
            if (title.isEmpty()) title = other.title
            if (artist.isEmpty()) artist = other.artist
            if (album.isEmpty()) album = other.album
            if (albumArtist.isEmpty()) albumArtist = other.albumArtist
            if (genre.isEmpty()) genre = other.genre
            if (composer.isEmpty()) composer = other.composer
            if (year == 0) year = other.year
            if (trackNumber == 0) trackNumber = other.trackNumber
            if (discNumber == 0) discNumber = other.discNumber
            if (lyrics.isEmpty()) lyrics = other.lyrics
            if (artwork == null) {
                artwork = other.artwork
                artworkMimeType = other.artworkMimeType
            }
            if (durationMs == 0L) durationMs = other.durationMs
        }
    }

    // ---------------------------------------------------------- byte helpers

    private fun ByteArray.u8(offset: Int): Int = this[offset].toInt() and 0xFF

    private fun ByteArray.be16(offset: Int): Int = (u8(offset) shl 8) or u8(offset + 1)

    private fun ByteArray.be32(offset: Int): Long =
        (u8(offset).toLong() shl 24) or (u8(offset + 1).toLong() shl 16) or
            (u8(offset + 2).toLong() shl 8) or u8(offset + 3).toLong()

    private fun ByteArray.be24(offset: Int): Int =
        (u8(offset) shl 16) or (u8(offset + 1) shl 8) or u8(offset + 2)

    private fun ByteArray.le16(offset: Int): Int = u8(offset) or (u8(offset + 1) shl 8)

    private fun ByteArray.le32(offset: Int): Long =
        u8(offset).toLong() or (u8(offset + 1).toLong() shl 8) or
            (u8(offset + 2).toLong() shl 16) or (u8(offset + 3).toLong() shl 24)

    private fun ByteArray.le64(offset: Int): Long {
        var value = 0L
        for (i in 7 downTo 0) value = (value shl 8) or u8(offset + i).toLong()
        return value
    }

    /** Synchsafe 28-bit integer, or -1 when a byte has its high bit set. */
    private fun ByteArray.synchsafe(offset: Int): Int {
        var value = 0
        for (i in 0 until 4) {
            val b = u8(offset + i)
            if (b and 0x80 != 0) return -1
            value = (value shl 7) or b
        }
        return value
    }

    private fun ByteArray.ascii(offset: Int, length: Int): String {
        if (offset < 0 || offset + length > size) return ""
        return String(this, offset, length, Charsets.ISO_8859_1)
    }

    private fun ByteArray.startsWithAscii(offset: Int, text: String): Boolean =
        ascii(offset, text.length) == text

    private fun ByteArrayOutputStream.writeBe32(value: Long) {
        write(((value ushr 24) and 0xFF).toInt())
        write(((value ushr 16) and 0xFF).toInt())
        write(((value ushr 8) and 0xFF).toInt())
        write((value and 0xFF).toInt())
    }

    private fun ByteArrayOutputStream.writeLe32(value: Long) {
        write((value and 0xFF).toInt())
        write(((value ushr 8) and 0xFF).toInt())
        write(((value ushr 16) and 0xFF).toInt())
        write(((value ushr 24) and 0xFF).toInt())
    }

    private fun ByteArrayOutputStream.writeSynchsafe(value: Int) {
        write((value ushr 21) and 0x7F)
        write((value ushr 14) and 0x7F)
        write((value ushr 7) and 0x7F)
        write(value and 0x7F)
    }

    private fun decodeUtf8Strict(bytes: ByteArray, offset: Int, length: Int): String? = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes, offset, length)).toString()
    } catch (e: Exception) {
        null
    }

    private fun cleanText(value: String, cap: Int = MAX_TEXT_CHARS): String =
        value.replace("\u0000", "").trim().take(cap)

    private fun parseLeadingInt(value: String): Int =
        value.trim().takeWhile { it.isDigit() }.toIntOrNull() ?: 0

    private fun parseYear(value: String): Int {
        val digits = Regex("""\d{4}""").find(value)?.value?.toIntOrNull() ?: return 0
        return if (digits in 1..9999) digits else 0
    }

    private fun sniffArtworkMime(bytes: ByteArray): String? = when {
        bytes.size >= 3 && bytes.u8(0) == 0xFF && bytes.u8(1) == 0xD8 && bytes.u8(2) == 0xFF ->
            "image/jpeg"
        bytes.size >= 8 && bytes.u8(0) == 0x89 && bytes.ascii(1, 3) == "PNG" -> "image/png"
        bytes.size >= 6 && (bytes.ascii(0, 6) == "GIF87a" || bytes.ascii(0, 6) == "GIF89a") ->
            "image/gif"
        bytes.size >= 12 && bytes.ascii(0, 4) == "RIFF" && bytes.ascii(8, 4) == "WEBP" ->
            "image/webp"
        bytes.size >= 2 && bytes.ascii(0, 2) == "BM" -> "image/bmp"
        else -> null
    }

    private val genreNames: List<String> = (
        "Blues|Classic Rock|Country|Dance|Disco|Funk|Grunge|Hip-Hop|Jazz|Metal|New Age|" +
            "Oldies|Other|Pop|R&B|Rap|Reggae|Rock|Techno|Industrial|Alternative|Ska|" +
            "Death Metal|Pranks|Soundtrack|Euro-Techno|Ambient|Trip-Hop|Vocal|Jazz+Funk|" +
            "Fusion|Trance|Classical|Instrumental|Acid|House|Game|Sound Clip|Gospel|Noise|" +
            "AlternRock|Bass|Soul|Punk|Space|Meditative|Instrumental Pop|Instrumental Rock|" +
            "Ethnic|Gothic|Darkwave|Techno-Industrial|Electronic|Pop-Folk|Eurodance|Dream|" +
            "Southern Rock|Comedy|Cult|Gangsta|Top 40|Christian Rap|Pop/Funk|Jungle|" +
            "Native American|Cabaret|New Wave|Psychadelic|Rave|Showtunes|Trailer|Lo-Fi|" +
            "Tribal|Acid Punk|Acid Jazz|Polka|Retro|Musical|Rock & Roll|Hard Rock|Folk|" +
            "Folk-Rock|National Folk|Swing|Fast Fusion|Bebob|Latin|Revival|Celtic|Bluegrass|" +
            "Avantgarde|Gothic Rock|Progressive Rock|Psychedelic Rock|Symphonic Rock|" +
            "Slow Rock|Big Band|Chorus|Easy Listening|Acoustic|Humour|Speech|Chanson|Opera|" +
            "Chamber Music|Sonata|Symphony|Booty Bass|Primus|Porn Groove|Satire|Slow Jam|" +
            "Club|Tango|Samba|Folklore|Ballad|Power Ballad|Rhythmic Soul|Freestyle|Duet|" +
            "Punk Rock|Drum Solo|Acapella|Euro-House|Dance Hall"
        ).split('|')

    private fun resolveGenre(raw: String): String {
        val value = raw.trim()
        val coded = Regex("""^\((\d+)\)(.*)$""").matchEntire(value)
        if (coded != null) {
            val rest = coded.groupValues[2].trim()
            if (rest.isNotEmpty()) return rest
            val index = coded.groupValues[1].toIntOrNull() ?: return value
            return genreNames.getOrNull(index) ?: value
        }
        if (value.isNotEmpty() && value.all { it.isDigit() }) {
            // toInt() on a 20-digit genre threw and read() discarded ALL tags.
            return value.toIntOrNull()?.let { genreNames.getOrNull(it) } ?: value
        }
        return value
    }

    // ------------------------------------------------------------------ ID3

    private class Id3Frame(val id: String, val flags: Int, val payload: ByteArray)

    private class Id3Parsed(
        val version: Int,
        val frames: List<Id3Frame>,
        val bodySize: Int,
        val audioStart: Int,
        val truncated: Boolean,
        val fields: Fields,
    )

    private val id3v22FrameMap = mapOf(
        "TT2" to "TIT2", "TP1" to "TPE1", "TAL" to "TALB", "TP2" to "TPE2",
        "TCO" to "TCON", "TCM" to "TCOM", "TYE" to "TYER", "TRK" to "TRCK",
        "TPA" to "TPOS", "ULT" to "USLT", "SLT" to "SYLT", "PIC" to "APIC",
        "TLE" to "TLEN",
    )

    /** Parses an ID3v2 tag at [offset]; null when no valid header is present. */
    private fun parseId3(bytes: ByteArray, offset: Int, limit: Int): Id3Parsed? {
        if (offset + 10 > limit || !bytes.startsWithAscii(offset, "ID3")) return null
        val version = bytes.u8(offset + 3)
        if (version !in 2..4) return null
        val flags = bytes.u8(offset + 5)
        val bodySize = bytes.synchsafe(offset + 6)
        if (bodySize < 0) return null
        val bodyStart = offset + 10
        val declaredEnd = bodyStart.toLong() + bodySize
        val truncated = declaredEnd > limit
        val bodyEnd = minOf(declaredEnd, limit.toLong()).toInt()
        var audioStart = bodyEnd
        if (version == 4 && flags and 0x10 != 0 && !truncated) {
            audioStart = minOf(bodyEnd + 10, limit)
        }

        var body = bytes.copyOfRange(bodyStart, bodyEnd)
        if (flags and 0x80 != 0) body = deunsynchronise(body)

        var pos = 0
        if (flags and 0x40 != 0 && version >= 3) {
            // Extended header.
            pos = if (version == 3) {
                if (body.size >= 4) 4 + body.be32(0).toInt() else body.size
            } else {
                if (body.size >= 4) body.synchsafe(0).coerceAtLeast(0) else body.size
            }
            if (pos < 0 || pos > body.size) pos = body.size
        }

        val frames = ArrayList<Id3Frame>()
        while (frames.size < MAX_FRAMES) {
            if (version == 2) {
                if (pos + 6 > body.size) break
                val id = body.ascii(pos, 3)
                if (id.all { it == '\u0000' }) break
                if (!id.all { it in 'A'..'Z' || it in '0'..'9' }) break
                val size = body.be24(pos + 3)
                if (size < 0 || pos + 6 + size > body.size) break
                val payload = body.copyOfRange(pos + 6, pos + 6 + size)
                frames.add(Id3Frame(id3v22FrameMap[id] ?: id, 0, payload))
                pos += 6 + size
            } else {
                if (pos + 10 > body.size) break
                val id = body.ascii(pos, 4)
                if (id.all { it == '\u0000' }) break
                if (!id.all { it in 'A'..'Z' || it in '0'..'9' }) break
                val size = if (version == 4) body.synchsafe(pos + 4)
                    else body.be32(pos + 4).toInt()
                if (size < 0 || pos + 10 + size > body.size) break
                val frameFlags = body.be16(pos + 8)
                var payload = body.copyOfRange(pos + 10, pos + 10 + size)
                if (version == 4 && frameFlags and 0x0002 != 0) {
                    payload = deunsynchronise(payload)
                }
                frames.add(Id3Frame(id, frameFlags, payload))
                pos += 10 + size
            }
        }

        return Id3Parsed(
            version = version,
            frames = frames,
            bodySize = bodySize,
            audioStart = audioStart,
            truncated = truncated,
            fields = id3Fields(frames),
        )
    }

    private fun deunsynchronise(body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(body.size)
        var i = 0
        while (i < body.size) {
            out.write(body[i].toInt())
            if (body.u8(i) == 0xFF && i + 1 < body.size && body.u8(i + 1) == 0x00) i++
            i++
        }
        return out.toByteArray()
    }

    /** Decodes ID3 text payload (first byte = encoding) into values. */
    private fun decodeId3Text(payload: ByteArray, offset: Int = 1): List<String> {
        if (payload.isEmpty() || offset > payload.size) return emptyList()
        val encoding = payload.u8(0)
        val data = payload.copyOfRange(minOf(offset, payload.size), payload.size)
        val text = decodeId3String(data, encoding)
        return text.split('\u0000').map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun decodeId3String(data: ByteArray, encoding: Int): String = when (encoding) {
        0 -> String(data, Charsets.ISO_8859_1)
        1 -> when {
            data.size >= 2 && data.u8(0) == 0xFF && data.u8(1) == 0xFE ->
                String(data, 2, data.size - 2, Charset.forName("UTF-16LE"))
            data.size >= 2 && data.u8(0) == 0xFE && data.u8(1) == 0xFF ->
                String(data, 2, data.size - 2, Charset.forName("UTF-16BE"))
            else -> String(data, Charset.forName("UTF-16BE"))
        }
        2 -> String(data, Charset.forName("UTF-16BE"))
        else -> String(data, Charsets.UTF_8)
    }

    /** Index just past a NUL terminator (double NUL for UTF-16 encodings). */
    private fun findTerminator(data: ByteArray, start: Int, encoding: Int): Int {
        if (encoding == 1 || encoding == 2) {
            var i = start
            while (i + 1 < data.size) {
                if (data[i].toInt() == 0 && data[i + 1].toInt() == 0) return i + 2
                i += 2
            }
            return data.size
        }
        var i = start
        while (i < data.size) {
            if (data[i].toInt() == 0) return i + 1
            i++
        }
        return data.size
    }

    private fun id3Fields(frames: List<Id3Frame>): Fields {
        val fields = Fields()
        var yearFromTdrc = 0
        var yearFromTyer = 0
        var bestArtwork: ByteArray? = null
        var bestArtworkMime: String? = null
        var bestArtworkIsFront = false
        var syncedLyrics = ""

        for (frame in frames) {
            when (frame.id) {
                "TIT2" -> if (fields.title.isEmpty()) {
                    fields.title = cleanText(decodeId3Text(frame.payload).firstOrNull() ?: "")
                }
                "TPE1" -> if (fields.artist.isEmpty()) {
                    fields.artist = cleanText(decodeId3Text(frame.payload).joinToString("; "))
                }
                "TALB" -> if (fields.album.isEmpty()) {
                    fields.album = cleanText(decodeId3Text(frame.payload).firstOrNull() ?: "")
                }
                "TPE2" -> if (fields.albumArtist.isEmpty()) {
                    fields.albumArtist =
                        cleanText(decodeId3Text(frame.payload).joinToString("; "))
                }
                "TCON" -> if (fields.genre.isEmpty()) {
                    fields.genre = resolveGenre(decodeId3Text(frame.payload).firstOrNull() ?: "")
                }
                "TCOM" -> if (fields.composer.isEmpty()) {
                    fields.composer = cleanText(decodeId3Text(frame.payload).joinToString("; "))
                }
                "TYER" -> if (yearFromTyer == 0) {
                    yearFromTyer = parseYear(decodeId3Text(frame.payload).firstOrNull() ?: "")
                }
                "TDRC", "TDOR" -> if (yearFromTdrc == 0) {
                    yearFromTdrc = parseYear(decodeId3Text(frame.payload).firstOrNull() ?: "")
                }
                "TRCK" -> if (fields.trackNumber == 0) {
                    fields.trackNumber =
                        parseLeadingInt(decodeId3Text(frame.payload).firstOrNull() ?: "")
                }
                "TPOS" -> if (fields.discNumber == 0) {
                    fields.discNumber =
                        parseLeadingInt(decodeId3Text(frame.payload).firstOrNull() ?: "")
                }
                "TLEN" -> if (fields.durationMs == 0L) {
                    fields.durationMs =
                        (decodeId3Text(frame.payload).firstOrNull() ?: "")
                            .trim().toLongOrNull()?.coerceAtLeast(0) ?: 0L
                }
                "USLT" -> if (fields.lyrics.isEmpty()) {
                    fields.lyrics = parseUslt(frame.payload)
                }
                "SYLT" -> if (syncedLyrics.isEmpty()) {
                    syncedLyrics = parseSylt(frame.payload)
                }
                "APIC" -> {
                    val parsed = parseApic(frame.payload)
                    if (parsed != null && (bestArtwork == null ||
                            (parsed.isFrontCover && !bestArtworkIsFront))
                    ) {
                        bestArtwork = parsed.bytes
                        bestArtworkMime = parsed.mimeType
                        bestArtworkIsFront = parsed.isFrontCover
                    }
                }
            }
        }
        // Synced lyrics win over plain USLT: only they can highlight.
        if (syncedLyrics.isNotEmpty()) fields.lyrics = syncedLyrics
        fields.year = if (yearFromTdrc != 0) yearFromTdrc else yearFromTyer
        fields.artwork = bestArtwork
        fields.artworkMimeType = bestArtworkMime
        return fields
    }

    private fun parseUslt(payload: ByteArray): String {
        if (payload.size < 4) return ""
        val encoding = payload.u8(0)
        // encoding(1) + language(3) + descriptor + terminator + text
        val textStart = findTerminator(payload, 4, encoding)
        if (textStart >= payload.size) return ""
        val data = payload.copyOfRange(textStart, payload.size)
        return decodeId3String(data, encoding)
            .replace("\u0000", "").trim().take(MAX_LYRICS_CHARS)
    }

    /**
     * SYLT (synchronised lyrics) -> LRC text the lyrics parser already
     * understands. Only millisecond timestamps (format 2) are usable;
     * frame-based timing (format 1) needs the MPEG frame rate we do not
     * have here, so it is ignored rather than shown out of sync.
     */
    private fun parseSylt(payload: ByteArray): String {
        if (payload.size < 7) return ""
        val encoding = payload.u8(0)
        if (payload.u8(4) != 2) return ""
        // encoding(1) + language(3) + timestamp format(1) + content
        // type(1) + descriptor + terminator, then (text, timestamp)*
        var cursor = findTerminator(payload, 6, encoding)
        val out = StringBuilder()
        var lines = 0
        while (cursor < payload.size && lines < 20_000) {
            val textEnd = findTerminator(payload, cursor, encoding)
            if (textEnd > payload.size || textEnd + 4 > payload.size) break
            val termBytes = if (encoding == 1 || encoding == 2) 2 else 1
            val text = decodeId3String(
                payload.copyOfRange(cursor, maxOf(cursor, textEnd - termBytes)),
                encoding,
            ).replace("\u0000", "").replace('\n', ' ').replace('\r', ' ')
                .trim()
            val timeMs = payload.be32(textEnd)
            cursor = textEnd + 4
            if (text.isEmpty()) continue
            out.append('[').append(formatLrcTime(timeMs)).append(']')
                .append(text).append('\n')
            lines++
            if (out.length > MAX_LYRICS_CHARS) break
        }
        return if (lines >= 1) out.toString().take(MAX_LYRICS_CHARS) else ""
    }

    private class ArtworkData(val bytes: ByteArray, val mimeType: String?, val isFrontCover: Boolean)

    private fun parseApic(payload: ByteArray): ArtworkData? {
        if (payload.size < 4) return null
        val encoding = payload.u8(0)
        val mimeEnd = findTerminator(payload, 1, 0)
        if (mimeEnd >= payload.size) return null
        val mime = payload.ascii(1, mimeEnd - 2).trim().lowercase()
            .takeIf { it.isNotEmpty() && it != "-->" }
        val pictureType = payload.u8(mimeEnd)
        val dataStart = findTerminator(payload, mimeEnd + 1, encoding)
        if (dataStart >= payload.size) return null
        val image = payload.copyOfRange(dataStart, payload.size)
        if (image.isEmpty() || image.size > MAX_ARTWORK_BYTES) return null
        return ArtworkData(image, mime ?: sniffArtworkMime(image), pictureType == 3)
    }

    private fun encodeId3TextPayload(version: Int, value: String): ByteArray {
        val out = ByteArrayOutputStream()
        if (version == 4) {
            out.write(3)
            out.write(value.toByteArray(Charsets.UTF_8))
        } else {
            // UTF-8 is not defined for ID3v2.3; UTF-16 with BOM is.
            out.write(1)
            out.write(0xFF)
            out.write(0xFE)
            out.write(value.toByteArray(Charset.forName("UTF-16LE")))
        }
        return out.toByteArray()
    }

    private fun encodeUsltPayload(version: Int, lyrics: String): ByteArray {
        val out = ByteArrayOutputStream()
        if (version == 4) {
            out.write(3)
            out.write("eng".toByteArray(Charsets.US_ASCII))
            out.write(0) // empty descriptor
            out.write(lyrics.toByteArray(Charsets.UTF_8))
        } else {
            out.write(1)
            out.write("eng".toByteArray(Charsets.US_ASCII))
            out.write(0)
            out.write(0) // empty UTF-16 descriptor
            out.write(0xFF)
            out.write(0xFE)
            out.write(lyrics.toByteArray(Charset.forName("UTF-16LE")))
        }
        return out.toByteArray()
    }

    /**
     * SYLT payload: encoding + language + timestamp format 2 (absolute
     * milliseconds) + content type 1 (lyrics) + empty descriptor, then
     * (text, terminator, big-endian millisecond timestamp) per line.
     * ID3v2.3 has no UTF-8, so its strings are UTF-16LE, each with its
     * own BOM as the encoding byte promises.
     */
    private fun encodeSyltPayload(
        version: Int,
        lines: List<Pair<Long, String>>,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        if (version == 4) {
            out.write(3) // UTF-8
            out.write("eng".toByteArray(Charsets.US_ASCII))
            out.write(2) // timestamps are milliseconds
            out.write(1) // content type: lyrics
            out.write(0) // empty descriptor
            for ((timeMs, text) in lines) {
                out.write(text.toByteArray(Charsets.UTF_8))
                out.write(0)
                out.writeBe32(timeMs.coerceIn(0L, 0xFFFF_FFFFL))
            }
        } else {
            out.write(1) // UTF-16 with BOM
            out.write("eng".toByteArray(Charsets.US_ASCII))
            out.write(2)
            out.write(1)
            out.write(0)
            out.write(0) // empty UTF-16 descriptor
            for ((timeMs, text) in lines) {
                out.write(0xFF)
                out.write(0xFE)
                out.write(text.toByteArray(Charset.forName("UTF-16LE")))
                out.write(0)
                out.write(0)
                out.writeBe32(timeMs.coerceIn(0L, 0xFFFF_FFFFL))
            }
        }
        return out.toByteArray()
    }

    private fun encodeApicPayload(image: ByteArray, mimeType: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0) // Latin-1 descriptor encoding
        out.write(mimeType.toByteArray(Charsets.US_ASCII))
        out.write(0)
        out.write(3) // front cover
        out.write(0) // empty descriptor
        out.write(image)
        return out.toByteArray()
    }

    /**
     * Builds a complete ID3v2 tag applying [changes] over [existing] frames.
     * Frames for untouched fields (known or unknown) are copied exactly;
     * frames for changed fields are replaced. [current] supplies the existing
     * artwork for a MIME-type-only change.
     */
    private fun buildId3Tag(
        existing: Id3Parsed?,
        version: Int,
        changes: TagChanges,
        current: AudioTags,
        // WAV keeps LRC text as-is in USLT instead of splitting it into
        // SYLT + plain USLT the way MP3 does.
        syltLyrics: Boolean = true,
    ): ByteArray {
        val removedIds = HashSet<String>()
        val newFrames = ArrayList<Id3Frame>()

        fun textField(ids: List<String>, writeId: String, value: String?) {
            if (value == null) return
            removedIds.addAll(ids)
            if (value.isNotEmpty()) {
                newFrames.add(Id3Frame(writeId, 0, encodeId3TextPayload(version, value)))
            }
        }

        textField(listOf("TIT2"), "TIT2", changes.title)
        textField(listOf("TPE1"), "TPE1", changes.artist)
        textField(listOf("TALB"), "TALB", changes.album)
        textField(listOf("TPE2"), "TPE2", changes.albumArtist)
        textField(listOf("TCON"), "TCON", changes.genre)
        textField(listOf("TCOM"), "TCOM", changes.composer)
        if (changes.year != null) {
            removedIds.addAll(listOf("TYER", "TDRC", "TDOR"))
            if (changes.year > 0) {
                val id = if (version == 4) "TDRC" else "TYER"
                newFrames.add(
                    Id3Frame(id, 0, encodeId3TextPayload(version, "%04d".format(changes.year))),
                )
            }
        }
        if (changes.trackNumber != null) {
            removedIds.add("TRCK")
            if (changes.trackNumber > 0) {
                newFrames.add(
                    Id3Frame(
                        "TRCK", 0,
                        encodeId3TextPayload(version, changes.trackNumber.toString()),
                    ),
                )
            }
        }
        if (changes.discNumber != null) {
            removedIds.add("TPOS")
            if (changes.discNumber > 0) {
                newFrames.add(
                    Id3Frame(
                        "TPOS", 0,
                        encodeId3TextPayload(version, changes.discNumber.toString()),
                    ),
                )
            }
        }
        if (changes.lyrics != null) {
            // Both lyric frames go, whichever kind replaces them: a stale
            // SYLT would keep winning over a new plain USLT on read.
            removedIds.add("USLT")
            removedIds.add("SYLT")
            if (changes.lyrics.isNotEmpty()) {
                val synced = if (syltLyrics) parseSyncedLyrics(changes.lyrics) else null
                if (synced != null) {
                    newFrames.add(
                        Id3Frame("SYLT", 0, encodeSyltPayload(version, synced.lines)),
                    )
                    // Plain text alongside, for players without SYLT.
                    if (synced.plainText.isNotEmpty()) {
                        newFrames.add(
                            Id3Frame(
                                "USLT", 0,
                                encodeUsltPayload(version, synced.plainText),
                            ),
                        )
                    }
                } else {
                    newFrames.add(
                        Id3Frame("USLT", 0, encodeUsltPayload(version, changes.lyrics)),
                    )
                }
            }
        }
        val artworkChanged = changes.removeArtwork || changes.artwork != null ||
            changes.artworkMimeType != null
        if (artworkChanged) {
            removedIds.add("APIC")
            val image = if (changes.removeArtwork) null
                else changes.artwork ?: current.artwork
            if (image != null) {
                val mime = changes.artworkMimeType ?: sniffArtworkMime(image)
                    ?: current.artworkMimeType ?: "image/jpeg"
                newFrames.add(Id3Frame("APIC", 0, encodeApicPayload(image, mime)))
            }
        }

        val body = ByteArrayOutputStream()
        val kept = existing?.frames.orEmpty().filter { it.id !in removedIds }
        for (frame in kept + newFrames) {
            body.write(frame.id.toByteArray(Charsets.US_ASCII))
            if (version == 4) body.writeSynchsafe(frame.payload.size)
            else body.writeBe32(frame.payload.size.toLong())
            val outFlags = if (version == 4) frame.flags and 0x0002.inv() else frame.flags
            body.write((outFlags ushr 8) and 0xFF)
            body.write(outFlags and 0xFF)
            body.write(frame.payload)
        }
        // Keep the original tag size when the new body fits, so the audio
        // offset does not move; otherwise no padding.
        val originalBodySize = existing?.bodySize ?: 0
        if (body.size() < originalBodySize) {
            body.write(ByteArray(originalBodySize - body.size()))
        }

        val tag = ByteArrayOutputStream()
        tag.write("ID3".toByteArray(Charsets.US_ASCII))
        tag.write(version)
        tag.write(0)
        tag.write(0) // flags: no unsynchronisation / extended header / footer
        tag.writeSynchsafe(body.size())
        tag.write(body.toByteArray())
        return tag.toByteArray()
    }

    // ------------------------------------------------------------------ MP3

    private fun readMp3(bytes: ByteArray): AudioTags {
        val parsed = parseId3(bytes, 0, bytes.size)
        if (parsed != null) {
            val editable = parsed.version in 3..4 && !parsed.truncated
            return parsed.fields.toTags(AudioTagFormat.MP3_ID3, editable)
        }
        // ID3v1 trailer fallback.
        val fields = Fields()
        if (bytes.size >= 128 && bytes.startsWithAscii(bytes.size - 128, "TAG")) {
            val base = bytes.size - 128
            fun field(offset: Int, length: Int): String =
                cleanText(bytes.ascii(base + offset, length).trim('\u0000', ' '))
            fields.title = field(3, 30)
            fields.artist = field(33, 30)
            fields.album = field(63, 30)
            fields.year = parseYear(field(93, 4))
            if (bytes.u8(base + 125) == 0 && bytes.u8(base + 126) != 0) {
                fields.trackNumber = bytes.u8(base + 126)
            }
            fields.genre = genreNames.getOrNull(bytes.u8(base + 127)) ?: ""
        }
        return fields.toTags(AudioTagFormat.MP3_ID3, editable = isMp3FrameSync(bytes, 0))
    }

    private fun writeMp3(original: ByteArray, changes: TagChanges, current: AudioTags): ByteArray? {
        val hasId3Header = original.size >= 3 && original.startsWithAscii(0, "ID3")
        val parsed = if (hasId3Header) parseId3(original, 0, original.size) else null
        if (hasId3Header && parsed == null) return null
        if (parsed != null && (parsed.truncated || parsed.version !in 3..4)) return null
        val audioStart: Int
        val version: Int
        if (parsed != null) {
            audioStart = parsed.audioStart
            version = parsed.version
        } else {
            // Headerless MP3: only prepend a tag to a real MPEG audio stream.
            if (!isMp3FrameSync(original, 0)) return null
            audioStart = 0
            version = 4
        }
        val tag = buildId3Tag(parsed, version, changes, current)
        val out = ByteArrayOutputStream(tag.size + (original.size - audioStart))
        out.write(tag)
        out.write(original, audioStart, original.size - audioStart)
        return out.toByteArray()
    }

    // ----------------------------------------------------------------- FLAC

    private class FlacBlock(val type: Int, val data: ByteArray)

    private class FlacParsed(
        val blocks: List<FlacBlock>,
        val audioStart: Int,
        val valid: Boolean,
        val vendor: String,
        val commentEntries: List<Pair<String, String>>,
        val fields: Fields,
    )

    private fun parseFlac(bytes: ByteArray): FlacParsed? {
        if (bytes.size < 4 || !bytes.startsWithAscii(0, "fLaC")) return null
        val blocks = ArrayList<FlacBlock>()
        var offset = 4
        var sawLast = false
        var truncated = false
        var metadataBytes = 0L
        while (offset + 4 <= bytes.size && blocks.size < MAX_FRAMES) {
            val header = bytes.u8(offset)
            val isLast = header and 0x80 != 0
            val type = header and 0x7F
            val length = bytes.be24(offset + 1)
            // Every block is copied; a file with no last-block flag used
            // to copy its entire audio payload block by block.
            metadataBytes += length
            if (type == 127 || offset + 4L + length > bytes.size ||
                metadataBytes > MAX_METADATA_BYTES
            ) {
                truncated = true
                break
            }
            blocks.add(FlacBlock(type, bytes.copyOfRange(offset + 4, offset + 4 + length)))
            offset += 4 + length
            if (isLast) {
                sawLast = true
                break
            }
        }
        if (blocks.isEmpty()) {
            return FlacParsed(blocks, offset, false, "", emptyList(), Fields())
        }
        val valid = sawLast && !truncated &&
            blocks[0].type == 0 && blocks[0].data.size == 34

        val fields = Fields()
        var vendor = ""
        var entries: List<Pair<String, String>> = emptyList()
        var bestArtwork: ArtworkData? = null
        for (block in blocks) {
            when (block.type) {
                0 -> if (fields.durationMs == 0L) {
                    fields.durationMs = flacDurationMs(block.data)
                }
                4 -> {
                    val comment = parseVorbisComment(block.data, 0)
                    if (comment != null) {
                        if (vendor.isEmpty()) vendor = comment.first
                        if (entries.isEmpty()) entries = comment.second
                        applyVorbisEntries(fields, comment.second)
                    }
                }
                6 -> {
                    val picture = parseFlacPicture(block.data)
                    if (picture != null && (bestArtwork == null ||
                            (picture.isFrontCover && !bestArtwork.isFrontCover))
                    ) {
                        bestArtwork = picture
                    }
                }
            }
        }
        if (bestArtwork != null) {
            // A real PICTURE block wins over a METADATA_BLOCK_PICTURE entry.
            fields.artwork = bestArtwork.bytes
            fields.artworkMimeType = bestArtwork.mimeType
        }
        return FlacParsed(blocks, offset, valid, vendor, entries, fields)
    }

    private fun flacDurationMs(streamInfo: ByteArray): Long {
        if (streamInfo.size < 34) return 0
        // After min/max blocksize+framesize (10 bytes): 20-bit sample rate,
        // 3-bit channels-1, 5-bit bps-1, 36-bit total samples.
        val sampleRate = (streamInfo.u8(10) shl 12) or (streamInfo.u8(11) shl 4) or
            (streamInfo.u8(12) ushr 4)
        if (sampleRate <= 0) return 0
        var totalSamples = (streamInfo.u8(13) and 0x0F).toLong()
        for (i in 14..17) totalSamples = (totalSamples shl 8) or streamInfo.u8(i).toLong()
        if (totalSamples <= 0) return 0
        return totalSamples * 1000L / sampleRate
    }

    /**
     * Vorbis comment body at [offset]: vendor length+string, entry count,
     * then length-prefixed "KEY=value" UTF-8 entries. Returns vendor to
     * entries, or null when the structure is invalid.
     */
    private fun parseVorbisComment(
        data: ByteArray,
        offset: Int,
    ): Pair<String, List<Pair<String, String>>>? {
        var pos = offset
        fun readLe32(): Long? {
            if (pos + 4 > data.size) return null
            val value = data.le32(pos)
            pos += 4
            return value
        }
        val vendorLength = readLe32() ?: return null
        if (vendorLength < 0 || vendorLength > data.size - pos) return null
        val vendor = String(data, pos, vendorLength.toInt(), Charsets.UTF_8)
        pos += vendorLength.toInt()
        val count = readLe32() ?: return null
        if (count < 0 || count > MAX_FRAMES) return null
        val entries = ArrayList<Pair<String, String>>()
        repeat(count.toInt()) {
            val length = readLe32() ?: return null
            if (length < 0 || length > data.size - pos) return null
            val entry = String(data, pos, length.toInt(), Charsets.UTF_8)
            pos += length.toInt()
            val eq = entry.indexOf('=')
            if (eq > 0) {
                entries.add(entry.substring(0, eq) to entry.substring(eq + 1))
            }
        }
        return vendor to entries
    }

    private fun applyVorbisEntries(fields: Fields, entries: List<Pair<String, String>>) {
        val byKey = HashMap<String, MutableList<String>>()
        for ((key, value) in entries) {
            byKey.getOrPut(key.uppercase()) { ArrayList() }.add(value)
        }
        fun first(vararg keys: String): String {
            for (key in keys) {
                val value = byKey[key]?.firstOrNull { it.isNotBlank() }
                if (value != null) return cleanText(value, MAX_LYRICS_CHARS)
            }
            return ""
        }
        fun joined(key: String): String =
            byKey[key]?.filter { it.isNotBlank() }?.joinToString("; ")?.let { cleanText(it) } ?: ""

        if (fields.title.isEmpty()) fields.title = first("TITLE")
        if (fields.artist.isEmpty()) fields.artist = joined("ARTIST")
        if (fields.album.isEmpty()) fields.album = first("ALBUM")
        if (fields.albumArtist.isEmpty()) {
            fields.albumArtist = first("ALBUMARTIST", "ALBUM ARTIST", "ALBUM_ARTIST")
        }
        if (fields.genre.isEmpty()) fields.genre = first("GENRE")
        if (fields.composer.isEmpty()) fields.composer = joined("COMPOSER")
        if (fields.year == 0) fields.year = parseYear(first("DATE", "YEAR"))
        if (fields.trackNumber == 0) {
            fields.trackNumber = parseLeadingInt(first("TRACKNUMBER", "TRACK"))
        }
        if (fields.discNumber == 0) {
            fields.discNumber = parseLeadingInt(first("DISCNUMBER", "DISC"))
        }
        if (fields.lyrics.isEmpty()) {
            fields.lyrics = first("LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS")
        }
        // Embedded cover in Ogg comments (FLAC picture block, base64).
        if (fields.artwork == null) {
            val encoded = byKey["METADATA_BLOCK_PICTURE"]?.firstOrNull()
            if (encoded != null) {
                try {
                    val decoded = Base64.getDecoder().decode(encoded.trim())
                    val picture = parseFlacPicture(decoded)
                    if (picture != null) {
                        fields.artwork = picture.bytes
                        fields.artworkMimeType = picture.mimeType
                    }
                } catch (e: Exception) {
                    // Invalid base64 cover: ignore, keep the text tags.
                }
            }
        }
    }

    private fun parseFlacPicture(data: ByteArray): ArtworkData? {
        var pos = 0
        fun readBe32(): Long? {
            if (pos + 4 > data.size) return null
            val value = data.be32(pos)
            pos += 4
            return value
        }
        val pictureType = readBe32() ?: return null
        val mimeLength = readBe32() ?: return null
        if (mimeLength < 0 || mimeLength > data.size - pos) return null
        val mime = data.ascii(pos, mimeLength.toInt()).trim().lowercase()
            .takeIf { it.isNotEmpty() && it != "-->" }
        pos += mimeLength.toInt()
        val descriptionLength = readBe32() ?: return null
        if (descriptionLength < 0 || descriptionLength > data.size - pos) return null
        pos += descriptionLength.toInt()
        if (pos + 16 > data.size) return null
        pos += 16 // width, height, depth, colours
        val imageLength = readBe32() ?: return null
        if (imageLength <= 0 || imageLength > MAX_ARTWORK_BYTES ||
            imageLength > data.size - pos
        ) {
            return null
        }
        val image = data.copyOfRange(pos, pos + imageLength.toInt())
        return ArtworkData(image, mime ?: sniffArtworkMime(image), pictureType == 3L)
    }

    private fun buildFlacPicture(image: ByteArray, mimeType: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.writeBe32(3) // front cover
        val mime = mimeType.toByteArray(Charsets.US_ASCII)
        out.writeBe32(mime.size.toLong())
        out.write(mime)
        out.writeBe32(0) // description
        repeat(4) { out.writeBe32(0) } // width/height/depth/colours unknown
        out.writeBe32(image.size.toLong())
        out.write(image)
        return out.toByteArray()
    }

    private fun readFlac(bytes: ByteArray): AudioTags {
        val parsed = parseFlac(bytes)
            ?: return AudioTags(format = AudioTagFormat.FLAC, editable = false)
        return parsed.fields.toTags(AudioTagFormat.FLAC, editable = parsed.valid)
    }

    private fun writeFlac(
        original: ByteArray,
        changes: TagChanges,
        current: AudioTags,
    ): ByteArray? {
        val parsed = parseFlac(original) ?: return null
        if (!parsed.valid) return null

        val commentKeysToRemove = HashSet<String>()
        val newEntries = ArrayList<Pair<String, String>>()
        fun entry(keys: List<String>, writeKey: String, value: String?) {
            if (value == null) return
            commentKeysToRemove.addAll(keys)
            if (value.isNotEmpty()) newEntries.add(writeKey to value)
        }
        entry(listOf("TITLE"), "TITLE", changes.title)
        entry(listOf("ARTIST"), "ARTIST", changes.artist)
        entry(listOf("ALBUM"), "ALBUM", changes.album)
        entry(
            listOf("ALBUMARTIST", "ALBUM ARTIST", "ALBUM_ARTIST"),
            "ALBUMARTIST", changes.albumArtist,
        )
        entry(listOf("GENRE"), "GENRE", changes.genre)
        entry(listOf("COMPOSER"), "COMPOSER", changes.composer)
        if (changes.year != null) {
            entry(
                listOf("DATE", "YEAR"), "DATE",
                if (changes.year > 0) "%04d".format(changes.year) else "",
            )
        }
        if (changes.trackNumber != null) {
            entry(
                listOf("TRACKNUMBER", "TRACK"), "TRACKNUMBER",
                if (changes.trackNumber > 0) changes.trackNumber.toString() else "",
            )
        }
        if (changes.discNumber != null) {
            entry(
                listOf("DISCNUMBER", "DISC"), "DISCNUMBER",
                if (changes.discNumber > 0) changes.discNumber.toString() else "",
            )
        }
        entry(
            listOf("LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS"),
            "LYRICS", changes.lyrics,
        )
        val artworkChanged = changes.removeArtwork || changes.artwork != null ||
            changes.artworkMimeType != null
        if (artworkChanged &&
            parsed.commentEntries.any { it.first.uppercase() == "METADATA_BLOCK_PICTURE" }
        ) {
            commentKeysToRemove.add("METADATA_BLOCK_PICTURE")
        }
        val commentChanged = commentKeysToRemove.isNotEmpty()

        val blocks = parsed.blocks.toMutableList()

        if (commentChanged) {
            val keptEntries = parsed.commentEntries.filter {
                it.first.uppercase() !in commentKeysToRemove
            }
            val vendor = parsed.vendor.ifEmpty { "Navora" }
            val commentData = ByteArrayOutputStream()
            val vendorBytes = vendor.toByteArray(Charsets.UTF_8)
            commentData.writeLe32(vendorBytes.size.toLong())
            commentData.write(vendorBytes)
            val allEntries = keptEntries + newEntries
            commentData.writeLe32(allEntries.size.toLong())
            for ((key, value) in allEntries) {
                val entryBytes = "$key=$value".toByteArray(Charsets.UTF_8)
                commentData.writeLe32(entryBytes.size.toLong())
                commentData.write(entryBytes)
            }
            val newBlock = FlacBlock(4, commentData.toByteArray())
            val existingIndex = blocks.indexOfFirst { it.type == 4 }
            if (existingIndex >= 0) {
                blocks[existingIndex] = newBlock
                // Drop any duplicate comment blocks (invalid in FLAC).
                var i = blocks.size - 1
                while (i > existingIndex) {
                    if (blocks[i].type == 4) blocks.removeAt(i)
                    i--
                }
            } else {
                blocks.add(1, newBlock) // right after STREAMINFO
            }
        }

        if (artworkChanged) {
            blocks.removeAll { it.type == 6 }
            val image = if (changes.removeArtwork) null
                else changes.artwork ?: current.artwork
            if (image != null) {
                val mime = changes.artworkMimeType ?: sniffArtworkMime(image)
                    ?: current.artworkMimeType ?: "image/jpeg"
                val pictureBlock = FlacBlock(6, buildFlacPicture(image, mime))
                val commentIndex = blocks.indexOfFirst { it.type == 4 }
                blocks.add(if (commentIndex >= 0) commentIndex + 1 else 1, pictureBlock)
            }
        }

        if (blocks.any { it.data.size > 0xFFFFFF }) return null
        val out = ByteArrayOutputStream()
        out.write("fLaC".toByteArray(Charsets.US_ASCII))
        blocks.forEachIndexed { index, block ->
            val lastFlag = if (index == blocks.size - 1) 0x80 else 0
            out.write(lastFlag or block.type)
            out.write((block.data.size ushr 16) and 0xFF)
            out.write((block.data.size ushr 8) and 0xFF)
            out.write(block.data.size and 0xFF)
            out.write(block.data)
        }
        // Audio frames preserved exactly.
        out.write(original, parsed.audioStart, original.size - parsed.audioStart)
        return out.toByteArray()
    }

    // ------------------------------------------------------------------ Ogg

    private enum class OggCodec { VORBIS, OPUS, UNKNOWN }

    private class OggScan(
        val codec: OggCodec,
        val packets: List<ByteArray>,
        val lastGranule: Long,
        val sampleRate: Long,
        val preSkip: Long,
    )

    private fun oggCodec(bytes: ByteArray): OggCodec = scanOgg(bytes, packetsWanted = 1).codec

    /**
     * Walks Ogg pages, reassembling the first [packetsWanted] packets of the
     * first stream and tracking its last granule position for duration.
     * Corrupt pages stop the scan; nothing throws.
     */
    private fun scanOgg(bytes: ByteArray, packetsWanted: Int): OggScan {
        val packets = ArrayList<ByteArray>()
        var codec = OggCodec.UNKNOWN
        var sampleRate = 0L
        var preSkip = 0L
        var lastGranule = -1L
        var streamSerial: Long? = null

        var offset = 0
        var pages = 0
        val packetBuffer = ByteArrayOutputStream()
        var packetOverflow = false

        while (offset + 27 <= bytes.size && pages < 2_000_000) {
            if (!bytes.startsWithAscii(offset, "OggS")) break
            val segmentCount = bytes.u8(offset + 26)
            val headerSize = 27 + segmentCount
            if (offset + headerSize > bytes.size) break
            var pageDataSize = 0
            for (i in 0 until segmentCount) pageDataSize += bytes.u8(offset + 27 + i)
            if (offset + headerSize + pageDataSize > bytes.size) break

            val granule = bytes.le64(offset + 6)
            val serial = bytes.le32(offset + 14)
            if (streamSerial == null) streamSerial = serial
            if (serial == streamSerial) {
                if (granule >= 0) lastGranule = granule
                if (packets.size < packetsWanted) {
                    var pos = offset + headerSize
                    for (i in 0 until segmentCount) {
                        val segmentSize = bytes.u8(offset + 27 + i)
                        if (!packetOverflow) {
                            if (packetBuffer.size() + segmentSize > 40 * 1024 * 1024) {
                                packetOverflow = true
                                packetBuffer.reset()
                            } else {
                                packetBuffer.write(bytes, pos, segmentSize)
                            }
                        }
                        pos += segmentSize
                        if (segmentSize < 255) {
                            if (packets.size < packetsWanted && !packetOverflow) {
                                packets.add(packetBuffer.toByteArray())
                            }
                            packetBuffer.reset()
                            packetOverflow = false
                            if (packets.size >= packetsWanted) break
                        }
                    }
                }
            }
            offset += headerSize + pageDataSize
            pages++
            // Once we have the packets and only need the codec, stop early;
            // duration scanning continues only for full reads.
            if (packetsWanted <= 1 && packets.isNotEmpty()) break
        }

        val first = packets.firstOrNull()
        if (first != null) {
            when {
                first.size >= 7 && first.u8(0) == 1 && first.ascii(1, 6) == "vorbis" -> {
                    codec = OggCodec.VORBIS
                    if (first.size >= 16) sampleRate = first.le32(12)
                }
                first.size >= 8 && first.ascii(0, 8) == "OpusHead" -> {
                    codec = OggCodec.OPUS
                    sampleRate = 48_000L // Opus granules are always 48 kHz.
                    if (first.size >= 12) preSkip = first.le16(10).toLong()
                }
            }
        }
        return OggScan(codec, packets, lastGranule, sampleRate, preSkip)
    }

    private fun readOgg(bytes: ByteArray, format: AudioTagFormat): AudioTags {
        val scan = scanOgg(bytes, packetsWanted = 2)
        val fields = Fields()
        val commentPacket = scan.packets.getOrNull(1)
        if (commentPacket != null) {
            val commentOffset = when {
                commentPacket.size >= 7 && commentPacket.u8(0) == 3 &&
                    commentPacket.ascii(1, 6) == "vorbis" -> 7
                commentPacket.size >= 8 && commentPacket.ascii(0, 8) == "OpusTags" -> 8
                else -> -1
            }
            if (commentOffset >= 0) {
                val comment = parseVorbisComment(commentPacket, commentOffset)
                if (comment != null) applyVorbisEntries(fields, comment.second)
            }
        }
        if (scan.sampleRate > 0 && scan.lastGranule > scan.preSkip) {
            fields.durationMs = (scan.lastGranule - scan.preSkip) * 1000L / scan.sampleRate
        }
        return fields.toTags(format, editable = false)
    }

    // ------------------------------------------------------------------ MP4

    private fun readMp4(bytes: ByteArray): AudioTags {
        val fields = Fields()
        var boxCount = 0

        fun parseDataAtom(start: Int, end: Int): Pair<Int, ByteArray>? {
            // data atom payload: type indicator (4) + locale (4) + value.
            if (end - start < 8) return null
            val typeIndicator = bytes.be32(start).toInt() and 0xFFFFFF
            val value = bytes.copyOfRange(start + 8, end)
            return typeIndicator to value
        }

        fun applyItem(itemType: String, dataStart: Int, dataEnd: Int) {
            val (typeIndicator, value) = parseDataAtom(dataStart, dataEnd) ?: return
            fun text(): String {
                val decoded = when (typeIndicator) {
                    2 -> String(value, Charset.forName("UTF-16BE"))
                    else -> String(value, Charsets.UTF_8)
                }
                return cleanText(decoded, MAX_LYRICS_CHARS)
            }
            when (itemType) {
                "\u00A9nam" -> if (fields.title.isEmpty()) fields.title = text()
                "\u00A9ART", "aART" -> {
                    // ©ART = artist, aART = album artist.
                    if (itemType == "aART") {
                        if (fields.albumArtist.isEmpty()) fields.albumArtist = text()
                    } else if (fields.artist.isEmpty()) {
                        fields.artist = text()
                    }
                }
                "\u00A9alb" -> if (fields.album.isEmpty()) fields.album = text()
                "\u00A9gen" -> if (fields.genre.isEmpty()) fields.genre = text()
                "gnre" -> if (fields.genre.isEmpty() && value.size >= 2) {
                    val index = value.be16(0) - 1
                    fields.genre = genreNames.getOrNull(index) ?: ""
                }
                "\u00A9day" -> if (fields.year == 0) fields.year = parseYear(text())
                "\u00A9wrt" -> if (fields.composer.isEmpty()) fields.composer = text()
                "\u00A9lyr" -> if (fields.lyrics.isEmpty()) fields.lyrics = text()
                "trkn" -> if (fields.trackNumber == 0 && value.size >= 4) {
                    fields.trackNumber = value.be16(2)
                }
                "disk" -> if (fields.discNumber == 0 && value.size >= 4) {
                    fields.discNumber = value.be16(2)
                }
                "covr" -> if (fields.artwork == null &&
                    value.isNotEmpty() && value.size <= MAX_ARTWORK_BYTES
                ) {
                    fields.artwork = value
                    fields.artworkMimeType = when (typeIndicator) {
                        13 -> "image/jpeg"
                        14 -> "image/png"
                        else -> sniffArtworkMime(value)
                    }
                }
            }
        }

        fun walk(start: Int, end: Int, depth: Int, inIlst: Boolean, itemType: String?) {
            if (depth > 8) return
            var pos = start
            while (pos + 8 <= end && boxCount < MAX_FRAMES) {
                boxCount++
                val size32 = bytes.be32(pos)
                val type = bytes.ascii(pos + 4, 4)
                var headerSize = 8
                val boxSize: Long = when (size32) {
                    1L -> {
                        if (pos + 16 > end) return
                        headerSize = 16
                        var value = 0L
                        for (i in 0 until 8) value = (value shl 8) or bytes.u8(pos + 8 + i).toLong()
                        value
                    }
                    0L -> (end - pos).toLong()
                    else -> size32
                }
                if (boxSize < headerSize || pos + boxSize > end) return
                val boxEnd = (pos + boxSize).toInt()
                val contentStart = pos + headerSize
                when {
                    inIlst && itemType != null && type == "data" ->
                        applyItem(itemType, contentStart, boxEnd)
                    type == "meta" -> walk(contentStart + 4, boxEnd, depth + 1, false, null)
                    type == "ilst" -> walk(contentStart, boxEnd, depth + 1, true, null)
                    inIlst -> walk(contentStart, boxEnd, depth + 1, true, type)
                    type == "mvhd" -> {
                        // version(1)+flags(3), then times depending on version.
                        val version = if (contentStart < boxEnd) bytes.u8(contentStart) else 0
                        val timescale: Long
                        val duration: Long
                        if (version == 1 && contentStart + 32 <= boxEnd) {
                            timescale = bytes.be32(contentStart + 20)
                            var value = 0L
                            for (i in 0 until 8) {
                                value = (value shl 8) or
                                    bytes.u8(contentStart + 24 + i).toLong()
                            }
                            duration = value
                        } else if (contentStart + 20 <= boxEnd) {
                            timescale = bytes.be32(contentStart + 12)
                            duration = bytes.be32(contentStart + 16)
                        } else {
                            timescale = 0
                            duration = 0
                        }
                        if (timescale > 0 && duration > 0 && fields.durationMs == 0L) {
                            fields.durationMs = duration * 1000L / timescale
                        }
                    }
                    type in setOf("moov", "udta", "trak", "mdia") ->
                        walk(contentStart, boxEnd, depth + 1, false, null)
                    else -> Unit
                }
                pos = boxEnd
            }
        }

        walk(0, bytes.size, 0, inIlst = false, itemType = null)
        return fields.toTags(AudioTagFormat.MP4, editable = false)
    }

    // ------------------------------------------------------------------ WAV

    /**
     * A WAV chunk as a range into the source (or an owned replacement).
     * Copying every chunk duplicated the whole `data` chunk — a 256 MB
     * WAV edit held the audio three times over and OOMed low-RAM phones.
     */
    private class WavChunk(
        val id: String,
        private val source: ByteArray,
        private val offset: Int = 0,
        val size: Int = source.size,
    ) {
        /** Materialises the chunk; only call for small metadata chunks. */
        val data: ByteArray
            get() = if (offset == 0 && size == source.size) {
                source
            } else {
                source.copyOfRange(offset, offset + size)
            }

        fun writeTo(out: ByteArrayOutputStream) {
            out.write(source, offset, size)
        }
    }

    private class WavParsed(
        val chunks: List<WavChunk>,
        val tailSource: ByteArray,
        val tailOffset: Int,
        val valid: Boolean,
        val fields: Fields,
    )

    private fun parseWav(bytes: ByteArray): WavParsed? {
        if (bytes.size < 12 || !bytes.startsWithAscii(0, "RIFF") ||
            !bytes.startsWithAscii(8, "WAVE")
        ) {
            return null
        }
        val chunks = ArrayList<WavChunk>()
        var offset = 12
        var valid = true
        while (offset + 8 <= bytes.size && chunks.size < MAX_FRAMES) {
            val id = bytes.ascii(offset, 4)
            val size = bytes.le32(offset + 4)
            if (size < 0 || offset + 8L + size > bytes.size) {
                valid = false
                break
            }
            chunks.add(WavChunk(id, bytes, offset + 8, size.toInt()))
            offset += 8 + size.toInt() + (size.toInt() and 1)
            if (offset > bytes.size) offset = bytes.size // missing final pad byte
        }
        val tailOffset = minOf(offset, bytes.size)
        if (chunks.isEmpty()) valid = false

        val infoFields = Fields()
        val id3FieldsMerged = Fields()
        var byteRate = 0L
        var dataSize = 0L
        for (chunk in chunks) {
            when (chunk.id) {
                "fmt " -> if (chunk.size in 12..4096) byteRate = chunk.data.le32(8)
                "data" -> if (dataSize == 0L) dataSize = chunk.size.toLong()
                "LIST" -> parseWavInfo(chunk.data, infoFields)
                "id3 ", "ID3 " -> {
                    val parsed = parseId3(chunk.data, 0, chunk.data.size)
                    if (parsed != null) id3FieldsMerged.fillFrom(parsed.fields)
                }
            }
        }
        // Embedded ID3 wins field-by-field; INFO fills the gaps.
        val fields = Fields()
        fields.fillFrom(id3FieldsMerged)
        fields.fillFrom(infoFields)
        if (fields.durationMs == 0L && byteRate > 0 && dataSize > 0) {
            fields.durationMs = dataSize * 1000L / byteRate
        }
        return WavParsed(chunks, bytes, tailOffset, valid, fields)
    }

    private fun parseWavInfo(listData: ByteArray, fields: Fields) {
        if (listData.size < 4 || !listData.startsWithAscii(0, "INFO")) return
        var offset = 4
        var count = 0
        while (offset + 8 <= listData.size && count < MAX_FRAMES) {
            count++
            val id = listData.ascii(offset, 4)
            val size = listData.le32(offset + 4)
            if (size < 0 || offset + 8L + size > listData.size) return
            val raw = listData.copyOfRange(offset + 8, (offset + 8 + size).toInt())
            val value = decodeWavInfoText(raw)
            when (id) {
                "INAM" -> if (fields.title.isEmpty()) fields.title = value
                "IART" -> if (fields.artist.isEmpty()) fields.artist = value
                "IPRD" -> if (fields.album.isEmpty()) fields.album = value
                "IGNR" -> if (fields.genre.isEmpty()) fields.genre = resolveGenre(value)
                "IMUS" -> if (fields.composer.isEmpty()) fields.composer = value
                "ICRD" -> if (fields.year == 0) fields.year = parseYear(value)
                "ITRK" -> if (fields.trackNumber == 0) {
                    fields.trackNumber = parseLeadingInt(value)
                }
            }
            offset += 8 + size.toInt() + (size.toInt() and 1)
        }
    }

    private fun decodeWavInfoText(raw: ByteArray): String {
        var end = raw.size
        while (end > 0 && raw[end - 1].toInt() == 0) end--
        if (end == 0) return ""
        // INFO is historically ANSI; we write UTF-8 (for Persian) and accept
        // both on read: strict UTF-8 first, Latin-1 as fallback.
        val utf8 = decodeUtf8Strict(raw, 0, end)
        val text = utf8 ?: String(raw, 0, end, Charsets.ISO_8859_1)
        return cleanText(text)
    }

    private fun readWav(bytes: ByteArray): AudioTags {
        val parsed = parseWav(bytes)
            ?: return AudioTags(format = AudioTagFormat.WAV, editable = false)
        return parsed.fields.toTags(AudioTagFormat.WAV, editable = parsed.valid)
    }

    private fun writeWav(
        original: ByteArray,
        changes: TagChanges,
        current: AudioTags,
    ): ByteArray? {
        val parsed = parseWav(original) ?: return null
        if (!parsed.valid) return null
        val chunks = parsed.chunks.toMutableList()

        // 1) LIST INFO for the fields it can represent.
        val infoChanges = LinkedHashMap<String, String?>()
        if (changes.title != null) infoChanges["INAM"] = changes.title
        if (changes.artist != null) infoChanges["IART"] = changes.artist
        if (changes.album != null) infoChanges["IPRD"] = changes.album
        if (changes.genre != null) infoChanges["IGNR"] = changes.genre
        if (changes.composer != null) infoChanges["IMUS"] = changes.composer
        if (changes.year != null) {
            infoChanges["ICRD"] = if (changes.year > 0) "%04d".format(changes.year) else ""
        }
        if (changes.trackNumber != null) {
            infoChanges["ITRK"] =
                if (changes.trackNumber > 0) changes.trackNumber.toString() else ""
        }
        if (infoChanges.isNotEmpty()) {
            val infoIndex = chunks.indexOfFirst {
                it.id == "LIST" && it.size >= 4 && it.data.startsWithAscii(0, "INFO")
            }
            val rebuilt = rebuildWavInfo(
                if (infoIndex >= 0) chunks[infoIndex].data else null,
                infoChanges,
            )
            if (infoIndex >= 0) {
                chunks[infoIndex] = WavChunk("LIST", rebuilt)
            } else {
                val dataIndex = chunks.indexOfFirst { it.id == "data" }
                chunks.add(
                    if (dataIndex >= 0) dataIndex else chunks.size,
                    WavChunk("LIST", rebuilt),
                )
            }
        }

        // 2) Embedded ID3 chunk: update in place when present (it carries
        //    album artist / disc / lyrics / artwork); create a full one only
        //    when a change needs fields INFO cannot represent.
        val id3Index = chunks.indexOfFirst { it.id == "id3 " || it.id == "ID3 " }
        val needsId3 = changes.albumArtist != null || changes.discNumber != null ||
            changes.lyrics != null || changes.artwork != null ||
            changes.artworkMimeType != null || changes.removeArtwork
        if (id3Index >= 0) {
            val existingData = chunks[id3Index].data
            val existing = parseId3(existingData, 0, existingData.size)
            if (existing == null || existing.truncated || existing.version !in 3..4) {
                return null
            }
            val tag = buildId3Tag(
                existing, existing.version, changes, current, syltLyrics = false,
            )
            chunks[id3Index] = WavChunk(chunks[id3Index].id, tag)
        } else if (needsId3) {
            val merged = TagChanges(
                title = changes.title ?: current.title,
                artist = changes.artist ?: current.artist,
                album = changes.album ?: current.album,
                albumArtist = changes.albumArtist ?: current.albumArtist,
                genre = changes.genre ?: current.genre,
                composer = changes.composer ?: current.composer,
                year = changes.year ?: current.year,
                trackNumber = changes.trackNumber ?: current.trackNumber,
                discNumber = changes.discNumber ?: current.discNumber,
                lyrics = changes.lyrics ?: current.lyrics,
                artwork = if (changes.removeArtwork) null
                    else changes.artwork ?: current.artwork,
                artworkMimeType = changes.artworkMimeType ?: current.artworkMimeType,
                removeArtwork = changes.removeArtwork,
            )
            val tag = buildId3Tag(null, 4, merged, current, syltLyrics = false)
            val dataIndex = chunks.indexOfFirst { it.id == "data" }
            chunks.add(
                if (dataIndex >= 0) dataIndex else chunks.size,
                WavChunk("id3 ", tag),
            )
        }

        // Single output buffer sized up front; the old body+out pair held
        // the whole file twice more on top of the chunk copies.
        var bodySize = 4L
        for (chunk in chunks) bodySize += 8L + chunk.size + (chunk.size and 1)
        bodySize += parsed.tailSource.size - parsed.tailOffset
        if (bodySize > Int.MAX_VALUE - 8) return null
        val out = ByteArrayOutputStream((bodySize + 8).toInt())
        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        out.writeLe32(bodySize)
        out.write("WAVE".toByteArray(Charsets.US_ASCII))
        for (chunk in chunks) {
            out.write(chunk.id.toByteArray(Charsets.ISO_8859_1))
            out.writeLe32(chunk.size.toLong())
            chunk.writeTo(out)
            if (chunk.size and 1 == 1) out.write(0)
        }
        out.write(
            parsed.tailSource,
            parsed.tailOffset,
            parsed.tailSource.size - parsed.tailOffset,
        )
        return out.toByteArray()
    }

    private fun rebuildWavInfo(existing: ByteArray?, changes: Map<String, String?>): ByteArray {
        val kept = ArrayList<WavChunk>()
        if (existing != null && existing.size >= 4) {
            var offset = 4
            var count = 0
            while (offset + 8 <= existing.size && count < MAX_FRAMES) {
                count++
                val id = existing.ascii(offset, 4)
                val size = existing.le32(offset + 4)
                if (size < 0 || offset + 8L + size > existing.size) break
                if (id !in changes.keys) {
                    kept.add(
                        WavChunk(
                            id,
                            existing.copyOfRange(offset + 8, (offset + 8 + size).toInt()),
                        ),
                    )
                }
                offset += 8 + size.toInt() + (size.toInt() and 1)
            }
        }
        val out = ByteArrayOutputStream()
        out.write("INFO".toByteArray(Charsets.US_ASCII))
        fun writeSubChunk(id: String, data: ByteArray) {
            out.write(id.toByteArray(Charsets.US_ASCII))
            out.writeLe32(data.size.toLong())
            out.write(data)
            if (data.size and 1 == 1) out.write(0)
        }
        for (chunk in kept) writeSubChunk(chunk.id, chunk.data)
        for ((id, value) in changes) {
            if (!value.isNullOrEmpty()) {
                writeSubChunk(id, value.toByteArray(Charsets.UTF_8) + byteArrayOf(0))
            }
        }
        return out.toByteArray()
    }
}
