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
        return files.sortedBy { it.name.lowercase() }.mapNotNull { file ->
            runCatching { readPlaylistFile(file, library) }.getOrNull()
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

    fun readPlaylistFile(file: File, library: List<Track>): DesktopPlaylist {
        val text = readBounded(file) ?: return DesktopPlaylist(file.nameWithoutExtension, 0L, emptyList())
        val parsed = if (Xspf.looksLike(text, file.name)) Xspf.read(text) else M3u.read(text)
        val tracks = parsed.entries.mapNotNull { resolveEntry(it, file.parentFile, library) }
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

    private fun resolveEntry(entry: M3uEntry, base: File?, library: List<Track>): Track? {
        val location = entry.location.trim()
        if (location.isEmpty() || location.contains('\u0000')) return null
        // Remote entries are not desktop-library tracks; never fetch them here.
        if (location.startsWith("http://", true) || location.startsWith("https://", true)) {
            return null
        }
        val candidate = runCatching {
            val raw = File(location.removePrefix("file://"))
            val resolved = if (raw.isAbsolute) raw else File(base, raw.path)
            resolved.canonicalFile
        }.getOrNull() ?: return null
        library.firstOrNull { it.uri.equals(candidate.path, ignoreCase = true) }
            ?.let { return it }
        if (!candidate.isFile) return null
        if (Formats.extensionOf(candidate) !in Formats.libraryExtensions) return null
        return LibraryScanner.trackOf(candidate).copy(
            title = entry.title?.ifBlank { null }
                ?: LibraryScanner.trackOf(candidate).title,
            artist = entry.artist ?: "",
            durationMs = (entry.durationSec ?: 0L) * 1000,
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
    )

    fun loadState(): DesktopState {
        if (!stateFile.isFile) return DesktopState()
        val props = Properties()
        runCatching { stateFile.inputStream().use { props.load(it) } }
            .getOrElse { return DesktopState() }
        fun list(key: String): List<String> =
            props.getProperty(key)?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()
        return DesktopState(
            roots = list("roots"),
            queuePaths = list("queue"),
            queueIndex = props.getProperty("queueIndex")?.toIntOrNull() ?: -1,
            queuePositionMs = props.getProperty("queuePositionMs")?.toLongOrNull() ?: 0L,
            volumePercent = (props.getProperty("volume")?.toIntOrNull() ?: 80).coerceIn(0, 100),
        )
    }

    fun saveState(state: DesktopState) {
        val props = Properties()
        props.setProperty("roots", state.roots.joinToString("\n"))
        props.setProperty("queue", state.queuePaths.joinToString("\n"))
        props.setProperty("queueIndex", state.queueIndex.toString())
        props.setProperty("queuePositionMs", state.queuePositionMs.toString())
        props.setProperty("volume", state.volumePercent.coerceIn(0, 100).toString())
        val tmp = File(baseDir, stateFile.name + ".tmp")
        tmp.outputStream().use { props.store(it, "Navora desktop state") }
        moveAtomic(tmp, stateFile)
    }

    companion object {
        const val MAX_IMPORT_BYTES = 25 * 1024 * 1024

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
                if (c.isLetterOrDigit() || c in " -_") c else '-'
            }.joinToString("").trim().trim('.').take(80)
            return cleaned.ifEmpty { "playlist" }
        }

        private fun normalize(text: String): String = text.lowercase()
            .replace('ي', 'ی').replace('ك', 'ک')
            .replace(Regex("\\s+"), " ").trim()
    }

    private fun readBounded(file: File, maxBytes: Int = MAX_IMPORT_BYTES): String? {
        if (!file.isFile) return null
        val length = runCatching { file.length() }.getOrDefault(-1L)
        if (length < 0 || length > maxBytes) return null
        return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
    }

    private fun writeAtomic(target: File, text: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        moveAtomic(tmp, target)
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
