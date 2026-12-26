@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.core.media

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.ParserException
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * AIFF/AIFC extractor: Media3 ships none, so AIFF files the library scans
 * used to fail at playback. Parses FORM/AIFF|AIFC, the COMM chunk
 * (channels, frames, sample size, 80-bit extended sample rate, AIFC
 * compression type) and streams the SSND chunk as raw PCM.
 *
 * Supported sample formats, all converted to the little-endian PCM the
 * audio sink expects: 8-bit signed, 16/24/32-bit big-endian integer
 * (NONE/twos/in24/in32), 16-bit little-endian (sowt), 32-bit float and
 * 64-bit double (fl32/fl64, double narrowed to float). Compressed AIFC
 * (ima4, ulaw, …) is refused with a clear parser error instead of noise.
 *
 * Seeking is exact: PCM frames are fixed-size, so the seek map is plain
 * arithmetic on the SSND data start.
 */
class AiffExtractor : Extractor {

    private var output: ExtractorOutput? = null
    private var trackOutput: TrackOutput? = null

    // Header state; headerParsed false until COMM+SSND are located.
    private var headerParsed = false
    private var channels = 0
    private var sampleRate = 0
    private var bytesPerSample = 0
    private var frameSize = 0
    private var pcmEncoding = C.ENCODING_PCM_16BIT
    private var transform = Transform.BIG_ENDIAN
    private var totalFrames = 0L
    private var dataStart = 0L
    /** SSND audio bytes left to stream; -1 = until end of input. */
    private var dataRemaining = -1L
    private var framesRead = 0L

    private val buffer = ByteArray(BUFFER_BYTES)
    private val parsable = ParsableByteArray(buffer)

    override fun sniff(input: ExtractorInput): Boolean {
        val header = ByteArray(12)
        val ok = input.peekFully(header, 0, header.size, true) &&
            header.ascii(0, 4) == "FORM" &&
            (header.ascii(8, 4) == "AIFF" || header.ascii(8, 4) == "AIFC")
        input.resetPeekPosition()
        return ok
    }

    override fun init(output: ExtractorOutput) {
        this.output = output
        trackOutput = output.track(0, C.TRACK_TYPE_AUDIO)
        output.endTracks()
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (!headerParsed) {
            if (!parseHeader(input)) return Extractor.RESULT_END_OF_INPUT
        }
        return readSample(input)
    }

    override fun seek(position: Long, timeUs: Long) {
        if (position == 0L || !headerParsed) {
            // Restart: the next read re-parses FORM/COMM/SSND from the top.
            headerParsed = false
            framesRead = 0L
            dataRemaining = -1L
            return
        }
        val byteOffset = (position - dataStart).coerceAtLeast(0L)
        framesRead = if (frameSize > 0) byteOffset / frameSize else 0L
        val totalBytes = totalFrames * frameSize
        dataRemaining = if (totalBytes > 0) {
            (totalBytes - framesRead * frameSize).coerceAtLeast(0L)
        } else {
            -1L
        }
    }

    override fun release() = Unit

    // ---------------------------------------------------------------- header

    /** False on a truncated file with no SSND; throws on malformed/unsupported. */
    private fun parseHeader(input: ExtractorInput): Boolean {
        val form = ByteArray(12)
        if (!input.readFully(form, 0, form.size, true)) return false
        if (form.ascii(0, 4) != "FORM" ||
            (form.ascii(8, 4) != "AIFF" && form.ascii(8, 4) != "AIFC")
        ) {
            throw ParserException.createForMalformedContainer(
                "Not an AIFF/AIFC file", null,
            )
        }
        val isAifc = form.ascii(8, 4) == "AIFC"
        var comm: Comm? = null
        val chunkHeader = ByteArray(8)
        var chunks = 0
        while (chunks++ < MAX_CHUNKS) {
            if (!input.readFully(chunkHeader, 0, 8, true)) return false
            val id = chunkHeader.ascii(0, 4)
            val size = chunkHeader.be32(4) // unsigned chunk size
            val paddedSize = size + (size and 1L)
            when (id) {
                "COMM" -> {
                    if (size < COMM_MIN_BYTES || size > MAX_COMM_BYTES) {
                        throw ParserException.createForMalformedContainer(
                            "Bad AIFF COMM chunk size $size", null,
                        )
                    }
                    val data = ByteArray(size.toInt())
                    if (!input.readFully(data, 0, data.size, true)) return false
                    if (paddedSize > size && !input.skipFully(1, true)) return false
                    comm = parseComm(data, isAifc)
                }
                "SSND" -> {
                    val format = comm ?: throw ParserException
                        .createForMalformedContainer(
                            "AIFF SSND before COMM", null,
                        )
                    if (size < 8) {
                        throw ParserException.createForMalformedContainer(
                            "Bad AIFF SSND chunk size $size", null,
                        )
                    }
                    val ssndHead = ByteArray(8)
                    if (!input.readFully(ssndHead, 0, 8, true)) return false
                    val offset = ssndHead.be32(0)
                    if (offset > size - 8) {
                        throw ParserException.createForMalformedContainer(
                            "AIFF SSND offset past chunk", null,
                        )
                    }
                    if (offset > 0 && !skipFully(input, offset)) return false
                    applyComm(format)
                    dataStart = input.position
                    val declared = size - 8 - offset
                    val inputLength = input.length
                    dataRemaining = when {
                        // Some writers declare 0/max; trust the input then.
                        declared <= 0L -> -1L
                        inputLength != C.LENGTH_UNSET.toLong() &&
                            declared > inputLength - dataStart ->
                            (inputLength - dataStart).coerceAtLeast(0L)
                        else -> declared
                    }
                    if (totalFrames <= 0L && dataRemaining > 0 && frameSize > 0) {
                        totalFrames = dataRemaining / frameSize
                    }
                    framesRead = 0L
                    headerParsed = true
                    publishFormat()
                    return true
                }
                else -> {
                    // ID3 / NAME / MARK / …: tags are read elsewhere; the
                    // extractor only needs COMM + SSND.
                    if (!skipFully(input, paddedSize)) return false
                }
            }
        }
        throw ParserException.createForMalformedContainer(
            "AIFF SSND chunk not found", null,
        )
    }

    private data class Comm(
        val channels: Int,
        val frames: Long,
        val sampleSizeBits: Int,
        val sampleRate: Int,
        val compression: String,
    )

    private fun parseComm(data: ByteArray, isAifc: Boolean): Comm {
        val channels = data.be16(0)
        val frames = data.be32(2)
        val sampleSize = data.be16(6)
        val rate = aiffExtended80(data, 8)
        val compression = if (isAifc && data.size >= 22) {
            data.ascii(18, 4)
        } else {
            "NONE"
        }
        if (channels !in 1..MAX_CHANNELS) {
            throw ParserException.createForUnsupportedContainerFeature(
                "AIFF channel count $channels",
            )
        }
        if (rate.isNaN() || rate < 1.0 || rate > MAX_SAMPLE_RATE) {
            throw ParserException.createForMalformedContainer(
                "Bad AIFF sample rate $rate", null,
            )
        }
        return Comm(
            channels = channels,
            frames = frames,
            sampleSizeBits = sampleSize,
            sampleRate = rate.roundToLong().toInt().coerceAtLeast(1),
            compression = compression,
        )
    }

    private fun applyComm(comm: Comm) {
        channels = comm.channels
        sampleRate = comm.sampleRate
        totalFrames = comm.frames
        when (comm.compression) {
            "NONE", "twos" -> when (comm.sampleSizeBits) {
                8 -> {
                    bytesPerSample = 1
                    pcmEncoding = C.ENCODING_PCM_8BIT
                    transform = Transform.SIGNED_8BIT
                }
                16 -> {
                    bytesPerSample = 2
                    pcmEncoding = C.ENCODING_PCM_16BIT
                    transform = Transform.BIG_ENDIAN
                }
                24 -> {
                    bytesPerSample = 3
                    pcmEncoding = C.ENCODING_PCM_24BIT
                    transform = Transform.BIG_ENDIAN
                }
                32 -> {
                    bytesPerSample = 4
                    pcmEncoding = C.ENCODING_PCM_32BIT
                    transform = Transform.BIG_ENDIAN
                }
                else -> throw unsupported(comm)
            }
            "sowt" -> {
                if (comm.sampleSizeBits != 16) throw unsupported(comm)
                bytesPerSample = 2
                pcmEncoding = C.ENCODING_PCM_16BIT
                transform = Transform.NONE
            }
            "in24" -> {
                bytesPerSample = 3
                pcmEncoding = C.ENCODING_PCM_24BIT
                transform = Transform.BIG_ENDIAN
            }
            "in32" -> {
                bytesPerSample = 4
                pcmEncoding = C.ENCODING_PCM_32BIT
                transform = Transform.BIG_ENDIAN
            }
            "fl32" -> {
                bytesPerSample = 4
                pcmEncoding = C.ENCODING_PCM_FLOAT
                transform = Transform.BIG_ENDIAN
            }
            "fl64" -> {
                bytesPerSample = 8
                pcmEncoding = C.ENCODING_PCM_FLOAT
                transform = Transform.DOUBLE_TO_FLOAT
            }
            else -> throw unsupported(comm)
        }
        frameSize = channels * bytesPerSample
    }

    private fun unsupported(comm: Comm): ParserException =
        ParserException.createForUnsupportedContainerFeature(
            "AIFF compression ${comm.compression} / ${comm.sampleSizeBits}-bit",
        )

    private fun publishFormat() {
        val durationUs = durationUs()
        output?.seekMap(AiffSeekMap(durationUs, dataStart, frameSize, sampleRate, totalFrames))
        trackOutput?.format(
            Format.Builder()
                .setId(0)
                .setContainerMimeType("audio/aiff")
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setChannelCount(channels)
                .setSampleRate(sampleRate)
                .setPcmEncoding(pcmEncoding)
                .setAverageBitrate(sampleRate * frameSize * 8)
                .build(),
        )
    }

    private fun durationUs(): Long =
        if (totalFrames > 0 && sampleRate > 0) {
            totalFrames * 1_000_000L / sampleRate
        } else {
            C.TIME_UNSET
        }

    // ---------------------------------------------------------------- samples

    private fun readSample(input: ExtractorInput): Int {
        if (frameSize <= 0) return Extractor.RESULT_END_OF_INPUT
        if (dataRemaining == 0L) return Extractor.RESULT_END_OF_INPUT
        var want = BUFFER_BYTES - (BUFFER_BYTES % frameSize)
        if (dataRemaining > 0) {
            want = minOf(want.toLong(), dataRemaining).toInt()
            want -= want % frameSize
            if (want <= 0) return Extractor.RESULT_END_OF_INPUT
        }
        var read = 0
        while (read < want) {
            val n = input.read(buffer, read, want - read)
            if (n == C.RESULT_END_OF_INPUT) break
            if (n == 0) break // defensive: a 0-read must not spin
            read += n
        }
        // Drop a trailing partial frame (truncated file).
        val usable = read - (read % frameSize)
        if (usable <= 0) return Extractor.RESULT_END_OF_INPUT
        val outBytes = transformInPlace(usable)
        parsable.reset(buffer, outBytes)
        trackOutput?.sampleData(parsable, outBytes)
        val timeUs = if (sampleRate > 0) {
            framesRead * 1_000_000L / sampleRate
        } else {
            0L
        }
        trackOutput?.sampleMetadata(
            timeUs,
            C.BUFFER_FLAG_KEY_FRAME,
            outBytes,
            0,
            null,
        )
        framesRead += usable / frameSize
        if (dataRemaining > 0) dataRemaining -= usable
        return Extractor.RESULT_CONTINUE
    }

    private enum class Transform { NONE, BIG_ENDIAN, SIGNED_8BIT, DOUBLE_TO_FLOAT }

    /** Converts [length] bytes in [buffer] to sink PCM; returns output length. */
    private fun transformInPlace(length: Int): Int = when (transform) {
        Transform.NONE -> length
        Transform.SIGNED_8BIT -> {
            for (i in 0 until length) {
                buffer[i] = (buffer[i].toInt() xor 0x80).toByte()
            }
            length
        }
        Transform.BIG_ENDIAN -> {
            val step = bytesPerSample
            var i = 0
            while (i + step <= length) {
                var lo = i
                var hi = i + step - 1
                while (lo < hi) {
                    val tmp = buffer[lo]
                    buffer[lo] = buffer[hi]
                    buffer[hi] = tmp
                    lo++
                    hi--
                }
                i += step
            }
            length
        }
        Transform.DOUBLE_TO_FLOAT -> {
            var read = 0
            var write = 0
            while (read + 8 <= length) {
                var bits = 0L
                for (k in 0 until 8) {
                    bits = (bits shl 8) or (buffer[read + k].toLong() and 0xFF)
                }
                val value = java.lang.Double.longBitsToDouble(bits)
                    .takeIf { it.isFinite() } ?: 0.0
                val floatBits = java.lang.Float.floatToRawIntBits(value.toFloat())
                buffer[write] = (floatBits and 0xFF).toByte()
                buffer[write + 1] = ((floatBits ushr 8) and 0xFF).toByte()
                buffer[write + 2] = ((floatBits ushr 16) and 0xFF).toByte()
                buffer[write + 3] = ((floatBits ushr 24) and 0xFF).toByte()
                read += 8
                write += 4
            }
            write
        }
    }

    private fun skipFully(input: ExtractorInput, bytes: Long): Boolean {
        var remaining = bytes
        while (remaining > 0) {
            val step = minOf(remaining, Int.MAX_VALUE.toLong()).toInt()
            if (!input.skipFully(step, true)) return false
            remaining -= step
        }
        return true
    }

    private class AiffSeekMap(
        private val durationUs: Long,
        private val dataStart: Long,
        private val frameSize: Int,
        private val sampleRate: Int,
        private val totalFrames: Long,
    ) : SeekMap {
        override fun isSeekable(): Boolean = frameSize > 0 && sampleRate > 0

        override fun getDurationUs(): Long = durationUs

        override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
            if (!isSeekable()) return SeekMap.SeekPoints(SeekPoint.START)
            var frame = timeUs.coerceAtLeast(0L) * sampleRate / 1_000_000L
            if (totalFrames > 0) frame = frame.coerceAtMost(totalFrames)
            val pointTimeUs = frame * 1_000_000L / sampleRate
            return SeekMap.SeekPoints(
                SeekPoint(pointTimeUs, dataStart + frame * frameSize),
            )
        }
    }

    private companion object {
        const val BUFFER_BYTES = 64 * 1024
        const val MAX_CHUNKS = 10_000
        const val MAX_CHANNELS = 8
        const val MAX_SAMPLE_RATE = 768_000.0
        const val COMM_MIN_BYTES = 18
        const val MAX_COMM_BYTES = 4_096L
    }
}

/**
 * Extractors for the player: AIFF first (its FORM sniff is unambiguous),
 * then every Media3 default. Registered in NavoraMediaSourceFactory.
 */
object NavoraExtractorsFactory : ExtractorsFactory {

    override fun createExtractors(): Array<Extractor> =
        // Media3 1.11.1's no-arg DefaultExtractorsFactory.createExtractors()
        // NPEs in inferFileTypeFromUri(null); Uri.EMPTY is the safe route.
        createExtractors(Uri.EMPTY, emptyMap())

    override fun createExtractors(
        uri: Uri,
        responseHeaders: Map<String, List<String>>,
    ): Array<Extractor> = arrayOf(
        AiffExtractor(),
        *DefaultExtractorsFactory().createExtractors(uri, responseHeaders),
    )
}

// ------------------------------------------------------------ byte helpers

internal fun ByteArray.ascii(offset: Int, length: Int): String {
    if (offset < 0 || offset + length > size) return ""
    return String(this, offset, length, Charsets.ISO_8859_1)
}

internal fun ByteArray.be16(offset: Int): Int =
    ((this[offset].toInt() and 0xFF) shl 8) or (this[offset + 1].toInt() and 0xFF)

internal fun ByteArray.be32(offset: Int): Long =
    ((this[offset].toLong() and 0xFF) shl 24) or
        ((this[offset + 1].toLong() and 0xFF) shl 16) or
        ((this[offset + 2].toLong() and 0xFF) shl 8) or
        (this[offset + 3].toLong() and 0xFF)

/**
 * AIFF 80-bit IEEE extended float (sample rate): 1 sign bit, 15 exponent
 * bits (bias 16383), 64 mantissa bits with an explicit integer bit.
 * Returns NaN for out-of-range encodings instead of a bogus rate.
 */
internal fun aiffExtended80(bytes: ByteArray, offset: Int): Double {
    if (offset < 0 || offset + 10 > bytes.size) return Double.NaN
    val sign = if (bytes[offset].toInt() and 0x80 != 0) -1.0 else 1.0
    val exponent = ((bytes[offset].toInt() and 0x7F) shl 8) or
        (bytes[offset + 1].toInt() and 0xFF)
    var mantissa = 0L
    for (i in 0 until 8) {
        mantissa = (mantissa shl 8) or (bytes[offset + 2 + i].toLong() and 0xFF)
    }
    if (exponent == 0 && mantissa == 0L) return 0.0
    if (exponent == 0x7FFF) return Double.NaN // inf/NaN encoding
    // mantissa is unsigned 64-bit; convert via the top bit split.
    val mantissaDouble = if (mantissa >= 0) {
        mantissa.toDouble()
    } else {
        (mantissa ushr 1).toDouble() * 2.0 + (mantissa and 1L).toDouble()
    }
    return sign * mantissaDouble * 2.0.pow(exponent - 16383 - 63)
}
