package io.github.asterlywin.navora.core.media

import java.io.ByteArrayOutputStream
import java.util.Base64

// ----------------------------------------------------------------- FLAC

internal class FlacBlock(val type: Int, val data: ByteArray)

internal class FlacParsed(
    val blocks: List<FlacBlock>,
    val audioStart: Int,
    val valid: Boolean,
    val vendor: String,
    val commentEntries: List<Pair<String, String>>,
    val fields: Fields,
)

internal fun AudioTagCodec.parseFlac(bytes: ByteArray): FlacParsed? {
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

internal fun AudioTagCodec.flacDurationMs(streamInfo: ByteArray): Long {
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
internal fun AudioTagCodec.parseVorbisComment(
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

internal fun AudioTagCodec.applyVorbisEntries(fields: Fields, entries: List<Pair<String, String>>) {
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

internal fun AudioTagCodec.parseFlacPicture(data: ByteArray): ArtworkData? {
    var pos = 0
    fun readBe32(): Long? {
        if (pos + 4 > data.size) return null
        val value = data.tagBe32(pos)
        pos += 4
        return value
    }
    val pictureType = readBe32() ?: return null
    val mimeLength = readBe32() ?: return null
    if (mimeLength < 0 || mimeLength > data.size - pos) return null
    val mime = data.tagAscii(pos, mimeLength.toInt()).trim().lowercase()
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

internal fun AudioTagCodec.buildFlacPicture(image: ByteArray, mimeType: String): ByteArray {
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

internal fun AudioTagCodec.readFlac(bytes: ByteArray): AudioTags {
    val parsed = parseFlac(bytes)
        ?: return AudioTags(format = AudioTagFormat.FLAC, editable = false)
    applyAverageBitrate(parsed.fields, bytes.size)
    return parsed.fields.toTags(AudioTagFormat.FLAC, editable = parsed.valid)
}

/** Average bitrate from size/duration when both are known (VBR-safe). */
internal fun AudioTagCodec.applyAverageBitrate(fields: Fields, fileSizeBytes: Int) {
    if (fields.bitrateKbps == 0 && fields.durationMs > 0 &&
        fileSizeBytes > 0
    ) {
        val kbps = fileSizeBytes.toLong() * 8_000L / fields.durationMs / 1_000L
        if (kbps in 1..100_000) fields.bitrateKbps = kbps.toInt()
    }
}

internal fun AudioTagCodec.writeFlac(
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
