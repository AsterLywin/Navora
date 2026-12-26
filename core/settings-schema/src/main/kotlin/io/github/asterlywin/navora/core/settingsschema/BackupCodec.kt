package io.github.asterlywin.navora.core.settingsschema

import io.github.asterlywin.navora.core.model.BackupBookmark
import io.github.asterlywin.navora.core.model.BackupFileTheme
import io.github.asterlywin.navora.core.model.BackupNetworkSource
import io.github.asterlywin.navora.core.model.BackupPlaylist
import io.github.asterlywin.navora.core.model.BackupQueue
import io.github.asterlywin.navora.core.model.BackupRadioStation
import io.github.asterlywin.navora.core.model.BackupWidgetConfig
import io.github.asterlywin.navora.core.model.BackupTrackData
import io.github.asterlywin.navora.core.model.BackupTrackRef
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.model.PlaylistKind
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.model.ProxyType

/** Why a backup/settings file was refused. The UI maps each to fa/en text. */
enum class BackupError {
    /** Not a Navora backup at all, truncated, or internally inconsistent. */
    CORRUPT,

    /** Written by a newer Navora than this one understands. */
    UNSUPPORTED_VERSION,

    /** Larger than the safety cap; refused before parsing. */
    TOO_LARGE,
}

sealed interface BackupResult<out T> {
    data class Ok<T>(val value: T) : BackupResult<T>
    data class Failed(val error: BackupError) : BackupResult<Nothing>
}

/**
 * Versioned backup file format (v2; v1 files still restore, their missing
 * sections decode as null = not carried). Plain JSON the user can inspect,
 * with a checksum over the payload so a truncated or edited file is refused
 * before anything is applied. Parsing is strict and bounded: size, depth,
 * counts and string lengths are capped, types and ranges are checked, and
 * any violation rejects the whole file — a restore never half-applies.
 */
object BackupCodec {

    const val FORMAT_BACKUP = "navora-backup"
    const val FORMAT_SETTINGS = "navora-settings"
    /** Backup format version written now; 1..2 are accepted on restore. */
    const val CURRENT_VERSION = 2

    /** The settings-only file did not change shape, so it stays at 1. */
    const val SETTINGS_VERSION = 1

    /** Refuse absurd files before parsing (a real backup is far smaller). */
    const val MAX_BYTES = 25 * 1024 * 1024
    private const val MAX_PLAYLISTS = 2_000
    private const val MAX_TRACKS_PER_PLAYLIST = 100_000
    private const val MAX_TRACK_DATA = 200_000
    private const val MAX_BOOKMARKS = 100_000
    private const val MAX_SETTINGS = 500
    private const val MAX_TOTAL_PLAYLIST_TRACKS = 500_000
    private const val MAX_STRING = 4_096
    private const val MAX_NETWORK_SOURCES = 64
    private const val MAX_RADIO_STATIONS = 512
    private const val MAX_FILE_THEMES = 64
    private const val MAX_QUEUE_TRACKS = 100_000
    private const val MAX_WIDGET_CONFIGS = 64

    private val NETWORK_KINDS = setOf("SMB", "WEBDAV", "FTP")
    private val REPEAT_MODES = setOf("OFF", "ALL", "ONE")
    // All seven styles WidgetPrefs can store; the old three-style set
    // made a backup carrying e.g. cover_only fail to restore at all.
    private val WIDGET_STYLES = setOf(
        "compact", "full", "large", "cover_only", "text_only",
        "large_cover", "queue",
    )

    /**
     * Settings keys that must never reach a backup file, whatever a future
     * setting adds: anything credential-shaped is dropped on encode and on
     * decode. Real passwords live only in the Keystore credential store.
     */
    internal fun isSecretSettingsKey(key: String): Boolean {
        val lower = key.lowercase()
        return "password" in lower || "passwd" in lower || "secret" in lower ||
            "credential" in lower || "token" in lower
    }

    internal fun withoutSecrets(map: Map<String, String>): Map<String, String> =
        map.filterKeys { !isSecretSettingsKey(it) }

    fun encodeBackup(backup: NavoraBackup): String {
        val payload = buildString {
            append("{\"createdAtMs\":").append(backup.createdAtMs)
            append(",\"settings\":").append(encodeSettingsMap(withoutSecrets(backup.settings)))
            append(",\"playlists\":[")
            backup.playlists.forEachIndexed { i, playlist ->
                if (i > 0) append(',')
                append("{\"name\":").append(jsonString(playlist.name))
                append(",\"createdAtMs\":").append(playlist.createdAtMs)
                append(",\"kind\":").append(jsonString(playlist.kind.name))
                append(",\"autoUpdate\":").append(playlist.autoUpdate)
                append(",\"modifiedAtMs\":").append(playlist.modifiedAtMs.coerceAtLeast(0L))
                append(",\"rules\":")
                val rules = playlist.rules
                if (rules == null) append("null") else append(jsonString(rules))
                append(",\"groupName\":")
                val groupName = playlist.groupName
                if (groupName == null) append("null") else append(jsonString(groupName))
                append(",\"resumeTrack\":")
                val resumeTrack = playlist.resumeTrack
                if (resumeTrack == null) append("null") else append(encodeRef(resumeTrack))
                append(",\"resumePositionMs\":")
                    .append(playlist.resumePositionMs.coerceAtLeast(0L))
                append(",\"resumeIndex\":").append(playlist.resumeIndex.coerceAtLeast(-1))
                append(",\"shuffle\":").append(playlist.shuffle)
                append(",\"tracks\":[")
                playlist.tracks.forEachIndexed { j, ref ->
                    if (j > 0) append(',')
                    append(encodeRef(ref))
                }
                append("]}")
            }
            append("],\"trackData\":[")
            backup.trackData.forEachIndexed { i, data ->
                if (i > 0) append(',')
                append("{\"ref\":").append(encodeRef(data.ref))
                append(",\"favorite\":").append(data.isFavorite)
                append(",\"rating\":").append(data.rating.coerceIn(0, 5))
                append(",\"playCount\":").append(data.playCount.coerceAtLeast(0))
                append(",\"lastPlayedAtMs\":").append(data.lastPlayedAtMs.coerceAtLeast(0L))
                append(",\"totalListenedMs\":").append(data.totalListenedMs.coerceAtLeast(0L))
                append('}')
            }
            append("],\"bookmarks\":[")
            backup.bookmarks.forEachIndexed { i, bookmark ->
                if (i > 0) append(',')
                append("{\"ref\":").append(encodeRef(bookmark.ref))
                append(",\"positionMs\":").append(bookmark.positionMs.coerceAtLeast(0L))
                append(",\"label\":").append(jsonString(bookmark.label))
                append(",\"createdAtMs\":").append(bookmark.createdAtMs)
                append(",\"auto\":").append(bookmark.isAuto)
                append('}')
            }
            append(']')
            // v2 sections: a null section is omitted entirely, so a
            // restore knows it was not carried (v1 semantics) instead of
            // reading it as "carried, and empty".
            backup.networkSources?.let { sources ->
                append(",\"networkSources\":[")
                sources.take(MAX_NETWORK_SOURCES).forEachIndexed { i, source ->
                    if (i > 0) append(',')
                    // No password field exists here by construction: the
                    // model has none, only the re-entry flag.
                    append("{\"id\":").append(jsonString(source.id))
                    append(",\"name\":").append(jsonString(source.name))
                    append(",\"kind\":").append(jsonString(source.kind))
                    append(",\"host\":").append(jsonString(source.host))
                    append(",\"port\":").append(source.port.coerceIn(1, 65535))
                    append(",\"username\":").append(jsonString(source.username))
                    append(",\"basePath\":").append(jsonString(source.basePath))
                    append(",\"useTls\":").append(source.useTls)
                    append(",\"passwordRequired\":").append(source.passwordRequired)
                    append('}')
                }
                append(']')
            }
            backup.radioStations?.let { stations ->
                append(",\"radioStations\":[")
                stations.take(MAX_RADIO_STATIONS).forEachIndexed { i, station ->
                    if (i > 0) append(',')
                    append("{\"id\":").append(jsonString(station.id))
                    append(",\"name\":").append(jsonString(station.name))
                    append(",\"url\":").append(jsonString(station.url))
                    station.mimeType?.let { mime ->
                        append(",\"mimeType\":").append(jsonString(mime))
                    }
                    append('}')
                }
                append(']')
            }
            backup.fileThemes?.let { themes ->
                append(",\"fileThemes\":[")
                themes.take(MAX_FILE_THEMES).forEachIndexed { i, theme ->
                    if (i > 0) append(',')
                    append("{\"name\":").append(jsonString(theme.name))
                    append(",\"author\":").append(jsonString(theme.author))
                    append(",\"dark\":").append(theme.dark)
                    append(",\"background\":").append(theme.background)
                    append(",\"card\":").append(theme.card)
                    append(",\"border\":").append(theme.border)
                    append(",\"text\":").append(theme.text)
                    append(",\"textSecondary\":").append(theme.textSecondary)
                    append(",\"accent\":").append(theme.accent)
                    append(",\"live\":").append(theme.live)
                    append(",\"cornerRadiusDp\":")
                        .append(theme.cornerRadiusDp.coerceIn(0, 24))
                    append(",\"font\":").append(jsonString(theme.font))
                    append(",\"textScalePercent\":")
                        .append(theme.textScalePercent.coerceIn(85, 130))
                    append('}')
                }
                append(']')
            }
            backup.queue?.let { queue ->
                append(",\"queue\":{\"tracks\":[")
                queue.tracks.take(MAX_QUEUE_TRACKS).forEachIndexed { i, ref ->
                    if (i > 0) append(',')
                    append(encodeRef(ref))
                }
                append("],\"originalPositions\":[")
                queue.originalPositions.take(MAX_QUEUE_TRACKS)
                    .forEachIndexed { i, position ->
                        if (i > 0) append(',')
                        append(position.coerceAtLeast(0))
                    }
                append("],\"currentIndex\":").append(queue.currentIndex.coerceAtLeast(0))
                append(",\"positionMs\":").append(queue.positionMs.coerceAtLeast(0L))
                append(",\"shuffle\":").append(queue.shuffle)
                append(",\"repeat\":").append(jsonString(queue.repeat))
                append(",\"smartShuffle\":").append(queue.smartShuffle)
                append(",\"suspended\":").append(queue.suspended)
                append('}')
            }
            backup.proxy?.let { proxy ->
                // No password field exists here by construction: the
                // model has none. Sanitized so the file only ever holds
                // the exact config a restore would apply.
                val clean = proxy.sanitized()
                append(",\"proxy\":{\"type\":").append(jsonString(clean.type.name))
                append(",\"host\":").append(jsonString(clean.host))
                append(",\"port\":").append(clean.port)
                append(",\"username\":").append(jsonString(clean.username))
                append(",\"bypassLocal\":").append(clean.bypassLocal)
                append('}')
            }
            backup.widgetConfigs?.let { configs ->
                append(",\"widgetConfigs\":[")
                configs.take(MAX_WIDGET_CONFIGS).forEachIndexed { i, config ->
                    if (i > 0) append(',')
                    append("{\"style\":").append(jsonString(config.style))
                    append(",\"showArtwork\":").append(config.showArtwork)
                    append(",\"opacityPercent\":")
                        .append(config.opacityPercent.coerceIn(0, 100))
                    append(",\"showQueueInfo\":").append(config.showQueueInfo)
                    append(",\"backgroundColorArgb\":")
                        .append(config.backgroundColorArgb)
                    append(",\"textColorArgb\":").append(config.textColorArgb)
                    append(",\"accentColorArgb\":")
                        .append(config.accentColorArgb)
                    append(",\"emptyCover\":").append(config.emptyCover)
                    append(",\"autoColor\":").append(config.autoColor)
                    append('}')
                }
                append(']')
            }
            append('}')
        }
        return envelope(FORMAT_BACKUP, payload, CURRENT_VERSION)
    }

    fun encodeSettings(settings: NavoraSettings): String = envelope(
        FORMAT_SETTINGS,
        encodeSettingsMap(withoutSecrets(settings.toMap())),
        SETTINGS_VERSION,
    )

    fun decodeBackup(text: String): BackupResult<NavoraBackup> {
        val payload = when (val result = openEnvelope(text, FORMAT_BACKUP, CURRENT_VERSION)) {
            is BackupResult.Ok -> result.value
            is BackupResult.Failed -> return result
        }
        return try {
            val root = payload as? Map<*, *> ?: corrupt()
            val playlistsRaw = root.list("playlists", MAX_PLAYLISTS)
            // Per-playlist caps alone allow 2000 x 100k refs; the node cap
            // bounds parsing, this bounds restore work/memory.
            var totalPlaylistTracks = 0
            val trackDataRaw = root.list("trackData", MAX_TRACK_DATA)
            val bookmarksRaw = root.list("bookmarks", MAX_BOOKMARKS)
            BackupResult.Ok(
                NavoraBackup(
                    createdAtMs = root.long("createdAtMs").coerceAtLeast(0L),
                    settings = decodeSettingsMap(root["settings"]),
                    playlists = playlistsRaw.map { item ->
                        val obj = item as? Map<*, *> ?: corrupt()
                        val kind = PlaylistKind.entries
                            .firstOrNull { it.name == obj.string("kind") } ?: corrupt()
                        BackupPlaylist(
                            name = obj.string("name").take(MAX_STRING),
                            createdAtMs = obj.long("createdAtMs").coerceAtLeast(0L),
                            kind = kind,
                            autoUpdate = obj.bool("autoUpdate"),
                            modifiedAtMs = obj.optionalLong("modifiedAtMs")
                                .coerceAtLeast(0L),
                            rules = obj.nullableString("rules"),
                            groupName = if (obj.containsKey("groupName")) {
                                obj.nullableString("groupName")?.take(256)
                            } else {
                                null
                            },
                            resumeTrack = obj["resumeTrack"]?.let { decodeRef(it) },
                            resumePositionMs = obj.optionalLong("resumePositionMs")
                                .coerceIn(0L, 86_400_000L),
                            resumeIndex = if (obj.containsKey("resumeIndex")) {
                                obj.optionalLong("resumeIndex")
                                    .coerceIn(-1L, 1_000_000L).toInt()
                            } else {
                                -1
                            },
                            shuffle = obj.optionalBool("shuffle"),
                            tracks = obj.list("tracks", MAX_TRACKS_PER_PLAYLIST)
                                .also {
                                    totalPlaylistTracks += it.size
                                    if (totalPlaylistTracks > MAX_TOTAL_PLAYLIST_TRACKS) {
                                        corrupt()
                                    }
                                }
                                .map { decodeRef(it) },
                        )
                    },
                    trackData = trackDataRaw.map { item ->
                        val obj = item as? Map<*, *> ?: corrupt()
                        BackupTrackData(
                            ref = decodeRef(obj["ref"]),
                            isFavorite = obj.bool("favorite"),
                            rating = obj.long("rating").toInt().also {
                                if (it !in 0..5) corrupt()
                            },
                            playCount = obj.long("playCount").also {
                                if (it < 0 || it > Int.MAX_VALUE) corrupt()
                            }.toInt(),
                            lastPlayedAtMs = obj.long("lastPlayedAtMs").also {
                                if (it < 0) corrupt()
                            },
                            totalListenedMs = obj.long("totalListenedMs").also {
                                if (it < 0) corrupt()
                            },
                        )
                    },
                    bookmarks = bookmarksRaw.map { item ->
                        val obj = item as? Map<*, *> ?: corrupt()
                        BackupBookmark(
                            ref = decodeRef(obj["ref"]),
                            positionMs = obj.long("positionMs").also {
                                if (it < 0) corrupt()
                            },
                            label = obj.string("label").take(120),
                            createdAtMs = obj.long("createdAtMs").coerceAtLeast(0L),
                            isAuto = obj.bool("auto"),
                        )
                    },
                    // v2 sections: absent (v1 file) decodes as null =
                    // not carried; present-but-broken refuses the file.
                    networkSources = root.optionalList(
                        "networkSources", MAX_NETWORK_SOURCES,
                    )?.map { item ->
                        val obj = item as? Map<*, *> ?: corrupt()
                        // A backup carrying a plaintext password is not
                        // one of ours; refuse it instead of importing a
                        // credential from a file.
                        if (obj.keys.any {
                                // passwordRequired is the boolean re-entry
                                // flag, not a credential.
                                it is String && it != "passwordRequired" &&
                                    isSecretSettingsKey(it)
                            }
                        ) {
                            corrupt()
                        }
                        val kind = obj.string("kind")
                        if (kind !in NETWORK_KINDS) corrupt()
                        val host = obj.string("host")
                        if (host.isBlank() || host.length > 255 ||
                            host.any { it.isWhitespace() || it == '/' || it == '@' }
                        ) {
                            corrupt()
                        }
                        BackupNetworkSource(
                            id = obj.string("id").also {
                                if (it.isBlank() || it.length > 128) corrupt()
                            },
                            name = obj.string("name").take(80),
                            kind = kind,
                            host = host,
                            port = obj.long("port").also {
                                if (it !in 1..65535) corrupt()
                            }.toInt(),
                            username = obj.string("username").take(128),
                            basePath = obj.string("basePath").take(512),
                            useTls = obj.bool("useTls"),
                            passwordRequired = obj.bool("passwordRequired"),
                        )
                    }?.distinctBy { it.id },
                    radioStations = root.optionalList(
                        "radioStations", MAX_RADIO_STATIONS,
                    )?.map { item ->
                        val obj = item as? Map<*, *> ?: corrupt()
                        val url = obj.string("url")
                        val lower = url.lowercase()
                        if (url.length > 2_048 || url.any { it.isWhitespace() } ||
                            !(lower.startsWith("http://") ||
                                lower.startsWith("https://")) ||
                            url.substringAfter("://").substringBefore('/')
                                .isBlank()
                        ) {
                            corrupt()
                        }
                        BackupRadioStation(
                            id = obj.string("id").also {
                                if (it.isBlank() || it.length > 128) corrupt()
                            },
                            name = obj.string("name").take(120),
                            url = url,
                            // Only a sniffed HLS type is ever carried;
                            // anything else in a hostile file is dropped.
                            mimeType = (obj["mimeType"] as? String)
                                ?.takeIf {
                                    it == "application/vnd.apple.mpegurl"
                                },
                        )
                    }?.distinctBy { it.id },
                    fileThemes = root.optionalList(
                        "fileThemes", MAX_FILE_THEMES,
                    )?.map { item -> decodeFileTheme(item) }
                        ?.distinctBy { FileTheme.slug(it.name) },
                    queue = root["queue"]?.let { raw -> decodeQueue(raw) },
                    // Absent in v1 and in v2 files written before the
                    // proxy section: null = not carried, restore leaves
                    // the current proxy untouched.
                    proxy = root["proxy"]?.let { raw -> decodeProxy(raw) },
                    widgetConfigs = root.optionalList(
                        "widgetConfigs", MAX_WIDGET_CONFIGS,
                    )?.map { item ->
                        val obj = item as? Map<*, *> ?: corrupt()
                        val style = obj.string("style")
                        if (style !in WIDGET_STYLES) corrupt()
                        BackupWidgetConfig(
                            style = style,
                            showArtwork = obj.bool("showArtwork"),
                            opacityPercent = obj.long("opacityPercent").also {
                                if (it !in 0..100) corrupt()
                            }.toInt(),
                            showQueueInfo = obj.bool("showQueueInfo"),
                            // Absent in older backups = theme/default.
                            backgroundColorArgb =
                                obj.optionalArgb("backgroundColorArgb"),
                            textColorArgb = obj.optionalArgb("textColorArgb"),
                            accentColorArgb =
                                obj.optionalArgb("accentColorArgb"),
                            emptyCover = obj.optionalBool("emptyCover"),
                            autoColor = obj.optionalBool("autoColor"),
                        )
                    },
                ),
            )
        } catch (e: CorruptException) {
            BackupResult.Failed(BackupError.CORRUPT)
        }
    }

    fun decodeSettings(text: String): BackupResult<NavoraSettings> {
        val payload = when (val result = openEnvelope(text, FORMAT_SETTINGS, SETTINGS_VERSION)) {
            is BackupResult.Ok -> result.value
            is BackupResult.Failed -> return result
        }
        return try {
            BackupResult.Ok(NavoraSettings.fromMap(decodeSettingsMap(payload)))
        } catch (e: CorruptException) {
            BackupResult.Failed(BackupError.CORRUPT)
        }
    }

    // Envelope ---------------------------------------------------------------

    private fun envelope(format: String, payloadJson: String, version: Int): String {
        // Checksum over the canonical form, matching what decode recomputes.
        val payloadHash = canonicalChecksum(JsonParser(payloadJson).parse())
        return "{\"format\":${jsonString(format)},\"version\":$version," +
            "\"checksum\":${jsonString(payloadHash)},\"payload\":$payloadJson}"
    }

    /** Parses and verifies the envelope; returns the payload value. */
    private fun openEnvelope(
        text: String,
        expectedFormat: String,
        maxVersion: Int,
    ): BackupResult<Any?> {
        if (text.length > MAX_BYTES) return BackupResult.Failed(BackupError.TOO_LARGE)
        val root = try {
            JsonParser(text).parse()
        } catch (e: CorruptException) {
            return BackupResult.Failed(BackupError.CORRUPT)
        }
        val obj = root as? Map<*, *> ?: return BackupResult.Failed(BackupError.CORRUPT)
        if (obj["format"] != expectedFormat) return BackupResult.Failed(BackupError.CORRUPT)
        val version = (obj["version"] as? Number)?.toLong()
            ?: return BackupResult.Failed(BackupError.CORRUPT)
        if (version > maxVersion) {
            return BackupResult.Failed(BackupError.UNSUPPORTED_VERSION)
        }
        if (version < 1) return BackupResult.Failed(BackupError.CORRUPT)
        val payload = obj["payload"] ?: return BackupResult.Failed(BackupError.CORRUPT)
        val storedChecksum = obj["checksum"] as? String
            ?: return BackupResult.Failed(BackupError.CORRUPT)
        // Re-serialize canonically: the checksum covers the canonical form,
        // so whitespace edits are fine but content edits are caught.
        if (canonicalChecksum(payload) != storedChecksum) {
            return BackupResult.Failed(BackupError.CORRUPT)
        }
        return BackupResult.Ok(payload)
    }

    /**
     * FNV-1a 64 over the canonical payload. This detects truncation and
     * accidental edits; it is an integrity check, not a signature.
     */
    internal fun checksum(text: String): String {
        var hash = -3750763034362895579L // FNV offset basis
        for (byte in text.encodeToByteArray()) {
            hash = hash xor (byte.toLong() and 0xFF)
            hash *= 1099511628211L // FNV prime
        }
        return hash.toULong().toString(16).padStart(16, '0')
    }

    /**
     * FNV-1a over the canonical form (sorted keys, minimal numbers),
     * streamed into the hash: building the canonical string first meant
     * two extra full copies of a payload that may be 25 MB, plus a third
     * as UTF-8 bytes for the checksum. Byte-identical to hashing
     * canonical-JSON.encodeToByteArray(), so existing files still verify.
     */
    private fun canonicalChecksum(value: Any?): String {
        var hash = -3750763034362895579L // FNV offset basis
        fun feed(text: String) {
            // UTF-8 encode on the fly, matching encodeToByteArray().
            var i = 0
            while (i < text.length) {
                val ch = text[i]
                when {
                    ch.code < 0x80 -> {
                        hash = (hash xor ch.code.toLong()) * 1099511628211L
                        i++
                    }
                    ch.code < 0x800 -> {
                        hash = (hash xor (0xC0 or (ch.code shr 6)).toLong()) * 1099511628211L
                        hash = (hash xor (0x80 or (ch.code and 0x3F)).toLong()) * 1099511628211L
                        i++
                    }
                    ch.isHighSurrogate() && i + 1 < text.length &&
                        text[i + 1].isLowSurrogate() -> {
                        val cp = Character.toCodePoint(ch, text[i + 1])
                        hash = (hash xor (0xF0 or (cp shr 18)).toLong()) * 1099511628211L
                        hash = (hash xor (0x80 or ((cp shr 12) and 0x3F)).toLong()) *
                            1099511628211L
                        hash = (hash xor (0x80 or ((cp shr 6) and 0x3F)).toLong()) *
                            1099511628211L
                        hash = (hash xor (0x80 or (cp and 0x3F)).toLong()) * 1099511628211L
                        i += 2
                    }
                    ch.isSurrogate() -> {
                        // encodeToByteArray() replaces lone surrogates with
                        // U+FFFD (EF BF BD); mirror it exactly.
                        hash = (hash xor 0xEFL) * 1099511628211L
                        hash = (hash xor 0xBFL) * 1099511628211L
                        hash = (hash xor 0xBDL) * 1099511628211L
                        i++
                    }
                    else -> {
                        hash = (hash xor (0xE0 or (ch.code shr 12)).toLong()) * 1099511628211L
                        hash = (hash xor (0x80 or ((ch.code shr 6) and 0x3F)).toLong()) *
                            1099511628211L
                        hash = (hash xor (0x80 or (ch.code and 0x3F)).toLong()) * 1099511628211L
                        i++
                    }
                }
            }
        }
        fun walk(v: Any?) {
            when (v) {
                null -> feed("null")
                is Boolean -> feed(v.toString())
                is Number -> feed(v.toLong().toString())
                is String -> feed(jsonString(v))
                is List<*> -> {
                    feed("[")
                    v.forEachIndexed { index, item ->
                        if (index > 0) feed(",")
                        walk(item)
                    }
                    feed("]")
                }
                is Map<*, *> -> {
                    feed("{")
                    v.entries.sortedBy { it.key.toString() }
                        .forEachIndexed { index, (key, item) ->
                            if (index > 0) feed(",")
                            feed(jsonString(key.toString()))
                            feed(":")
                            walk(item)
                        }
                    feed("}")
                }
                else -> corrupt()
            }
        }
        walk(value)
        return hash.toULong().toString(16).padStart(16, '0')
    }

    /** A carried theme must pass the same validation as a theme file. */
    private fun decodeFileTheme(raw: Any?): BackupFileTheme {
        val obj = raw as? Map<*, *> ?: corrupt()
        fun color(key: String): Long = obj.long(key).also {
            if (it !in 0..0xFFFF_FFFFL) corrupt()
        }
        val theme = BackupFileTheme(
            name = obj.string("name").also {
                if (it.isBlank() || it.length > ThemeFileCodec.MAX_NAME_CHARS) {
                    corrupt()
                }
            },
            author = obj.string("author").take(ThemeFileCodec.MAX_AUTHOR_CHARS),
            dark = obj.bool("dark"),
            background = color("background"),
            card = color("card"),
            border = color("border"),
            text = color("text"),
            textSecondary = color("textSecondary"),
            accent = color("accent"),
            live = color("live"),
            cornerRadiusDp = obj.long("cornerRadiusDp").also {
                if (it !in 0..24) corrupt()
            }.toInt(),
            font = obj.string("font").also { font ->
                if (AppFont.entries.none { it.name == font }) corrupt()
            },
            textScalePercent = obj.long("textScalePercent").also {
                if (it !in 85..130) corrupt()
            }.toInt(),
        )
        // Contrast/alpha guard, exactly as theme-file import applies it:
        // encode + decode through ThemeFileCodec so the rules cannot drift.
        val verdict = ThemeFileCodec.decode(
            ThemeFileCodec.encode(theme.toFileTheme()),
        )
        if (verdict !is ThemeFileResult.Ok) corrupt()
        return theme
    }

    private fun decodeProxy(raw: Any?): ProxyConfig {
        val obj = raw as? Map<*, *> ?: corrupt()
        // A backup carrying a plaintext proxy password is not one of
        // ours; refuse it instead of importing a credential from a file.
        if (obj.keys.any { it is String && isSecretSettingsKey(it) }) corrupt()
        val type = ProxyType.entries
            .firstOrNull { it.name == obj.string("type") } ?: corrupt()
        val host = obj.string("host")
        if (host.length > 255 ||
            host.any { it.isWhitespace() || it == '/' || it == '@' } ||
            (type != ProxyType.NONE && host.isBlank())
        ) {
            corrupt()
        }
        val port = obj.long("port").also {
            if (it !in 0..65535 || (type != ProxyType.NONE && it == 0L)) corrupt()
        }.toInt()
        val username = obj.string("username")
        if (username.length > 128 || username.any { it < ' ' }) corrupt()
        return ProxyConfig(
            type = type,
            host = host,
            port = port,
            username = username,
            bypassLocal = obj.bool("bypassLocal"),
        ).sanitized()
    }

    private fun decodeQueue(raw: Any?): BackupQueue {
        val obj = raw as? Map<*, *> ?: corrupt()
        val tracks = obj.list("tracks", MAX_QUEUE_TRACKS).map { decodeRef(it) }
        val positions = obj.list("originalPositions", MAX_QUEUE_TRACKS).map {
            val value = (it as? Number)?.toLong() ?: corrupt()
            if (value < 0 || value > MAX_QUEUE_TRACKS) corrupt()
            value.toInt()
        }
        if (positions.size != tracks.size) corrupt()
        val repeat = obj.string("repeat")
        if (repeat !in REPEAT_MODES) corrupt()
        return BackupQueue(
            tracks = tracks,
            originalPositions = positions,
            currentIndex = obj.long("currentIndex").also {
                if (it < 0 || it > MAX_QUEUE_TRACKS) corrupt()
            }.toInt(),
            positionMs = obj.long("positionMs").also {
                if (it < 0) corrupt()
            },
            shuffle = obj.bool("shuffle"),
            repeat = repeat,
            smartShuffle = obj.bool("smartShuffle"),
            suspended = obj.bool("suspended"),
        )
    }

    // Pieces -----------------------------------------------------------------

    private fun encodeSettingsMap(map: Map<String, String>): String = buildString {
        append('{')
        map.entries.sortedBy { it.key }.forEachIndexed { i, (key, value) ->
            if (i > 0) append(',')
            append(jsonString(key)).append(':').append(jsonString(value))
        }
        append('}')
    }

    private fun decodeSettingsMap(raw: Any?): Map<String, String> {
        val obj = raw as? Map<*, *> ?: corrupt()
        if (obj.size > MAX_SETTINGS) corrupt()
        return obj.entries.filter { (key, _) ->
            key !is String || !isSecretSettingsKey(key)
        }.associate { (key, value) ->
            val k = key as? String ?: corrupt()
            val v = value as? String ?: corrupt()
            if (k.length > 128 || v.length > MAX_STRING * 4) corrupt()
            k to v
        }
    }

    private fun encodeRef(ref: BackupTrackRef): String = buildString {
        append("{\"uri\":").append(jsonString(ref.uri))
        append(",\"title\":").append(jsonString(ref.title))
        append(",\"artist\":").append(jsonString(ref.artist))
        append(",\"album\":").append(jsonString(ref.album))
        append(",\"durationMs\":").append(ref.durationMs.coerceAtLeast(0L))
        append(",\"cueStartMs\":").append(ref.cueStartMs.coerceAtLeast(0L))
        append('}')
    }

    private fun decodeRef(raw: Any?): BackupTrackRef {
        val obj = raw as? Map<*, *> ?: corrupt()
        return BackupTrackRef(
            uri = obj.string("uri"),
            title = obj.string("title"),
            artist = obj.string("artist"),
            album = obj.string("album"),
            durationMs = obj.long("durationMs").also { if (it < 0) corrupt() },
            cueStartMs = obj.long("cueStartMs").also { if (it < 0) corrupt() },
        )
    }

    internal fun jsonString(value: String): String = buildString {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '' -> append("\\f")
                else -> if (ch.code < 0x20) {
                    append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    append(ch)
                }
            }
        }
        append('"')
    }

    private class CorruptException : Exception()

    private fun corrupt(): Nothing = throw CorruptException()

    private fun Map<*, *>.string(key: String): String {
        val value = this[key] as? String ?: corrupt()
        if (value.length > MAX_STRING) corrupt()
        return value
    }

    private fun Map<*, *>.nullableString(key: String): String? {
        if (!containsKey(key)) corrupt()
        val value = this[key] ?: return null
        val text = value as? String ?: corrupt()
        if (text.length > MAX_STRING) corrupt()
        return text
    }

    private fun Map<*, *>.long(key: String): Long =
        (this[key] as? Number)?.toLong() ?: corrupt()

    private fun Map<*, *>.bool(key: String): Boolean =
        this[key] as? Boolean ?: corrupt()

    private fun Map<*, *>.list(key: String, max: Int): List<*> {
        val value = this[key] as? List<*> ?: corrupt()
        if (value.size > max) corrupt()
        return value
    }

    /** Null when the key is absent (not carried); corrupt when malformed. */
    private fun Map<*, *>.optionalList(key: String, max: Int): List<*>? {
        if (!containsKey(key)) return null
        return list(key, max)
    }

    /** ARGB int; 0 when absent, corrupt when out of Int range. */
    private fun Map<*, *>.optionalArgb(key: String): Int {
        val value = optionalLong(key)
        if (value !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
            corrupt()
        }
        return value.toInt()
    }

    /** False when absent (a field added after v1); corrupt when malformed. */
    private fun Map<*, *>.optionalBool(key: String): Boolean {
        if (!containsKey(key)) return false
        return bool(key)
    }

    /** 0 when absent (a field added after v1); corrupt when malformed. */
    private fun Map<*, *>.optionalLong(key: String): Long {
        if (!containsKey(key)) return 0L
        return long(key)
    }

    /** Backup shape of an installed file theme (and back). */
    fun FileTheme.toBackup(): BackupFileTheme = BackupFileTheme(
        name = name,
        author = author,
        dark = dark,
        background = background,
        card = card,
        border = border,
        text = text,
        textSecondary = textSecondary,
        accent = accent,
        live = live,
        cornerRadiusDp = cornerRadiusDp,
        font = font.name,
        textScalePercent = textScalePercent,
    )

    fun BackupFileTheme.toFileTheme(): FileTheme = FileTheme(
        name = name,
        author = author,
        dark = dark,
        background = background,
        card = card,
        border = border,
        text = text,
        textSecondary = textSecondary,
        accent = accent,
        live = live,
        cornerRadiusDp = cornerRadiusDp,
        font = AppFont.entries.firstOrNull { it.name == font } ?: AppFont.SYSTEM,
        textScalePercent = textScalePercent,
    )

    /**
     * Minimal strict JSON parser: objects, arrays, strings, integers,
     * booleans, null. Fractions/exponents are rejected (the format has
     * none), depth and total nodes are capped, trailing content is an error.
     */
    private class JsonParser(private val text: String) {
        private var pos = 0
        private var nodes = 0

        fun parse(): Any? {
            val value = parseValue(0)
            skipWhitespace()
            if (pos != text.length) corrupt()
            return value
        }

        private fun parseValue(depth: Int): Any? {
            if (depth > 32 || ++nodes > 2_000_000) corrupt()
            skipWhitespace()
            if (pos >= text.length) corrupt()
            return when (text[pos]) {
                '{' -> parseObject(depth)
                '[' -> parseArray(depth)
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> corrupt()
            }
        }

        private fun parseObject(depth: Int): Map<String, Any?> {
            pos++ // {
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (pos >= text.length || text[pos] != '"') corrupt()
                val key = parseString()
                if (key.length > 256 || map.containsKey(key)) corrupt()
                skipWhitespace()
                if (pos >= text.length || text[pos] != ':') corrupt()
                pos++
                map[key] = parseValue(depth + 1)
                skipWhitespace()
                if (pos >= text.length) corrupt()
                when (text[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> corrupt()
                }
            }
        }

        private fun parseArray(depth: Int): List<Any?> {
            pos++ // [
            val list = mutableListOf<Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue(depth + 1))
                if (list.size > 200_000) corrupt()
                skipWhitespace()
                if (pos >= text.length) corrupt()
                when (text[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> corrupt()
                }
            }
        }

        private fun parseString(): String {
            pos++ // opening quote
            val builder = StringBuilder()
            while (true) {
                if (pos >= text.length) corrupt()
                val ch = text[pos++]
                when {
                    ch == '"' -> return builder.toString()
                    ch == '\\' -> {
                        if (pos >= text.length) corrupt()
                        when (val esc = text[pos++]) {
                            '"' -> builder.append('"')
                            '\\' -> builder.append('\\')
                            '/' -> builder.append('/')
                            'b' -> builder.append('\b')
                            'f' -> builder.append('')
                            'n' -> builder.append('\n')
                            'r' -> builder.append('\r')
                            't' -> builder.append('\t')
                            'u' -> {
                                if (pos + 4 > text.length) corrupt()
                                val code = text.substring(pos, pos + 4)
                                    .toIntOrNull(16) ?: corrupt()
                                pos += 4
                                builder.append(code.toChar())
                            }
                            else -> corrupt()
                        }
                    }
                    ch.code < 0x20 -> corrupt()
                    else -> builder.append(ch)
                }
                if (builder.length > MAX_STRING * 4) corrupt()
            }
        }

        private fun parseNumber(): Long {
            val start = pos
            if (text[pos] == '-') pos++
            if (pos >= text.length || !text[pos].isDigit()) corrupt()
            if (text[pos] == '0') {
                pos++
            } else {
                while (pos < text.length && text[pos].isDigit()) pos++
            }
            // The backup format contains integers only.
            if (pos < text.length && (text[pos] == '.' || text[pos] == 'e' || text[pos] == 'E')) {
                corrupt()
            }
            return text.substring(start, pos).toLongOrNull() ?: corrupt()
        }

        private fun parseLiteral(word: String, value: Any?): Any? {
            if (!text.startsWith(word, pos)) corrupt()
            pos += word.length
            return value
        }

        private fun skipWhitespace() {
            while (pos < text.length &&
                (text[pos] == ' ' || text[pos] == '\n' || text[pos] == '\r' || text[pos] == '\t')
            ) {
                pos++
            }
        }
    }
}
