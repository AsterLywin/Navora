package io.github.asterlywin.navora.core.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Cover-detection parity: embedded picture (front cover) beats the
 * album-keyed MediaStore thumbnail, which beats a folder cover; the
 * incremental cache is keyed by file version.
 */
@RunWith(RobolectricTestRunner::class)
class EmbeddedArtworkTest {

    // ------------------------------------------------------------ precedence

    @Test
    fun `embedded beats wrong-album mediastore art, mediastore beats folder`() {
        val embedded = "file:///cache/artwork-rows/mediastore/row-abc-384.jpg"
        val mediaStore = "content://media/external/audio/albumart/7"
        val folder = "content://media/external/images/media/9"
        assertEquals(embedded, ArtworkChoice.choose(embedded, mediaStore, folder))
        assertEquals(mediaStore, ArtworkChoice.choose(null, mediaStore, folder))
        assertEquals(folder, ArtworkChoice.choose(null, null, folder))
        assertNull(ArtworkChoice.choose(null, null, null))
    }

    @Test
    fun `folder cover names rank cover before folder before front`() {
        assertTrue(
            ArtworkChoice.folderCoverRank("cover.jpg")!! <
                ArtworkChoice.folderCoverRank("folder.jpg")!!,
        )
        assertTrue(
            ArtworkChoice.folderCoverRank("Folder.PNG")!! <
                ArtworkChoice.folderCoverRank("front.webp")!!,
        )
        assertNull(ArtworkChoice.folderCoverRank("back.jpg"))
        assertNull(ArtworkChoice.folderCoverRank("cover.jpg.bak"))
        assertNull(ArtworkChoice.folderCoverRank("photo.jpg"))
    }

    // ------------------------------------------------------------ cache

    private fun pngBytes(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    @Test
    fun `cache stores downsampled cover keyed by file version`() {
        val dir = Files.createTempDirectory("artwork-rows").toFile()
        try {
            val cache = EmbeddedArtworkCache(dir)
            val uri = "content://media/external/audio/media/42"
            assertEquals(
                EmbeddedArtworkCache.Lookup.Unknown,
                cache.lookup(uri, 1_000L, 5_000L),
            )
            val stored = cache.store(uri, 1_000L, 5_000L, pngBytes(1200, 900))
            assertNotNull(stored)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(stored!!.absolutePath, bounds)
            assertTrue(bounds.outWidth in 1..EmbeddedArtworkCache.MAX_EDGE_PX)
            assertTrue(bounds.outHeight in 1..EmbeddedArtworkCache.MAX_EDGE_PX)

            val hit = cache.lookup(uri, 1_000L, 5_000L)
            assertTrue(hit is EmbeddedArtworkCache.Lookup.Hit)
            // Re-tagged file (new mtime or size) must re-extract.
            assertEquals(
                EmbeddedArtworkCache.Lookup.Unknown,
                cache.lookup(uri, 2_000L, 5_000L),
            )
            assertEquals(
                EmbeddedArtworkCache.Lookup.Unknown,
                cache.lookup(uri, 1_000L, 6_000L),
            )

            // Undecodable bytes are not stored; the none-marker is.
            assertNull(cache.store(uri, 3_000L, 5_000L, byteArrayOf(1, 2, 3)))
            cache.storeNone(uri, 3_000L, 5_000L)
            assertEquals(
                EmbeddedArtworkCache.Lookup.KnownNone,
                cache.lookup(uri, 3_000L, 5_000L),
            )

            // Prune keeps live keys, drops superseded versions.
            cache.prune(setOf(cache.key(uri, 1_000L, 5_000L)))
            assertTrue(cache.lookup(uri, 1_000L, 5_000L)
                is EmbeddedArtworkCache.Lookup.Hit)
            assertEquals(
                EmbeddedArtworkCache.Lookup.Unknown,
                cache.lookup(uri, 3_000L, 5_000L),
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `reload signal generation only moves forward`() {
        val before = ArtworkReloadSignal.currentGeneration()
        ArtworkReloadSignal.requestReload()
        assertEquals(before + 1, ArtworkReloadSignal.currentGeneration())
    }

    // ------------------------------------------------------------ head bounds

    @Test
    fun `head length follows id3 and flac tag sizes`() {
        val id3 = "ID3".toByteArray(Charsets.US_ASCII) +
            byteArrayOf(4, 0, 0) + synchsafe(5000)
        assertEquals(5010L, EmbeddedArtworkExtractor.tagLengthFor(id3))
        assertEquals(
            5010L,
            EmbeddedArtworkExtractor.headLengthFor(id3, 50_000_000L),
        )
        // File smaller than the tag: never read past EOF.
        assertEquals(4000L, EmbeddedArtworkExtractor.headLengthFor(id3, 4000L))

        val flac = "fLaC".toByteArray(Charsets.US_ASCII) +
            byteArrayOf(0, 0, 0, 34) + ByteArray(34) +
            byteArrayOf(0x86.toByte(), 0, 0x10, 0) // last block, 4096 bytes
        assertEquals(4L + 38 + 4 + 4096, EmbeddedArtworkExtractor.tagLengthFor(flac))
    }

    // ------------------------------------------------------------ synthetic tags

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

    private fun synchsafe(value: Int): ByteArray = byteArrayOf(
        ((value ushr 21) and 0x7F).toByte(),
        ((value ushr 14) and 0x7F).toByte(),
        ((value ushr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte(),
    )

    private val backCover: ByteArray =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) +
            ByteArray(32) { 0x11 }
    private val frontCover: ByteArray =
        byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) +
            ByteArray(32) { 0x22 }

    private fun id3Frame(id: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(id.toByteArray(Charsets.US_ASCII))
        out.write(synchsafe(payload.size))
        out.write(0)
        out.write(0)
        out.write(payload)
        return out.toByteArray()
    }

    private fun apicFrame(image: ByteArray, pictureType: Int, mime: String): ByteArray =
        id3Frame(
            "APIC",
            byteArrayOf(0) + mime.toByteArray(Charsets.US_ASCII) +
                byteArrayOf(0, pictureType.toByte(), 0) + image,
        )

    @Test
    fun `mp3 multiple apic prefers front cover type 3`() {
        val frames = apicFrame(backCover, pictureType = 4, mime = "image/jpeg") +
            apicFrame(frontCover, pictureType = 3, mime = "image/png")
        val tag = "ID3".toByteArray(Charsets.US_ASCII) + byteArrayOf(4, 0, 0) +
            synchsafe(frames.size) + frames
        val tags = AudioTagCodec.read(tag + ByteArray(64))
        assertArrayEquals(frontCover, tags.artwork)
        assertEquals("image/png", tags.artworkMimeType)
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

    private fun flacPicture(image: ByteArray, pictureType: Int, mime: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.be32(pictureType.toLong())
        val mimeBytes = mime.toByteArray(Charsets.US_ASCII)
        out.be32(mimeBytes.size.toLong())
        out.write(mimeBytes)
        out.be32(0)
        repeat(4) { out.be32(0) }
        out.be32(image.size.toLong())
        out.write(image)
        return out.toByteArray()
    }

    @Test
    fun `flac multiple picture blocks prefer front cover type 3`() {
        val bytes = "fLaC".toByteArray(Charsets.US_ASCII) +
            flacBlock(0, ByteArray(34), last = false) +
            flacBlock(6, flacPicture(backCover, 4, "image/jpeg"), last = false) +
            flacBlock(6, flacPicture(frontCover, 3, "image/png"), last = true) +
            ByteArray(64)
        val tags = AudioTagCodec.read(bytes)
        assertArrayEquals(frontCover, tags.artwork)
        assertEquals("image/png", tags.artworkMimeType)
    }

    private fun oggPage(packet: ByteArray, sequence: Int): ByteArray {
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
        out.write(0)
        repeat(8) { out.write(0) } // granule
        out.le32(42)
        out.le32(sequence.toLong())
        out.le32(0) // CRC (parser must not depend on it here)
        out.write(segments.size)
        segments.forEach { out.write(it) }
        out.write(packet)
        return out.toByteArray()
    }

    @Test
    fun `ogg multiple metadata block pictures prefer front cover`() {
        val id = ByteArrayOutputStream().apply {
            write(1)
            write("vorbis".toByteArray(Charsets.US_ASCII))
            le32(0)
            write(2)
            le32(44100)
            le32(0); le32(0); le32(0)
            write(0)
            write(1)
        }.toByteArray()
        fun entry(image: ByteArray, type: Int): String {
            val picture = flacPicture(image, type, "image/jpeg")
            return "METADATA_BLOCK_PICTURE=" +
                Base64.getEncoder().encodeToString(picture)
        }
        val entries = listOf(entry(backCover, 4), entry(frontCover, 3))
        val comment = ByteArrayOutputStream().apply {
            write(3)
            write("vorbis".toByteArray(Charsets.US_ASCII))
            val vendor = "vendor".toByteArray(Charsets.UTF_8)
            le32(vendor.size.toLong())
            write(vendor)
            le32(entries.size.toLong())
            for (e in entries) {
                val bytes = e.toByteArray(Charsets.UTF_8)
                le32(bytes.size.toLong())
                write(bytes)
            }
            write(1)
        }.toByteArray()
        val tags = AudioTagCodec.read(oggPage(id, 0) + oggPage(comment, 1))
        assertArrayEquals(frontCover, tags.artwork)
    }

    private fun mp4Box(type: String, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.be32((content.size + 8).toLong())
        out.write(type.toByteArray(Charsets.ISO_8859_1))
        out.write(content)
        return out.toByteArray()
    }

    @Test
    fun `m4a covr png is detected`() {
        val covrData = ByteArrayOutputStream().apply {
            be32(14) // PNG type indicator
            be32(0)
            write(frontCover)
        }.toByteArray()
        val ilst = mp4Box("ilst", mp4Box("covr", mp4Box("data", covrData)))
        val meta = mp4Box("meta", ByteArray(4) + ilst)
        val moov = mp4Box("moov", mp4Box("udta", meta))
        val ftyp = mp4Box(
            "ftyp",
            "M4A ".toByteArray(Charsets.US_ASCII) + ByteArray(8),
        )
        val tags = AudioTagCodec.read(ftyp + moov)
        assertArrayEquals(frontCover, tags.artwork)
        assertEquals("image/png", tags.artworkMimeType)
    }

    @Test
    fun `cache dir buckets are per source`() {
        val base = File("/tmp/cache")
        assertEquals(
            File(File(base, "artwork-rows"), "mediastore"),
            EmbeddedArtworkCache.dirIn(base, "mediastore"),
        )
    }
}
