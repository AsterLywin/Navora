package io.github.asterlywin.navora.sources.network

/**
 * HLS (HTTP Live Streaming) detection for radio and network streams.
 *
 * A stream is HLS when its MIME type says so or its URI path ends in
 * `.m3u8` (query/fragment stripped, so signed/tokenised playlist URLs
 * still match). A plain `.m3u` is deliberately NOT HLS: that is a
 * station playlist of stream URLs, which the radio importer parses.
 * An extensionless HLS endpoint with no MIME hint cannot be told apart
 * from a progressive stream before fetching it, so it is not guessed.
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
}
