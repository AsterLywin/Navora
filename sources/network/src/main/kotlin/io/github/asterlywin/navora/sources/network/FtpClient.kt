package io.github.asterlywin.navora.sources.network

import java.io.BufferedReader
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Minimal FTP/FTPS (explicit AUTH TLS) client: passive data connections,
 * MLSD with LIST fallback, REST for seek. Written for Navora; every reply
 * is bounded and every failure maps to a [NetworkErrorKind].
 */
class FtpClient(
    override val config: NetworkSourceConfig,
    private val password: String?,
    private val timeoutMs: Int,
    private val proxy: io.github.asterlywin.navora.core.model.ProxyConfig =
        io.github.asterlywin.navora.core.model.ProxyConfig(),
    private val proxyPassword: String? = null,
) : NetworkClient {

    override suspend fun list(path: String): Result<List<NetworkEntry>> = networkCall {
        val relative = requireCleanPath(path)
        val session = connect()
        try {
            session.list(joinPath(config.basePath, relative), relative)
        } finally {
            session.close()
        }
    }

    override fun openStream(path: String, offset: Long): OpenedStream {
        val relative = requireCleanPath(path)
        val session = try {
            connect()
        } catch (e: Exception) {
            throw mapNetworkError(e)
        }
        try {
            return session.retrieve(joinPath(config.basePath, relative), offset)
        } catch (e: Exception) {
            session.close()
            throw mapNetworkError(e)
        }
    }

    private fun connect(): Session {
        // Through the proxy tunnel when configured (bypassLocal keeps a
        // LAN FTP server direct); FTPS then wraps TLS over the tunnel.
        val socket = try {
            connectViaProxy(proxy, proxyPassword, config.host, config.port, timeoutMs)
        } catch (e: Exception) {
            throw mapNetworkError(e)
        }
        try {
            socket.soTimeout = timeoutMs
            val session = Session(socket)
            session.expect(220)
            if (config.useTls) session.startTls()
            val user = config.username.ifEmpty { "anonymous" }
            val pass = if (config.username.isEmpty()) {
                "anonymous@navora.invalid"
            } else {
                password.orEmpty()
            }
            val userReply = session.command("USER $user")
            if (userReply.code == 331) {
                session.commandExpect("PASS $pass", 230)
            } else if (userReply.code != 230) {
                throw replyError(userReply)
            }
            session.commandExpect("TYPE I", 200)
            session.command("OPTS UTF8 ON") // best effort; names may still be legacy-encoded
            return session
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw mapNetworkError(e)
        }
    }

    private fun replyError(reply: Reply): NetworkException = when (reply.code) {
        530, 332 -> NetworkException(NetworkErrorKind.AUTH, "FTP login failed (${reply.code})")
        550 -> NetworkException(NetworkErrorKind.NOT_FOUND, "FTP not found (${reply.code})")
        421, 425, 426, 450 -> NetworkException(
            NetworkErrorKind.UNREACHABLE,
            "FTP unavailable (${reply.code})",
        )
        else -> NetworkException(NetworkErrorKind.PROTOCOL, "FTP ${reply.code}")
    }

    private data class Reply(val code: Int, val lines: List<String>)

    private inner class Session(private var socket: Socket) {
        private var reader = BufferedReader(
            InputStreamReader(socket.getInputStream(), Charsets.UTF_8),
        )
        private var writer = socket.getOutputStream()

        fun close() {
            // Bounded politeness: QUIT on a dead/slow server used to block
            // the loader thread for the full read timeout on every seek.
            runCatching { socket.soTimeout = CLOSE_TIMEOUT_MS }
            runCatching { command("QUIT") }
            runCatching { socket.close() }
        }

        fun startTls() {
            val reply = command("AUTH TLS")
            if (reply.code != 234) throw replyError(reply)
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val tls = factory.createSocket(
                socket,
                config.host,
                config.port,
                true,
            ) as SSLSocket
            tls.soTimeout = timeoutMs
            try {
                tls.startHandshake()
            } catch (e: Exception) {
                throw NetworkException(NetworkErrorKind.TLS, "FTPS handshake failed", e)
            }
            socket = tls
            reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            writer = socket.getOutputStream()
            commandExpect("PBSZ 0", 200)
            commandExpect("PROT P", 200)
        }

        fun command(text: String): Reply {
            if (text.any { it == '\r' || it == '\n' }) {
                throw NetworkException(NetworkErrorKind.INVALID, "Invalid FTP command")
            }
            writer.write((text + "\r\n").encodeToByteArray())
            writer.flush()
            return readReply()
        }

        fun commandExpect(text: String, vararg codes: Int): Reply {
            val reply = command(text)
            if (reply.code !in codes) throw replyError(reply)
            return reply
        }

        fun expect(code: Int): Reply {
            val reply = readReply()
            if (reply.code != code) throw replyError(reply)
            return reply
        }

        private fun readReply(): Reply {
            val lines = mutableListOf<String>()
            var code = -1
            var guard = 0
            while (guard++ < MAX_REPLY_LINES) {
                // Bounded: readLine() allocated the whole line before the
                // length check, so a server streaming without '\n' OOMed us.
                val line = readBoundedLine(reader)
                    ?: throw NetworkException(
                        NetworkErrorKind.UNREACHABLE,
                        "FTP connection closed",
                    )
                lines.add(line)
                if (line.length >= 3 && line.take(3).all { it.isDigit() }) {
                    val thisCode = line.take(3).toInt()
                    if (code == -1) code = thisCode
                    // "NNN " ends the reply; "NNN-" continues it.
                    if (line.length == 3 || line[3] == ' ') {
                        return Reply(code, lines)
                    }
                } else if (code == -1) {
                    throw NetworkException(NetworkErrorKind.PROTOCOL, "Bad FTP reply")
                }
            }
            throw NetworkException(NetworkErrorKind.PROTOCOL, "FTP reply too long")
        }

        /** One line, hard-capped; null at EOF. Throws past [MAX_LINE]. */
        private fun readBoundedLine(source: BufferedReader): String? {
            val out = StringBuilder()
            while (true) {
                val ch = source.read()
                if (ch < 0) return if (out.isEmpty()) null else out.toString()
                if (ch == '\n'.code) {
                    if (out.isNotEmpty() && out.last() == '\r') {
                        out.deleteCharAt(out.length - 1)
                    }
                    return out.toString()
                }
                out.append(ch.toChar())
                if (out.length > MAX_LINE) {
                    throw NetworkException(NetworkErrorKind.PROTOCOL, "FTP line too long")
                }
            }
        }

        /** Opens a passive data socket (EPSV first, PASV fallback). */
        private fun dataSocket(): Socket {
            // Only a refusal reply falls back to PASV; a transport failure
            // means the control connection is dead and PASV would just
            // burn another timeout on it.
            val epsv = command("EPSV")
            if (epsv.code == 229) {
                val port = parseEpsvPort(epsv.lines.joinToString(" "))
                if (port != null) return connectData(config.host, port)
            }
            val pasv = commandExpect("PASV", 227)
            val (host, port) = parsePasv(pasv.lines.joinToString(" "))
                ?: throw NetworkException(NetworkErrorKind.PROTOCOL, "Bad PASV reply")
            // Servers behind NAT often advertise a private address; the
            // control host is the one we know is reachable.
            return connectData(if (host == config.host) host else config.host, port)
        }

        private fun connectData(host: String, port: Int): Socket {
            // Passive data port, tunnelled like the control connection;
            // the proxy must allow CONNECT/SOCKS to that port.
            val data = connectViaProxy(proxy, proxyPassword, host, port, timeoutMs)
            data.soTimeout = timeoutMs
            if (config.useTls && socket is SSLSocket) {
                try {
                    val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                    val tls = factory.createSocket(data, config.host, port, true) as SSLSocket
                    tls.soTimeout = timeoutMs
                    // Session reuse is required by some FTPS servers; without
                    // it the handshake may be refused and surfaces typed.
                    tls.startHandshake()
                    return tls
                } catch (e: Exception) {
                    runCatching { data.close() }
                    throw e
                }
            }
            return data
        }

        fun list(fullPath: String, relativePath: String): List<NetworkEntry> {
            if (fullPath.isNotEmpty()) {
                val cwd = command("CWD /$fullPath")
                if (cwd.code != 250) throw replyError(cwd)
            }
            try {
                val mlsd = transferLines("MLSD")
                if (mlsd != null) return parseMlsd(mlsd, relativePath)
                val list = transferLines("LIST")
                    ?: throw NetworkException(NetworkErrorKind.PROTOCOL, "FTP listing failed")
                return parseList(list, relativePath)
            } finally {
                runCatching { command("CWD /") }
            }
        }

        /** Runs a listing command; null when the server refuses the verb (MLSD fallback). */
        private fun transferLines(verb: String): List<String>? {
            val data = dataSocket()
            val reply = command(verb)
            if (reply.code !in setOf(150, 125)) {
                runCatching { data.close() }
                if (reply.code in 500..504) return null
                throw replyError(reply)
            }
            val lines = mutableListOf<String>()
            try {
                val listingReader = BufferedReader(
                    InputStreamReader(data.getInputStream(), Charsets.UTF_8),
                )
                while (lines.size < MAX_ENTRIES) {
                    val line = readBoundedLine(listingReader) ?: break
                    lines.add(line)
                }
                listingReader.close()
            } finally {
                runCatching { data.close() }
            }
            val done = readReply()
            if (done.code !in setOf(226, 250)) throw replyError(done)
            return lines
        }

        fun retrieve(fullPath: String, offset: Long): OpenedStream {
            // A SIZE refusal reply is fine (length unknown); a transport
            // failure is not swallowed into a doomed RETR on a dead socket.
            val sizeReply = command("SIZE /$fullPath")
            val length = if (sizeReply.code == 213) {
                sizeReply.lines.lastOrNull()?.substringAfter(' ')?.trim()
                    ?.toLongOrNull()?.coerceAtLeast(0L) ?: -1L
            } else {
                -1L
            }
            var offsetHonoured = true
            if (offset > 0) {
                val rest = command("REST $offset")
                if (rest.code != 350) {
                    // No REST support: stream from 0 and let the data
                    // source skip forward, instead of failing the seek.
                    offsetHonoured = false
                }
            }
            val data = dataSocket()
            val reply = command("RETR /$fullPath")
            if (reply.code !in setOf(150, 125)) {
                runCatching { data.close() }
                throw replyError(reply)
            }
            val session = this
            val stream = object : FilterInputStream(data.getInputStream()) {
                override fun close() {
                    runCatching { super.close() }
                    runCatching { data.close() }
                    // Consume the completion reply so QUIT is clean, but
                    // bounded: closing mid-stream (seek) must not wait the
                    // full read timeout for a reply that may never come.
                    runCatching { session.socket.soTimeout = CLOSE_TIMEOUT_MS }
                    runCatching { session.readReply() }
                }
            }
            return OpenedStream(stream, length, offsetHonoured) { session.close() }
        }
    }

    companion object {
        private const val MAX_REPLY_LINES = 200
        private const val MAX_LINE = 8192
        private const val MAX_ENTRIES = 5000
        private const val CLOSE_TIMEOUT_MS = 1_000

        internal fun parseEpsvPort(reply: String): Int? {
            val match = Regex("""\(\|\|\|(\d+)\|\)""").find(reply) ?: return null
            return match.groupValues[1].toIntOrNull()?.takeIf { it in 1..65535 }
        }

        internal fun parsePasv(reply: String): Pair<String, Int>? {
            val match = Regex("""\((\d+),(\d+),(\d+),(\d+),(\d+),(\d+)\)""")
                .find(reply) ?: return null
            val parts = match.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
            if (parts.any { it !in 0..255 }) return null
            val host = parts.take(4).joinToString(".")
            val port = parts[4] * 256 + parts[5]
            if (port !in 1..65535) return null
            return host to port
        }

        /** MLSD lines: "type=file;size=123;modify=20240101120000; name" */
        internal fun parseMlsd(lines: List<String>, relativePath: String): List<NetworkEntry> {
            val entries = mutableListOf<NetworkEntry>()
            for (line in lines) {
                val space = line.indexOf(' ')
                if (space <= 0) continue
                val facts = line.substring(0, space).split(';')
                    .mapNotNull { fact ->
                        val eq = fact.indexOf('=')
                        if (eq <= 0) null
                        else fact.substring(0, eq).lowercase() to fact.substring(eq + 1)
                    }.toMap()
                val name = line.substring(space + 1).trim()
                val type = facts["type"]?.lowercase()
                if (!isSafeEntryName(name)) continue
                if (type == "cdir" || type == "pdir") continue
                entries.add(
                    NetworkEntry(
                        name = name.take(512),
                        path = joinPath(relativePath, name),
                        isDirectory = type == "dir",
                        sizeBytes = facts["size"]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                        modifiedMs = parseMlsdTime(facts["modify"]),
                    ),
                )
            }
            return sortEntries(entries)
        }

        private fun parseMlsdTime(raw: String?): Long {
            if (raw.isNullOrBlank() || raw.length < 14) return 0L
            return runCatching {
                java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.US)
                    .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
                    .parse(raw.take(14))?.time ?: 0L
            }.getOrDefault(0L)
        }

        /** Unix and DOS LIST formats. */
        internal fun parseList(lines: List<String>, relativePath: String): List<NetworkEntry> {
            val entries = mutableListOf<NetworkEntry>()
            for (line in lines) {
                val entry = parseUnixList(line, relativePath)
                    ?: parseDosList(line, relativePath)
                    ?: continue
                if (entry.name == "." || entry.name == "..") continue
                entries.add(entry)
            }
            return sortEntries(entries)
        }

        private val UNIX_LIST = Regex(
            """^([d\-l])[rwx\-]{9}\s+\d+\s+\S+\s+\S+\s+(\d+)\s+\w{3}\s+\d{1,2}\s+(?:\d{4}|\d{2}:\d{2})\s+(.+)$""",
        )
        private val DOS_LIST = Regex(
            """^\d{2}-\d{2}-\d{2}\s+\d{2}:\d{2}[AP]M\s+(<DIR>|\d+)\s+(.+)$""",
            RegexOption.IGNORE_CASE,
        )

        private fun parseUnixList(line: String, relativePath: String): NetworkEntry? {
            val match = UNIX_LIST.find(line.trim()) ?: return null
            val (kind, size, rawName) = match.destructured
            val name = rawName.substringBefore(" -> ").trim()
            if (!isSafeEntryName(name)) return null
            return NetworkEntry(
                name = name.take(512),
                path = joinPath(relativePath, name),
                isDirectory = kind == "d",
                sizeBytes = size.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
            )
        }

        private fun parseDosList(line: String, relativePath: String): NetworkEntry? {
            val match = DOS_LIST.find(line.trim()) ?: return null
            val (sizeOrDir, rawName) = match.destructured
            val name = rawName.trim()
            if (!isSafeEntryName(name)) return null
            return NetworkEntry(
                name = name.take(512),
                path = joinPath(relativePath, name),
                isDirectory = sizeOrDir.equals("<DIR>", ignoreCase = true),
                sizeBytes = sizeOrDir.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
            )
        }

        /** Entry names must be one path segment, never traversal. */
        private fun isSafeEntryName(name: String): Boolean =
            name.isNotBlank() && name != "." && name != ".." &&
                name.none { it == '/' || it == '\\' || it < ' ' }

        private fun sortEntries(entries: List<NetworkEntry>): List<NetworkEntry> =
            entries.sortedBy { (if (it.isDirectory) "0" else "1") + it.name.lowercase() }
    }
}
