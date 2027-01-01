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

/** Leaf constructors and builder/row contexts. Extracted from SettingsScreen. */
@Composable
internal fun sw(
    id: String,
    titleRes: Int,
    descRes: Int?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
): Leaf = SwitchLeaf(
    id = id,
    titleRes = titleRes,
    titleText = stringResource(titleRes),
    summaryText = if (descRes != null) {
        stringResource(descRes)
    } else {
        stringResource(if (checked) R.string.settings_on else R.string.settings_off)
    },
    checked = checked,
    onChange = onChange,
)

@Composable
internal fun <T> choice(
    id: String,
    titleRes: Int,
    values: List<T>,
    selected: T,
    labelRes: (T) -> Int,
    onSelect: (T) -> Unit,
): Leaf {
    val options = mutableListOf<ChoiceOption>()
    for (value in values) {
        options += ChoiceOption(
            labelText = stringResource(labelRes(value)),
            selected = value == selected,
        ) { onSelect(value) }
    }
    return ChoiceLeaf(
        id = id,
        titleRes = titleRes,
        titleText = stringResource(titleRes),
        summaryText = stringResource(labelRes(selected)),
        options = options,
    )
}

@Composable
internal fun slider(
    id: String,
    titleRes: Int,
    descRes: Int?,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
): Leaf = SliderLeaf(
    id = id,
    titleRes = titleRes,
    titleText = stringResource(titleRes),
    summaryText = descRes?.let { stringResource(it) } ?: "",
    valueText = valueText,
    value = value.coerceIn(range.start, range.endInclusive),
    range = range,
    steps = steps,
    onChange = onChange,
)

@Composable
internal fun action(id: String, titleRes: Int, descRes: Int, onClick: () -> Unit): Leaf =
    ActionLeaf(
        id = id,
        titleRes = titleRes,
        titleText = stringResource(titleRes),
        summaryText = stringResource(descRes),
        onClick = onClick,
    )

@Composable
internal fun info(id: String, titleRes: Int, summaryText: String): Leaf = InfoLeaf(
    id = id,
    titleRes = titleRes,
    titleText = stringResource(titleRes),
    summaryText = summaryText,
)

@Composable
internal fun custom(id: String, titleRes: Int, summaryRes: Int): Leaf = CustomLeaf(
    id = id,
    titleRes = titleRes,
    titleText = stringResource(titleRes),
    summaryText = stringResource(summaryRes),
)

@Composable
internal fun nav(id: String, titleRes: Int, descRes: Int, targetPageId: String): Leaf =
    NavLeaf(
        id = id,
        titleRes = titleRes,
        titleText = stringResource(titleRes),
        summaryText = stringResource(descRes),
        targetPageId = targetPageId,
    )

@Composable
internal fun grp(titleRes: Int?, vararg leaves: Leaf): SettingsGroup = SettingsGroup(
    titleRes = titleRes,
    titleText = titleRes?.let { stringResource(it) },
    leaves = leaves.toList(),
)

@Composable
internal fun page(
    id: String,
    titleRes: Int,
    descRes: Int,
    groups: List<SettingsGroup>,
    children: List<SettingsPage> = emptyList(),
): SettingsPage = SettingsPage(
    id = id,
    titleRes = titleRes,
    titleText = stringResource(titleRes),
    descText = stringResource(descRes),
    groups = groups,
    children = children,
)

internal fun layoutSkinLabel(skin: LayoutSkin): Int = when (skin) {
    LayoutSkin.CLASSIC -> R.string.layout_skin_classic
    LayoutSkin.COMPACT -> R.string.layout_skin_compact
    LayoutSkin.IMMERSIVE -> R.string.layout_skin_immersive
    LayoutSkin.MINIMAL -> R.string.layout_skin_minimal
}

internal fun layoutSkinDesc(skin: LayoutSkin): Int = when (skin) {
    LayoutSkin.CLASSIC -> R.string.layout_skin_classic_desc
    LayoutSkin.COMPACT -> R.string.layout_skin_compact_desc
    LayoutSkin.IMMERSIVE -> R.string.layout_skin_immersive_desc
    LayoutSkin.MINIMAL -> R.string.layout_skin_minimal_desc
}

internal fun readyThemeLabel(theme: ReadyTheme): Int = when (theme) {
    ReadyTheme.SHADOW_MASK -> R.string.ready_theme_shadow
    ReadyTheme.MIDNIGHT -> R.string.ready_theme_midnight
    ReadyTheme.CRIMSON -> R.string.ready_theme_crimson
    ReadyTheme.GRAPHITE -> R.string.ready_theme_graphite
    ReadyTheme.PORCELAIN -> R.string.ready_theme_porcelain
}

// -- The tree: 12 the reference player sections + About. --------------------------------
// Perf (audit item 21): pages are builders, not values. Building all
// 13 sections (109 leaves, each resolving strings and capturing
// settings) on every recomposition made every slider tick rebuild
// the whole tree. Now only what is on screen is built: nothing at
// the root (metadata below paints it), the drilled section on a
// page, and everything only while searching / picking a choice.

/** Inputs the page builders capture; state hoisting unchanged. */
internal class SettingsBuilderContext(
    val settings: NavoraSettings,
    val set: (NavoraSettings) -> Unit,
    val folders: List<String>,
    val onRescan: () -> Unit,
    val versionName: String,
    val onCreateBackup: () -> Unit,
    val onRestoreBackup: () -> Unit,
    val onExportSettings: () -> Unit,
    val onImportSettings: () -> Unit,
    val onOpenSound: () -> Unit,
    val onOpenNotificationSettings: () -> Unit,
    val onOpenPermissions: () -> Unit,
    val onRemoveMissing: () -> Unit,
    val onFlushCoverCache: () -> Unit,
)

/** Inputs leaf-row rendering captures; navigation stays in SettingsScreen. */
internal class SettingsRowContext(
    val settings: NavoraSettings,
    val onSettingsChange: (NavoraSettings) -> Unit,
    val set: (NavoraSettings) -> Unit,
    val folders: List<String>,
    val versionName: String,
    val installedThemes: List<FileTheme>,
    val onImportTheme: () -> Unit,
    val onExportTheme: (FileTheme?) -> Unit,
    val onDeleteTheme: (FileTheme) -> Unit,
    val updateState: UpdateUiState,
    val onCheckUpdate: () -> Unit,
    val onDownloadUpdate: (UpdateRelease) -> Unit,
    val onInstallUpdate: () -> Unit,
    val onOpenBatterySettings: () -> Unit,
    val proxyConfig: ProxyConfig,
    val proxyHasPassword: Boolean,
    val onSaveProxy: (ProxyConfig, String?) -> Unit,
    val proxyTestState: ProxyTestUiState,
    val onTestProxy: (ProxyConfig, String?) -> Unit,
    val languagePackState: LanguagePackUiState,
    val onFetchLanguageIndex: () -> Unit,
    val onDownloadLanguagePack: (LanguageIndexEntry) -> Unit,
    val onDeleteLanguagePack: (String) -> Unit,
    val highlightLeafId: String?,
    val separator: String,
    val onChoice: (String) -> Unit,
    val onNavigate: (String) -> Unit,
)
