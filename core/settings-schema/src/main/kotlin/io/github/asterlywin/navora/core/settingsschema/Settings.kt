package io.github.asterlywin.navora.core.settingsschema

import io.github.asterlywin.navora.core.dspmath.EqualizerPreset
import io.github.asterlywin.navora.core.dspmath.EqualizerSettings
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import io.github.asterlywin.navora.core.model.TrackSort

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class AppLanguage { SYSTEM, PERSIAN, ENGLISH }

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
    /** Automatic resume bookmark per track (long audiobooks). */
    val autoBookmark: Boolean = true,
    /** Default for new smart playlists: refresh when the library changes. */
    val smartPlaylistAutoUpdate: Boolean = true,
    /** Anti-repeat shuffle: avoid the same artist/album back to back. */
    val smartShuffle: Boolean = true,
) {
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
        put(KEY_AUTO_BOOKMARK, autoBookmark.toString())
        put(KEY_SMART_AUTO_UPDATE, smartPlaylistAutoUpdate.toString())
        put(KEY_SMART_SHUFFLE, smartShuffle.toString())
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
        const val KEY_AUTO_BOOKMARK = "auto_bookmark"
        const val KEY_SMART_AUTO_UPDATE = "smart_playlist_auto_update"
        const val KEY_SMART_SHUFFLE = "smart_shuffle"

        /** Tolerant reader: unknown or broken values fall back to defaults, never crash. */
        fun fromMap(map: Map<String, String>): NavoraSettings {
            val defaults = NavoraSettings()
            val gains = map[KEY_EQ_GAINS]
                ?.split(",")
                ?.mapNotNull { it.trim().toFloatOrNull()?.takeIf { v -> v.isFinite() } }
                ?.takeIf { it.size == EqualizerSettings.BANDS_HZ.size }
                ?: defaults.equalizer.gainsDb
            return NavoraSettings(
                themeMode = enumOrDefault(map[KEY_THEME_MODE], defaults.themeMode),
                accent = enumOrDefault(map[KEY_ACCENT], defaults.accent),
                language = enumOrDefault(map[KEY_LANGUAGE], defaults.language),
                equalizer = EqualizerSettings(
                    enabled = map[KEY_EQ_ENABLED]?.toBooleanStrictOrNull() ?: defaults.equalizer.enabled,
                    preset = enumOrDefault(map[KEY_EQ_PRESET], defaults.equalizer.preset),
                    gainsDb = gains.map { it.coerceIn(-EqualizerSettings.MAX_GAIN_DB, EqualizerSettings.MAX_GAIN_DB) },
                ),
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
                autoBookmark = map[KEY_AUTO_BOOKMARK]?.toBooleanStrictOrNull()
                    ?: defaults.autoBookmark,
                smartPlaylistAutoUpdate = map[KEY_SMART_AUTO_UPDATE]?.toBooleanStrictOrNull()
                    ?: defaults.smartPlaylistAutoUpdate,
                smartShuffle = map[KEY_SMART_SHUFFLE]?.toBooleanStrictOrNull()
                    ?: defaults.smartShuffle,
            )
        }

        private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T =
            raw?.let { value -> enumValues<T>().firstOrNull { it.name == value } } ?: default
    }
}
