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

/** Leaf row rendering. Extracted from SettingsScreen; behavior unchanged. */
@Composable
internal fun RowTexts(title: String, summary: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
        )
        if (summary.isNotBlank()) {
            Spacer(Modifier.size(2.dp))
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Current-value pill: the chosen value reads at a glance, classic-style. */
@Composable
internal fun ValuePill(text: String) {
    Text(
        text = localizedSettingsValue(text),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                shape = RoundedCornerShape(6.dp),
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
internal fun SettingsRowContext.LeafRow(leaf: Leaf) {
    val highlighted = leaf.id == highlightLeafId
    val rowModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .then(
            if (highlighted) {
                Modifier
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    )
                    .border(
                        width = 2.dp,
                        color = NavoraIdentity.LiveRed,
                        shape = RoundedCornerShape(6.dp),
                    )
            } else {
                Modifier
            },
        )
        .padding(horizontal = 16.dp, vertical = 12.dp)
    when (leaf) {
        is SwitchLeaf -> Row(
            rowModifier.clickable(role = Role.Switch) {
                leaf.onChange(!leaf.checked)
            },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RowTexts(leaf.titleText, leaf.summaryText, Modifier.weight(1f))
            Spacer(Modifier.size(12.dp))
            Switch(
                checked = leaf.checked,
                onCheckedChange = leaf.onChange,
                modifier = Modifier.testTag("settings_switch_" + leaf.id),
            )
        }
        is ChoiceLeaf -> Row(
            rowModifier.clickable { onChoice(leaf.id) },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RowTexts(leaf.titleText, "", Modifier.weight(1f))
            Spacer(Modifier.size(12.dp))
            ValuePill(leaf.summaryText)
            Spacer(Modifier.size(4.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        is SliderLeaf -> Column(rowModifier) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = leaf.titleText,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = localizedSettingsValue(leaf.valueText),
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = if (
                        LocalConfiguration.current.locales[0]
                            ?.language in listOf("fa", "ar")
                    ) {
                        FontFamily.Default
                    } else {
                        FontFamily.Monospace
                    },
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            if (leaf.summaryText.isNotBlank()) {
                Text(
                    text = leaf.summaryText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // Local drag value: the thumb follows the finger from
            // row-local state, so a tick does not wait on the
            // settings round-trip to repaint this row.
            var dragValue by remember(leaf.id) {
                mutableStateOf(leaf.value)
            }
            if (dragValue != leaf.value &&
                kotlin.math.abs(dragValue - leaf.value) > 0.0001f
            ) {
                // External change (reset/import) while not dragging:
                // the stepped commit echoes back equal, so only a
                // real outside change lands here.
                dragValue = leaf.value
            }
            Slider(
                value = dragValue,
                onValueChange = { value ->
                    dragValue = value
                    leaf.onChange(value)
                },
                valueRange = leaf.range,
                steps = leaf.steps,
            )
        }
        is ActionLeaf -> Row(
            rowModifier.clickable { leaf.onClick() },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RowTexts(leaf.titleText, leaf.summaryText, Modifier.weight(1f))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        is NavLeaf -> Row(
            rowModifier.clickable {
                onNavigate(leaf.targetPageId)
            },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RowTexts(leaf.titleText, leaf.summaryText, Modifier.weight(1f))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        is InfoLeaf -> Row(rowModifier, verticalAlignment = Alignment.CenterVertically) {
            RowTexts(leaf.titleText, leaf.summaryText, Modifier.weight(1f))
        }
        is CustomLeaf -> Column(rowModifier) {
            // About hero carries name + version; the generic leaf
            // header above it duplicated «درباره» / version.
            if (leaf.id != "about") {
                RowTexts(leaf.titleText, leaf.summaryText)
                Spacer(Modifier.size(12.dp))
            }
            when (leaf.id) {
                "layout_skin" -> Column {
                    // Live preview cards: each schematic is drawn
                    // from the preset's real spec (cover inset,
                    // waveform height, row density, mini-player),
                    // and tapping applies the skin immediately —
                    // the whole app behind settings rearranges.
                    LayoutSkin.entries.chunked(2).forEach { pair ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement =
                                Arrangement.spacedBy(10.dp),
                        ) {
                            pair.forEach { skin ->
                                val spec = skin.spec
                                val selected = settings.layoutSkin == skin
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .clip(
                                            RoundedCornerShape(
                                                spec.cornerDp.dp,
                                            ),
                                        )
                                        .background(
                                            MaterialTheme.colorScheme
                                                .surface,
                                        )
                                        .border(
                                            width = if (selected) {
                                                2.dp
                                            } else {
                                                1.dp
                                            },
                                            color = if (selected) {
                                                NavoraIdentity.LiveRed
                                            } else {
                                                MaterialTheme.colorScheme
                                                    .outline
                                            },
                                            shape = RoundedCornerShape(
                                                spec.cornerDp.dp,
                                            ),
                                        )
                                        .clickable {
                                            set(
                                                settings.copy(
                                                    layoutSkin = skin,
                                                ),
                                            )
                                        }
                                        .padding(10.dp),
                                ) {
                                    // Cover, inset by the preset.
                                    Box(
                                        Modifier.fillMaxWidth(),
                                        contentAlignment =
                                            Alignment.Center,
                                    ) {
                                        Box(
                                            Modifier
                                                .fillMaxWidth(
                                                    (1f - spec
                                                        .playerCoverHorizontalPaddingDp /
                                                        90f)
                                                        .coerceIn(0.35f, 1f),
                                                )
                                                .height(44.dp)
                                                .clip(
                                                    RoundedCornerShape(
                                                        spec
                                                            .playerCoverCornerDp
                                                            .dp,
                                                    ),
                                                )
                                                .background(
                                                    MaterialTheme
                                                        .colorScheme
                                                        .surfaceVariant,
                                                )
                                                .border(
                                                    1.dp,
                                                    MaterialTheme
                                                        .colorScheme
                                                        .outline,
                                                    RoundedCornerShape(
                                                        spec
                                                            .playerCoverCornerDp
                                                            .dp,
                                                    ),
                                                ),
                                            contentAlignment =
                                                Alignment.Center,
                                        ) {
                                            MaskEmblem(
                                                Modifier.size(22.dp),
                                                color = MaterialTheme
                                                    .colorScheme
                                                    .onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.size(6.dp))
                                    // Waveform bar, preset height.
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(
                                                (spec
                                                    .playerWaveformHeightDp /
                                                    4f).dp,
                                            )
                                            .background(
                                                NavoraIdentity.LiveRed
                                                    .copy(alpha = 0.55f),
                                            ),
                                    )
                                    Spacer(Modifier.size(6.dp))
                                    // Library rows, preset density.
                                    repeat(3) {
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .height(
                                                    (spec
                                                        .libraryRowHeightDp /
                                                        3f).dp,
                                                ),
                                            verticalAlignment =
                                                Alignment
                                                    .CenterVertically,
                                        ) {
                                            if (spec.libraryShowCover) {
                                                Box(
                                                    Modifier
                                                        .size(
                                                            (spec
                                                                .libraryCoverDp /
                                                                3f).dp,
                                                        )
                                                        .background(
                                                            MaterialTheme
                                                                .colorScheme
                                                                .surfaceVariant,
                                                        ),
                                                )
                                                Spacer(
                                                    Modifier.size(6.dp),
                                                )
                                            }
                                            Box(
                                                Modifier
                                                    .weight(1f)
                                                    .height(5.dp)
                                                    .background(
                                                        MaterialTheme
                                                            .colorScheme
                                                            .onSurfaceVariant
                                                            .copy(
                                                                alpha =
                                                                    0.6f,
                                                            ),
                                                    ),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.size(6.dp))
                                    // Mini-player bar, preset height.
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(
                                                (spec.miniHeightDp /
                                                    3f).dp,
                                            )
                                            .background(
                                                MaterialTheme.colorScheme
                                                    .surfaceVariant,
                                            ),
                                    )
                                    Spacer(Modifier.size(8.dp))
                                    Row(
                                        verticalAlignment =
                                            Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(
                                                layoutSkinLabel(skin),
                                            ),
                                            style = MaterialTheme
                                                .typography.titleSmall,
                                            fontWeight =
                                                FontWeight.SemiBold,
                                            color = if (selected) {
                                                NavoraIdentity.LiveRed
                                            } else {
                                                MaterialTheme.colorScheme
                                                    .onSurface
                                            },
                                            modifier =
                                                Modifier.weight(1f),
                                        )
                                        if (selected) {
                                            Icon(
                                                Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = NavoraIdentity
                                                    .LiveRed,
                                                modifier =
                                                    Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = stringResource(
                                            layoutSkinDesc(skin),
                                        ),
                                        style = MaterialTheme.typography
                                            .bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                    )
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                        Spacer(Modifier.size(10.dp))
                    }
                }
                "accent" -> FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AccentColor.entries.forEach { accent ->
                        val selected = settings.accent == accent
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(accent.argb))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    },
                                    shape = RoundedCornerShape(6.dp),
                                )
                                .clickable { set(settings.copy(accent = accent)) },
                        )
                    }
                }
                "day_night_file_themes" -> Column {
                    // Per-slot file theme: None + installed themes as
                    // chips. A slot file theme wins over that slot's
                    // ready theme; the night schedule picks the slot.
                    listOf(
                        R.string.settings_day_file_theme to
                            settings.dayFileThemeId,
                        R.string.settings_night_file_theme to
                            settings.nightFileThemeId,
                    ).forEach { (labelRes, selectedId) ->
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.size(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val options: List<Pair<String?, String>> =
                                listOf(
                                    null to stringResource(
                                        R.string.settings_file_theme_none,
                                    ),
                                ) + installedThemes.map { it.id to it.name }
                            options.forEach { (id, name) ->
                                val selected = selectedId == id
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outline
                                            },
                                            shape = RoundedCornerShape(6.dp),
                                        )
                                        .clickable {
                                            set(
                                                if (labelRes ==
                                                    R.string.settings_day_file_theme
                                                ) {
                                                    settings.copy(
                                                        dayFileThemeId = id,
                                                    )
                                                } else {
                                                    settings.copy(
                                                        nightFileThemeId = id,
                                                    )
                                                },
                                            )
                                        }
                                        .padding(
                                            horizontal = 10.dp,
                                            vertical = 6.dp,
                                        ),
                                )
                            }
                        }
                        Spacer(Modifier.size(12.dp))
                    }
                }
                "folders" -> Column {
                    if (folders.isEmpty()) {
                        Text(
                            text = stringResource(R.string.settings_folders_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    folders.forEach { folder ->
                        val included = folder !in settings.excludedFolders
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val excluded =
                                        settings.excludedFolders.toMutableSet()
                                    if (included) {
                                        excluded.add(folder)
                                    } else {
                                        excluded.remove(folder)
                                    }
                                    set(settings.copy(excludedFolders = excluded))
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = included,
                                onCheckedChange = { checked ->
                                    val excluded =
                                        settings.excludedFolders.toMutableSet()
                                    if (checked) {
                                        excluded.remove(folder)
                                    } else {
                                        excluded.add(folder)
                                    }
                                    set(settings.copy(excludedFolders = excluded))
                                },
                            )
                            Text(
                                text = folder.ifBlank {
                                    stringResource(R.string.settings_folder_root)
                                }.let { FolderExclusions.displayName(it) },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                "file_themes" -> FileThemesBlock(
                    settings = settings,
                    onSettingsChange = onSettingsChange,
                    installedThemes = installedThemes,
                    onImportTheme = onImportTheme,
                    onExportTheme = onExportTheme,
                    onDeleteTheme = onDeleteTheme,
                )
                "battery_settings" -> BatteryBlock(
                    onOpenBatterySettings = onOpenBatterySettings,
                )
                "proxy" -> ProxyBlock(
                    proxyConfig = proxyConfig,
                    proxyHasPassword = proxyHasPassword,
                    onSaveProxy = onSaveProxy,
                    proxyTestState = proxyTestState,
                    onTestProxy = onTestProxy,
                )
                "update" -> UpdateBlock(
                    updateState = updateState,
                    onCheckUpdate = onCheckUpdate,
                    onDownloadUpdate = onDownloadUpdate,
                    onInstallUpdate = onInstallUpdate,
                )
                "language_packs" -> LanguagePacksBlock(
                    state = languagePackState,
                    activeCode = settings.languagePackCode,
                    onFetch = onFetchLanguageIndex,
                    onDownload = onDownloadLanguagePack,
                    onDelete = onDeleteLanguagePack,
                    onUse = { code ->
                        set(settings.copy(languagePackCode = code))
                    },
                )
                "about" -> AboutBlock(versionName)
            }
        }
    }
}

@Composable
internal fun SettingsRowContext.GroupCard(group: SettingsGroup) {
    if (group.titleText != null) {
        Spacer(Modifier.size(22.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(width = 3.dp, height = 18.dp)
                    .background(NavoraIdentity.LiveRed),
            )
            Spacer(Modifier.size(8.dp))
            Text(
                text = group.titleText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = localizedSettingsValue(
                    group.leaves.size.toString(),
                ),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Default,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(8.dp))
    } else {
        Spacer(Modifier.size(12.dp))
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(6.dp),
            ),
    ) {
        group.leaves.forEachIndexed { index, leaf ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            LeafRow(leaf)
        }
    }
}

internal fun sectionIcon(id: String): ImageVector = when (id) {
    "interface" -> Icons.Filled.Palette
    "sound" -> Icons.Filled.GraphicEq
    "playback" -> Icons.Filled.PlayArrow
    "adding_files" -> Icons.Filled.FolderOpen
    "playlists" -> Icons.Filled.QueueMusic
    "library" -> Icons.Filled.LibraryMusic
    "bookmarks" -> Icons.Filled.Bookmark
    "album_arts" -> Icons.Filled.Image
    "control" -> Icons.Filled.TouchApp
    "integration" -> Icons.Filled.Extension
    "network" -> Icons.Filled.Language
    "backup" -> Icons.Filled.Backup
    else -> Icons.Filled.Info
}

/** Cheap current-value line for root cards; never builds the tree. */
@Composable
internal fun SettingsRowContext.sectionValue(id: String): String? = when (id) {
    "interface" -> stringResource(
        when (settings.language) {
            AppLanguage.SYSTEM -> R.string.settings_language_system
            AppLanguage.PERSIAN -> R.string.settings_language_persian
            AppLanguage.ENGLISH -> R.string.settings_language_english
        },
    ) + separator + stringResource(readyThemeLabel(settings.readyTheme)) +
        separator + stringResource(layoutSkinLabel(settings.layoutSkin))
    "sound" -> stringResource(
        R.string.settings_root_equalizer,
        stringResource(
            if (settings.equalizer.enabled) {
                R.string.settings_on
            } else {
                R.string.settings_off
            },
        ),
    )
    "network" -> stringResource(
        R.string.settings_root_proxy,
        stringResource(
            if (proxyConfig.type == ProxyType.NONE) {
                R.string.settings_off
            } else {
                R.string.settings_on
            },
        ),
    )
    "backup" -> stringResource(
        R.string.settings_root_updates,
        stringResource(
            if (settings.updateCheckOnStart) {
                R.string.settings_on
            } else {
                R.string.settings_off
            },
        ),
    )
    "about" -> stringResource(R.string.settings_about_version, versionName)
    else -> null
}

