package io.github.asterlywin.navora.core.model

/**
 * "Go to album / artist" from a track menu (the reference player audit §3-5): the
 * navigation target a track resolves to. Album identity is the library
 * grouping key (album title + album artist); artist identity is
 * [Track.artistDisplay], exactly how the Artists tab groups.
 */
sealed interface GoToTarget {
    data class Album(val title: String, val artist: String) : GoToTarget
    data class Artist(val name: String) : GoToTarget
}

/** Null when the track has no album tag — the menu item hides instead of dead-ending. */
fun goToAlbumTarget(track: Track): GoToTarget.Album? =
    track.album.trim().takeIf { it.isNotEmpty() }
        ?.let { GoToTarget.Album(title = track.album, artist = track.albumArtist) }

/** Null when the track has no artist tag. */
fun goToArtistTarget(track: Track): GoToTarget.Artist? =
    track.artistDisplay.trim().takeIf { it.isNotEmpty() }
        ?.let { GoToTarget.Artist(name = track.artistDisplay) }

/**
 * Host navigation callbacks for the track menu's go-to items. Screens
 * that cannot navigate themselves (playlists) receive these from the
 * host, which switches to the library and hands it the [GoToTarget];
 * a null holder hides the items.
 */
class GoToCallbacks(
    val onGoToAlbum: (Track) -> Unit,
    val onGoToArtist: (Track) -> Unit,
)
