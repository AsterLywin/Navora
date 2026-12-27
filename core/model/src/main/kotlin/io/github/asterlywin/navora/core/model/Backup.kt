package io.github.asterlywin.navora.core.model

/**
 * Backup model (format v2; v1 files still restore). A track is referenced
 * by everything that can identify it again on a fresh install: its URI
 * first, then title/artist/album/duration (MediaStore ids change between
 * devices, the music itself does not).
 */
data class BackupTrackRef(
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val cueStartMs: Long = 0L,
) {
    companion object {
        fun of(track: Track): BackupTrackRef = BackupTrackRef(
            uri = track.uri,
            title = track.title,
            artist = track.artistDisplay,
            album = track.album,
            durationMs = track.durationMs,
            cueStartMs = track.cueStartMs,
        )
    }
}

/** Per-track user data: favorite, rating and play statistics. */
data class BackupTrackData(
    val ref: BackupTrackRef,
    val isFavorite: Boolean,
    val rating: Int,
    val playCount: Int,
    val lastPlayedAtMs: Long,
    val totalListenedMs: Long,
)

data class BackupPlaylist(
    val name: String,
    val createdAtMs: Long,
    val kind: PlaylistKind,
    val autoUpdate: Boolean,
    /** Encoded smart rules (SmartPlaylistEngine format), null for manual. */
    val rules: String?,
    val tracks: List<BackupTrackRef>,
    /** Last name/content change (manager modified sort); 0 in v1 files. */
    val modifiedAtMs: Long = 0L,
    /** Playlist group (folder) name; null = ungrouped / older backup. */
    val groupName: String? = null,
    /**
     * Per-playlist resume point. The track rides as a [BackupTrackRef]
     * (ids do not transfer between installs); [resumeIndex] is its index
     * in [tracks] order. Null ref / negative index = no resume point.
     */
    val resumeTrack: BackupTrackRef? = null,
    val resumePositionMs: Long = 0L,
    val resumeIndex: Int = -1,
    /** Per-playlist shuffle; false in older backups. */
    val shuffle: Boolean = false,
)

data class BackupBookmark(
    val ref: BackupTrackRef,
    val positionMs: Long,
    val label: String,
    val createdAtMs: Long,
    val isAuto: Boolean,
)

/**
 * One network source WITHOUT its password. Passwords live only in the
 * Android Keystore-backed credential store and are never written to a
 * backup in any form. [passwordRequired] only records that the source had
 * a saved password, so a restore can mark it as needing re-entry.
 * [kind] is the NetworkKind name (SMB/WEBDAV/FTP), kept as text so the
 * pure model does not depend on the network module.
 */
data class BackupNetworkSource(
    val id: String,
    val name: String,
    val kind: String,
    val host: String,
    val port: Int,
    val username: String,
    val basePath: String,
    val useTls: Boolean,
    val passwordRequired: Boolean = false,
)

/** One internet-radio station. [mimeType] carries a sniffed HLS type. */
data class BackupRadioStation(
    val id: String,
    val name: String,
    val url: String,
    val mimeType: String? = null,
)

/**
 * One installed file theme, by value (the settings-schema FileTheme shape).
 * Restoring installs it again under the same slug id, so the
 * activeFileThemeId in the restored settings resolves on a fresh install.
 * Colors are ARGB longs; [font] is the AppFont name.
 */
data class BackupFileTheme(
    val name: String,
    val author: String,
    val dark: Boolean,
    val background: Long,
    val card: Long,
    val border: Long,
    val text: Long,
    val textSecondary: Long,
    val accent: Long,
    val live: Long,
    val cornerRadiusDp: Int,
    val font: String,
    val textScalePercent: Int,
)

/**
 * The persistent playback queue. [originalPositions] is aligned with
 * [tracks] and keeps the pre-shuffle order; [repeat] is the RepeatMode
 * name. Tracks that cannot be matched on restore are skipped and
 * [currentIndex] is shifted onto the surviving items.
 */
data class BackupQueue(
    val tracks: List<BackupTrackRef>,
    val originalPositions: List<Int>,
    val currentIndex: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeat: String,
    val smartShuffle: Boolean,
    val suspended: Boolean,
)

/**
 * One home-screen widget configuration. Widget ids are assigned by the
 * launcher and do not transfer, so configs restore onto the widgets that
 * exist on the new install (in id order) and the first one also becomes
 * the default for widgets added later.
 */
data class BackupWidgetConfig(
    val style: String,
    val showArtwork: Boolean,
    val opacityPercent: Int,
    val showQueueInfo: Boolean,
    /** Custom colors (ARGB); 0 = theme/default, also in older backups. */
    val backgroundColorArgb: Int = 0,
    val textColorArgb: Int = 0,
    val accentColorArgb: Int = 0,
    /** Reference-player widget checkboxes; absent in older backups = off. */
    val emptyCover: Boolean = false,
    val autoColor: Boolean = false,
)

/**
 * A complete Navora backup. The v2 sections are nullable: null means the
 * file does not carry that section (a v1 backup, or a desktop export), so
 * a restore leaves the current data of that section untouched instead of
 * wiping it with an empty list. A non-null empty list means "carried, and
 * there were none" and does replace.
 *
 * Settings already carry gestures, per-tab sort/filter, DSP presets,
 * sleep-timer minutes, SAF root URIs and the active file-theme id. SAF
 * permission grants and Keystore passwords cannot transfer between
 * installs and are never in here; the UI says so.
 */
data class NavoraBackup(
    val createdAtMs: Long,
    val settings: Map<String, String>,
    val playlists: List<BackupPlaylist>,
    val trackData: List<BackupTrackData>,
    val bookmarks: List<BackupBookmark>,
    val networkSources: List<BackupNetworkSource>? = null,
    val radioStations: List<BackupRadioStation>? = null,
    val fileThemes: List<BackupFileTheme>? = null,
    val queue: BackupQueue? = null,
    val widgetConfigs: List<BackupWidgetConfig>? = null,
    /**
     * The proxy configuration (type/host/port/username/bypassLocal).
     * [ProxyConfig] has no password field by construction — the password
     * stays in the Keystore credential store and never rides a backup.
     * Null = not carried (v1 file, or a v2 file written before the proxy
     * section existed): a restore then leaves the current proxy alone.
     * A carried [ProxyType.NONE] config does replace (clears) it.
     */
    val proxy: ProxyConfig? = null,
)

/** What a restore did, for the user-facing report. */
data class RestoreReport(
    val playlistsRestored: Int,
    val playlistTracksRestored: Int,
    val playlistTracksSkipped: Int,
    val trackDataApplied: Int,
    val trackDataSkipped: Int,
    val bookmarksRestored: Int,
    val bookmarksSkipped: Int,
    val queueTracksRestored: Int = 0,
    val queueTracksSkipped: Int = 0,
    /** Merge mode: playlists folded into an existing same-identity one. */
    val playlistsMerged: Int = 0,
    /** Merge mode: bookmarks already present, not duplicated. */
    val bookmarksDuplicated: Int = 0,
)

/** One restorable section of a backup file (selective restore). */
enum class BackupSection {
    SETTINGS,
    PLAYLISTS,
    TRACK_DATA,
    BOOKMARKS,
    NETWORK_SOURCES,
    RADIO_STATIONS,
    FILE_THEMES,
    QUEUE,
    WIDGET_CONFIGS,
    PROXY,
}

/** How a restore treats data already on this install. */
enum class BackupRestoreMode {
    /** Carried sections replace current data (the original behaviour). */
    REPLACE,

    /**
     * Carried sections fold into current data: playlists/bookmarks/queue
     * dedupe by identity, track data keeps the better value of each side,
     * sources/stations/themes absent from the backup survive. Singleton
     * sections (settings, proxy, widgets) still apply their value.
     */
    MERGE,
}

/**
 * Selective restore choices. Sections absent from the file are never
 * applied even when listed here; [availableSections] is what the UI
 * offers. The default (all sections, replace) is the historic restore.
 */
data class BackupRestoreOptions(
    val sections: Set<BackupSection> = BackupSection.entries.toSet(),
    val mode: BackupRestoreMode = BackupRestoreMode.REPLACE,
) {
    fun includes(section: BackupSection): Boolean = section in sections

    val merge: Boolean get() = mode == BackupRestoreMode.MERGE

    companion object {
        /** Sections this backup actually carries, in display order. */
        fun availableSections(backup: NavoraBackup): List<BackupSection> =
            BackupSection.entries.filter { section ->
                when (section) {
                    BackupSection.SETTINGS -> backup.settings.isNotEmpty()
                    BackupSection.PLAYLISTS -> true
                    BackupSection.TRACK_DATA -> true
                    BackupSection.BOOKMARKS -> true
                    BackupSection.NETWORK_SOURCES -> backup.networkSources != null
                    BackupSection.RADIO_STATIONS -> backup.radioStations != null
                    BackupSection.FILE_THEMES -> backup.fileThemes != null
                    BackupSection.QUEUE -> backup.queue != null
                    BackupSection.WIDGET_CONFIGS -> backup.widgetConfigs != null
                    BackupSection.PROXY -> backup.proxy != null
                }
            }
    }
}
