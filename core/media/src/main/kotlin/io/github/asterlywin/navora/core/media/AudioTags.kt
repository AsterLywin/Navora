package io.github.asterlywin.navora.core.media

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

    internal const val MAX_TEXT_CHARS: Int = 100_000
    internal const val MAX_LYRICS_CHARS: Int = 1_000_000
    internal const val MAX_ARTWORK_BYTES: Int = 32 * 1024 * 1024
    internal const val MAX_FRAMES: Int = 10_000
    internal const val MAX_METADATA_BYTES: Long = 64L * 1024 * 1024

    // MPEG audio bitrate tables (kbps) by bitrate index 0..15.
    internal val MP3_BR_V1_L1 = intArrayOf(
        0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448, 0,
    )
    internal val MP3_BR_V1_L2 = intArrayOf(
        0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384, 0,
    )
    internal val MP3_BR_V1_L3 = intArrayOf(
        0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0,
    )
    internal val MP3_BR_V2_L1 = intArrayOf(
        0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256, 0,
    )
    internal val MP3_BR_V2_L23 = intArrayOf(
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
    internal class SyncedLyrics(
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
    internal fun parseSyncedLyrics(lyrics: String): SyncedLyrics? {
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
    internal fun formatLrcTime(timeMs: Long): String {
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

}
