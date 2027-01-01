package io.github.asterlywin.navora.player.service

import io.github.asterlywin.navora.core.domain.LibraryGrouping
import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSort
import java.net.URLDecoder
import java.net.URLEncoder

/** One node of the Android Auto browse tree. */
data class AutoNode(
    val mediaId: String,
    val title: String,
    val subtitle: String = "",
    val artworkUri: String? = null,
    val isPlayable: Boolean = false,
    val isBrowsable: Boolean = false,
    /** MediaMetadata media type constant value, chosen by the service. */
    val kind: Kind = Kind.TRACK,
    val track: Track? = null,
) {
    enum class Kind { ROOT, SONGS, ALBUMS, ARTISTS, PLAYLISTS, FAVORITES, FOLDERS, ALBUM, ARTIST, PLAYLIST, FOLDER, TRACK }
}

/**
 * Android Auto browse tree over the library (phase 5): root categories,
 * albums/artists/playlists/favorites, and voice/text search. Pure logic over
 * lists so it is unit-testable; the service only maps nodes to MediaItems.
 * Unknown or stale ids return empty/null — a deleted track must never crash
 * the car UI.
 */
object AutoBrowse {

    const val ROOT_ID = "root"
    const val SONGS_ID = "songs"
    const val ALBUMS_ID = "albums"
    const val ARTISTS_ID = "artists"
    const val PLAYLISTS_ID = "playlists"
    const val FAVORITES_ID = "favorites"
    const val FOLDERS_ID = "folders"

    /** Category titles are supplied by the service from string resources. */
    data class Titles(
        val songs: String,
        val albums: String,
        val artists: String,
        val playlists: String,
        val favorites: String,
        val appName: String,
        val folders: String = "Folders",
    )

    /**
     * W5 Android Auto visibility. Library = songs/albums/artists/playlists.
     * Defaults preserve the pre-W5 tree (no folders category existed).
     */
    data class Visibility(
        val showLibrary: Boolean = true,
        val showFavorites: Boolean = true,
        val showFolders: Boolean = false,
    ) {
        /** Any category visible at all; all-off hides everything. */
        val anyVisible: Boolean get() = showLibrary || showFavorites || showFolders

        /**
         * Whether [track] may surface through search/item/playback
         * expansion (audit item 6). A track is reachable when any
         * visible category contains it: the library contains all,
         * favorites only favorites, folders every track that lives
         * in a folder. With all three off nothing is reachable, so
         * a cached/stale id cannot bypass the switches.
         */
        fun canSee(track: Track): Boolean =
            showLibrary ||
                (showFavorites && track.isFavorite) ||
                (showFolders && track.folderPath.isNotBlank())
    }

    /** Controllers that are the Android Auto surface itself. */
    private val AUTO_CONTROLLER_PACKAGES = setOf(
        "com.google.android.projection.gearhead",
    )

    /**
     * Playback resumption after process death. An explicit play press
     * ([isForPlayback]: headset/Bluetooth/notification/system media
     * controls) always resumes the saved queue — the Auto category
     * switches govern browsing, not whether the user's own last queue
     * may play again. A display-only resumption request
     * ([isForPlayback] false, a surface asking what to show) from the
     * Auto surface still honours the switches: with every category
     * hidden the car must not surface the queue either. Other
     * surfaces (SystemUI's media controls) always may.
     */
    fun canResume(
        visibility: Visibility,
        isForPlayback: Boolean,
        controllerPackage: String?,
    ): Boolean = isForPlayback || visibility.anyVisible ||
        controllerPackage !in AUTO_CONTROLLER_PACKAGES

    /** True for ids this tree minted (vs an explicit external item). */
    fun isBrowseId(mediaId: String): Boolean =
        mediaId == ROOT_ID || mediaId == SONGS_ID || mediaId == ALBUMS_ID ||
            mediaId == ARTISTS_ID || mediaId == PLAYLISTS_ID ||
            mediaId == FAVORITES_ID || mediaId == FOLDERS_ID ||
            mediaId.startsWith("track:") || mediaId.startsWith("album:") ||
            mediaId.startsWith("artist:") || mediaId.startsWith("playlist:") ||
            mediaId.startsWith("folder:")

    fun root(titles: Titles): AutoNode = AutoNode(
        mediaId = ROOT_ID,
        title = titles.appName,
        isBrowsable = true,
        kind = AutoNode.Kind.ROOT,
    )

    /**
     * Children of [parentId]. [offset]/[limit] window the result BEFORE
     * nodes are built: Android Auto pages through e.g. Songs, and building
     * a node (subtitle join, artwork lookup) for every track in a 10k
     * library per page request is the browse lag.
     */
    fun children(
        parentId: String,
        tracks: List<Track>,
        playlists: List<Playlist>,
        playlistTracks: Map<Long, List<Track>>,
        titles: Titles,
        visibility: Visibility = Visibility(),
        offset: Int = 0,
        limit: Int = Int.MAX_VALUE,
    ): List<AutoNode> {
        fun <T> List<T>.window(): List<T> =
            drop(offset.coerceAtLeast(0)).take(limit.coerceAtLeast(0))
        return when {
        parentId == ROOT_ID -> buildList {
            if (visibility.showLibrary) {
                add(AutoNode(SONGS_ID, titles.songs, isBrowsable = true, kind = AutoNode.Kind.SONGS))
                add(AutoNode(ALBUMS_ID, titles.albums, isBrowsable = true, kind = AutoNode.Kind.ALBUMS))
                add(AutoNode(ARTISTS_ID, titles.artists, isBrowsable = true, kind = AutoNode.Kind.ARTISTS))
                add(
                    AutoNode(
                        PLAYLISTS_ID, titles.playlists,
                        isBrowsable = true, kind = AutoNode.Kind.PLAYLISTS,
                    ),
                )
            }
            if (visibility.showFavorites) {
                add(
                    AutoNode(
                        FAVORITES_ID, titles.favorites,
                        isBrowsable = true, kind = AutoNode.Kind.FAVORITES,
                    ),
                )
            }
            if (visibility.showFolders) {
                add(
                    AutoNode(
                        FOLDERS_ID, titles.folders,
                        isBrowsable = true, kind = AutoNode.Kind.FOLDERS,
                    ),
                )
            }
        }
        // A hidden category stays hidden even for a stale/cached id.
        parentId == SONGS_ID ->
            if (visibility.showLibrary) sorted(tracks).window().map { trackNode(it) } else emptyList()
        parentId == FAVORITES_ID ->
            if (visibility.showFavorites) {
                sorted(tracks.filter { it.isFavorite }).window().map { trackNode(it) }
            } else {
                emptyList()
            }
        parentId == FOLDERS_ID ->
            if (visibility.showFolders) {
                LibraryGrouping.folders(tracks).window().map { folder ->
                    AutoNode(
                        mediaId = folderId(folder.path),
                        title = folder.path.substringAfterLast('/').ifBlank { "/" },
                        subtitle = folder.path,
                        artworkUri = folder.artworkUri,
                        isBrowsable = true,
                        isPlayable = true,
                        kind = AutoNode.Kind.FOLDER,
                    )
                }
            } else {
                emptyList()
            }
        parentId == ALBUMS_ID && !visibility.showLibrary -> emptyList()
        parentId == ALBUMS_ID -> LibraryGrouping.albums(tracks).window().map { album ->
            AutoNode(
                mediaId = albumId(album.title, album.artist),
                title = album.title,
                subtitle = album.artist,
                artworkUri = album.artworkUri,
                isBrowsable = true,
                isPlayable = true,
                kind = AutoNode.Kind.ALBUM,
            )
        }
        parentId == ARTISTS_ID && !visibility.showLibrary -> emptyList()
        parentId == ARTISTS_ID -> {
            val artworkByArtist = HashMap<String, String?>()
            for (track in tracks) {
                if (track.artistDisplay !in artworkByArtist) {
                    artworkByArtist[track.artistDisplay] = track.artworkUri
                }
            }
            LibraryGrouping.artists(tracks).window().map { artist ->
            AutoNode(
                mediaId = artistId(artist.name),
                title = artist.name,
                artworkUri = artworkByArtist[artist.name],
                isBrowsable = true,
                isPlayable = true,
                kind = AutoNode.Kind.ARTIST,
            )
            }
        }
        parentId == PLAYLISTS_ID && !visibility.showLibrary -> emptyList()
        parentId == PLAYLISTS_ID -> playlists.window().map { playlist ->
            AutoNode(
                mediaId = playlistId(playlist.id),
                title = playlist.name,
                artworkUri = playlistTracks[playlist.id]
                    ?.firstOrNull { it.artworkUri != null }?.artworkUri,
                isBrowsable = true,
                isPlayable = true,
                kind = AutoNode.Kind.PLAYLIST,
            )
        }
        parentId.startsWith("folder:") -> {
            if (!visibility.showFolders) return emptyList()
            val path = decode(parentId.removePrefix("folder:")) ?: return emptyList()
            sorted(
                tracks.filter { it.folderPath.trim().trimEnd('/') == path },
            ).window().map { trackNode(it) }
        }
        parentId.startsWith("album:") -> {
            if (!visibility.showLibrary) return emptyList()
            val (title, artist) = decodePair(parentId.removePrefix("album:"))
                ?: return emptyList()
            LibraryGrouping.sortTracks(
                tracks.filter { it.album == title && it.albumArtist == artist },
                TrackSort.ALBUM,
            ).window().map { trackNode(it) }
        }
        parentId.startsWith("artist:") -> {
            if (!visibility.showLibrary) return emptyList()
            val name = decode(parentId.removePrefix("artist:")) ?: return emptyList()
            sorted(tracks.filter { it.artistDisplay == name }).window().map { trackNode(it) }
        }
        parentId.startsWith("playlist:") -> {
            if (!visibility.showLibrary) return emptyList()
            val id = parentId.removePrefix("playlist:").toLongOrNull() ?: return emptyList()
            playlistTracks[id].orEmpty().window().map { trackNode(it) }
        }
        else -> emptyList()
        }
    }

    fun item(
        mediaId: String,
        tracks: List<Track>,
        playlists: List<Playlist>,
        playlistTracks: Map<Long, List<Track>>,
        titles: Titles,
        visibility: Visibility = Visibility(),
    ): AutoNode? {
        if (mediaId == ROOT_ID) return root(titles)
        trackIdOf(mediaId)?.let { id ->
            val track = tracks.firstOrNull { it.id == id } ?: return null
            // A stale track id must not resolve past the switches.
            if (!visibility.canSee(track)) return null
            return trackNode(track)
        }
        // Category and container ids resolve through their parent listing —
        // only the one parent that can contain this id (building all five
        // listings grouped the whole library four times per item lookup).
        val parent = when {
            mediaId.startsWith("album:") -> ALBUMS_ID
            mediaId.startsWith("artist:") -> ARTISTS_ID
            mediaId.startsWith("playlist:") -> PLAYLISTS_ID
            mediaId.startsWith("folder:") -> FOLDERS_ID
            else -> ROOT_ID
        }
        return children(parent, tracks, playlists, playlistTracks, titles, visibility)
            .firstOrNull { it.mediaId == mediaId }
    }

    /**
     * Voice/text search: every word must appear in title/artist/album.
     * The pool is only what the visibility switches expose (audit
     * item 6): all-off searches nothing, favorites-only searches
     * favorites, and so on — voice must not bypass the tree.
     */
    fun search(
        query: String,
        tracks: List<Track>,
        visibility: Visibility = Visibility(),
    ): List<AutoNode> {
        val words = normalize(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty() || !visibility.anyVisible) return emptyList()
        return sorted(tracks.filter { track ->
            if (!visibility.canSee(track)) return@filter false
            // Field-wise match: no per-track haystack string is built.
            val fields = listOf(
                normalize(track.title),
                normalize(track.artistDisplay),
                normalize(track.album),
                normalize(track.genre.orEmpty()),
            )
            words.all { word -> fields.any { word in it } }
        }).take(100).map { trackNode(it) }
    }

    /**
     * Expand a played node into a queue: a track plays inside its album, a
     * container plays its children, a category plays everything in it.
     * Returns tracks + start index, or null when nothing playable remains.
     */
    fun expandForPlayback(
        mediaId: String,
        tracks: List<Track>,
        playlists: List<Playlist>,
        playlistTracks: Map<Long, List<Track>>,
        titles: Titles,
        visibility: Visibility = Visibility(),
    ): Pair<List<Track>, Int>? {
        trackIdOf(mediaId)?.let { id ->
            val track = tracks.firstOrNull { it.id == id } ?: return null
            // Playing a stale/hidden track id is gated exactly like
            // browsing it (audit item 6); the album context it would
            // expand into is filtered to visible tracks as well.
            if (!visibility.canSee(track)) return null
            val albumTracks = LibraryGrouping.sortTracks(
                tracks.filter {
                    it.album == track.album && it.albumArtist == track.albumArtist &&
                        visibility.canSee(it)
                },
                TrackSort.ALBUM,
            )
            val queue = albumTracks.ifEmpty { listOf(track) }
            val start = queue.indexOfFirst { it.id == id }.coerceAtLeast(0)
            return queue to start
        }
        val children = children(mediaId, tracks, playlists, playlistTracks, titles, visibility)
        val playable = children.mapNotNull { it.track }
        if (playable.isNotEmpty()) return playable to 0
        return null
    }

    fun trackIdOf(mediaId: String): Long? =
        if (mediaId.startsWith("track:")) {
            mediaId.removePrefix("track:").toLongOrNull()
        } else {
            null
        }

    private fun trackNode(track: Track): AutoNode = AutoNode(
        mediaId = "track:${track.id}",
        title = track.title,
        subtitle = listOf(track.artistDisplay, track.album)
            .filter { it.isNotBlank() }.joinToString(" • "),
        artworkUri = track.artworkUri,
        isPlayable = true,
        kind = AutoNode.Kind.TRACK,
        track = track,
    )

    private fun sorted(tracks: List<Track>): List<Track> =
        LibraryGrouping.sortTracks(tracks, TrackSort.TITLE)

    private fun albumId(title: String, artist: String): String =
        "album:${encode(title)}|${encode(artist)}"

    private fun artistId(name: String): String = "artist:${encode(name)}"

    private fun playlistId(id: Long): String = "playlist:$id"

    private fun folderId(path: String): String = "folder:${encode(path)}"

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun decode(value: String): String? =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrNull()

    private fun decodePair(value: String): Pair<String, String>? {
        val parts = value.split("|", limit = 2)
        if (parts.size != 2) return null
        val first = decode(parts[0]) ?: return null
        val second = decode(parts[1]) ?: return null
        return first to second
    }

    private val WHITESPACE = Regex("\\s+")

    private fun normalize(value: String): String = value.lowercase()
        .replace('ي', 'ی').replace('ك', 'ک')
        .replace(WHITESPACE, " ").trim()
}
