package io.github.asterlywin.navora.sources.network

import io.github.asterlywin.navora.core.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkModelsTest {

    @Test
    fun `source codec round trips persian and tabs, hostile lines skipped`() {
        val sources = listOf(
            NetworkSourceConfig(
                id = "a1", name = "سرور خانه\t۱", kind = NetworkKind.SMB,
                host = "192.168.1.10", port = 445, username = "matin",
                basePath = "Music/راک", useTls = false,
            ),
            NetworkSourceConfig(
                id = "b2", name = "DAV", kind = NetworkKind.WEBDAV,
                host = "dav.example.com", port = 443, username = "u@x",
                basePath = "remote.php/dav/files/u", useTls = true,
            ),
        )
        val encoded = NetworkStoreCodec.encodeSources(sources)
        assertEquals(sources, NetworkStoreCodec.decodeSources(encoded))
        // No password field exists to leak.
        assertFalse(encoded.contains("password", ignoreCase = true))

        val hostile = "garbage line\n" + encoded + "\n%zz\tbroken"
        assertEquals(sources, NetworkStoreCodec.decodeSources(hostile))
        assertTrue(NetworkStoreCodec.decodeSources(null).isEmpty())
        assertTrue(NetworkStoreCodec.decodeSources("").isEmpty())
    }

    @Test
    fun `station codec round trips and rejects non-http urls`() {
        val stations = listOf(
            RadioStation("s1", "رادیو جوان", "https://example.com/stream.mp3"),
        )
        assertEquals(
            stations,
            NetworkStoreCodec.decodeStations(NetworkStoreCodec.encodeStations(stations)),
        )
        assertFalse(RadioStation.isStreamUrl("file:///etc/passwd"))
        assertFalse(RadioStation.isStreamUrl("javascript:alert(1)"))
        assertFalse(RadioStation.isStreamUrl("https://exa mple.com/x"))
        assertFalse(RadioStation.isStreamUrl("https:///nohost"))
        assertTrue(RadioStation.isStreamUrl("http://radio.example:8000/live"))
    }

    @Test
    fun `network uri carries no credentials and refuses traversal`() {
        val uri = NetworkUri.build("src-1", "Rock/آهنگ من.mp3")
        assertFalse(uri.contains("password"))
        assertEquals("src-1" to "Rock/آهنگ من.mp3", NetworkUri.parse(uri))
        assertNull(NetworkUri.parse("navora-net://src-1/%2E%2E/secret.mp3"))
        assertNull(NetworkUri.parse("navora-net:///etc/passwd"))
        assertNull(NetworkUri.parse("https://example.com/x.mp3"))
        assertNull(NetworkUri.parse("navora-net://src-1/"))
        assertNull(NetworkUri.parse("navora-net://src-1/a%5Cb.mp3"))
    }

    @Test
    fun `entry to track is stable and network sourced`() {
        val config = NetworkSourceConfig(
            id = "src-1", name = "NAS", kind = NetworkKind.FTP, host = "nas.local",
        )
        val entry = NetworkEntry("Song One.flac", "Albums/Song One.flac", false, 1234L)
        val track = entry.toTrack(config)
        assertEquals(TrackSource.NETWORK, track.source)
        assertEquals("src-1", track.sourceRoot)
        assertEquals("Song One", track.title)
        assertTrue(track.id < 0)
        assertEquals(track.id, entry.toTrack(config).id)
        assertTrue(entry.isAudio)
        assertFalse(NetworkEntry("cover.jpg", "cover.jpg", false).isAudio)
    }

    @Test
    fun `reconnect policy backs off and stops`() {
        assertEquals(1_000L, ReconnectPolicy.delayForAttempt(1, 5))
        assertEquals(2_000L, ReconnectPolicy.delayForAttempt(2, 5))
        assertEquals(16_000L, ReconnectPolicy.delayForAttempt(5, 5))
        assertNull(ReconnectPolicy.delayForAttempt(6, 5))
        assertNull(ReconnectPolicy.delayForAttempt(1, 0))
        assertEquals(30_000L, ReconnectPolicy.delayForAttempt(10, 10))
    }

    @Test
    fun `radio playlist parses m3u and pls, hostile entries dropped`() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1,Radio One
            https://example.com/one.mp3
            #EXTINF:-1,Bad Scheme
            file:///etc/passwd
            http://example.com:8000/two
            not a url
        """.trimIndent()
        assertEquals(
            listOf(
                "Radio One" to "https://example.com/one.mp3",
                "http://example.com:8000/two" to "http://example.com:8000/two",
            ),
            RadioPlaylist.parse(m3u),
        )

        val pls = """
            [playlist]
            NumberOfEntries=2
            File1=https://example.com/a.mp3
            Title1=Station A
            File2=ftp://example.com/b.mp3
            Title2=Nope
        """.trimIndent()
        assertEquals(
            listOf("Station A" to "https://example.com/a.mp3"),
            RadioPlaylist.parse(pls),
        )
        assertTrue(RadioPlaylist.parse("").isEmpty())
        assertTrue(RadioPlaylist.parse("\u0000\u0001garbage").isEmpty())
    }

    @Test
    fun `ftp listing parsers handle mlsd unix and dos`() {
        val mlsd = FtpClient.parseMlsd(
            listOf(
                "type=cdir;modify=20240101000000; .",
                "type=dir;modify=20240102030405; Rock",
                "type=file;size=4567;modify=20240102030405; Song One.mp3",
            ),
            "",
        )
        assertEquals(2, mlsd.size)
        assertTrue(mlsd[0].isDirectory)
        assertEquals("Song One.mp3", mlsd[1].name)
        assertEquals(4567L, mlsd[1].sizeBytes)

        val unix = FtpClient.parseList(
            listOf(
                "drwxr-xr-x 2 user group 4096 Jan  2 2024 Albums",
                "-rw-r--r-- 1 user group 12345 Jan  2 12:30 track one.flac",
                "total 2",
            ),
            "base",
        )
        assertEquals(2, unix.size)
        assertEquals("base/track one.flac", unix[1].path)
        assertEquals(12345L, unix[1].sizeBytes)

        val dos = FtpClient.parseList(
            listOf(
                "01-02-24  03:04PM       <DIR>          Albums",
                "01-02-24  03:04PM              999 song.mp3",
            ),
            "",
        )
        assertEquals(2, dos.size)
        assertTrue(dos[0].isDirectory)
        assertEquals(999L, dos[1].sizeBytes)

        assertEquals("192.168.1.5" to 5000, FtpClient.parsePasv("227 Entering (192,168,1,5,19,136)"))
        assertEquals(5000, FtpClient.parseEpsvPort("229 Entering Extended Passive Mode (|||5000|)"))
        assertNull(FtpClient.parsePasv("227 no numbers"))
    }
}
