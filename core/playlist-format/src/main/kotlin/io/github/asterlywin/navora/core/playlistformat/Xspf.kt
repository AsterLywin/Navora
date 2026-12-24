package io.github.asterlywin.navora.core.playlistformat

import io.github.asterlywin.navora.core.model.Track

/**
 * XSPF (XML Shareable Playlist Format) writing for export, plus a tolerant
 * reader so an exported file can come back. Written for Navora; no XML
 * library is pulled into the shared core for one small format.
 */
object Xspf {

    private const val MAX_ITEMS = 50_000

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

    /** Tolerant reader: broken XML yields whatever whole tracks could be read. */
    fun read(text: String): M3uPlaylist {
        val name = TITLE.find(text.substringBefore("<trackList", text))
            ?.groupValues?.get(1)?.let { unescape(it).trim() }?.ifEmpty { null }
        val entries = ArrayList<M3uEntry>()
        for (match in TRACK.findAll(text)) {
            if (entries.size >= MAX_ITEMS) break
            val body = match.groupValues[1]
            val location = LOCATION.find(body)?.groupValues?.get(1)
                ?.let { unescape(it).trim() }?.ifEmpty { null } ?: continue
            entries += M3uEntry(
                location = location,
                title = TITLE.find(body)?.groupValues?.get(1)
                    ?.let { unescape(it).trim() }?.ifEmpty { null },
                artist = CREATOR.find(body)?.groupValues?.get(1)
                    ?.let { unescape(it).trim() }?.ifEmpty { null },
                durationSec = DURATION.find(body)?.groupValues?.get(1)
                    ?.toLongOrNull()?.takeIf { it > 0 }?.div(1000),
            )
        }
        return M3uPlaylist(name = name, entries = entries)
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

    private val TRACK = Regex("(?s)<track>(.*?)</track>")
    private val LOCATION = Regex("(?s)<location>(.*?)</location>")
    private val TITLE = Regex("(?s)<title>(.*?)</title>")
    private val CREATOR = Regex("(?s)<creator>(.*?)</creator>")
    private val DURATION = Regex("<duration>\\s*(\\d+)\\s*</duration>")
}
