package io.github.asterlywin.navora.sources.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** HLS detection for radio/network streams (item 4). */
class HlsStreamTest {

    @Test
    fun `m3u8 path is hls with or without query and fragment`() {
        assertTrue(HlsStream.isHls("https://radio.example/live.m3u8"))
        assertTrue(HlsStream.isHls("https://radio.example/live.M3U8"))
        assertTrue(
            HlsStream.isHls("https://radio.example/live.m3u8?token=abc&x=1"),
        )
        assertTrue(HlsStream.isHls("http://radio.example:8000/a/b.m3u8#frag"))
        assertTrue(HlsStream.isHls("navora-net://src-1/Radio/live.m3u8"))
    }

    @Test
    fun `progressive streams and station playlists are not hls`() {
        assertFalse(HlsStream.isHls("https://radio.example/stream.mp3"))
        assertFalse(HlsStream.isHls("https://radio.example/live"))
        // Plain .m3u is a station playlist, not an HLS stream.
        assertFalse(HlsStream.isHls("https://radio.example/stations.m3u"))
        // The suffix must be in the path, not faked by the query.
        assertFalse(HlsStream.isHls("https://radio.example/play?file=x.m3u8"))
        assertFalse(HlsStream.isHls("https://radio.example/live.m3u8.backup"))
        assertFalse(HlsStream.isHls(null))
        assertFalse(HlsStream.isHls(""))
        assertFalse(HlsStream.isHls("   "))
    }

    @Test
    fun `hls mime types are hls even without the extension`() {
        assertTrue(
            HlsStream.isHls(
                "https://radio.example/live", "application/vnd.apple.mpegurl",
            ),
        )
        assertTrue(
            HlsStream.isHls("https://radio.example/live", "application/x-mpegurl"),
        )
        assertTrue(
            HlsStream.isHls(
                "https://radio.example/live", "audio/mpegurl; charset=utf-8",
            ),
        )
        assertFalse(
            HlsStream.isHls("https://radio.example/live.mp3", "audio/mpeg"),
        )
        assertTrue(HlsStream.isHlsMimeType(" Application/X-MpegURL "))
        assertFalse(HlsStream.isHlsMimeType(null))
    }

    @Test
    fun `radio station track carries the hls mime type only for hls`() {
        val hls = RadioStation("s1", "HLS Radio", "https://r.example/live.m3u8")
        assertEquals(HlsStream.MIME_TYPE, hls.toTrack().mimeType)
        val icy = RadioStation("s2", "ICY Radio", "https://r.example/stream.mp3")
        assertNull(icy.toTrack().mimeType)
    }

    @Test
    fun `network m3u8 entry is audio and carries the hls mime type`() {
        val config = NetworkSourceConfig(
            id = "src-1", name = "NAS", kind = NetworkKind.WEBDAV,
            host = "nas.local",
        )
        val entry = NetworkEntry("live.m3u8", "Radio/live.m3u8", false, 123L)
        assertTrue(entry.isAudio)
        assertEquals(HlsStream.MIME_TYPE, entry.toTrack(config).mimeType)
        assertFalse(NetworkEntry("list.m3u", "list.m3u", false).isAudio)
    }
}
