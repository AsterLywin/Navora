package io.github.asterlywin.navora.desktop

import io.github.asterlywin.navora.core.model.BackupPlaylist
import io.github.asterlywin.navora.core.model.BackupTrackRef
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.model.PlaylistKind
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.playlistformat.M3u
import io.github.asterlywin.navora.core.playlistformat.M3uEntry
import io.github.asterlywin.navora.core.playlistformat.Xspf
import io.github.asterlywin.navora.core.settingsschema.BackupCodec
import io.github.asterlywin.navora.core.settingsschema.BackupResult
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.ThemeFileCodec
import io.github.asterlywin.navora.core.settingsschema.ThemeFileResult
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

/**
 * Desktop persistence. Settings, backup and theme files use the exact shared
 * Android formats ([BackupCodec], [ThemeFileCodec], m3u/xspf), so a file
 * exported on the phone imports here and back. Writes are atomic
 * (temp file + replace); corrupt input is refused, never half-applied.
 */
class DesktopStore(val baseDir: File = defaultBaseDir()) {

    private val settingsFile = File(baseDir, "settings.navora.json")
    private val stateFile = File(baseDir, "desktop-state.properties")
    private val playlistsDir = File(baseDir, "playlists")
    private val themesDir = File(baseDir, "themes")

    init {
        baseDir.mkdirs(); playlistsDir.mkdirs(); themesDir.mkdirs()
    }

    // ---- settings (shared Android settings-file format) ----

    fun loadSettings(): NavoraSettings {
        val text = readBounded(settingsFile) ?: return NavoraSettings()
        return when (val result = BackupCodec.decodeSettings(text)) {
            is BackupResult.Ok -> result.value
            is BackupResult.Failed -> NavoraSettings()
        }
    }

    fun saveSettings(settings: NavoraSettings) {
        writeAtomic(settingsFile, BackupCodec.encodeSettings(settings))
    }

    fun exportSettings(target: File, settings: NavoraSettings) =
        writeAtomic(target, BackupCodec.encodeSettings(settings))

    fun importSettings(source: File): BackupResult<NavoraSettings> {
        val text = readBounded(source)
            ?: return BackupResult.Failed(
                io.github.asterlywin.navora.core.settingsschema.BackupError.CORRUPT,
            )
        return BackupCodec.decodeSettings(text)
    }

    // ---- full backup (shared Android backup format) ----

    fun exportBackup(target: File, settings: NavoraSettings, playlists: List<DesktopPlaylist>) {
        val backup = NavoraBackup(
            createdAtMs = System.currentTimeMillis(),
            settings = settings.toMap(),
            playlists = playlists.map { playlist ->
                BackupPlaylist(
                    name = playlist.name,
                    createdAtMs = playlist.createdAtMs,
                    kind = PlaylistKind.MANUAL,
                    autoUpdate = false,
                    rules = null,
                    tracks = playlist.tracks.map { BackupTrackRef.of(it) },
                )
            },
            trackData = emptyList(),
            bookmarks = emptyList(),
        )
        writeAtomic(target, BackupCodec.encodeBackup(backup))
    }

    fun importBackup(source: File): BackupResult<NavoraBackup> {
        val text = readBounded(source)
            ?: return BackupResult.Failed(
                io.github.asterlywin.navora.core.settingsschema.BackupError.CORRUPT,
            )
        return BackupCodec.decodeBackup(text)
    }

    /**
     * Matches backup playlists against the desktop library: exact path first,
     * then normalized title/artist. Unmatched entries are skipped and counted
     * by the caller through the returned sizes.
     */
    fun restorePlaylists(backup: NavoraBackup, library: List<Track>): List<DesktopPlaylist> {
        val byPath = library.associateBy { it.uri.lowercase() }
        val byWords = library.groupBy {
            normalize(it.title) + "|" + normalize(it.artistDisplay)
        }
        return backup.playlists.map { playlist ->
            val tracks = playlist.tracks.mapNotNull { ref ->
                byPath[ref.uri.lowercase()]
                    ?: byWords[normalize(ref.title) + "|" + normalize(ref.artist)]
                        ?.firstOrNull()
            }
            DesktopPlaylist(playlist.name, playlist.createdAtMs, tracks)
        }
    }

    // ---- playlists on disk: plain m3u8 files the user can see ----

    fun loadPlaylists(library: List<Track>): List<DesktopPlaylist> {
        val files = playlistsDir.listFiles { f -> f.extension.lowercase() in setOf("m3u", "m3u8", "xspf") }
            ?: return emptyList()
        // One index for all playlists: resolveEntry used to linear-scan
        // the library per entry (50k entries x 100k tracks).
        val byPath = library.associateBy { it.uri.lowercase() }
        return files.sortedBy { it.name.lowercase() }.take(MAX_PLAYLIST_FILES)
            .mapNotNull { file ->
                runCatching { readPlaylistFile(file, library, byPath) }.getOrNull()
            }
    }

    fun savePlaylist(playlist: DesktopPlaylist) {
        val file = File(playlistsDir, safeFileName(playlist.name) + ".m3u8")
        writeAtomic(file, M3u.write(playlist.name, playlist.tracks) { it.uri })
    }

    fun deletePlaylist(name: String) {
        File(playlistsDir, safeFileName(name) + ".m3u8").delete()
        File(playlistsDir, safeFileName(name) + ".xspf").delete()
    }

    fun readPlaylistFile(file: File, library: List<Track>): DesktopPlaylist =
        readPlaylistFile(file, library, library.associateBy { it.uri.lowercase() })

    private fun readPlaylistFile(
        file: File,
        library: List<Track>,
        byPath: Map<String, Track>,
    ): DesktopPlaylist {
        val text = readBounded(file) ?: return DesktopPlaylist(file.nameWithoutExtension, 0L, emptyList())
        val parsed = if (Xspf.looksLike(text, file.name)) Xspf.read(text) else M3u.read(text)
        val tracks = parsed.entries.mapNotNull { resolveEntry(it, file.parentFile, byPath) }
        return DesktopPlaylist(
            name = parsed.name?.ifBlank { null } ?: file.nameWithoutExtension,
            createdAtMs = file.lastModified(),
            tracks = tracks,
        )
    }

    fun exportPlaylist(target: File, playlist: DesktopPlaylist) {
        val text = if (target.extension.lowercase() == "xspf") {
            Xspf.write(playlist.name, playlist.tracks) { it.uri }
        } else {
            M3u.write(playlist.name, playlist.tracks) { it.uri }
        }
        writeAtomic(target, text)
    }

    private fun resolveEntry(
        entry: M3uEntry,
        base: File?,
        byPath: Map<String, Track>,
    ): Track? {
        val location = entry.location.trim()
        if (location.isEmpty() || location.contains('\u0000')) return null
        // Remote entries become radio tracks (streamed on play, never
        // fetched during import).
        if (Streams.isStreamUrl(location)) {
            return Track(
                id = LibraryScanner.stableId("radio:$location"),
                title = entry.title?.ifBlank { null } ?: location,
                artist = entry.artist ?: "",
                album = "",
                uri = location,
                mimeType = Formats.extensionOfName(location).ifBlank { "mp3" },
                source = io.github.asterlywin.navora.core.model.TrackSource.RADIO,
            )
        }
        val candidate = runCatching {
            val raw = File(location.removePrefix("file://"))
            val resolved = if (raw.isAbsolute) raw else File(base, raw.path)
            resolved.canonicalFile
        }.getOrNull() ?: return null
        byPath[candidate.path.lowercase()]?.let { return it }
        if (!candidate.isFile) return null
        if (Formats.extensionOf(candidate) !in Formats.libraryExtensions) return null
        // trackOf once: the title fallback used to re-read the file's tags.
        val scanned = LibraryScanner.trackOf(candidate)
        return scanned.copy(
            title = entry.title?.ifBlank { null } ?: scanned.title,
            artist = entry.artist ?: "",
            durationMs = (entry.durationSec ?: 0L).coerceIn(0L, 7L * 24 * 3600) * 1000,
        )
    }

    // ---- file themes (shared Android theme format) ----

    fun importTheme(source: File): ThemeFileResult {
        val text = readBounded(source, ThemeFileCodec.MAX_BYTES)
            ?: return ThemeFileResult.Failed(
                io.github.asterlywin.navora.core.settingsschema.ThemeFileError.CORRUPT,
            )
        val result = ThemeFileCodec.decode(text)
        if (result is ThemeFileResult.Ok) {
            writeAtomic(File(themesDir, result.theme.id + ".json"), ThemeFileCodec.encode(result.theme))
        }
        return result
    }

    fun loadTheme(id: String): FileTheme? {
        val safe = FileTheme.slug(id)
        val text = readBounded(File(themesDir, safe + ".json"), ThemeFileCodec.MAX_BYTES)
            ?: return null
        return (ThemeFileCodec.decode(text) as? ThemeFileResult.Ok)?.theme
    }

    // ---- desktop-only state: library roots + queue resume ----

    data class DesktopState(
        val roots: List<String> = emptyList(),
        val queuePaths: List<String> = emptyList(),
        val queueIndex: Int = -1,
        val queuePositionMs: Long = 0L,
        val volumePercent: Int = 80,
        val closeToTray: Boolean = false,
    )

    fun loadState(): DesktopState {
        if (!stateFile.isFile || stateFile.length() > MAX_STATE_BYTES) {
            return DesktopState()
        }
        val props = Properties()
        runCatching { stateFile.inputStream().use { props.load(it) } }
            .getOrElse { return DesktopState() }
        fun list(key: String, cap: Int): List<String> =
            props.getProperty(key)?.split('\n')?.asSequence()
                ?.map { it.take(8_192) }?.filter { it.isNotBlank() }
                ?.take(cap)?.toList() ?: emptyList()
        return DesktopState(
            roots = list("roots", 64),
            queuePaths = list("queue", 100_000),
            queueIndex = props.getProperty("queueIndex")?.toIntOrNull() ?: -1,
            queuePositionMs = (props.getProperty("queuePositionMs")?.toLongOrNull() ?: 0L)
                .coerceAtLeast(0L),
            volumePercent = (props.getProperty("volume")?.toIntOrNull() ?: 80).coerceIn(0, 100),
            closeToTray = props.getProperty("closeToTray") == "true",
        )
    }

    fun saveState(state: DesktopState) {
        val props = Properties()
        props.setProperty("roots", state.roots.joinToString("\n"))
        props.setProperty("queue", state.queuePaths.joinToString("\n"))
        props.setProperty("queueIndex", state.queueIndex.toString())
        props.setProperty("queuePositionMs", state.queuePositionMs.toString())
        props.setProperty("volume", state.volumePercent.coerceIn(0, 100).toString())
        props.setProperty("closeToTray", state.closeToTray.toString())
        val tmp = File.createTempFile(stateFile.name + ".", ".tmp", baseDir)
        try {
            tmp.outputStream().use { props.store(it, "Navora desktop state") }
            moveAtomic(tmp, stateFile)
        } finally {
            tmp.delete()
        }
    }

    // ---- favorites / rating (persisted per track uri) ----

    data class TrackData(val favorite: Boolean = false, val rating: Int = 0)

    private val trackDataFile = File(baseDir, "track-data.tsv")
    private val stationsFile = File(baseDir, "radio-stations.tsv")

    /**
     * uri -> favorite/rating. TSV with Base64 uri so any path survives;
     * bounded and corrupt lines are skipped, never fatal.
     */
    fun loadTrackData(): Map<String, TrackData> {
        val text = readBounded(trackDataFile, MAX_STATE_BYTES.toInt()) ?: return emptyMap()
        val result = HashMap<String, TrackData>()
        for (line in text.lineSequence()) {
            val parts = line.split('\t')
            if (parts.size != 3) continue
            val uri = runCatching {
                String(
                    java.util.Base64.getUrlDecoder().decode(parts[0]),
                    Charsets.UTF_8,
                )
            }.getOrNull() ?: continue
            result[uri] = TrackData(
                favorite = parts[1] == "1",
                rating = (parts[2].toIntOrNull() ?: 0).coerceIn(0, 5),
            )
            if (result.size >= 200_000) break
        }
        return result
    }

    fun saveTrackData(data: Map<String, TrackData>) {
        val encoder = java.util.Base64.getUrlEncoder().withoutPadding()
        val text = data.entries
            .filter { it.value.favorite || it.value.rating > 0 }
            .joinToString("\n") { (uri, value) ->
                encoder.encodeToString(uri.toByteArray(Charsets.UTF_8)) +
                    "\t" + (if (value.favorite) "1" else "0") +
                    "\t" + value.rating.coerceIn(0, 5)
            }
        writeAtomic(trackDataFile, text)
    }

    /** Applies persisted favorite/rating onto scanned tracks. */
    fun applyTrackData(tracks: List<Track>): List<Track> {
        val data = loadTrackData()
        if (data.isEmpty()) return tracks
        return tracks.map { track ->
            data[track.uri]?.let {
                track.copy(isFavorite = it.favorite, rating = it.rating)
            } ?: track
        }
    }

    // ---- radio stations ----

    fun loadStations(): List<RadioStation> {
        val text = readBounded(stationsFile, 1024 * 1024) ?: return emptyList()
        return text.lineSequence().mapNotNull { line ->
            val parts = line.split('\t', limit = 2)
            if (parts.size != 2) return@mapNotNull null
            val url = parts[1].trim()
            if (!Streams.isStreamUrl(url)) return@mapNotNull null
            RadioStation(parts[0].take(200), url.take(4096))
        }.take(1000).toList()
    }

    fun saveStations(stations: List<RadioStation>) {
        writeAtomic(
            stationsFile,
            stations.take(1000).joinToString("\n") {
                it.name.replace('\t', ' ').replace('\n', ' ') + "\t" + it.url
            },
        )
    }

    companion object {
        const val MAX_IMPORT_BYTES = 25 * 1024 * 1024
        private const val MAX_PLAYLIST_FILES = 1_000
        private const val MAX_STATE_BYTES = 16L * 1024 * 1024

        fun defaultBaseDir(): File {
            val os = System.getProperty("os.name", "").lowercase()
            return if (os.contains("win")) {
                val appData = System.getenv("APPDATA")
                if (!appData.isNullOrBlank()) File(appData, "Navora")
                else File(System.getProperty("user.home"), ".navora")
            } else {
                File(System.getProperty("user.home"), ".navora")
            }
        }

        fun safeFileName(name: String): String {
            val cleaned = name.map { c ->
                if (c.isLetterOrDigit() || c in " -_.") c else '-'
            }.joinToString("").trim().trim('.').take(80).trim().trim('.').trim()
            val base = cleaned.ifEmpty { "playlist" }
            // Windows reserved device names cannot be created as files.
            return if (base.uppercase() in WINDOWS_RESERVED) "$base-playlist" else base
        }

        private val WINDOWS_RESERVED = setOf(
            "CON", "PRN", "AUX", "NUL",
            "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
        )

        private fun normalize(text: String): String = text.lowercase()
            .replace('ي', 'ی').replace('ك', 'ک')
            .replace(Regex("\\s+"), " ").trim()
    }

    private fun readBounded(file: File, maxBytes: Int = MAX_IMPORT_BYTES): String? {
        if (!file.isFile) return null
        // Streamed with the cap enforced while reading: length-then-readText
        // trusted a length that could grow between check and read.
        return runCatching {
            file.inputStream().use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (out.size() + read > maxBytes) return null
                    out.write(buffer, 0, read)
                }
                out.toByteArray().decodeToString()
            }
        }.getOrNull()
    }

    private fun writeAtomic(target: File, text: String) {
        target.parentFile?.mkdirs()
        // Unique temp name: a fixed ".tmp" raced concurrent saves of the
        // same file into each other's half-written content.
        val tmp = File.createTempFile(target.name + ".", ".tmp", target.parentFile)
        try {
            java.io.FileOutputStream(tmp).use { out ->
                out.write(text.encodeToByteArray())
                out.channel.force(true)
            }
            moveAtomic(tmp, target)
        } finally {
            tmp.delete()
        }
    }

    private fun moveAtomic(tmp: File, target: File) {
        runCatching {
            Files.move(
                tmp.toPath(), target.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
            )
        }.getOrElse {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}

data class DesktopPlaylist(
    val name: String,
    val createdAtMs: Long,
    val tracks: List<Track>,
)
