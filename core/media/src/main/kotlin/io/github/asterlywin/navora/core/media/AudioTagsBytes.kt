package io.github.asterlywin.navora.core.media

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

// ------------------------------------------------------------- detection

internal fun AudioTagCodec.detectFormat(
    bytes: ByteArray,
    fileName: String?,
    mimeType: String?,
): AudioTagFormat {
    if (bytes.size >= 4 && bytes.tagAscii(0, 4) == "fLaC") return AudioTagFormat.FLAC
    if (bytes.size >= 4 && bytes.tagAscii(0, 4) == "OggS") {
        return when (oggCodec(bytes)) {
            OggCodec.VORBIS -> AudioTagFormat.OGG_VORBIS
            OggCodec.OPUS -> AudioTagFormat.OGG_OPUS
            OggCodec.UNKNOWN -> AudioTagFormat.UNKNOWN
        }
    }
    if (bytes.size >= 12 && bytes.tagAscii(0, 4) == "RIFF" && bytes.tagAscii(8, 4) == "WAVE") {
        return AudioTagFormat.WAV
    }
    if (bytes.size >= 12 && bytes.tagAscii(0, 4) == "FORM" &&
        (bytes.tagAscii(8, 4) == "AIFF" || bytes.tagAscii(8, 4) == "AIFC")
    ) {
        return AudioTagFormat.AIFF
    }
    if (bytes.size >= 8 && (bytes.tagAscii(4, 4) == "ftyp" || bytes.tagAscii(4, 4) == "styp")) {
        return AudioTagFormat.MP4
    }
    if (bytes.size >= 3 && bytes.tagAscii(0, 3) == "ID3") return AudioTagFormat.MP3_ID3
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

internal fun AudioTagCodec.isMp3FrameSync(bytes: ByteArray, offset: Int): Boolean {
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

internal class Fields {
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

internal fun ByteArray.u8(offset: Int): Int = this[offset].toInt() and 0xFF

internal fun ByteArray.tagBe16(offset: Int): Int = (u8(offset) shl 8) or u8(offset + 1)

internal fun ByteArray.tagBe32(offset: Int): Long =
    (u8(offset).toLong() shl 24) or (u8(offset + 1).toLong() shl 16) or
        (u8(offset + 2).toLong() shl 8) or u8(offset + 3).toLong()

internal fun ByteArray.be24(offset: Int): Int =
    (u8(offset) shl 16) or (u8(offset + 1) shl 8) or u8(offset + 2)

internal fun ByteArray.le16(offset: Int): Int = u8(offset) or (u8(offset + 1) shl 8)

internal fun ByteArray.le32(offset: Int): Long =
    u8(offset).toLong() or (u8(offset + 1).toLong() shl 8) or
        (u8(offset + 2).toLong() shl 16) or (u8(offset + 3).toLong() shl 24)

internal fun ByteArray.le64(offset: Int): Long {
    var value = 0L
    for (i in 7 downTo 0) value = (value shl 8) or u8(offset + i).toLong()
    return value
}

/** Synchsafe 28-bit integer, or -1 when a byte has its high bit set. */
internal fun ByteArray.synchsafe(offset: Int): Int {
    var value = 0
    for (i in 0 until 4) {
        val b = u8(offset + i)
        if (b and 0x80 != 0) return -1
        value = (value shl 7) or b
    }
    return value
}

internal fun ByteArray.tagAscii(offset: Int, length: Int): String {
    if (offset < 0 || offset + length > size) return ""
    return String(this, offset, length, Charsets.ISO_8859_1)
}

internal fun ByteArray.startsWithAscii(offset: Int, text: String): Boolean =
    tagAscii(offset, text.length) == text

internal fun ByteArrayOutputStream.writeBe32(value: Long) {
    write(((value ushr 24) and 0xFF).toInt())
    write(((value ushr 16) and 0xFF).toInt())
    write(((value ushr 8) and 0xFF).toInt())
    write((value and 0xFF).toInt())
}

internal fun ByteArrayOutputStream.writeLe32(value: Long) {
    write((value and 0xFF).toInt())
    write(((value ushr 8) and 0xFF).toInt())
    write(((value ushr 16) and 0xFF).toInt())
    write(((value ushr 24) and 0xFF).toInt())
}

internal fun ByteArrayOutputStream.writeSynchsafe(value: Int) {
    write((value ushr 21) and 0x7F)
    write((value ushr 14) and 0x7F)
    write((value ushr 7) and 0x7F)
    write(value and 0x7F)
}

internal fun AudioTagCodec.decodeUtf8Strict(bytes: ByteArray, offset: Int, length: Int): String? = try {
    Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes, offset, length)).toString()
} catch (e: Exception) {
    null
}

internal fun AudioTagCodec.cleanText(value: String, cap: Int = AudioTagCodec.MAX_TEXT_CHARS): String =
    value.replace("\u0000", "").trim().take(cap)

internal fun AudioTagCodec.parseLeadingInt(value: String): Int =
    value.trim().takeWhile { it.isDigit() }.toIntOrNull() ?: 0

internal fun AudioTagCodec.parseYear(value: String): Int {
    val digits = Regex("""\d{4}""").find(value)?.value?.toIntOrNull() ?: return 0
    return if (digits in 1..9999) digits else 0
}

internal fun AudioTagCodec.sniffArtworkMime(bytes: ByteArray): String? = when {
    bytes.size >= 3 && bytes.u8(0) == 0xFF && bytes.u8(1) == 0xD8 && bytes.u8(2) == 0xFF ->
        "image/jpeg"
    bytes.size >= 8 && bytes.u8(0) == 0x89 && bytes.tagAscii(1, 3) == "PNG" -> "image/png"
    bytes.size >= 6 && (bytes.tagAscii(0, 6) == "GIF87a" || bytes.tagAscii(0, 6) == "GIF89a") ->
        "image/gif"
    bytes.size >= 12 && bytes.tagAscii(0, 4) == "RIFF" && bytes.tagAscii(8, 4) == "WEBP" ->
        "image/webp"
    bytes.size >= 2 && bytes.tagAscii(0, 2) == "BM" -> "image/bmp"
    else -> null
}

internal val genreNames: List<String> = (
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

internal fun AudioTagCodec.resolveGenre(raw: String): String {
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
