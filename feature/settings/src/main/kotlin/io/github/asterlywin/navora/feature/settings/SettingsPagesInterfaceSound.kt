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
internal fun SettingsBuilderContext.interfacePage(): SettingsPage = page(
    id = "interface",
    titleRes = R.string.settings_section_interface,
    descRes = R.string.settings_section_interface_desc,
    groups = listOf(
        grp(
            R.string.settings_section_language,
            choice(
                "language", R.string.settings_section_language,
                AppLanguage.entries, settings.language,
                labelRes = {
                    when (it) {
                        AppLanguage.SYSTEM -> R.string.settings_language_system
                        AppLanguage.PERSIAN -> R.string.settings_language_persian
                        AppLanguage.ENGLISH -> R.string.settings_language_english
                    }
                },
            ) {
                set(
                    settings.copy(
                        language = it,
                        languagePackCode = "",
                    ),
                )
            },
            custom(
                "language_packs",
                R.string.settings_language_packs,
                R.string.settings_language_packs_desc,
            ),
        ),
        grp(
            R.string.settings_section_appearance,
            choice(
                "theme_mode", R.string.settings_theme,
                ThemeMode.entries, settings.themeMode,
                labelRes = {
                    when (it) {
                        ThemeMode.SYSTEM -> R.string.settings_theme_system
                        ThemeMode.LIGHT -> R.string.settings_theme_light
                        ThemeMode.DARK -> R.string.settings_theme_dark
                    }
                },
            ) { set(settings.copy(themeMode = it)) },
            choice(
                "ready_theme", R.string.settings_ready_theme,
                ReadyTheme.entries, settings.readyTheme,
                labelRes = {
                    when (it) {
                        ReadyTheme.SHADOW_MASK -> R.string.ready_theme_shadow
                        ReadyTheme.MIDNIGHT -> R.string.ready_theme_midnight
                        ReadyTheme.CRIMSON -> R.string.ready_theme_crimson
                        ReadyTheme.GRAPHITE -> R.string.ready_theme_graphite
                        ReadyTheme.PORCELAIN -> R.string.ready_theme_porcelain
                    }
                },
            ) { set(settings.copy(readyTheme = it)) },
            custom(
                "layout_skin", R.string.settings_layout_skin,
                R.string.settings_layout_skin_desc,
            ),
            custom("accent", R.string.settings_accent, R.string.settings_accent_desc),
            choice(
                "font", R.string.settings_font,
                AppFont.entries, settings.fontChoice,
                labelRes = {
                    when (it) {
                        AppFont.SYSTEM -> R.string.font_system
                        AppFont.SANS -> R.string.font_sans
                        AppFont.SERIF -> R.string.font_serif
                        AppFont.MONOSPACE -> R.string.font_mono
                    }
                },
            ) { set(settings.copy(fontChoice = it)) },
            slider(
                "text_size", R.string.settings_text_size, null,
                valueText = stringResource(
                    R.string.settings_value_percent, settings.textScalePercent,
                ),
                value = settings.textScalePercent.toFloat(),
                range = 85f..130f, steps = 8,
            ) { set(settings.copy(textScalePercent = it.toInt())) },
            slider(
                "ui_scale", R.string.settings_ui_scale,
                R.string.settings_ui_scale_desc,
                valueText = stringResource(
                    R.string.settings_value_percent, settings.uiScalePercent,
                ),
                value = settings.uiScalePercent.toFloat(),
                range = 85f..130f, steps = 8,
            ) { set(settings.copy(uiScalePercent = it.toInt())) },
            choice(
                "layout_force", R.string.settings_layout_force,
                LayoutForce.entries, settings.layoutForce,
                labelRes = {
                    when (it) {
                        LayoutForce.AUTO -> R.string.settings_layout_auto
                        LayoutForce.PHONE -> R.string.settings_layout_phone
                        LayoutForce.TABLET -> R.string.settings_layout_tablet
                    }
                },
            ) { set(settings.copy(layoutForce = it)) },
            sw(
                "adaptive_cover_tint", R.string.settings_adaptive_cover_tint,
                R.string.settings_adaptive_cover_tint_desc,
                settings.adaptiveCoverTint,
            ) { set(settings.copy(adaptiveCoverTint = it)) },
            sw(
                "separate_day_night", R.string.settings_separate_day_night,
                R.string.settings_separate_day_night_desc,
                settings.separateDayNightThemes,
            ) { set(settings.copy(separateDayNightThemes = it)) },
            choice(
                "day_theme", R.string.settings_day_theme,
                ReadyTheme.entries, settings.dayReadyTheme,
                labelRes = { readyThemeLabel(it) },
            ) { set(settings.copy(dayReadyTheme = it)) },
            choice(
                "night_theme", R.string.settings_night_theme,
                ReadyTheme.entries, settings.nightReadyTheme,
                labelRes = { readyThemeLabel(it) },
            ) { set(settings.copy(nightReadyTheme = it)) },
            custom(
                "day_night_file_themes", R.string.settings_day_file_theme,
                R.string.settings_separate_day_night_desc,
            ),
        ),
        grp(
            R.string.settings_group_night,
            sw(
                "night_schedule", R.string.settings_night_schedule,
                R.string.settings_night_schedule_desc,
                settings.nightScheduleEnabled,
            ) { set(settings.copy(nightScheduleEnabled = it)) },
            slider(
                "night_start", R.string.settings_night_start, null,
                valueText = stringResource(
                    R.string.settings_hour_value, settings.nightStartHour,
                ),
                value = settings.nightStartHour.toFloat(),
                range = 0f..23f, steps = 22,
            ) { set(settings.copy(nightStartHour = it.toInt())) },
            slider(
                "night_end", R.string.settings_night_end, null,
                valueText = stringResource(
                    R.string.settings_hour_value, settings.nightEndHour,
                ),
                value = settings.nightEndHour.toFloat(),
                range = 0f..23f, steps = 22,
            ) { set(settings.copy(nightEndHour = it.toInt())) },
        ),
        grp(
            R.string.settings_group_misc,
            choice(
                "orientation", R.string.settings_orientation,
                ScreenOrientation.entries, settings.orientation,
                labelRes = {
                    when (it) {
                        ScreenOrientation.SYSTEM -> R.string.settings_theme_system
                        ScreenOrientation.PORTRAIT -> R.string.orientation_portrait
                        ScreenOrientation.LANDSCAPE -> R.string.orientation_landscape
                    }
                },
            ) { set(settings.copy(orientation = it)) },
            sw(
                "hide_status_bar", R.string.settings_hide_status_bar,
                R.string.settings_hide_status_bar_desc, settings.hideStatusBar,
            ) { set(settings.copy(hideStatusBar = it)) },
        ),
        grp(
            R.string.settings_section_file_themes,
            custom(
                "file_themes", R.string.settings_section_file_themes,
                R.string.theme_file_desc,
            ),
        ),
    ),
)

@Composable
internal fun SettingsBuilderContext.soundPage(): SettingsPage = page(
    id = "sound",
    titleRes = R.string.settings_section_sound,
    descRes = R.string.settings_section_sound_desc,
    groups = listOf(
        grp(
            null,
            nav(
                "nav_sound_output", R.string.settings_group_output,
                R.string.settings_mono_desc, "sound_output",
            ),
            nav(
                "nav_sound_equalizer", R.string.settings_group_equalizer,
                R.string.settings_eq_enabled_desc, "sound_equalizer",
            ),
            nav(
                "nav_sound_volume", R.string.settings_group_volume,
                R.string.settings_replay_gain_mode, "sound_volume",
            ),
            nav(
                "nav_sound_mixing", R.string.settings_group_mixing_tempo,
                R.string.settings_crossfade_desc, "sound_mixing",
            ),
        ),
    ),
    children = listOf(
        page(
            id = "sound_output",
            titleRes = R.string.settings_group_output,
            descRes = R.string.settings_mono_desc,
            groups = listOf(
                grp(
                    null,
                    sw(
                        "mono", R.string.settings_mono,
                        R.string.settings_mono_desc, settings.mono,
                    ) { set(settings.copy(mono = it)) },
                    slider(
                        "balance", R.string.settings_balance, null,
                        valueText = when {
                            settings.balance < -0.01f -> stringResource(
                                R.string.balance_left,
                                (-settings.balance * 100).toInt(),
                            )
                            settings.balance > 0.01f -> stringResource(
                                R.string.balance_right,
                                (settings.balance * 100).toInt(),
                            )
                            else -> stringResource(R.string.balance_center)
                        },
                        value = settings.balance,
                        range = -1f..1f, steps = 39,
                    ) { set(settings.copy(balance = it)) },
                    sw(
                        "bit_perfect", R.string.settings_bit_perfect,
                        R.string.settings_bit_perfect_desc, settings.bitPerfect,
                    ) { set(settings.copy(bitPerfect = it)) },
                ),
            ),
        ),
        page(
            id = "sound_equalizer",
            titleRes = R.string.settings_group_equalizer,
            descRes = R.string.settings_eq_enabled_desc,
            groups = listOf(
                grp(
                    null,
                    sw(
                        "eq_enabled", R.string.settings_group_equalizer,
                        R.string.settings_eq_enabled_desc,
                        settings.equalizer.enabled,
                    ) {
                        set(
                            settings.copy(
                                equalizer = settings.equalizer.copy(enabled = it),
                            ),
                        )
                    },
                    choice(
                        "eq_quality", R.string.settings_eq_quality,
                        EqQuality.entries, settings.eqQuality,
                        labelRes = {
                            when (it) {
                                EqQuality.ECONOMY -> R.string.eq_quality_economy
                                EqQuality.STANDARD -> R.string.eq_quality_standard
                                EqQuality.HIGH -> R.string.eq_quality_high
                                EqQuality.ULTRA -> R.string.eq_quality_ultra
                            }
                        },
                    ) { set(settings.copy(eqQuality = it)) },
                    action(
                        "open_sound", R.string.settings_open_sound,
                        R.string.settings_open_sound_desc, onOpenSound,
                    ),
                ),
            ),
        ),
        page(
            id = "sound_volume",
            titleRes = R.string.settings_group_volume,
            descRes = R.string.settings_replay_gain_mode,
            groups = listOf(
                grp(
                    R.string.settings_group_replay_gain,
                    choice(
                        "replay_gain_mode", R.string.settings_replay_gain_mode,
                        ReplayGainMode.entries, settings.replayGainMode,
                        labelRes = {
                            when (it) {
                                ReplayGainMode.OFF -> R.string.rg_off
                                ReplayGainMode.TRACK -> R.string.rg_track
                                ReplayGainMode.ALBUM -> R.string.rg_album
                            }
                        },
                    ) { set(settings.copy(replayGainMode = it)) },
                    slider(
                        "replay_gain_preamp", R.string.settings_rg_preamp, null,
                        valueText = stringResource(
                            R.string.settings_value_db_signed,
                            settings.replayGainPreampDb,
                        ),
                        value = settings.replayGainPreampDb,
                        range = -15f..15f, steps = 59,
                    ) { set(settings.copy(replayGainPreampDb = it)) },
                    sw(
                        "replay_gain_clip", R.string.settings_rg_clip,
                        R.string.settings_rg_clip_desc,
                        settings.replayGainPreventClipping,
                    ) { set(settings.copy(replayGainPreventClipping = it)) },
                ),
                grp(
                    R.string.settings_group_normalizer,
                    sw(
                        "normalizer", R.string.settings_normalizer,
                        R.string.settings_normalizer_desc,
                        settings.normalizerEnabled,
                    ) { set(settings.copy(normalizerEnabled = it)) },
                    slider(
                        "normalizer_target", R.string.settings_normalizer_target,
                        null,
                        valueText = stringResource(
                            R.string.settings_value_db,
                            settings.normalizerTargetDb,
                        ),
                        value = settings.normalizerTargetDb,
                        range = -24f..0f, steps = 47,
                    ) { set(settings.copy(normalizerTargetDb = it)) },
                ),
                grp(
                    R.string.settings_group_limiter,
                    sw(
                        "limiter", R.string.settings_limiter,
                        R.string.settings_limiter_desc, settings.limiterEnabled,
                    ) { set(settings.copy(limiterEnabled = it)) },
                    slider(
                        "limiter_ceiling", R.string.settings_limiter_ceiling,
                        null,
                        valueText = stringResource(
                            R.string.settings_value_db, settings.limiterCeilingDb,
                        ),
                        value = settings.limiterCeilingDb,
                        range = -12f..0f, steps = 47,
                    ) { set(settings.copy(limiterCeilingDb = it)) },
                ),
            ),
        ),
        page(
            id = "sound_mixing",
            titleRes = R.string.settings_group_mixing_tempo,
            descRes = R.string.settings_crossfade_desc,
            groups = listOf(
                grp(
                    null,
                    slider(
                        "crossfade", R.string.settings_crossfade,
                        R.string.settings_crossfade_desc,
                        valueText = if (settings.crossfadeMs <= 0L) {
                            stringResource(R.string.settings_off)
                        } else {
                            stringResource(
                                R.string.settings_value_seconds_decimal,
                                settings.crossfadeMs / 1000f,
                            )
                        },
                        value = settings.crossfadeMs.toFloat(),
                        range = 0f..12_000f, steps = 23,
                    ) { set(settings.copy(crossfadeMs = it.toLong())) },
                    sw(
                        "manual_crossfade",
                        R.string.settings_manual_crossfade,
                        R.string.settings_manual_crossfade_desc,
                        settings.manualCrossfadeEnabled,
                    ) {
                        set(settings.copy(manualCrossfadeEnabled = it))
                    },
                    slider(
                        "manual_crossfade_ms",
                        R.string.settings_manual_crossfade_length,
                        null,
                        valueText = if (settings.manualCrossfadeMs <= 0L) {
                            stringResource(R.string.settings_off)
                        } else {
                            stringResource(
                                R.string.settings_value_seconds_decimal,
                                settings.manualCrossfadeMs / 1000f,
                            )
                        },
                        value = settings.manualCrossfadeMs.toFloat(),
                        range = 0f..12_000f, steps = 23,
                    ) {
                        set(settings.copy(manualCrossfadeMs = it.toLong()))
                    },
                    slider(
                        "pause_between_tracks",
                        R.string.settings_pause_between_tracks,
                        R.string.settings_pause_between_tracks_desc,
                        valueText = if (
                            settings.pauseBetweenTracksMs <= 0
                        ) {
                            stringResource(R.string.settings_off)
                        } else {
                            stringResource(
                                R.string.settings_value_seconds_decimal,
                                settings.pauseBetweenTracksMs / 1000f,
                            )
                        },
                        value = settings.pauseBetweenTracksMs.toFloat(),
                        range = 0f..30_000f, steps = 59,
                    ) {
                        set(
                            settings.copy(
                                pauseBetweenTracksMs = it.toInt(),
                            ),
                        )
                    },
                    slider(
                        "speed", R.string.settings_speed, null,
                        valueText = stringResource(
                            R.string.settings_value_speed, settings.speed,
                        ),
                        value = settings.speed,
                        range = 0.25f..3f, steps = 54,
                    ) { set(settings.copy(speed = it)) },
                    slider(
                        "pitch", R.string.settings_pitch, null,
                        valueText = stringResource(
                            R.string.settings_value_semitones,
                            settings.pitchSemitones,
                        ),
                        value = settings.pitchSemitones,
                        range = -12f..12f, steps = 47,
                    ) { set(settings.copy(pitchSemitones = it)) },
                ),
            ),
        ),
    ),
)

