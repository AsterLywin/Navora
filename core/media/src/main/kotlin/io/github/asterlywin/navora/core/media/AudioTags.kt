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
 * and/or embedded ID3 chunk, AIFF/AIFC 'ID3 ' chunk (plus NAME/AUTH text
 * chunks). [AudioTagCodec.read] never throws: corrupt,
 * truncated or hostile input yields whatever could be parsed safely.
 *
 * Writing is preservation-first for MP3, FLAC, WAV, Ogg Vorbis/Opus and
 * MP4/M4A (audit 11):
 *  - a null field in [TagChanges] is left byte-for-byte untouched (existing
 *    title/artist are never changed without an explicit value);
 *  - unknown ID3 frames, unknown FLAC metadata blocks, unknown WAV chunks
 *    and the audio payload itself are preserved exactly;
 *  - lyrics: LRC-synced text written to MP3 becomes a SYLT frame
 *    (millisecond timestamps, word tags stripped) plus a USLT frame with
 *    the plain text; plain text becomes USLT only and any old SYLT/USLT
 *    is removed either way. FLAC keeps the LRC text as-is in its LYRICS
 *    field, and WAV keeps it as-is in the embedded ID3 USLT frame;
 *  - Ogg comment packets are re-paginated with fresh CRCs while audio
 *    pages stay byte-identical apart from sequence/CRC fixups; chained
 *    or multiplexed streams are refused. MP4 ilst atoms are rebuilt in
 *    place with stco/co64 chunk offsets shifted by the moov size delta;
 *    fragmented MP4 (moof/sidx) is refused. Unknown formats return
 *    [TagWriteResult.Unsupported] instead of risking corruption;
 *  - the produced bytes are re-parsed and validated before success is
 *    reported; on any mismatch [TagWriteResult.Invalid] is returned and the
 *    caller keeps the untouched original;
 *  - no effective change returns the original bytes unchanged.
 */
enum class AudioTagFormat { MP3_ID3, FLAC, OGG_VORBIS, OGG_OPUS, MP4, WAV, AIFF, UNKNOWN }

data class AudioTags(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val genre: String = "",
    val composer: String = "",
    /** Lyricist, separate from composer (TEXT / LYRICIST / ©wrt / IWRI). */
    val lyricist: String = "",
    val year: Int = 0,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val lyrics: String = "",
    /** Persian lyrics translation (USLT/SYLT fas, LYRICS:fa, freeform). */
    val lyricsTranslation: String = "",
    /** Comment/description tag (COMM / ©cmt / COMMENT). YouTube rips
     *  carry the watch URL here — the cover editor's thumbnail fetch
     *  reads it. Read-only: edits never rewrite it. */
    val comment: String = "",
    val artwork: ByteArray? = null,
    val artworkMimeType: String? = null,
    val format: AudioTagFormat = AudioTagFormat.UNKNOWN,
    val editable: Boolean = false,
    val durationMs: Long = 0,
    /** Stream facts for FileInfo (audit 11); 0 = unknown/not applicable. */
    val bitrateKbps: Int = 0,
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val channels: Int = 0,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudioTags) return false
        return title == other.title && artist == other.artist && album == other.album &&
            albumArtist == other.albumArtist && genre == other.genre &&
            composer == other.composer && lyricist == other.lyricist &&
            year == other.year &&
            trackNumber == other.trackNumber && discNumber == other.discNumber &&
            lyrics == other.lyrics && lyricsTranslation == other.lyricsTranslation && comment == other.comment &&
            (artwork?.contentEquals(other.artwork) ?: (other.artwork == null)) &&
            artworkMimeType == other.artworkMimeType && format == other.format &&
            editable == other.editable && durationMs == other.durationMs &&
            bitrateKbps == other.bitrateKbps &&
            sampleRateHz == other.sampleRateHz && bitDepth == other.bitDepth &&
            channels == other.channels
    }

    override fun hashCode(): Int {
        var result = title.hashCode()
        result = 31 * result + artist.hashCode()
        result = 31 * result + album.hashCode()
        result = 31 * result + albumArtist.hashCode()
        result = 31 * result + genre.hashCode()
        result = 31 * result + composer.hashCode()
        result = 31 * result + lyricist.hashCode()
        result = 31 * result + year
        result = 31 * result + trackNumber
        result = 31 * result + discNumber
        result = 31 * result + lyrics.hashCode()
        result = 31 * result + lyricsTranslation.hashCode()
        result = 31 * result + comment.hashCode()
        result = 31 * result + (artwork?.contentHashCode() ?: 0)
        result = 31 * result + (artworkMimeType?.hashCode() ?: 0)
        result = 31 * result + format.hashCode()
        result = 31 * result + editable.hashCode()
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + bitrateKbps
        result = 31 * result + sampleRateHz
        result = 31 * result + bitDepth
        result = 31 * result + channels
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
    val lyricist: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val lyrics: String? = null,
    val lyricsTranslation: String? = null,
    val artwork: ByteArray? = null,
    val artworkMimeType: String? = null,
    val removeArtwork: Boolean = false,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TagChanges) return false
        return title == other.title && artist == other.artist && album == other.album &&
            albumArtist == other.albumArtist && genre == other.genre &&
            composer == other.composer && lyricist == other.lyricist &&
            year == other.year &&
            trackNumber == other.trackNumber && discNumber == other.discNumber &&
            lyrics == other.lyrics && lyricsTranslation == other.lyricsTranslation &&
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
        result = 31 * result + (lyricist?.hashCode() ?: 0)
        result = 31 * result + (year ?: 0)
        result = 31 * result + (trackNumber ?: 0)
        result = 31 * result + (discNumber ?: 0)
        result = 31 * result + (lyrics?.hashCode() ?: 0)
        result = 31 * result + (lyricsTranslation?.hashCode() ?: 0)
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

    // MPEG audio bitrate tables (kbps) by bitrate index 0..15.
    private val MP3_BR_V1_L1 = intArrayOf(
        0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448, 0,
    )
    private val MP3_BR_V1_L2 = intArrayOf(
        0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384, 0,
    )
    private val MP3_BR_V1_L3 = intArrayOf(
        0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0,
    )
    private val MP3_BR_V2_L1 = intArrayOf(
        0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256, 0,
    )
    private val MP3_BR_V2_L23 = intArrayOf(
        0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0,
    )

    // ------------------------------------------------------------------ read

    fun read(bytes: ByteArray, fileName: String? = null, mimeType: String? = null): AudioTags {
        return try {
            when (val format = detectFormat(bytes, fileName, mimeType)) {
                AudioTagFormat.MP3_ID3 -> readMp3(bytes)
                AudioTagFormat.FLAC -> readFlac(bytes)
                AudioTagFormat.OGG_VORBIS, AudioTagFormat.OGG_OPUS -> readOgg(bytes, format)
                AudioTagFormat.MP4 -> readMp4(bytes)
                AudioTagFormat.WAV -> readWav(bytes)
                AudioTagFormat.AIFF -> readAiff(bytes)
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
                AudioTagFormat.OGG_VORBIS, AudioTagFormat.OGG_OPUS ->
                    writeOgg(original, normalized, current, format)
                        ?: return TagWriteResult.Invalid(
                            "invalid or chained Ogg structure",
                        )
                AudioTagFormat.MP4 -> writeMp4(original, normalized, current)
                    ?: return TagWriteResult.Invalid(
                        "invalid or fragmented MP4 structure",
                    )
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
        lyricist = changes.lyricist?.trim(),
        lyrics = changes.lyrics?.trim(),
        lyricsTranslation = changes.lyricsTranslation?.trim(),
        artworkMimeType = changes.artworkMimeType?.trim()?.lowercase(),
    )

    private fun isEmptyChange(c: TagChanges): Boolean =
        c.title == null && c.artist == null && c.album == null && c.albumArtist == null &&
            c.genre == null && c.composer == null && c.lyricist == null &&
            c.year == null &&
            c.trackNumber == null && c.discNumber == null && c.lyrics == null && c.lyricsTranslation == null &&
            c.artwork == null && c.artworkMimeType == null && !c.removeArtwork

    private fun validateChanges(c: TagChanges): String? {
        val texts = listOf(
            c.title, c.artist, c.album, c.albumArtist, c.genre, c.composer,
            c.lyricist,
        )
        if (texts.any { it != null && it.length > MAX_TEXT_CHARS }) return "text field too long"
        if (c.lyrics != null && c.lyrics.length > MAX_LYRICS_CHARS) return "lyrics too long"
        if (c.lyricsTranslation != null && c.lyricsTranslation.length > MAX_LYRICS_CHARS) return "lyrics translation too long"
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
            !textEq(c.lyricist, current.lyricist) ||
            !(c.lyrics == null || lyricsMatch(c.lyrics, current.lyrics, format)) ||
            !(c.lyricsTranslation == null || lyricsMatch(c.lyricsTranslation, current.lyricsTranslation, format)) ||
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
            !textOk(c.lyricist, before.lyricist, after.lyricist) ||
            !(if (c.lyrics == null) {
                after.lyrics == before.lyrics
            } else {
                lyricsMatch(c.lyrics, after.lyrics, format)
            }) ||
            !(if (c.lyricsTranslation == null) {
                after.lyricsTranslation == before.lyricsTranslation
            } else {
                lyricsMatch(c.lyricsTranslation, after.lyricsTranslation, format)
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
        if (bytes.size >= 12 && bytes.ascii(0, 4) == "FORM" &&
            (bytes.ascii(8, 4) == "AIFF" || bytes.ascii(8, 4) == "AIFC")
        ) {
            return AudioTagFormat.AIFF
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
            ext == "aiff" || ext == "aif" || mime == "audio/aiff" ||
                mime == "audio/x-aiff" -> AudioTagFormat.AIFF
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
        var lyricist: String = ""
        var year: Int = 0
        var trackNumber: Int = 0
        var discNumber: Int = 0
        var lyrics: String = ""
        var lyricsTranslation: String = ""
        var comment: String = ""
        var artwork: ByteArray? = null
        var artworkMimeType: String? = null
        var durationMs: Long = 0
        var bitrateKbps: Int = 0
        var sampleRateHz: Int = 0
        var bitDepth: Int = 0
        var channels: Int = 0

        fun toTags(format: AudioTagFormat, editable: Boolean): AudioTags = AudioTags(
            title = title, artist = artist, album = album, albumArtist = albumArtist,
            genre = genre, composer = composer, lyricist = lyricist,
            year = year, trackNumber = trackNumber,
            discNumber = discNumber, lyrics = lyrics, lyricsTranslation = lyricsTranslation, comment = comment,
            artwork = artwork,
            artworkMimeType = artworkMimeType, format = format, editable = editable,
            // Hostile TLEN/mvhd/granule values overflowed into negative or
            // absurd durations; 30 days bounds every downstream computation.
            durationMs = durationMs.coerceIn(0L, 30L * 24 * 60 * 60 * 1000),
            bitrateKbps = bitrateKbps.coerceIn(0, 100_000),
            sampleRateHz = sampleRateHz.coerceIn(0, 768_000),
            bitDepth = bitDepth.coerceIn(0, 64),
            channels = channels.coerceIn(0, 64),
        )

        /** Fills still-empty fields from [other] (lower-priority source). */
        fun fillFrom(other: Fields) {
            if (title.isEmpty()) title = other.title
            if (artist.isEmpty()) artist = other.artist
            if (album.isEmpty()) album = other.album
            if (albumArtist.isEmpty()) albumArtist = other.albumArtist
            if (genre.isEmpty()) genre = other.genre
            if (composer.isEmpty()) composer = other.composer
            if (lyricist.isEmpty()) lyricist = other.lyricist
            if (year == 0) year = other.year
            if (trackNumber == 0) trackNumber = other.trackNumber
            if (discNumber == 0) discNumber = other.discNumber
            if (lyrics.isEmpty()) lyrics = other.lyrics
            if (lyricsTranslation.isEmpty()) lyricsTranslation = other.lyricsTranslation
            if (comment.isEmpty()) comment = other.comment
            if (artwork == null) {
                artwork = other.artwork
                artworkMimeType = other.artworkMimeType
            }
            if (durationMs == 0L) durationMs = other.durationMs
            if (bitrateKbps == 0) bitrateKbps = other.bitrateKbps
            if (sampleRateHz == 0) sampleRateHz = other.sampleRateHz
            if (bitDepth == 0) bitDepth = other.bitDepth
            if (channels == 0) channels = other.channels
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
        var syncedTranslation = ""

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
                "TEXT" -> if (fields.lyricist.isEmpty()) {
                    fields.lyricist = cleanText(decodeId3Text(frame.payload).joinToString("; "))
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
                "USLT" -> if (isTranslationFrame(frame)) {
                    if (fields.lyricsTranslation.isEmpty()) {
                        fields.lyricsTranslation = parseUslt(frame.payload)
                    }
                } else if (fields.lyrics.isEmpty()) {
                    fields.lyrics = parseUslt(frame.payload)
                }
                // COMM shares USLT's encoding+language+descriptor shape.
                "COMM" -> if (fields.comment.isEmpty()) {
                    fields.comment = parseUslt(frame.payload)
                }
                "SYLT" -> if (isTranslationFrame(frame)) {
                    if (syncedTranslation.isEmpty()) {
                        syncedTranslation = parseSylt(frame.payload)
                    }
                } else if (syncedLyrics.isEmpty()) {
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
        if (syncedTranslation.isNotEmpty()) {
            fields.lyricsTranslation = syncedTranslation
        }
        fields.year = if (yearFromTdrc != 0) yearFromTdrc else yearFromTyer
        fields.artwork = bestArtwork
        fields.artworkMimeType = bestArtworkMime
        return fields
    }

    /** Language + descriptor of a USLT/SYLT payload (translation tag). */
    private fun id3LangDescriptor(payload: ByteArray, descriptorStart: Int): Pair<String, String> {
        if (payload.size < descriptorStart) return "" to ""
        val encoding = payload.u8(0)
        val language = payload.ascii(1, 3).lowercase()
        val textStart = findTerminator(payload, descriptorStart, encoding)
        val termBytes = if (encoding == 1 || encoding == 2) 2 else 1
        val descriptor = if (textStart - termBytes > descriptorStart) {
            decodeId3String(
                payload.copyOfRange(descriptorStart, textStart - termBytes),
                encoding,
            ).replace("\u0000", "").trim().lowercase()
        } else {
            ""
        }
        return language to descriptor
    }

    private fun isTranslationFrame(frame: Id3Frame): Boolean {
        if (frame.id != "USLT" && frame.id != "SYLT") return false
        val start = if (frame.id == "SYLT") 6 else 4
        val (language, descriptor) = id3LangDescriptor(frame.payload, start)
        return language == "fas" || descriptor == "translation"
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

    private fun encodeUsltPayload(version: Int, lyrics: String, language: String = "eng", descriptor: String = ""): ByteArray {
        val out = ByteArrayOutputStream()
        if (version == 4) {
            out.write(3)
            out.write(language.toByteArray(Charsets.US_ASCII))
            out.write(descriptor.toByteArray(Charsets.UTF_8))
            out.write(0)
            out.write(lyrics.toByteArray(Charsets.UTF_8))
        } else {
            out.write(1)
            out.write(language.toByteArray(Charsets.US_ASCII))
            if (descriptor.isNotEmpty()) {
                out.write(0xFF)
                out.write(0xFE)
                out.write(descriptor.toByteArray(Charset.forName("UTF-16LE")))
            }
            out.write(0)
            out.write(0) // UTF-16 descriptor terminator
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
        language: String = "eng",
        descriptor: String = "",
    ): ByteArray {
        val out = ByteArrayOutputStream()
        if (version == 4) {
            out.write(3) // UTF-8
            out.write(language.toByteArray(Charsets.US_ASCII))
            out.write(2) // timestamps are milliseconds
            out.write(1) // content type: lyrics
            out.write(descriptor.toByteArray(Charsets.UTF_8))
            out.write(0)
            for ((timeMs, text) in lines) {
                out.write(text.toByteArray(Charsets.UTF_8))
                out.write(0)
                out.writeBe32(timeMs.coerceIn(0L, 0xFFFF_FFFFL))
            }
        } else {
            out.write(1) // UTF-16 with BOM
            out.write(language.toByteArray(Charsets.US_ASCII))
            out.write(2)
            out.write(1)
            if (descriptor.isNotEmpty()) {
                out.write(0xFF)
                out.write(0xFE)
                out.write(descriptor.toByteArray(Charset.forName("UTF-16LE")))
            }
            out.write(0)
            out.write(0) // UTF-16 descriptor terminator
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
        textField(listOf("TEXT"), "TEXT", changes.lyricist)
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
        // Original and translation frames are independent: editing
        // one never removes the other (Aster: never overwrite the
        // original lyrics frame when embedding the translation).
        var removeOriginalLyrics = false
        var removeTranslationLyrics = false
        if (changes.lyrics != null) {
            removeOriginalLyrics = true
            if (changes.lyrics.isNotEmpty()) {
                val synced = if (syltLyrics) parseSyncedLyrics(changes.lyrics) else null
                if (synced != null) {
                    newFrames.add(
                        Id3Frame("SYLT", 0, encodeSyltPayload(version, synced.lines)),
                    )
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
        if (changes.lyricsTranslation != null) {
            removeTranslationLyrics = true
            if (changes.lyricsTranslation.isNotEmpty()) {
                val synced = if (syltLyrics) {
                    parseSyncedLyrics(changes.lyricsTranslation)
                } else {
                    null
                }
                if (synced != null) {
                    newFrames.add(
                        Id3Frame(
                            "SYLT", 0,
                            encodeSyltPayload(
                                version, synced.lines,
                                language = "fas",
                                descriptor = "translation",
                            ),
                        ),
                    )
                    if (synced.plainText.isNotEmpty()) {
                        newFrames.add(
                            Id3Frame(
                                "USLT", 0,
                                encodeUsltPayload(
                                    version, synced.plainText,
                                    language = "fas",
                                    descriptor = "translation",
                                ),
                            ),
                        )
                    }
                } else {
                    newFrames.add(
                        Id3Frame(
                            "USLT", 0,
                            encodeUsltPayload(
                                version, changes.lyricsTranslation,
                                language = "fas",
                                descriptor = "translation",
                            ),
                        ),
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
        val kept = existing?.frames.orEmpty().filter { frame ->
            frame.id !in removedIds &&
                !(removeOriginalLyrics &&
                    (frame.id == "USLT" || frame.id == "SYLT") &&
                    !isTranslationFrame(frame)) &&
                !(removeTranslationLyrics && isTranslationFrame(frame))
        }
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
            applyMp3FrameFacts(parsed.fields, bytes, parsed.audioStart)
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
        applyMp3FrameFacts(fields, bytes, 0)
        return fields.toTags(AudioTagFormat.MP3_ID3, editable = isMp3FrameSync(bytes, 0))
    }

    /**
     * First MPEG audio frame header facts (sample rate, channels, frame
     * bitrate). Average bitrate wins when duration is known (VBR).
     */
    private fun applyMp3FrameFacts(fields: Fields, bytes: ByteArray, from: Int) {
        val limit = minOf(bytes.size - 4, from + 256 * 1024)
        var offset = from.coerceAtLeast(0)
        while (offset <= limit) {
            if (isMp3FrameSync(bytes, offset)) {
                val b1 = bytes.u8(offset + 1)
                val b2 = bytes.u8(offset + 2)
                val b3 = bytes.u8(offset + 3)
                val versionBits = (b1 ushr 3) and 0x03 // 3=V1 2=V2 0=V2.5
                val layerBits = (b1 ushr 1) and 0x03 // 3=L1 2=L2 1=L3
                val bitrateIndex = (b2 ushr 4) and 0x0F
                val sampleRateIndex = (b2 ushr 2) and 0x03
                val baseRate = intArrayOf(44_100, 48_000, 32_000)
                    .getOrNull(sampleRateIndex) ?: 0
                fields.sampleRateHz = when (versionBits) {
                    3 -> baseRate
                    2 -> baseRate / 2
                    0 -> baseRate / 4
                    else -> 0
                }
                fields.channels = if ((b3 ushr 6) and 0x03 == 3) 1 else 2
                val table = when {
                    versionBits == 3 && layerBits == 3 -> MP3_BR_V1_L1
                    versionBits == 3 && layerBits == 2 -> MP3_BR_V1_L2
                    versionBits == 3 -> MP3_BR_V1_L3
                    layerBits == 3 -> MP3_BR_V2_L1
                    else -> MP3_BR_V2_L23
                }
                fields.bitrateKbps = table.getOrNull(bitrateIndex) ?: 0
                break
            }
            offset++
        }
        // A known duration gives the true average (VBR); keep the frame
        // value when the average is implausible (truncated head read).
        if (fields.durationMs > 0 && bytes.size > 0) {
            val average = bytes.size.toLong() * 8_000L /
                fields.durationMs / 1_000L
            if (average in 8..2_000) fields.bitrateKbps = average.toInt()
        }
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
                0 -> {
                    if (fields.durationMs == 0L) {
                        fields.durationMs = flacDurationMs(block.data)
                    }
                    if (block.data.size >= 18 && fields.sampleRateHz == 0) {
                        val d = block.data
                        fields.sampleRateHz = (d.u8(10) shl 12) or
                            (d.u8(11) shl 4) or (d.u8(12) ushr 4)
                        fields.channels = ((d.u8(12) ushr 1) and 0x07) + 1
                        fields.bitDepth =
                            (((d.u8(12) and 0x01) shl 4) or (d.u8(13) ushr 4)) + 1
                    }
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
        if (fields.lyricist.isEmpty()) {
            fields.lyricist = joined("LYRICIST").ifEmpty { joined("WRITER") }
        }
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
        if (fields.lyricsTranslation.isEmpty()) {
            fields.lyricsTranslation = first("LYRICS:FA", "LYRICS:FAS")
        }
        if (fields.comment.isEmpty()) {
            fields.comment = first("COMMENT", "DESCRIPTION")
        }
        // Embedded cover in Ogg comments (FLAC picture block, base64).
        // Several pictures: front cover (type 3) wins, like APIC/PICTURE.
        if (fields.artwork == null) {
            var best: ArtworkData? = null
            for (encoded in byKey["METADATA_BLOCK_PICTURE"].orEmpty()) {
                try {
                    val decoded = Base64.getDecoder().decode(encoded.trim())
                    val picture = parseFlacPicture(decoded) ?: continue
                    if (best == null || (picture.isFrontCover && !best.isFrontCover)) {
                        best = picture
                    }
                    if (best.isFrontCover) break
                } catch (e: Exception) {
                    // Invalid base64 cover: ignore, keep the text tags.
                }
            }
            if (best != null) {
                fields.artwork = best.bytes
                fields.artworkMimeType = best.mimeType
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
        applyAverageBitrate(parsed.fields, bytes.size)
        return parsed.fields.toTags(AudioTagFormat.FLAC, editable = parsed.valid)
    }

    /** Average bitrate from size/duration when both are known (VBR-safe). */
    private fun applyAverageBitrate(fields: Fields, fileSizeBytes: Int) {
        if (fields.bitrateKbps == 0 && fields.durationMs > 0 &&
            fileSizeBytes > 0
        ) {
            val kbps = fileSizeBytes.toLong() * 8_000L / fields.durationMs / 1_000L
            if (kbps in 1..100_000) fields.bitrateKbps = kbps.toInt()
        }
    }

    private fun writeFlac(
        original: ByteArray,
        changes: TagChanges,
        current: AudioTags,
    ): ByteArray? {
        val parsed = parseFlac(original) ?: return null
        if (!parsed.valid) return null

        val artworkChanged = changes.removeArtwork || changes.artwork != null ||
            changes.artworkMimeType != null
        val (allEntries, commentChanged) = editedVorbisEntries(
            parsed.commentEntries, changes, current,
            artworkInComment = false,
        )

        val blocks = parsed.blocks.toMutableList()

        if (commentChanged) {
            val newBlock = FlacBlock(
                4, buildVorbisCommentBody(parsed.vendor, allEntries),
            )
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
        fields.sampleRateHz = scan.sampleRate.toInt()
        val head = scan.packets.firstOrNull()
        if (head != null) {
            fields.channels = when {
                head.size >= 12 && head.u8(0) == 1 &&
                    head.ascii(1, 6) == "vorbis" -> head.u8(11)
                head.size >= 10 && head.ascii(0, 8) == "OpusHead" ->
                    head.u8(9)
                else -> 0
            }
        }
        applyAverageBitrate(fields, bytes.size)
        // Editable when the comment packet was found and parsed; the
        // writer still validates the whole page chain before touching
        // anything (chained streams are refused there).
        return fields.toTags(format, editable = commentPacket != null)
    }

    /**
     * Applies [changes] to Vorbis comment [existing] entries (shared by
     * FLAC and Ogg). Unknown entries survive exactly; changed fields are
     * replaced under their canonical key. When [artworkInComment] the
     * cover rides as a base64 METADATA_BLOCK_PICTURE entry (Ogg); FLAC
     * keeps it in a PICTURE block and only drops a stale entry here.
     * Returns the new entries and whether the comment changed at all.
     */
    private fun editedVorbisEntries(
        existing: List<Pair<String, String>>,
        changes: TagChanges,
        current: AudioTags,
        artworkInComment: Boolean,
    ): Pair<List<Pair<String, String>>, Boolean> {
        val keysToRemove = HashSet<String>()
        val newEntries = ArrayList<Pair<String, String>>()
        fun entry(keys: List<String>, writeKey: String, value: String?) {
            if (value == null) return
            keysToRemove.addAll(keys)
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
        entry(listOf("LYRICIST", "WRITER"), "LYRICIST", changes.lyricist)
        if (changes.year != null) {
            entry(
                listOf("DATE", "YEAR"), "DATE",
                if (changes.year > 0) "%04d".format(changes.year) else "",
            )
        }
        if (changes.trackNumber != null) {
            entry(
                listOf("TRACKNUMBER", "TRACK"), "TRACKNUMBER",
                if (changes.trackNumber > 0) {
                    changes.trackNumber.toString()
                } else {
                    ""
                },
            )
        }
        if (changes.discNumber != null) {
            entry(
                listOf("DISCNUMBER", "DISC"), "DISCNUMBER",
                if (changes.discNumber > 0) {
                    changes.discNumber.toString()
                } else {
                    ""
                },
            )
        }
        entry(
            listOf("LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS"),
            "LYRICS", changes.lyrics,
        )
        entry(
            listOf("LYRICS:FA", "LYRICS:FAS"),
            "LYRICS:fa", changes.lyricsTranslation,
        )
        val artworkChanged = changes.removeArtwork ||
            changes.artwork != null || changes.artworkMimeType != null
        var commentChanged = keysToRemove.isNotEmpty()
        if (artworkChanged) {
            val hadPictureEntry = existing.any {
                it.first.uppercase() == "METADATA_BLOCK_PICTURE"
            }
            if (hadPictureEntry || artworkInComment) {
                keysToRemove.add("METADATA_BLOCK_PICTURE")
                commentChanged = true
            }
            if (artworkInComment && !changes.removeArtwork) {
                val image = changes.artwork ?: current.artwork
                if (image != null) {
                    val mime = changes.artworkMimeType
                        ?: sniffArtworkMime(image)
                        ?: current.artworkMimeType ?: "image/jpeg"
                    newEntries.add(
                        "METADATA_BLOCK_PICTURE" to Base64.getEncoder()
                            .encodeToString(buildFlacPicture(image, mime)),
                    )
                }
            }
        }
        val kept = existing.filter { it.first.uppercase() !in keysToRemove }
        return (kept + newEntries) to commentChanged
    }

    /** Vendor + length-prefixed entries: the Vorbis comment body. */
    private fun buildVorbisCommentBody(
        vendor: String,
        entries: List<Pair<String, String>>,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val vendorBytes = vendor.ifEmpty { "Navora" }
            .toByteArray(Charsets.UTF_8)
        out.writeLe32(vendorBytes.size.toLong())
        out.write(vendorBytes)
        out.writeLe32(entries.size.toLong())
        for ((key, value) in entries) {
            val entryBytes = "$key=$value".toByteArray(Charsets.UTF_8)
            out.writeLe32(entryBytes.size.toLong())
            out.write(entryBytes)
        }
        return out.toByteArray()
    }

    // ------------------------------------------------------------ Ogg write

    private class OggPage(
        val offset: Int,
        val headerSize: Int,
        val dataSize: Int,
        val headerType: Int,
        val granule: Long,
        val serial: Long,
        val sequence: Long,
        val segments: List<Int>,
    ) {
        val end: Int get() = offset + headerSize + dataSize
        val dataStart: Int get() = offset + headerSize
    }

    /** Ogg CRC-32 (polynomial 0x04C11DB7, no reflection/xor) table. */
    private val oggCrcTable: IntArray by lazy {
        IntArray(256) { index ->
            var crc = index shl 24
            repeat(8) {
                crc = if (crc and Int.MIN_VALUE != 0) {
                    (crc shl 1) xor 0x04C11DB7
                } else {
                    crc shl 1
                }
            }
            crc
        }
    }

    private fun oggCrc(bytes: ByteArray, offset: Int, length: Int): Int {
        var crc = 0
        for (i in offset until offset + length) {
            val tableIndex = ((crc ushr 24) xor bytes.u8(i)) and 0xFF
            crc = (crc shl 8) xor oggCrcTable[tableIndex]
        }
        return crc
    }

    /**
     * Rewrites the Ogg Vorbis/Opus comment packet (audit 11).
     *
     * Safety bounds, all verified before any output is produced: the
     * file must be ONE logical stream (single serial, contiguous page
     * sequences from 0, BOS only on page 0, EOS only on the last page,
     * pages tiling the file exactly), the header pages' CRCs must check
     * out, and the comment packet must start at a page boundary (true
     * for every real encoder: the id header owns page 0). The new
     * comment packet is paginated fresh with correct CRCs; whatever
     * shared the old comment's last page (setup header / first audio
     * packet) is carried over segment-for-segment, and every later page
     * is copied byte-for-byte apart from sequence-number and CRC fixups
     * when the header page count changed. Anything else returns null
     * and the caller keeps the untouched original (TagEditor also keeps
     * a backup and hash-verifies what landed).
     */
    private fun writeOgg(
        original: ByteArray,
        changes: TagChanges,
        current: AudioTags,
        format: AudioTagFormat,
    ): ByteArray? {
        // Parse and validate the whole page chain.
        val pages = ArrayList<OggPage>()
        var offset = 0
        while (offset < original.size) {
            if (offset + 27 > original.size ||
                !original.startsWithAscii(offset, "OggS") ||
                original.u8(offset + 4) != 0
            ) {
                return null
            }
            val segmentCount = original.u8(offset + 26)
            val headerSize = 27 + segmentCount
            if (offset + headerSize > original.size) return null
            val segments = (0 until segmentCount).map {
                original.u8(offset + 27 + it)
            }
            val dataSize = segments.sum()
            if (offset + headerSize + dataSize > original.size) return null
            pages.add(
                OggPage(
                    offset = offset,
                    headerSize = headerSize,
                    dataSize = dataSize,
                    headerType = original.u8(offset + 5),
                    granule = original.le64(offset + 6),
                    serial = original.le32(offset + 14),
                    sequence = original.le32(offset + 18),
                    segments = segments,
                ),
            )
            offset += headerSize + dataSize
            if (pages.size > 4_000_000) return null
        }
        if (pages.size < 2) return null
        val serial = pages[0].serial
        for ((index, page) in pages.withIndex()) {
            if (page.serial != serial) return null // chained/multiplexed
            if (page.sequence != index.toLong()) return null
            val bos = page.headerType and 0x02 != 0
            val eos = page.headerType and 0x04 != 0
            if (bos != (index == 0)) return null
            if (eos && index != pages.lastIndex) return null
            if (page.headerType and 0xF8 != 0) return null
        }
        if (pages[0].headerType and 0x01 != 0) return null

        // Reassemble packets until the comment packet (index 1) completes,
        // remembering which page/segment it starts and ends on.
        var packetIndex = 0
        var packetStartPage = -1
        var commentStartPage = -1
        var commentEndPage = -1
        var commentEndSegment = -1
        var commentPacket: ByteArray? = null
        val packetBuffer = ByteArrayOutputStream()
        var continuedExpected = false
        for ((pageIndex, page) in pages.withIndex()) {
            val continued = page.headerType and 0x01 != 0
            if (pageIndex > 0 && continued != continuedExpected) return null
            if (commentPacket != null) break
            var pos = page.dataStart
            for ((segmentIndex, segmentSize) in page.segments.withIndex()) {
                if (packetBuffer.size() == 0 && packetStartPage < 0) {
                    packetStartPage = pageIndex
                    if (packetIndex == 1) {
                        commentStartPage = pageIndex
                        // Comment must begin at a page boundary.
                        if (segmentIndex != 0) return null
                    }
                }
                if (packetBuffer.size() + segmentSize > 64 * 1024 * 1024) {
                    return null
                }
                packetBuffer.write(original, pos, segmentSize)
                pos += segmentSize
                if (segmentSize < 255) {
                    if (packetIndex == 1) {
                        commentPacket = packetBuffer.toByteArray()
                        commentEndPage = pageIndex
                        commentEndSegment = segmentIndex
                    }
                    packetBuffer.reset()
                    packetStartPage = -1
                    packetIndex++
                    if (commentPacket != null) break
                }
            }
            continuedExpected = page.segments.lastOrNull() == 255
        }
        val oldComment = commentPacket ?: return null
        if (commentStartPage < 1 || commentEndPage < commentStartPage) {
            return null
        }
        // Header pages we are about to trust/replace must CRC-check.
        for (index in 0..commentEndPage) {
            val page = pages[index]
            val stored = original.le32(page.offset + 22).toInt()
            val computed = oggCrcWithZeroedField(original, page)
            if (stored != computed) return null
        }

        // Split the comment packet: prefix, body, Vorbis framing byte.
        val prefixSize: Int
        val framing: Boolean
        when (format) {
            AudioTagFormat.OGG_VORBIS -> {
                if (oldComment.size < 8 || oldComment.u8(0) != 3 ||
                    oldComment.ascii(1, 6) != "vorbis" ||
                    oldComment.u8(oldComment.lastIndex) != 1
                ) {
                    return null
                }
                prefixSize = 7
                framing = true
            }
            AudioTagFormat.OGG_OPUS -> {
                if (oldComment.size < 8 ||
                    oldComment.ascii(0, 8) != "OpusTags"
                ) {
                    return null
                }
                prefixSize = 8
                framing = false
            }
            else -> return null
        }
        val bodyEnd = if (framing) oldComment.size - 1 else oldComment.size
        val parsedComment = parseVorbisComment(
            oldComment.copyOfRange(prefixSize, bodyEnd), 0,
        ) ?: return null
        val (newEntries, _) = editedVorbisEntries(
            parsedComment.second, changes, current, artworkInComment = true,
        )
        val newComment = ByteArrayOutputStream()
        newComment.write(oldComment, 0, prefixSize)
        newComment.write(
            buildVorbisCommentBody(parsedComment.first, newEntries),
        )
        if (framing) newComment.write(1)
        val newCommentBytes = newComment.toByteArray()

        // Segments that shared the old comment's last page after it
        // completed (setup header / first audio packet) ride over.
        val endPage = pages[commentEndPage]
        val tailSegments = endPage.segments.drop(commentEndSegment + 1)
        val tailDataOffset = endPage.dataStart +
            endPage.segments.take(commentEndSegment + 1).sum()
        val tailDataSize = tailSegments.sum()

        val out = ByteArrayOutputStream(original.size + 65_536)
        var sequence = 0L
        // Pages before the comment, verbatim (sequences already right).
        for (index in 0 until commentStartPage) {
            val page = pages[index]
            out.write(original, page.offset, page.end - page.offset)
            sequence++
        }
        // New comment packet, paginated at 255 segments per page.
        val commentSegments = ArrayList<Int>()
        var remaining = newCommentBytes.size
        while (remaining >= 255) {
            commentSegments.add(255)
            remaining -= 255
        }
        commentSegments.add(remaining)
        var commentPos = 0
        var firstCommentPage = true
        // Comment is the last packet in the file: EOS + final granule
        // (the duration source) move onto its last new page.
        val commentIsFinal = commentEndPage == pages.lastIndex &&
            tailSegments.isEmpty()
        val commentChunks = commentSegments.chunked(255)
        for ((chunkIndex, segmentChunk) in commentChunks.withIndex()) {
            val dataSize = segmentChunk.sum()
            val isLastChunk = chunkIndex == commentChunks.lastIndex
            writeOggPage(
                out = out,
                headerType = (if (firstCommentPage) 0 else 0x01) or
                    (if (commentIsFinal && isLastChunk) 0x04 else 0),
                granule = if (commentIsFinal && isLastChunk) {
                    endPage.granule
                } else {
                    0L
                },
                serial = serial,
                sequence = sequence++,
                segments = segmentChunk,
                data = newCommentBytes,
                dataOffset = commentPos,
                dataLength = dataSize,
            )
            commentPos += dataSize
            firstCommentPage = false
        }
        // The tail of the old comment's last page, segment-for-segment,
        // keeping that page's granule/EOS.
        if (tailSegments.isNotEmpty()) {
            writeOggPage(
                out = out,
                headerType = endPage.headerType and 0x04,
                granule = endPage.granule,
                serial = serial,
                sequence = sequence++,
                segments = tailSegments,
                data = original,
                dataOffset = tailDataOffset,
                dataLength = tailDataSize,
            )
        }
        // Every later page verbatim; only sequence/CRC are fixed when
        // the header page count shifted them.
        for (index in commentEndPage + 1 until pages.size) {
            val page = pages[index]
            if (sequence == page.sequence) {
                out.write(original, page.offset, page.end - page.offset)
            } else {
                val copy = original.copyOfRange(page.offset, page.end)
                writeLe32Into(copy, 18, sequence)
                writeLe32Into(copy, 22, 0)
                writeLe32Into(copy, 22, oggCrc(copy, 0, copy.size).toLong())
                out.write(copy)
            }
            sequence++
        }
        return out.toByteArray()
    }

    private fun oggCrcWithZeroedField(bytes: ByteArray, page: OggPage): Int {
        val copy = bytes.copyOfRange(page.offset, page.end)
        writeLe32Into(copy, 22, 0)
        return oggCrc(copy, 0, copy.size)
    }

    private fun writeLe32Into(bytes: ByteArray, offset: Int, value: Long) {
        for (i in 0 until 4) {
            bytes[offset + i] = ((value ushr (8 * i)) and 0xFF).toByte()
        }
    }

    private fun writeOggPage(
        out: ByteArrayOutputStream,
        headerType: Int,
        granule: Long,
        serial: Long,
        sequence: Long,
        segments: List<Int>,
        data: ByteArray,
        dataOffset: Int,
        dataLength: Int,
    ) {
        val page = ByteArrayOutputStream(27 + segments.size + dataLength)
        page.write("OggS".toByteArray(Charsets.US_ASCII))
        page.write(0)
        page.write(headerType)
        for (i in 0 until 8) {
            page.write(((granule ushr (8 * i)) and 0xFF).toInt())
        }
        page.writeLe32(serial)
        page.writeLe32(sequence)
        page.writeLe32(0) // CRC placeholder
        page.write(segments.size)
        segments.forEach { page.write(it) }
        page.write(data, dataOffset, dataLength)
        val bytes = page.toByteArray()
        writeLe32Into(bytes, 22, oggCrc(bytes, 0, bytes.size).toLong())
        out.write(bytes)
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
                // ©wrt is the writer/lyricist field, kept separate from
                // composer (audit 11); composer rides a freeform atom.
                "\u00A9wrt" -> if (fields.lyricist.isEmpty()) fields.lyricist = text()
                "\u00A9lyr" -> if (fields.lyrics.isEmpty()) fields.lyrics = text()
                "\u00A9cmt", "desc", "ldes" ->
                    if (fields.comment.isEmpty()) fields.comment = text()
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
                    inIlst && itemType == null && type == "----" ->
                        parseMp4Freeform(bytes, fields, contentStart, boxEnd)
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
                    type == "stsd" ->
                        parseMp4Stsd(bytes, fields, contentStart, boxEnd)
                    type in setOf(
                        "moov", "udta", "trak", "mdia", "minf", "stbl",
                    ) -> walk(contentStart, boxEnd, depth + 1, false, null)
                    else -> Unit
                }
                pos = boxEnd
            }
        }

        walk(0, bytes.size, 0, inIlst = false, itemType = null)
        applyAverageBitrate(fields, bytes.size)
        // Editable unless fragmented (moof/sidx): the writer refuses
        // those, so the save button can be disabled upfront.
        val editable = !hasTopLevelBox(bytes, "moof") &&
            !hasTopLevelBox(bytes, "sidx") && hasTopLevelBox(bytes, "moov")
        return fields.toTags(AudioTagFormat.MP4, editable = editable)
    }

    private fun hasTopLevelBox(bytes: ByteArray, wanted: String): Boolean {
        var pos = 0
        var count = 0
        while (pos + 8 <= bytes.size && count < MAX_FRAMES) {
            count++
            val size32 = bytes.be32(pos)
            val type = bytes.ascii(pos + 4, 4)
            val boxSize: Long = when (size32) {
                1L -> {
                    if (pos + 16 > bytes.size) return false
                    var value = 0L
                    for (i in 0 until 8) {
                        value = (value shl 8) or bytes.u8(pos + 8 + i).toLong()
                    }
                    value
                }
                0L -> (bytes.size - pos).toLong()
                else -> size32
            }
            if (boxSize < 8 || pos + boxSize > bytes.size) return false
            if (type == wanted) return true
            pos += boxSize.toInt()
        }
        return false
    }

    /** mp4a sample entry: channels, sample size (bit depth), sample rate. */
    private fun parseMp4Stsd(
        bytes: ByteArray,
        fields: Fields,
        start: Int,
        end: Int,
    ) {
        // version/flags(4) + entry count(4), then sample entry boxes.
        val pos = start + 8
        if (pos + 8 > end) return
        val entrySize = bytes.be32(pos)
        if (entrySize < 8 || pos + entrySize > end) return
        val entryType = bytes.ascii(pos + 4, 4)
        if (entryType != "mp4a" && entryType != "alac" &&
            entryType != "enca"
        ) {
            return
        }
        val content = pos + 8
        // reserved(6) dataref(2) reserved(8) channels(2) samplesize(2)
        // predefined(2) reserved(2) samplerate 16.16(4)
        if (content + 28 > pos + entrySize) return
        if (fields.channels == 0) fields.channels = bytes.be16(content + 16)
        if (fields.bitDepth == 0) fields.bitDepth = bytes.be16(content + 18)
        if (fields.sampleRateHz == 0) {
            fields.sampleRateHz = (bytes.be32(content + 24) ushr 16).toInt()
        }
    }

    /**
     * Freeform ilst item (`----` with mean/name/data): COMPOSER is where
     * this codec keeps MP4 composer, since ©wrt is the lyricist field.
     */
    private fun parseMp4Freeform(
        bytes: ByteArray,
        fields: Fields,
        start: Int,
        end: Int,
    ) {
        var name = ""
        var value = ""
        var pos = start
        var count = 0
        while (pos + 8 <= end && count < 16) {
            count++
            val size = bytes.be32(pos)
            val type = bytes.ascii(pos + 4, 4)
            if (size < 8 || pos + size > end) return
            val contentStart = pos + 8
            val boxEnd = (pos + size).toInt()
            when (type) {
                // mean/name payloads start with version/flags(4).
                "name" -> if (contentStart + 4 <= boxEnd) {
                    name = bytes.ascii(
                        contentStart + 4, boxEnd - contentStart - 4,
                    ).trim()
                }
                "data" -> if (contentStart + 8 <= boxEnd) {
                    value = cleanText(
                        String(
                            bytes, contentStart + 8,
                            boxEnd - contentStart - 8, Charsets.UTF_8,
                        ),
                    )
                }
            }
            pos = boxEnd
        }
        if (name.equals("COMPOSER", ignoreCase = true) &&
            fields.composer.isEmpty()
        ) {
            fields.composer = value
        }
        if (name.equals("LYRICS:fa", ignoreCase = true) &&
            fields.lyricsTranslation.isEmpty()
        ) {
            fields.lyricsTranslation = cleanText(value, MAX_LYRICS_CHARS)
        }
    }

    // ----------------------------------------------------------------- AIFF

    /**
     * AIFF/AIFC tags: the 'ID3 ' chunk (a whole ID3v2 tag, written by
     * iTunes/ffmpeg) wins field-by-field; the plain text chunks NAME
     * (title), AUTH (artist) and (c)  (copyright -> composer gap-fill)
     * cover files without one. Duration comes from COMM frames/rate.
     * Read-only: writing stays MP3/FLAC/WAV, so editable=false.
     */
    private fun readAiff(bytes: ByteArray): AudioTags {
        if (bytes.size < 12 || !bytes.startsWithAscii(0, "FORM") ||
            !(bytes.startsWithAscii(8, "AIFF") || bytes.startsWithAscii(8, "AIFC"))
        ) {
            return AudioTags(format = AudioTagFormat.AIFF, editable = false)
        }
        val id3Fields = Fields()
        val textFields = Fields()
        var offset = 12
        var chunks = 0
        while (offset + 8 <= bytes.size && chunks++ < MAX_FRAMES) {
            val id = bytes.ascii(offset, 4)
            val size = bytes.be32(offset + 4)
            if (size < 0 || offset + 8L + size > bytes.size) break
            val dataOffset = offset + 8
            val dataSize = size.toInt()
            when (id) {
                "COMM" -> if (dataSize >= 18) {
                    val frames = bytes.be32(dataOffset + 2)
                    val rate = aiffExtended80(bytes, dataOffset + 8)
                    textFields.channels = bytes.be16(dataOffset)
                    textFields.bitDepth = bytes.be16(dataOffset + 6)
                    if (rate >= 1.0 && rate <= 768_000.0) {
                        textFields.sampleRateHz = rate.toInt()
                        if (frames > 0) {
                            textFields.durationMs =
                                (frames * 1_000.0 / rate).toLong()
                        }
                    }
                }
                "ID3 ", "id3 " -> {
                    val parsed = parseId3(bytes, dataOffset, dataOffset + dataSize)
                    if (parsed != null) id3Fields.fillFrom(parsed.fields)
                }
                "NAME" -> if (textFields.title.isEmpty()) {
                    textFields.title = decodeAiffText(bytes, dataOffset, dataSize)
                }
                "AUTH" -> if (textFields.artist.isEmpty()) {
                    textFields.artist = decodeAiffText(bytes, dataOffset, dataSize)
                }
                "(c) " -> if (textFields.composer.isEmpty()) {
                    textFields.composer =
                        decodeAiffText(bytes, dataOffset, dataSize)
                }
            }
            offset += 8 + dataSize + (dataSize and 1)
        }
        val fields = Fields()
        fields.fillFrom(id3Fields)
        fields.fillFrom(textFields)
        return fields.toTags(AudioTagFormat.AIFF, editable = false)
    }

    /** IEEE 754 80-bit extended float (AIFF sample rate) as a Double. */
    private fun aiffExtended80(bytes: ByteArray, offset: Int): Double {
        if (offset < 0 || offset + 10 > bytes.size) return 0.0
        val sign = if (bytes.u8(offset) and 0x80 != 0) -1.0 else 1.0
        val exponent = ((bytes.u8(offset) and 0x7F) shl 8) or
            bytes.u8(offset + 1)
        var mantissa = 0.0
        for (i in 0 until 8) {
            mantissa = mantissa * 256.0 + bytes.u8(offset + 2 + i)
        }
        if (exponent == 0 || mantissa == 0.0) return 0.0
        // Mantissa has an explicit integer bit: value = m / 2^63 * 2^(e-16383).
        return sign * mantissa / 9.223372036854776E18 *
            Math.pow(2.0, (exponent - 16383).toDouble())
    }

    /** AIFF text chunk: NUL-padded plain text, UTF-8 with Latin-1 fallback. */
    private fun decodeAiffText(bytes: ByteArray, offset: Int, size: Int): String {
        var end = offset + size
        while (end > offset && bytes[end - 1].toInt() == 0) end--
        if (end <= offset) return ""
        val utf8 = decodeUtf8Strict(bytes, offset, end - offset)
        val text = utf8 ?: String(bytes, offset, end - offset, Charsets.ISO_8859_1)
        return cleanText(text)
    }

    // ------------------------------------------------------------ MP4 write

    private class Mp4Box(
        val type: String,
        val start: Int,
        val headerSize: Int,
        val size: Long,
    ) {
        val end: Int get() = (start + size).toInt()
        val contentStart: Int get() = start + headerSize
    }

    /**
     * Parses boxes tiling [start, end) exactly; null on any gap, overlap
     * or truncated box. A size-0 box (extends to EOF) is only accepted
     * as the last top-level box by the caller's tiling.
     */
    private fun parseMp4Boxes(
        bytes: ByteArray,
        start: Int,
        end: Int,
    ): List<Mp4Box>? {
        val boxes = ArrayList<Mp4Box>()
        var pos = start
        while (pos < end) {
            if (pos + 8 > end || boxes.size >= MAX_FRAMES) return null
            val size32 = bytes.be32(pos)
            val type = bytes.ascii(pos + 4, 4)
            var headerSize = 8
            val boxSize: Long = when (size32) {
                1L -> {
                    if (pos + 16 > end) return null
                    headerSize = 16
                    var value = 0L
                    for (i in 0 until 8) {
                        value = (value shl 8) or
                            bytes.u8(pos + 8 + i).toLong()
                    }
                    value
                }
                0L -> (end - pos).toLong()
                else -> size32
            }
            if (boxSize < headerSize || pos + boxSize > end) return null
            // uuid boxes carry a 16-byte usertype after the header.
            if (type == "uuid") headerSize += 16
            if (boxSize < headerSize) return null
            boxes.add(Mp4Box(type, pos, headerSize, boxSize))
            pos += boxSize.toInt()
        }
        return if (pos == end) boxes else null
    }

    private fun buildMp4Box(type: String, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(content.size + 8)
        out.writeBe32((content.size + 8).toLong())
        out.write(type.toByteArray(Charsets.ISO_8859_1))
        out.write(content)
        return out.toByteArray()
    }

    private fun mp4DataBox(typeIndicator: Int, value: ByteArray): ByteArray {
        val content = ByteArrayOutputStream(value.size + 8)
        content.writeBe32(typeIndicator.toLong())
        content.writeBe32(0) // locale
        content.write(value)
        return buildMp4Box("data", content.toByteArray())
    }

    private fun mp4TextItem(type: String, value: String): ByteArray =
        buildMp4Box(
            type,
            mp4DataBox(1, value.toByteArray(Charsets.UTF_8)),
        )

    /** Freeform item: ---- / mean / name / data (composer lives here). */
    private fun mp4FreeformItem(name: String, value: String): ByteArray {
        fun namedBox(type: String, text: String): ByteArray {
            val content = ByteArrayOutputStream()
            content.writeBe32(0) // version/flags
            content.write(text.toByteArray(Charsets.UTF_8))
            return buildMp4Box(type, content.toByteArray())
        }
        return buildMp4Box(
            "----",
            namedBox("mean", "com.apple.iTunes") +
                namedBox("name", name) +
                mp4DataBox(1, value.toByteArray(Charsets.UTF_8)),
        )
    }

    private fun isMp4FreeformNamed(
        bytes: ByteArray,
        item: Mp4Box,
        wanted: String,
    ): Boolean {
        if (item.type != "----") return false
        val children = parseMp4Boxes(bytes, item.contentStart, item.end)
            ?: return false
        val nameBox = children.firstOrNull { it.type == "name" }
            ?: return false
        if (nameBox.contentStart + 4 > nameBox.end) return false
        val name = bytes.ascii(
            nameBox.contentStart + 4,
            nameBox.end - nameBox.contentStart - 4,
        ).trim()
        return name.equals(wanted, ignoreCase = true)
    }

    /**
     * Rewrites MP4/M4A metadata atoms (audit 11).
     *
     * Safety bounds: top-level boxes must tile the file exactly, there
     * is exactly one moov, and fragmented files (moof/sidx, whose
     * segment offsets this rewrite cannot fix) are refused. The ilst
     * atom is rebuilt (unknown items verbatim, changed known items
     * replaced, composer as a freeform atom since ©wrt is lyricist),
     * ancestors are re-sized, and every stco/co64 chunk offset pointing
     * past the old moov shifts by the moov size delta; an offset into
     * the moov itself (chunk data inside metadata) is refused rather
     * than guessed. The caller re-parses and validates the output, and
     * TagEditor keeps a backup + hash-verifies what landed.
     */
    private fun writeMp4(
        original: ByteArray,
        changes: TagChanges,
        current: AudioTags,
    ): ByteArray? {
        val top = parseMp4Boxes(original, 0, original.size) ?: return null
        if (top.any { it.type == "moof" || it.type == "sidx" }) return null
        val moov = top.singleOrNull { it.type == "moov" } ?: return null
        val moovChildren = parseMp4Boxes(
            original, moov.contentStart, moov.end,
        ) ?: return null

        // Locate udta/meta/ilst (iTunes), moov/meta/ilst, or udta/ilst.
        val udta = moovChildren.firstOrNull { it.type == "udta" }
        val udtaChildren = udta?.let {
            parseMp4Boxes(original, it.contentStart, it.end) ?: return null
        }
        val meta = udtaChildren?.firstOrNull { it.type == "meta" }
            ?: moovChildren.firstOrNull { it.type == "meta" }
        val metaChildren = meta?.let {
            if (it.contentStart + 4 > it.end) return null
            parseMp4Boxes(original, it.contentStart + 4, it.end)
                ?: return null
        }
        val ilst = metaChildren?.firstOrNull { it.type == "ilst" }
            ?: udtaChildren?.firstOrNull { it.type == "ilst" }
        // ilst under udta while meta lives directly under moov: two
        // metadata homes, refuse rather than leave a stale duplicate.
        if (ilst != null && meta != null && metaChildren != null &&
            metaChildren.none { it.start == ilst.start } &&
            udtaChildren?.any { it.start == ilst.start } == true
        ) {
            return null
        }
        val existingItems = ilst?.let {
            parseMp4Boxes(original, it.contentStart, it.end) ?: return null
        }.orEmpty()

        // What the new ilst must carry. Null value = remove the item.
        val replacements = LinkedHashMap<String, ByteArray?>()
        fun text(type: String, value: String?) {
            if (value == null) return
            replacements[type] =
                if (value.isEmpty()) null else mp4TextItem(type, value)
        }
        text("\u00A9nam", changes.title)
        text("\u00A9ART", changes.artist)
        text("aART", changes.albumArtist)
        text("\u00A9alb", changes.album)
        if (changes.genre != null) {
            text("\u00A9gen", changes.genre)
            replacements["gnre"] = null
        }
        text("\u00A9wrt", changes.lyricist)
        text("\u00A9lyr", changes.lyrics)
        if (changes.year != null) {
            replacements["\u00A9day"] = if (changes.year > 0) {
                mp4TextItem("\u00A9day", "%04d".format(changes.year))
            } else {
                null
            }
        }
        fun numberItem(type: String, value: Int?) {
            if (value == null) return
            if (value <= 0) {
                replacements[type] = null
                return
            }
            // Preserve the existing total (trkn "3/12") when present.
            var total = 0
            val existing = existingItems.firstOrNull { it.type == type }
            if (existing != null) {
                val children = parseMp4Boxes(
                    original, existing.contentStart, existing.end,
                )
                val data = children?.firstOrNull { it.type == "data" }
                if (data != null && data.contentStart + 14 <= data.end) {
                    total = original.be16(data.contentStart + 12)
                }
            }
            val payload = ByteArray(8)
            payload[2] = (value ushr 8).toByte()
            payload[3] = value.toByte()
            payload[4] = (total ushr 8).toByte()
            payload[5] = total.toByte()
            replacements[type] =
                buildMp4Box(type, mp4DataBox(0, payload))
        }
        numberItem("trkn", changes.trackNumber)
        numberItem("disk", changes.discNumber)
        var composerReplacement: ByteArray? = null
        var composerChanged = false
        if (changes.composer != null) {
            composerChanged = true
            composerReplacement = if (changes.composer.isEmpty()) {
                null
            } else {
                mp4FreeformItem("COMPOSER", changes.composer)
            }
        }
        var translationReplacement: ByteArray? = null
        var translationChanged = false
        if (changes.lyricsTranslation != null) {
            translationChanged = true
            translationReplacement =
                if (changes.lyricsTranslation.isEmpty()) {
                    null
                } else {
                    mp4FreeformItem(
                        "LYRICS:fa", changes.lyricsTranslation,
                    )
                }
        }
        val artworkChanged = changes.removeArtwork ||
            changes.artwork != null || changes.artworkMimeType != null
        if (artworkChanged) {
            val image = if (changes.removeArtwork) {
                null
            } else {
                changes.artwork ?: current.artwork
            }
            if (image == null) {
                replacements["covr"] = null
            } else {
                val mime = changes.artworkMimeType
                    ?: sniffArtworkMime(image)
                    ?: current.artworkMimeType ?: "image/jpeg"
                val indicator = when (mime) {
                    "image/jpeg" -> 13
                    "image/png" -> 14
                    // MP4 covr has no honest type for other formats.
                    else -> return null
                }
                replacements["covr"] =
                    buildMp4Box("covr", mp4DataBox(indicator, image))
            }
        }

        // Rebuild ilst: unknown items verbatim in place, replaced known
        // items dropped here and appended fresh below.
        val ilstContent = ByteArrayOutputStream()
        for (item in existingItems) {
            val replaced = item.type in replacements ||
                (composerChanged &&
                    isMp4FreeformNamed(original, item, "COMPOSER")) ||
                (translationChanged &&
                    isMp4FreeformNamed(original, item, "LYRICS:fa"))
            if (!replaced) {
                ilstContent.write(original, item.start, item.size.toInt())
            }
        }
        for ((_, itemBytes) in replacements) {
            if (itemBytes != null) ilstContent.write(itemBytes)
        }
        if (composerReplacement != null) {
            ilstContent.write(composerReplacement)
        }
        if (translationReplacement != null) {
            ilstContent.write(translationReplacement)
        }
        val newIlst = buildMp4Box("ilst", ilstContent.toByteArray())

        // Rebuild ancestors, preserving every sibling box verbatim.
        fun rebuildChildren(
            children: List<Mp4Box>,
            target: Mp4Box?,
            replacement: ByteArray,
        ): ByteArray {
            val out = ByteArrayOutputStream()
            var placed = false
            for (child in children) {
                if (target != null && child.start == target.start) {
                    out.write(replacement)
                    placed = true
                } else {
                    out.write(original, child.start, child.size.toInt())
                }
            }
            if (!placed) out.write(replacement)
            return out.toByteArray()
        }

        val newMeta: ByteArray = if (meta != null && metaChildren != null) {
            val prefix = original.copyOfRange(
                meta.contentStart, meta.contentStart + 4,
            )
            buildMp4Box(
                "meta",
                prefix + rebuildChildren(metaChildren, ilst, newIlst),
            )
        } else {
            // Fresh meta needs an hdlr (mdir) before ilst.
            val hdlrContent = ByteArrayOutputStream()
            hdlrContent.writeBe32(0) // version/flags
            hdlrContent.writeBe32(0) // pre-defined
            hdlrContent.write("mdir".toByteArray(Charsets.US_ASCII))
            hdlrContent.write(ByteArray(12)) // reserved
            hdlrContent.write(0) // empty name
            buildMp4Box(
                "meta",
                ByteArray(4) +
                    buildMp4Box("hdlr", hdlrContent.toByteArray()) +
                    newIlst,
            )
        }
        val newMoov: ByteArray = when {
            udta != null && udtaChildren != null &&
                (meta == null || meta in udtaChildren) -> {
                val newUdta = buildMp4Box(
                    "udta",
                    rebuildChildren(udtaChildren, meta ?: ilst, newMeta),
                )
                buildMp4Box(
                    "moov",
                    rebuildChildren(moovChildren, udta, newUdta),
                )
            }
            meta != null -> buildMp4Box(
                "moov",
                rebuildChildren(moovChildren, meta, newMeta),
            )
            else -> {
                val newUdta = buildMp4Box("udta", newMeta)
                buildMp4Box(
                    "moov",
                    rebuildChildren(moovChildren, null, newUdta),
                )
            }
        }

        val delta = newMoov.size.toLong() - moov.size
        val out = ByteArrayOutputStream(original.size + newMoov.size)
        var newMoovStart = -1
        for (box in top) {
            if (box.start == moov.start) {
                newMoovStart = out.size()
                out.write(newMoov)
            } else {
                out.write(original, box.start, box.size.toInt())
            }
        }
        val output = out.toByteArray()
        if (delta == 0L) return output

        // Shift chunk offsets that point past the old moov.
        val oldMoovEnd = moov.end.toLong()
        fun fixOffsets(start: Int, end: Int, depth: Int): Boolean {
            if (depth > 10) return false
            val boxes = parseMp4Boxes(output, start, end) ?: return false
            for (box in boxes) {
                when (box.type) {
                    "stco", "co64" -> {
                        val entrySize = if (box.type == "stco") 4 else 8
                        if (box.contentStart + 8 > box.end) return false
                        val count = output.be32(box.contentStart + 4)
                        if (count < 0 || count > 4_000_000) return false
                        var pos = box.contentStart + 8
                        if (pos + count * entrySize > box.end) return false
                        repeat(count.toInt()) {
                            var entry = 0L
                            for (i in 0 until entrySize) {
                                entry = (entry shl 8) or
                                    output.u8(pos + i).toLong()
                            }
                            val shifted = when {
                                entry >= oldMoovEnd -> entry + delta
                                entry >= moov.start -> return false
                                else -> entry
                            }
                            if (shifted < 0 || shifted > output.size ||
                                (entrySize == 4 &&
                                    shifted > 0xFFFF_FFFFL)
                            ) {
                                return false
                            }
                            for (i in entrySize - 1 downTo 0) {
                                output[pos + i] =
                                    (shifted ushr (8 * (entrySize - 1 - i)))
                                        .toByte()
                            }
                            pos += entrySize
                        }
                    }
                    "moov", "trak", "mdia", "minf", "stbl" -> {
                        if (!fixOffsets(box.contentStart, box.end, depth + 1)) {
                            return false
                        }
                    }
                    else -> Unit
                }
            }
            return true
        }
        if (newMoovStart < 0 ||
            !fixOffsets(newMoovStart, newMoovStart + newMoov.size, 0)
        ) {
            return null
        }
        return output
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
                "fmt " -> if (chunk.size in 12..4096) {
                    val fmt = chunk.data
                    byteRate = fmt.le32(8)
                    if (fmt.size >= 16) {
                        infoFields.channels = fmt.le16(2)
                        infoFields.sampleRateHz = fmt.le32(4).toInt()
                        infoFields.bitDepth = fmt.le16(14)
                        if (byteRate > 0) {
                            infoFields.bitrateKbps =
                                (byteRate * 8 / 1_000).toInt()
                        }
                    }
                }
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
                "IWRI" -> if (fields.lyricist.isEmpty()) fields.lyricist = value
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
        if (changes.lyricist != null) infoChanges["IWRI"] = changes.lyricist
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
            changes.lyrics != null || changes.lyricsTranslation != null ||
            changes.artwork != null ||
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
                lyricist = changes.lyricist ?: current.lyricist,
                year = changes.year ?: current.year,
                trackNumber = changes.trackNumber ?: current.trackNumber,
                discNumber = changes.discNumber ?: current.discNumber,
                lyrics = changes.lyrics ?: current.lyrics,
                lyricsTranslation = changes.lyricsTranslation
                    ?: current.lyricsTranslation,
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
