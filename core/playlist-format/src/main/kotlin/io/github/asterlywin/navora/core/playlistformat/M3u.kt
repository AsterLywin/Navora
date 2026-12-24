package io.github.asterlywin.navora.core.playlistformat

import io.github.asterlywin.navora.core.model.Track

/** One entry read from a playlist file, before it is matched against the library. */
data class M3uEntry(
    val location: String,
    val title: String? = null,
    val artist: String? = null,
    val durationSec: Long? = null,
)

data class M3uPlaylist(
    val name: String?,
    val entries: List<M3uEntry>,
)

/**
 * M3U/M3U8 reading (phase 1 import) and writing (used by export from phase 2).
 * Local-first: entries are file paths or content URIs; matching to library tracks is the
 * caller's job. Written for Navora; the EXTINF conventions follow the common practice
 * documented in Podium's transfer module (GPL-3.0, credited in NOTICE).
 */
object M3u {

    private const val MAX_ITEMS = 50_000

    fun looksLike(text: String, fileName: String?): Boolean =
        text.trimStart().startsWith("#EXTM3U", ignoreCase = true) ||
            fileName?.lowercase()?.let { it.endsWith(".m3u") || it.endsWith(".m3u8") } == true

    fun read(text: String): M3uPlaylist {
        var name: String? = null
        var pendingTitle: String? = null
        var pendingArtist: String? = null
        var pendingDuration: Long? = null
        val entries = ArrayList<M3uEntry>()

        fun flushPendingAsEntry() {
            // Two #EXTINF lines in a row: the first had no location and is dropped,
            // because a local player cannot play words alone.
            pendingTitle = null
            pendingArtist = null
            pendingDuration = null
        }

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim().trimStart('﻿')
            when {
                line.isEmpty() -> Unit
                line.startsWith("#PLAYLIST:", ignoreCase = true) ->
                    name = line.substringAfter(':').trim().ifEmpty { null }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    flushPendingAsEntry()
                    val body = line.substringAfter(':')
                    val comma = firstCommaOutsideQuotes(body)
                    val head = if (comma < 0) body else body.substring(0, comma)
                    val words = if (comma < 0) "" else body.substring(comma + 1).trim()
                    pendingDuration = head.trim().substringBefore(' ').toLongOrNull()
                        ?.takeIf { it > 0 }
                    val attrArtist = ATTR_ARTIST.find(head)?.groupValues?.get(1)
                    val attrTitle = ATTR_TITLE.find(head)?.groupValues?.get(1)
                    if (attrArtist != null || attrTitle != null) {
                        pendingArtist = attrArtist
                        pendingTitle = attrTitle
                    } else if (words.isNotEmpty()) {
                        val dash = words.indexOf(" - ")
                        if (dash > 0) {
                            pendingArtist = words.substring(0, dash).trim()
                            pendingTitle = words.substring(dash + 3).trim()
                        } else {
                            pendingTitle = words
                        }
                    }
                }
                line.startsWith("#") -> Unit
                else -> {
                    entries += M3uEntry(
                        location = line,
                        title = pendingTitle,
                        artist = pendingArtist,
                        durationSec = pendingDuration,
                    )
                    flushPendingAsEntry()
                    if (entries.size >= MAX_ITEMS) break
                }
            }
        }
        return M3uPlaylist(name = name, entries = entries)
    }

    fun write(name: String, tracks: List<Track>, locationOf: (Track) -> String?): String =
        buildString {
            append("#EXTM3U\n")
            append("#PLAYLIST:").append(oneLine(name)).append('\n')
            for (t in tracks) {
                val location = locationOf(t) ?: continue
                val seconds = if (t.durationMs > 0) t.durationMs / 1000 else -1
                val words = listOf(t.artistDisplay, t.title)
                    .map { oneLine(it) }
                    .filter { it.isNotEmpty() }
                    .joinToString(" - ")
                append("#EXTINF:").append(seconds).append(',').append(words).append('\n')
                append(oneLine(location)).append('\n')
            }
        }

    private fun oneLine(s: String): String = s.replace('\n', ' ').replace('\r', ' ').trim()

    private fun firstCommaOutsideQuotes(s: String): Int {
        var quoted = false
        for ((i, c) in s.withIndex()) {
            if (c == '"') quoted = !quoted
            if (c == ',' && !quoted) return i
        }
        return -1
    }

    private val ATTR_ARTIST = Regex("""artist="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val ATTR_TITLE = Regex("""title="([^"]+)"""", RegexOption.IGNORE_CASE)
}
