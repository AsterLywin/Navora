package io.github.asterlywin.navora.core.media

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

// ------------------------------------------------------------------ ID3

internal class Id3Frame(val id: String, val flags: Int, val payload: ByteArray)

internal class Id3Parsed(
    val version: Int,
    val frames: List<Id3Frame>,
    val bodySize: Int,
    val audioStart: Int,
    val truncated: Boolean,
    val fields: Fields,
)

internal val id3v22FrameMap = mapOf(
    "TT2" to "TIT2", "TP1" to "TPE1", "TAL" to "TALB", "TP2" to "TPE2",
    "TCO" to "TCON", "TCM" to "TCOM", "TYE" to "TYER", "TRK" to "TRCK",
    "TPA" to "TPOS", "ULT" to "USLT", "SLT" to "SYLT", "PIC" to "APIC",
    "TLE" to "TLEN",
)

/** Parses an ID3v2 tag at [offset]; null when no valid header is present. */
internal fun AudioTagCodec.parseId3(bytes: ByteArray, offset: Int, limit: Int): Id3Parsed? {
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
            if (body.size >= 4) 4 + body.tagBe32(0).toInt() else body.size
        } else {
            if (body.size >= 4) body.synchsafe(0).coerceAtLeast(0) else body.size
        }
        if (pos < 0 || pos > body.size) pos = body.size
    }

    val frames = ArrayList<Id3Frame>()
    while (frames.size < MAX_FRAMES) {
        if (version == 2) {
            if (pos + 6 > body.size) break
            val id = body.tagAscii(pos, 3)
            if (id.all { it == '\u0000' }) break
            if (!id.all { it in 'A'..'Z' || it in '0'..'9' }) break
            val size = body.be24(pos + 3)
            if (size < 0 || pos + 6 + size > body.size) break
            val payload = body.copyOfRange(pos + 6, pos + 6 + size)
            frames.add(Id3Frame(id3v22FrameMap[id] ?: id, 0, payload))
            pos += 6 + size
        } else {
            if (pos + 10 > body.size) break
            val id = body.tagAscii(pos, 4)
            if (id.all { it == '\u0000' }) break
            if (!id.all { it in 'A'..'Z' || it in '0'..'9' }) break
            val size = if (version == 4) body.synchsafe(pos + 4)
                else body.tagBe32(pos + 4).toInt()
            if (size < 0 || pos + 10 + size > body.size) break
            val frameFlags = body.tagBe16(pos + 8)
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

internal fun AudioTagCodec.deunsynchronise(body: ByteArray): ByteArray {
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
internal fun AudioTagCodec.decodeId3Text(payload: ByteArray, offset: Int = 1): List<String> {
    if (payload.isEmpty() || offset > payload.size) return emptyList()
    val encoding = payload.u8(0)
    val data = payload.copyOfRange(minOf(offset, payload.size), payload.size)
    val text = decodeId3String(data, encoding)
    return text.split('\u0000').map { it.trim() }.filter { it.isNotEmpty() }
}

internal fun AudioTagCodec.decodeId3String(data: ByteArray, encoding: Int): String = when (encoding) {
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
internal fun AudioTagCodec.findTerminator(data: ByteArray, start: Int, encoding: Int): Int {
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

internal fun AudioTagCodec.id3Fields(frames: List<Id3Frame>): Fields {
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
internal fun AudioTagCodec.id3LangDescriptor(payload: ByteArray, descriptorStart: Int): Pair<String, String> {
    if (payload.size < descriptorStart) return "" to ""
    val encoding = payload.u8(0)
    val language = payload.tagAscii(1, 3).lowercase()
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

internal fun AudioTagCodec.isTranslationFrame(frame: Id3Frame): Boolean {
    if (frame.id != "USLT" && frame.id != "SYLT") return false
    val start = if (frame.id == "SYLT") 6 else 4
    val (language, descriptor) = id3LangDescriptor(frame.payload, start)
    return language == "fas" || descriptor == "translation"
}

internal fun AudioTagCodec.parseUslt(payload: ByteArray): String {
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
internal fun AudioTagCodec.parseSylt(payload: ByteArray): String {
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
        val timeMs = payload.tagBe32(textEnd)
        cursor = textEnd + 4
        if (text.isEmpty()) continue
        out.append('[').append(formatLrcTime(timeMs)).append(']')
            .append(text).append('\n')
        lines++
        if (out.length > MAX_LYRICS_CHARS) break
    }
    return if (lines >= 1) out.toString().take(MAX_LYRICS_CHARS) else ""
}

internal class ArtworkData(val bytes: ByteArray, val mimeType: String?, val isFrontCover: Boolean)

internal fun AudioTagCodec.parseApic(payload: ByteArray): ArtworkData? {
    if (payload.size < 4) return null
    val encoding = payload.u8(0)
    val mimeEnd = findTerminator(payload, 1, 0)
    if (mimeEnd >= payload.size) return null
    val mime = payload.tagAscii(1, mimeEnd - 2).trim().lowercase()
        .takeIf { it.isNotEmpty() && it != "-->" }
    val pictureType = payload.u8(mimeEnd)
    val dataStart = findTerminator(payload, mimeEnd + 1, encoding)
    if (dataStart >= payload.size) return null
    val image = payload.copyOfRange(dataStart, payload.size)
    if (image.isEmpty() || image.size > MAX_ARTWORK_BYTES) return null
    return ArtworkData(image, mime ?: sniffArtworkMime(image), pictureType == 3)
}

internal fun AudioTagCodec.encodeId3TextPayload(version: Int, value: String): ByteArray {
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

internal fun AudioTagCodec.encodeUsltPayload(version: Int, lyrics: String, language: String = "eng", descriptor: String = ""): ByteArray {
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
internal fun AudioTagCodec.encodeSyltPayload(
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

internal fun AudioTagCodec.encodeApicPayload(image: ByteArray, mimeType: String): ByteArray {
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
internal fun AudioTagCodec.buildId3Tag(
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

internal fun AudioTagCodec.readMp3(bytes: ByteArray): AudioTags {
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
            cleanText(bytes.tagAscii(base + offset, length).trim('\u0000', ' '))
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
internal fun AudioTagCodec.applyMp3FrameFacts(fields: Fields, bytes: ByteArray, from: Int) {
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

internal fun AudioTagCodec.writeMp3(original: ByteArray, changes: TagChanges, current: AudioTags): ByteArray? {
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
