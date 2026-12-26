package io.github.asterlywin.navora.desktop

import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.util.Base64

/**
 * Internet radio (HTTP + ICY metadata) and basic WebDAV for desktop.
 *
 * Radio: MP3 streams only — the pure-JVM engine has no AAC/Ogg decoder, so
 * an AAC station is refused with the same honest format message as a file.
 * ICY metadata blocks are stripped from the byte stream and StreamTitle is
 * surfaced. Playlist URLs (.m3u/.pls) resolve to their first stream entry.
 *
 * WebDAV: PROPFIND listing (depth 1) + GET streaming with Basic auth.
 * Credentials live in memory for the session only — never written to disk
 * (no OS keychain binding in plain AWT/JDK; storing a password in a
 * properties file would be worse than asking again). SMB/FTP stay
 * Android-only for now and are documented as such.
 */
object Streams {

    const val USER_AGENT = "Navora/0.4.0 (desktop; pure-JVM)"

    fun isStreamUrl(uri: String): Boolean =
        uri.startsWith("http://", true) || uri.startsWith("https://", true)

    fun basicAuthHeader(user: String, password: String): String =
        "Basic " + Base64.getEncoder()
            .encodeToString("$user:$password".toByteArray(Charsets.UTF_8))

    /** Opens a stream connection; caller owns and closes the body. */
    fun open(
        url: String,
        headers: Map<String, String> = emptyMap(),
        icy: Boolean = false,
    ): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", USER_AGENT)
        if (icy) connection.setRequestProperty("Icy-MetaData", "1")
        for ((key, value) in headers) connection.setRequestProperty(key, value)
        return connection
    }

    /**
     * If [url] is a playlist (.m3u/.m3u8/.pls), fetches it (bounded) and
     * returns the first stream URL inside; otherwise returns [url].
     */
    fun resolvePlaylistUrl(url: String, headers: Map<String, String> = emptyMap()): String {
        val lower = url.lowercase().substringBefore('?')
        if (!lower.endsWith(".m3u") && !lower.endsWith(".m3u8") && !lower.endsWith(".pls")) {
            return url
        }
        return runCatching {
            val connection = open(url, headers)
            try {
                if (connection.responseCode !in 200..299) return url
                val text = connection.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (out.size() < 256 * 1024) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                    }
                    out.toByteArray().decodeToString()
                }
                parsePlaylistFirstUrl(text) ?: url
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(url)
    }

    fun parsePlaylistFirstUrl(text: String): String? {
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val candidate = if (line.contains('=')) {
                line.substringAfter('=').trim()
            } else {
                line
            }
            if (isStreamUrl(candidate)) return candidate
        }
        return null
    }
}

/**
 * Strips ICY metadata blocks: every [metaInt] audio bytes are followed by
 * one length byte (×16) and that many metadata bytes, e.g.
 * `StreamTitle='Artist - Song';`. Titles go to [onTitle].
 */
class IcyInputStream(
    input: InputStream,
    private val metaInt: Int,
    private val onTitle: (String) -> Unit,
) : FilterInputStream(input) {

    private var remainingInBlock: Int = metaInt

    override fun read(): Int {
        val single = ByteArray(1)
        val read = read(single, 0, 1)
        return if (read < 0) -1 else single[0].toInt() and 0xFF
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (metaInt <= 0) return super.read(buffer, offset, length)
        if (remainingInBlock == 0) {
            readMetadataBlock()
            remainingInBlock = metaInt
        }
        val want = minOf(length, remainingInBlock)
        val read = super.read(buffer, offset, want)
        if (read > 0) remainingInBlock -= read
        return read
    }

    private fun readMetadataBlock() {
        val lengthByte = super.read()
        if (lengthByte < 0) return
        val metaLength = lengthByte * 16
        if (metaLength == 0) return
        val meta = ByteArray(metaLength)
        var got = 0
        while (got < metaLength) {
            val read = super.read(meta, got, metaLength - got)
            if (read < 0) break
            got += read
        }
        parseStreamTitle(String(meta, 0, got, Charsets.UTF_8))?.let(onTitle)
    }

    companion object {
        fun parseStreamTitle(metadata: String): String? {
            val marker = "StreamTitle='"
            val start = metadata.indexOf(marker)
            if (start < 0) return null
            val from = start + marker.length
            val end = metadata.indexOf("';", from)
            val title = if (end >= 0) {
                metadata.substring(from, end)
            } else {
                metadata.substring(from).trimEnd('\'', ';', '\u0000', ' ')
            }
            return title.trim().take(512).ifEmpty { null }
        }
    }
}

/** A saved radio station (name + stream/playlist URL). */
data class RadioStation(val name: String, val url: String) {
    fun toTrack(): Track = Track(
        id = LibraryScanner.stableId("radio:$url"),
        title = name.ifBlank { url },
        artist = "",
        album = "",
        uri = url,
        mimeType = "mp3",
        source = TrackSource.RADIO,
    )
}

/**
 * Minimal WebDAV client: PROPFIND (depth 1) listing + Basic auth.
 * Response parsing is bounded and XXE-safe (DOCTYPE/external entities off).
 */
object WebDav {

    data class Entry(
        val href: String,
        val displayName: String,
        val isCollection: Boolean,
        val sizeBytes: Long,
        val contentType: String?,
    )

    /** Lists one collection; throws on HTTP/parse failure (caller reports). */
    fun list(url: String, user: String, password: String): List<Entry> {
        val connection = Streams.open(
            url,
            mapOf(
                "Authorization" to Streams.basicAuthHeader(user, password),
                "Depth" to "1",
                "Content-Type" to "application/xml; charset=utf-8",
            ),
        )
        try {
            connection.requestMethod = "PROPFIND"
            connection.doOutput = true
            val body = """<?xml version="1.0" encoding="utf-8"?>""" +
                """<propfind xmlns="DAV:"><prop><displayname/>""" +
                """<resourcetype/><getcontentlength/><getcontenttype/></prop></propfind>"""
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val xml = connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (out.size() < 4 * 1024 * 1024) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                }
                out.toByteArray().decodeToString()
            }
            return parseMultistatus(xml, url)
        } finally {
            connection.disconnect()
        }
    }

    /** Audio entries of a listing as library tracks (streamed on play). */
    fun tracksOf(entries: List<Entry>, baseUrl: String): List<Track> =
        entries.filter { !it.isCollection }
            .filter { Formats.extensionOfName(it.href) in Formats.libraryExtensions }
            .map { entry ->
                val absolute = resolveHref(baseUrl, entry.href)
                Track(
                    id = LibraryScanner.stableId("webdav:$absolute"),
                    title = entry.displayName.ifBlank {
                        URLDecoder.decode(
                            absolute.substringAfterLast('/'), Charsets.UTF_8,
                        ).substringBeforeLast('.')
                    },
                    artist = "",
                    album = "",
                    uri = absolute,
                    sizeBytes = entry.sizeBytes,
                    mimeType = Formats.extensionOfName(absolute),
                    source = TrackSource.NETWORK,
                )
            }

    fun resolveHref(baseUrl: String, href: String): String = runCatching {
        URI(baseUrl).resolve(href).toString()
    }.getOrDefault(href)

    fun parseMultistatus(xml: String, baseUrl: String): List<Entry> {
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching {
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            }
            runCatching {
                setFeature("http://xml.org/sax/features/external-general-entities", false)
            }
            runCatching {
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            }
            isXIncludeAware = false
            isExpandEntityReferences = false
        }
        val document = factory.newDocumentBuilder()
            .parse(xml.byteInputStream(Charsets.UTF_8))
        val responses = document.getElementsByTagNameNS("*", "response")
        val entries = ArrayList<Entry>()
        val basePath = runCatching { URI(baseUrl).path.trimEnd('/') }.getOrDefault("")
        for (i in 0 until responses.length) {
            val node = responses.item(i) as? org.w3c.dom.Element ?: continue
            fun text(tag: String): String? =
                node.getElementsByTagNameNS("*", tag).item(0)?.textContent?.trim()
                    ?.ifEmpty { null }
            val href = text("href") ?: continue
            val isCollection =
                node.getElementsByTagNameNS("*", "collection").length > 0
            // Skip the collection itself (first response is usually self).
            val hrefPath = runCatching {
                URLDecoder.decode(URI(href).path, Charsets.UTF_8).trimEnd('/')
            }.getOrDefault(href.trimEnd('/'))
            if (isCollection && hrefPath == URLDecoder.decode(basePath, Charsets.UTF_8)) {
                continue
            }
            entries += Entry(
                href = href,
                displayName = text("displayname") ?: "",
                isCollection = isCollection,
                sizeBytes = text("getcontentlength")?.toLongOrNull() ?: 0L,
                contentType = text("getcontenttype"),
            )
            if (entries.size >= 10_000) break
        }
        return entries
    }
}
