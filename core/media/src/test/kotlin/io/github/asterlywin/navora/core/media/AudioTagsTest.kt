package io.github.asterlywin.navora.core.media

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AudioTagsTest {

    // ------------------------------------------------------------ builders

    private fun ByteArrayOutputStream.be32(value: Long) {
        write(((value ushr 24) and 0xFF).toInt())
        write(((value ushr 16) and 0xFF).toInt())
        write(((value ushr 8) and 0xFF).toInt())
        write((value and 0xFF).toInt())
    }

    private fun ByteArrayOutputStream.le32(value: Long) {
        write((value and 0xFF).toInt())
        write(((value ushr 8) and 0xFF).toInt())
        write(((value ushr 16) and 0xFF).toInt())
        write(((value ushr 24) and 0xFF).toInt())
    }

    private fun ByteArrayOutputStream.synchsafe(value: Int) {
        write((value ushr 21) and 0x7F)
        write((value ushr 14) and 0x7F)
        write((value ushr 7) and 0x7F)
        write(value and 0x7F)
    }

    private val fakeMp3Audio: ByteArray =
        byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00) +
            ByteArray(512) { (it * 37 % 251).toByte() }

    private val fakeJpeg: ByteArray =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) +
            ByteArray(64) { it.toByte() }

    private fun id3Frame(id: String, payload: ByteArray, version: Int = 4): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(id.toByteArray(Charsets.US_ASCII))
        if (version == 4) out.synchsafe(payload.size) else out.be32(payload.size.toLong())
        out.write(0)
        out.write(0)
        out.write(payload)
        return out.toByteArray()
    }

    private fun textFrame(id: String, value: String, version: Int = 4): ByteArray =
        if (version == 4) {
            id3Frame(id, byteArrayOf(3) + value.toByteArray(Charsets.UTF_8), version)
        } else {
            id3Frame(
                id,
                byteArrayOf(1, 0xFF.toByte(), 0xFE.toByte()) +
                    value.toByteArray(charset("UTF-16LE")),
                version,
            )
        }

    private fun apicFrame(image: ByteArray): ByteArray = id3Frame(
        "APIC",
        byteArrayOf(0) + "image/jpeg".toByteArray(Charsets.US_ASCII) +
            byteArrayOf(0, 3, 0) + image,
    )

    private fun usltFrame(lyrics: String): ByteArray = id3Frame(
        "USLT",
        byteArrayOf(3) + "eng".toByteArray(Charsets.US_ASCII) + byteArrayOf(0) +
            lyrics.toByteArray(Charsets.UTF_8),
    )

    private fun syltFrame(lines: List<Pair<Long, String>>, format: Int = 2): ByteArray {
        val payload = ByteArrayOutputStream()
        payload.write(3) // UTF-8
        payload.write("eng".toByteArray(Charsets.US_ASCII))
        payload.write(format) // 2 = milliseconds
        payload.write(1) // content type: lyrics
        payload.write(0) // empty descriptor
        for ((timeMs, text) in lines) {
            payload.write(text.toByteArray(Charsets.UTF_8))
            payload.write(0)
            payload.be32(timeMs)
        }
        return id3Frame("SYLT", payload.toByteArray())
    }

    private fun id3Tag(frames: ByteArray, version: Int = 4): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("ID3".toByteArray(Charsets.US_ASCII))
        out.write(version)
        out.write(0)
        out.write(0)
        out.synchsafe(frames.size)
        out.write(frames)
        return out.toByteArray()
    }

    private fun sampleMp3(version: Int = 4): ByteArray {
        val frames =
            textFrame("TIT2", "عنوان قدیمی", version) +
                textFrame("TPE1", "خواننده اصلی", version) +
                textFrame("TALB", "آلبوم", version) +
                textFrame("TPE2", "Album Artist", version) +
                textFrame("TCON", "(17)", version) +
                textFrame("TCOM", "آهنگساز", version) +
                textFrame(if (version == 4) "TDRC" else "TYER", "2024-05-01", version) +
                textFrame("TRCK", "3/12", version) +
                textFrame("TPOS", "1/2", version) +
                textFrame("TLEN", "213000", version) +
                id3Frame("XABC", "unknown-keep-me".toByteArray(Charsets.US_ASCII), version) +
                usltFrame("متن ترانه\nخط دوم") +
                apicFrame(fakeJpeg)
        return id3Tag(frames, version) + fakeMp3Audio
    }

    private fun flacBlock(type: Int, data: ByteArray, last: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        out.write((if (last) 0x80 else 0) or type)
        out.write((data.size ushr 16) and 0xFF)
        out.write((data.size ushr 8) and 0xFF)
        out.write(data.size and 0xFF)
        out.write(data)
        return out.toByteArray()
    }

    private fun flacPicture(image: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.be32(3)
        val mime = "image/jpeg".toByteArray(Charsets.US_ASCII)
        out.be32(mime.size.toLong())
        out.write(mime)
        out.be32(0)
        repeat(4) { out.be32(0) }
        out.be32(image.size.toLong())
        out.write(image)
        return out.toByteArray()
    }

    private val fakeFlacAudio: ByteArray =
        byteArrayOf(0xFF.toByte(), 0xF8.toByte()) + ByteArray(256) { (it * 13 % 241).toByte() }

    private fun sampleFlac(): ByteArray {
        val streamInfo = ByteArray(34)
        val sampleRate = 44100
        streamInfo[10] = (sampleRate ushr 12).toByte()
        streamInfo[11] = (sampleRate ushr 4).toByte()
        streamInfo[12] = ((sampleRate and 0xF) shl 4).toByte()
        val totalSamples = 44100L * 180
        for (i in 0 until 4) {
            streamInfo[14 + i] = (totalSamples ushr (24 - 8 * i)).toByte()
        }
        val entries = listOf(
            "TITLE=آهنگ فلک",
            "ARTIST=خواننده فلک",
            "ALBUM=Album",
            "ALBUMARTIST=Album Artist",
            "GENRE=Rock",
            "COMPOSER=Composer",
            "DATE=2023",
            "TRACKNUMBER=5/10",
            "DISCNUMBER=2",
            "LYRICS=متن فلک",
            "CUSTOM=keep-me",
        )
        val comment = ByteArrayOutputStream()
        val vendor = "test-vendor".toByteArray(Charsets.UTF_8)
        comment.le32(vendor.size.toLong())
        comment.write(vendor)
        comment.le32(entries.size.toLong())
        for (entry in entries) {
            val bytes = entry.toByteArray(Charsets.UTF_8)
            comment.le32(bytes.size.toLong())
            comment.write(bytes)
        }
        return "fLaC".toByteArray(Charsets.US_ASCII) +
            flacBlock(0, streamInfo, last = false) +
            flacBlock(4, comment.toByteArray(), last = false) +
            flacBlock(6, flacPicture(fakeJpeg), last = false) +
            flacBlock(1, ByteArray(32), last = true) +
            fakeFlacAudio
    }

    private fun oggCrc(bytes: ByteArray): Long {
        var crc = 0L
        for (b in bytes) {
            crc = crc xor ((b.toLong() and 0xFF) shl 24)
            repeat(8) {
                crc = if (crc and 0x8000_0000L != 0L) {
                    ((crc shl 1) xor 0x04C1_1DB7L) and 0xFFFF_FFFFL
                } else {
                    (crc shl 1) and 0xFFFF_FFFFL
                }
            }
        }
        return crc
    }

    private fun oggPage(
        packet: ByteArray,
        granule: Long,
        sequence: Int,
        headerType: Int = if (sequence == 0) 0x02 else 0,
        serial: Long = 42,
    ): ByteArray {
        val segments = ArrayList<Int>()
        var remaining = packet.size
        while (remaining >= 255) {
            segments.add(255)
            remaining -= 255
        }
        segments.add(remaining)
        val out = ByteArrayOutputStream()
        out.write("OggS".toByteArray(Charsets.US_ASCII))
        out.write(0)
        out.write(headerType)
        for (i in 0 until 8) out.write(((granule ushr (8 * i)) and 0xFF).toInt())
        out.le32(serial)
        out.le32(sequence.toLong())
        out.le32(0) // CRC placeholder, patched below
        out.write(segments.size)
        segments.forEach { out.write(it) }
        out.write(packet)
        val page = out.toByteArray()
        val crc = oggCrc(page)
        for (i in 0 until 4) {
            page[22 + i] = ((crc ushr (8 * i)) and 0xFF).toByte()
        }
        return page
    }

    /** Validates page tiling, sequence and CRCs of a written Ogg file. */
    private fun assertOggChainValid(bytes: ByteArray) {
        var offset = 0
        var sequence = 0
        while (offset < bytes.size) {
            assertEquals("OggS", String(bytes, offset, 4, Charsets.US_ASCII))
            val segmentCount = bytes[offset + 26].toInt() and 0xFF
            var dataSize = 0
            for (i in 0 until segmentCount) {
                dataSize += bytes[offset + 27 + i].toInt() and 0xFF
            }
            val pageSize = 27 + segmentCount + dataSize
            val page = bytes.copyOfRange(offset, offset + pageSize)
            val stored = (0 until 4).fold(0L) { acc, i ->
                acc or ((page[22 + i].toLong() and 0xFF) shl (8 * i))
            }
            for (i in 0 until 4) page[22 + i] = 0
            assertEquals("page $sequence CRC", stored, oggCrc(page))
            val seq = (0 until 4).fold(0L) { acc, i ->
                acc or ((bytes[offset + 18 + i].toLong() and 0xFF) shl (8 * i))
            }
            assertEquals(sequence.toLong(), seq)
            offset += pageSize
            sequence++
        }
        assertEquals(bytes.size, offset)
    }

    private fun vorbisCommentPacket(entries: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(3)
        out.write("vorbis".toByteArray(Charsets.US_ASCII))
        val vendor = "vendor".toByteArray(Charsets.UTF_8)
        out.le32(vendor.size.toLong())
        out.write(vendor)
        out.le32(entries.size.toLong())
        for (entry in entries) {
            val bytes = entry.toByteArray(Charsets.UTF_8)
            out.le32(bytes.size.toLong())
            out.write(bytes)
        }
        out.write(1)
        return out.toByteArray()
    }

    private fun sampleOggVorbis(): ByteArray {
        val id = ByteArrayOutputStream()
        id.write(1)
        id.write("vorbis".toByteArray(Charsets.US_ASCII))
        id.le32(0)
        id.write(2)
        id.le32(44100)
        id.le32(0); id.le32(0); id.le32(0)
        id.write(0)
        id.write(1)
        val comment = vorbisCommentPacket(
            listOf("TITLE=آهنگ آگ", "ARTIST=Artist", "DATE=2022", "TRACKNUMBER=7"),
        )
        return oggPage(id.toByteArray(), 0, 0) +
            oggPage(comment, 0, 1) +
            oggPage(ByteArray(0), 44100L * 60, 2, headerType = 0x04)
    }

    private fun sampleOggOpus(): ByteArray {
        val head = ByteArrayOutputStream()
        head.write("OpusHead".toByteArray(Charsets.US_ASCII))
        head.write(1)
        head.write(2)
        head.write(312 and 0xFF); head.write(312 ushr 8)
        head.le32(48000)
        head.write(0); head.write(0)
        head.write(0)
        val tags = ByteArrayOutputStream()
        tags.write("OpusTags".toByteArray(Charsets.US_ASCII))
        val vendor = "vendor".toByteArray(Charsets.UTF_8)
        tags.le32(vendor.size.toLong())
        tags.write(vendor)
        val entries = listOf("TITLE=Opus Song", "ARTIST=Opus Artist")
        tags.le32(entries.size.toLong())
        for (entry in entries) {
            val bytes = entry.toByteArray(Charsets.UTF_8)
            tags.le32(bytes.size.toLong())
            tags.write(bytes)
        }
        return oggPage(head.toByteArray(), 0, 0) +
            oggPage(tags.toByteArray(), 0, 1) +
            oggPage(ByteArray(0), 48000L * 30 + 312, 2, headerType = 0x04)
    }

    private fun mp4Box(type: ByteArray, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.be32((content.size + 8).toLong())
        out.write(type)
        out.write(content)
        return out.toByteArray()
    }

    private fun mp4Box(type: String, content: ByteArray): ByteArray =
        mp4Box(type.toByteArray(Charsets.ISO_8859_1), content)

    private fun mp4TextItem(type: ByteArray, value: String): ByteArray {
        val data = ByteArrayOutputStream()
        data.be32(1)
        data.be32(0)
        data.write(value.toByteArray(Charsets.UTF_8))
        return mp4Box(type, mp4Box("data", data.toByteArray()))
    }

    private fun sampleMp4(): ByteArray {
        val ftyp = mp4Box("ftyp", "M4A ".toByteArray(Charsets.US_ASCII) + ByteArray(8))
        val mvhdContent = ByteArrayOutputStream()
        mvhdContent.be32(0)
        mvhdContent.be32(0)
        mvhdContent.be32(0)
        mvhdContent.be32(1000)
        mvhdContent.be32(123000)
        mvhdContent.write(ByteArray(80))
        val trknData = ByteArrayOutputStream()
        trknData.be32(0)
        trknData.be32(0)
        trknData.write(byteArrayOf(0, 0, 0, 9, 0, 12, 0, 0))
        val covrData = ByteArrayOutputStream()
        covrData.be32(13)
        covrData.be32(0)
        covrData.write(fakeJpeg)
        val ilst = mp4Box(
            "ilst",
            mp4TextItem(byteArrayOf(0xA9.toByte()) + "nam".toByteArray(Charsets.US_ASCII), "آهنگ ام‌پی‌فور") +
                mp4TextItem(byteArrayOf(0xA9.toByte()) + "ART".toByteArray(Charsets.US_ASCII), "Artist") +
                mp4TextItem("aART".toByteArray(Charsets.US_ASCII), "Album Artist") +
                mp4TextItem(byteArrayOf(0xA9.toByte()) + "alb".toByteArray(Charsets.US_ASCII), "Album") +
                mp4TextItem(byteArrayOf(0xA9.toByte()) + "day".toByteArray(Charsets.US_ASCII), "2021-01-01") +
                mp4TextItem(byteArrayOf(0xA9.toByte()) + "lyr".toByteArray(Charsets.US_ASCII), "متن") +
                mp4Box("trkn", mp4Box("data", trknData.toByteArray())) +
                mp4Box("covr", mp4Box("data", covrData.toByteArray())),
        )
        val meta = mp4Box("meta", ByteArray(4) + ilst)
        val moov = mp4Box("moov", mp4Box("mvhd", mvhdContent.toByteArray()) +
            mp4Box("udta", meta))
        return ftyp + moov + mp4Box("mdat", ByteArray(128))
    }

    private fun wavChunk(id: String, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(id.toByteArray(Charsets.US_ASCII))
        out.le32(data.size.toLong())
        out.write(data)
        if (data.size and 1 == 1) out.write(0)
        return out.toByteArray()
    }

    private val fakeWavData: ByteArray = ByteArray(176400) { (it % 127).toByte() }

    private fun sampleWav(): ByteArray {
        val fmt = ByteArrayOutputStream()
        fmt.write(1); fmt.write(0)
        fmt.write(2); fmt.write(0)
        fmt.le32(44100)
        fmt.le32(176400)
        fmt.write(4); fmt.write(0)
        fmt.write(16); fmt.write(0)
        val info = ByteArrayOutputStream()
        info.write("INFO".toByteArray(Charsets.US_ASCII))
        fun sub(id: String, value: String) {
            info.write(wavChunk(id, value.toByteArray(Charsets.UTF_8) + byteArrayOf(0)))
        }
        sub("INAM", "آهنگ ویو")
        sub("IART", "خواننده ویو")
        sub("IPRD", "Album")
        sub("IGNR", "Rock")
        sub("ICRD", "2020")
        sub("ITRK", "4")
        sub("ICMT", "keep-comment")
        val body = "WAVE".toByteArray(Charsets.US_ASCII) +
            wavChunk("fmt ", fmt.toByteArray()) +
            wavChunk("JUNK", "unknown-chunk".toByteArray(Charsets.US_ASCII)) +
            wavChunk("LIST", info.toByteArray()) +
            wavChunk("data", fakeWavData)
        val out = ByteArrayOutputStream()
        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        out.le32(body.size.toLong())
        out.write(body)
        return out.toByteArray()
    }

    private fun successBytes(result: TagWriteResult): ByteArray {
        assertTrue("expected Success, got $result", result is TagWriteResult.Success)
        return (result as TagWriteResult.Success).bytes
    }

    private fun ByteArray.containsSubsequence(needle: ByteArray): Boolean {
        if (needle.isEmpty()) return true
        outer@ for (i in 0..size - needle.size) {
            for (j in needle.indices) if (this[i + j] != needle[j]) continue@outer
            return true
        }
        return false
    }

    // ------------------------------------------------------------------ MP3

    @Test
    fun `reads mp3 id3v24 persian fields`() {
        val tags = AudioTagCodec.read(sampleMp3())
        assertEquals(AudioTagFormat.MP3_ID3, tags.format)
        assertTrue(tags.editable)
        assertEquals("عنوان قدیمی", tags.title)
        assertEquals("خواننده اصلی", tags.artist)
        assertEquals("آلبوم", tags.album)
        assertEquals("Album Artist", tags.albumArtist)
        assertEquals("Rock", tags.genre)
        assertEquals("آهنگساز", tags.composer)
        assertEquals(2024, tags.year)
        assertEquals(3, tags.trackNumber)
        assertEquals(1, tags.discNumber)
        assertEquals("متن ترانه\nخط دوم", tags.lyrics)
        assertArrayEquals(fakeJpeg, tags.artwork)
        assertEquals("image/jpeg", tags.artworkMimeType)
        assertEquals(213000L, tags.durationMs)
    }

    @Test
    fun `translation embed round trip preserves original every format`() {
        val synced = "[00:01.00]ترجمه خط یک\n[00:03.50]ترجمه خط دو"
        val samples = listOf(
            sampleMp3(), sampleMp3(3), sampleFlac(),
            sampleOggVorbis(), sampleOggOpus(), sampleMp4(), sampleWav(),
        )
        for (sample in samples) {
            val before = AudioTagCodec.read(sample)
            val output = successBytes(
                AudioTagCodec.write(
                    sample,
                    TagChanges(lyricsTranslation = synced),
                ),
            )
            val after = AudioTagCodec.read(output)
            assertEquals(
                "format ${before.format} original preserved",
                before.lyrics, after.lyrics,
            )
            assertTrue(
                "format ${before.format} translation read back: " +
                    after.lyricsTranslation,
                after.lyricsTranslation.contains("ترجمه خط یک") &&
                    after.lyricsTranslation.contains("ترجمه خط دو"),
            )
            // Editing original afterwards keeps the translation.
            val edited = successBytes(
                AudioTagCodec.write(
                    output, TagChanges(lyrics = "متن تازه"),
                ),
            )
            val reread = AudioTagCodec.read(edited)
            assertEquals("متن تازه", reread.lyrics)
            assertTrue(
                "format ${before.format} translation kept",
                reread.lyricsTranslation.contains("ترجمه خط یک"),
            )
            // Removing translation keeps original.
            val removed = successBytes(
                AudioTagCodec.write(
                    edited, TagChanges(lyricsTranslation = ""),
                ),
            )
            val final = AudioTagCodec.read(removed)
            assertEquals("متن تازه", final.lyrics)
            assertEquals("", final.lyricsTranslation)
        }
    }

    @Test
    fun `mp3 translation frames carry fas language and descriptor`() {
        val output = successBytes(
            AudioTagCodec.write(
                sampleMp3(),
                TagChanges(
                    lyricsTranslation =
                        "[00:01.00]ترجمه\n[00:02.00]خط دوم",
                ),
            ),
        )
        val text = String(output, Charsets.ISO_8859_1)
        assertTrue(text.contains("USLT"))
        assertTrue(text.contains("SYLT"))
        assertTrue(text.contains("fas"))
        assertTrue(text.contains("translation"))
    }

    @Test
    fun `mp3 write only title preserves artist unknown frame and audio`() {
        val original = sampleMp3()
        val output = successBytes(
            AudioTagCodec.write(original, TagChanges(title = "عنوان جدید")),
        )
        val tags = AudioTagCodec.read(output)
        assertEquals("عنوان جدید", tags.title)
        assertEquals("خواننده اصلی", tags.artist)
        assertEquals("آلبوم", tags.album)
        assertArrayEquals(fakeJpeg, tags.artwork)
        assertTrue(output.containsSubsequence("unknown-keep-me".toByteArray(Charsets.US_ASCII)))
        assertTrue(output.copyOfRange(output.size - fakeMp3Audio.size, output.size)
            .contentEquals(fakeMp3Audio))
    }

    @Test
    fun `mp3 id3v23 write persian title`() {
        val original = sampleMp3(version = 3)
        assertEquals("عنوان قدیمی", AudioTagCodec.read(original).title)
        val output = successBytes(
            AudioTagCodec.write(original, TagChanges(title = "تیتر تازه", year = 2025)),
        )
        val tags = AudioTagCodec.read(output)
        assertEquals("تیتر تازه", tags.title)
        assertEquals("خواننده اصلی", tags.artist)
        assertEquals(2025, tags.year)
    }

    @Test
    fun `mp3 delete field add lyrics and artwork remove artwork`() {
        val original = sampleMp3()
        val newCover = byteArrayOf(0x89.toByte()) + "PNG".toByteArray(Charsets.US_ASCII) +
            ByteArray(20)
        val output = successBytes(
            AudioTagCodec.write(
                original,
                TagChanges(
                    genre = "",
                    lyrics = "متن تازه",
                    artwork = newCover,
                    artworkMimeType = "image/png",
                ),
            ),
        )
        var tags = AudioTagCodec.read(output)
        assertEquals("", tags.genre)
        assertEquals("متن تازه", tags.lyrics)
        assertArrayEquals(newCover, tags.artwork)
        assertEquals("image/png", tags.artworkMimeType)
        assertEquals("خواننده اصلی", tags.artist)

        val removed = successBytes(
            AudioTagCodec.write(output, TagChanges(removeArtwork = true, lyrics = "")),
        )
        tags = AudioTagCodec.read(removed)
        assertNull(tags.artwork)
        assertEquals("", tags.lyrics)
        assertEquals("عنوان قدیمی", tags.title)
    }

    @Test
    fun `mp3 no change and same value return original bytes`() {
        val original = sampleMp3()
        assertArrayEquals(original, successBytes(AudioTagCodec.write(original, TagChanges())))
        assertArrayEquals(
            original,
            successBytes(AudioTagCodec.write(original, TagChanges(title = "عنوان قدیمی"))),
        )
    }

    @Test
    fun `headerless mp3 gets a tag and keeps audio`() {
        val output = successBytes(
            AudioTagCodec.write(fakeMp3Audio, TagChanges(title = "بدون تگ", artist = "خواننده")),
        )
        val tags = AudioTagCodec.read(output)
        assertEquals("بدون تگ", tags.title)
        assertEquals("خواننده", tags.artist)
        assertTrue(output.copyOfRange(output.size - fakeMp3Audio.size, output.size)
            .contentEquals(fakeMp3Audio))
    }

    // ----------------------------------------------------------------- FLAC

    @Test
    fun `reads flac persian fields and duration`() {
        val tags = AudioTagCodec.read(sampleFlac())
        assertEquals(AudioTagFormat.FLAC, tags.format)
        assertTrue(tags.editable)
        assertEquals("آهنگ فلک", tags.title)
        assertEquals("خواننده فلک", tags.artist)
        assertEquals("Album Artist", tags.albumArtist)
        assertEquals(2023, tags.year)
        assertEquals(5, tags.trackNumber)
        assertEquals(2, tags.discNumber)
        assertEquals("متن فلک", tags.lyrics)
        assertArrayEquals(fakeJpeg, tags.artwork)
        assertEquals(180000L, tags.durationMs)
    }

    @Test
    fun `flac write only title preserves artist custom entry picture and audio`() {
        val output = successBytes(
            AudioTagCodec.write(sampleFlac(), TagChanges(title = "عنوان تازه فلک")),
        )
        val tags = AudioTagCodec.read(output)
        assertEquals("عنوان تازه فلک", tags.title)
        assertEquals("خواننده فلک", tags.artist)
        assertArrayEquals(fakeJpeg, tags.artwork)
        assertTrue(output.containsSubsequence("CUSTOM=keep-me".toByteArray(Charsets.UTF_8)))
        assertTrue(output.containsSubsequence("test-vendor".toByteArray(Charsets.UTF_8)))
        assertTrue(output.copyOfRange(output.size - fakeFlacAudio.size, output.size)
            .contentEquals(fakeFlacAudio))
    }

    @Test
    fun `flac remove and add artwork delete genre`() {
        val removed = successBytes(
            AudioTagCodec.write(sampleFlac(), TagChanges(removeArtwork = true, genre = "")),
        )
        var tags = AudioTagCodec.read(removed)
        assertNull(tags.artwork)
        assertEquals("", tags.genre)
        assertEquals("آهنگ فلک", tags.title)

        val added = successBytes(
            AudioTagCodec.write(removed, TagChanges(artwork = fakeJpeg, lyrics = "متن جدید")),
        )
        tags = AudioTagCodec.read(added)
        assertArrayEquals(fakeJpeg, tags.artwork)
        assertEquals("image/jpeg", tags.artworkMimeType)
        assertEquals("متن جدید", tags.lyrics)
    }

    // ------------------------------------------------------------- Ogg / MP4

    @Test
    fun `ogg vorbis tag lyrics lyricist artwork roundtrip`() {
        val before = AudioTagCodec.read(sampleOggVorbis())
        assertEquals(AudioTagFormat.OGG_VORBIS, before.format)
        assertTrue(before.editable)
        assertEquals("آهنگ آگ", before.title)
        assertEquals(2022, before.year)
        assertEquals(7, before.trackNumber)
        assertEquals(60000L, before.durationMs)
        assertEquals(44100, before.sampleRateHz)
        assertEquals(2, before.channels)

        val output = successBytes(
            AudioTagCodec.write(
                sampleOggVorbis(),
                TagChanges(
                    title = "عنوان تازه",
                    lyrics = "متن ترانه",
                    composer = "آهنگساز",
                    lyricist = "ترانه‌سرا",
                    artwork = fakeJpeg,
                    artworkMimeType = "image/jpeg",
                ),
            ),
        )
        assertOggChainValid(output)
        val tags = AudioTagCodec.read(output)
        assertEquals("عنوان تازه", tags.title)
        assertEquals("Artist", tags.artist)
        assertEquals("متن ترانه", tags.lyrics)
        assertEquals("آهنگساز", tags.composer)
        assertEquals("ترانه‌سرا", tags.lyricist)
        assertArrayEquals(fakeJpeg, tags.artwork)
        assertEquals(60000L, tags.durationMs)
    }

    @Test
    fun `ogg opus tag roundtrip and large comment repaginates`() {
        val before = AudioTagCodec.read(sampleOggOpus())
        assertEquals(AudioTagFormat.OGG_OPUS, before.format)
        assertTrue(before.editable)
        assertEquals(48000, before.sampleRateHz)
        assertEquals(30000L, before.durationMs)

        // ~80 KB of lyrics forces a multi-page comment and shifts the
        // audio page sequence; the chain must stay valid.
        val bigLyrics = "خط ترانه ".repeat(6_000)
        val output = successBytes(
            AudioTagCodec.write(
                sampleOggOpus(),
                TagChanges(title = "Opus تازه", lyrics = bigLyrics),
            ),
        )
        assertOggChainValid(output)
        val tags = AudioTagCodec.read(output)
        assertEquals("Opus تازه", tags.title)
        assertEquals(bigLyrics.trim(), tags.lyrics.trim())
        assertEquals(30000L, tags.durationMs)
    }

    @Test
    fun `ogg chained stream and bad crc are refused`() {
        val chained = sampleOggVorbis() +
            oggPage(ByteArray(4), 0, 0, headerType = 0x02, serial = 99)
        assertTrue(
            AudioTagCodec.write(chained, TagChanges(title = "x"))
                is TagWriteResult.Invalid,
        )
        val corrupt = sampleOggVorbis()
        // Flip a byte inside the comment packet: header CRC now fails.
        corrupt[corrupt.size / 2] =
            (corrupt[corrupt.size / 2].toInt() xor 0xFF).toByte()
        assertTrue(
            AudioTagCodec.write(corrupt, TagChanges(title = "x"))
                is TagWriteResult.Invalid,
        )
    }

    @Test
    fun `mp4 tag lyrics lyricist composer artwork roundtrip`() {
        val before = AudioTagCodec.read(sampleMp4())
        assertEquals(AudioTagFormat.MP4, before.format)
        assertTrue(before.editable)
        assertEquals("آهنگ ام‌پی‌فور", before.title)
        assertEquals(2021, before.year)
        assertEquals(9, before.trackNumber)
        assertEquals(123000L, before.durationMs)

        val output = successBytes(
            AudioTagCodec.write(
                sampleMp4(),
                TagChanges(
                    title = "عنوان ام‌پی‌فور",
                    lyrics = "متن تازه",
                    composer = "آهنگساز",
                    lyricist = "ترانه‌سرا",
                    trackNumber = 3,
                ),
            ),
        )
        val tags = AudioTagCodec.read(output)
        assertEquals("عنوان ام‌پی‌فور", tags.title)
        assertEquals("Artist", tags.artist)
        assertEquals("Album", tags.album)
        assertEquals("متن تازه", tags.lyrics)
        assertEquals("آهنگساز", tags.composer)
        assertEquals("ترانه‌سرا", tags.lyricist)
        assertEquals(3, tags.trackNumber)
        assertArrayEquals(fakeJpeg, tags.artwork)
        assertEquals(123000L, tags.durationMs)
        // mdat payload survives verbatim.
        assertTrue(output.containsSubsequence(ByteArray(128)))
    }

    @Test
    fun `mp4 stco after moov shifts and before moov stays`() {
        // moov with an stco pointing into mdat after it; growing the
        // title must shift that entry by the moov size delta.
        fun build(stcoEntry: Long, title: String): ByteArray {
            val ftyp = mp4Box(
                "ftyp",
                "M4A ".toByteArray(Charsets.US_ASCII) + ByteArray(8),
            )
            val stcoContent = ByteArrayOutputStream()
            stcoContent.be32(0)
            stcoContent.be32(1)
            stcoContent.be32(stcoEntry)
            val trak = mp4Box(
                "trak",
                mp4Box(
                    "mdia",
                    mp4Box(
                        "minf",
                        mp4Box("stbl", mp4Box("stco", stcoContent.toByteArray())),
                    ),
                ),
            )
            val ilst = mp4Box(
                "ilst",
                mp4TextItem(
                    byteArrayOf(0xA9.toByte()) +
                        "nam".toByteArray(Charsets.US_ASCII),
                    title,
                ),
            )
            val moov = mp4Box(
                "moov",
                trak + mp4Box("udta", mp4Box("meta", ByteArray(4) + ilst)),
            )
            return ftyp + moov + mp4Box("mdat", ByteArray(64))
        }
        val probe = build(0, "x")
        val mdatAt = probe.size - 64
        val original = build(mdatAt.toLong(), "x")
        val output = successBytes(
            AudioTagCodec.write(
                original,
                TagChanges(title = "عنوان بسیار طولانی‌تر از قبل برای رشد موو"),
            ),
        )
        val delta = output.size - original.size
        assertTrue(delta > 0)
        // The stco entry now points at the shifted mdat payload.
        val needle = ByteArrayOutputStream()
        needle.be32((mdatAt + delta).toLong())
        assertTrue(output.containsSubsequence(needle.toByteArray()))
        assertEquals(
            "عنوان بسیار طولانی‌تر از قبل برای رشد موو",
            AudioTagCodec.read(output).title,
        )
    }

    @Test
    fun `mp4 fragmented and non jpeg png artwork refused`() {
        val fragmented = sampleMp4() + mp4Box("moof", ByteArray(16))
        assertFalse(AudioTagCodec.read(fragmented).editable)
        assertTrue(
            AudioTagCodec.write(fragmented, TagChanges(title = "x"))
                is TagWriteResult.Invalid,
        )
        assertTrue(
            AudioTagCodec.write(
                sampleMp4(),
                TagChanges(
                    artwork = byteArrayOf(1, 2, 3),
                    artworkMimeType = "image/webp",
                ),
            ) is TagWriteResult.Invalid,
        )
    }

    // ------------------------------------------------------------------ WAV

    @Test
    fun `reads wav info persian and duration`() {
        val tags = AudioTagCodec.read(sampleWav())
        assertEquals(AudioTagFormat.WAV, tags.format)
        assertTrue(tags.editable)
        assertEquals("آهنگ ویو", tags.title)
        assertEquals("خواننده ویو", tags.artist)
        assertEquals(2020, tags.year)
        assertEquals(4, tags.trackNumber)
        assertEquals(1000L, tags.durationMs)
    }

    @Test
    fun `wav write title preserves data and unknown chunks`() {
        val output = successBytes(
            AudioTagCodec.write(sampleWav(), TagChanges(title = "عنوان تازه ویو")),
        )
        val tags = AudioTagCodec.read(output)
        assertEquals("عنوان تازه ویو", tags.title)
        assertEquals("خواننده ویو", tags.artist)
        assertTrue(output.containsSubsequence(fakeWavData))
        assertTrue(output.containsSubsequence("unknown-chunk".toByteArray(Charsets.US_ASCII)))
        assertTrue(output.containsSubsequence("keep-comment".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun `wav add lyrics and artwork via embedded id3 keeps info title`() {
        val output = successBytes(
            AudioTagCodec.write(
                sampleWav(),
                TagChanges(lyrics = "متن ویو", artwork = fakeJpeg, albumArtist = "Album Artist"),
            ),
        )
        val tags = AudioTagCodec.read(output)
        assertEquals("آهنگ ویو", tags.title)
        assertEquals("خواننده ویو", tags.artist)
        assertEquals("Album Artist", tags.albumArtist)
        assertEquals("متن ویو", tags.lyrics)
        assertArrayEquals(fakeJpeg, tags.artwork)
        assertTrue(output.containsSubsequence(fakeWavData))

        // A later title edit must update both INFO and the ID3 chunk.
        val renamed = successBytes(
            AudioTagCodec.write(output, TagChanges(title = "نام دوم")),
        )
        val renamedTags = AudioTagCodec.read(renamed)
        assertEquals("نام دوم", renamedTags.title)
        assertEquals("متن ویو", renamedTags.lyrics)
    }

    // --------------------------------------------------------------- hostile

    @Test
    fun `corrupt empty and hostile input never throws`() {
        assertEquals(AudioTagFormat.UNKNOWN, AudioTagCodec.read(ByteArray(0)).format)
        assertEquals(
            AudioTagFormat.UNKNOWN,
            AudioTagCodec.read("not audio at all".toByteArray()).format,
        )
        // Truncated ID3 header / hostile frame size.
        val hostileId3 = id3Tag(
            "TIT2".toByteArray(Charsets.US_ASCII) +
                byteArrayOf(0x7F, 0x7F, 0x7F, 0x7F, 0, 0) + byteArrayOf(3) +
                "x".toByteArray(),
        ) + fakeMp3Audio
        AudioTagCodec.read(hostileId3)
        // Truncated FLAC block.
        val truncatedFlac = "fLaC".toByteArray(Charsets.US_ASCII) +
            byteArrayOf(0x80.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()) +
            ByteArray(10)
        val flacTags = AudioTagCodec.read(truncatedFlac)
        assertEquals(AudioTagFormat.FLAC, flacTags.format)
        assertFalse(flacTags.editable)
        assertTrue(
            AudioTagCodec.write(truncatedFlac, TagChanges(title = "x"))
                is TagWriteResult.Invalid,
        )
        // Random large-ish garbage.
        val garbage = ByteArray(1_000_000) { (it * 31 % 256).toByte() }
        AudioTagCodec.read(garbage)
        assertTrue(
            AudioTagCodec.write(garbage, TagChanges(title = "x"))
                is TagWriteResult.Unsupported,
        )
        // MP3 extension but garbage content: invalid, not silently tagged.
        assertTrue(
            AudioTagCodec.write(garbage, TagChanges(title = "x"), fileName = "song.mp3")
                is TagWriteResult.Invalid,
        )
    }

    @Test
    fun `invalid changes are rejected`() {
        val mp3 = sampleMp3()
        assertTrue(
            AudioTagCodec.write(mp3, TagChanges(year = -1)) is TagWriteResult.Invalid,
        )
        assertTrue(
            AudioTagCodec.write(mp3, TagChanges(artwork = ByteArray(0)))
                is TagWriteResult.Invalid,
        )
        assertTrue(
            AudioTagCodec.write(mp3, TagChanges(trackNumber = -3))
                is TagWriteResult.Invalid,
        )
        assertTrue(
            AudioTagCodec.write(mp3, TagChanges(artworkMimeType = "not a mime"))
                is TagWriteResult.Invalid,
        )
    }

    @Test
    fun `equals and hashcode compare artwork bytes`() {
        val a = AudioTags(title = "x", artwork = byteArrayOf(1, 2, 3))
        val b = AudioTags(title = "x", artwork = byteArrayOf(1, 2, 3))
        val c = AudioTags(title = "x", artwork = byteArrayOf(1, 2, 4))
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertFalse(a == c)
        assertEquals(
            TagChanges(artwork = byteArrayOf(9)),
            TagChanges(artwork = byteArrayOf(9)),
        )
        assertEquals(
            TagWriteResult.Success(byteArrayOf(1)),
            TagWriteResult.Success(byteArrayOf(1)),
        )
    }

    @Test
    fun `sylt synced lyrics become lrc and win over uslt`() {
        val frames = textFrame("TIT2", "Song") +
            usltFrame("plain line") +
            syltFrame(listOf(0L to "first", 30_500L to "second", 65_000L to "third"))
        val tags = AudioTagCodec.read(id3Tag(frames) + fakeMp3Audio)
        assertTrue(tags.lyrics.contains("[00:00.00]first"))
        assertTrue(tags.lyrics.contains("[00:30.50]second"))
        assertTrue(tags.lyrics.contains("[01:05.00]third"))
        assertFalse(tags.lyrics.contains("plain line"))
    }

    // ------------------------------------------------------ lyrics embed

    private val syncedLrc: String =
        "[ti:Song]\n[offset:+100]\n" +
            "[00:10.10]<00:10.10>خط <00:10.60>اول\n" +
            "[00:20.505]second line\n[00:30.00]third"

    @Test
    fun `mp3 synced lyrics embed as sylt plus plain uslt and round trip`() {
        val output = successBytes(
            AudioTagCodec.write(sampleMp3(), TagChanges(lyrics = syncedLrc)),
        )
        assertTrue(output.containsSubsequence("SYLT".toByteArray(Charsets.US_ASCII)))
        // USLT carries the stripped plain text for players without SYLT.
        assertTrue(
            output.containsSubsequence(
                "خط اول\nsecond line\nthird".toByteArray(Charsets.UTF_8),
            ),
        )
        val tags = AudioTagCodec.read(output)
        assertEquals("عنوان قدیمی", tags.title)
        // Offset applied, word tags stripped, millisecond precision kept.
        assertEquals(
            "[00:10.00]خط اول\n[00:20.405]second line\n[00:29.90]third\n",
            tags.lyrics,
        )
        assertTrue(output.copyOfRange(output.size - fakeMp3Audio.size, output.size)
            .contentEquals(fakeMp3Audio))
    }

    @Test
    fun `mp3 id3v23 synced lyrics embed utf16 sylt and round trip`() {
        val output = successBytes(
            AudioTagCodec.write(
                sampleMp3(version = 3),
                TagChanges(lyrics = "[00:01.00]خط یک\n[01:02.50]خط دو"),
            ),
        )
        assertTrue(output.containsSubsequence("SYLT".toByteArray(Charsets.US_ASCII)))
        assertEquals(
            "[00:01.00]خط یک\n[01:02.50]خط دو\n",
            AudioTagCodec.read(output).lyrics,
        )
    }

    @Test
    fun `mp3 plain lyrics replace sylt and deleting lyrics removes both`() {
        val synced = successBytes(
            AudioTagCodec.write(sampleMp3(), TagChanges(lyrics = syncedLrc)),
        )
        val plain = successBytes(
            AudioTagCodec.write(synced, TagChanges(lyrics = "متن ساده\nخط دوم")),
        )
        assertFalse(plain.containsSubsequence("SYLT".toByteArray(Charsets.US_ASCII)))
        assertEquals("متن ساده\nخط دوم", AudioTagCodec.read(plain).lyrics)

        val deleted = successBytes(
            AudioTagCodec.write(synced, TagChanges(lyrics = "")),
        )
        assertFalse(deleted.containsSubsequence("SYLT".toByteArray(Charsets.US_ASCII)))
        assertFalse(deleted.containsSubsequence("USLT".toByteArray(Charsets.US_ASCII)))
        assertEquals("", AudioTagCodec.read(deleted).lyrics)
    }

    @Test
    fun `mp3 single synced line round trips and re-embed is a no-op`() {
        val output = successBytes(
            AudioTagCodec.write(sampleMp3(), TagChanges(lyrics = "[00:05.00]تنها خط")),
        )
        assertEquals("[00:05.00]تنها خط\n", AudioTagCodec.read(output).lyrics)
        // Same lyrics in another LRC spelling (metadata added) already
        // match the embedded SYLT: the file is returned untouched.
        assertArrayEquals(
            output,
            successBytes(
                AudioTagCodec.write(
                    output,
                    TagChanges(lyrics = "[ti:X]\n[00:05.00]تنها خط"),
                ),
            ),
        )
    }

    @Test
    fun `flac synced lyrics keep lrc text as-is in lyrics field`() {
        val output = successBytes(
            AudioTagCodec.write(sampleFlac(), TagChanges(lyrics = syncedLrc)),
        )
        assertTrue(
            output.containsSubsequence("LYRICS=$syncedLrc".toByteArray(Charsets.UTF_8)),
        )
        assertEquals(syncedLrc, AudioTagCodec.read(output).lyrics)
        assertEquals("آهنگ فلک", AudioTagCodec.read(output).title)

        val plain = successBytes(
            AudioTagCodec.write(output, TagChanges(lyrics = "متن ساده فلک")),
        )
        assertEquals("متن ساده فلک", AudioTagCodec.read(plain).lyrics)
    }

    @Test
    fun `wav synced lyrics keep lrc text as-is without sylt`() {
        val output = successBytes(
            AudioTagCodec.write(sampleWav(), TagChanges(lyrics = syncedLrc)),
        )
        assertFalse(output.containsSubsequence("SYLT".toByteArray(Charsets.US_ASCII)))
        assertEquals(syncedLrc, AudioTagCodec.read(output).lyrics)
        assertEquals("آهنگ ویو", AudioTagCodec.read(output).title)
        assertTrue(output.containsSubsequence(fakeWavData))
    }

    // --------------------------------------------------------------- AIFF

    private fun aiffChunk(id: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(id.toByteArray(Charsets.US_ASCII))
        out.be32(payload.size.toLong())
        out.write(payload)
        if (payload.size % 2 == 1) out.write(0)
        return out.toByteArray()
    }

    private fun extended80(value: Int): ByteArray {
        val out = ByteArray(10)
        var exponent = 0
        var v = value
        while (v > 1) {
            v = v ushr 1
            exponent++
        }
        val biased = exponent + 16383
        out[0] = ((biased ushr 8) and 0x7F).toByte()
        out[1] = (biased and 0xFF).toByte()
        val mantissa = value.toLong() shl (63 - exponent)
        for (i in 0 until 8) {
            out[2 + i] = ((mantissa ushr (56 - 8 * i)) and 0xFF).toByte()
        }
        return out
    }

    private fun sampleAiff(extraChunks: ByteArray): ByteArray {
        val comm = ByteArrayOutputStream()
        comm.write(0); comm.write(2) // channels
        comm.be32(44100L) // sample frames = 1s at 44.1k
        comm.write(0); comm.write(16) // sample size
        comm.write(extended80(44100))
        val ssnd = ByteArrayOutputStream()
        ssnd.be32(0); ssnd.be32(0)
        ssnd.write(ByteArray(16))
        val body = aiffChunk("COMM", comm.toByteArray()) + extraChunks +
            aiffChunk("SSND", ssnd.toByteArray())
        val out = ByteArrayOutputStream()
        out.write("FORM".toByteArray(Charsets.US_ASCII))
        out.be32((4 + body.size).toLong())
        out.write("AIFF".toByteArray(Charsets.US_ASCII))
        out.write(body)
        return out.toByteArray()
    }

    @Test
    fun `aiff id3 chunk tags are read`() {
        val id3 = id3Tag(
            textFrame("TIT2", "آهنگ ایف") +
                textFrame("TPE1", "خواننده") +
                textFrame("TALB", "آلبوم") +
                apicFrame(fakeJpeg),
        )
        val tags = AudioTagCodec.read(
            sampleAiff(aiffChunk("ID3 ", id3)),
            "song.aiff",
            "audio/aiff",
        )
        assertEquals(AudioTagFormat.AIFF, tags.format)
        assertEquals("آهنگ ایف", tags.title)
        assertEquals("خواننده", tags.artist)
        assertEquals("آلبوم", tags.album)
        assertArrayEquals(fakeJpeg, tags.artwork)
        assertEquals(1000L, tags.durationMs)
        assertFalse(tags.editable)
    }

    @Test
    fun `aiff name auth chunks fill gaps and write is unsupported`() {
        val bytes = sampleAiff(
            aiffChunk("NAME", "نام آهنگ".toByteArray(Charsets.UTF_8)) +
                aiffChunk("AUTH", "نویسنده".toByteArray(Charsets.UTF_8)),
        )
        val tags = AudioTagCodec.read(bytes)
        assertEquals(AudioTagFormat.AIFF, tags.format)
        assertEquals("نام آهنگ", tags.title)
        assertEquals("نویسنده", tags.artist)
        val result = AudioTagCodec.write(bytes, TagChanges(title = "x"))
        assertTrue(result is TagWriteResult.Unsupported)
        assertEquals(
            AudioTagFormat.AIFF,
            (result as TagWriteResult.Unsupported).format,
        )
    }

    @Test
    fun `frame timed sylt is ignored not shown out of sync`() {
        val frames = textFrame("TIT2", "Song") +
            usltFrame("plain line") +
            syltFrame(listOf(0L to "first", 100L to "second"), format = 1)
        val tags = AudioTagCodec.read(id3Tag(frames) + fakeMp3Audio)
        assertEquals("plain line", tags.lyrics)
    }

    @Test
    fun `misnamed containers sniff by magic not extension`() {
        // M4A bytes named .mp3 (Telegram-bot rips): covr must surface.
        val m4aAsMp3 = AudioTagCodec.read(
            sampleMp4(), fileName = "song.mp3", mimeType = "audio/mpeg",
        )
        assertEquals(AudioTagFormat.MP4, m4aAsMp3.format)
        assertTrue(m4aAsMp3.artwork.contentEquals(fakeJpeg))
        // MP3 bytes named .m4a: APIC must surface.
        val mp3AsM4a = AudioTagCodec.read(
            sampleMp3(), fileName = "song.m4a", mimeType = "audio/mp4",
        )
        assertEquals(AudioTagFormat.MP3_ID3, mp3AsM4a.format)
        assertTrue(mp3AsM4a.artwork != null)
    }

    @Test
    fun `comment tag is read from mp4 cmt and id3 comm`() {
        val url = "https://www.youtube.com/watch?v=s2OQJy531Aw"
        val ilst = mp4Box(
            "ilst",
            mp4TextItem(
                byteArrayOf(0xA9.toByte()) + "cmt".toByteArray(Charsets.US_ASCII),
                url,
            ),
        )
        val mp4 = mp4Box("ftyp", "M4A ".toByteArray(Charsets.US_ASCII) + ByteArray(8)) +
            mp4Box("moov", mp4Box("udta", mp4Box("meta", ByteArray(4) + ilst)))
        assertEquals(url, AudioTagCodec.read(mp4, fileName = "song.mp3").comment)
        val comm = id3Frame(
            "COMM",
            byteArrayOf(3) + "eng".toByteArray(Charsets.US_ASCII) +
                byteArrayOf(0) + url.toByteArray(Charsets.UTF_8),
        )
        val mp3 = id3Tag(comm) + fakeMp3Audio
        assertEquals(url, AudioTagCodec.read(mp3).comment)
    }
}
