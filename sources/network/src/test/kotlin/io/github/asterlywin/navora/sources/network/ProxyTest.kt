package io.github.asterlywin.navora.sources.network

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.model.ProxyType
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Proxy config parsing, bypass rules, and real wiring: OkHttp through a
 * fake HTTP proxy, raw CONNECT/SOCKS5 tunnels to a fake origin, stream
 * User-Agent propagation, and Keystore-backed password storage.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ProxyTest {

    // ---- Config parsing / bypass rules -----------------------------------

    @Test
    fun `proxy config codec round trips and hostile input is no proxy`() {
        val config = ProxyConfig(
            type = ProxyType.SOCKS5,
            host = "proxy.example.com",
            port = 1080,
            username = "user name",
            bypassLocal = false,
        )
        assertEquals(config, decodeProxyConfig(encodeProxyConfig(config)))
        assertEquals(ProxyConfig(), decodeProxyConfig(null))
        assertEquals(ProxyConfig(), decodeProxyConfig(""))
        assertEquals(ProxyConfig(), decodeProxyConfig("garbage"))
        assertEquals(ProxyConfig(), decodeProxyConfig("HTTP\thost\tnotanint\tu\ttrue"))
        assertEquals(
            ProxyConfig(),
            decodeProxyConfig("BOGUS\thost\t8080\tu\ttrue"),
        )
        // Scheme/path/control junk is stripped, never stored raw.
        val messy = ProxyConfig(
            type = ProxyType.HTTP,
            host = "http://proxy.example.com/",
            port = 70000,
            username = "a\r\nb",
        ).sanitized()
        assertEquals("proxy.example.com", messy.host)
        assertEquals(65535, messy.port)
        assertEquals("ab", messy.username)
        assertFalse(ProxyConfig(type = ProxyType.HTTP, host = "", port = 8080).isEnabled)
        assertFalse(ProxyConfig(type = ProxyType.HTTP, host = "h", port = 0).isEnabled)
        assertFalse(ProxyConfig().isEnabled)
    }

    @Test
    fun `bypass local covers lan literals and names only`() {
        val local = listOf(
            "localhost", "nas.local", "router", "127.0.0.1", "10.0.0.5",
            "172.16.1.2", "172.31.255.1", "192.168.1.10", "169.254.1.1",
            "100.100.1.1", "::1", "fe80::1", "fd00::2", "[::1]",
        )
        val remote = listOf(
            "radio.example.com", "lrclib.net", "8.8.8.8", "172.32.0.1",
            "192.169.1.1", "100.128.0.1", "example.local.com",
        )
        local.forEach { assertTrue(it, ProxyConfig.isLocalHost(it)) }
        remote.forEach { assertFalse(it, ProxyConfig.isLocalHost(it)) }

        val proxy = ProxyConfig(ProxyType.HTTP, "proxy.example.com", 8080)
        assertTrue(proxy.shouldProxy("radio.example.com"))
        assertFalse(proxy.shouldProxy("192.168.1.10"))
        assertTrue(proxy.copy(bypassLocal = false).shouldProxy("192.168.1.10"))
        assertFalse(ProxyConfig().shouldProxy("radio.example.com"))
    }

    @Test
    fun `java proxy selection keeps no-proxy behaviour unchanged`() {
        assertNull(ProxyConfig().javaProxyFor("radio.example.com", null))
        val proxy = ProxyConfig(ProxyType.SOCKS5, "proxy.example.com", 1080)
        assertEquals(Proxy.NO_PROXY, proxy.javaProxyFor("192.168.1.5", null))
        val selected = proxy.javaProxyFor("radio.example.com", null)
        assertEquals(Proxy.Type.SOCKS, selected?.type())
    }

    // ---- Fake servers -----------------------------------------------------

    private fun readHttpHead(socket: Socket): Pair<String, Map<String, String>> {
        val reader = BufferedReader(
            InputStreamReader(socket.getInputStream(), Charsets.ISO_8859_1),
        )
        val first = reader.readLine() ?: ""
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx > 0) {
                headers[line.substring(0, idx).lowercase()] =
                    line.substring(idx + 1).trim()
            }
        }
        return first to headers
    }

    private fun writeHttp(socket: Socket, status: String, body: String, extra: String = "") {
        val bytes = body.encodeToByteArray()
        val head = "HTTP/1.1 $status\r\nContent-Length: ${bytes.size}\r\n" +
            "Content-Type: text/plain\r\n$extra" + "Connection: close\r\n\r\n"
        socket.getOutputStream().apply {
            write(head.toByteArray(Charsets.ISO_8859_1))
            write(bytes)
            flush()
        }
    }

    @Test
    fun `okhttp goes through http proxy with auth after 407`() {
        val seenFirstLines = mutableListOf<String>()
        val seenAuth = AtomicReference<String?>()
        val server = ServerSocket(0)
        val worker = thread(isDaemon = true) {
            repeat(2) {
                server.accept().use { socket ->
                    val (first, headers) = readHttpHead(socket)
                    synchronized(seenFirstLines) { seenFirstLines += first }
                    val auth = headers["proxy-authorization"]
                    if (auth == null) {
                        writeHttp(
                            socket, "407 Proxy Authentication Required", "",
                            "Proxy-Authenticate: Basic realm=\"proxy\"\r\n",
                        )
                    } else {
                        seenAuth.set(auth)
                        writeHttp(socket, "200 OK", "via-proxy")
                    }
                }
            }
        }
        val config = ProxyConfig(
            ProxyType.HTTP, "127.0.0.1", server.localPort, username = "u",
        )
        val client = OkHttpClient.Builder().applyProxy(config, "secret").build()
        val body = client.newCall(
            Request.Builder().url("http://radio.example.com/stream").build(),
        ).execute().use { it.body?.string() }
        worker.join(5_000)
        server.close()
        assertEquals("via-proxy", body)
        // Absolute-URI form proves the request really went to the proxy.
        assertTrue(seenFirstLines.all { it.contains("http://radio.example.com/stream") })
        assertEquals(
            okhttp3.Credentials.basic("u", "secret"),
            seenAuth.get(),
        )
    }

    @Test
    fun `okhttp bypasses proxy for local hosts`() {
        val origin = ServerSocket(0)
        val worker = thread(isDaemon = true) {
            origin.accept().use { socket ->
                readHttpHead(socket)
                writeHttp(socket, "200 OK", "direct")
            }
        }
        // Port 1 proxy would refuse instantly if it were used.
        val config = ProxyConfig(ProxyType.HTTP, "127.0.0.1", 1)
        val client = OkHttpClient.Builder().applyProxy(config, null).build()
        val body = client.newCall(
            Request.Builder().url("http://127.0.0.1:${origin.localPort}/x").build(),
        ).execute().use { it.body?.string() }
        worker.join(5_000)
        origin.close()
        assertEquals("direct", body)
    }

    private fun readFully(input: java.io.InputStream, buffer: ByteArray) {
        var got = 0
        while (got < buffer.size) {
            val read = input.read(buffer, got, buffer.size - got)
            check(read > 0) { "eof" }
            got += read
        }
    }

    /** One-shot echo origin; returns its port. */
    private fun echoOrigin(): ServerSocket {
        val origin = ServerSocket(0)
        thread(isDaemon = true) {
            origin.accept().use { socket ->
                val input = socket.getInputStream()
                val output = socket.getOutputStream()
                val buffer = ByteArray(64)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    output.flush()
                }
            }
        }
        return origin
    }

    @Test
    fun `http connect tunnel carries raw bytes with proxy auth`() {
        val origin = echoOrigin()
        val seenConnect = AtomicReference<String?>()
        val seenAuth = AtomicReference<String?>()
        val proxyServer = ServerSocket(0)
        val worker = thread(isDaemon = true) {
            proxyServer.accept().use { client ->
                val (first, headers) = readHttpHead(client)
                seenConnect.set(first)
                seenAuth.set(headers["proxy-authorization"])
                Socket("127.0.0.1", origin.localPort).use { upstream ->
                    client.getOutputStream().apply {
                        write(
                            "HTTP/1.1 200 Connection established\r\n\r\n"
                                .toByteArray(Charsets.ISO_8859_1),
                        )
                        flush()
                    }
                    val pump = thread(isDaemon = true) {
                        runCatching {
                            upstream.getInputStream().copyTo(client.getOutputStream())
                        }
                    }
                    runCatching {
                        client.getInputStream().copyTo(upstream.getOutputStream())
                    }
                    pump.join(2_000)
                }
            }
        }
        val config = ProxyConfig(
            ProxyType.HTTP, "127.0.0.1", proxyServer.localPort, username = "u",
        )
        // bypassLocal off: the origin is 127.0.0.1 but must still tunnel.
        connectViaProxy(
            config.copy(bypassLocal = false), "secret",
            "127.0.0.1", origin.localPort, 5_000,
        ).use { socket ->
            socket.soTimeout = 5_000
            socket.getOutputStream().apply { write("ping".encodeToByteArray()); flush() }
            val reply = ByteArray(4)
            var got = 0
            while (got < 4) {
                val read = socket.getInputStream().read(reply, got, 4 - got)
                assertTrue(read > 0)
                got += read
            }
            assertEquals("ping", reply.decodeToString())
        }
        worker.join(5_000)
        proxyServer.close()
        origin.close()
        assertEquals(
            "CONNECT 127.0.0.1:${origin.localPort} HTTP/1.1",
            seenConnect.get(),
        )
        assertEquals(okhttp3.Credentials.basic("u", "secret"), seenAuth.get())
    }

    @Test
    fun `socks5 tunnel authenticates and carries raw bytes`() {
        val origin = echoOrigin()
        val seenUser = AtomicReference<String?>()
        val seenTarget = AtomicReference<String?>()
        val proxyServer = ServerSocket(0)
        val worker = thread(isDaemon = true) {
            proxyServer.accept().use { client ->
                val input = client.getInputStream()
                val output = client.getOutputStream()
                // Greeting: VER, NMETHODS, METHODS...
                val ver = input.read()
                val methods = input.read()
                repeat(methods) { input.read() }
                assertEquals(5, ver)
                output.write(byteArrayOf(5, 2)) // username/password
                output.flush()
                // Auth: VER, ULEN, USER, PLEN, PASS
                input.read()
                val userLen = input.read()
                val user = ByteArray(userLen).also { readFully(input, it) }
                val passLen = input.read()
                val pass = ByteArray(passLen).also { readFully(input, it) }
                seenUser.set(user.decodeToString() + ":" + pass.decodeToString())
                output.write(byteArrayOf(1, 0))
                output.flush()
                // Request: VER CMD RSV ATYP ...
                input.read(); input.read(); input.read()
                val atyp = input.read()
                val host = when (atyp) {
                    1 -> ByteArray(4).also { readFully(input, it) }
                        .joinToString(".") { (it.toInt() and 0xFF).toString() }
                    3 -> {
                        val len = input.read()
                        ByteArray(len).also { readFully(input, it) }.decodeToString()
                    }
                    else -> "?"
                }
                val port = (input.read() shl 8) or input.read()
                seenTarget.set("$host:$port")
                Socket("127.0.0.1", origin.localPort).use { upstream ->
                    output.write(
                        byteArrayOf(5, 0, 0, 1, 127, 0, 0, 1, 0, 0),
                    )
                    output.flush()
                    val pump = thread(isDaemon = true) {
                        runCatching { upstream.getInputStream().copyTo(output) }
                    }
                    runCatching { input.copyTo(upstream.getOutputStream()) }
                    pump.join(2_000)
                }
            }
        }
        val config = ProxyConfig(
            ProxyType.SOCKS5, "127.0.0.1", proxyServer.localPort,
            username = "u", bypassLocal = false,
        )
        try {
            connectViaProxy(config, "secret", "127.0.0.1", origin.localPort, 5_000)
                .use { socket ->
                    socket.soTimeout = 5_000
                    socket.getOutputStream().apply {
                        write("pong".encodeToByteArray()); flush()
                    }
                    val reply = ByteArray(4)
                    var got = 0
                    while (got < 4) {
                        val read = socket.getInputStream().read(reply, got, 4 - got)
                        assertTrue(read > 0)
                        got += read
                    }
                    assertEquals("pong", reply.decodeToString())
                }
        } finally {
            ProxyAuth.install(ProxyConfig(), null)
        }
        worker.join(5_000)
        proxyServer.close()
        origin.close()
        assertEquals("u:secret", seenUser.get())
        assertEquals("127.0.0.1:${origin.localPort}", seenTarget.get())
    }

    // ---- Stream playback UA + proxy ---------------------------------------

    @OptIn(UnstableApi::class)
    @Test
    fun `stream data source sends setting user agent and live change applies`() {
        val seenAgents = mutableListOf<String?>()
        val seenIcy = AtomicReference<String?>()
        val server = ServerSocket(0)
        val worker = thread(isDaemon = true) {
            repeat(2) {
                server.accept().use { socket ->
                    val (_, headers) = readHttpHead(socket)
                    synchronized(seenAgents) { seenAgents += headers["user-agent"] }
                    seenIcy.set(headers["icy-metadata"])
                    writeHttp(socket, "200 OK", "audio-bytes")
                }
            }
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        var userAgent = "Navora"
        val factory = StreamDataSourceFactory(
            context = context,
            networkFactory = DataSource.Factory {
                throw AssertionError("network factory must not be used for http")
            },
            userAgent = { userAgent },
            proxy = { ProxyConfig() to null },
            timeoutMs = { 5_000 },
        )
        fun fetchOnce(): String {
            val source = factory.createDataSource()
            source.open(
                DataSpec.Builder()
                    .setUri("http://127.0.0.1:${server.localPort}/stream")
                    .build(),
            )
            val buffer = ByteArray(64)
            val read = source.read(buffer, 0, buffer.size)
            source.close()
            return buffer.copyOf(read.coerceAtLeast(0)).decodeToString()
        }
        assertEquals("audio-bytes", fetchOnce())
        userAgent = "Mozilla/5.0 (test browser)"
        assertEquals("audio-bytes", fetchOnce())
        worker.join(5_000)
        server.close()
        assertEquals(listOf("Navora", "Mozilla/5.0 (test browser)"), seenAgents)
        assertEquals("1", seenIcy.get())
    }

    @OptIn(UnstableApi::class)
    @Test
    fun `stream data source routes radio through proxy with user agent`() {
        val seenFirst = AtomicReference<String?>()
        val seenAgent = AtomicReference<String?>()
        val proxyServer = ServerSocket(0)
        val worker = thread(isDaemon = true) {
            proxyServer.accept().use { socket ->
                val (first, headers) = readHttpHead(socket)
                seenFirst.set(first)
                seenAgent.set(headers["user-agent"])
                writeHttp(socket, "200 OK", "radio-bytes")
            }
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val config = ProxyConfig(ProxyType.HTTP, "127.0.0.1", proxyServer.localPort)
        val factory = StreamDataSourceFactory(
            context = context,
            networkFactory = DataSource.Factory {
                throw AssertionError("network factory must not be used for http")
            },
            userAgent = { "Navora" },
            proxy = { config to null },
            timeoutMs = { 5_000 },
        )
        val source = factory.createDataSource()
        source.open(
            DataSpec.Builder().setUri("http://radio.example.com/live").build(),
        )
        val buffer = ByteArray(64)
        val read = source.read(buffer, 0, buffer.size)
        source.close()
        worker.join(5_000)
        proxyServer.close()
        assertEquals("radio-bytes", buffer.copyOf(read).decodeToString())
        assertTrue(seenFirst.get()?.contains("http://radio.example.com/live") == true)
        assertEquals("Navora", seenAgent.get())
    }

    // ---- Storage / test connection ----------------------------------------

    @Test
    fun `proxy password is encrypted at rest and blank keeps it`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cipher = object : SecretCipher {
            override fun encrypt(plain: ByteArray): ByteArray =
                plain.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

            override fun decrypt(cipher: ByteArray): ByteArray =
                cipher.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        }
        val store = ProxyStore(context, CredentialStore(context, cipher))
        val config = ProxyConfig(
            ProxyType.HTTP, "proxy.example.com", 8080, username = "u",
        )
        store.save(config, "topsecret")
        assertEquals(config, store.current())
        assertEquals("topsecret", store.password())
        assertTrue(store.hasPassword())
        // Neither preferences file may contain the plaintext password.
        for (name in listOf(
            NetworkSourceStore.PREFS_NAME, CredentialStore.PREFS_NAME,
        )) {
            val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            assertFalse(
                name,
                prefs.all.values.any { it.toString().contains("topsecret") },
            )
        }
        // Blank (null) keeps, empty clears.
        store.save(config.copy(port = 3128), null)
        assertEquals("topsecret", store.password())
        assertEquals(3128, store.current().port)
        store.save(config, "")
        assertNull(store.password())
        assertFalse(store.hasPassword())
        store.save(ProxyConfig(), "")
    }

    @Test
    fun `test connection rejects invalid and unreachable proxy`() = runBlocking {
        assertEquals(
            "invalid",
            testProxyConnection(ProxyConfig(), null, 5_000).errorKind,
        )
        val outcome = testProxyConnection(
            ProxyConfig(ProxyType.HTTP, "127.0.0.1", 1), null, 3_000,
        )
        assertFalse(outcome.success)
        assertTrue(outcome.errorKind in setOf("unreachable", "timeout"))
    }
}
