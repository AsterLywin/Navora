package io.github.asterlywin.navora.sources.network

import android.content.Context
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.model.ProxyTestOutcome
import io.github.asterlywin.navora.core.model.ProxyType
import java.io.IOException
import java.net.Authenticator
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import javax.net.ssl.SSLException
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Proxy storage + wiring. The config lives in the network preferences file
 * (never in settings, like source hosts/usernames; the full backup v2
 * carries it as its own section) and the password
 * only in the Keystore-backed [CredentialStore]. Every consumer reads
 * [current] at connect time, so a settings change applies to the next
 * stream/request without restarting anything.
 */
class ProxyStore(
    context: Context,
    private val credentials: CredentialStore,
) {
    private val prefs = context.applicationContext
        .getSharedPreferences(NetworkSourceStore.PREFS_NAME, Context.MODE_PRIVATE)

    /** Fresh read every time: other components hold their own store instances. */
    fun current(): ProxyConfig = decodeProxyConfig(prefs.getString(KEY_PROXY, null))

    fun password(): String? = credentials.get(CREDENTIAL_ID)

    fun hasPassword(): Boolean = credentials.has(CREDENTIAL_ID)

    /** [password] null keeps the saved one (form left blank); "" clears it. */
    @Synchronized
    fun save(config: ProxyConfig, password: String?) {
        val clean = config.sanitized()
        prefs.edit().putString(KEY_PROXY, encodeProxyConfig(clean)).apply()
        if (password != null) credentials.put(CREDENTIAL_ID, password)
        ProxyAuth.install(clean, if (password != null) password else password())
    }

    companion object {
        private const val KEY_PROXY = "proxy_config"

        // Not a UUID, so it can never collide with a network source id.
        const val CREDENTIAL_ID = "navora-proxy"
    }
}

internal fun encodeProxyConfig(config: ProxyConfig): String {
    val clean = config.sanitized()
    return listOf(
        clean.type.name,
        clean.host,
        clean.port.toString(),
        clean.username,
        clean.bypassLocal.toString(),
    ).joinToString("\t") { NetworkStoreCodec.encodeField(it) }
}

/** Tolerant reader: anything broken is "no proxy", never a crash. */
internal fun decodeProxyConfig(raw: String?): ProxyConfig {
    if (raw.isNullOrBlank() || raw.length > 4_096) return ProxyConfig()
    val parts = raw.split("\t").map { NetworkStoreCodec.decodeField(it) ?: return ProxyConfig() }
    if (parts.size != 5) return ProxyConfig()
    val type = ProxyType.entries.firstOrNull { it.name == parts[0] } ?: return ProxyConfig()
    return ProxyConfig(
        type = type,
        host = parts[1],
        port = parts[2].toIntOrNull() ?: return ProxyConfig(),
        username = parts[3],
        bypassLocal = parts[4].toBooleanStrictOrNull() ?: true,
    ).sanitized()
}

/**
 * SOCKS5 (and HttpURLConnection proxy) credentials go through
 * [Authenticator], the only channel java.net offers for them. Ours answers
 * only proxy requests addressed to the configured proxy host/port, so the
 * password cannot leak to an origin server asking for authentication.
 */
internal object ProxyAuth {
    private var installed: Authenticator? = null
    private var installedKey: String? = null

    @Synchronized
    fun install(config: ProxyConfig, password: String?) {
        val clean = config.sanitized()
        if (!clean.isEnabled || clean.username.isEmpty()) {
            // Authenticator.getDefault() is not in the Android API surface,
            // so track our own installation instead of querying it.
            if (installed != null) Authenticator.setDefault(null)
            installed = null
            installedKey = null
            return
        }
        val key = listOf(
            clean.type.name, clean.host.lowercase(), clean.port.toString(),
            clean.username, password.orEmpty(),
        ).joinToString("\u0000")
        if (key == installedKey && installed != null) return
        val authenticator = object : Authenticator() {
            override fun getPasswordAuthentication(): PasswordAuthentication? {
                val isProxyRequest = requestorType == RequestorType.PROXY ||
                    requestingProtocol?.startsWith("SOCKS", ignoreCase = true) == true
                if (!isProxyRequest) return null
                if (!requestingHost.equals(clean.host, ignoreCase = true)) return null
                if (requestingPort != clean.port) return null
                return PasswordAuthentication(
                    clean.username,
                    password.orEmpty().toCharArray(),
                )
            }
        }
        installed = authenticator
        installedKey = key
        Authenticator.setDefault(authenticator)
    }
}

private fun ProxyConfig.toJavaProxy(): Proxy {
    val clean = sanitized()
    return Proxy(
        if (clean.type == ProxyType.HTTP) Proxy.Type.HTTP else Proxy.Type.SOCKS,
        InetSocketAddress.createUnresolved(clean.host, clean.port),
    )
}

/**
 * Applies the proxy to an OkHttp builder. A disabled config leaves the
 * builder untouched (system proxy selector, exactly the old behaviour);
 * an enabled one routes per target host so [ProxyConfig.bypassLocal]
 * connects to LAN hosts directly. HTTP proxy auth is answered here;
 * SOCKS5 auth goes through [ProxyAuth].
 */
fun OkHttpClient.Builder.applyProxy(
    config: ProxyConfig,
    password: String?,
): OkHttpClient.Builder {
    val clean = config.sanitized()
    if (!clean.isEnabled) return this
    ProxyAuth.install(clean, password)
    val javaProxy = clean.toJavaProxy()
    proxySelector(object : java.net.ProxySelector() {
        override fun select(uri: URI?): List<Proxy> =
            if (clean.shouldProxy(uri?.host)) listOf(javaProxy) else listOf(Proxy.NO_PROXY)

        override fun connectFailed(uri: URI?, address: java.net.SocketAddress?, e: IOException?) {
            // Nothing to fall back to: the user configured this proxy.
        }
    })
    if (clean.type == ProxyType.HTTP && clean.username.isNotEmpty()) {
        proxyAuthenticator { _, response ->
            // One attempt only: a second 407 means the credentials are wrong.
            if (response.request.header("Proxy-Authorization") != null) {
                null
            } else {
                response.request.newBuilder()
                    .header(
                        "Proxy-Authorization",
                        Credentials.basic(clean.username, password.orEmpty()),
                    )
                    .build()
            }
        }
    }
    return this
}

/**
 * For HttpURLConnection callers (LRCLIB/update/playlist import): null when
 * no proxy is configured (caller keeps plain `openConnection()`, unchanged
 * behaviour), [Proxy.NO_PROXY] for a bypassed local host, else the proxy.
 */
fun ProxyConfig.javaProxyFor(targetHost: String?, password: String?): Proxy? {
    val clean = sanitized()
    if (!clean.isEnabled) return null
    ProxyAuth.install(clean, password)
    return if (clean.shouldProxy(targetHost)) clean.toJavaProxy() else Proxy.NO_PROXY
}

/**
 * Opens a TCP socket to [targetHost]:[targetPort], through the proxy when
 * configured (SOCKS5 via java.net, HTTP via a CONNECT tunnel) and directly
 * otherwise. This is what lets FTP and SMB use the proxy: both then speak
 * their own protocol (and TLS, for FTPS) over the tunnel. FTP passive data
 * connections tunnel the same way to the server's data port, so the proxy
 * must allow CONNECT/SOCKS to those ports.
 */
fun connectViaProxy(
    config: ProxyConfig,
    password: String?,
    targetHost: String,
    targetPort: Int,
    timeoutMs: Int,
): Socket {
    val clean = config.sanitized()
    val timeout = timeoutMs.coerceIn(1_000, 60_000)
    if (!clean.shouldProxy(targetHost)) {
        return Socket().apply {
            connect(InetSocketAddress(targetHost, targetPort), timeout)
        }
    }
    ProxyAuth.install(clean, password)
    return when (clean.type) {
        ProxyType.SOCKS5 -> Socket(clean.toJavaProxy()).apply {
            // Unresolved: the proxy resolves the name (remote DNS).
            connect(InetSocketAddress.createUnresolved(targetHost, targetPort), timeout)
        }
        ProxyType.HTTP -> httpConnectTunnel(clean, password, targetHost, targetPort, timeout)
        ProxyType.NONE -> Socket().apply {
            connect(InetSocketAddress(targetHost, targetPort), timeout)
        }
    }
}

private fun httpConnectTunnel(
    config: ProxyConfig,
    password: String?,
    targetHost: String,
    targetPort: Int,
    timeoutMs: Int,
): Socket {
    val socket = Socket()
    try {
        socket.connect(InetSocketAddress(config.host, config.port), timeoutMs)
        socket.soTimeout = timeoutMs
        val authority = if (':' in targetHost && !targetHost.startsWith("[")) {
            "[$targetHost]:$targetPort"
        } else {
            "$targetHost:$targetPort"
        }
        val request = buildString {
            append("CONNECT ").append(authority).append(" HTTP/1.1\r\n")
            append("Host: ").append(authority).append("\r\n")
            if (config.username.isNotEmpty()) {
                append("Proxy-Authorization: ")
                    .append(Credentials.basic(config.username, password.orEmpty()))
                    .append("\r\n")
            }
            append("Proxy-Connection: keep-alive\r\n\r\n")
        }
        socket.getOutputStream().apply {
            write(request.encodeToByteArray())
            flush()
        }
        val status = readProxyResponseHead(socket.getInputStream())
        when {
            status == 200 -> return socket
            status == 407 -> throw NetworkException(
                NetworkErrorKind.AUTH,
                "Proxy authentication failed (407)",
            )
            else -> throw NetworkException(
                NetworkErrorKind.UNREACHABLE,
                "Proxy CONNECT refused ($status)",
            )
        }
    } catch (e: Exception) {
        runCatching { socket.close() }
        throw e
    }
}

/**
 * Reads the CONNECT response head byte by byte (a buffered reader could
 * swallow the first tunneled bytes — the FTP greeting / SMB negotiate)
 * and returns the status code. Bounded, like every other parser here.
 */
private fun readProxyResponseHead(input: java.io.InputStream): Int {
    val head = StringBuilder()
    var matched = 0 // progress through "\r\n\r\n"
    while (head.length < MAX_PROXY_HEAD_BYTES) {
        val byte = input.read()
        if (byte < 0) break
        val ch = byte.toChar()
        head.append(ch)
        matched = when {
            matched == 0 && ch == '\r' -> 1
            matched == 1 && ch == '\n' -> 2
            matched == 2 && ch == '\r' -> 3
            matched == 3 && ch == '\n' -> return parseProxyStatus(head)
            ch == '\r' -> 1
            else -> 0
        }
    }
    throw NetworkException(NetworkErrorKind.PROTOCOL, "Proxy CONNECT response too long")
}

private fun parseProxyStatus(head: StringBuilder): Int {
    val firstLine = head.lineSequence().firstOrNull().orEmpty()
    // "HTTP/1.1 200 Connection established"
    val code = firstLine.split(' ').getOrNull(1)?.toIntOrNull()
        ?: throw NetworkException(NetworkErrorKind.PROTOCOL, "Bad proxy CONNECT response")
    return code
}

private const val MAX_PROXY_HEAD_BYTES = 16 * 1024

/**
 * SocketFactory for SMBJ (`SmbConfig.withSocketFactory`): SMBJ asks for a
 * connected socket to (host, port), which is exactly [connectViaProxy].
 */
class ProxySocketFactory(
    private val config: ProxyConfig,
    private val password: String?,
    private val timeoutMs: Int,
) : SocketFactory() {
    override fun createSocket(host: String, port: Int): Socket =
        connectViaProxy(config, password, host, port, timeoutMs)

    override fun createSocket(
        host: String,
        port: Int,
        localHost: InetAddress,
        localPort: Int,
    ): Socket = createSocket(host, port) // local bind is meaningless via a proxy

    override fun createSocket(address: InetAddress, port: Int): Socket =
        createSocket(address.hostAddress ?: address.hostName, port)

    override fun createSocket(
        address: InetAddress,
        port: Int,
        localAddress: InetAddress,
        localPort: Int,
    ): Socket = createSocket(address, port)
}

/**
 * Settings "test connection": one HTTPS HEAD to LRCLIB (a service Navora
 * already talks to) through the given proxy. Any HTTP response proves
 * proxy + tunnel + TLS + target; the status itself does not matter.
 */
suspend fun testProxyConnection(
    config: ProxyConfig,
    password: String?,
    timeoutMs: Int,
): ProxyTestOutcome {
    val clean = config.sanitized()
    if (!clean.isEnabled) return ProxyTestOutcome(false, errorKind = "invalid")
    val timeout = timeoutMs.coerceIn(3_000, 30_000).toLong()
    val startedAt = System.nanoTime()
    return try {
        networkCall {
            val http = sharedHttp.newBuilder()
                .applyProxy(clean, password)
                .connectTimeout(timeout, TimeUnit.MILLISECONDS)
                .readTimeout(timeout, TimeUnit.MILLISECONDS)
                .callTimeout(timeout * 2, TimeUnit.MILLISECONDS)
                .build()
            val request = Request.Builder()
                .url("https://lrclib.net/")
                .head()
                .header("User-Agent", "Navora")
                .build()
            http.newCall(request).execute().use { response -> response.code }
        }.fold(
            onSuccess = {
                ProxyTestOutcome(
                    success = true,
                    latencyMs = (System.nanoTime() - startedAt) / 1_000_000,
                )
            },
            onFailure = { error -> ProxyTestOutcome(false, errorKind = proxyErrorKind(error)) },
        )
    } catch (e: Exception) {
        ProxyTestOutcome(false, errorKind = proxyErrorKind(e))
    }
}

private fun proxyErrorKind(error: Throwable): String {
    val cause = generateSequence(error) { it.cause }.toList()
    return when {
        cause.any { it is NetworkException && it.kind == NetworkErrorKind.AUTH } -> "auth"
        cause.any { it.message?.contains("authenticate with proxy", true) == true } -> "auth"
        cause.any { it is SocketTimeoutException } -> "timeout"
        cause.any { it is SSLException } -> "tls"
        cause.any { it is UnknownHostException || it is ConnectException } -> "unreachable"
        else -> "unreachable"
    }
}
