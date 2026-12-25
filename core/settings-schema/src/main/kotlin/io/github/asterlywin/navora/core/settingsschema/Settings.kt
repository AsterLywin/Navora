package io.github.asterlywin.navora.core.settingsschema

import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.EqQuality
import io.github.asterlywin.navora.core.dspmath.EqualizerPreset
import io.github.asterlywin.navora.core.dspmath.EqualizerSettings
import io.github.asterlywin.navora.core.dspmath.PeakLimiter
import io.github.asterlywin.navora.core.dspmath.PeakNormalizer
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import io.github.asterlywin.navora.core.dspmath.UserEqPreset
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.TrackSort

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class AppLanguage { SYSTEM, PERSIAN, ENGLISH }

/** Ready-made phase 5 themes. SHADOW_MASK is the approved identity default. */
enum class ReadyTheme { SHADOW_MASK, MIDNIGHT, CRIMSON, GRAPHITE, PORCELAIN }

/** Font families available without bundling font files. */
enum class AppFont { SYSTEM, SANS, SERIF, MONOSPACE }

/** Accent choices. Default is cold silver, the shadow-mask identity; no turquoise. */
enum class AccentColor(val argb: Long) {
    SILVER(0xFFC7CDD6),
    RED(0xFFE11D2E),
    ORANGE(0xFFFB8C00),
    AMBER(0xFFFFB300),
    GREEN(0xFF43A047),
    BLUE(0xFF1E88E5),
    INDIGO(0xFF3949AB),
    PURPLE(0xFF8E24AA),
    PINK(0xFFD81B60),
}

/**
 * Every user setting in one typed value. The schema is the single definition that backup
 * (phase 5) and the Windows version will read; persistence (DataStore on Android) is an
 * adapter over [toMap]/[fromMap], never a second definition.
 */
data class NavoraSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accent: AccentColor = AccentColor.SILVER,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val equalizer: EqualizerSettings = EqualizerSettings(),
    val replayGainMode: ReplayGainMode = ReplayGainMode.OFF,
    val replayGainPreampDb: Float = 0f,
    val replayGainPreventClipping: Boolean = true,
    /** Folder paths (MediaStore relative paths) excluded from the library. */
    val excludedFolders: Set<String> = emptySet(),
    val resumeOnStart: Boolean = true,
    val sleepTimerMinutes: Int = 0,
    // Phase 2: library / playlist / queue behaviour.
    val librarySort: TrackSort = TrackSort.TITLE,
    val librarySortAscending: Boolean = true,
    /** W4 library layout + thumbnail grid columns (2..6, audit §3-6). */
    val libraryLayout: LibraryLayout = LibraryLayout.ROWS,
    val libraryGridColumns: Int = 3,
    /** Folder paths pinned to the top of the library folders view. */
    val pinnedFolders: Set<String> = emptySet(),
    /** Automatic resume bookmark per track (long audiobooks). */
    val autoBookmark: Boolean = true,
    /** Default for new smart playlists: refresh when the library changes. */
    val smartPlaylistAutoUpdate: Boolean = true,
    /** Anti-repeat shuffle: avoid the same artist/album back to back. */
    val smartShuffle: Boolean = true,
    // Phase 3: full DSP. [equalizer]/ReplayGain fields above stay the stored
    // form; [dsp] is the aggregate the service consumes.
    val eqPreampDb: Float = 0f,
    val eqQuality: EqQuality = EqQuality.STANDARD,
    val eqUserPresetName: String? = null,
    val userEqPresets: List<UserEqPreset> = emptyList(),
    val limiterEnabled: Boolean = false,
    val limiterCeilingDb: Float = PeakLimiter.DEFAULT_CEILING_DB,
    val normalizerEnabled: Boolean = false,
    val normalizerTargetDb: Float = PeakNormalizer.DEFAULT_TARGET_DB,
    val balance: Float = 0f,
    val mono: Boolean = false,
    val speed: Float = 1f,
    val pitchSemitones: Float = 0f,
    val crossfadeMs: Long = 0L,
    val bitPerfect: Boolean = false,
    // Phase 4: files, tags, lyrics.
    /** Persisted SAF tree URIs the user added as music folders. */
    val safRoots: List<String> = emptyList(),
    /** Rescan SAF roots when the app starts. */
    val autoScanSaf: Boolean = true,
    /** Scan SAF subfolders recursively. */
    val scanSubfolders: Boolean = true,
    /** Prefer the sidecar .lrc/.txt over embedded lyrics. */
    val preferSidecarLyrics: Boolean = true,
    /** Show synced lyrics on the now-playing screen. */
    val showLyrics: Boolean = true,
    // Phase 5: controls, appearance, backup.
    val readyTheme: ReadyTheme = ReadyTheme.SHADOW_MASK,
    val fontChoice: AppFont = AppFont.SYSTEM,
    /** Text size as a percent of the system size, 85..130. */
    val textScalePercent: Int = 100,
    /** Resume playback when a wired headset is plugged in. */
    val resumeOnHeadsetConnect: Boolean = false,
    /** Pause when a wired headset is unplugged (audio-becoming-noisy). */
    val pauseOnHeadsetDisconnect: Boolean = true,
    /** Resume playback when a Bluetooth audio device connects. */
    val resumeOnBluetoothConnect: Boolean = false,
    /** Pause when a Bluetooth audio device disconnects. */
    val pauseOnBluetoothDisconnect: Boolean = true,
    /** Double-press of the headset button skips to the next track. */
    val headsetDoublePressNext: Boolean = true,
    /** Fast-forward / rewind step for extended control commands, seconds. */
    val seekStepSeconds: Int = 15,
    // Phase 6: radio and network sources. Server credentials are NOT here:
    // they live only in the Android Keystore-backed credential store and are
    // never part of settings or backup.
    /** Stream buffer target in seconds (radio/URL/network playback). */
    val streamBufferSeconds: Int = 15,
    /** Reconnect automatically when a stream drops. */
    val streamReconnect: Boolean = true,
    /** Reconnect attempts before giving up, 0..10 (backoff between tries). */
    val streamReconnectAttempts: Int = 5,
    /** Connect/read timeout for network sources, seconds. */
    val networkTimeoutSeconds: Int = 15,
    // Phase 7: online lyrics, updates, file themes. Internet stays opt-in:
    // nothing is fetched until the user enables it or taps the action.
    /** Fetch online lyrics (LRCLIB) automatically when local lyrics are missing. */
    val onlineLyricsAuto: Boolean = false,
    /** Highlight lyrics word by word while a line is sung. */
    val wordByWordLyrics: Boolean = true,
    /** Check GitHub for a Navora update when the app starts. */
    val updateCheckOnStart: Boolean = false,
    /** Installed file-theme id in use; null = a ready theme is active. */
    val activeFileThemeId: String? = null,
) {
    /** The phase-3 DSP aggregate, sanitized. */
    val dsp: DspSettings
        get() = DspSettings(
            equalizer = equalizer.copy(
                preampDb = eqPreampDb,
                quality = eqQuality,
                userPresetName = eqUserPresetName,
            ),
            replayGainMode = replayGainMode,
            replayGainPreampDb = replayGainPreampDb,
            replayGainPreventClipping = replayGainPreventClipping,
            limiterEnabled = limiterEnabled,
            limiterCeilingDb = limiterCeilingDb,
            normalizerEnabled = normalizerEnabled,
            normalizerTargetDb = normalizerTargetDb,
            balance = balance,
            mono = mono,
            speed = speed,
            pitchSemitones = pitchSemitones,
            crossfadeMs = crossfadeMs,
            bitPerfect = bitPerfect,
        ).sanitized()

    /** Applies a DSP-page edit back into the stored fields. */
    fun withDsp(dsp: DspSettings): NavoraSettings {
        val safe = dsp.sanitized()
        return copy(
            equalizer = safe.equalizer,
            replayGainMode = safe.replayGainMode,
            replayGainPreampDb = safe.replayGainPreampDb,
            replayGainPreventClipping = safe.replayGainPreventClipping,
            eqPreampDb = safe.equalizer.preampDb,
            eqQuality = safe.equalizer.quality,
            eqUserPresetName = safe.equalizer.userPresetName,
            limiterEnabled = safe.limiterEnabled,
            limiterCeilingDb = safe.limiterCeilingDb,
            normalizerEnabled = safe.normalizerEnabled,
            normalizerTargetDb = safe.normalizerTargetDb,
            balance = safe.balance,
            mono = safe.mono,
            speed = safe.speed,
            pitchSemitones = safe.pitchSemitones,
            crossfadeMs = safe.crossfadeMs,
            bitPerfect = safe.bitPerfect,
        )
    }

    fun toMap(): Map<String, String> = buildMap {
        put(KEY_THEME_MODE, themeMode.name)
        put(KEY_ACCENT, accent.name)
        put(KEY_LANGUAGE, language.name)
        put(KEY_EQ_ENABLED, equalizer.enabled.toString())
        put(KEY_EQ_PRESET, equalizer.preset.name)
        put(KEY_EQ_GAINS, equalizer.gainsDb.joinToString(","))
        put(KEY_RG_MODE, replayGainMode.name)
        put(KEY_RG_PREAMP, replayGainPreampDb.toString())
        put(KEY_RG_CLIP, replayGainPreventClipping.toString())
        put(KEY_EXCLUDED_FOLDERS, excludedFolders.joinToString("\n"))
        put(KEY_RESUME, resumeOnStart.toString())
        put(KEY_SLEEP_MINUTES, sleepTimerMinutes.toString())
        put(KEY_LIBRARY_SORT, librarySort.name)
        put(KEY_LIBRARY_SORT_ASC, librarySortAscending.toString())
        put(KEY_LIBRARY_LAYOUT, libraryLayout.name)
        put(KEY_LIBRARY_GRID_COLUMNS, libraryGridColumns.coerceIn(2, 6).toString())
        put(KEY_PINNED_FOLDERS, pinnedFolders.joinToString("\n"))
        put(KEY_AUTO_BOOKMARK, autoBookmark.toString())
        put(KEY_SMART_AUTO_UPDATE, smartPlaylistAutoUpdate.toString())
        put(KEY_SMART_SHUFFLE, smartShuffle.toString())
        put(KEY_EQ_PREAMP, eqPreampDb.toString())
        put(KEY_EQ_QUALITY, eqQuality.name)
        eqUserPresetName?.let { put(KEY_EQ_USER_PRESET, it) }
        put(KEY_USER_PRESETS, encodeUserPresets(userEqPresets))
        put(KEY_LIMITER_ENABLED, limiterEnabled.toString())
        put(KEY_LIMITER_CEILING, limiterCeilingDb.toString())
        put(KEY_NORMALIZER_ENABLED, normalizerEnabled.toString())
        put(KEY_NORMALIZER_TARGET, normalizerTargetDb.toString())
        put(KEY_BALANCE, balance.toString())
        put(KEY_MONO, mono.toString())
        put(KEY_SPEED, speed.toString())
        put(KEY_PITCH, pitchSemitones.toString())
        put(KEY_CROSSFADE_MS, crossfadeMs.toString())
        put(KEY_BIT_PERFECT, bitPerfect.toString())
        put(KEY_SAF_ROOTS, safRoots.joinToString("\n"))
        put(KEY_AUTO_SCAN_SAF, autoScanSaf.toString())
        put(KEY_SCAN_SUBFOLDERS, scanSubfolders.toString())
        put(KEY_PREFER_SIDECAR, preferSidecarLyrics.toString())
        put(KEY_SHOW_LYRICS, showLyrics.toString())
        put(KEY_READY_THEME, readyTheme.name)
        put(KEY_FONT_CHOICE, fontChoice.name)
        put(KEY_TEXT_SCALE, textScalePercent.toString())
        put(KEY_RESUME_HEADSET, resumeOnHeadsetConnect.toString())
        put(KEY_PAUSE_HEADSET, pauseOnHeadsetDisconnect.toString())
        put(KEY_RESUME_BLUETOOTH, resumeOnBluetoothConnect.toString())
        put(KEY_PAUSE_BLUETOOTH, pauseOnBluetoothDisconnect.toString())
        put(KEY_HEADSET_DOUBLE_NEXT, headsetDoublePressNext.toString())
        put(KEY_SEEK_STEP, seekStepSeconds.toString())
        put(KEY_STREAM_BUFFER, streamBufferSeconds.toString())
        put(KEY_STREAM_RECONNECT, streamReconnect.toString())
        put(KEY_STREAM_RECONNECT_ATTEMPTS, streamReconnectAttempts.toString())
        put(KEY_NETWORK_TIMEOUT, networkTimeoutSeconds.toString())
        put(KEY_ONLINE_LYRICS_AUTO, onlineLyricsAuto.toString())
        put(KEY_WORD_BY_WORD, wordByWordLyrics.toString())
        put(KEY_UPDATE_CHECK_START, updateCheckOnStart.toString())
        activeFileThemeId?.let { put(KEY_ACTIVE_FILE_THEME, it) }
    }

    companion object {
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_ACCENT = "accent"
        const val KEY_LANGUAGE = "language"
        const val KEY_EQ_ENABLED = "eq_enabled"
        const val KEY_EQ_PRESET = "eq_preset"
        const val KEY_EQ_GAINS = "eq_gains"
        const val KEY_RG_MODE = "replaygain_mode"
        const val KEY_RG_PREAMP = "replaygain_preamp_db"
        const val KEY_RG_CLIP = "replaygain_prevent_clipping"
        const val KEY_EXCLUDED_FOLDERS = "excluded_folders"
        const val KEY_RESUME = "resume_on_start"
        const val KEY_SLEEP_MINUTES = "sleep_timer_minutes"
        const val KEY_LIBRARY_SORT = "library_sort"
        const val KEY_LIBRARY_SORT_ASC = "library_sort_ascending"
        const val KEY_LIBRARY_LAYOUT = "library_layout"
        const val KEY_LIBRARY_GRID_COLUMNS = "library_grid_columns"
        const val KEY_PINNED_FOLDERS = "pinned_folders"
        const val KEY_AUTO_BOOKMARK = "auto_bookmark"
        const val KEY_SMART_AUTO_UPDATE = "smart_playlist_auto_update"
        const val KEY_SMART_SHUFFLE = "smart_shuffle"
        const val KEY_EQ_PREAMP = "eq_preamp_db"
        const val KEY_EQ_QUALITY = "eq_quality"
        const val KEY_EQ_USER_PRESET = "eq_user_preset_name"
        const val KEY_USER_PRESETS = "eq_user_presets"
        const val KEY_LIMITER_ENABLED = "limiter_enabled"
        const val KEY_LIMITER_CEILING = "limiter_ceiling_db"
        const val KEY_NORMALIZER_ENABLED = "normalizer_enabled"
        const val KEY_NORMALIZER_TARGET = "normalizer_target_db"
        const val KEY_BALANCE = "balance"
        const val KEY_MONO = "mono"
        const val KEY_SPEED = "speed"
        const val KEY_PITCH = "pitch_semitones"
        const val KEY_CROSSFADE_MS = "crossfade_ms"
        const val KEY_BIT_PERFECT = "bit_perfect"
        const val KEY_SAF_ROOTS = "saf_roots"
        const val KEY_AUTO_SCAN_SAF = "auto_scan_saf"
        const val KEY_SCAN_SUBFOLDERS = "scan_subfolders"
        const val KEY_PREFER_SIDECAR = "prefer_sidecar_lyrics"
        const val KEY_SHOW_LYRICS = "show_lyrics"
        const val KEY_READY_THEME = "ready_theme"
        const val KEY_FONT_CHOICE = "font_choice"
        const val KEY_TEXT_SCALE = "text_scale_percent"
        const val KEY_RESUME_HEADSET = "resume_on_headset_connect"
        const val KEY_PAUSE_HEADSET = "pause_on_headset_disconnect"
        const val KEY_RESUME_BLUETOOTH = "resume_on_bluetooth_connect"
        const val KEY_PAUSE_BLUETOOTH = "pause_on_bluetooth_disconnect"
        const val KEY_HEADSET_DOUBLE_NEXT = "headset_double_press_next"
        const val KEY_SEEK_STEP = "seek_step_seconds"
        const val KEY_STREAM_BUFFER = "stream_buffer_seconds"
        const val KEY_STREAM_RECONNECT = "stream_reconnect"
        const val KEY_STREAM_RECONNECT_ATTEMPTS = "stream_reconnect_attempts"
        const val KEY_NETWORK_TIMEOUT = "network_timeout_seconds"
        const val KEY_ONLINE_LYRICS_AUTO = "online_lyrics_auto"
        const val KEY_WORD_BY_WORD = "word_by_word_lyrics"
        const val KEY_UPDATE_CHECK_START = "update_check_on_start"
        const val KEY_ACTIVE_FILE_THEME = "active_file_theme_id"

        /** Tolerant reader: unknown or broken values fall back to defaults, never crash. */
        fun fromMap(map: Map<String, String>): NavoraSettings {
            val defaults = NavoraSettings()
            val rawGains = map[KEY_EQ_GAINS]
                ?.split(",")
                ?.map { it.trim().toFloatOrNull()?.takeIf { v -> v.isFinite() } }
            val eqEnabled = map[KEY_EQ_ENABLED]?.toBooleanStrictOrNull()
                ?: defaults.equalizer.enabled
            val eqPreset = enumOrDefault(map[KEY_EQ_PRESET], defaults.equalizer.preset)
            // Phase 1 stored 10 gains; map that curve onto the 20 bands so
            // the user's sound survives. Anything else broken falls back.
            val equalizer = when {
                rawGains != null && rawGains.size == EqualizerSettings.BANDS_HZ.size &&
                    rawGains.all { it != null } -> EqualizerSettings(
                    enabled = eqEnabled,
                    preset = eqPreset,
                    gainsDb = rawGains.filterNotNull().map {
                        it.coerceIn(-EqualizerSettings.MAX_GAIN_DB, EqualizerSettings.MAX_GAIN_DB)
                    },
                )
                rawGains != null && rawGains.size == EqualizerSettings.LEGACY_BANDS_HZ.size &&
                    rawGains.all { it != null } -> EqualizerSettings.fromLegacy10Band(
                    enabled = eqEnabled,
                    preset = eqPreset,
                    gainsDb = rawGains.filterNotNull(),
                )
                else -> defaults.equalizer.copy(enabled = eqEnabled)
            }
            val parsed = NavoraSettings(
                themeMode = enumOrDefault(map[KEY_THEME_MODE], defaults.themeMode),
                accent = enumOrDefault(map[KEY_ACCENT], defaults.accent),
                language = enumOrDefault(map[KEY_LANGUAGE], defaults.language),
                equalizer = equalizer,
                replayGainMode = enumOrDefault(map[KEY_RG_MODE], defaults.replayGainMode),
                // "NaN"/"Infinity" parse as floats and coerceIn keeps NaN;
                // a NaN slider value crashes Compose, so reject non-finite.
                replayGainPreampDb = map[KEY_RG_PREAMP]?.toFloatOrNull()
                    ?.takeIf { it.isFinite() }?.coerceIn(-15f, 15f)
                    ?: defaults.replayGainPreampDb,
                replayGainPreventClipping = map[KEY_RG_CLIP]?.toBooleanStrictOrNull()
                    ?: defaults.replayGainPreventClipping,
                excludedFolders = map[KEY_EXCLUDED_FOLDERS]
                    ?.split("\n")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
                    ?: defaults.excludedFolders,
                resumeOnStart = map[KEY_RESUME]?.toBooleanStrictOrNull() ?: defaults.resumeOnStart,
                sleepTimerMinutes = map[KEY_SLEEP_MINUTES]?.toIntOrNull()
                    ?.coerceIn(0, 24 * 60) ?: defaults.sleepTimerMinutes,
                librarySort = enumOrDefault(map[KEY_LIBRARY_SORT], defaults.librarySort),
                librarySortAscending = map[KEY_LIBRARY_SORT_ASC]?.toBooleanStrictOrNull()
                    ?: defaults.librarySortAscending,
                libraryLayout = enumOrDefault(map[KEY_LIBRARY_LAYOUT], defaults.libraryLayout),
                libraryGridColumns = (map[KEY_LIBRARY_GRID_COLUMNS]?.toIntOrNull()
                    ?: defaults.libraryGridColumns).coerceIn(2, 6),
                pinnedFolders = map[KEY_PINNED_FOLDERS]
                    ?.split("\n")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
                    ?: defaults.pinnedFolders,
                autoBookmark = map[KEY_AUTO_BOOKMARK]?.toBooleanStrictOrNull()
                    ?: defaults.autoBookmark,
                smartPlaylistAutoUpdate = map[KEY_SMART_AUTO_UPDATE]?.toBooleanStrictOrNull()
                    ?: defaults.smartPlaylistAutoUpdate,
                smartShuffle = map[KEY_SMART_SHUFFLE]?.toBooleanStrictOrNull()
                    ?: defaults.smartShuffle,
                eqPreampDb = finiteFloat(map[KEY_EQ_PREAMP], defaults.eqPreampDb)
                    .coerceIn(-EqualizerSettings.MAX_GAIN_DB, EqualizerSettings.MAX_GAIN_DB),
                eqQuality = enumOrDefault(map[KEY_EQ_QUALITY], defaults.eqQuality),
                eqUserPresetName = map[KEY_EQ_USER_PRESET]
                    ?.trim()?.take(UserEqPreset.MAX_NAME_LENGTH)?.takeIf { it.isNotEmpty() }
                    ?.takeIf { equalizer.preset == EqualizerPreset.USER },
                userEqPresets = decodeUserPresets(map[KEY_USER_PRESETS]),
                limiterEnabled = map[KEY_LIMITER_ENABLED]?.toBooleanStrictOrNull()
                    ?: defaults.limiterEnabled,
                limiterCeilingDb = PeakLimiter.sanitizeCeilingDb(
                    finiteFloat(map[KEY_LIMITER_CEILING], defaults.limiterCeilingDb),
                ),
                normalizerEnabled = map[KEY_NORMALIZER_ENABLED]?.toBooleanStrictOrNull()
                    ?: defaults.normalizerEnabled,
                normalizerTargetDb = PeakNormalizer.sanitizeTargetDb(
                    finiteFloat(map[KEY_NORMALIZER_TARGET], defaults.normalizerTargetDb),
                ),
                balance = finiteFloat(map[KEY_BALANCE], defaults.balance).coerceIn(-1f, 1f),
                mono = map[KEY_MONO]?.toBooleanStrictOrNull() ?: defaults.mono,
                speed = DspSettings.sanitizeSpeed(finiteFloat(map[KEY_SPEED], defaults.speed)),
                pitchSemitones = DspSettings.sanitizePitch(
                    finiteFloat(map[KEY_PITCH], defaults.pitchSemitones),
                ),
                crossfadeMs = (map[KEY_CROSSFADE_MS]?.toLongOrNull() ?: defaults.crossfadeMs)
                    .coerceIn(0L, 12_000L),
                bitPerfect = map[KEY_BIT_PERFECT]?.toBooleanStrictOrNull()
                    ?: defaults.bitPerfect,
                safRoots = map[KEY_SAF_ROOTS]
                    ?.split("\n")?.map { it.trim() }
                    ?.filter { it.startsWith("content://") }
                    ?.distinct()?.take(32)
                    ?: defaults.safRoots,
                autoScanSaf = map[KEY_AUTO_SCAN_SAF]?.toBooleanStrictOrNull()
                    ?: defaults.autoScanSaf,
                scanSubfolders = map[KEY_SCAN_SUBFOLDERS]?.toBooleanStrictOrNull()
                    ?: defaults.scanSubfolders,
                preferSidecarLyrics = map[KEY_PREFER_SIDECAR]?.toBooleanStrictOrNull()
                    ?: defaults.preferSidecarLyrics,
                showLyrics = map[KEY_SHOW_LYRICS]?.toBooleanStrictOrNull()
                    ?: defaults.showLyrics,
                readyTheme = enumOrDefault(map[KEY_READY_THEME], defaults.readyTheme),
                fontChoice = enumOrDefault(map[KEY_FONT_CHOICE], defaults.fontChoice),
                textScalePercent = (map[KEY_TEXT_SCALE]?.toIntOrNull()
                    ?: defaults.textScalePercent).coerceIn(85, 130),
                resumeOnHeadsetConnect = map[KEY_RESUME_HEADSET]?.toBooleanStrictOrNull()
                    ?: defaults.resumeOnHeadsetConnect,
                pauseOnHeadsetDisconnect = map[KEY_PAUSE_HEADSET]?.toBooleanStrictOrNull()
                    ?: defaults.pauseOnHeadsetDisconnect,
                resumeOnBluetoothConnect = map[KEY_RESUME_BLUETOOTH]?.toBooleanStrictOrNull()
                    ?: defaults.resumeOnBluetoothConnect,
                pauseOnBluetoothDisconnect = map[KEY_PAUSE_BLUETOOTH]?.toBooleanStrictOrNull()
                    ?: defaults.pauseOnBluetoothDisconnect,
                headsetDoublePressNext = map[KEY_HEADSET_DOUBLE_NEXT]?.toBooleanStrictOrNull()
                    ?: defaults.headsetDoublePressNext,
                seekStepSeconds = (map[KEY_SEEK_STEP]?.toIntOrNull()
                    ?: defaults.seekStepSeconds).coerceIn(5, 60),
                streamBufferSeconds = (map[KEY_STREAM_BUFFER]?.toIntOrNull()
                    ?: defaults.streamBufferSeconds).coerceIn(2, 120),
                streamReconnect = map[KEY_STREAM_RECONNECT]?.toBooleanStrictOrNull()
                    ?: defaults.streamReconnect,
                streamReconnectAttempts = (map[KEY_STREAM_RECONNECT_ATTEMPTS]?.toIntOrNull()
                    ?: defaults.streamReconnectAttempts).coerceIn(0, 10),
                networkTimeoutSeconds = (map[KEY_NETWORK_TIMEOUT]?.toIntOrNull()
                    ?: defaults.networkTimeoutSeconds).coerceIn(3, 60),
                onlineLyricsAuto = map[KEY_ONLINE_LYRICS_AUTO]?.toBooleanStrictOrNull()
                    ?: defaults.onlineLyricsAuto,
                wordByWordLyrics = map[KEY_WORD_BY_WORD]?.toBooleanStrictOrNull()
                    ?: defaults.wordByWordLyrics,
                updateCheckOnStart = map[KEY_UPDATE_CHECK_START]?.toBooleanStrictOrNull()
                    ?: defaults.updateCheckOnStart,
                // Theme ids are slugs; anything else (paths, traversal) is dropped.
                activeFileThemeId = map[KEY_ACTIVE_FILE_THEME]
                    ?.trim()?.take(48)
                    ?.takeIf { it.matches(Regex("[a-z0-9][a-z0-9-]*")) },
            )
            // Preamp/quality/user-preset live in their own keys; fold them
            // back into the equalizer value so round trips are exact.
            return parsed.copy(
                equalizer = parsed.equalizer.copy(
                    preampDb = parsed.eqPreampDb,
                    quality = parsed.eqQuality,
                    userPresetName = parsed.eqUserPresetName,
                ),
            )
        }

        private fun finiteFloat(raw: String?, default: Float): Float =
            raw?.toFloatOrNull()?.takeIf { it.isFinite() } ?: default

        /**
         * User presets as lines of `name\tgains\tpreamp`; the name is
         * percent-encoded so tabs/newlines in it cannot break the format.
         */
        internal fun encodeUserPresets(presets: List<UserEqPreset>): String =
            presets.take(UserEqPreset.MAX_PRESETS).joinToString("\n") { preset ->
                val name = preset.name.encodeToByteArray().joinToString("") { byte ->
                    val b = byte.toInt() and 0xFF
                    if (b in 0x21..0x7E && b != '%'.code) b.toChar().toString()
                    else "%%%02X".format(b)
                }
                "$name\t${preset.gainsDb.joinToString(",")}\t${preset.preampDb}"
            }

        internal fun decodeUserPresets(raw: String?): List<UserEqPreset> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.split("\n").mapNotNull { line ->
                val parts = line.split("\t")
                if (parts.size != 3) return@mapNotNull null
                val name = decodePercent(parts[0])
                    ?.trim()?.take(UserEqPreset.MAX_NAME_LENGTH)
                    ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val gains = parts[1].split(",")
                    .map { it.trim().toFloatOrNull()?.takeIf { v -> v.isFinite() } }
                if (gains.size != EqualizerSettings.BANDS_HZ.size || gains.any { it == null }) {
                    return@mapNotNull null
                }
                UserEqPreset(
                    name = name,
                    gainsDb = gains.filterNotNull().map {
                        it.coerceIn(-EqualizerSettings.MAX_GAIN_DB, EqualizerSettings.MAX_GAIN_DB)
                    },
                    preampDb = finiteFloat(parts[2], 0f)
                        .coerceIn(-EqualizerSettings.MAX_GAIN_DB, EqualizerSettings.MAX_GAIN_DB),
                )
            }.distinctBy { it.name }.take(UserEqPreset.MAX_PRESETS)
        }

        private fun decodePercent(raw: String): String? {
            val bytes = mutableListOf<Byte>()
            var i = 0
            while (i < raw.length) {
                if (raw[i] == '%') {
                    if (i + 2 >= raw.length) return null
                    val value = raw.substring(i + 1, i + 3).toIntOrNull(16) ?: return null
                    bytes.add(value.toByte())
                    i += 3
                } else {
                    bytes.add(raw[i].code.toByte())
                    i++
                }
            }
            return runCatching { bytes.toByteArray().decodeToString() }.getOrNull()
        }

        private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T =
            raw?.let { value -> enumValues<T>().firstOrNull { it.name == value } } ?: default
    }
}
