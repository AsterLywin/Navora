package io.github.asterlywin.navora.core.settingsschema

import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.EqQuality
import io.github.asterlywin.navora.core.dspmath.EqualizerPreset
import io.github.asterlywin.navora.core.dspmath.EqualizerSettings
import io.github.asterlywin.navora.core.dspmath.PeakLimiter
import io.github.asterlywin.navora.core.dspmath.PeakNormalizer
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import io.github.asterlywin.navora.core.dspmath.UserEqPreset
import io.github.asterlywin.navora.core.model.FileBrowserSort
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.PlayedState
import io.github.asterlywin.navora.core.model.PlaylistManagerSort
import io.github.asterlywin.navora.core.model.SortTemplate
import io.github.asterlywin.navora.core.model.TrackFilter
import io.github.asterlywin.navora.core.model.TrackSort

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class AppLanguage { SYSTEM, PERSIAN, ENGLISH }

/** Selectable action for volume-button double-press and headset presses. */
enum class ButtonAction { NONE, PLAY_PAUSE, NEXT, PREVIOUS, SEEK_FORWARD, SEEK_BACK, STOP, FAVORITE }

/** W5: requested screen orientation; SYSTEM follows the device. */
enum class ScreenOrientation { SYSTEM, PORTRAIT, LANDSCAPE }

/**
 * What a cold service start does with the restored queue (audit item 12).
 * The queue and position are always restored; this only decides the
 * first moments after that:
 * - [RESUME]: continue exactly where playback left off, playing
 *   (the old `resumeOnStart = true`).
 * - [PAUSE]: restore paused at the saved position (old `false`).
 * - [PLAY]: restart the current track from its beginning, playing.
 * - [SHUFFLE]: turn shuffle on for the restored queue and play.
 * An explicit command (widget play, headset, Auto) always wins over
 * this: it is only the no-command cold-start behaviour.
 */
enum class StartAction { RESUME, PAUSE, PLAY, SHUFFLE }

/**
 * The start action that actually applies. The settings UI still edits
 * the legacy [NavoraSettings.resumeOnStart] toggle, so that toggle
 * overrides the RESUME/PAUSE pair (toggling it must never be a no-op);
 * PLAY/SHUFFLE are explicit choices the toggle does not erase. When
 * the UI gains a start-action picker it should write both fields.
 */
fun effectiveStartAction(resumeOnStart: Boolean, startAction: StartAction): StartAction =
    when (startAction) {
        StartAction.RESUME -> if (resumeOnStart) StartAction.RESUME else StartAction.PAUSE
        StartAction.PAUSE -> if (resumeOnStart) StartAction.RESUME else StartAction.PAUSE
        StartAction.PLAY, StartAction.SHUFFLE -> startAction
    }

/**
 * W5: User-Agent sent for radio/stream requests. Applies to stream playback
 * (radio + HTTP network playback), WebDAV and radio playlist/directory
 * fetches. LRCLIB and the GitHub update check deliberately keep Navora's
 * honest identifying User-Agent instead: both services ask clients to
 * identify themselves, and a browser identity there would be a lie.
 */
enum class UserAgentChoice {
    NAVORA,
    BROWSER,
    ;

    /** The exact header value for this choice. */
    fun headerValue(): String = when (this) {
        NAVORA -> NAVORA_USER_AGENT
        BROWSER -> BROWSER_USER_AGENT
    }

    companion object {
        const val NAVORA_USER_AGENT = "Navora"

        /** A common mobile browser UA, for streams that refuse players. */
        const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

        /** Header-safe form of an arbitrary UA string; blank becomes Navora. */
        fun sanitize(raw: String): String =
            raw.filter { it >= ' ' && it != '\u007F' }.trim().take(256)
                .ifBlank { NAVORA_USER_AGENT }
    }
}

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
    /**
     * Downloaded language pack code (e.g. "ar"); empty = built-in
     * [language] applies. A pack overrides English per key with
     * English fallback; fa/en themselves are never packs.
     */
    val languagePackCode: String = "",
    /** System-language pack prompts the user dismissed, by code. */
    val dismissedLanguagePrompts: Set<String> = emptySet(),
    val equalizer: EqualizerSettings = EqualizerSettings(),
    val replayGainMode: ReplayGainMode = ReplayGainMode.OFF,
    val replayGainPreampDb: Float = 0f,
    val replayGainPreventClipping: Boolean = true,
    /** Folder paths (MediaStore relative paths) excluded from the library. */
    val excludedFolders: Set<String> = emptySet(),
    val resumeOnStart: Boolean = false,
    /** Cold-start behaviour for the restored queue; see [StartAction].
     *  Default PAUSE: opening the app must never start music by itself
     *  (Aster, 0.5.0 — the old RESUME default only became audible once
     *  the cold-start settings load made the service honour it). */
    val startAction: StartAction = StartAction.PAUSE,
    /** True only after the user picks a start action in settings.
     *  Maps written before this marker existed carry the old RESUME
     *  default indistinguishable from an explicit choice, so
     *  [fromMap] treats an unmarked map as never-chosen and restores
     *  paused once; the picker sets this and the choice then sticks. */
    val startActionChosen: Boolean = false,
    val sleepTimerMinutes: Int = 0,
    // Phase 2: library / playlist / queue behaviour.
    val librarySort: TrackSort = TrackSort.TITLE,
    val librarySortAscending: Boolean = true,
    /**
     * Per-view library sort (audit §4-1: library sort depends on the view),
     * keyed by library tab name. Missing tabs use their view default;
     * [librarySort] stays the songs/favorites seed + settings-page value.
     */
    val libraryTabSorts: Map<String, Pair<TrackSort, Boolean>> = emptyMap(),
    /** Persisted library filter (favorites/rating/genre/format/…). */
    val libraryFilter: TrackFilter = TrackFilter.EMPTY,
    /** W4 library layout + thumbnail grid columns (2..6, audit §3-6).
     *  Legacy/global value: seed for tabs with no per-tab entry and the
     *  value older builds read. */
    val libraryLayout: LibraryLayout = LibraryLayout.ROWS,
    /**
     * Per-tab library layout (rows/cards/thumbnails), keyed by library
     * tab name. Missing tabs fall back to [libraryLayout] (albums to
     * cards, their historical grid). Choosing cards on Tracks must not
     * flip every other tab, and must survive restart per tab.
     */
    val libraryTabLayouts: Map<String, LibraryLayout> = emptyMap(),
    val libraryGridColumns: Int = 3,
    /** Folder paths pinned to the top of the library folders view. */
    val pinnedFolders: Set<String> = emptySet(),
    /** Library tabs where grouping headers are off (view sheet). */
    val libraryGroupingOffTabs: Set<String> = emptySet(),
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
    /** Automatic (track-end) crossfade length; 0 = gapless. */
    val crossfadeMs: Long = 0L,
    /**
     * Manual-skip crossfade (audit item 12): when on, pressing
     * next/previous while playing crossfades with its own length
     * ([manualCrossfadeMs]) instead of cutting. Separate from the
     * automatic length above; off by default so a skip stays instant
     * unless the user asks for the blend.
     */
    val manualCrossfadeEnabled: Boolean = false,
    /** Manual-skip crossfade length ms, 0..12000. */
    val manualCrossfadeMs: Long = 3_000L,
    /**
     * Silence inserted between tracks on natural advance, ms
     * 0..30000; 0 = gapless. While on, the player holds only the
     * current track (advance is service-driven), so automatic
     * crossfade and gapless joins do not apply.
     */
    val pauseBetweenTracksMs: Int = 0,
    /**
     * Previous button: restart the track when the position is past
     * this many seconds, else go to the previous track. 0..30;
     * 0 = always restart (whenever the position is past 0).
     */
    val previousRestartThresholdSeconds: Int = 3,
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
    // W5: appearance / library / playback / network / auto miscellany.
    /** Keep the screen awake while Navora is in the foreground. */
    val keepScreenOn: Boolean = false,
    /** Hide the status bar while Navora is in the foreground. */
    val hideStatusBar: Boolean = false,
    val orientation: ScreenOrientation = ScreenOrientation.SYSTEM,
    /** Apply the night theme on a daily schedule (see [isNightAt]). */
    val nightScheduleEnabled: Boolean = false,
    /** Night schedule start hour, 0..23. */
    val nightStartHour: Int = 22,
    /** Night schedule end hour (exclusive), 0..23. */
    val nightEndHour: Int = 7,
    /** Rescan the library when the system media store changes. */
    val scanOnMediaChange: Boolean = true,
    /** Skip tracks shorter than this many seconds, 0..120; 0 = off. */
    val skipShortTracksSeconds: Int = 0,
    /** Show hidden (dot-prefixed) folders in the folder browser. */
    val showHiddenFolders: Boolean = false,
    /** Show track numbers in playlists. */
    val playlistShowNumbers: Boolean = false,
    /** Ask for a name when creating a playlist. */
    val askPlaylistName: Boolean = true,
    /** Auto-bookmark only tracks at least this long, seconds 0..3600; 0 = always. */
    val autoBookmarkThresholdSeconds: Int = 0,
    /** Jump back a little when resuming after a long pause. */
    val jumpBackAfterLongPause: Boolean = false,
    /** Pause playback when the volume is muted. */
    val pauseOnMute: Boolean = false,
    /** Resume playback when the volume is unmuted. */
    val playOnUnmute: Boolean = false,
    /** Triple-press of the headset button goes to the previous track. */
    val headsetTriplePressPrev: Boolean = true,
    val userAgent: UserAgentChoice = UserAgentChoice.NAVORA,
    /** Close the app after this many idle minutes, 0..240; 0 = never. */
    val autoCloseIdleMinutes: Int = 0,
    /** Start playing imported files immediately after import. */
    val importPlayImmediately: Boolean = true,
    /** Show the library root in Android Auto. */
    val showLibraryInAuto: Boolean = true,
    /** Show favorites in Android Auto. */
    val showFavoritesInAuto: Boolean = true,
    /** Show folders in Android Auto. */
    val showFoldersInAuto: Boolean = true,
    // W6: configurable cover gestures + shake (audit §4-6).
    /** Master switch for cover/mini-player gestures. */
    val gesturesEnabled: Boolean = true,
    /** Slot -> action assignment; missing slots use the reference player defaults. */
    val gestureActions: Map<GestureSlot, GestureAction> = DEFAULT_GESTURE_ACTIONS,
    /** Shake the phone for the next track (off by default). */
    val shakeEnabled: Boolean = false,
    /** Shake sensitivity 1..10; higher = easier to trigger. */
    val shakeSensitivity: Int = 5,
    // W7 managers (audit §3-7/§3-10): persisted list orders.
    val playlistManagerSort: PlaylistManagerSort = PlaylistManagerSort.NAME,
    val fileBrowserSort: FileBrowserSort = FileBrowserSort.NAME,
    val fileBrowserSortAscending: Boolean = true,
    /** Last the reference player sorting template + Reverse used on a playlist (audit §4-1). */
    val playlistSortTemplate: SortTemplate = SortTemplate.DISPLAYED_TEXT,
    val playlistSortReverse: Boolean = false,
    /** Play/pause fade duration ms, 0..3000; 0 = instant (the reference player fade). */
    val playPauseFadeMs: Int = 300,
    /** Volume-up double-press action inside the app; NONE = volume only. */
    val volumeUpDoublePress: ButtonAction = ButtonAction.NONE,
    /** Volume-down double-press action inside the app; NONE = volume only. */
    val volumeDownDoublePress: ButtonAction = ButtonAction.NONE,
    /** Headset single/double/triple press actions (defaults = old behaviour). */
    val headsetSinglePress: ButtonAction = ButtonAction.PLAY_PAUSE,
    val headsetDoublePress: ButtonAction = ButtonAction.NEXT,
    val headsetTriplePress: ButtonAction = ButtonAction.PREVIOUS,
    /** Recent SAF copy/move destination tree URIs, newest first, max 5. */
    val recentDestinations: List<String> = emptyList(),
    // Batch E appearance (audit 15/16): separate day/night themes, whole-UI
    // scale, forced layout, adaptive cover tint, notification buttons.
    /** Paint day and night slots with different themes (see Appearance.kt). */
    val separateDayNightThemes: Boolean = false,
    /** Ready theme for the day slot when [separateDayNightThemes] is on. */
    val dayReadyTheme: ReadyTheme = ReadyTheme.PORCELAIN,
    /** Ready theme for the night slot; also the schedule-night fallback. */
    val nightReadyTheme: ReadyTheme = ReadyTheme.SHADOW_MASK,
    /** File theme for the day slot (wins over [dayReadyTheme] when set). */
    val dayFileThemeId: String? = null,
    /** File theme for the night slot (wins over [nightReadyTheme] when set). */
    val nightFileThemeId: String? = null,
    /** Tint the theme accent/background from the current cover art. */
    val adaptiveCoverTint: Boolean = false,
    /** Whole-UI scale percent, 85..130 (density, not just text). */
    val uiScalePercent: Int = 100,
    /** Force phone/tablet layout instead of following the window width. */
    val layoutForce: LayoutForce = LayoutForce.AUTO,
    /** Extra notification buttons shown beside the fixed transport. */
    val notificationButtons: Set<NotificationButton> =
        AppearanceLogic.DEFAULT_NOTIFICATION_BUTTONS,
    // Batch D (audit 12/18/19): auto EQ by genre, on-the-fly ReplayGain
    // analysis for untagged local files, play-count threshold, scrobble.
    /** Switch the EQ preset automatically from the track's genre tag. */
    val eqAutoByGenre: Boolean = false,
    /** Analyze untagged local files for ReplayGain while they play. */
    val replayGainAnalyze: Boolean = false,
    /** Seconds of listening that count as one play, 1..600 (classic-style). */
    val playCountThresholdSeconds: Int = 30,
    /** Broadcast scrobble intents for Last.fm scrobbler apps. */
    val scrobbleEnabled: Boolean = false,
    /**
     * Layout skin preset (arrangement, not colours — themes paint,
     * skins arrange; see LayoutSkin.kt). CLASSIC is the shipped
     * classic-structure layout, so existing installs see no change.
     */
    val layoutSkin: LayoutSkin = LayoutSkin.CLASSIC,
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
            eqAutoByGenre = eqAutoByGenre,
            replayGainAnalyze = replayGainAnalyze,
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
            eqAutoByGenre = safe.eqAutoByGenre,
            replayGainAnalyze = safe.replayGainAnalyze,
        )
    }

    /**
     * Whether [hour] (0..23, normalized if outside) falls in the night
     * schedule. The range wraps past midnight (22..7 covers 22, 23, 0..6);
     * the end hour is exclusive and start == end means never night.
     */
    fun isNightAt(hour: Int): Boolean {
        if (!nightScheduleEnabled) return false
        val start = nightStartHour.coerceIn(0, 23)
        val end = nightEndHour.coerceIn(0, 23)
        if (start == end) return false
        val h = ((hour % 24) + 24) % 24
        return if (start < end) h in start until end else h >= start || h < end
    }

    fun toMap(): Map<String, String> = buildMap {
        put(KEY_THEME_MODE, themeMode.name)
        put(KEY_ACCENT, accent.name)
        put(KEY_LANGUAGE, language.name)
        put(KEY_LANGUAGE_PACK, languagePackCode)
        put(KEY_DISMISSED_LANGUAGE_PROMPTS, dismissedLanguagePrompts.joinToString(","))
        put(KEY_EQ_ENABLED, equalizer.enabled.toString())
        put(KEY_EQ_PRESET, equalizer.preset.name)
        put(KEY_EQ_GAINS, equalizer.gainsDb.joinToString(","))
        put(KEY_RG_MODE, replayGainMode.name)
        put(KEY_RG_PREAMP, replayGainPreampDb.toString())
        put(KEY_RG_CLIP, replayGainPreventClipping.toString())
        put(KEY_EXCLUDED_FOLDERS, excludedFolders.joinToString("\n"))
        // The legacy key mirrors the effective action so an older
        // build reading this map still resumes/pauses correctly.
        put(KEY_RESUME, (effectiveStartAction(resumeOnStart, startAction) !=
            StartAction.PAUSE).toString())
        put(KEY_START_ACTION, startAction.name)
        put(KEY_START_ACTION_CHOSEN, startActionChosen.toString())
        put(KEY_SLEEP_MINUTES, sleepTimerMinutes.toString())
        put(KEY_LIBRARY_SORT, librarySort.name)
        put(KEY_LIBRARY_SORT_ASC, librarySortAscending.toString())
        put(KEY_LIBRARY_TAB_SORTS, encodeTabSorts(libraryTabSorts))
        put(KEY_LIBRARY_FILTER, encodeTrackFilter(libraryFilter))
        put(KEY_LIBRARY_LAYOUT, libraryLayout.name)
        put(KEY_LIBRARY_TAB_LAYOUTS, encodeTabLayouts(libraryTabLayouts))
        put(KEY_LIBRARY_GRID_COLUMNS, libraryGridColumns.coerceIn(2, 6).toString())
        put(KEY_PINNED_FOLDERS, pinnedFolders.joinToString("\n"))
        put(KEY_LIBRARY_GROUPING_OFF, libraryGroupingOffTabs.joinToString("\n"))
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
        put(KEY_MANUAL_CROSSFADE_ENABLED, manualCrossfadeEnabled.toString())
        put(KEY_MANUAL_CROSSFADE_MS, manualCrossfadeMs.coerceIn(0L, 12_000L).toString())
        put(KEY_PAUSE_BETWEEN_TRACKS_MS, pauseBetweenTracksMs.coerceIn(0, 30_000).toString())
        put(
            KEY_PREVIOUS_RESTART_THRESHOLD_SECONDS,
            previousRestartThresholdSeconds.coerceIn(0, 30).toString(),
        )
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
        put(KEY_KEEP_SCREEN_ON, keepScreenOn.toString())
        put(KEY_HIDE_STATUS_BAR, hideStatusBar.toString())
        put(KEY_ORIENTATION, orientation.name)
        put(KEY_NIGHT_SCHEDULE_ENABLED, nightScheduleEnabled.toString())
        put(KEY_NIGHT_START_HOUR, nightStartHour.toString())
        put(KEY_NIGHT_END_HOUR, nightEndHour.toString())
        put(KEY_SCAN_ON_MEDIA_CHANGE, scanOnMediaChange.toString())
        put(KEY_SKIP_SHORT_TRACKS_SECONDS, skipShortTracksSeconds.toString())
        put(KEY_SHOW_HIDDEN_FOLDERS, showHiddenFolders.toString())
        put(KEY_PLAYLIST_SHOW_NUMBERS, playlistShowNumbers.toString())
        put(KEY_ASK_PLAYLIST_NAME, askPlaylistName.toString())
        put(KEY_AUTO_BOOKMARK_THRESHOLD_SECONDS, autoBookmarkThresholdSeconds.toString())
        put(KEY_JUMP_BACK_AFTER_LONG_PAUSE, jumpBackAfterLongPause.toString())
        put(KEY_PAUSE_ON_MUTE, pauseOnMute.toString())
        put(KEY_PLAY_ON_UNMUTE, playOnUnmute.toString())
        put(KEY_HEADSET_TRIPLE_PRESS_PREV, headsetTriplePressPrev.toString())
        put(KEY_USER_AGENT, userAgent.name)
        put(KEY_AUTO_CLOSE_IDLE_MINUTES, autoCloseIdleMinutes.toString())
        put(KEY_IMPORT_PLAY_IMMEDIATELY, importPlayImmediately.toString())
        put(KEY_SHOW_LIBRARY_IN_AUTO, showLibraryInAuto.toString())
        put(KEY_SHOW_FAVORITES_IN_AUTO, showFavoritesInAuto.toString())
        put(KEY_SHOW_FOLDERS_IN_AUTO, showFoldersInAuto.toString())
        put(KEY_GESTURES_ENABLED, gesturesEnabled.toString())
        put(KEY_GESTURE_ACTIONS, encodeGestureActions(gestureActions))
        put(KEY_SHAKE_ENABLED, shakeEnabled.toString())
        put(KEY_SHAKE_SENSITIVITY, shakeSensitivity.coerceIn(1, 10).toString())
        put(KEY_PLAYLIST_MANAGER_SORT, playlistManagerSort.name)
        put(KEY_FILE_BROWSER_SORT, fileBrowserSort.name)
        put(KEY_FILE_BROWSER_SORT_ASC, fileBrowserSortAscending.toString())
        put(KEY_PLAYLIST_SORT_TEMPLATE, playlistSortTemplate.name)
        put(KEY_PLAYLIST_SORT_REVERSE, playlistSortReverse.toString())
        put(KEY_PLAY_PAUSE_FADE_MS, playPauseFadeMs.coerceIn(0, 3000).toString())
        put(KEY_VOLUME_UP_DOUBLE, volumeUpDoublePress.name)
        put(KEY_VOLUME_DOWN_DOUBLE, volumeDownDoublePress.name)
        put(KEY_HEADSET_SINGLE, headsetSinglePress.name)
        put(KEY_HEADSET_DOUBLE, headsetDoublePress.name)
        put(KEY_HEADSET_TRIPLE, headsetTriplePress.name)
        put(KEY_RECENT_DESTINATIONS, recentDestinations.take(5).joinToString("\n"))
        put(KEY_SEPARATE_DAY_NIGHT, separateDayNightThemes.toString())
        put(KEY_DAY_READY_THEME, dayReadyTheme.name)
        put(KEY_NIGHT_READY_THEME, nightReadyTheme.name)
        dayFileThemeId?.let { put(KEY_DAY_FILE_THEME, it) }
        nightFileThemeId?.let { put(KEY_NIGHT_FILE_THEME, it) }
        put(KEY_ADAPTIVE_COVER_TINT, adaptiveCoverTint.toString())
        put(KEY_UI_SCALE, AppearanceLogic.sanitizeUiScalePercent(uiScalePercent).toString())
        put(KEY_LAYOUT_FORCE, layoutForce.name)
        put(KEY_NOTIFICATION_BUTTONS, AppearanceLogic.encodeNotificationButtons(notificationButtons))
        put(KEY_EQ_AUTO_BY_GENRE, eqAutoByGenre.toString())
        put(KEY_RG_ANALYZE, replayGainAnalyze.toString())
        put(KEY_PLAY_COUNT_THRESHOLD_SECONDS, playCountThresholdSeconds.coerceIn(1, 600).toString())
        put(KEY_SCROBBLE_ENABLED, scrobbleEnabled.toString())
        put(KEY_LAYOUT_SKIN, layoutSkin.name)
    }

    companion object {
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_ACCENT = "accent"
        const val KEY_LANGUAGE = "language"
        const val KEY_LANGUAGE_PACK = "language_pack"
        const val KEY_DISMISSED_LANGUAGE_PROMPTS = "dismissed_language_prompts"
        const val KEY_EQ_ENABLED = "eq_enabled"
        const val KEY_EQ_PRESET = "eq_preset"
        const val KEY_EQ_GAINS = "eq_gains"
        const val KEY_RG_MODE = "replaygain_mode"
        const val KEY_RG_PREAMP = "replaygain_preamp_db"
        const val KEY_RG_CLIP = "replaygain_prevent_clipping"
        const val KEY_EXCLUDED_FOLDERS = "excluded_folders"
        const val KEY_RESUME = "resume_on_start"
        const val KEY_START_ACTION = "start_action"
        const val KEY_START_ACTION_CHOSEN = "start_action_chosen"
        const val KEY_SLEEP_MINUTES = "sleep_timer_minutes"
        const val KEY_LIBRARY_SORT = "library_sort"
        const val KEY_LIBRARY_SORT_ASC = "library_sort_ascending"
        const val KEY_LIBRARY_TAB_SORTS = "library_tab_sorts"
        const val KEY_LIBRARY_FILTER = "library_filter"
        const val KEY_LIBRARY_LAYOUT = "library_layout"
        const val KEY_LIBRARY_TAB_LAYOUTS = "library_tab_layouts"
        const val KEY_LIBRARY_GRID_COLUMNS = "library_grid_columns"
        const val KEY_PINNED_FOLDERS = "pinned_folders"
        const val KEY_LIBRARY_GROUPING_OFF = "library_grouping_off_tabs"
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
        const val KEY_MANUAL_CROSSFADE_ENABLED = "manual_crossfade_enabled"
        const val KEY_MANUAL_CROSSFADE_MS = "manual_crossfade_ms"
        const val KEY_PAUSE_BETWEEN_TRACKS_MS = "pause_between_tracks_ms"
        const val KEY_PREVIOUS_RESTART_THRESHOLD_SECONDS =
            "previous_restart_threshold_seconds"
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
        const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        const val KEY_HIDE_STATUS_BAR = "hide_status_bar"
        const val KEY_ORIENTATION = "orientation"
        const val KEY_NIGHT_SCHEDULE_ENABLED = "night_schedule_enabled"
        const val KEY_NIGHT_START_HOUR = "night_start_hour"
        const val KEY_NIGHT_END_HOUR = "night_end_hour"
        const val KEY_SCAN_ON_MEDIA_CHANGE = "scan_on_media_change"
        const val KEY_SKIP_SHORT_TRACKS_SECONDS = "skip_short_tracks_seconds"
        const val KEY_SHOW_HIDDEN_FOLDERS = "show_hidden_folders"
        const val KEY_PLAYLIST_SHOW_NUMBERS = "playlist_show_numbers"
        const val KEY_ASK_PLAYLIST_NAME = "ask_playlist_name"
        const val KEY_AUTO_BOOKMARK_THRESHOLD_SECONDS = "auto_bookmark_threshold_seconds"
        const val KEY_JUMP_BACK_AFTER_LONG_PAUSE = "jump_back_after_long_pause"
        const val KEY_PAUSE_ON_MUTE = "pause_on_mute"
        const val KEY_PLAY_ON_UNMUTE = "play_on_unmute"
        const val KEY_HEADSET_TRIPLE_PRESS_PREV = "headset_triple_press_prev"
        const val KEY_USER_AGENT = "user_agent"
        const val KEY_AUTO_CLOSE_IDLE_MINUTES = "auto_close_idle_minutes"
        const val KEY_IMPORT_PLAY_IMMEDIATELY = "import_play_immediately"
        const val KEY_SHOW_LIBRARY_IN_AUTO = "show_library_in_auto"
        const val KEY_SHOW_FAVORITES_IN_AUTO = "show_favorites_in_auto"
        const val KEY_SHOW_FOLDERS_IN_AUTO = "show_folders_in_auto"
        const val KEY_GESTURES_ENABLED = "gestures_enabled"
        const val KEY_GESTURE_ACTIONS = "gesture_actions"
        const val KEY_SHAKE_ENABLED = "shake_enabled"
        const val KEY_SHAKE_SENSITIVITY = "shake_sensitivity"
        const val KEY_PLAYLIST_MANAGER_SORT = "playlist_manager_sort"
        const val KEY_FILE_BROWSER_SORT = "file_browser_sort"
        const val KEY_FILE_BROWSER_SORT_ASC = "file_browser_sort_ascending"
        const val KEY_PLAYLIST_SORT_TEMPLATE = "playlist_sort_template"
        const val KEY_PLAYLIST_SORT_REVERSE = "playlist_sort_reverse"
        const val KEY_PLAY_PAUSE_FADE_MS = "play_pause_fade_ms"
        const val KEY_VOLUME_UP_DOUBLE = "volume_up_double_press"
        const val KEY_VOLUME_DOWN_DOUBLE = "volume_down_double_press"
        const val KEY_HEADSET_SINGLE = "headset_single_press"
        const val KEY_HEADSET_DOUBLE = "headset_double_press"
        const val KEY_HEADSET_TRIPLE = "headset_triple_press"
        const val KEY_RECENT_DESTINATIONS = "recent_destinations"
        const val KEY_SEPARATE_DAY_NIGHT = "separate_day_night_themes"
        const val KEY_DAY_READY_THEME = "day_ready_theme"
        const val KEY_NIGHT_READY_THEME = "night_ready_theme"
        const val KEY_DAY_FILE_THEME = "day_file_theme_id"
        const val KEY_NIGHT_FILE_THEME = "night_file_theme_id"
        const val KEY_ADAPTIVE_COVER_TINT = "adaptive_cover_tint"
        const val KEY_UI_SCALE = "ui_scale_percent"
        const val KEY_LAYOUT_FORCE = "layout_force"
        const val KEY_NOTIFICATION_BUTTONS = "notification_buttons"
        const val KEY_EQ_AUTO_BY_GENRE = "eq_auto_by_genre"
        const val KEY_RG_ANALYZE = "replaygain_analyze"
        const val KEY_PLAY_COUNT_THRESHOLD_SECONDS = "play_count_threshold_seconds"
        const val KEY_SCROBBLE_ENABLED = "scrobble_enabled"
        const val KEY_LAYOUT_SKIN = "layout_skin"

        /** Tolerant reader: unknown or broken values fall back to defaults, never crash. */
        fun fromMap(map: Map<String, String>): NavoraSettings {
            val defaults = NavoraSettings()
            val rawGains = map[KEY_EQ_GAINS]?.takeIf { it.length <= 4_096 }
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
                languagePackCode = map[KEY_LANGUAGE_PACK]
                    ?.trim()?.take(12)
                    ?.takeIf { it.matches(Regex("[a-z]{2,3}(-[A-Za-z]{2,4})?")) }
                    .orEmpty(),
                dismissedLanguagePrompts = map[KEY_DISMISSED_LANGUAGE_PROMPTS]
                    ?.split(",")?.map { it.trim() }
                    ?.filter { it.matches(Regex("[a-z]{2,3}(-[A-Za-z]{2,4})?")) }
                    ?.take(50)?.toSet()
                    ?: defaults.dismissedLanguagePrompts,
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
                    ?.split("\n")?.asSequence()?.map { it.trim().take(2_048) }
                    ?.filter { it.isNotEmpty() }?.take(1_000)?.toSet()
                    ?: defaults.excludedFolders,
                // One-time migration (0.5.0 autoplay): a map without
                // the chosen marker never recorded an explicit pick —
                // its RESUME/true is the old default, not consent — so
                // it restores paused. A marked map parses as written.
                resumeOnStart = if (map[KEY_START_ACTION_CHOSEN]
                    ?.toBooleanStrictOrNull() == true
                ) {
                    map[KEY_RESUME]?.toBooleanStrictOrNull()
                        ?: defaults.resumeOnStart
                } else {
                    false
                },
                startAction = if (map[KEY_START_ACTION_CHOSEN]
                    ?.toBooleanStrictOrNull() != true
                ) {
                    StartAction.PAUSE
                } else if (map[KEY_START_ACTION] == null) {
                    if (map[KEY_RESUME]?.toBooleanStrictOrNull()
                        ?: defaults.resumeOnStart
                    ) {
                        StartAction.RESUME
                    } else {
                        StartAction.PAUSE
                    }
                } else {
                    enumOrDefault(map[KEY_START_ACTION], defaults.startAction)
                },
                startActionChosen = map[KEY_START_ACTION_CHOSEN]
                    ?.toBooleanStrictOrNull() ?: false,
                sleepTimerMinutes = map[KEY_SLEEP_MINUTES]?.toIntOrNull()
                    ?.coerceIn(0, 24 * 60) ?: defaults.sleepTimerMinutes,
                librarySort = enumOrDefault(map[KEY_LIBRARY_SORT], defaults.librarySort),
                librarySortAscending = map[KEY_LIBRARY_SORT_ASC]?.toBooleanStrictOrNull()
                    ?: defaults.librarySortAscending,
                libraryTabSorts = decodeTabSorts(map[KEY_LIBRARY_TAB_SORTS]),
                libraryFilter = decodeTrackFilter(map[KEY_LIBRARY_FILTER]),
                libraryLayout = enumOrDefault(map[KEY_LIBRARY_LAYOUT], defaults.libraryLayout),
                libraryTabLayouts = decodeTabLayouts(map[KEY_LIBRARY_TAB_LAYOUTS]),
                libraryGridColumns = (map[KEY_LIBRARY_GRID_COLUMNS]?.toIntOrNull()
                    ?: defaults.libraryGridColumns).coerceIn(2, 6),
                pinnedFolders = map[KEY_PINNED_FOLDERS]
                    ?.split("\n")?.asSequence()?.map { it.trim().take(2_048) }
                    ?.filter { it.isNotEmpty() }?.take(1_000)?.toSet()
                    ?: defaults.pinnedFolders,
                libraryGroupingOffTabs = map[KEY_LIBRARY_GROUPING_OFF]
                    ?.split("\n")?.asSequence()?.map { it.trim().take(64) }
                    ?.filter { it.isNotEmpty() }?.take(16)?.toSet()
                    ?: defaults.libraryGroupingOffTabs,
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
                manualCrossfadeEnabled = map[KEY_MANUAL_CROSSFADE_ENABLED]
                    ?.toBooleanStrictOrNull() ?: defaults.manualCrossfadeEnabled,
                manualCrossfadeMs = (map[KEY_MANUAL_CROSSFADE_MS]?.toLongOrNull()
                    ?: defaults.manualCrossfadeMs).coerceIn(0L, 12_000L),
                pauseBetweenTracksMs = (map[KEY_PAUSE_BETWEEN_TRACKS_MS]?.toIntOrNull()
                    ?: defaults.pauseBetweenTracksMs).coerceIn(0, 30_000),
                previousRestartThresholdSeconds =
                    (map[KEY_PREVIOUS_RESTART_THRESHOLD_SECONDS]?.toIntOrNull()
                        ?: defaults.previousRestartThresholdSeconds).coerceIn(0, 30),
                bitPerfect = map[KEY_BIT_PERFECT]?.toBooleanStrictOrNull()
                    ?: defaults.bitPerfect,
                safRoots = map[KEY_SAF_ROOTS]
                    ?.split("\n")?.asSequence()?.map { it.trim().take(8_192) }
                    ?.filter { it.startsWith("content://") }
                    ?.distinct()?.take(32)?.toList()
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
                keepScreenOn = map[KEY_KEEP_SCREEN_ON]?.toBooleanStrictOrNull()
                    ?: defaults.keepScreenOn,
                hideStatusBar = map[KEY_HIDE_STATUS_BAR]?.toBooleanStrictOrNull()
                    ?: defaults.hideStatusBar,
                orientation = enumOrDefault(map[KEY_ORIENTATION], defaults.orientation),
                nightScheduleEnabled = map[KEY_NIGHT_SCHEDULE_ENABLED]
                    ?.toBooleanStrictOrNull() ?: defaults.nightScheduleEnabled,
                nightStartHour = (map[KEY_NIGHT_START_HOUR]?.toIntOrNull()
                    ?: defaults.nightStartHour).coerceIn(0, 23),
                nightEndHour = (map[KEY_NIGHT_END_HOUR]?.toIntOrNull()
                    ?: defaults.nightEndHour).coerceIn(0, 23),
                scanOnMediaChange = map[KEY_SCAN_ON_MEDIA_CHANGE]?.toBooleanStrictOrNull()
                    ?: defaults.scanOnMediaChange,
                skipShortTracksSeconds = (map[KEY_SKIP_SHORT_TRACKS_SECONDS]?.toIntOrNull()
                    ?: defaults.skipShortTracksSeconds).coerceIn(0, 120),
                showHiddenFolders = map[KEY_SHOW_HIDDEN_FOLDERS]?.toBooleanStrictOrNull()
                    ?: defaults.showHiddenFolders,
                playlistShowNumbers = map[KEY_PLAYLIST_SHOW_NUMBERS]?.toBooleanStrictOrNull()
                    ?: defaults.playlistShowNumbers,
                askPlaylistName = map[KEY_ASK_PLAYLIST_NAME]?.toBooleanStrictOrNull()
                    ?: defaults.askPlaylistName,
                autoBookmarkThresholdSeconds =
                    (map[KEY_AUTO_BOOKMARK_THRESHOLD_SECONDS]?.toIntOrNull()
                        ?: defaults.autoBookmarkThresholdSeconds).coerceIn(0, 3600),
                jumpBackAfterLongPause = map[KEY_JUMP_BACK_AFTER_LONG_PAUSE]
                    ?.toBooleanStrictOrNull() ?: defaults.jumpBackAfterLongPause,
                pauseOnMute = map[KEY_PAUSE_ON_MUTE]?.toBooleanStrictOrNull()
                    ?: defaults.pauseOnMute,
                playOnUnmute = map[KEY_PLAY_ON_UNMUTE]?.toBooleanStrictOrNull()
                    ?: defaults.playOnUnmute,
                headsetTriplePressPrev = map[KEY_HEADSET_TRIPLE_PRESS_PREV]
                    ?.toBooleanStrictOrNull() ?: defaults.headsetTriplePressPrev,
                userAgent = enumOrDefault(map[KEY_USER_AGENT], defaults.userAgent),
                autoCloseIdleMinutes = (map[KEY_AUTO_CLOSE_IDLE_MINUTES]?.toIntOrNull()
                    ?: defaults.autoCloseIdleMinutes).coerceIn(0, 240),
                importPlayImmediately = map[KEY_IMPORT_PLAY_IMMEDIATELY]
                    ?.toBooleanStrictOrNull() ?: defaults.importPlayImmediately,
                showLibraryInAuto = map[KEY_SHOW_LIBRARY_IN_AUTO]?.toBooleanStrictOrNull()
                    ?: defaults.showLibraryInAuto,
                showFavoritesInAuto = map[KEY_SHOW_FAVORITES_IN_AUTO]?.toBooleanStrictOrNull()
                    ?: defaults.showFavoritesInAuto,
                showFoldersInAuto = map[KEY_SHOW_FOLDERS_IN_AUTO]?.toBooleanStrictOrNull()
                    ?: defaults.showFoldersInAuto,
                gesturesEnabled = map[KEY_GESTURES_ENABLED]?.toBooleanStrictOrNull()
                    ?: defaults.gesturesEnabled,
                gestureActions = decodeGestureActions(map[KEY_GESTURE_ACTIONS]),
                shakeEnabled = map[KEY_SHAKE_ENABLED]?.toBooleanStrictOrNull()
                    ?: defaults.shakeEnabled,
                shakeSensitivity = (map[KEY_SHAKE_SENSITIVITY]?.toIntOrNull()
                    ?: defaults.shakeSensitivity).coerceIn(1, 10),
                playlistManagerSort = enumOrDefault(
                    map[KEY_PLAYLIST_MANAGER_SORT], defaults.playlistManagerSort,
                ),
                fileBrowserSort = enumOrDefault(
                    map[KEY_FILE_BROWSER_SORT], defaults.fileBrowserSort,
                ),
                fileBrowserSortAscending = map[KEY_FILE_BROWSER_SORT_ASC]
                    ?.toBooleanStrictOrNull() ?: defaults.fileBrowserSortAscending,
                playlistSortTemplate = enumOrDefault(
                    map[KEY_PLAYLIST_SORT_TEMPLATE], defaults.playlistSortTemplate,
                ),
                playlistSortReverse = map[KEY_PLAYLIST_SORT_REVERSE]
                    ?.toBooleanStrictOrNull() ?: defaults.playlistSortReverse,
                playPauseFadeMs = (map[KEY_PLAY_PAUSE_FADE_MS]?.toIntOrNull()
                    ?: defaults.playPauseFadeMs).coerceIn(0, 3000),
                volumeUpDoublePress = enumOrDefault(map[KEY_VOLUME_UP_DOUBLE], defaults.volumeUpDoublePress),
                volumeDownDoublePress = enumOrDefault(map[KEY_VOLUME_DOWN_DOUBLE], defaults.volumeDownDoublePress),
                headsetSinglePress = enumOrDefault(map[KEY_HEADSET_SINGLE], defaults.headsetSinglePress),
                headsetDoublePress = enumOrDefault(map[KEY_HEADSET_DOUBLE], defaults.headsetDoublePress),
                headsetTriplePress = enumOrDefault(map[KEY_HEADSET_TRIPLE], defaults.headsetTriplePress),
                recentDestinations = map[KEY_RECENT_DESTINATIONS]
                    ?.split("\n")?.asSequence()?.map { it.trim().take(8_192) }
                    ?.filter { it.startsWith("content://") }
                    ?.distinct()?.take(5)?.toList()
                    ?: defaults.recentDestinations,
                separateDayNightThemes = map[KEY_SEPARATE_DAY_NIGHT]
                    ?.toBooleanStrictOrNull() ?: defaults.separateDayNightThemes,
                dayReadyTheme = enumOrDefault(map[KEY_DAY_READY_THEME], defaults.dayReadyTheme),
                nightReadyTheme = enumOrDefault(
                    map[KEY_NIGHT_READY_THEME], defaults.nightReadyTheme,
                ),
                // Theme ids are slugs, same rule as the legacy active id.
                dayFileThemeId = map[KEY_DAY_FILE_THEME]
                    ?.trim()?.take(48)
                    ?.takeIf { it.matches(Regex("[a-z0-9][a-z0-9-]*")) },
                nightFileThemeId = map[KEY_NIGHT_FILE_THEME]
                    ?.trim()?.take(48)
                    ?.takeIf { it.matches(Regex("[a-z0-9][a-z0-9-]*")) },
                adaptiveCoverTint = map[KEY_ADAPTIVE_COVER_TINT]
                    ?.toBooleanStrictOrNull() ?: defaults.adaptiveCoverTint,
                uiScalePercent = AppearanceLogic.sanitizeUiScalePercent(
                    map[KEY_UI_SCALE]?.toIntOrNull() ?: defaults.uiScalePercent,
                ),
                layoutForce = enumOrDefault(map[KEY_LAYOUT_FORCE], defaults.layoutForce),
                notificationButtons = AppearanceLogic.decodeNotificationButtons(
                    map[KEY_NOTIFICATION_BUTTONS],
                ),
                eqAutoByGenre = map[KEY_EQ_AUTO_BY_GENRE]
                    ?.toBooleanStrictOrNull() ?: defaults.eqAutoByGenre,
                replayGainAnalyze = map[KEY_RG_ANALYZE]
                    ?.toBooleanStrictOrNull() ?: defaults.replayGainAnalyze,
                playCountThresholdSeconds =
                    (map[KEY_PLAY_COUNT_THRESHOLD_SECONDS]?.toIntOrNull()
                        ?: defaults.playCountThresholdSeconds).coerceIn(1, 600),
                scrobbleEnabled = map[KEY_SCROBBLE_ENABLED]
                    ?.toBooleanStrictOrNull() ?: defaults.scrobbleEnabled,
                layoutSkin = enumOrDefault(map[KEY_LAYOUT_SKIN], defaults.layoutSkin),
            )
            // Preamp/quality/user-preset live in their own keys; fold them
            // back into the equalizer value so round trips are exact.
            // Legacy headset toggles: off meant "no action" before selectable actions.
            val migrated = parsed.copy(
                headsetDoublePress = if (map[KEY_HEADSET_DOUBLE] == null && !parsed.headsetDoublePressNext) {
                    ButtonAction.NONE
                } else parsed.headsetDoublePress,
                headsetTriplePress = if (map[KEY_HEADSET_TRIPLE] == null && !parsed.headsetTriplePressPrev) {
                    ButtonAction.NONE
                } else parsed.headsetTriplePress,
            )
            return migrated.copy(
                equalizer = migrated.equalizer.copy(
                    preampDb = migrated.eqPreampDb,
                    quality = migrated.eqQuality,
                    userPresetName = migrated.eqUserPresetName,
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
                val name = percentEncode(preset.name)
                "$name\t${preset.gainsDb.joinToString(",")}\t${preset.preampDb}"
            }

        private fun percentEncode(raw: String): String =
            raw.encodeToByteArray().joinToString("") { byte ->
                val b = byte.toInt() and 0xFF
                if (b in 0x21..0x7E && b != '%'.code) b.toChar().toString()
                else "%%%02X".format(b)
            }

        /** "SONGS=TITLE,1;ALBUMS=YEAR,0" — tab name, sort name, ascending flag. */
        internal fun encodeTabSorts(
            sorts: Map<String, Pair<TrackSort, Boolean>>,
        ): String = sorts.entries
            .filter { it.key.matches(Regex("[A-Z_]{1,32}")) }
            .take(16)
            .joinToString(";") { (tab, value) ->
                "$tab=${value.first.name},${if (value.second) 1 else 0}"
            }

        /** "SONGS=CARDS;ALBUMS=ROWS" — tab name, layout name. */
        internal fun encodeTabLayouts(
            layouts: Map<String, LibraryLayout>,
        ): String = layouts.entries
            .filter { it.key.matches(Regex("[A-Z_]{1,32}")) }
            .take(16)
            .joinToString(";") { (tab, layout) -> "$tab=${layout.name}" }

        internal fun decodeTabLayouts(
            raw: String?,
        ): Map<String, LibraryLayout> {
            if (raw.isNullOrBlank() || raw.length > 4_096) return emptyMap()
            return raw.split(";").take(16).mapNotNull { entry ->
                val tab = entry.substringBefore('=', "")
                if (!tab.matches(Regex("[A-Z_]{1,32}"))) return@mapNotNull null
                val layout = LibraryLayout.entries.firstOrNull {
                    it.name == entry.substringAfter('=', "")
                } ?: return@mapNotNull null
                tab to layout
            }.toMap()
        }

        internal fun decodeTabSorts(
            raw: String?,
        ): Map<String, Pair<TrackSort, Boolean>> {
            if (raw.isNullOrBlank() || raw.length > 4_096) return emptyMap()
            return raw.split(";").take(16).mapNotNull { entry ->
                val tab = entry.substringBefore('=', "")
                val rest = entry.substringAfter('=', "")
                if (!tab.matches(Regex("[A-Z_]{1,32}"))) return@mapNotNull null
                val sort = TrackSort.entries.firstOrNull {
                    it.name == rest.substringBefore(',')
                } ?: return@mapNotNull null
                val ascending = when (rest.substringAfter(',', "")) {
                    "1" -> true
                    "0" -> false
                    else -> return@mapNotNull null
                }
                tab to (sort to ascending)
            }.toMap()
        }

        /**
         * Filter as tab-separated fields; free text (genres, folder) is
         * percent-encoded so separators in it cannot break the format:
         * fav, minRating, genres(\u0001-joined), formats(csv), minDurMs,
         * maxDurMs, yearFrom, yearTo, folderContains, playedState, hasCover.
         */
        internal fun encodeTrackFilter(filter: TrackFilter): String {
            val f = filter.sanitized()
            return listOf(
                if (f.favoritesOnly) "1" else "0",
                f.minRating.toString(),
                f.genres.take(64).joinToString("\u0001") { percentEncode(it) },
                f.formats.take(64).joinToString(","),
                f.minDurationMs.toString(),
                f.maxDurationMs.toString(),
                f.yearFrom.toString(),
                f.yearTo.toString(),
                percentEncode(f.folderContains),
                f.playedState.name,
                when (f.hasCover) {
                    true -> "1"
                    false -> "0"
                    null -> ""
                },
            ).joinToString("\t")
        }

        internal fun decodeTrackFilter(raw: String?): TrackFilter {
            if (raw.isNullOrBlank() || raw.length > 65_536) return TrackFilter.EMPTY
            val parts = raw.split("\t")
            if (parts.size != 11) return TrackFilter.EMPTY
            fun longAt(index: Int): Long =
                parts[index].toLongOrNull()?.coerceIn(0L, 86_400_000L) ?: 0L
            fun intAt(index: Int): Int = parts[index].toIntOrNull() ?: 0
            return TrackFilter(
                favoritesOnly = parts[0] == "1",
                minRating = intAt(1),
                genres = parts[2].split("\u0001").take(64).mapNotNull { encoded ->
                    decodePercent(encoded)?.trim()?.take(256)
                        ?.takeIf { it.isNotEmpty() }
                }.toSet(),
                formats = parts[3].split(",").take(64)
                    .map { it.trim().take(16) }.filter { it.isNotEmpty() }.toSet(),
                minDurationMs = longAt(4),
                maxDurationMs = longAt(5),
                yearFrom = intAt(6),
                yearTo = intAt(7),
                folderContains = decodePercent(parts[8])?.take(512).orEmpty(),
                playedState = enumOrDefault(parts[9], PlayedState.ANY),
                hasCover = when (parts[10]) {
                    "1" -> true
                    "0" -> false
                    else -> null
                },
            ).sanitized()
        }

        internal fun decodeUserPresets(raw: String?): List<UserEqPreset> {
            if (raw.isNullOrBlank()) return emptyList()
            if (raw.length > 262_144) return emptyList()
            return raw.lineSequence().take(UserEqPreset.MAX_PRESETS * 4).mapNotNull { line ->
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
            }.toList().distinctBy { it.name }.take(UserEqPreset.MAX_PRESETS)
        }

        private fun decodePercent(raw: String): String? {
            if (raw.length > 4_096) return null
            val bytes = ByteArray(raw.length)
            var count = 0
            var i = 0
            while (i < raw.length) {
                if (raw[i] == '%') {
                    if (i + 2 >= raw.length) return null
                    val value = raw.substring(i + 1, i + 3).toIntOrNull(16) ?: return null
                    bytes[count++] = value.toByte()
                    i += 3
                } else {
                    if (raw[i].code > 0x7F) return null
                    bytes[count++] = raw[i].code.toByte()
                    i++
                }
            }
            return runCatching {
                bytes.copyOf(count).decodeToString(throwOnInvalidSequence = true)
            }.getOrNull()
        }

        private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T =
            raw?.let { value -> enumValues<T>().firstOrNull { it.name == value } } ?: default
    }
}
