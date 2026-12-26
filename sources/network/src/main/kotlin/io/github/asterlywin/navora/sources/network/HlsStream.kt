package io.github.asterlywin.navora.sources.network

/**
 * HLS (HTTP Live Streaming) detection for radio and network streams.
 *
 * A stream is HLS when its MIME type says so or its URI path ends in
 * `.m3u8` (query/fragment stripped, so signed/tokenised playlist URLs
 * still match). A plain `.m3u` is deliberately NOT HLS: that is a
 * station playlist of stream URLs, which the radio importer parses.
 * An extensionless HLS endpoint with no MIME hint cannot be told apart
 * from a progressive stream before fetching it, so it is sniffed: the
 * station-add/import flow fetches a bounded head and [sniffPlaylist]
 * decides (audit 20). The sniffed type is stored on the station.
 */
object HlsStream {

    /** Canonical HLS MIME type, set on tracks/media items we detect. */
    const val MIME_TYPE = "application/vnd.apple.mpegurl"

    private val MIME_TYPES = setOf(
        MIME_TYPE,
        "application/x-mpegurl",
        "application/mpegurl",
        "audio/mpegurl",
        "audio/x-mpegurl",
    )

    fun isHlsMimeType(mimeType: String?): Boolean =
        mimeType?.substringBefore(';')?.trim()?.lowercase() in MIME_TYPES

    fun isHls(uri: String?, mimeType: String? = null): Boolean {
        if (isHlsMimeType(mimeType)) return true
        if (uri.isNullOrBlank()) return false
        // Path only: a query token must not hide (or fake) the suffix.
        val path = uri.trim()
            .substringBefore('?')
            .substringBefore('#')
            .trimEnd('/')
        return path.endsWith(".m3u8", ignoreCase = true)
    }

    /**
     * Sniffs a fetched head for an HLS playlist (audit 20): an
     * extensionless endpoint that answers `#EXTM3U` plus an `#EXT-X-`
     * tag is HLS whatever its URL looks like. A plain station .m3u
     * (#EXTM3U + #EXTINF only) is deliberately not HLS.
     */
    fun sniffPlaylist(head: ByteArray): Boolean {
        if (head.isEmpty()) return false
        val text = String(
            head, 0, minOf(head.size, SNIFF_BYTES), Charsets.UTF_8,
        ).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (!text.startsWith("#EXTM3U")) return false
        return text.contains("#EXT-X-")
    }

    /** True when [uri] has no audio/HLS extension worth trusting. */
    fun needsSniff(uri: String?): Boolean {
        if (uri.isNullOrBlank() || isHls(uri)) return false
        val path = uri.trim().substringBefore('?').substringBefore('#')
            .trimEnd('/').lowercase()
        val extension = path.substringAfterLast('.', "")
        return extension !in KNOWN_AUDIO_EXTENSIONS
    }

    private const val SNIFF_BYTES = 16 * 1024

    private val KNOWN_AUDIO_EXTENSIONS = setOf(
        "mp3", "m4a", "m4b", "mp4", "aac", "ogg", "oga", "opus", "flac",
        "wav", "aiff", "aif", "m3u", "pls",
    )
}
