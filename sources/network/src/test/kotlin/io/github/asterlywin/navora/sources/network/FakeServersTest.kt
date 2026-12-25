package io.github.asterlywin.navora.sources.network

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * WebDAV and FTP clients against fake local servers on the JVM: real sockets,
 * real protocol bytes, no external network.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FakeServersTest {

    // ---- WebDAV ------------------------------------------------------------

    private fun readHttpRequest(socket: Socket): Pair<String, Map<String, String>> {
        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.ISO_8859_1))
        val first = reader.readLine() ?: ""
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx > 0) headers[line.substring(0, idx).lowercase()] = line.substring(idx + 1).trim()
        }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        if (length > 0) {
            val buf = CharArray(length)
            var read = 0
            while (read < length) {
                val n = reader.read(buf, read, length - read)
                if (n < 0) break
                read += n
            }
        }
        return first to headers
    }

    private fun respond(socket: Socket, status: String, contentType: String, body: ByteArray, extra: String = "") {
        val head = "HTTP/1.1 $status\r\nContent-Type: $contentType\r\n" +
            "Content-Length: ${body.size}\r\n$extra" +
            "Connection: close\r\n\r\n"
        socket.getOutputStream().apply {
            write(head.toByteArray(Charsets.ISO_8859_1))
            write(body)
            flush()
        }
    }

    @Test
    fun `webdav lists and streams with range from a fake server`() = runBlocking {
        val seenAuth = AtomicReference<String?>()
        val seenRange = AtomicReference<String?>()
        val server = ServerSocket(0)
        val port = server.localPort
        val audio = ByteArray(1000) { (it % 251).toByte() }
        val worker = thread(isDaemon = true) {
            repeat(3) {
                server.accept().use { socket ->
                    val (first, headers) = readHttpRequest(socket)
                    if (headers["authorization"] != null) seenAuth.set(headers["authorization"])
                    when {
                        first.startsWith("PROPFIND") && first.contains("/dav") -> {
                            val xml = """<?xml version="1.0" encoding="utf-8"?>
                                <d:multistatus xmlns:d="DAV:">
                                  <d:response><d:href>/dav/</d:href><d:propstat><d:prop>
                                    <d:displayname>dav</d:displayname>
                                    <d:resourcetype><d:collection/></d:resourcetype>
                                  </d:prop></d:propstat></d:response>
                                  <d:response><d:href>/dav/Rock/</d:href><d:propstat><d:prop>
                                    <d:displayname>Rock</d:displayname>
                                    <d:resourcetype><d:collection/></d:resourcetype>
                                  </d:prop></d:propstat></d:response>
                                  <d:response><d:href>/dav/Song%20One.mp3</d:href><d:propstat><d:prop>
                                    <d:displayname>Song One.mp3</d:displayname>
                                    <d:getcontentlength>1000</d:getcontentlength>
                                    <d:resourcetype/>
                                  </d:prop></d:propstat></d:response>
                                </d:multistatus>"""
                            respond(socket, "207 Multi-Status", "application/xml", xml.toByteArray())
                        }
                        first.startsWith("PROPFIND") -> {
                            respond(socket, "401 Unauthorized", "text/plain", ByteArray(0))
                        }
                        first.startsWith("GET") -> {
                            seenRange.set(headers["range"])
                            val from = headers["range"]?.removePrefix("bytes=")
                                ?.substringBefore('-')?.toIntOrNull() ?: 0
                            val slice = audio.copyOfRange(from, audio.size)
                            respond(
                                socket, "206 Partial Content", "audio/mpeg", slice,
                                "Content-Range: bytes $from-${audio.size - 1}/${audio.size}\r\n",
                            )
                        }
                        else -> respond(socket, "404 Not Found", "text/plain", ByteArray(0))
                    }
                }
            }
        }
        try {
            val config = NetworkSourceConfig(
                id = "dav1", name = "DAV", kind = NetworkKind.WEBDAV,
                host = "127.0.0.1", port = port, username = "matin",
                basePath = "dav", useTls = false,
            )
            val client = WebDavClient(config, "s3cret", 5_000)
            val entries = client.list("").getOrThrow()
            assertEquals(listOf("Rock", "Song One.mp3"), entries.map { it.name })
            assertTrue(entries[0].isDirectory)
            assertEquals(1000L, entries[1].sizeBytes)
            assertTrue(seenAuth.get()?.startsWith("Basic ") == true)

            client.openStream("Song One.mp3", 400).use { opened ->
                assertEquals(1000L, opened.length)
                assertTrue(opened.offsetHonoured)
                assertEquals(audio.copyOfRange(400, 1000).toList(), opened.stream.readBytes().toList())
            }
            assertEquals("bytes=400-", seenRange.get())

            // Wrong base path maps to a typed AUTH error, never a crash.
            val bad = WebDavClient(config.copy(basePath = "nope"), "s3cret", 5_000)
            val badResult = bad.list("")
            assertTrue(badResult.isFailure)
            assertEquals(
                NetworkErrorKind.AUTH,
                (badResult.exceptionOrNull() as NetworkException).kind,
            )
        } finally {
            server.close()
            worker.join(2_000)
        }
    }

    @Test
    fun `webdav refuses doctype listings`() = runBlocking {
        val server = ServerSocket(0)
        val port = server.localPort
        val worker = thread(isDaemon = true) {
            server.accept().use { socket ->
                readHttpRequest(socket)
                val xml = """<?xml version="1.0"?>
                    <!DOCTYPE x [<!ENTITY e "boom">]>
                    <d:multistatus xmlns:d="DAV:"></d:multistatus>"""
                respond(socket, "207 Multi-Status", "application/xml", xml.toByteArray())
            }
        }
        try {
            val config = NetworkSourceConfig(
                id = "dav2", name = "DAV", kind = NetworkKind.WEBDAV,
                host = "127.0.0.1", port = port, basePath = "dav",
            )
            val result = WebDavClient(config, null, 5_000).list("")
            assertTrue(result.isFailure)
            assertEquals(
                NetworkErrorKind.PROTOCOL,
                (result.exceptionOrNull() as NetworkException).kind,
            )
        } finally {
            server.close()
            worker.join(2_000)
        }
    }

    // ---- FTP ---------------------------------------------------------------

    @Test
    fun `ftp lists and retrieves with rest from a fake server`() = runBlocking {
        val audio = ByteArray(500) { (it % 253).toByte() }
        val server = ServerSocket(0)
        val port = server.localPort
        val worker = thread(isDaemon = true) {
          repeat(2) {
            server.accept().use { socket ->
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                val writer = socket.getOutputStream()
                fun reply(text: String) {
                    writer.write("$text\r\n".toByteArray(Charsets.UTF_8))
                    writer.flush()
                }
                reply("220 FakeFTP ready")
                var dataServer: ServerSocket? = null
                var restOffset = 0L
                while (true) {
                    val line = reader.readLine() ?: break
                    val command = line.substringBefore(' ').uppercase()
                    when (command) {
                        "USER" -> reply("331 Password required")
                        "PASS" -> reply("230 Logged in")
                        "TYPE" -> reply("200 Type set")
                        "OPTS" -> reply("200 OK")
                        "CWD" -> reply("250 Directory changed")
                        "EPSV" -> reply("502 Not implemented")
                        "PASV" -> {
                            dataServer = ServerSocket(0)
                            val p = dataServer!!.localPort
                            reply("227 Entering Passive Mode (127,0,0,1,${p / 256},${p % 256})")
                        }
                        "MLSD" -> reply("502 Not implemented")
                        "LIST" -> {
                            reply("150 Opening data")
                            dataServer!!.accept().use { data ->
                                data.getOutputStream().write(
                                    (
                                        "drwxr-xr-x 2 u g 4096 Jan  2 2024 Albums\r\n" +
                                            "-rw-r--r-- 1 u g 500 Jan  2 12:30 song.mp3\r\n"
                                        ).toByteArray(Charsets.UTF_8),
                                )
                            }
                            dataServer!!.close()
                            reply("226 Done")
                        }
                        "SIZE" -> reply("213 ${audio.size}")
                        "REST" -> {
                            restOffset = line.substringAfter(' ').trim().toLong()
                            reply("350 Restarting")
                        }
                        "RETR" -> {
                            reply("150 Opening data")
                            dataServer!!.accept().use { data ->
                                data.getOutputStream().write(
                                    audio.copyOfRange(restOffset.toInt(), audio.size),
                                )
                            }
                            dataServer!!.close()
                            reply("226 Done")
                        }
                        "QUIT" -> {
                            reply("221 Bye")
                            break
                        }
                        else -> reply("502 Unknown")
                    }
                }
            }
          }
        }
        try {
            val config = NetworkSourceConfig(
                id = "ftp1", name = "FTP", kind = NetworkKind.FTP,
                host = "127.0.0.1", port = port, username = "matin", basePath = "music",
            )
            val client = FtpClient(config, "s3cret", 5_000)
            val entries = client.list("").getOrThrow()
            assertEquals(listOf("Albums", "song.mp3"), entries.map { it.name })
            assertTrue(entries[0].isDirectory)
            assertEquals(500L, entries[1].sizeBytes)

            client.openStream("song.mp3", 200).use { opened ->
                assertEquals(500L, opened.length)
                assertEquals(audio.copyOfRange(200, 500).toList(), opened.stream.readBytes().toList())
            }
        } finally {
            server.close()
            worker.join(2_000)
        }
    }

    @Test
    fun `ftp auth failure is a typed error`() = runBlocking {
        val server = ServerSocket(0)
        val port = server.localPort
        val worker = thread(isDaemon = true) {
            server.accept().use { socket ->
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                val writer = socket.getOutputStream()
                fun reply(text: String) {
                    writer.write("$text\r\n".toByteArray(Charsets.UTF_8))
                    writer.flush()
                }
                reply("220 FakeFTP ready")
                while (true) {
                    val line = reader.readLine() ?: break
                    when (line.substringBefore(' ').uppercase()) {
                        "USER" -> reply("331 Password required")
                        "PASS" -> reply("530 Login incorrect")
                        "QUIT" -> {
                            reply("221 Bye")
                            break
                        }
                        else -> reply("502 Unknown")
                    }
                }
            }
        }
        try {
            val config = NetworkSourceConfig(
                id = "ftp2", name = "FTP", kind = NetworkKind.FTP,
                host = "127.0.0.1", port = port, username = "matin",
            )
            val result = FtpClient(config, "wrong", 5_000).list("")
            assertTrue(result.isFailure)
            assertEquals(
                NetworkErrorKind.AUTH,
                (result.exceptionOrNull() as NetworkException).kind,
            )
        } finally {
            server.close()
            worker.join(2_000)
        }
    }

    @Test
    fun `smb without share name is invalid before any connection`() = runBlocking {
        val config = NetworkSourceConfig(
            id = "smb1", name = "NAS", kind = NetworkKind.SMB, host = "192.0.2.1", basePath = "",
        )
        val result = SmbNetworkClient(config, null, 1_000).list("")
        assertTrue(result.isFailure)
        assertEquals(
            NetworkErrorKind.INVALID,
            (result.exceptionOrNull() as NetworkException).kind,
        )
    }
}
