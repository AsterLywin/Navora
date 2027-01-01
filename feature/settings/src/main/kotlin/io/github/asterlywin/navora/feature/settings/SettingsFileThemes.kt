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

/** Installed file themes: preview dialog, apply, import/export/delete. */
@Composable
internal fun FileThemesBlock(
    settings: NavoraSettings,
    onSettingsChange: (NavoraSettings) -> Unit,
    installedThemes: List<FileTheme>,
    onImportTheme: () -> Unit,
    onExportTheme: (FileTheme?) -> Unit,
    onDeleteTheme: (FileTheme) -> Unit,
) {
    Column {
        if (installedThemes.isEmpty()) {
            Text(
                text = stringResource(R.string.theme_none_installed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(12.dp))
        }
        var previewThemeId by rememberSaveable(key = "navora.settings.SettingsFileThemes.previewThemeId") { mutableStateOf<String?>(null) }
        val previewTheme = installedThemes.firstOrNull { it.id == previewThemeId }
        installedThemes.forEach { theme ->
            val active = settings.activeFileThemeId == theme.id
            Row(
                Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (active) 2.dp else 1.dp,
                        color = if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        shape = RoundedCornerShape(6.dp),
                    )
                    .clickable { previewThemeId = theme.id }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Palette swatches: background, card, accent, live.
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(theme.background, theme.card, theme.accent, theme.live)
                        .forEach { argb ->
                            Box(
                                Modifier
                                    .size(22.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(argb))
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline,
                                        RoundedCornerShape(4.dp),
                                    ),
                            )
                        }
                }
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(text = theme.name, style = MaterialTheme.typography.bodyLarge)
                    if (theme.author.isNotBlank()) {
                        Text(
                            text = theme.author,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (active) {
                        Text(
                            text = stringResource(R.string.theme_active),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                TextButton(onClick = { onExportTheme(theme) }) {
                    Text(stringResource(R.string.theme_export))
                }
                TextButton(onClick = { onDeleteTheme(theme) }) {
                    Text(stringResource(R.string.theme_delete))
                }
            }
            Spacer(Modifier.size(8.dp))
        }
        previewTheme?.let { theme ->
            NavoraDialog(
    onDismiss = { previewThemeId = null },
    title = theme.name,
    confirmText = stringResource(R.string.theme_apply),
    onConfirm = {
                                onSettingsChange(settings.copy(activeFileThemeId = theme.id))
                                previewThemeId = null
                            },
    dismissText = stringResource(R.string.theme_cancel),
    onDismissButton = { previewThemeId = null },
) {
Column {
                        // Preview on the theme's own colors before applying.
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(theme.cornerRadiusDp.dp))
                                .background(Color(theme.background))
                                .border(
                                    1.dp,
                                    Color(theme.border),
                                    RoundedCornerShape(theme.cornerRadiusDp.dp),
                                )
                                .padding(16.dp),
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.theme_preview_title),
                                    color = Color(theme.text),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = stringResource(R.string.theme_preview_body),
                                    color = Color(theme.textSecondary),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Spacer(Modifier.size(8.dp))
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(theme.card))
                                        .border(
                                            1.dp,
                                            Color(theme.border),
                                            RoundedCornerShape(6.dp),
                                        )
                                        .padding(12.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.theme_preview_card),
                                        color = Color(theme.accent),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                        if (theme.author.isNotBlank()) {
                            Spacer(Modifier.size(8.dp))
                            Text(
                                text = stringResource(
                                    R.string.theme_by_author, theme.author,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
}
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onImportTheme, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.theme_import))
            }
            Button(onClick = { onExportTheme(null) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.theme_export_current))
            }
        }
        if (settings.activeFileThemeId != null) {
            Spacer(Modifier.size(8.dp))
            Button(
                onClick = { onSettingsChange(settings.copy(activeFileThemeId = null)) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.theme_use_ready))
            }
        }
    }
}

