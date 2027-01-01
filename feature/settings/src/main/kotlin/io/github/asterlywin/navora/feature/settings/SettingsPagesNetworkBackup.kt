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
internal fun SettingsBuilderContext.networkPage(): SettingsPage = page(
    id = "network",
    titleRes = R.string.settings_section_network,
    descRes = R.string.settings_section_network_desc,
    groups = listOf(
        grp(
            null,
            choice(
                "user_agent", R.string.settings_user_agent,
                UserAgentChoice.entries, settings.userAgent,
                labelRes = {
                    when (it) {
                        UserAgentChoice.NAVORA -> R.string.user_agent_navora
                        UserAgentChoice.BROWSER -> R.string.user_agent_browser
                    }
                },
            ) { set(settings.copy(userAgent = it)) },
        ),
        grp(
            R.string.settings_group_proxy,
            custom("proxy", R.string.settings_proxy, R.string.settings_proxy_desc),
        ),
        grp(
            R.string.settings_group_stream,
            slider(
                "stream_buffer", R.string.settings_stream_buffer,
                R.string.settings_stream_buffer_desc,
                valueText = stringResource(
                    R.string.settings_stream_buffer_value,
                    settings.streamBufferSeconds,
                ),
                value = settings.streamBufferSeconds.toFloat(),
                range = 2f..60f, steps = 28,
            ) { set(settings.copy(streamBufferSeconds = it.toInt())) },
            sw(
                "stream_reconnect", R.string.settings_stream_reconnect,
                R.string.settings_stream_reconnect_desc, settings.streamReconnect,
            ) { set(settings.copy(streamReconnect = it)) },
            slider(
                "stream_attempts", R.string.settings_stream_attempts, null,
                valueText = stringResource(
                    R.string.settings_stream_attempts_value,
                    settings.streamReconnectAttempts,
                ),
                value = settings.streamReconnectAttempts.toFloat(),
                range = 0f..10f, steps = 9,
            ) { set(settings.copy(streamReconnectAttempts = it.toInt())) },
            slider(
                "network_timeout", R.string.settings_network_timeout, null,
                valueText = stringResource(
                    R.string.settings_network_timeout_value,
                    settings.networkTimeoutSeconds,
                ),
                value = settings.networkTimeoutSeconds.toFloat(),
                range = 3f..60f, steps = 18,
            ) { set(settings.copy(networkTimeoutSeconds = it.toInt())) },
        ),
    ),
)

@Composable
internal fun SettingsBuilderContext.backupPage(): SettingsPage = page(
    id = "backup",
    titleRes = R.string.settings_section_backup,
    descRes = R.string.settings_section_backup_desc,
    groups = listOf(
        grp(
            R.string.settings_section_backup,
            action(
                "backup_create", R.string.backup_create,
                R.string.backup_create_desc, onCreateBackup,
            ),
            action(
                "backup_restore", R.string.backup_restore,
                R.string.backup_restore_desc, onRestoreBackup,
            ),
            action(
                "settings_export", R.string.settings_export,
                R.string.settings_export_desc, onExportSettings,
            ),
            action(
                "settings_import", R.string.settings_import,
                R.string.settings_import_desc, onImportSettings,
            ),
        ),
        grp(
            R.string.settings_section_updates,
            sw(
                "update_on_start", R.string.settings_update_on_start,
                R.string.settings_update_on_start_desc,
                settings.updateCheckOnStart,
            ) { set(settings.copy(updateCheckOnStart = it)) },
            custom("update", R.string.update_check, R.string.settings_update_desc),
        ),
    ),
)

@Composable
internal fun SettingsBuilderContext.aboutPage(): SettingsPage = page(
    id = "about",
    titleRes = R.string.settings_section_about,
    descRes = R.string.settings_section_about_desc,
    groups = listOf(
        grp(
            null,
            CustomLeaf(
                id = "about",
                titleRes = R.string.settings_section_about,
                titleText = stringResource(R.string.settings_section_about),
                summaryText = stringResource(
                    R.string.settings_about_version, versionName,
                ),
            ),
        ),
    ),
)

