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
internal fun SettingsBuilderContext.controlPage(): SettingsPage = page(
    id = "control",
    titleRes = R.string.settings_section_controls,
    descRes = R.string.settings_section_controls_desc,
    groups = listOf(
        grp(
            R.string.settings_group_volume_buttons,
            sw(
                "pause_on_mute", R.string.settings_pause_on_mute,
                R.string.settings_pause_on_mute_desc, settings.pauseOnMute,
            ) { set(settings.copy(pauseOnMute = it)) },
            sw(
                "play_on_unmute", R.string.settings_play_on_unmute,
                R.string.settings_play_on_unmute_desc, settings.playOnUnmute,
            ) { set(settings.copy(playOnUnmute = it)) },
            choice(
                "volume_up_double", R.string.controls_volume_up_double,
                ButtonAction.entries, settings.volumeUpDoublePress,
                labelRes = { it.labelRes() },
            ) { set(settings.copy(volumeUpDoublePress = it)) },
            choice(
                "volume_down_double", R.string.controls_volume_down_double,
                ButtonAction.entries, settings.volumeDownDoublePress,
                labelRes = { it.labelRes() },
            ) { set(settings.copy(volumeDownDoublePress = it)) },
        ),
        grp(
            R.string.settings_group_headset,
            sw(
                "resume_headset", R.string.controls_resume_headset,
                R.string.controls_resume_headset_desc,
                settings.resumeOnHeadsetConnect,
            ) { set(settings.copy(resumeOnHeadsetConnect = it)) },
            sw(
                "pause_headset", R.string.controls_pause_headset,
                R.string.controls_pause_headset_desc,
                settings.pauseOnHeadsetDisconnect,
            ) { set(settings.copy(pauseOnHeadsetDisconnect = it)) },
            choice(
                "headset_single", R.string.controls_headset_single,
                ButtonAction.entries, settings.headsetSinglePress,
                labelRes = { it.labelRes() },
            ) { set(settings.copy(headsetSinglePress = it)) },
            choice(
                "headset_double", R.string.controls_headset_double,
                ButtonAction.entries, settings.headsetDoublePress,
                labelRes = { it.labelRes() },
            ) {
                // Keep the legacy boolean in sync for old backups.
                set(
                    settings.copy(
                        headsetDoublePress = it,
                        headsetDoublePressNext = it == ButtonAction.NEXT,
                    ),
                )
            },
            choice(
                "headset_triple", R.string.settings_headset_triple,
                ButtonAction.entries, settings.headsetTriplePress,
                labelRes = { it.labelRes() },
            ) {
                set(
                    settings.copy(
                        headsetTriplePress = it,
                        headsetTriplePressPrev = it == ButtonAction.PREVIOUS,
                    ),
                )
            },
        ),
        grp(
            R.string.settings_group_bluetooth,
            sw(
                "resume_bluetooth", R.string.controls_resume_bluetooth,
                R.string.controls_resume_bluetooth_desc,
                settings.resumeOnBluetoothConnect,
            ) { set(settings.copy(resumeOnBluetoothConnect = it)) },
            sw(
                "pause_bluetooth", R.string.controls_pause_bluetooth,
                R.string.controls_pause_bluetooth_desc,
                settings.pauseOnBluetoothDisconnect,
            ) { set(settings.copy(pauseOnBluetoothDisconnect = it)) },
        ),
        grp(
            R.string.settings_group_gestures,
            sw(
                "gestures_enabled", R.string.settings_gestures_enabled,
                R.string.settings_gestures_enabled_desc,
                settings.gesturesEnabled,
            ) { set(settings.copy(gesturesEnabled = it)) },
            info(
                "gesture_guide_close_down",
                R.string.settings_gesture_guide_close_down,
                summaryText = stringResource(R.string.settings_gesture_guide_close_down_desc),
            ),
            info(
                "gesture_guide_close_side",
                R.string.settings_gesture_guide_close_side,
                summaryText = stringResource(R.string.settings_gesture_guide_close_side_desc),
            ),
            info(
                "gesture_guide_cover_volume",
                R.string.settings_gesture_guide_cover_volume,
                summaryText = stringResource(R.string.settings_gesture_guide_cover_volume_desc),
            ),
            info(
                "gesture_guide_cover_carousel",
                R.string.settings_gesture_guide_cover_carousel,
                summaryText = stringResource(R.string.settings_gesture_guide_cover_carousel_desc),
            ),
            choice(
                "gesture_swipe_ltr", R.string.settings_gesture_swipe_ltr,
                GestureAction.entries,
                settings.gestureActions[GestureSlot.SWIPE_LEFT_TO_RIGHT]
                    ?: GestureAction.NONE,
                labelRes = { it.labelRes() },
            ) { action ->
                set(
                    settings.copy(
                        gestureActions = settings.gestureActions +
                            (GestureSlot.SWIPE_LEFT_TO_RIGHT to action),
                    ),
                )
            },
            choice(
                "gesture_swipe_rtl", R.string.settings_gesture_swipe_rtl,
                GestureAction.entries,
                settings.gestureActions[GestureSlot.SWIPE_RIGHT_TO_LEFT]
                    ?: GestureAction.NONE,
                labelRes = { it.labelRes() },
            ) { action ->
                set(
                    settings.copy(
                        gestureActions = settings.gestureActions +
                            (GestureSlot.SWIPE_RIGHT_TO_LEFT to action),
                    ),
                )
            },
            choice(
                "gesture_swipe_ttb", R.string.settings_gesture_swipe_ttb,
                GestureAction.entries,
                settings.gestureActions[GestureSlot.SWIPE_TOP_TO_BOTTOM]
                    ?: GestureAction.NONE,
                labelRes = { it.labelRes() },
            ) { action ->
                set(
                    settings.copy(
                        gestureActions = settings.gestureActions +
                            (GestureSlot.SWIPE_TOP_TO_BOTTOM to action),
                    ),
                )
            },
            choice(
                "gesture_swipe_btt", R.string.settings_gesture_swipe_btt,
                GestureAction.entries,
                settings.gestureActions[GestureSlot.SWIPE_BOTTOM_TO_TOP]
                    ?: GestureAction.NONE,
                labelRes = { it.labelRes() },
            ) { action ->
                set(
                    settings.copy(
                        gestureActions = settings.gestureActions +
                            (GestureSlot.SWIPE_BOTTOM_TO_TOP to action),
                    ),
                )
            },
            choice(
                "gesture_dbl_left", R.string.settings_gesture_dbl_left,
                GestureAction.entries,
                settings.gestureActions[GestureSlot.DOUBLE_TAP_LEFT]
                    ?: GestureAction.NONE,
                labelRes = { it.labelRes() },
            ) { action ->
                set(
                    settings.copy(
                        gestureActions = settings.gestureActions +
                            (GestureSlot.DOUBLE_TAP_LEFT to action),
                    ),
                )
            },
            choice(
                "gesture_dbl_right", R.string.settings_gesture_dbl_right,
                GestureAction.entries,
                settings.gestureActions[GestureSlot.DOUBLE_TAP_RIGHT]
                    ?: GestureAction.NONE,
                labelRes = { it.labelRes() },
            ) { action ->
                set(
                    settings.copy(
                        gestureActions = settings.gestureActions +
                            (GestureSlot.DOUBLE_TAP_RIGHT to action),
                    ),
                )
            },
            choice(
                "gesture_dbl_top", R.string.settings_gesture_dbl_top,
                GestureAction.entries,
                settings.gestureActions[GestureSlot.DOUBLE_TAP_TOP]
                    ?: GestureAction.NONE,
                labelRes = { it.labelRes() },
            ) { action ->
                set(
                    settings.copy(
                        gestureActions = settings.gestureActions +
                            (GestureSlot.DOUBLE_TAP_TOP to action),
                    ),
                )
            },
            choice(
                "gesture_dbl_bottom", R.string.settings_gesture_dbl_bottom,
                GestureAction.entries,
                settings.gestureActions[GestureSlot.DOUBLE_TAP_BOTTOM]
                    ?: GestureAction.NONE,
                labelRes = { it.labelRes() },
            ) { action ->
                set(
                    settings.copy(
                        gestureActions = settings.gestureActions +
                            (GestureSlot.DOUBLE_TAP_BOTTOM to action),
                    ),
                )
            },
            choice(
                "gesture_scroll", R.string.settings_gesture_scroll,
                GestureAction.entries,
                settings.gestureActions[GestureSlot.SCROLL_VERTICALLY]
                    ?: GestureAction.NONE,
                labelRes = { it.labelRes() },
            ) { action ->
                set(
                    settings.copy(
                        gestureActions = settings.gestureActions +
                            (GestureSlot.SCROLL_VERTICALLY to action),
                    ),
                )
            },
            choice(
                "gesture_tap", R.string.settings_gesture_tap,
                GestureAction.entries,
                settings.gestureActions[GestureSlot.TAP]
                    ?: GestureAction.NONE,
                labelRes = { it.labelRes() },
            ) { action ->
                set(
                    settings.copy(
                        gestureActions = settings.gestureActions +
                            (GestureSlot.TAP to action),
                    ),
                )
            },
            choice(
                "gesture_long_press",
                R.string.settings_gesture_long_press,
                GestureAction.entries,
                settings.gestureActions[GestureSlot.LONG_PRESS]
                    ?: GestureAction.NONE,
                labelRes = { it.labelRes() },
            ) { action ->
                set(
                    settings.copy(
                        gestureActions = settings.gestureActions +
                            (GestureSlot.LONG_PRESS to action),
                    ),
                )
            },
        ),
        grp(
            R.string.settings_group_shake,
            sw(
                "shake_enabled", R.string.settings_shake_enabled,
                R.string.settings_shake_enabled_desc,
                settings.shakeEnabled,
            ) { set(settings.copy(shakeEnabled = it)) },
            slider(
                "shake_sensitivity", R.string.settings_shake_sensitivity,
                R.string.settings_shake_sensitivity_desc,
                valueText = settings.shakeSensitivity.toString(),
                value = settings.shakeSensitivity.toFloat(),
                range = 1f..10f, steps = 8,
            ) { set(settings.copy(shakeSensitivity = it.toInt())) },
        ),
        grp(
            R.string.settings_group_misc,
            info(
                "widget_hint", R.string.settings_group_misc,
                summaryText = stringResource(R.string.controls_widget_hint),
            ),
        ),
    ),
)

@Composable
internal fun SettingsBuilderContext.integrationPage(): SettingsPage = page(
    id = "integration",
    titleRes = R.string.settings_section_integration,
    descRes = R.string.settings_section_integration_desc,
    groups = listOf(
        grp(
            null,
            sw(
                "keep_screen_on", R.string.settings_keep_screen_on,
                R.string.settings_keep_screen_on_desc, settings.keepScreenOn,
            ) { set(settings.copy(keepScreenOn = it)) },
            slider(
                "auto_close_idle", R.string.settings_auto_close,
                R.string.settings_auto_close_desc,
                valueText = if (settings.autoCloseIdleMinutes <= 0) {
                    stringResource(R.string.settings_value_never)
                } else {
                    stringResource(
                        R.string.settings_value_minutes,
                        settings.autoCloseIdleMinutes,
                    )
                },
                value = settings.autoCloseIdleMinutes.toFloat(),
                range = 0f..240f, steps = 15,
            ) { set(settings.copy(autoCloseIdleMinutes = it.toInt())) },
        ),
        grp(
            R.string.settings_group_system,
            sw(
                "notif_favorite", R.string.settings_notif_favorite,
                R.string.settings_notification_buttons_desc,
                NotificationButton.FAVORITE in settings.notificationButtons,
            ) { on ->
                set(
                    settings.copy(
                        notificationButtons = if (on) {
                            settings.notificationButtons +
                                NotificationButton.FAVORITE
                        } else {
                            settings.notificationButtons -
                                NotificationButton.FAVORITE
                        },
                    ),
                )
            },
            sw(
                "notif_stop", R.string.settings_notif_stop,
                R.string.settings_notification_buttons_desc,
                NotificationButton.STOP in settings.notificationButtons,
            ) { on ->
                set(
                    settings.copy(
                        notificationButtons = if (on) {
                            settings.notificationButtons +
                                NotificationButton.STOP
                        } else {
                            settings.notificationButtons -
                                NotificationButton.STOP
                        },
                    ),
                )
            },
            sw(
                "notif_shuffle", R.string.settings_notif_shuffle,
                R.string.settings_notification_buttons_desc,
                NotificationButton.SHUFFLE in settings.notificationButtons,
            ) { on ->
                set(
                    settings.copy(
                        notificationButtons = if (on) {
                            settings.notificationButtons +
                                NotificationButton.SHUFFLE
                        } else {
                            settings.notificationButtons -
                                NotificationButton.SHUFFLE
                        },
                    ),
                )
            },
            sw(
                "notif_repeat", R.string.settings_notif_repeat,
                R.string.settings_notification_buttons_desc,
                NotificationButton.REPEAT in settings.notificationButtons,
            ) { on ->
                set(
                    settings.copy(
                        notificationButtons = if (on) {
                            settings.notificationButtons +
                                NotificationButton.REPEAT
                        } else {
                            settings.notificationButtons -
                                NotificationButton.REPEAT
                        },
                    ),
                )
            },
            action(
                "notification_settings", R.string.settings_notification_settings,
                R.string.settings_notification_settings_desc,
                onOpenNotificationSettings,
            ),
            action(
                "permissions", R.string.settings_permissions,
                R.string.settings_permissions_desc, onOpenPermissions,
            ),
            custom(
                "battery_settings", R.string.settings_battery_settings,
                R.string.settings_battery_settings_desc,
            ),
        ),
    ),
)

