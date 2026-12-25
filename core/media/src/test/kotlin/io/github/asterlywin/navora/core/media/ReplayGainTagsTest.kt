package io.github.asterlywin.navora.core.media

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReplayGainTagsTest {

    /** Builds a minimal ID3v2.3 tag with TXXX ReplayGain frames (UTF-8 encoding). */
    private fun id3WithReplayGain(): ByteArray {
        fun txxx(description: String, value: String): ByteArray {
            val payload = byteArrayOf(3) +
                description.toByteArray(Charsets.UTF_8) + byteArrayOf(0) +
                value.toByteArray(Charsets.UTF_8)
            val header = "TXXX".toByteArray(Charsets.US_ASCII) +
                byteArrayOf(
                    (payload.size ushr 24).toByte(),
                    (payload.size ushr 16).toByte(),
                    (payload.size ushr 8).toByte(),
                    payload.size.toByte(),
                    0, 0,
                )
            return header + payload
        }
        val frames = txxx("replaygain_track_gain", "-6.54 dB") +
            txxx("replaygain_album_gain", "-4.20 dB") +
            txxx("replaygain_track_peak", "0.987654")
        val size = frames.size
        val header = "ID3".toByteArray(Charsets.US_ASCII) + byteArrayOf(
            3, 0, 0,
            ((size ushr 21) and 0x7F).toByte(),
            ((size ushr 14) and 0x7F).toByte(),
            ((size ushr 7) and 0x7F).toByte(),
            (size and 0x7F).toByte(),
        )
        return header + frames + ByteArray(64)
    }

    @Test
    fun `reads replaygain from id3 txxx`() {
        val tags = ReplayGainTagsReader.read(ByteArrayInputStream(id3WithReplayGain()))
        assertEquals(-6.54f, tags.trackGainDb!!, 0.001f)
        assertEquals(-4.20f, tags.albumGainDb!!, 0.001f)
        assertEquals(0.987654f, tags.trackPeak!!, 0.000001f)
    }

    @Test
    fun `reads replaygain from flac vorbis comment block after picture block`() {
        fun block(type: Int, payload: ByteArray, last: Boolean = false): ByteArray =
            byteArrayOf(
                (type or if (last) 0x80 else 0).toByte(),
                (payload.size ushr 16).toByte(),
                (payload.size ushr 8).toByte(),
                payload.size.toByte(),
            ) + payload
        val comment = "REPLAYGAIN_TRACK_GAIN=-3.25 dB".toByteArray(Charsets.UTF_8)
        val bytes = "fLaC".toByteArray(Charsets.US_ASCII) +
            block(0, ByteArray(34)) + // STREAMINFO
            block(6, ByteArray(100_000)) + // PICTURE: skipped, not loaded
            block(4, comment, last = true)
        val tags = ReplayGainTagsReader.read(ByteArrayInputStream(bytes))
        assertEquals(-3.25f, tags.trackGainDb!!, 0.001f)
    }

    @Test
    fun `hostile input returns empty instead of crashing`() {
        assertTrue(ReplayGainTagsReader.read(ByteArrayInputStream(ByteArray(0))).isEmpty)
        assertTrue(
            ReplayGainTagsReader.read(
                ByteArrayInputStream("ID3".toByteArray() + ByteArray(7) { 0x7F }),
            ).isEmpty,
        )
        assertTrue(
            ReplayGainTagsReader.read(ByteArrayInputStream(ByteArray(4096) { 0x55 })).isEmpty,
        )
    }
}
