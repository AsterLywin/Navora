package io.github.asterlywin.navora.core.media

import java.io.ByteArrayOutputStream
import java.util.Base64

// ------------------------------------------------------------------ Ogg

internal enum class OggCodec { VORBIS, OPUS, UNKNOWN }

internal class OggScan(
    val codec: OggCodec,
    val packets: List<ByteArray>,
    val lastGranule: Long,
    val sampleRate: Long,
    val preSkip: Long,
)

internal fun AudioTagCodec.oggCodec(bytes: ByteArray): OggCodec = scanOgg(bytes, packetsWanted = 1).codec

/**
 * Walks Ogg pages, reassembling the first [packetsWanted] packets of the
 * first stream and tracking its last granule position for duration.
 * Corrupt pages stop the scan; nothing throws.
 */
internal fun AudioTagCodec.scanOgg(bytes: ByteArray, packetsWanted: Int): OggScan {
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
            first.size >= 7 && first.u8(0) == 1 && first.tagAscii(1, 6) == "vorbis" -> {
                codec = OggCodec.VORBIS
                if (first.size >= 16) sampleRate = first.le32(12)
            }
            first.size >= 8 && first.tagAscii(0, 8) == "OpusHead" -> {
                codec = OggCodec.OPUS
                sampleRate = 48_000L // Opus granules are always 48 kHz.
                if (first.size >= 12) preSkip = first.le16(10).toLong()
            }
        }
    }
    return OggScan(codec, packets, lastGranule, sampleRate, preSkip)
}

internal fun AudioTagCodec.readOgg(bytes: ByteArray, format: AudioTagFormat): AudioTags {
    val scan = scanOgg(bytes, packetsWanted = 2)
    val fields = Fields()
    val commentPacket = scan.packets.getOrNull(1)
    if (commentPacket != null) {
        val commentOffset = when {
            commentPacket.size >= 7 && commentPacket.u8(0) == 3 &&
                commentPacket.tagAscii(1, 6) == "vorbis" -> 7
            commentPacket.size >= 8 && commentPacket.tagAscii(0, 8) == "OpusTags" -> 8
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
                head.tagAscii(1, 6) == "vorbis" -> head.u8(11)
            head.size >= 10 && head.tagAscii(0, 8) == "OpusHead" ->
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
internal fun AudioTagCodec.editedVorbisEntries(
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
internal fun AudioTagCodec.buildVorbisCommentBody(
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

internal class OggPage(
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
internal val oggCrcTable: IntArray by lazy {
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

internal fun AudioTagCodec.oggCrc(bytes: ByteArray, offset: Int, length: Int): Int {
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
internal fun AudioTagCodec.writeOgg(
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
                oldComment.tagAscii(1, 6) != "vorbis" ||
                oldComment.u8(oldComment.lastIndex) != 1
            ) {
                return null
            }
            prefixSize = 7
            framing = true
        }
        AudioTagFormat.OGG_OPUS -> {
            if (oldComment.size < 8 ||
                oldComment.tagAscii(0, 8) != "OpusTags"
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

internal fun AudioTagCodec.oggCrcWithZeroedField(bytes: ByteArray, page: OggPage): Int {
    val copy = bytes.copyOfRange(page.offset, page.end)
    writeLe32Into(copy, 22, 0)
    return oggCrc(copy, 0, copy.size)
}

internal fun AudioTagCodec.writeLe32Into(bytes: ByteArray, offset: Int, value: Long) {
    for (i in 0 until 4) {
        bytes[offset + i] = ((value ushr (8 * i)) and 0xFF).toByte()
    }
}

internal fun AudioTagCodec.writeOggPage(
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
