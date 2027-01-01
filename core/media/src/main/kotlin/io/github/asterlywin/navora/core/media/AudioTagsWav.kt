package io.github.asterlywin.navora.core.media

import java.io.ByteArrayOutputStream

// ------------------------------------------------------------------ WAV

/**
 * A WAV chunk as a range into the source (or an owned replacement).
 * Copying every chunk duplicated the whole `data` chunk — a 256 MB
 * WAV edit held the audio three times over and OOMed low-RAM phones.
 */
internal class WavChunk(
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

internal class WavParsed(
    val chunks: List<WavChunk>,
    val tailSource: ByteArray,
    val tailOffset: Int,
    val valid: Boolean,
    val fields: Fields,
)

internal fun AudioTagCodec.parseWav(bytes: ByteArray): WavParsed? {
    if (bytes.size < 12 || !bytes.startsWithAscii(0, "RIFF") ||
        !bytes.startsWithAscii(8, "WAVE")
    ) {
        return null
    }
    val chunks = ArrayList<WavChunk>()
    var offset = 12
    var valid = true
    while (offset + 8 <= bytes.size && chunks.size < MAX_FRAMES) {
        val id = bytes.tagAscii(offset, 4)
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

internal fun AudioTagCodec.parseWavInfo(listData: ByteArray, fields: Fields) {
    if (listData.size < 4 || !listData.startsWithAscii(0, "INFO")) return
    var offset = 4
    var count = 0
    while (offset + 8 <= listData.size && count < MAX_FRAMES) {
        count++
        val id = listData.tagAscii(offset, 4)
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

internal fun AudioTagCodec.decodeWavInfoText(raw: ByteArray): String {
    var end = raw.size
    while (end > 0 && raw[end - 1].toInt() == 0) end--
    if (end == 0) return ""
    // INFO is historically ANSI; we write UTF-8 (for Persian) and accept
    // both on read: strict UTF-8 first, Latin-1 as fallback.
    val utf8 = decodeUtf8Strict(raw, 0, end)
    val text = utf8 ?: String(raw, 0, end, Charsets.ISO_8859_1)
    return cleanText(text)
}

internal fun AudioTagCodec.readWav(bytes: ByteArray): AudioTags {
    val parsed = parseWav(bytes)
        ?: return AudioTags(format = AudioTagFormat.WAV, editable = false)
    return parsed.fields.toTags(AudioTagFormat.WAV, editable = parsed.valid)
}

internal fun AudioTagCodec.writeWav(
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

internal fun AudioTagCodec.rebuildWavInfo(existing: ByteArray?, changes: Map<String, String?>): ByteArray {
    val kept = ArrayList<WavChunk>()
    if (existing != null && existing.size >= 4) {
        var offset = 4
        var count = 0
        while (offset + 8 <= existing.size && count < MAX_FRAMES) {
            count++
            val id = existing.tagAscii(offset, 4)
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
