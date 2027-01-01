package io.github.asterlywin.navora.feature.settings

import android.content.Context
import android.os.PowerManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.domain.UpdateRelease
import io.github.asterlywin.navora.core.media.LanguageIndexEntry
import io.github.asterlywin.navora.core.dspmath.EqQuality
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import io.github.asterlywin.navora.core.model.FolderExclusions
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.model.ProxyType
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.AppFont
import io.github.asterlywin.navora.core.settingsschema.AppLanguage
import io.github.asterlywin.navora.core.settingsschema.ButtonAction
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.settingsschema.GestureSlot
import io.github.asterlywin.navora.core.settingsschema.LayoutForce
import io.github.asterlywin.navora.core.settingsschema.LayoutSkin
import io.github.asterlywin.navora.core.settingsschema.spec
import io.github.asterlywin.navora.core.settingsschema.NotificationButton
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.ReadyTheme
import io.github.asterlywin.navora.core.settingsschema.ScreenOrientation
import io.github.asterlywin.navora.core.settingsschema.StartAction
import io.github.asterlywin.navora.core.settingsschema.effectiveStartAction
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.settingsschema.UserAgentChoice
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import io.github.asterlywin.navora.core.ui.MaskEmblem
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.NavoraDialog

// ---------------------------------------------------------------------------
// Settings tree model (W5): pages hold groups (subsection headers) of leaves.

/** Settings page builders. Extracted from SettingsScreen; behavior unchanged. */
@Composable
internal fun SettingsBuilderContext.playbackPage(): SettingsPage = page(
    id = "playback",
    titleRes = R.string.settings_section_playback,
    descRes = R.string.settings_section_playback_desc,
    groups = listOf(
        grp(
            R.string.settings_group_startup,
            choice(
                "start_action", R.string.settings_start_action,
                StartAction.entries,
                effectiveStartAction(
                    settings.resumeOnStart, settings.startAction,
                ),
                labelRes = {
                    when (it) {
                        StartAction.RESUME ->
                            R.string.settings_start_resume
                        StartAction.PAUSE ->
                            R.string.settings_start_pause
                        StartAction.PLAY ->
                            R.string.settings_start_play
                        StartAction.SHUFFLE ->
                            R.string.settings_start_shuffle
                    }
                },
            ) {
                // Write both fields so the legacy toggle and
                // the picker can never disagree (batch A).
                set(
                    settings.copy(
                        startAction = it,
                        resumeOnStart = it == StartAction.RESUME,
                        // Explicit pick: survives the one-time
                        // unmarked-map migration to PAUSE.
                        startActionChosen = true,
                    ),
                )
            },
            slider(
                "sleep_timer", R.string.settings_sleep_timer,
                R.string.settings_sleep_timer_desc,
                valueText = if (settings.sleepTimerMinutes <= 0) {
                    stringResource(R.string.settings_off)
                } else {
                    stringResource(
                        R.string.settings_value_minutes, settings.sleepTimerMinutes,
                    )
                },
                value = settings.sleepTimerMinutes.toFloat(),
                range = 0f..180f, steps = 35,
            ) { set(settings.copy(sleepTimerMinutes = it.toInt())) },
        ),
        grp(
            R.string.settings_group_navigation,
            sw(
                "jump_back", R.string.settings_jump_back,
                R.string.settings_jump_back_desc,
                settings.jumpBackAfterLongPause,
            ) { set(settings.copy(jumpBackAfterLongPause = it)) },
            sw(
                "smart_shuffle", R.string.smart_shuffle,
                R.string.smart_shuffle_desc, settings.smartShuffle,
            ) { set(settings.copy(smartShuffle = it)) },
            slider(
                "seek_step", R.string.controls_seek_step,
                R.string.controls_seek_step_desc,
                valueText = stringResource(
                    R.string.controls_seek_step_value, settings.seekStepSeconds,
                ),
                value = settings.seekStepSeconds.toFloat(),
                range = 5f..60f, steps = 10,
            ) { set(settings.copy(seekStepSeconds = it.toInt())) },
            slider(
                "previous_restart_threshold",
                R.string.settings_previous_restart,
                R.string.settings_previous_restart_desc,
                valueText = stringResource(
                    R.string.settings_value_seconds,
                    settings.previousRestartThresholdSeconds,
                ),
                value = settings.previousRestartThresholdSeconds
                    .toFloat(),
                range = 0f..30f, steps = 29,
            ) {
                set(
                    settings.copy(
                        previousRestartThresholdSeconds = it.toInt(),
                    ),
                )
            },
        ),
        grp(
            R.string.settings_group_volume,
            slider(
                "play_pause_fade", R.string.settings_play_pause_fade,
                R.string.settings_play_pause_fade_desc,
                valueText = if (settings.playPauseFadeMs <= 0) {
                    stringResource(R.string.settings_off)
                } else {
                    stringResource(
                        R.string.settings_value_ms,
                        settings.playPauseFadeMs,
                    )
                },
                value = settings.playPauseFadeMs.toFloat(),
                range = 0f..3_000f, steps = 29,
            ) { set(settings.copy(playPauseFadeMs = it.toInt())) },
        ),
        grp(
            R.string.settings_group_lyrics,
            sw(
                "show_lyrics", R.string.settings_show_lyrics,
                R.string.settings_show_lyrics_desc, settings.showLyrics,
            ) { set(settings.copy(showLyrics = it)) },
            sw(
                "prefer_sidecar", R.string.settings_prefer_sidecar,
                R.string.settings_prefer_sidecar_desc,
                settings.preferSidecarLyrics,
            ) { set(settings.copy(preferSidecarLyrics = it)) },
            sw(
                "online_lyrics", R.string.settings_online_lyrics,
                R.string.settings_online_lyrics_desc, settings.onlineLyricsAuto,
            ) { set(settings.copy(onlineLyricsAuto = it)) },
            sw(
                "word_by_word", R.string.settings_word_by_word,
                R.string.settings_word_by_word_desc, settings.wordByWordLyrics,
            ) { set(settings.copy(wordByWordLyrics = it)) },
        ),
    ),
)

@Composable
internal fun SettingsBuilderContext.addingFilesPage(): SettingsPage = page(
    id = "adding_files",
    titleRes = R.string.settings_section_adding_files,
    descRes = R.string.settings_section_adding_files_desc,
    groups = listOf(
        grp(
            R.string.settings_group_import,
            sw(
                "import_play", R.string.settings_import_play,
                R.string.settings_import_play_desc,
                settings.importPlayImmediately,
            ) { set(settings.copy(importPlayImmediately = it)) },
        ),
        grp(
            R.string.settings_group_file_dialog,
            sw(
                "show_hidden_folders", R.string.settings_show_hidden_folders,
                R.string.settings_show_hidden_folders_desc,
                settings.showHiddenFolders,
            ) { set(settings.copy(showHiddenFolders = it)) },
            sw(
                "show_folders_auto", R.string.settings_show_folders_auto,
                R.string.settings_show_auto_desc, settings.showFoldersInAuto,
            ) { set(settings.copy(showFoldersInAuto = it)) },
        ),
    ),
)

@Composable
internal fun SettingsBuilderContext.playlistsPage(): SettingsPage = page(
    id = "playlists",
    titleRes = R.string.settings_section_playlists,
    descRes = R.string.settings_section_playlists_desc,
    groups = listOf(
        grp(
            R.string.settings_section_appearance,
            sw(
                "playlist_numbers", R.string.settings_playlist_numbers,
                R.string.settings_playlist_numbers_desc,
                settings.playlistShowNumbers,
            ) { set(settings.copy(playlistShowNumbers = it)) },
        ),
        grp(
            R.string.settings_group_smart,
            sw(
                "smart_auto_update", R.string.settings_smart_auto_update,
                R.string.settings_smart_auto_update_desc,
                settings.smartPlaylistAutoUpdate,
            ) { set(settings.copy(smartPlaylistAutoUpdate = it)) },
        ),
        grp(
            R.string.settings_group_favorites,
            sw(
                "show_favorites_auto", R.string.settings_show_favorites_auto,
                R.string.settings_show_auto_desc, settings.showFavoritesInAuto,
            ) { set(settings.copy(showFavoritesInAuto = it)) },
        ),
        grp(
            R.string.settings_group_misc,
            sw(
                "ask_playlist_name", R.string.settings_ask_playlist_name,
                R.string.settings_ask_playlist_name_desc,
                settings.askPlaylistName,
            ) { set(settings.copy(askPlaylistName = it)) },
        ),
    ),
)

@Composable
internal fun SettingsBuilderContext.libraryPage(): SettingsPage = page(
    id = "library",
    titleRes = R.string.settings_section_library,
    descRes = R.string.settings_section_library_desc,
    groups = listOf(
        grp(
            R.string.settings_folders,
            custom("folders", R.string.settings_folders, R.string.settings_folders_hint),
            info(
                "pinned_folders", R.string.settings_pinned_folders,
                summaryText = if (settings.pinnedFolders.isEmpty()) {
                    stringResource(R.string.settings_pinned_none)
                } else {
                    stringResource(
                        R.string.settings_pinned_count, settings.pinnedFolders.size,
                    ) + stringResource(R.string.settings_path_separator) +
                        settings.pinnedFolders.sorted().joinToString(
                            stringResource(R.string.settings_path_separator),
                        )
                },
            ),
        ),
        grp(
            R.string.settings_group_scan,
            sw(
                "auto_scan_saf", R.string.settings_auto_scan_saf,
                R.string.settings_auto_scan_saf_desc, settings.autoScanSaf,
            ) { set(settings.copy(autoScanSaf = it)) },
            sw(
                "scan_subfolders", R.string.settings_scan_subfolders,
                R.string.settings_scan_subfolders_desc, settings.scanSubfolders,
            ) { set(settings.copy(scanSubfolders = it)) },
            sw(
                "scan_on_media_change", R.string.settings_scan_on_media_change,
                R.string.settings_scan_on_media_change_desc,
                settings.scanOnMediaChange,
            ) { set(settings.copy(scanOnMediaChange = it)) },
            action(
                "rescan", R.string.settings_rescan,
                R.string.settings_rescan_desc, onRescan,
            ),
            action(
                "remove_missing", R.string.settings_remove_missing,
                R.string.settings_remove_missing_desc, onRemoveMissing,
            ),
        ),
        grp(
            R.string.settings_group_skip,
            slider(
                "skip_short", R.string.settings_skip_short,
                R.string.settings_skip_short_desc,
                valueText = if (settings.skipShortTracksSeconds <= 0) {
                    stringResource(R.string.settings_off)
                } else {
                    stringResource(
                        R.string.settings_stream_buffer_value,
                        settings.skipShortTracksSeconds,
                    )
                },
                value = settings.skipShortTracksSeconds.toFloat(),
                range = 0f..60f, steps = 11,
            ) { set(settings.copy(skipShortTracksSeconds = it.toInt())) },
        ),
        grp(
            R.string.settings_section_appearance,
            choice(
                "library_sort", R.string.library_default_sort,
                TrackSort.entries.filter {
                    it != TrackSort.DATE_ADDED_TO_PLAYLIST
                }, settings.librarySort,
                labelRes = {
                    when (it) {
                        TrackSort.TITLE -> R.string.sort_title
                        TrackSort.ARTIST -> R.string.sort_artist
                        TrackSort.ALBUM -> R.string.sort_album
                        TrackSort.YEAR -> R.string.sort_year
                        TrackSort.DURATION -> R.string.sort_duration
                        TrackSort.DATE_ADDED -> R.string.sort_date_added
                        TrackSort.RATING -> R.string.sort_rating
                        TrackSort.PLAY_COUNT -> R.string.sort_play_count
                        TrackSort.GENRE -> R.string.sort_genre
                        TrackSort.ALBUM_ARTIST -> R.string.sort_album_artist
                        TrackSort.FILE_NAME -> R.string.sort_file_name
                        TrackSort.FOLDER -> R.string.sort_folder
                        TrackSort.LAST_PLAYED -> R.string.sort_last_played
                        TrackSort.SIZE -> R.string.sort_size
                        TrackSort.TRACK_NUMBER -> R.string.sort_track_number
                        TrackSort.DATE_MODIFIED -> R.string.sort_date_modified
                        TrackSort.DATE_ADDED_TO_PLAYLIST ->
                            R.string.sort_date_added_to_playlist
                    }
                },
            ) { set(settings.copy(librarySort = it)) },
            sw(
                "library_sort_ascending", R.string.settings_sort_ascending,
                R.string.settings_sort_ascending_desc,
                settings.librarySortAscending,
            ) { set(settings.copy(librarySortAscending = it)) },
            choice(
                "library_layout", R.string.settings_library_layout,
                LibraryLayout.entries, settings.libraryLayout,
                labelRes = {
                    when (it) {
                        LibraryLayout.ROWS -> R.string.layout_rows
                        LibraryLayout.CARDS -> R.string.layout_cards
                        LibraryLayout.THUMBNAILS -> R.string.layout_thumbnails
                    }
                },
            ) { set(settings.copy(libraryLayout = it)) },
            slider(
                "library_grid_columns", R.string.settings_grid_columns,
                R.string.settings_grid_columns_desc,
                valueText = settings.libraryGridColumns.toString(),
                value = settings.libraryGridColumns.toFloat(),
                range = 2f..6f, steps = 3,
            ) { set(settings.copy(libraryGridColumns = it.toInt())) },
            sw(
                "show_library_auto", R.string.settings_show_library_auto,
                R.string.settings_show_auto_desc, settings.showLibraryInAuto,
            ) { set(settings.copy(showLibraryInAuto = it)) },
        ),
    ),
)

@Composable
internal fun SettingsBuilderContext.bookmarksPage(): SettingsPage = page(
    id = "bookmarks",
    titleRes = R.string.settings_section_bookmarks,
    descRes = R.string.settings_section_bookmarks_desc,
    groups = listOf(
        grp(
            null,
            sw(
                "auto_bookmark", R.string.auto_bookmark,
                R.string.auto_bookmark_desc, settings.autoBookmark,
            ) { set(settings.copy(autoBookmark = it)) },
            slider(
                "auto_bookmark_threshold",
                R.string.settings_auto_bookmark_threshold,
                R.string.settings_auto_bookmark_threshold_desc,
                valueText = if (settings.autoBookmarkThresholdSeconds <= 0) {
                    stringResource(R.string.settings_off)
                } else {
                    stringResource(
                        R.string.settings_value_minutes,
                        settings.autoBookmarkThresholdSeconds / 60,
                    )
                },
                value = settings.autoBookmarkThresholdSeconds.toFloat(),
                range = 0f..1800f, steps = 29,
            ) { set(settings.copy(autoBookmarkThresholdSeconds = it.toInt())) },
        ),
    ),
)

@Composable
internal fun SettingsBuilderContext.albumArtsPage(): SettingsPage = page(
    id = "album_arts",
    titleRes = R.string.settings_section_album_arts,
    descRes = R.string.settings_section_album_arts_desc,
    groups = listOf(
        grp(
            R.string.settings_group_cache,
            info(
                "cover_cache_info", R.string.settings_group_cache,
                summaryText = stringResource(R.string.settings_cover_cache_desc),
            ),
            action(
                "flush_cover_cache", R.string.settings_flush_cover_cache,
                R.string.settings_flush_cover_cache_desc, onFlushCoverCache,
            ),
        ),
    ),
)

