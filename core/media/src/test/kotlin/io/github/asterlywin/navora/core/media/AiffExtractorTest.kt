package io.github.asterlywin.navora.core.media

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import java.io.ByteArrayOutputStream
import java.io.EOFException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Synthetic AIFF/AIFC: header parsing, PCM conversion to little-endian
 * sink format, seek map and refusal of compressed AIFC. No Android
 * Robolectric only because Media3's ParsableByteArray/Uri touch Android
 * stubs even for pure byte work.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class AiffExtractorTest {

    // ---------------------------------------------------------- builders

    private fun ByteArrayOutputStream.be16(value: Int) {
        write((value ushr 8) and 0xFF)
        write(value and 0xFF)
    }

    private fun ByteArrayOutputStream.be32(value: Long) {
        write(((value ushr 24) and 0xFF).toInt())
        write(((value ushr 16) and 0xFF).toInt())
        write(((value ushr 8) and 0xFF).toInt())
        write((value and 0xFF).toInt())
    }

    /** 80-bit IEEE extended encoding of an integer sample rate. */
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

    private fun chunk(id: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(id.toByteArray(Charsets.US_ASCII))
        out.be32(payload.size.toLong())
        out.write(payload)
        if (payload.size % 2 == 1) out.write(0)
        return out.toByteArray()
    }

    private fun aiff(
        channels: Int = 2,
        sampleSize: Int = 16,
        sampleRate: Int = 44100,
        pcm: ByteArray,
        compression: String? = null,
        frames: Int? = null,
        extraChunks: ByteArray = ByteArray(0),
    ): ByteArray {
        val frameSize = channels * ((sampleSize + 7) / 8)
        val frameCount = frames ?: (pcm.size / frameSize)
        val comm = ByteArrayOutputStream()
        comm.be16(channels)
        comm.be32(frameCount.toLong())
        comm.be16(sampleSize)
        comm.write(extended80(sampleRate))
        if (compression != null) {
            comm.write(compression.toByteArray(Charsets.US_ASCII))
            comm.write(0) // empty Pascal name
        }
        val ssndPayload = ByteArrayOutputStream()
        ssndPayload.be32(0) // offset
        ssndPayload.be32(0) // block size
        ssndPayload.write(pcm)
        val body = chunk("COMM", comm.toByteArray()) + extraChunks +
            chunk("SSND", ssndPayload.toByteArray())
        val out = ByteArrayOutputStream()
        out.write("FORM".toByteArray(Charsets.US_ASCII))
        out.be32((4 + body.size).toLong())
        out.write(
            (if (compression != null) "AIFC" else "AIFF")
                .toByteArray(Charsets.US_ASCII),
        )
        out.write(body)
        return out.toByteArray()
    }

    // ------------------------------------------------------------- fakes

    private class FakeInput(private val data: ByteArray) : ExtractorInput {
        var pos = 0
        private var peekPos = 0
        override fun read(target: ByteArray, offset: Int, length: Int): Int {
            if (pos >= data.size) return C.RESULT_END_OF_INPUT
            val count = minOf(length, data.size - pos)
            System.arraycopy(data, pos, target, offset, count)
            pos += count
            return count
        }
        override fun readFully(target: ByteArray, offset: Int, length: Int) {
            if (!readFully(target, offset, length, true)) throw EOFException()
        }
        override fun readFully(
            target: ByteArray,
            offset: Int,
            length: Int,
            allowEndOfInput: Boolean,
        ): Boolean {
            if (data.size - pos < length) {
                pos = data.size
                return false
            }
            System.arraycopy(data, pos, target, offset, length)
            pos += length
            return true
        }
        override fun skipFully(length: Int) {
            if (!skipFully(length, true)) throw EOFException()
        }
        override fun skipFully(length: Int, allowEndOfInput: Boolean): Boolean {
            if (data.size - pos < length) {
                pos = data.size
                return false
            }
            pos += length
            return true
        }
        override fun peekFully(target: ByteArray, offset: Int, length: Int) {
            if (!peekFully(target, offset, length, true)) throw EOFException()
        }
        override fun peekFully(
            target: ByteArray,
            offset: Int,
            length: Int,
            allowEndOfInput: Boolean,
        ): Boolean {
            if (data.size - peekPos < length) return false
            System.arraycopy(data, peekPos, target, offset, length)
            peekPos += length
            return true
        }
        override fun advancePeekPosition(
            length: Int,
            allowEndOfInput: Boolean,
        ): Boolean {
            if (data.size - peekPos < length) {
                peekPos = data.size
                return false
            }
            peekPos += length
            return true
        }
        override fun advancePeekPosition(length: Int) {
            if (!advancePeekPosition(length, true)) throw EOFException()
        }
        override fun skip(length: Int): Int {
            if (pos >= data.size) return C.RESULT_END_OF_INPUT
            val count = minOf(length, data.size - pos)
            pos += count
            return count
        }
        override fun peek(target: ByteArray, offset: Int, length: Int): Int {
            if (peekPos >= data.size) return C.RESULT_END_OF_INPUT
            val count = minOf(length, data.size - peekPos)
            System.arraycopy(data, peekPos, target, offset, count)
            peekPos += count
            return count
        }
        override fun <E : Throwable> setRetryPosition(position: Long, e: E) {
            throw e
        }
        override fun resetPeekPosition() {
            peekPos = pos
        }
        override fun getPeekPosition(): Long = peekPos.toLong()
        override fun getPosition(): Long = pos.toLong()
        override fun getLength(): Long = data.size.toLong()
    }

    private class FakeTrackOutput : TrackOutput {
        var format: Format? = null
        val samples = mutableListOf<ByteArray>()
        val timesUs = mutableListOf<Long>()
        override fun format(format: Format) {
            this.format = format
        }
        override fun sampleData(
            input: androidx.media3.common.DataReader,
            length: Int,
            allowEndOfInput: Boolean,
            sampleDataPart: Int,
        ): Int = 0
        override fun sampleData(
            data: ParsableByteArray,
            length: Int,
            sampleDataPart: Int,
        ) {
            val bytes = ByteArray(length)
            data.readBytes(bytes, 0, length)
            samples += bytes
        }
        override fun sampleMetadata(
            timeUs: Long,
            flags: Int,
            size: Int,
            offset: Int,
            cryptoData: TrackOutput.CryptoData?,
        ) {
            timesUs += timeUs
        }
    }

    private class FakeOutput : ExtractorOutput {
        val track = FakeTrackOutput()
        var seekMap: SeekMap? = null
        override fun track(id: Int, type: Int): TrackOutput = track
        override fun endTracks() = Unit
        override fun seekMap(seekMap: SeekMap) {
            this.seekMap = seekMap
        }
    }

    private fun extractAll(bytes: ByteArray): Pair<FakeOutput, AiffExtractor> {
        val extractor = AiffExtractor()
        val output = FakeOutput()
        extractor.init(output)
        val input = FakeInput(bytes)
        val holder = PositionHolder()
        while (true) {
            val result = extractor.read(input, holder)
            if (result == Extractor.RESULT_END_OF_INPUT) break
            assertEquals(Extractor.RESULT_CONTINUE, result)
        }
        return output to extractor
    }

    // -------------------------------------------------------------- tests

    @Test
    fun sniffAcceptsAiffAndRejectsOthers() {
        val extractor = AiffExtractor()
        val good = aiff(pcm = ByteArray(8))
        assertTrue(extractor.sniff(FakeInput(good)))
        assertFalse(
            extractor.sniff(
                FakeInput("RIFF....WAVE".toByteArray(Charsets.US_ASCII)),
            ),
        )
        assertFalse(extractor.sniff(FakeInput(ByteArray(4))))
    }

    @Test
    fun pcm16StereoConvertsBigToLittleEndian() {
        // Frames: (0x0102, 0x0304), (0xFF00, 0x8000)
        val pcm = byteArrayOf(
            0x01, 0x02, 0x03, 0x04,
            0xFF.toByte(), 0x00, 0x80.toByte(), 0x00,
        )
        val (output, _) = extractAll(aiff(pcm = pcm))
        assertEquals(2, output.track.format?.channelCount)
        assertEquals(44100, output.track.format?.sampleRate)
        assertEquals(C.ENCODING_PCM_16BIT, output.track.format?.pcmEncoding)
        assertArrayEquals(
            byteArrayOf(
                0x02, 0x01, 0x04, 0x03,
                0x00, 0xFF.toByte(), 0x00, 0x80.toByte(),
            ),
            output.track.samples.single(),
        )
        assertEquals(listOf(0L), output.track.timesUs)
    }

    @Test
    fun pcm8SignedBecomesUnsigned() {
        val pcm = byteArrayOf(0x00, 0x7F, 0x80.toByte(), 0xFF.toByte())
        val (output, _) = extractAll(
            aiff(channels = 1, sampleSize = 8, pcm = pcm),
        )
        assertEquals(C.ENCODING_PCM_8BIT, output.track.format?.pcmEncoding)
        assertArrayEquals(
            byteArrayOf(0x80.toByte(), 0xFF.toByte(), 0x00, 0x7F),
            output.track.samples.single(),
        )
    }

    @Test
    fun pcm24ReversesEachSample() {
        val pcm = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06)
        val (output, _) = extractAll(
            aiff(channels = 1, sampleSize = 24, pcm = pcm),
        )
        assertEquals(C.ENCODING_PCM_24BIT, output.track.format?.pcmEncoding)
        assertArrayEquals(
            byteArrayOf(0x03, 0x02, 0x01, 0x06, 0x05, 0x04),
            output.track.samples.single(),
        )
    }

    @Test
    fun aifcSowtIsIdentityAndFl32Swaps() {
        val sowt = byteArrayOf(0x02, 0x01, 0x04, 0x03)
        val (sowtOut, _) = extractAll(
            aiff(pcm = sowt, compression = "sowt"),
        )
        assertArrayEquals(sowt, sowtOut.track.samples.single())

        // 1.0f big-endian = 3F 80 00 00 -> little-endian 00 00 80 3F
        val fl32 = byteArrayOf(0x3F, 0x80.toByte(), 0x00, 0x00)
        val (flOut, _) = extractAll(
            aiff(
                channels = 1,
                sampleSize = 32,
                pcm = fl32,
                compression = "fl32",
            ),
        )
        assertEquals(C.ENCODING_PCM_FLOAT, flOut.track.format?.pcmEncoding)
        assertArrayEquals(
            byteArrayOf(0x00, 0x00, 0x80.toByte(), 0x3F),
            flOut.track.samples.single(),
        )
    }

    @Test
    fun seekMapAndSeekRestart() {
        val frames = 44100 // one second of stereo 16-bit
        val pcm = ByteArray(frames * 4) { (it % 251).toByte() }
        val bytes = aiff(pcm = pcm)
        val (output, extractor) = extractAll(bytes)
        val seekMap = output.seekMap ?: throw AssertionError("no seek map")
        assertTrue(seekMap.isSeekable)
        assertEquals(1_000_000L, seekMap.durationUs)
        val points = seekMap.getSeekPoints(500_000L)
        assertEquals(500_000L, points.first.timeUs)

        // Seek back to the start re-reads from the header.
        extractor.seek(0, 0)
        val input = FakeInput(bytes)
        val holder = PositionHolder()
        assertEquals(
            Extractor.RESULT_CONTINUE,
            extractor.read(input, holder),
        )
        // Seek into the data: position is the byte offset.
        extractor.seek(points.first.position, points.first.timeUs)
        val input2 = FakeInput(bytes)
        input2.pos = points.first.position.toInt()
        assertEquals(
            Extractor.RESULT_CONTINUE,
            extractor.read(input2, holder),
        )
    }

    @Test
    fun compressedAifcIsRefused() {
        val bytes = aiff(pcm = ByteArray(8), compression = "ima4")
        val extractor = AiffExtractor()
        extractor.init(FakeOutput())
        try {
            extractor.read(FakeInput(bytes), PositionHolder())
            fail("compressed AIFC must be refused")
        } catch (expected: Exception) {
            // ParserException (unsupported feature).
            assertTrue(expected.message?.contains("ima4") == true)
        }
    }

    @Test
    fun factoryPutsAiffFirst() {
        val extractors = NavoraExtractorsFactory.createExtractors()
        assertTrue(extractors.first() is AiffExtractor)
        assertTrue(extractors.size > 1)
    }
}
