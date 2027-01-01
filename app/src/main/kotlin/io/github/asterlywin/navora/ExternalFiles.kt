package io.github.asterlywin.navora
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.core.playlistformat.M3u
import io.github.asterlywin.navora.core.playlistformat.Xspf
import io.github.asterlywin.navora.core.settingsschema.BackupCodec
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import io.github.asterlywin.navora.core.settingsschema.ReadyTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal val PLAYLIST_MIME_TYPES = setOf(
    "audio/x-mpegurl", "application/x-mpegurl", "audio/mpegurl",
    "application/vnd.apple.mpegurl", "application/xspf+xml",
)

/** True for m3u/m3u8/xspf by extension or provider MIME type. */
internal fun isPlaylistUri(context: Context, uri: Uri): Boolean {
    val name = uri.lastPathSegment?.substringAfterLast('/')?.lowercase()
        .orEmpty()
    if (name.endsWith(".m3u") || name.endsWith(".m3u8") ||
        name.endsWith(".xspf")
    ) {
        return true
    }
    val mime = runCatching { context.contentResolver.getType(uri) }
        .getOrNull()?.lowercase()?.substringBefore(';')?.trim()
    return mime in PLAYLIST_MIME_TYPES
}

/**
 * Imports a playlist file opened from outside: parses m3u/m3u8/xspf,
 * matches entries against the library (exact URI, then file name, then
 * title/artist), keeps http(s) entries as stream tracks, creates the
 * playlist and returns its tracks in file order. Null when unreadable or
 * nothing matched. IO only; the read is capped like other imports.
 */
internal suspend fun importExternalPlaylist(
    context: Context,
    uri: Uri,
    container: AppContainer,
): List<Track>? {
    val text = readCappedText(context, uri, MAX_EXTERNAL_PLAYLIST_BYTES)
        ?: return null
    val fileName = uri.lastPathSegment?.substringAfterLast('/')
    val parsed = if (Xspf.looksLike(text, fileName)) {
        Xspf.read(text)
    } else {
        M3u.read(text)
    }
    if (parsed.entries.isEmpty()) return null
    val library = container.repository.allTracksOnce()
    val byUri = library.associateBy { it.uri }
    val byFileName = library.filter { it.fileName.isNotBlank() }
        .groupBy { it.fileName.lowercase() }
    val tracks = mutableListOf<Track>()
    for (entry in parsed.entries) {
        val location = entry.location.trim()
        val matched = byUri[location]
            ?: byFileName[
                location.replace('\\', '/').substringAfterLast('/')
                    .lowercase(),
            ]?.firstOrNull()
            ?: entry.title?.let { title ->
                library.firstOrNull { track ->
                    track.title.equals(title, ignoreCase = true) &&
                        (entry.artist == null ||
                            track.artistDisplay.equals(
                                entry.artist,
                                ignoreCase = true,
                            ))
                }
            }
        when {
            matched != null -> tracks += matched
            location.startsWith("http://", ignoreCase = true) ||
                location.startsWith("https://", ignoreCase = true) -> {
                val stream = Track(
                    id = -(location.hashCode().toLong() and 0x7FFF_FFFFL) - 1,
                    title = entry.title?.takeIf { it.isNotBlank() }
                        ?: location.substringAfterLast('/'),
                    artist = entry.artist ?: "",
                    album = "",
                    durationMs = (entry.durationSec ?: 0L) * 1000L,
                    uri = location,
                    source = TrackSource.RADIO,
                )
                runCatching { container.repository.upsertExternal(stream) }
                    .onFailure {
                        Log.w(
                            "NavoraApp",
                            "External stream upsert failed: " +
                                it.javaClass.simpleName,
                        )
                    }
                tracks += stream
            }
            // Unmatched local path: the file is not in the library and a
            // content-URI playlist gives no base to resolve it against.
            else -> Unit
        }
    }
    if (tracks.isEmpty()) return null
    val name = parsed.name?.takeIf { it.isNotBlank() }
        ?: fileName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
        ?: "Playlist"
    val playlistId = container.repository.createPlaylist(name)
    container.repository.setPlaylistTracks(playlistId, tracks.map { it.id })
    return tracks
}

internal const val MAX_EXTERNAL_PLAYLIST_BYTES = 10 * 1024 * 1024

/** Builds a library track for a file opened from outside the app. */
internal fun externalTrack(context: Context, uri: Uri, container: AppContainer): Track? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
            ?: "Audio"
        val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: ""
        val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: ""
        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull() ?: 0L
        val tags = container.scanner.readReplayGainTags(uri)
        val fileTags = kotlinx.coroutines.runBlocking {
            container.tagEditor.readTags(uri)
        }
        // Embedded cover bytes -> downsampled cache file Coil can load.
        val artworkUri = fileTags?.artwork?.let { bytes ->
            writeArtworkCacheFile(context, bytes, uri.toString())
        }
        val documentName = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(
                    android.provider.OpenableColumns.DISPLAY_NAME,
                    android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0) to
                        if (cursor.isNull(1)) 0L else cursor.getLong(1)
                } else {
                    null
                }
            }
        }.getOrNull()
        Track(
            // Negative id: never collides with MediaStore ids, stable per URI.
            id = -(uri.toString().hashCode().toLong() and 0x7FFF_FFFFL) - 1,
            title = fileTags?.title?.takeIf { it.isNotBlank() } ?: title,
            artist = fileTags?.artist?.takeIf { it.isNotBlank() } ?: artist,
            album = fileTags?.album?.takeIf { it.isNotBlank() } ?: album,
            albumArtist = fileTags?.albumArtist?.takeIf { it.isNotBlank() }
                ?: fileTags?.artist?.takeIf { it.isNotBlank() } ?: artist,
            genre = fileTags?.genre?.takeIf { it.isNotBlank() },
            year = fileTags?.year ?: 0,
            trackNumber = fileTags?.trackNumber ?: 0,
            discNumber = fileTags?.discNumber ?: 0,
            durationMs = duration.coerceAtLeast(0L),
            uri = uri.toString(),
            artworkUri = artworkUri,
            mimeType = runCatching { context.contentResolver.getType(uri) }
                .onFailure { Log.e("NavoraApp", "External mime lookup failed", it) }
                .getOrNull(),
            source = TrackSource.EXTERNAL,
            fileName = documentName?.first?.take(1_024)
                ?: uri.lastPathSegment?.substringAfterLast('/') ?: "",
            dateModifiedMs = (documentName?.second ?: 0L).coerceAtLeast(0L),
            replayGainTrackDb = tags.trackGainDb,
            replayGainAlbumDb = tags.albumGainDb,
            replayGainTrackPeak = tags.trackPeak,
            replayGainAlbumPeak = tags.albumPeak,
        )
    } catch (e: Exception) {
        Log.e("NavoraApp", "External track read failed", e)
        null
    } finally {
        runCatching { retriever.release() }
            .onFailure { Log.e("NavoraApp", "Retriever release failed", it) }
    }
}

/**
 * Reads a backup/settings file with a hard size cap: an oversized or
 * unreadable file returns null and is refused as corrupt, never OOM.
 */
internal fun readBackupText(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val buffer = ByteArray(64 * 1024)
        val output = java.io.ByteArrayOutputStream()
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            if (output.size() > BackupCodec.MAX_BYTES) return@runCatching null
        }
        output.toByteArray().decodeToString()
    }
}.onFailure {
    Log.w("NavoraApp", "Backup file read failed: " + it.javaClass.simpleName)
}.getOrNull()

/** Maps an update failure to its fa/en settings string. */
internal fun updateErrorMessageRes(error: UpdateError): Int = when (error) {
    UpdateError.OFFLINE ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_offline
    UpdateError.SERVER ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_server
    UpdateError.BAD_RESPONSE ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_bad
    UpdateError.NO_RELEASE ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_no_release
    UpdateError.RATE_LIMITED ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_rate_limited
    UpdateError.DOWNLOAD_FAILED ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_download
    UpdateError.DIGEST_MISMATCH ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_digest
    UpdateError.SIGNATURE_MISMATCH ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_signature
    UpdateError.NOT_NEWER ->
        io.github.asterlywin.navora.feature.settings.R.string.update_failed_not_newer
}

/** The current ready-theme look as an exportable file theme. */
internal fun currentLookAsFileTheme(
    settings: io.github.asterlywin.navora.core.settingsschema.NavoraSettings,
): FileTheme {
    val dark = settings.readyTheme != ReadyTheme.PORCELAIN &&
        settings.themeMode != io.github.asterlywin.navora.core.settingsschema.ThemeMode.LIGHT
    return when (settings.readyTheme) {
        ReadyTheme.MIDNIGHT -> FileTheme(
            name = "Midnight", author = "Navora", dark = true,
            background = 0xFF060A14, card = 0xFF0D1524, border = 0xFF24334D,
            text = 0xFFEDF2FA, textSecondary = 0xFF93A5C4,
            accent = settings.accent.argb, live = 0xFFE11D2E,
            font = settings.fontChoice, textScalePercent = settings.textScalePercent,
        )
        ReadyTheme.CRIMSON -> FileTheme(
            name = "Crimson", author = "Navora", dark = true,
            background = 0xFF0D0507, card = 0xFF1A0B0F, border = 0xFF3D1A22,
            text = 0xFFF7ECEE, textSecondary = 0xFFB98E97,
            accent = settings.accent.argb, live = 0xFFE11D2E,
            font = settings.fontChoice, textScalePercent = settings.textScalePercent,
        )
        ReadyTheme.GRAPHITE -> FileTheme(
            name = "Graphite", author = "Navora", dark = true,
            background = 0xFF101112, card = 0xFF1B1C1E, border = 0xFF34363A,
            text = 0xFFF0F0F0, textSecondary = 0xFFA3A6AB,
            accent = settings.accent.argb, live = 0xFFE11D2E,
            font = settings.fontChoice, textScalePercent = settings.textScalePercent,
        )
        ReadyTheme.PORCELAIN -> FileTheme(
            name = "Porcelain", author = "Navora", dark = false,
            background = 0xFFF2F3F5, card = 0xFFFFFFFF, border = 0xFFC9CED6,
            text = 0xFF0B0C0E, textSecondary = 0xFF4C545E,
            accent = settings.accent.argb, live = 0xFFE11D2E,
            font = settings.fontChoice, textScalePercent = settings.textScalePercent,
        )
        ReadyTheme.SHADOW_MASK -> if (dark) {
            FileTheme(
                name = "Shadow Mask", author = "Navora", dark = true,
                background = 0xFF050607, card = 0xFF101214, border = 0xFF2A2E33,
                text = 0xFFF2F3F5, textSecondary = 0xFF9AA3AD,
                accent = settings.accent.argb, live = 0xFFE11D2E,
                font = settings.fontChoice,
                textScalePercent = settings.textScalePercent,
            )
        } else {
            FileTheme(
                name = "Shadow Mask Light", author = "Navora", dark = false,
                background = 0xFFF2F3F5, card = 0xFFFFFFFF, border = 0xFFC9CED6,
                text = 0xFF0B0C0E, textSecondary = 0xFF4C545E,
                accent = settings.accent.argb, live = 0xFFE11D2E,
                font = settings.fontChoice,
                textScalePercent = settings.textScalePercent,
            )
        }
    }
}

/** Reads a small text file with a hard cap; oversized/unreadable = null. */
internal fun readCappedText(context: Context, uri: Uri, maxBytes: Int): String? =
    runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(32 * 1024)
            val output = java.io.ByteArrayOutputStream()
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
                if (output.size() > maxBytes) return@runCatching null
            }
            output.toByteArray().decodeToString()
        }
    }.onFailure {
        Log.w(
            "NavoraApp",
            "Capped text read failed: " + it.javaClass.simpleName,
        )
    }.getOrNull()

internal fun safFolderDisplayName(context: Context, treeUri: Uri): String {
    val queried = runCatching {
        val documentUri = DocumentsContract.buildDocumentUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri),
        )
        context.contentResolver.query(
            documentUri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()
    if (!queried.isNullOrBlank()) return queried
    val documentId = runCatching {
        DocumentsContract.getTreeDocumentId(treeUri)
    }.getOrNull().orEmpty()
    return documentId.substringAfterLast('/').substringAfterLast(':')
        .ifBlank { "Playlist" }
}

/**
 * Last.fm scrobble intents (audit 18): the Simple Last.fm Scrobbler
 * (ASLFM) play-state broadcast plus the official Last.fm app
 * metachanged broadcast. Harmless when no scrobbler app is installed;
 * nothing leaves the device from Navora itself.
 */
internal fun sendScrobbleIntent(
    context: Context,
    track: Track,
    durationMs: Long,
    positionMs: Long,
    playing: Boolean,
    scrobble: Boolean,
) {
    val durationSec = (durationMs / 1000).toInt()
    val aslfm = Intent("com.adam.aslfms.notify.playstatechanged").apply {
        putExtra("app-name", "Navora")
        putExtra("app-package", context.packageName)
        putExtra("artist", track.artistDisplay)
        putExtra("album", track.album)
        putExtra("track", track.title)
        putExtra("duration", durationSec)
        putExtra("position", (positionMs / 1000).toInt())
        // ASLFM states: 0 start, 1 resume, 2 pause, 3 complete.
        putExtra("state", if (scrobble) 3 else if (playing) 0 else 2)
    }
    runCatching { context.sendBroadcast(aslfm) }
    if (!scrobble) {
        val lastFm = Intent("fm.last.android.metachanged").apply {
            putExtra("artist", track.artistDisplay)
            putExtra("album", track.album)
            putExtra("track", track.title)
            putExtra("duration", durationSec.toLong())
            putExtra("playing", playing)
        }
        runCatching { context.sendBroadcast(lastFm) }
    }
}

