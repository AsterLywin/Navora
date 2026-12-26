package io.github.asterlywin.navora.sources.network

import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import java.net.URLDecoder
import java.net.URLEncoder

/** Network source protocols (phase 6). */
enum class NetworkKind(val defaultPort: Int, val defaultTlsPort: Int) {
    SMB(445, 445),
    WEBDAV(80, 443),
    FTP(21, 21),
}

/**
 * One user-added network source. Deliberately has NO password field: the
 * password lives only in the Keystore-backed [CredentialStore], keyed by
 * [id], and never reaches the database, settings, backup or logs.
 * [basePath] is the starting folder (for SMB: "share" or "share/sub/dir").
 */
data class NetworkSourceConfig(
    val id: String,
    val name: String,
    val kind: NetworkKind,
    val host: String,
    val port: Int = kind.defaultPort,
    val username: String = "",
    val basePath: String = "",
    val useTls: Boolean = false,
) {
    fun sanitized(): NetworkSourceConfig = copy(
        // Control characters are stripped everywhere: a CR/LF in the
        // username breaks FTP command framing / HTTP auth headers.
        name = name.filter { it >= ' ' || it == '\t' }.trim().take(80).ifBlank { host.trim() },
        host = host.filter { it > ' ' }.removePrefix("http://").removePrefix("https://")
            .removePrefix("ftp://").removePrefix("smb://").trim('/').take(255),
        port = port.coerceIn(1, 65535),
        username = username.filter { it >= ' ' }.trim().take(128),
        basePath = basePath.filter { it >= ' ' || it == '\t' }.trim().trim('/').take(512),
    )

    val isValid: Boolean
        get() = id.isNotBlank() && host.isNotBlank() &&
            host.none { it.isWhitespace() || it == '/' || it == '@' }
}

/** One internet-radio station. */
data class RadioStation(
    val id: String,
    val name: String,
    val url: String,
    /**
     * Sniffed stream MIME type (audit 20): set when an extensionless
     * endpoint probed as an HLS playlist, so playback routes to the HLS
     * source without guessing from the URL. Only the HLS type is kept.
     */
    val mimeType: String? = null,
) {
    fun sanitized(): RadioStation = copy(
        name = name.trim().take(120).ifBlank { url.trim() },
        url = url.trim().take(2048),
        mimeType = mimeType?.takeIf { HlsStream.isHlsMimeType(it) }
            ?.let { HlsStream.MIME_TYPE },
    )

    val isValid: Boolean get() = id.isNotBlank() && isStreamUrl(url)

    fun toTrack(): Track = Track(
        id = stableTrackId("radio:$url"),
        title = name,
        artist = "",
        album = "",
        uri = url,
        folderPath = "",
        source = TrackSource.RADIO,
        sourceRoot = id,
        // HLS stations carry their MIME type so the player routes them
        // to the HLS source even if the URL is later rewritten; a
        // sniffed type covers extensionless endpoints (audit 20).
        mimeType = if (HlsStream.isHls(url, mimeType)) {
            HlsStream.MIME_TYPE
        } else {
            null
        },
    )

    companion object {
        fun isStreamUrl(raw: String): Boolean {
            val url = raw.trim()
            if (url.length > 2048 || url.any { it.isWhitespace() }) return false
            val lower = url.lowercase()
            return (lower.startsWith("http://") || lower.startsWith("https://")) &&
                url.substringAfter("://").substringBefore('/').isNotBlank()
        }
    }
}

/** One entry in a network folder listing. [path] is source-relative, '/'-separated. */
data class NetworkEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val modifiedMs: Long = 0L,
) {
    val isAudio: Boolean
        get() = !isDirectory &&
            name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS

    companion object {
        val AUDIO_EXTENSIONS = setOf(
            "mp3", "m4a", "m4b", "mp4", "aac", "ogg", "oga", "opus",
            "flac", "wav", "aiff", "aif",
            // An .m3u8 on a network source is an HLS stream the player
            // can open; a plain .m3u stays a station playlist, not audio.
            "m3u8",
        )
    }
}

/** Why a network operation failed; the UI maps this to fa/en text. */
enum class NetworkErrorKind {
    AUTH, TIMEOUT, UNREACHABLE, NOT_FOUND, TLS, PROTOCOL, INVALID, UNKNOWN,
}

class NetworkException(
    val kind: NetworkErrorKind,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Playback locator for network files: `navora-net://<sourceId>/<encoded path>`.
 * Carries no host, username or password, so it is safe in the queue, the
 * library database and backups; the data source resolves it at play time.
 */
object NetworkUri {
    const val SCHEME = "navora-net"

    fun build(sourceId: String, path: String): String {
        val encodedPath = path.trim('/').split('/')
            .filter { it.isNotEmpty() }
            .joinToString("/") { encode(it) }
        return "$SCHEME://${encode(sourceId)}/$encodedPath"
    }

    /** Returns (sourceId, path) or null for anything malformed/hostile. */
    fun parse(uri: String): Pair<String, String>? {
        if (!uri.startsWith("$SCHEME://")) return null
        val rest = uri.removePrefix("$SCHEME://")
        val slash = rest.indexOf('/')
        if (slash <= 0) return null
        val sourceId = decode(rest.substring(0, slash)) ?: return null
        if (sourceId.isBlank() || sourceId.length > 128) return null
        val segments = rest.substring(slash + 1).split('/')
            .map { decode(it) ?: return null }
        // Path traversal out of the source root is refused outright.
        // A decoded segment containing '/' (%2F) is traversal in disguise:
        // "a/../b" as one segment slipped past the ".." check and the
        // clients' path joins split it back into real segments.
        if (segments.any {
                it == ".." || it.contains('/') || it.contains('\\') ||
                    it.any { ch -> ch < ' ' }
            }
        ) {
            return null
        }
        val path = segments.filter { it.isNotEmpty() && it != "." }.joinToString("/")
        if (path.isEmpty() || path.length > 4096) return null
        return sourceId to path
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun decode(value: String): String? =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrNull()
}

/** Stable negative track id for network/radio tracks (never collides with MediaStore). */
fun stableTrackId(key: String): Long {
    var hash = -3750763034362895579L // FNV-1a offset basis
    for (byte in key.encodeToByteArray()) {
        hash = hash xor (byte.toLong() and 0xFF)
        hash *= 1099511628211L
    }
    return -(hash and 0x3FFF_FFFF_FFFF_FFFFL) - 1
}

/** Builds the library/queue track for one network audio file. */
fun NetworkEntry.toTrack(source: NetworkSourceConfig): Track {
    val uri = NetworkUri.build(source.id, path)
    return Track(
        id = stableTrackId(uri),
        title = name.substringBeforeLast('.').ifBlank { name },
        artist = "",
        album = "",
        uri = uri,
        folderPath = path.substringBeforeLast('/', ""),
        sizeBytes = sizeBytes,
        dateAddedSec = if (modifiedMs > 0) modifiedMs / 1000 else 0L,
        fileName = name,
        dateModifiedMs = modifiedMs.coerceAtLeast(0L),
        source = TrackSource.NETWORK,
        sourceRoot = source.id,
        mimeType = if (HlsStream.isHls(path)) HlsStream.MIME_TYPE else null,
    )
}

/**
 * Line codec for source configs and stations, stored in the network store's
 * own preferences file — deliberately outside settings/backup so hosts and
 * usernames are never exported. Fields are percent-encoded; broken lines
 * are skipped, never crash. Passwords are never in here.
 */
object NetworkStoreCodec {
    fun encodeSources(sources: List<NetworkSourceConfig>): String =
        sources.take(MAX_SOURCES).joinToString("\n") { s ->
            listOf(
                s.id, s.kind.name, s.name, s.host, s.port.toString(),
                s.username, s.basePath, s.useTls.toString(),
            ).joinToString("\t") { encodeField(it) }
        }

    fun decodeSources(raw: String?): List<NetworkSourceConfig> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence().take(MAX_SOURCES * 4).mapNotNull { line ->
            val parts = line.split("\t").map { decodeField(it) ?: return@mapNotNull null }
            if (parts.size != 8) return@mapNotNull null
            val kind = runCatching { NetworkKind.valueOf(parts[1]) }.getOrNull()
                ?: return@mapNotNull null
            NetworkSourceConfig(
                id = parts[0],
                kind = kind,
                name = parts[2],
                host = parts[3],
                port = parts[4].toIntOrNull() ?: kind.defaultPort,
                username = parts[5],
                basePath = parts[6],
                useTls = parts[7].toBooleanStrictOrNull() ?: false,
            ).sanitized().takeIf { it.isValid }
        }.toList().distinctBy { it.id }.take(MAX_SOURCES)
    }

    fun encodeStations(stations: List<RadioStation>): String =
        stations.take(MAX_STATIONS).joinToString("\n") { s ->
            listOf(s.id, s.name, s.url, s.mimeType.orEmpty())
                .joinToString("\t") { encodeField(it) }
        }

    fun decodeStations(raw: String?): List<RadioStation> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence().take(MAX_STATIONS * 4).mapNotNull { line ->
            val parts = line.split("\t").map { decodeField(it) ?: return@mapNotNull null }
            // 3 fields = pre-sniff store; 4th carries the HLS mime type.
            if (parts.size !in 3..4) return@mapNotNull null
            RadioStation(
                parts[0], parts[1], parts[2],
                parts.getOrNull(3)?.takeIf { it.isNotEmpty() },
            ).sanitized().takeIf { it.isValid }
        }.toList().distinctBy { it.id }.take(MAX_STATIONS)
    }

    const val MAX_SOURCES = 64
    const val MAX_STATIONS = 512

    internal fun encodeField(value: String): String =
        value.encodeToByteArray().joinToString("") { byte ->
            val b = byte.toInt() and 0xFF
            if (b in 0x21..0x7E && b != '%'.code && b != '\t'.code) {
                b.toChar().toString()
            } else {
                "%%%02X".format(b)
            }
        }

    internal fun decodeField(raw: String): String? {
        if (raw.length > 8_192) return null
        val bytes = ByteArray(raw.length)
        var count = 0
        var i = 0
        while (i < raw.length) {
            if (raw[i] == '%') {
                if (i + 2 >= raw.length) return null
                val value = raw.substring(i + 1, i + 3).toIntOrNull(16) ?: return null
                bytes[count++] = value.toByte()
                i += 3
            } else {
                if (raw[i].code > 0x7F) return null
                bytes[count++] = raw[i].code.toByte()
                i++
            }
        }
        return runCatching {
            bytes.copyOf(count).decodeToString(throwOnInvalidSequence = true)
        }.getOrNull()
    }
}

/**
 * Reconnect policy for dropped streams: exponential backoff with a hard cap
 * on attempts — never an infinite loop, never a tight retry storm.
 */
object ReconnectPolicy {
    const val BASE_DELAY_MS = 1_000L
    const val MAX_DELAY_MS = 30_000L

    /** Delay before attempt [attempt] (1-based), or null when attempts are used up. */
    fun delayForAttempt(attempt: Int, maxAttempts: Int): Long? {
        if (attempt < 1 || attempt > maxAttempts.coerceIn(0, 10)) return null
        val shifted = BASE_DELAY_MS shl (attempt - 1).coerceAtMost(5)
        return shifted.coerceAtMost(MAX_DELAY_MS)
    }
}

/**
 * Radio playlist parsing (m3u/m3u8 and pls) for "import stations from URL".
 * Hostile input is capped and only http(s) stream URLs survive.
 */
object RadioPlaylist {
    const val MAX_BYTES = 1_000_000
    const val MAX_STATIONS = 512

    fun parse(text: String): List<Pair<String, String>> {
        val capped = text.take(MAX_BYTES)
        val trimmed = capped.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        return if (trimmed.startsWith("[playlist]", ignoreCase = true)) {
            parsePls(capped)
        } else {
            parseM3u(capped)
        }
    }

    private fun parseM3u(text: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        var pendingName: String? = null
        for (rawLine in text.lineSequence()) {
            if (out.size >= MAX_STATIONS) break
            val line = rawLine.trim()
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pendingName = line.substringAfter(',', "").trim()
                        .take(120).takeIf { it.isNotEmpty() }
                }
                line.isEmpty() || line.startsWith("#") -> Unit
                RadioStation.isStreamUrl(line) -> {
                    out.add((pendingName ?: line) to line)
                    pendingName = null
                }
                else -> pendingName = null
            }
        }
        return out
    }

    private fun parsePls(text: String): List<Pair<String, String>> {
        val files = sortedMapOf<Int, String>()
        val titles = sortedMapOf<Int, String>()
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq).trim().lowercase()
            val value = line.substring(eq + 1).trim()
            when {
                key.startsWith("file") ->
                    key.removePrefix("file").toIntOrNull()
                        ?.takeIf { it in 1..MAX_STATIONS * 4 }
                        ?.let { files[it] = value }
                key.startsWith("title") ->
                    key.removePrefix("title").toIntOrNull()
                        ?.takeIf { it in 1..MAX_STATIONS * 4 }
                        ?.let { titles[it] = value }
            }
        }
        return files.entries
            .filter { RadioStation.isStreamUrl(it.value) }
            .take(MAX_STATIONS)
            .map { (index, url) -> (titles[index]?.take(120)?.ifBlank { null } ?: url) to url }
    }
}
