package io.github.asterlywin.navora.sources.network

import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import java.util.concurrent.TimeUnit
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import io.github.asterlywin.navora.core.model.ProxyConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** An opened network file stream; closing it closes the underlying session. */
class OpenedStream(
    val stream: InputStream,
    /** Total file length in bytes, -1 when the server does not say. */
    val length: Long,
    /** False when the server ignored the requested offset (HTTP 200). */
    val offsetHonoured: Boolean = true,
    private val onClose: () -> Unit = {},
) : java.io.Closeable {
    override fun close() {
        runCatching { stream.close() }
        runCatching { onClose() }
    }
}

/**
 * One network source connection. [list] is suspending (IO dispatcher);
 * [openStream] blocks and is called from the player's loader thread.
 * Implementations map every failure to [NetworkException] kinds so the UI
 * can show fa/en text instead of crashing.
 */
interface NetworkClient {
    val config: NetworkSourceConfig

    /** Lists [path] relative to the source base path ("" = base). */
    suspend fun list(path: String): Result<List<NetworkEntry>>

    suspend fun test(): Result<Unit> = list("").map { }

    /**
     * Share names on this server (SMB only, audit 20). Other protocols
     * have no share concept and fail with INVALID; the UI only offers
     * this for SMB sources.
     */
    suspend fun listShares(): Result<List<String>> = Result.failure(
        NetworkException(
            NetworkErrorKind.INVALID, "Share listing is SMB-only",
        ),
    )

    /** Opens [path] (source-relative) at [offset] for streaming playback. */
    fun openStream(path: String, offset: Long): OpenedStream

    /** Recursive audio walk for "scan folder into library", hard-capped. */
    suspend fun walkAudio(
        path: String,
        maxFiles: Int = 2000,
        maxDepth: Int = 12,
    ): Result<List<NetworkEntry>> {
        val out = mutableListOf<NetworkEntry>()
        val queue = ArrayDeque<Pair<String, Int>>()
        queue.add(path to 0)
        val visited = mutableSetOf<String>()
        // Directory/entry caps too: maxFiles alone let a server with
        // endless empty folders keep the walk (and visited set) growing
        // forever without ever producing an audio file.
        var scannedEntries = 0
        while (queue.isNotEmpty() && out.size < maxFiles &&
            visited.size < MAX_WALK_DIRS && scannedEntries < MAX_WALK_ENTRIES
        ) {
            val (dir, depth) = queue.removeFirst()
            if (!visited.add(dir)) continue
            val entries = list(dir).getOrElse { error ->
                return if (out.isEmpty()) Result.failure(error) else Result.success(out)
            }
            scannedEntries += entries.size
            for (entry in entries) {
                when {
                    entry.isDirectory && depth < maxDepth -> queue.add(entry.path to depth + 1)
                    entry.isAudio -> out.add(entry)
                }
                if (out.size >= maxFiles) break
            }
        }
        return Result.success(out)
    }
}

private const val MAX_WALK_DIRS = 5_000
private const val MAX_WALK_ENTRIES = 200_000

/** Shared pool/dispatcher for every WebDAV/radio client (see WebDavClient). */
internal val sharedHttp = OkHttpClient()

fun networkClient(
    config: NetworkSourceConfig,
    password: String?,
    timeoutMs: Int,
    userAgent: String = "Navora",
    proxy: ProxyConfig = ProxyConfig(),
    proxyPassword: String? = null,
): NetworkClient {
    val clean = config.sanitized()
    val timeout = timeoutMs.coerceIn(3_000, 60_000)
    return when (clean.kind) {
        // Only WebDAV speaks HTTP; FTP/SMB have no User-Agent to send.
        // The proxy applies to all three (FTP/SMB via a CONNECT/SOCKS
        // tunnel, see connectViaProxy); bypassLocal keeps LAN sources direct.
        NetworkKind.WEBDAV -> WebDavClient(clean, password, timeout, userAgent, proxy, proxyPassword)
        NetworkKind.FTP -> FtpClient(clean, password, timeout, proxy, proxyPassword)
        NetworkKind.SMB -> SmbNetworkClient(clean, password, timeout, proxy, proxyPassword)
    }
}

/** Maps transport failures to UI error kinds; never includes credentials. */
internal fun mapNetworkError(error: Throwable): NetworkException = when (error) {
    is NetworkException -> error
    is SocketTimeoutException ->
        NetworkException(NetworkErrorKind.TIMEOUT, "Timed out", error)
    is UnknownHostException, is ConnectException ->
        NetworkException(NetworkErrorKind.UNREACHABLE, "Host unreachable", error)
    is SSLException ->
        NetworkException(NetworkErrorKind.TLS, "TLS failure", error)
    is IOException ->
        NetworkException(NetworkErrorKind.UNREACHABLE, "Network I/O failure", error)
    else -> NetworkException(NetworkErrorKind.UNKNOWN, "Network failure", error)
}

internal suspend fun <T> networkCall(block: () -> T): Result<T> =
    withContext(Dispatchers.IO) {
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(mapNetworkError(e))
        }
    }

/** Rejects control characters that could break protocol framing (FTP/SMB paths). */
internal fun requireCleanPath(path: String): String {
    if (path.any { it == '\r' || it == '\n' || it == '\u0000' } || path.length > 4096) {
        throw NetworkException(NetworkErrorKind.INVALID, "Invalid path")
    }
    return path.trim('/')
}

/** Joins base + relative path with single slashes. */
internal fun joinPath(base: String, path: String): String =
    listOf(base.trim('/'), path.trim('/')).filter { it.isNotEmpty() }.joinToString("/")

/**
 * WebDAV over OkHttp (HttpURLConnection cannot send PROPFIND): Depth:1
 * listing for browsing, GET with Range for streaming. Basic auth is sent
 * only to the configured host; redirects are followed manually with a cap
 * and credentials are dropped if the host changes.
 */
class WebDavClient(
    override val config: NetworkSourceConfig,
    private val password: String?,
    private val timeoutMs: Int,
    userAgent: String = "Navora",
    proxy: ProxyConfig = ProxyConfig(),
    proxyPassword: String? = null,
) : NetworkClient {

    // A header value must never carry CR/LF (request splitting) or be blank.
    private val userAgent: String =
        userAgent.filter { it >= ' ' && it != '\u007F' }.trim().take(256)
            .ifBlank { "Navora" }

    // Derived from a shared base: a fresh OkHttpClient per openStream/list
    // throws away the connection pool and spawns dispatcher threads, so
    // every seek/reconnect paid a new TLS handshake.
    private val http = sharedHttp.newBuilder()
        .applyProxy(proxy, proxyPassword)
        .connectTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
        .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    // Listings get a whole-call deadline too: readTimeout alone lets a
    // slow-drip server hold a listing open forever. Streams must NOT use
    // this (callTimeout would kill long playback).
    private val listingHttp = http.newBuilder()
        .callTimeout(timeoutMs.toLong() * 2, TimeUnit.MILLISECONDS)
        .build()

    override suspend fun list(path: String): Result<List<NetworkEntry>> = networkCall {
        val relative = requireCleanPath(path)
        val body = executeWithRedirects(urlFor(relative, directory = true)) { url ->
            Request.Builder()
                .url(url)
                .method("PROPFIND", PROPFIND_BODY.toRequestBody(XML_MEDIA_TYPE))
                .header("Depth", "1")
                .header("User-Agent", userAgent)
                .applyAuth(url)
                .build()
        }
        parseMultistatus(body, relative)
    }

    override fun openStream(path: String, offset: Long): OpenedStream {
        val relative = requireCleanPath(path)
        var url = urlFor(relative, directory = false)
        var redirects = 0
        while (true) {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .apply { if (offset > 0) header("Range", "bytes=$offset-") }
                .applyAuth(url)
                .build()
            val response = try {
                http.newCall(request).execute()
            } catch (e: Exception) {
                throw mapNetworkError(e)
            }
            when {
                response.code in REDIRECT_CODES && redirects < MAX_REDIRECTS -> {
                    val location = response.header("Location")
                    response.close()
                    if (location.isNullOrBlank()) {
                        throw NetworkException(NetworkErrorKind.PROTOCOL, "Redirect without location")
                    }
                    url = resolveRedirect(url, location)
                    redirects++
                }
                response.code == 200 || response.code == 206 -> {
                    val body = response.body
                        ?: run {
                            response.close()
                            throw NetworkException(NetworkErrorKind.PROTOCOL, "Empty response")
                        }
                    val contentRange = response.header("Content-Range")
                    val length = if (response.code == 206) {
                        contentRange?.substringAfter('/', "")?.toLongOrNull() ?: -1L
                    } else {
                        body.contentLength()
                    }
                    // A 206 whose range starts elsewhere than requested
                    // cannot be corrected by skipping (the skip logic
                    // assumes a byte-0 body), so refuse it outright.
                    val rangeStart = contentRange
                        ?.substringAfter("bytes ", "")?.substringBefore('-')
                        ?.trim()?.toLongOrNull()
                    if (offset > 0 && response.code == 206 && rangeStart != offset) {
                        response.close()
                        throw NetworkException(
                            NetworkErrorKind.PROTOCOL,
                            "Content-Range start mismatch",
                        )
                    }
                    return OpenedStream(
                        body.byteStream(),
                        length,
                        offsetHonoured = response.code == 206 || offset == 0L,
                    ) { response.close() }
                }
                else -> {
                    val code = response.code
                    response.close()
                    throw httpError(code)
                }
            }
        }
    }

    private fun executeWithRedirects(initial: HttpUrl, build: (HttpUrl) -> Request): String {
        var url = initial
        var redirects = 0
        var current = build(url)
        while (true) {
            val response = try {
                listingHttp.newCall(current).execute()
            } catch (e: Exception) {
                throw mapNetworkError(e)
            }
            when {
                response.code in REDIRECT_CODES && redirects < MAX_REDIRECTS -> {
                    val location = response.header("Location")
                    response.close()
                    if (location.isNullOrBlank()) {
                        throw NetworkException(
                            NetworkErrorKind.PROTOCOL,
                            "Redirect without location",
                        )
                    }
                    url = resolveRedirect(url, location)
                    current = build(url)
                    redirects++
                }
                response.code == 207 || response.code == 200 -> {
                    return response.use { resp ->
                        val bytes = resp.body?.byteStream()?.use { input ->
                            readCapped(input, MAX_LISTING_BYTES)
                        } ?: throw NetworkException(NetworkErrorKind.PROTOCOL, "Empty response")
                        bytes.decodeToString()
                    }
                }
                else -> {
                    val code = response.code
                    response.close()
                    throw httpError(code)
                }
            }
        }
    }

    /** Redirects may change host (auth is dropped) but never downgrade TLS. */
    private fun resolveRedirect(from: HttpUrl, location: String): HttpUrl {
        val target = from.resolve(location)
            ?: throw NetworkException(NetworkErrorKind.PROTOCOL, "Bad redirect")
        if (from.isHttps && !target.isHttps) {
            throw NetworkException(NetworkErrorKind.TLS, "HTTPS downgrade redirect refused")
        }
        return target
    }

    private fun Request.Builder.applyAuth(url: HttpUrl): Request.Builder {
        // Credentials go only to the configured host, never across redirects.
        if (config.username.isNotEmpty() && url.host == config.host.lowercase()) {
            header("Authorization", Credentials.basic(config.username, password.orEmpty()))
        }
        return this
    }

    private fun urlFor(relativePath: String, directory: Boolean): HttpUrl {
        val fullPath = joinPath(config.basePath, relativePath)
        val builder = HttpUrl.Builder()
            .scheme(if (config.useTls) "https" else "http")
            .host(config.host)
            .port(config.port)
        fullPath.split('/').filter { it.isNotEmpty() }
            .forEach { builder.addPathSegment(it) }
        if (directory) builder.addPathSegment("")
        return builder.build()
    }

    private fun httpError(code: Int): NetworkException = when (code) {
        401, 403 -> NetworkException(NetworkErrorKind.AUTH, "Authentication failed ($code)")
        404, 410 -> NetworkException(NetworkErrorKind.NOT_FOUND, "Not found ($code)")
        408, 504 -> NetworkException(NetworkErrorKind.TIMEOUT, "Server timeout ($code)")
        else -> NetworkException(NetworkErrorKind.PROTOCOL, "HTTP $code")
    }

    /**
     * Parses a DAV multistatus body. The first response is the folder itself
     * and is dropped. DOCTYPE is refused (XXE), entries and text are capped.
     */
    internal fun parseMultistatus(xml: String, relativePath: String): List<NetworkEntry> {
        if (xml.contains("<!DOCTYPE", ignoreCase = true)) {
            throw NetworkException(NetworkErrorKind.PROTOCOL, "DOCTYPE refused")
        }
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        runCatching {
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        }
        parser.setInput(xml.reader())
        val entries = mutableListOf<NetworkEntry>()
        var inResponse = false
        var href: String? = null
        var displayName: String? = null
        var isCollection = false
        var contentLength = 0L
        var lastModified = 0L
        var textTag: String? = null
        var firstResponse = true

        fun localName(): String = parser.name?.substringAfter(':')?.lowercase().orEmpty()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (localName()) {
                    "response" -> {
                        inResponse = true
                        href = null
                        displayName = null
                        isCollection = false
                        contentLength = 0L
                        lastModified = 0L
                    }
                    "collection" -> if (inResponse) isCollection = true
                    "href", "displayname", "getcontentlength", "getlastmodified" ->
                        if (inResponse) textTag = localName()
                }
                XmlPullParser.TEXT -> if (inResponse && textTag != null) {
                    // TEXT events may chunk (entities/CDATA): append, the
                    // old assignment kept only the last chunk of a long href.
                    val text = parser.text.orEmpty()
                    when (textTag) {
                        "href" -> href = ((href ?: "") + text).take(4096)
                        "displayname" -> displayName = ((displayName ?: "") + text).take(4096)
                        "getcontentlength" ->
                            contentLength = text.trim().toLongOrNull() ?: contentLength
                        "getlastmodified" -> lastModified = parseHttpDate(text.trim())
                    }
                }
                XmlPullParser.END_TAG -> when (localName()) {
                    "href", "displayname", "getcontentlength", "getlastmodified" ->
                        textTag = null
                    "response" -> {
                        inResponse = false
                        if (firstResponse) {
                            firstResponse = false
                        } else if (entries.size < MAX_ENTRIES) {
                            entryFrom(
                                href, displayName, isCollection, contentLength,
                                lastModified, relativePath,
                            )?.let { entries.add(it) }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return entries.sortedBy { (if (it.isDirectory) "0" else "1") + it.name.lowercase() }
    }

    private fun entryFrom(
        href: String?,
        displayName: String?,
        isCollection: Boolean,
        sizeBytes: Long,
        modifiedMs: Long,
        relativePath: String,
    ): NetworkEntry? {
        val rawHref = href?.takeIf { it.isNotBlank() } ?: return null
        val decodedPath = runCatching {
            java.net.URLDecoder.decode(
                rawHref.substringBefore('?').substringBefore('#'),
                "UTF-8",
            )
        }.getOrNull() ?: return null
        val name = displayName?.trim()?.takeIf { it.isNotBlank() }
            ?: decodedPath.trim('/').substringAfterLast('/')
        // A displayname carrying separators/traversal would escape the
        // source base path when joined (OkHttp pops ".." segments).
        if (name.isBlank() || name == "." || name == ".." ||
            name.any { it == '/' || it == '\\' || it < ' ' }
        ) {
            return null
        }
        return NetworkEntry(
            name = name.take(512),
            path = joinPath(relativePath, name),
            isDirectory = isCollection,
            sizeBytes = sizeBytes.coerceAtLeast(0L),
            modifiedMs = modifiedMs,
        )
    }

    private fun parseHttpDate(raw: String): Long = runCatching {
        java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US)
            .parse(raw)?.time ?: 0L
    }.getOrDefault(0L)

    private fun readCapped(input: InputStream, cap: Int): ByteArray {
        val buffer = ByteArray(32 * 1024)
        val out = java.io.ByteArrayOutputStream()
        var zeroReads = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) {
                if (++zeroReads > 100) break else continue
            }
            zeroReads = 0
            out.write(buffer, 0, read)
            if (out.size() > cap) {
                throw NetworkException(NetworkErrorKind.PROTOCOL, "Listing too large")
            }
        }
        return out.toByteArray()
    }

    private companion object {
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        const val MAX_REDIRECTS = 3
        const val MAX_ENTRIES = 5000
        const val MAX_LISTING_BYTES = 8 * 1024 * 1024
        val XML_MEDIA_TYPE = "application/xml; charset=utf-8".toMediaType()
        const val PROPFIND_BODY =
            """<?xml version="1.0" encoding="utf-8"?>""" +
                """<propfind xmlns="DAV:"><prop><displayname/>""" +
                """<resourcetype/><getcontentlength/><getlastmodified/>""" +
                """</prop></propfind>"""
    }
}

/** Fetches a radio playlist (m3u/pls) from a user-entered URL, size-capped. */
suspend fun fetchRadioPlaylist(
    url: String,
    timeoutMs: Int,
    userAgent: String = "Navora",
    proxy: ProxyConfig = ProxyConfig(),
    proxyPassword: String? = null,
): Result<List<Pair<String, String>>> {
    if (!RadioStation.isStreamUrl(url)) {
        return Result.failure(NetworkException(NetworkErrorKind.INVALID, "Invalid URL"))
    }
    return networkCall {
        val timeout = timeoutMs.coerceIn(3_000, 60_000).toLong()
        val http = sharedHttp.newBuilder()
            .applyProxy(proxy, proxyPassword)
            .connectTimeout(timeout, TimeUnit.MILLISECONDS)
            .readTimeout(timeout, TimeUnit.MILLISECONDS)
            .callTimeout(timeout * 2, TimeUnit.MILLISECONDS)
            .build()
        val cleanUserAgent = userAgent.filter { it >= ' ' && it != '\u007F' }
            .trim().take(256).ifBlank { "Navora" }
        val request = Request.Builder().url(url)
            .header("User-Agent", cleanUserAgent).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw NetworkException(
                    NetworkErrorKind.PROTOCOL,
                    "HTTP ${response.code}",
                )
            }
            val bytes = response.body?.byteStream()?.use { input ->
                val buffer = ByteArray(32 * 1024)
                val out = java.io.ByteArrayOutputStream()
                var zeroReads = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read == 0) {
                        if (++zeroReads > 100) break else continue
                    }
                    zeroReads = 0
                    out.write(buffer, 0, read)
                    if (out.size() > RadioPlaylist.MAX_BYTES) {
                        throw NetworkException(
                            NetworkErrorKind.PROTOCOL,
                            "Playlist too large",
                        )
                    }
                }
                out.toByteArray()
            } ?: throw NetworkException(NetworkErrorKind.PROTOCOL, "Empty response")
            RadioPlaylist.parse(bytes.decodeToString())
        }
    }
}

/**
 * Bounded HLS probe for an extensionless stream URL (audit 20): one
 * GET, at most 16 KB read, decided by Content-Type first and by
 * [HlsStream.sniffPlaylist] on the head otherwise. Any failure is
 * "not proven HLS" (false), never an error the user must act on: the
 * station is still added and plays as a progressive stream.
 */
suspend fun probeHls(
    url: String,
    timeoutMs: Int,
    userAgent: String = "Navora",
    proxy: ProxyConfig = ProxyConfig(),
    proxyPassword: String? = null,
): Boolean {
    if (!RadioStation.isStreamUrl(url) || !HlsStream.needsSniff(url)) {
        return HlsStream.isHls(url)
    }
    return try {
        networkCall {
            val timeout = timeoutMs.coerceIn(3_000, 30_000).toLong()
            val http = sharedHttp.newBuilder()
                .applyProxy(proxy, proxyPassword)
                .connectTimeout(timeout, TimeUnit.MILLISECONDS)
                .readTimeout(timeout, TimeUnit.MILLISECONDS)
                .callTimeout(timeout * 2, TimeUnit.MILLISECONDS)
                .build()
            val cleanUserAgent = userAgent.filter { it >= ' ' && it != '\u007F' }
                .trim().take(256).ifBlank { "Navora" }
            val request = Request.Builder().url(url)
                .header("User-Agent", cleanUserAgent)
                .header("Range", "bytes=0-16383")
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use false
                if (HlsStream.isHlsMimeType(
                        response.header("Content-Type"),
                    )
                ) {
                    return@use true
                }
                val head = response.body?.byteStream()?.use { input ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0
                    while (total < buffer.size) {
                        val read = input.read(
                            buffer, total, buffer.size - total,
                        )
                        if (read < 0) break
                        if (read == 0) break
                        total += read
                    }
                    buffer.copyOf(total)
                } ?: ByteArray(0)
                HlsStream.sniffPlaylist(head)
            }
        }.getOrDefault(false)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }
}
