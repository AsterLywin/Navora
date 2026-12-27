package io.github.asterlywin.navora.core.model

/** Where a track came from. Phase 1: the device media store or a file opened from outside. */
enum class TrackSource {
    MEDIASTORE,
    EXTERNAL,
    SAF,
    /** SMB/WebDAV/FTP file; [Track.uri] is a navora-net:// locator, never a credential. */
    NETWORK,
    /** Internet radio / stream URL. */
    RADIO,
}

/** Reference-player library layouts (audit appendix 2 §3-6): rows, cards, thumbnails grid. */
enum class LibraryLayout { ROWS, CARDS, THUMBNAILS }

/**
 * Every library sort order. The first eight are the phase 2 set; the rest
 * were added for the reference player parity (audit §4-1). Persisted by [name] everywhere
 * (settings map, smart-playlist rules), so old stored names keep parsing;
 * new entries are only ever appended, never renamed or reordered.
 */
enum class TrackSort {
    TITLE,
    ARTIST,
    ALBUM,
    YEAR,
    DURATION,
    DATE_ADDED,
    RATING,
    PLAY_COUNT,
    GENRE,
    ALBUM_ARTIST,
    FILE_NAME,
    FOLDER,
    LAST_PLAYED,
    SIZE,
    TRACK_NUMBER,
    /** File last-modified time ([Track.dateModifiedMs]); 0 = unknown, sorts last. */
    DATE_MODIFIED,
    /**
     * When the track was added to the playlist being sorted
     * ([Track.playlistAddedAtMs]); only meaningful inside a playlist,
     * 0 = unknown (pre-v6 membership), sorts last.
     */
    DATE_ADDED_TO_PLAYLIST,
}

/**
 * One song in the library. Pure Kotlin: [uri] and [artworkUri] are opaque strings here so the
 * shared core never depends on Android types (the Windows version reuses this model as-is).
 *
 * [rating] is 0 (unrated) to 5 stars; [playCount], [lastPlayedAtMs] and
 * [totalListenedMs] are the phase 2 play statistics. All survive rescans.
 */
data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String = artist,
    val genre: String? = null,
    val year: Int = 0,
    val durationMs: Long = 0L,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val uri: String,
    val artworkUri: String? = null,
    val folderPath: String = "",
    val dateAddedSec: Long = 0L,
    val sizeBytes: Long = 0L,
    val mimeType: String? = null,
    val source: TrackSource = TrackSource.MEDIASTORE,
    val isFavorite: Boolean = false,
    val rating: Int = 0,
    val playCount: Int = 0,
    val lastPlayedAtMs: Long = 0L,
    val totalListenedMs: Long = 0L,
    /** ReplayGain values read from the file's tags, in dB. Null when the tag is absent. */
    val replayGainTrackDb: Float? = null,
    val replayGainAlbumDb: Float? = null,
    val replayGainTrackPeak: Float? = null,
    val replayGainAlbumPeak: Float? = null,
    /** CUE segment inside [uri]; end 0 means to the end of the file. */
    val cueStartMs: Long = 0L,
    val cueEndMs: Long = 0L,
    /** SAF tree URI this track was scanned from (empty for other sources). */
    val sourceRoot: String = "",
    /** Sidecar .lrc/.txt next to the audio file, when one was found. */
    val lyricsUri: String? = null,
    /**
     * Real file name with extension (MediaStore DISPLAY_NAME, SAF/network
     * document name). Empty when the source never knew it (radio, old rows
     * before the v6 rescan) — file-name sort then falls back to the URI.
     */
    val fileName: String = "",
    /** File last-modified time in ms (MediaStore DATE_MODIFIED, SAF/network
     *  document lastModified); 0 = unknown. */
    val dateModifiedMs: Long = 0L,
    /**
     * Playlist membership timestamp, stamped only on tracks read through a
     * playlist (repository playlist queries); 0 everywhere else and for
     * memberships created before Room v6. Never persisted on the track row.
     */
    val playlistAddedAtMs: Long = 0L,
) {
    val artistDisplay: String get() = artist.ifBlank { albumArtist }
}

/** An album as grouped from tracks (grouping key: album + album artist). */
data class Album(
    val title: String,
    val artist: String,
    val year: Int,
    val trackCount: Int,
    val artworkUri: String?,
    val trackIds: List<Long>,
)

/** An artist as grouped from tracks. */
data class Artist(
    val name: String,
    val trackCount: Int,
    val albumCount: Int,
    val trackIds: List<Long>,
)

/** A genre as grouped from tracks. Blank [name] means "no genre tag". */
data class Genre(
    val name: String,
    val trackCount: Int,
    val artworkUri: String?,
    val trackIds: List<Long>,
)

/** A release year as grouped from tracks. [year] 0 means "no year tag". */
data class YearGroup(
    val year: Int,
    val trackCount: Int,
    val artworkUri: String?,
    val trackIds: List<Long>,
)

/** A folder as grouped from tracks. Blank [path] means the storage root. */
data class FolderGroup(
    val path: String,
    val trackCount: Int,
    val artworkUri: String?,
    val trackIds: List<Long>,
)

enum class PlaylistKind { MANUAL, SMART }

/** Fields a smart-playlist condition can test. */
enum class SmartField {
    TITLE, ARTIST, ALBUM, GENRE, FOLDER,
    YEAR, DURATION_SEC, RATING, PLAY_COUNT, DATE_ADDED_SEC, LAST_PLAYED_DAYS_AGO,
    FAVORITE,
}

enum class SmartOperator {
    CONTAINS, EQUALS, NOT_EQUALS,
    GREATER_THAN, LESS_THAN, AT_LEAST, AT_MOST,
    IS_TRUE, IS_FALSE,
}

enum class SmartMatch { ALL, ANY }

/** One rule of a smart playlist. [value] is text for text fields, a number otherwise. */
data class SmartCondition(
    val field: SmartField,
    val operator: SmartOperator,
    val value: String = "",
)

/**
 * The full rule set of a smart playlist: conditions combined with [match],
 * then sorted, then capped at [limit] (0 = no cap).
 */
data class SmartPlaylistRules(
    val conditions: List<SmartCondition> = emptyList(),
    val match: SmartMatch = SmartMatch.ALL,
    val sort: TrackSort = TrackSort.TITLE,
    val ascending: Boolean = true,
    val limit: Int = 0,
)

data class Playlist(
    val id: Long,
    val name: String,
    val createdAtMs: Long,
    /** Last content/name change (W7 playlist manager sort); 0 = unknown (pre-W7 rows). */
    val modifiedAtMs: Long = 0L,
    val trackCount: Int = 0,
    val kind: PlaylistKind = PlaylistKind.MANUAL,
    /** Smart playlists refresh themselves when the library changes (unless turned off). */
    val autoUpdate: Boolean = true,
    val rules: SmartPlaylistRules? = null,
    /** Reference-player playlist group (folder) name; null/blank = ungrouped. */
    val groupName: String? = null,
    /**
     * Per-playlist resume point (the reference player Resume/Restart): the track that was
     * playing from this playlist, its index in the playlist order and the
     * position inside it. [resumeTrackId] null or [resumeIndex] negative
     * means no resume point.
     */
    val resumeTrackId: Long? = null,
    val resumePositionMs: Long = 0L,
    val resumeIndex: Int = -1,
    /** Per-playlist shuffle (v7): playing this playlist shuffles it. */
    val shuffle: Boolean = false,
) {
    val isSmart: Boolean get() = kind == PlaylistKind.SMART

    /** Normalized group name: blank reads as ungrouped everywhere. */
    val group: String? get() = groupName?.trim()?.takeIf { it.isNotEmpty() }

    val hasResume: Boolean get() = resumeTrackId != null && resumeIndex >= 0
}

/**
 * A resume point inside a track. The automatic bookmark (one per track,
 * refreshed while playing) is what long audiobooks return to; manual
 * bookmarks are as many as the user drops.
 */
/** W7 playlist-manager sort orders (audit §3-7: displayed text / creation / modified). */
enum class PlaylistManagerSort { NAME, CREATED, MODIFIED }

/** Pure manager ordering; modified falls back to creation for pre-W7 rows. */
fun sortPlaylistsForManager(
    playlists: List<Playlist>,
    sort: PlaylistManagerSort,
): List<Playlist> = when (sort) {
    PlaylistManagerSort.NAME -> {
        val collator = NaturalText.collator(java.util.Locale.getDefault())
        playlists.sortedWith(
            Comparator<Playlist> { a, b ->
                NaturalText.compare(
                    NaturalText.sortKey(a.name),
                    NaturalText.sortKey(b.name),
                    collator,
                )
            }.thenBy { it.id },
        )
    }
    PlaylistManagerSort.CREATED ->
        playlists.sortedWith(compareByDescending<Playlist> { it.createdAtMs }.thenBy { it.id })
    PlaylistManagerSort.MODIFIED -> playlists.sortedWith(
        compareByDescending<Playlist> { maxOf(it.modifiedAtMs, it.createdAtMs) }
            .thenBy { it.id },
    )
}

/** File-browser sort orders (audit §3-10 displayed text / last modified, plus size). */
enum class FileBrowserSort { NAME, MODIFIED, SIZE }

data class Bookmark(
    val id: Long,
    val trackId: Long,
    val positionMs: Long,
    val label: String = "",
    val createdAtMs: Long = 0L,
    val isAuto: Boolean = false,
)
