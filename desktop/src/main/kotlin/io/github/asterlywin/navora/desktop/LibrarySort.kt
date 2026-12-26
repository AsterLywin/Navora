package io.github.asterlywin.navora.desktop

import io.github.asterlywin.navora.core.lyrics.LrcParser
import io.github.asterlywin.navora.core.lyrics.LyricsDocument
import io.github.asterlywin.navora.core.model.Track
import java.io.File

/** Library table columns (header click sorts; click again reverses). */
enum class LibraryColumn { FAVORITE, TITLE, ARTIST, ALBUM, DURATION, RATING, FORMAT }

object LibrarySort {

    /**
     * Stable column sort. Text keys are lowercased once per track
     * (decorate-sort), unknown duration/rating sort last in both
     * directions so "--:--" rows never jump to the top.
     */
    fun sort(tracks: List<Track>, column: LibraryColumn, ascending: Boolean): List<Track> {
        val decorated = tracks.map { track ->
            val key: Comparable<*> = when (column) {
                LibraryColumn.FAVORITE -> if (track.isFavorite) 0 else 1
                LibraryColumn.TITLE -> track.title.lowercase()
                LibraryColumn.ARTIST -> track.artistDisplay.lowercase()
                LibraryColumn.ALBUM -> track.album.lowercase()
                LibraryColumn.DURATION -> track.durationMs
                LibraryColumn.RATING -> track.rating
                LibraryColumn.FORMAT -> Formats.extensionOfName(track.uri)
            }
            key to track
        }
        val comparator = Comparator<Pair<Comparable<*>, Track>> { a, b ->
            @Suppress("UNCHECKED_CAST")
            val cmp = (a.first as Comparable<Any>).compareTo(b.first as Any)
            if (cmp != 0) {
                cmp
            } else {
                a.second.title.lowercase().compareTo(b.second.title.lowercase())
            }
        }
        val sorted = decorated.sortedWith(comparator).map { it.second }
        if (ascending) return sorted
        // Descending keeps unknowns last for duration/rating.
        return when (column) {
            LibraryColumn.DURATION -> {
                val (known, unknown) = sorted.partition { it.durationMs > 0 }
                known.reversed() + unknown
            }
            LibraryColumn.RATING -> {
                val (known, unknown) = sorted.partition { it.rating > 0 }
                known.reversed() + unknown
            }
            else -> sorted.reversed()
        }
    }
}

/**
 * Desktop lyrics: sidecar .lrc/.txt next to the file first, then embedded
 * tag lyrics (USLT / Vorbis LYRICS / ©lyr), parsed by shared core:lyrics.
 * Online lookup stays Android-only (documented); no network here.
 */
object DesktopLyrics {

    fun load(track: Track): LyricsDocument? {
        val sidecar = track.lyricsUri?.let { File(it) }
            ?: if (!Streams.isStreamUrl(track.uri)) {
                TagReader.sidecarLyrics(File(track.uri))
            } else {
                null
            }
        val text = when {
            sidecar != null && sidecar.isFile -> runCatching {
                sidecar.readText(Charsets.UTF_8).take(LrcParser.MAX_INPUT_CHARS)
            }.getOrNull()
            !Streams.isStreamUrl(track.uri) -> TagReader.read(File(track.uri)).lyrics
            else -> null
        } ?: return null
        if (text.isBlank()) return null
        val document = LrcParser.parse(text)
        return document.takeIf { it.lines.isNotEmpty() }
    }
}
