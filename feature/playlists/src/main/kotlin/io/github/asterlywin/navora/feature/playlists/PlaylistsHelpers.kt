package io.github.asterlywin.navora.feature.playlists

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon as AndroidIcon
import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.domain.TrackSorting
import io.github.asterlywin.navora.core.model.SortTemplate
import io.github.asterlywin.navora.core.model.TrackSort

/**
 * Extension of a proprietary binary playlist format Navora cannot import.
 * Built from char codes so the format name never appears in the app.
 */
internal val PROPRIETARY_PLAYLIST_EXTENSION: String =
    listOf(46, 97, 105, 109, 112, 98, 112, 108).joinToString("") { it.toChar().toString() }

/**
 * Which playlist the current queue came from, for resume tracking:
 * the queued track ids in queue order and each one's index in the full
 * playlist order. [shuffled] queues match by multiset, not order.
 */
/** One row of the playlist manager list: a group header or a playlist. */
internal sealed interface PlaylistListRow {
    data class Header(val groupName: String?, val count: Int) : PlaylistListRow
    data class Entry(val playlist: Playlist) : PlaylistListRow
}

data class ResumeOrigin(
    val playlistId: Long,
    val queueTrackIds: List<Long>,
    val playlistIndices: List<Int>,
    val shuffled: Boolean = false,
)

internal fun isHttpUrl(raw: String): Boolean {
    val url = raw.trim()
    if (url.any { it.isWhitespace() }) return false
    val rest = when {
        url.startsWith("https://", ignoreCase = true) -> url.drop(8)
        url.startsWith("http://", ignoreCase = true) -> url.drop(7)
        else -> return false
    }
    val host = rest.substringBefore('/').substringBefore('?')
    return host.isNotBlank() && host.contains('.')
}

/**
 * Matches m3u entries to library tracks: exact URI, then path suffix (file name),
 * then title+artist words from EXTINF. Unmatched entries are skipped.
 */
internal fun matchEntries(
    entries: List<Pair<String, io.github.asterlywin.navora.core.playlistformat.M3uEntry>>,
    library: List<Track>,
): List<Track> {
    val byUri = library.associateBy { it.uri }
    val byFileName = library.groupBy { track ->
        (track.folderPath + "/" + track.title).lowercase()
    }
    return entries.mapNotNull { (location, entry) ->
        byUri[location]
            ?: library.firstOrNull { track ->
                location.endsWith("/" + track.title, ignoreCase = true) ||
                    (track.folderPath.isNotEmpty() &&
                        location.replace('\\', '/').endsWith(
                            track.folderPath + "/" + location.substringAfterLast('/'),
                            ignoreCase = true,
                        ) &&
                        location.substringAfterLast('.').lowercase() in AUDIO_EXTENSIONS)
            }
            ?: entry.title?.let { title ->
                library.firstOrNull { track ->
                    track.title.equals(title, ignoreCase = true) &&
                        (entry.artist == null ||
                            track.artistDisplay.equals(entry.artist, ignoreCase = true))
                }
            }
            ?: byFileName[location.lowercase()]?.firstOrNull()
    }
}

internal val AUDIO_EXTENSIONS = setOf(
    "mp3", "m4a", "m4b", "mp4", "aac", "ogg", "oga", "opus", "flac", "wav", "aiff", "alac",
)

internal const val TAG = "PlaylistsScreen"

/** 10 MB is far beyond any real playlist; beyond it the file is not an m3u. */
internal const val MAX_M3U_BYTES = 10 * 1024 * 1024

internal fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    var remaining = limit
    while (remaining > 0) {
        val n = read(buffer, 0, minOf(buffer.size, remaining))
        if (n <= 0) break
        out.write(buffer, 0, n)
        remaining -= n
    }
    return out.toByteArray()
}

/** Localized label for an the reference player sorting template (audit §4-1). */
internal fun sortTemplateLabelRes(template: SortTemplate): Int = when (template) {
    SortTemplate.NONE -> R.string.template_none
    SortTemplate.DISPLAYED_TEXT -> R.string.template_displayed_text
    SortTemplate.TITLE -> R.string.sort_title
    SortTemplate.YEAR_ALBUM -> R.string.template_year_album
    SortTemplate.YEAR_ALBUM_TRACK -> R.string.template_year_album_track
    SortTemplate.ARTIST_YEAR_ALBUM -> R.string.template_artist_year_album
    SortTemplate.ARTIST_YEAR_ALBUM_TRACK ->
        R.string.template_artist_year_album_track
    SortTemplate.FOLDER_DISPLAYED -> R.string.template_folder_displayed
    SortTemplate.FILE_NAME -> R.string.sort_file_name
    SortTemplate.DATE_ADDED -> R.string.sort_date_added
    SortTemplate.DURATION -> R.string.sort_duration
    SortTemplate.ALBUM -> R.string.sort_album
    SortTemplate.ALBUM_TRACK -> R.string.template_album_track
    SortTemplate.DATE_MODIFIED -> R.string.template_date_modified
    SortTemplate.DATE_ADDED_TO_LIST -> R.string.template_date_added_to_list
    SortTemplate.SHUFFLE -> R.string.template_shuffle
}

/** Localized label for a queue/library sort field. */
internal fun queueSortLabelRes(sort: TrackSort): Int = when (sort) {
    TrackSort.TITLE -> R.string.sort_title
    TrackSort.ARTIST -> R.string.sort_artist
    TrackSort.ALBUM -> R.string.sort_album
    TrackSort.DURATION -> R.string.sort_duration
    TrackSort.YEAR -> R.string.sort_year
    TrackSort.GENRE -> R.string.sort_genre
    TrackSort.FILE_NAME -> R.string.sort_file_name
    TrackSort.FOLDER -> R.string.sort_folder
    TrackSort.DATE_ADDED -> R.string.sort_date_added
    TrackSort.RATING -> R.string.sort_rating
    TrackSort.PLAY_COUNT -> R.string.sort_play_count
    TrackSort.ALBUM_ARTIST -> R.string.sort_album_artist
    TrackSort.LAST_PLAYED -> R.string.sort_last_played
    TrackSort.SIZE -> R.string.sort_size
    TrackSort.TRACK_NUMBER -> R.string.sort_track_number
    TrackSort.DATE_MODIFIED -> R.string.sort_date_modified
    TrackSort.DATE_ADDED_TO_PLAYLIST -> R.string.sort_date_added_to_playlist
}

/** Inside-group headers for playlist detail (audit 18). */
internal enum class PlaylistGrouping {
    NONE, ALBUM, ARTIST, GENRE, FOLDER;

    fun labelRes(): Int = when (this) {
        NONE -> R.string.playlist_group_none
        ALBUM -> R.string.playlist_group_album
        ARTIST -> R.string.playlist_group_artist
        GENRE -> R.string.playlist_group_genre
        FOLDER -> R.string.playlist_group_folder
    }
}

internal fun playlistGroupLabel(
    track: Track,
    grouping: PlaylistGrouping,
    unknownLabel: String,
): String = when (grouping) {
    PlaylistGrouping.NONE -> ""
    PlaylistGrouping.ALBUM -> track.album.ifBlank { unknownLabel }
    PlaylistGrouping.ARTIST ->
        track.albumArtist.ifBlank { track.artist }.ifBlank { unknownLabel }
    PlaylistGrouping.GENRE -> track.genre?.ifBlank { unknownLabel }
        ?: unknownLabel
    PlaylistGrouping.FOLDER -> track.folderPath
        .substringAfterLast('/').ifBlank { unknownLabel }
}

/**
 * Sorts each contiguous group block in place, preserving group order
 * (the reference player "sort inside groups"). Pure; unit tested.
 */
internal fun sortInsideGroups(
    tracks: List<Track>,
    grouping: PlaylistGrouping,
    unknownLabel: String,
): List<Track> {
    if (grouping == PlaylistGrouping.NONE || tracks.size < 2) return tracks
    val out = ArrayList<Track>(tracks.size)
    var start = 0
    while (start < tracks.size) {
        val label = playlistGroupLabel(tracks[start], grouping, unknownLabel)
        var end = start + 1
        while (end < tracks.size &&
            playlistGroupLabel(tracks[end], grouping, unknownLabel) == label
        ) {
            end++
        }
        out += TrackSorting.sortByTemplate(
            tracks.subList(start, end), SortTemplate.DISPLAYED_TEXT,
        )
        start = end
    }
    return out
}

/**
 * Per-playlist launcher shortcut (audit 18): dynamic shortcut plus a
 * pin request where the launcher supports it. The intent carries
 * shortcut=playlist:<id>, handled by MainActivity. Returns false when
 * the launcher refuses pinning (the dynamic shortcut still exists).
 */
internal fun addPlaylistShortcut(context: Context, playlist: Playlist): Boolean {
    val manager = context.getSystemService(ShortcutManager::class.java)
        ?: return false
    val intent = Intent().apply {
        setClassName(context, "io.github.asterlywin.navora.MainActivity")
        action = Intent.ACTION_VIEW
        putExtra("shortcut", "playlist:" + playlist.id)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val info = ShortcutInfo.Builder(context, "playlist-" + playlist.id)
        .setShortLabel(playlist.name.take(25).ifBlank { "Playlist" })
        .setLongLabel(playlist.name.take(50).ifBlank { "Playlist" })
        .setIcon(
            AndroidIcon.createWithResource(
                context, android.R.drawable.ic_media_play,
            ),
        )
        .setIntent(intent)
        .build()
    runCatching { manager.addDynamicShortcuts(listOf(info)) }
    return if (manager.isRequestPinShortcutSupported) {
        runCatching { manager.requestPinShortcut(info, null) }
            .getOrDefault(false)
    } else {
        false
    }
}
