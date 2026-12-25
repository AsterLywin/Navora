package io.github.asterlywin.navora.core.playlistformat

import io.github.asterlywin.navora.core.model.Track

/**
 * XSPF (XML Shareable Playlist Format) writing for export, plus a tolerant
 * reader so an exported file can come back. Written for Navora; no XML
 * library is pulled into the shared core for one small format.
 */
object Xspf {

    private const val MAX_ITEMS = 50_000
    const val MAX_INPUT_CHARS = 16_000_000
    private const val MAX_LOCATION_CHARS = 8_192
    private const val MAX_FIELD_CHARS = 2_048
    private const val MAX_DURATION_MS = 7L * 24 * 60 * 60 * 1000

    fun write(name: String, tracks: List<Track>, locationOf: (Track) -> String?): String =
        buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<playlist version=\"1\" xmlns=\"http://xspf.org/ns/0/\">\n")
            append("  <title>").append(escape(name)).append("</title>\n")
            append("  <trackList>\n")
            for (t in tracks) {
                val location = locationOf(t) ?: continue
                append("    <track>\n")
                append("      <location>").append(escape(location)).append("</location>\n")
                if (t.title.isNotBlank()) {
                    append("      <title>").append(escape(t.title)).append("</title>\n")
                }
                if (t.artistDisplay.isNotBlank()) {
                    append("      <creator>").append(escape(t.artistDisplay)).append("</creator>\n")
                }
                if (t.album.isNotBlank()) {
                    append("      <album>").append(escape(t.album)).append("</album>\n")
                }
                if (t.trackNumber > 0) {
                    append("      <trackNum>").append(t.trackNumber).append("</trackNum>\n")
                }
                if (t.durationMs > 0) {
                    append("      <duration>").append(t.durationMs).append("</duration>\n")
                }
                append("    </track>\n")
            }
            append("  </trackList>\n")
            append("</playlist>\n")
        }

    /**
     * Tolerant reader: broken XML yields whatever whole tracks could be read.
     * Linear indexOf scan, not regex: `<track>(.*?)</track>` over a file of
     * unclosed `<track>` tags backtracks quadratically (a crafted 1 MB file
     * hung the import), and field values are capped.
     */
    fun read(rawText: String): M3uPlaylist {
        val text = if (rawText.length > MAX_INPUT_CHARS) {
            rawText.substring(0, MAX_INPUT_CHARS)
        } else {
            rawText
        }
        val headerEnd = text.indexOf("<trackList").let { if (it < 0) text.length else it }
        val name = tagValue(text, "title", 0, headerEnd)
            ?.let { unescape(it).trim().take(200) }?.ifEmpty { null }
        val entries = ArrayList<M3uEntry>()
        var cursor = 0
        while (entries.size < MAX_ITEMS) {
            val trackStart = text.indexOf("<track>", cursor)
            if (trackStart < 0) break
            val bodyStart = trackStart + "<track>".length
            val trackEnd = text.indexOf("</track>", bodyStart)
            if (trackEnd < 0) break
            cursor = trackEnd + "</track>".length
            // A nested unclosed <track> inside this span means the first
            // close belongs to the inner one; the outer body still parses
            // tolerantly, which is the documented behaviour.
            val location = tagValue(text, "location", bodyStart, trackEnd)
                ?.let { unescape(it).trim().take(MAX_LOCATION_CHARS) }
                ?.ifEmpty { null } ?: continue
            entries += M3uEntry(
                location = location,
                title = tagValue(text, "title", bodyStart, trackEnd)
                    ?.let { unescape(it).trim().take(MAX_FIELD_CHARS) }?.ifEmpty { null },
                artist = tagValue(text, "creator", bodyStart, trackEnd)
                    ?.let { unescape(it).trim().take(MAX_FIELD_CHARS) }?.ifEmpty { null },
                durationSec = tagValue(text, "duration", bodyStart, trackEnd)
                    ?.trim()?.toLongOrNull()
                    ?.takeIf { it in 1..MAX_DURATION_MS }?.div(1000),
            )
        }
        return M3uPlaylist(name = name, entries = entries)
    }

    /** Content of the first `<tag>...</tag>` inside [from, until), or null. */
    private fun tagValue(text: String, tag: String, from: Int, until: Int): String? {
        val open = "<$tag>"
        val start = text.indexOf(open, from)
        if (start < 0 || start + open.length > until) return null
        val contentStart = start + open.length
        val end = text.indexOf("</$tag>", contentStart)
        if (end < 0 || end > until) return null
        return text.substring(contentStart, end)
    }

    fun looksLike(text: String, fileName: String?): Boolean =
        fileName?.lowercase()?.endsWith(".xspf") == true ||
            text.trimStart().startsWith("<?xml") && text.contains("<playlist")

    private fun escape(s: String): String = buildString(s.length) {
        for (c in s) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                '\n', '\r' -> append(' ')
                else -> if (c.code < 0x20) Unit else append(c)
            }
        }
    }

    private fun unescape(s: String): String = s
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")

}
