package io.github.asterlywin.navora.core.media

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

// ------------------------------------------------------------------ MP4

internal fun AudioTagCodec.readMp4(bytes: ByteArray): AudioTags {
    val fields = Fields()
    var boxCount = 0

    fun parseDataAtom(start: Int, end: Int): Pair<Int, ByteArray>? {
        // data atom payload: type indicator (4) + locale (4) + value.
        if (end - start < 8) return null
        val typeIndicator = bytes.tagBe32(start).toInt() and 0xFFFFFF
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
                val index = value.tagBe16(0) - 1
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
                fields.trackNumber = value.tagBe16(2)
            }
            "disk" -> if (fields.discNumber == 0 && value.size >= 4) {
                fields.discNumber = value.tagBe16(2)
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
            val size32 = bytes.tagBe32(pos)
            val type = bytes.tagAscii(pos + 4, 4)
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
                        timescale = bytes.tagBe32(contentStart + 20)
                        var value = 0L
                        for (i in 0 until 8) {
                            value = (value shl 8) or
                                bytes.u8(contentStart + 24 + i).toLong()
                        }
                        duration = value
                    } else if (contentStart + 20 <= boxEnd) {
                        timescale = bytes.tagBe32(contentStart + 12)
                        duration = bytes.tagBe32(contentStart + 16)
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

internal fun AudioTagCodec.hasTopLevelBox(bytes: ByteArray, wanted: String): Boolean {
    var pos = 0
    var count = 0
    while (pos + 8 <= bytes.size && count < MAX_FRAMES) {
        count++
        val size32 = bytes.tagBe32(pos)
        val type = bytes.tagAscii(pos + 4, 4)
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
internal fun AudioTagCodec.parseMp4Stsd(
    bytes: ByteArray,
    fields: Fields,
    start: Int,
    end: Int,
) {
    // version/flags(4) + entry count(4), then sample entry boxes.
    val pos = start + 8
    if (pos + 8 > end) return
    val entrySize = bytes.tagBe32(pos)
    if (entrySize < 8 || pos + entrySize > end) return
    val entryType = bytes.tagAscii(pos + 4, 4)
    if (entryType != "mp4a" && entryType != "alac" &&
        entryType != "enca"
    ) {
        return
    }
    val content = pos + 8
    // reserved(6) dataref(2) reserved(8) channels(2) samplesize(2)
    // predefined(2) reserved(2) samplerate 16.16(4)
    if (content + 28 > pos + entrySize) return
    if (fields.channels == 0) fields.channels = bytes.tagBe16(content + 16)
    if (fields.bitDepth == 0) fields.bitDepth = bytes.tagBe16(content + 18)
    if (fields.sampleRateHz == 0) {
        fields.sampleRateHz = (bytes.tagBe32(content + 24) ushr 16).toInt()
    }
}

/**
 * Freeform ilst item (`----` with mean/name/data): COMPOSER is where
 * this codec keeps MP4 composer, since ©wrt is the lyricist field.
 */
internal fun AudioTagCodec.parseMp4Freeform(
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
        val size = bytes.tagBe32(pos)
        val type = bytes.tagAscii(pos + 4, 4)
        if (size < 8 || pos + size > end) return
        val contentStart = pos + 8
        val boxEnd = (pos + size).toInt()
        when (type) {
            // mean/name payloads start with version/flags(4).
            "name" -> if (contentStart + 4 <= boxEnd) {
                name = bytes.tagAscii(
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
internal fun AudioTagCodec.readAiff(bytes: ByteArray): AudioTags {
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
        val id = bytes.tagAscii(offset, 4)
        val size = bytes.tagBe32(offset + 4)
        if (size < 0 || offset + 8L + size > bytes.size) break
        val dataOffset = offset + 8
        val dataSize = size.toInt()
        when (id) {
            "COMM" -> if (dataSize >= 18) {
                val frames = bytes.tagBe32(dataOffset + 2)
                val rate = aiffExtended80(bytes, dataOffset + 8)
                textFields.channels = bytes.tagBe16(dataOffset)
                textFields.bitDepth = bytes.tagBe16(dataOffset + 6)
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
internal fun AudioTagCodec.aiffExtended80(bytes: ByteArray, offset: Int): Double {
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
internal fun AudioTagCodec.decodeAiffText(bytes: ByteArray, offset: Int, size: Int): String {
    var end = offset + size
    while (end > offset && bytes[end - 1].toInt() == 0) end--
    if (end <= offset) return ""
    val utf8 = decodeUtf8Strict(bytes, offset, end - offset)
    val text = utf8 ?: String(bytes, offset, end - offset, Charsets.ISO_8859_1)
    return cleanText(text)
}

// ------------------------------------------------------------ MP4 write

internal class Mp4Box(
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
internal fun AudioTagCodec.parseMp4Boxes(
    bytes: ByteArray,
    start: Int,
    end: Int,
): List<Mp4Box>? {
    val boxes = ArrayList<Mp4Box>()
    var pos = start
    while (pos < end) {
        if (pos + 8 > end || boxes.size >= MAX_FRAMES) return null
        val size32 = bytes.tagBe32(pos)
        val type = bytes.tagAscii(pos + 4, 4)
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

internal fun AudioTagCodec.buildMp4Box(type: String, content: ByteArray): ByteArray {
    val out = ByteArrayOutputStream(content.size + 8)
    out.writeBe32((content.size + 8).toLong())
    out.write(type.toByteArray(Charsets.ISO_8859_1))
    out.write(content)
    return out.toByteArray()
}

internal fun AudioTagCodec.mp4DataBox(typeIndicator: Int, value: ByteArray): ByteArray {
    val content = ByteArrayOutputStream(value.size + 8)
    content.writeBe32(typeIndicator.toLong())
    content.writeBe32(0) // locale
    content.write(value)
    return buildMp4Box("data", content.toByteArray())
}

internal fun AudioTagCodec.mp4TextItem(type: String, value: String): ByteArray =
    buildMp4Box(
        type,
        mp4DataBox(1, value.toByteArray(Charsets.UTF_8)),
    )

/** Freeform item: ---- / mean / name / data (composer lives here). */
internal fun AudioTagCodec.mp4FreeformItem(name: String, value: String): ByteArray {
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

internal fun AudioTagCodec.isMp4FreeformNamed(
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
    val name = bytes.tagAscii(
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
internal fun AudioTagCodec.writeMp4(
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
                total = original.tagBe16(data.contentStart + 12)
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
                    val count = output.tagBe32(box.contentStart + 4)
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
