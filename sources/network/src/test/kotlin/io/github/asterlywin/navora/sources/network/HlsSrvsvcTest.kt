package io.github.asterlywin.navora.sources.network

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * HLS sniffing for extensionless streams and the srvsvc share-list
 * parser (audit 20). The RPC parser is tested with synthetic PDUs;
 * live-server behaviour needs a real NAS.
 */
class HlsSrvsvcTest {

    @Test
    fun `sniff detects hls playlist head`() {
        val head = "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:6\n"
            .toByteArray(Charsets.UTF_8)
        assertTrue(HlsStream.sniffPlaylist(head))
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            head
        assertTrue(HlsStream.sniffPlaylist(bom))
    }

    @Test
    fun `sniff rejects plain m3u and audio heads`() {
        val plain = "#EXTM3U\n#EXTINF:-1,Radio\nhttp://example.com/stream\n"
            .toByteArray(Charsets.UTF_8)
        assertFalse(HlsStream.sniffPlaylist(plain))
        assertFalse(
            HlsStream.sniffPlaylist(
                byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0),
            ),
        )
        assertFalse(HlsStream.sniffPlaylist(ByteArray(0)))
    }

    @Test
    fun `needs sniff only for unknown extensions`() {
        assertTrue(HlsStream.needsSniff("https://example.com/stream"))
        assertTrue(HlsStream.needsSniff("https://example.com/live?token=1"))
        assertFalse(HlsStream.needsSniff("https://example.com/live.m3u8"))
        assertFalse(HlsStream.needsSniff("https://example.com/song.mp3"))
        assertFalse(HlsStream.needsSniff("https://example.com/list.m3u"))
    }

    @Test
    fun `station mime sanitizer and codec roundtrip`() {
        val station = RadioStation(
            "1", "رادیو", "https://example.com/stream",
            "application/vnd.apple.mpegurl",
        ).sanitized()
        assertEquals(HlsStream.MIME_TYPE, station.mimeType)
        assertEquals(HlsStream.MIME_TYPE, station.toTrack().mimeType)
        val hostile = RadioStation(
            "2", "x", "https://example.com/s", "text/html",
        ).sanitized()
        assertNull(hostile.mimeType)

        val encoded = NetworkStoreCodec.encodeStations(listOf(station))
        val decoded = NetworkStoreCodec.decodeStations(encoded)
        assertEquals(1, decoded.size)
        assertEquals(HlsStream.MIME_TYPE, decoded.first().mimeType)
    }

    // ------------------------------------------------------------ srvsvc

    private fun ByteArrayOutputStream.le16(value: Int) {
        write(value and 0xFF)
        write((value ushr 8) and 0xFF)
    }

    private fun ByteArrayOutputStream.le32(value: Long) {
        for (i in 0 until 4) write(((value ushr (8 * i)) and 0xFF).toInt())
    }

    private fun ByteArrayOutputStream.ndrString(value: String) {
        val chars = value.length + 1
        le32(chars.toLong())
        le32(0)
        le32(chars.toLong())
        for (ch in value) le16(ch.code)
        le16(0)
        repeat((4 - chars * 2 % 4) % 4) { write(0) }
    }

    private fun enumResponse(
        shares: List<Pair<String, Long>>,
        status: Long = 0,
    ): ByteArray {
        val stub = ByteArrayOutputStream()
        stub.le32(1) // level
        stub.le32(0x0002_0000) // union referent
        stub.le32(shares.size.toLong()) // entries read
        stub.le32(if (shares.isEmpty()) 0 else 0x0002_0004) // buffer
        shares.forEachIndexed { index, (_, type) ->
            stub.le32(0x0003_0000L + index * 2) // netname referent
            stub.le32(type)
            stub.le32(0x0003_0001L + index * 2) // remark referent
        }
        shares.forEach { (name, _) ->
            stub.ndrString(name)
            stub.ndrString("")
        }
        stub.le32(shares.size.toLong()) // total entries
        stub.le32(0x0002_0008) // resume referent
        stub.le32(0)
        stub.le32(status)
        val body = ByteArrayOutputStream()
        body.le32(stub.size().toLong()) // allocation hint
        body.le16(0) // context
        body.le16(0) // cancel count + reserved
        body.write(stub.toByteArray())
        val out = ByteArrayOutputStream()
        out.write(5); out.write(0); out.write(2); out.write(0x03)
        out.write(byteArrayOf(0x10, 0, 0, 0))
        out.le16(16 + body.size())
        out.le16(0)
        out.le32(2)
        out.write(body.toByteArray())
        return out.toByteArray()
    }

    @Test
    fun `srvsvc parser reads disk and special shares`() {
        val parsed = SrvsvcShares.parseEnumResponse(
            enumResponse(
                listOf(
                    "Music" to 0L,
                    "IPC$" to 3L,
                    "ADMIN$" to 0x8000_0000L,
                    "Hidden$" to 0L,
                ),
            ),
        )!!
        assertEquals(
            listOf("Music", "IPC$", "ADMIN$", "Hidden$"),
            parsed.map { it.name },
        )
        assertEquals(
            listOf("Music", "Hidden$"),
            parsed.filter { it.isDisk }.map { it.name },
        )
    }

    @Test
    fun `srvsvc parser rejects errors and truncation`() {
        assertNull(
            SrvsvcShares.parseEnumResponse(
                enumResponse(listOf("Music" to 0L), status = 5),
            ),
        )
        val good = enumResponse(listOf("Music" to 0L))
        assertNull(
            SrvsvcShares.parseEnumResponse(good.copyOf(good.size - 6)),
        )
        assertNull(SrvsvcShares.parseEnumResponse(ByteArray(10)))
        assertEquals(
            emptyList<SrvsvcShares.Share>(),
            SrvsvcShares.parseEnumResponse(enumResponse(emptyList())),
        )
    }

    @Test
    fun `srvsvc pdus are well formed`() {
        val bind = SrvsvcShares.bindPdu()
        assertEquals(11, bind[2].toInt() and 0xFF)
        val request = SrvsvcShares.enumRequestPdu("nas.local")
        assertEquals(0, request[2].toInt() and 0xFF)
        // opnum 15 at body offset 16+6
        assertEquals(15, request[22].toInt() and 0xFF)
        assertTrue(SrvsvcShares.isBindAck(byteArrayOf(5, 0, 12) + ByteArray(20)))
        assertFalse(SrvsvcShares.isBindAck(request))
    }
}
