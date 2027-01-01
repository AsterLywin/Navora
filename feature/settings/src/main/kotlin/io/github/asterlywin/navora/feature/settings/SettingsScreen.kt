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
// The same tree drives rendering and the search registry, so a leaf can never
// exist on a page without being searchable, or the other way round.
// ---------------------------------------------------------------------------

private sealed interface Leaf {
    val id: String
    val titleRes: Int
    val titleText: String
    val summaryText: String
}

private data class SwitchLeaf(
    override val id: String,
    override val titleRes: Int,
    override val titleText: String,
    override val summaryText: String,
    val checked: Boolean,
    val onChange: (Boolean) -> Unit,
) : Leaf

private data class ChoiceOption(
    val labelText: String,
    val selected: Boolean,
    val onSelect: () -> Unit,
)

private data class ChoiceLeaf(
    override val id: String,
    override val titleRes: Int,
    override val titleText: String,
    override val summaryText: String,
    val options: List<ChoiceOption>,
) : Leaf

private data class SliderLeaf(
    override val id: String,
    override val titleRes: Int,
    override val titleText: String,
    override val summaryText: String,
    val valueText: String,
    val value: Float,
    val range: ClosedFloatingPointRange<Float>,
    val steps: Int,
    val onChange: (Float) -> Unit,
) : Leaf

private data class ActionLeaf(
    override val id: String,
    override val titleRes: Int,
    override val titleText: String,
    override val summaryText: String,
    val onClick: () -> Unit,
) : Leaf

private data class InfoLeaf(
    override val id: String,
    override val titleRes: Int,
    override val titleText: String,
    override val summaryText: String,
) : Leaf

/** Leaf rendered by a dedicated block (folders, file themes, update, about…). */
private data class CustomLeaf(
    override val id: String,
    override val titleRes: Int,
    override val titleText: String,
    override val summaryText: String,
) : Leaf

/** Row that drills into a child page (Sound sub-pages, the reference player way). */
private data class NavLeaf(
    override val id: String,
    override val titleRes: Int,
    override val titleText: String,
    override val summaryText: String,
    val targetPageId: String,
) : Leaf

private data class SettingsGroup(
    val titleRes: Int?,
    val titleText: String?,
    val leaves: List<Leaf>,
)

private data class SettingsPage(
    val id: String,
    val titleRes: Int,
    val titleText: String,
    val descText: String,
    val groups: List<SettingsGroup>,
    val children: List<SettingsPage> = emptyList(),
)

/** One searchable leaf plus where it lives. */
private data class RegistryEntry(
    val leaf: Leaf,
    val pagePath: List<String>,
    val breadcrumbText: String,
)

/** Downloadable-language UI state; owned by the app layer. */
sealed interface LanguagePackUiState {
    data object Idle : LanguagePackUiState
    data object FetchingIndex : LanguagePackUiState
    data class Available(
        val entries: List<LanguageIndexEntry>,
        /** code -> installed version. */
        val installed: Map<String, Int>,
        val downloadingCode: String? = null,
    ) : LanguagePackUiState

    data class Error(val offline: Boolean) : LanguagePackUiState
}

/**
 * W5 settings: an classic-style deep tree. Root lists the 12 sections plus About
 * under a search field that filters every leaf in the tree; tapping a result
 * (or a section) drills down an internal back stack, and system Back pops one
 * page before leaving settings. Mask identity: sharp 6dp corners, flat 1dp
 * bordered cards, crack dividers under group headers, mono numbers.
 */
@OptIn(ExperimentalLayoutApi::class)
/**
 * Settings numeric values in fa/ar: Persian/Arabic-Indic digits,
 * bidi-isolated so a value like «×۱٫۰۰» or «۱۰۰٪» never reorders or
 * collides with neighbouring Latin text (Aster: Persian and English
 * numerals overlapping in settings). Technical strings without
 * digits pass through untouched.
 */
internal fun localizeSettingsDigits(text: String, language: String): String {
    val zero = when (language) {
        "fa" -> '۰'
        "ar" -> '٠'
        else -> return text
    }
    if (text.none { it.isDigit() }) return text
    val converted = buildString(text.length) {
        for (ch in text) {
            append(
                when {
                    ch in '0'..'9' -> zero + (ch - '0')
                    ch == '.' && language == "fa" -> '٫'
                    else -> ch
                },
            )
        }
    }
    // First-strong isolate: keeps sign/percent placement stable in RTL.
    return "\u2066" + converted + "\u2069"
}

@Composable
internal fun localizedSettingsValue(text: String): String =
    localizeSettingsDigits(
        text,
        LocalConfiguration.current.locales[0]?.language.orEmpty(),
    )

@Composable
fun SettingsScreen(
    settings: NavoraSettings,
    onSettingsChange: (NavoraSettings) -> Unit,
    folders: List<String>,
    onRescan: () -> Unit,
    versionName: String,
    modifier: Modifier = Modifier,
    onCreateBackup: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
    onExportSettings: () -> Unit = {},
    onImportSettings: () -> Unit = {},
    // Phase 7: file themes + updates. State lives in the app layer.
    installedThemes: List<FileTheme> = emptyList(),
    onImportTheme: () -> Unit = {},
    onExportTheme: (FileTheme?) -> Unit = {},
    onDeleteTheme: (FileTheme) -> Unit = {},
    updateState: UpdateUiState = UpdateUiState.Idle,
    onCheckUpdate: () -> Unit = {},
    onDownloadUpdate: (UpdateRelease) -> Unit = {},
    onInstallUpdate: () -> Unit = {},
    // W5 wiring: deep links / one-shot actions owned by the app layer.
    onOpenSound: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    onOpenPermissions: () -> Unit = {},
    onOpenBatterySettings: () -> Unit = {},
    onRemoveMissing: () -> Unit = {},
    onFlushCoverCache: () -> Unit = {},
    // Proxy: config/password live outside NavoraSettings (never in backup);
    // the app layer owns storage (Keystore) and the connection test.
    proxyConfig: ProxyConfig = ProxyConfig(),
    proxyHasPassword: Boolean = false,
    onSaveProxy: (ProxyConfig, String?) -> Unit = { _, _ -> },
    proxyTestState: ProxyTestUiState = ProxyTestUiState.Idle,
    onTestProxy: (ProxyConfig, String?) -> Unit = { _, _ -> },
    // Downloadable language packs: state + actions in the app layer;
    // network only on the explicit fetch/download taps.
    languagePackState: LanguagePackUiState = LanguagePackUiState.Idle,
    onFetchLanguageIndex: () -> Unit = {},
    onDownloadLanguagePack: (LanguageIndexEntry) -> Unit = {},
    onDeleteLanguagePack: (String) -> Unit = {},
    /** Deep link (drawer Themes/About): page + leaf to land on. */
    deepLinkPageId: String? = null,
    deepLinkLeafId: String? = null,
    deepLinkNonce: Int = 0,
) {
    fun set(next: NavoraSettings) = onSettingsChange(next)

    // Internal drill-down stack of page ids; empty = root.
    // List<String> is Serializable, so the default saver persists the stack.
    var path by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var choiceLeafId by rememberSaveable { mutableStateOf<String?>(null) }
    var highlightLeafId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(deepLinkNonce) {
        if (deepLinkNonce > 0) {
            // Null page = Settings root (plain Settings drawer entry):
            // clear any previous deep-linked subsection.
            path = deepLinkPageId?.let { listOf(it) } ?: emptyList()
            highlightLeafId = deepLinkLeafId
            searchQuery = ""
        }
    }
    BackHandler(enabled = path.isNotEmpty()) {
        path = path.dropLast(1)
        highlightLeafId = null
    }

    // -- Leaf/page constructors: resolve texts once, here in composition. ----
    @Composable
    fun sw(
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
    fun <T> choice(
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
    fun slider(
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
    fun action(id: String, titleRes: Int, descRes: Int, onClick: () -> Unit): Leaf =
        ActionLeaf(
            id = id,
            titleRes = titleRes,
            titleText = stringResource(titleRes),
            summaryText = stringResource(descRes),
            onClick = onClick,
        )

    @Composable
    fun info(id: String, titleRes: Int, summaryText: String): Leaf = InfoLeaf(
        id = id,
        titleRes = titleRes,
        titleText = stringResource(titleRes),
        summaryText = summaryText,
    )

    @Composable
    fun custom(id: String, titleRes: Int, summaryRes: Int): Leaf = CustomLeaf(
        id = id,
        titleRes = titleRes,
        titleText = stringResource(titleRes),
        summaryText = stringResource(summaryRes),
    )

    @Composable
    fun nav(id: String, titleRes: Int, descRes: Int, targetPageId: String): Leaf =
        NavLeaf(
            id = id,
            titleRes = titleRes,
            titleText = stringResource(titleRes),
            summaryText = stringResource(descRes),
            targetPageId = targetPageId,
        )

    @Composable
    fun grp(titleRes: Int?, vararg leaves: Leaf): SettingsGroup = SettingsGroup(
        titleRes = titleRes,
        titleText = titleRes?.let { stringResource(it) },
        leaves = leaves.toList(),
    )

    @Composable
    fun page(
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

    fun layoutSkinLabel(skin: LayoutSkin): Int = when (skin) {
        LayoutSkin.CLASSIC -> R.string.layout_skin_classic
        LayoutSkin.COMPACT -> R.string.layout_skin_compact
        LayoutSkin.IMMERSIVE -> R.string.layout_skin_immersive
        LayoutSkin.MINIMAL -> R.string.layout_skin_minimal
    }

    fun layoutSkinDesc(skin: LayoutSkin): Int = when (skin) {
        LayoutSkin.CLASSIC -> R.string.layout_skin_classic_desc
        LayoutSkin.COMPACT -> R.string.layout_skin_compact_desc
        LayoutSkin.IMMERSIVE -> R.string.layout_skin_immersive_desc
        LayoutSkin.MINIMAL -> R.string.layout_skin_minimal_desc
    }

    fun readyThemeLabel(theme: ReadyTheme): Int = when (theme) {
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
    val rootSections: List<Triple<String, Int, Int>> = listOf(
        Triple("interface", R.string.settings_section_interface, R.string.settings_section_interface_desc),
        Triple("sound", R.string.settings_section_sound, R.string.settings_section_sound_desc),
        Triple("playback", R.string.settings_section_playback, R.string.settings_section_playback_desc),
        Triple("adding_files", R.string.settings_section_adding_files, R.string.settings_section_adding_files_desc),
        Triple("playlists", R.string.settings_section_playlists, R.string.settings_section_playlists_desc),
        Triple("library", R.string.settings_section_library, R.string.settings_section_library_desc),
        Triple("bookmarks", R.string.settings_section_bookmarks, R.string.settings_section_bookmarks_desc),
        Triple("album_arts", R.string.settings_section_album_arts, R.string.settings_section_album_arts_desc),
        Triple("control", R.string.settings_section_controls, R.string.settings_section_controls_desc),
        Triple("integration", R.string.settings_section_integration, R.string.settings_section_integration_desc),
        Triple("network", R.string.settings_section_network, R.string.settings_section_network_desc),
        Triple("backup", R.string.settings_section_backup, R.string.settings_section_backup_desc),
        Triple("about", R.string.settings_section_about, R.string.settings_section_about_desc),
    )
    val rootBuilders: List<Pair<String, @Composable () -> SettingsPage>> = listOf(
        "interface" to { page(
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
        ) },
        "sound" to { page(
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
        ) },
        "playback" to { page(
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
        ) },
        "adding_files" to { page(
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
        ) },
        "playlists" to { page(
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
                        "smart_auto_update", R.string.smart_auto_update,
                        R.string.smart_auto_update_desc,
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
        ) },
        "library" to { page(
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
        ) },
        "bookmarks" to { page(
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
        ) },
        "album_arts" to { page(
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
        ) },
        "control" to { page(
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
        ) },
        "integration" to { page(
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
        ) },
        "network" to { page(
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
        ) },
        "backup" to { page(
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
        ) },
        "about" to { page(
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
        ) },
    )

    val roots: List<SettingsPage> = when {
        searchQuery.isNotBlank() || choiceLeafId != null ->
            rootBuilders.map { it.second() }
        path.isNotEmpty() -> rootBuilders
            .filter { it.first == path.first() }
            .map { it.second() }
        else -> emptyList()
    }

    // -- Flatten pages + build the search registry from the same tree. ------
    // roots is rebuilt every recomposition (leaves capture live settings),
    // so remember(roots) never actually cached: flattening + registry ran
    // on every slider tick. Build each only when it is actually shown —
    // pagesById when drilled into a page, the registry when searching or
    // a choice dialog is open.
    val pagesById = if (path.isEmpty()) {
        emptyMap()
    } else {
        val map = mutableMapOf<String, SettingsPage>()
        fun walk(page: SettingsPage) {
            map[page.id] = page
            page.children.forEach(::walk)
        }
        roots.forEach(::walk)
        map
    }
    val separator = stringResource(R.string.settings_path_separator)
    val settingsTitle = stringResource(R.string.settings_title)
    fun buildRegistry(
        roots: List<SettingsPage>,
        separator: String,
        settingsTitle: String,
    ): List<RegistryEntry> {
        val entries = mutableListOf<RegistryEntry>()
        fun walk(page: SettingsPage, pagePath: List<String>, titles: List<String>) {
            val here = pagePath + page.id
            val hereTitles = titles + page.titleText
            for (group in page.groups) {
                val crumbTitles =
                    if (group.titleText != null) hereTitles + group.titleText else hereTitles
                for (leaf in group.leaves) {
                    entries += RegistryEntry(
                        leaf = leaf,
                        pagePath = here,
                        breadcrumbText = (listOf(settingsTitle) + crumbTitles)
                            .joinToString(separator),
                    )
                }
            }
            page.children.forEach { walk(it, here, hereTitles) }
        }
        roots.forEach { walk(it, emptyList(), emptyList()) }
        return entries
    }
    val registry: List<RegistryEntry> =
        if (searchQuery.isBlank() && choiceLeafId == null) {
            emptyList()
        } else {
            buildRegistry(roots, separator, settingsTitle)
        }

    // -- Row rendering -------------------------------------------------------
    @Composable
    fun RowTexts(title: String, summary: String, modifier: Modifier = Modifier) {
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
    fun ValuePill(text: String) {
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
    fun LeafRow(leaf: Leaf) {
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
                rowModifier.clickable { choiceLeafId = leaf.id },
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
                    path = path + leaf.targetPageId
                    highlightLeafId = null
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
    fun GroupCard(group: SettingsGroup) {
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

    fun sectionIcon(id: String): ImageVector = when (id) {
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
    fun sectionValue(id: String): String? = when (id) {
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

    // -- Screen --------------------------------------------------------------
    val currentPage = path.lastOrNull()?.let { pagesById[it] }
    // Root scroll survives drilling in and back (remember(path) reset it
    // on every navigation); page scroll resets per page as before.
    val rootListState = rememberLazyListState()
    val pageListState = remember(path) {
        androidx.compose.foundation.lazy.LazyListState()
    }
    val searchListState = rememberLazyListState()
    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.size(16.dp))
        // Subpage navigation: directional slide+fade by depth
        // (mirrored in RTL), header inside the transition.
        val settingsReducedMotion = rememberReducedMotion()
        val settingsRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        AnimatedContent(
            targetState = path,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                if (settingsReducedMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    val forward = targetState.size > initialState.size
                    val dir = if (forward xor settingsRtl) 1 else -1
                    (slideInHorizontally(tween(220)) { dir * it / 6 } +
                        fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(220)) { -dir * it / 6 } +
                            fadeOut(tween(170)))
                }
            },
            label = "settingsPath",
        ) { shownPath ->
        val shownPage = shownPath.lastOrNull()?.let { pagesById[it] }
        Column(Modifier.fillMaxSize()) {
        if (shownPage == null) {
            Text(
                text = settingsTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.size(4.dp))
            CrackDivider()
            Spacer(Modifier.size(14.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.settings_search_hint)) },
                leadingIcon = {
                    Icon(Icons.Filled.Search, contentDescription = null)
                },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(
                                    R.string.settings_clear_search,
                                ),
                            )
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxWidth().testTag("settings_search"),
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        path = path.dropLast(1)
                        highlightLeafId = null
                    },
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.settings_back),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = shownPage.titleText,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = (listOf(settingsTitle) + shownPath.mapNotNull {
                            pagesById[it]?.titleText
                        }).joinToString(separator),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (shownPage.descText.isNotBlank()) {
                        Text(
                            text = shownPage.descText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.size(8.dp))
        // Jump-to-leaf from search: bring the highlighted group on screen.
        LaunchedEffect(currentPage?.id, highlightLeafId) {
            val page = currentPage ?: return@LaunchedEffect
            val leafId = highlightLeafId ?: return@LaunchedEffect
            val index = page.groups.indexOfFirst { group ->
                group.leaves.any { it.id == leafId }
            }
            if (index >= 0) pageListState.animateScrollToItem(index)
        }
        Box(Modifier.weight(1f)) {
            when {
                shownPage != null -> LazyColumn(
                    state = pageListState,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // Lazy groups: off-screen sections (and their slider
                    // rows) do not compose on every settings tick.
                    items(
                        shownPage.groups,
                        contentType = { "settings-group" },
                        key = { group ->
                            (group.titleRes?.toString() ?: "group") + ":" +
                                group.leaves.joinToString(",") { it.id }
                        },
                    ) { group -> GroupCard(group) }
                    item(key = "page-bottom-spacer") {
                        Spacer(Modifier.size(24.dp))
                    }
                }
                searchQuery.isNotBlank() -> {
                    // Search filters every leaf in the tree by title, summary
                    // and section path; tapping a result navigates to its
                    // page (never toggles from search). Lazy + remembered:
                    // a one-letter query matches most leaves, and composing
                    // all of them in a scroll Column janked per keystroke.
                    val results = remember(searchQuery, registry) {
                        val query = searchQuery.trim().lowercase()
                        registry.filter { entry ->
                            entry.leaf.titleText.lowercase().contains(query) ||
                                entry.leaf.summaryText.lowercase().contains(query) ||
                                entry.breadcrumbText.lowercase().contains(query)
                        }
                    }
                    Column(Modifier.fillMaxSize()) {
                    if (results.isEmpty()) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                Icons.Filled.SearchOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp),
                            )
                            Spacer(Modifier.size(12.dp))
                            Text(
                                text = stringResource(
                                    R.string.settings_search_no_results,
                                ),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(Modifier.size(4.dp))
                            Text(
                                text = stringResource(
                                    R.string.settings_search_no_results_hint,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(
                                R.string.settings_search_results,
                                results.size,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                        )
                    }
                    LazyColumn(
                        state = searchListState,
                        modifier = Modifier.weight(1f),
                    ) {
                        items(
                            results,
                            contentType = { "settings-search-result" },
                            key = { it.pagePath.joinToString("/") + ":" + it.leaf.id },
                        ) { entry ->
                            Spacer(Modifier.size(8.dp))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outline,
                                        shape = RoundedCornerShape(6.dp),
                                    )
                                    .clickable {
                                        path = entry.pagePath
                                        highlightLeafId = entry.leaf.id
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = entry.leaf.titleText,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    if (entry.leaf.summaryText.isNotBlank()) {
                                        Text(
                                            text = entry.leaf.summaryText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme
                                                .onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                    Text(
                                        text = entry.breadcrumbText,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        item(key = "search-bottom-spacer") {
                            Spacer(Modifier.size(24.dp))
                        }
                    }
                    }
                }
                else -> LazyColumn(
                    state = rootListState,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // Root paints from section metadata only; no page
                    // tree is built until a section is opened.
                    items(rootSections, key = { it.first }, contentType = { "settings-section" }) { section ->
                        Spacer(Modifier.size(8.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 68.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outline,
                                    shape = RoundedCornerShape(8.dp),
                                )
                                .clickable {
                                    path = listOf(section.first)
                                    highlightLeafId = null
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        MaterialTheme.colorScheme.primary
                                            .copy(alpha = 0.12f),
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.primary
                                            .copy(alpha = 0.35f),
                                        shape = RoundedCornerShape(8.dp),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    sectionIcon(section.first),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            Spacer(Modifier.size(14.dp))
                            Column(Modifier.weight(1f)) {
                                RowTexts(
                                    stringResource(section.second),
                                    stringResource(section.third),
                                )
                                sectionValue(section.first)?.let { value ->
                                    Spacer(Modifier.size(4.dp))
                                    Text(
                                        text = value,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                    )
                                }
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    item(key = "root-bottom-spacer") {
                        Spacer(Modifier.size(24.dp))
                    }
                }
        }
        }
            }
        }
    }

    // Choice dialog for the tapped choice leaf (radio list).
    val choiceLeaf = choiceLeafId?.let { id ->
        registry.firstOrNull { it.leaf.id == id }?.leaf as? ChoiceLeaf
    }
    if (choiceLeaf != null) {
        NavoraDialog(
    onDismiss = { choiceLeafId = null },
    title = choiceLeaf.titleText,
    confirmText = stringResource(R.string.theme_cancel),
    onConfirm = { choiceLeafId = null },
) {
// Long option lists (gesture actions) overflowed short
                // screens with no height cap.
                Column(
                    Modifier
                        .heightIn(
                            max = (LocalConfiguration.current.screenHeightDp * 0.55f).dp,
                        )
                        .verticalScroll(rememberScrollState()),
                ) {
                    choiceLeaf.options.forEach { option ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .then(
                                    if (option.selected) {
                                        Modifier.background(
                                            MaterialTheme.colorScheme.primary
                                                .copy(alpha = 0.14f),
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable {
                                    option.onSelect()
                                    choiceLeafId = null
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = option.selected,
                                onClick = {
                                    option.onSelect()
                                    choiceLeafId = null
                                },
                            )
                            Text(
                                text = option.labelText,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (option.selected) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Normal
                                },
                                modifier = Modifier.weight(1f),
                            )
                            if (option.selected) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = NavoraIdentity.LiveRed,
                                )
                            }
                        }
                    }
                }
}
    }
}

/** Installed file themes: preview dialog, apply, import/export/delete. */
@Composable
private fun FileThemesBlock(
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
        var previewThemeId by rememberSaveable { mutableStateOf<String?>(null) }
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

/** Proxy test-connection state, driven by the app layer. */
sealed interface ProxyTestUiState {
    data object Idle : ProxyTestUiState
    data object Testing : ProxyTestUiState
    data class Success(val latencyMs: Long) : ProxyTestUiState
    data object Failed : ProxyTestUiState
}

/**
 * Proxy form (network page). Explicit Save: the password goes to the
 * Keystore via the app layer, never into settings/backup, and a blank
 * password field keeps the saved one (clearing the username clears it).
 * Test uses the form values as typed, saved or not.
 */
/**
 * Background-playback battery card: the real exemption status
 * (PowerManager.isIgnoringBatteryOptimizations), guidance for the
 * general case and for Xiaomi's MIUI/HyperOS autostart + battery
 * saver switches, and a link to the system battery settings. The
 * status re-reads on every resume, so returning from the system
 * settings shows the new state without reopening the page. No
 * direct exemption request is fired: that intent needs a manifest
 * permission Navora deliberately does not declare — the user picks
 * Navora in the system list themselves.
 */
@Composable
private fun BatteryBlock(onOpenBatterySettings: () -> Unit) {
    val context = LocalContext.current
    fun readExempt(): Boolean = runCatching {
        val powerManager =
            context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        powerManager?.isIgnoringBatteryOptimizations(
            context.packageName,
        ) == true
    }.getOrDefault(false)
    var exempt by remember { mutableStateOf(readExempt()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) exempt = readExempt()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    Column {
        Text(
            text = stringResource(
                if (exempt) {
                    R.string.settings_battery_status_exempt
                } else {
                    R.string.settings_battery_status_restricted
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = if (exempt) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            },
            modifier = Modifier.testTag("settings_battery_status"),
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = stringResource(R.string.settings_battery_guide),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = stringResource(R.string.settings_battery_guide_miui),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(12.dp))
        Button(
            onClick = onOpenBatterySettings,
            modifier = Modifier.testTag("settings_battery_open"),
        ) {
            Text(stringResource(R.string.settings_battery_open))
        }
    }
}

@Composable
private fun ProxyBlock(
    proxyConfig: ProxyConfig,
    proxyHasPassword: Boolean,
    onSaveProxy: (ProxyConfig, String?) -> Unit,
    proxyTestState: ProxyTestUiState,
    onTestProxy: (ProxyConfig, String?) -> Unit,
) {
    var type by remember(proxyConfig) { mutableStateOf(proxyConfig.type) }
    var host by remember(proxyConfig) { mutableStateOf(proxyConfig.host) }
    var portText by remember(proxyConfig) {
        mutableStateOf(if (proxyConfig.port > 0) proxyConfig.port.toString() else "")
    }
    var username by remember(proxyConfig) { mutableStateOf(proxyConfig.username) }
    var password by remember(proxyConfig) { mutableStateOf("") }
    var bypassLocal by remember(proxyConfig) { mutableStateOf(proxyConfig.bypassLocal) }
    // Not keyed by proxyConfig: saving changes that key, which would
    // reset the "saved" message before it is ever seen.
    var saved by remember { mutableStateOf(false) }
    var lastTested by remember { mutableStateOf<ProxyConfig?>(null) }

    val formConfig = ProxyConfig(
        type = type,
        host = host,
        port = portText.toIntOrNull() ?: 0,
        username = username,
        bypassLocal = bypassLocal,
    ).sanitized()
    val valid = type == ProxyType.NONE || formConfig.isEnabled

    fun passwordArg(): String? = when {
        password.isNotEmpty() -> password
        username.isBlank() -> "" // no username: drop any saved password
        proxyHasPassword -> null // blank keeps the saved password
        else -> ""
    }

    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val types = listOf(
                ProxyType.NONE to R.string.settings_proxy_type_none,
                ProxyType.HTTP to R.string.settings_proxy_type_http,
                ProxyType.SOCKS5 to R.string.settings_proxy_type_socks5,
            )
            types.forEach { (value, labelRes) ->
                if (value == type) {
                    Button(
                        onClick = {},
                        modifier = Modifier.testTag("settings_proxy_type_" + value.name),
                    ) { Text(stringResource(labelRes)) }
                } else {
                    TextButton(
                        onClick = {
                            val oldDefault = type.defaultPort
                            type = value
                            saved = false
                            // Prefill/swap the conventional port, keep a
                            // port the user typed themselves.
                            if (value != ProxyType.NONE &&
                                (portText.isBlank() || portText.toIntOrNull() == oldDefault)
                            ) {
                                portText = value.defaultPort.toString()
                            }
                        },
                        modifier = Modifier.testTag("settings_proxy_type_" + value.name),
                    ) { Text(stringResource(labelRes)) }
                }
            }
        }
        if (type != ProxyType.NONE) {
            Spacer(Modifier.size(12.dp))
            OutlinedTextField(
                value = host,
                onValueChange = { host = it; saved = false },
                label = { Text(stringResource(R.string.settings_proxy_host)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth().testTag("settings_proxy_host"),
            )
            Spacer(Modifier.size(8.dp))
            OutlinedTextField(
                value = portText,
                onValueChange = {
                    portText = it.filter { ch -> ch.isDigit() }.take(5)
                    saved = false
                },
                label = { Text(stringResource(R.string.settings_proxy_port)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().testTag("settings_proxy_port"),
            )
            Spacer(Modifier.size(8.dp))
            OutlinedTextField(
                value = username,
                onValueChange = { username = it; saved = false },
                label = { Text(stringResource(R.string.settings_proxy_username)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("settings_proxy_username"),
            )
            Spacer(Modifier.size(8.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it; saved = false },
                label = { Text(stringResource(R.string.settings_proxy_password)) },
                supportingText = if (proxyHasPassword) {
                    { Text(stringResource(R.string.settings_proxy_password_saved)) }
                } else {
                    null
                },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth().testTag("settings_proxy_password"),
            )
            Spacer(Modifier.size(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_proxy_bypass_local),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = stringResource(R.string.settings_proxy_bypass_local_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.size(12.dp))
                Switch(
                    checked = bypassLocal,
                    onCheckedChange = { bypassLocal = it; saved = false },
                    modifier = Modifier.testTag("settings_proxy_bypass_local"),
                )
            }
            if (!valid) {
                Spacer(Modifier.size(8.dp))
                Text(
                    text = stringResource(R.string.settings_proxy_invalid),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        Spacer(Modifier.size(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    onSaveProxy(formConfig, passwordArg())
                    password = ""
                    saved = true
                },
                enabled = valid,
                modifier = Modifier.testTag("settings_proxy_save"),
            ) { Text(stringResource(R.string.settings_proxy_save)) }
            if (type != ProxyType.NONE) {
                TextButton(
                    onClick = {
                        lastTested = formConfig
                        onTestProxy(formConfig, passwordArg())
                    },
                    enabled = valid && proxyTestState !is ProxyTestUiState.Testing,
                    modifier = Modifier.testTag("settings_proxy_test"),
                ) { Text(stringResource(R.string.settings_proxy_test)) }
            }
        }
        if (saved) {
            Spacer(Modifier.size(8.dp))
            Text(
                text = stringResource(R.string.settings_proxy_saved),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (lastTested == formConfig) {
            when (val state = proxyTestState) {
                ProxyTestUiState.Idle -> Unit
                ProxyTestUiState.Testing -> {
                    Spacer(Modifier.size(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.settings_proxy_testing))
                    }
                }
                is ProxyTestUiState.Success -> {
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = stringResource(
                            R.string.settings_proxy_test_ok, state.latencyMs,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                ProxyTestUiState.Failed -> {
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.settings_proxy_test_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        Spacer(Modifier.size(12.dp))
        Text(
            text = stringResource(R.string.settings_proxy_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Update flow states, driven by the app layer (unchanged from phase 7). */
@Composable
private fun UpdateBlock(
    updateState: UpdateUiState,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: (UpdateRelease) -> Unit,
    onInstallUpdate: () -> Unit,
) {
    when (val state = updateState) {
        UpdateUiState.Idle -> Button(
            onClick = onCheckUpdate,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.update_check)) }
        UpdateUiState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.update_checking))
        }
        is UpdateUiState.UpToDate -> Column {
            Text(
                text = stringResource(
                    R.string.update_up_to_date, state.currentVersion,
                ),
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.size(8.dp))
            Button(onClick = onCheckUpdate, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.update_check))
            }
        }
        is UpdateUiState.Available -> Column {
            Text(
                text = stringResource(
                    R.string.update_available, state.release.versionName,
                ),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (state.release.notes.isNotBlank()) {
                Spacer(Modifier.size(8.dp))
                Text(
                    text = state.release.notes.take(1000),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(12.dp))
            Button(
                onClick = { onDownloadUpdate(state.release) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.update_download)) }
            Text(
                text = stringResource(R.string.update_verify_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        UpdateUiState.Downloading -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.update_downloading))
        }
        is UpdateUiState.Ready -> Column {
            Text(
                text = stringResource(R.string.update_ready, state.release.versionName),
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.size(12.dp))
            Button(onClick = onInstallUpdate, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.update_install))
            }
        }
        is UpdateUiState.Failed -> Column {
            Text(
                text = stringResource(state.messageRes),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.size(8.dp))
            Button(onClick = onCheckUpdate, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.update_check))
            }
        }
    }
}

/** Update flow state shown in settings; driven by the app layer. */
sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val currentVersion: String) : UpdateUiState
    data class Available(val release: UpdateRelease) : UpdateUiState
    data object Downloading : UpdateUiState
    data class Ready(val release: UpdateRelease) : UpdateUiState
    data class Failed(val messageRes: Int) : UpdateUiState
}


/**
 * Button action labels (volume double-press, headset presses). Reuses
 * the gesture action strings: same actions, same words, fa/en parity
 * already held by those entries.
 */
private fun ButtonAction.labelRes(): Int = when (this) {
    ButtonAction.NONE -> R.string.gesture_action_none
    ButtonAction.PLAY_PAUSE -> R.string.gesture_action_play_pause
    ButtonAction.NEXT -> R.string.gesture_action_next
    ButtonAction.PREVIOUS -> R.string.gesture_action_previous
    ButtonAction.SEEK_FORWARD -> R.string.gesture_action_seek_forward
    ButtonAction.SEEK_BACK -> R.string.gesture_action_seek_backward
    ButtonAction.STOP -> R.string.gesture_action_stop
    ButtonAction.FAVORITE -> R.string.gesture_action_favorite
}

/** W6 gesture action labels (settings Control > Gestures). */
private fun GestureAction.labelRes(): Int = when (this) {
    GestureAction.NONE -> R.string.gesture_action_none
    GestureAction.PLAY_PAUSE -> R.string.gesture_action_play_pause
    GestureAction.NEXT_TRACK -> R.string.gesture_action_next
    GestureAction.PREVIOUS_TRACK -> R.string.gesture_action_previous
    GestureAction.NEXT_ALBUM -> R.string.gesture_action_next_album
    GestureAction.PREVIOUS_ALBUM -> R.string.gesture_action_previous_album
    GestureAction.SEEK_FORWARD -> R.string.gesture_action_seek_forward
    GestureAction.SEEK_BACKWARD -> R.string.gesture_action_seek_backward
    GestureAction.RESTART_TRACK -> R.string.gesture_action_restart
    GestureAction.TOGGLE_SHUFFLE -> R.string.gesture_action_shuffle
    GestureAction.CYCLE_REPEAT -> R.string.gesture_action_repeat
    GestureAction.ADD_BOOKMARK -> R.string.gesture_action_bookmark
    GestureAction.TOGGLE_FAVORITE -> R.string.gesture_action_favorite
    GestureAction.SEND_TO_PLAYLIST -> R.string.gesture_action_send_playlist
    GestureAction.GO_TO_LIBRARY -> R.string.gesture_action_go_library
    GestureAction.GO_TO_PLAYLISTS -> R.string.gesture_action_go_playlists
    GestureAction.CLOSE_PLAYER -> R.string.gesture_action_close_player
    GestureAction.STOP -> R.string.gesture_action_stop
    GestureAction.VOLUME -> R.string.gesture_action_volume
    GestureAction.TEMPO -> R.string.gesture_action_tempo
}

/** Language request/contribute entry points (prefilled issue). */
object LanguageLinks {
    const val REQUEST_LANGUAGE =
        "https://github.com/AsterLywin/Navora/issues/new" +
            "?title=Language%20request%3A%20" +
            "&body=Please%20add%20my%20language%3A%20%0A%0A" +
            "I%20can%20help%20translate%3A%20yes%2Fno"
    const val TRANSLATE_GUIDE =
        "https://github.com/AsterLywin/Navora/blob/main/" +
            "translations/README.md"
}

/**
 * Downloadable languages: explicit-tap fetch of the official index,
 * per-pack completeness, download/update/delete/use, and the
 * request/contribute entry points. Applying a pack recreates the
 * activity (same as switching fa/en) so every surface re-reads
 * strings through the pack resources.
 */
@Composable
private fun LanguagePacksBlock(
    state: LanguagePackUiState,
    activeCode: String,
    onFetch: () -> Unit,
    onDownload: (LanguageIndexEntry) -> Unit,
    onDelete: (String) -> Unit,
    onUse: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.settings_language_packs_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        when (state) {
            LanguagePackUiState.Idle -> {
                Button(onClick = onFetch) {
                    Text(stringResource(R.string.settings_language_fetch))
                }
            }
            LanguagePackUiState.FetchingIndex -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                    Spacer(Modifier.size(12.dp))
                    Text(
                        stringResource(
                            R.string.settings_language_fetching,
                        ),
                    )
                }
            }
            is LanguagePackUiState.Error -> {
                Text(
                    text = stringResource(
                        if (state.offline) {
                            R.string.settings_language_error_offline
                        } else {
                            R.string.settings_language_error_failed
                        },
                    ),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = onFetch) {
                    Text(stringResource(R.string.settings_language_fetch))
                }
            }
            is LanguagePackUiState.Available -> {
                if (state.entries.isEmpty()) {
                    Text(
                        text = stringResource(
                            R.string.settings_language_none_available,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.entries.forEach { entry ->
                    val installedVersion = state.installed[entry.code]
                    val downloading = state.downloadingCode == entry.code
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = entry.nativeName +
                                    " · " + entry.englishName,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = stringResource(
                                    R.string
                                        .settings_language_completeness,
                                    entry.completenessPercent,
                                ) + if (installedVersion != null) {
                                    " · " + stringResource(
                                        R.string
                                            .settings_language_installed,
                                    )
                                } else {
                                    ""
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                            )
                        }
                        when {
                            downloading -> {
                                CircularProgressIndicator(
                                    Modifier.size(20.dp),
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    stringResource(
                                        R.string
                                            .settings_language_downloading,
                                    ),
                                )
                            }
                            installedVersion == null -> {
                                TextButton(
                                    onClick = { onDownload(entry) },
                                ) {
                                    Text(
                                        stringResource(
                                            R.string
                                                .settings_language_download,
                                        ),
                                    )
                                }
                            }
                            else -> {
                                if (entry.code == activeCode) {
                                    Text(
                                        stringResource(
                                            R.string
                                                .settings_language_active,
                                        ),
                                        color = NavoraIdentity.LiveRed,
                                    )
                                } else {
                                    TextButton(
                                        onClick = { onUse(entry.code) },
                                    ) {
                                        Text(
                                            stringResource(
                                                R.string
                                                    .settings_language_use,
                                            ),
                                        )
                                    }
                                }
                                if (entry.version > installedVersion) {
                                    TextButton(
                                        onClick = { onDownload(entry) },
                                    ) {
                                        Text(
                                            stringResource(
                                                R.string
                                                    .settings_language_update,
                                            ),
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = { onDelete(entry.code) },
                                ) {
                                    Text(
                                        stringResource(
                                            R.string
                                                .settings_language_delete,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        AboutSection(
            icon = Icons.Filled.Language,
            title = stringResource(
                R.string.settings_language_request_title,
            ),
            body = stringResource(
                R.string.settings_language_request_body,
            ),
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AboutLinkChip(
                icon = Icons.Filled.Language,
                label = stringResource(
                    R.string.settings_language_request_link,
                ),
                subtitle = stringResource(
                    R.string.settings_language_request_link_sub,
                ),
                url = LanguageLinks.REQUEST_LANGUAGE,
                modifier = Modifier.fillMaxWidth(),
            )
            AboutLinkChip(
                icon = Icons.Filled.Forum,
                label = stringResource(
                    R.string.settings_language_contribute_link,
                ),
                subtitle = stringResource(
                    R.string.settings_language_contribute_link_sub,
                ),
                url = LanguageLinks.TRANSLATE_GUIDE,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * About page: emblem hero (deep black, silver, one red accent),
 * version chip, then license / credits / formats sections. Format
 * honesty is kept verbatim in spirit: playable formats are chips,
 * native-decoder formats are declared-not-played, ALAC is
 * device-codec-only. No duplicated «درباره» / version header.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutBlock(versionName: String) {
    Column(Modifier.fillMaxWidth()) {
        // Hero
        Column(
            Modifier.fillMaxWidth()
                .background(NavoraIdentity.Background)
                .border(1.dp, NavoraIdentity.Border)
                .padding(vertical = 28.dp, horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // App emblem in the identity header circle. Aster's
            // GitHub avatar belongs to the developer card below,
            // not to the app header.
            Box(
                Modifier
                    .size(104.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(NavoraIdentity.Card)
                    .border(
                        2.dp,
                        NavoraIdentity.LiveRed,
                        androidx.compose.foundation.shape.CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                MaskEmblem(
                    Modifier.size(68.dp),
                    color = NavoraIdentity.Silver,
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Navora",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = NavoraIdentity.TextPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier.border(1.dp, NavoraIdentity.LiveRed)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = stringResource(
                        R.string.settings_about_version, versionName,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                    color = NavoraIdentity.Silver,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.settings_about_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = NavoraIdentity.TextSecondary,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(20.dp))
        // Combo B: license + developer side-by-side centred cards,
        // credits as a wide card below.
        // License and developer cards share one layout and equal
        // dimensions: same circular 52dp badge, same title/body
        // structure, same width (weight) and same height
        // (IntrinsicSize.Min + fillMaxHeight).
        Row(
            Modifier.height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AboutLicenseCard(
                title = stringResource(R.string.settings_about_license_title),
                body = stringResource(R.string.settings_about_license),
                modifier = Modifier.weight(1f).fillMaxHeight()
                    .testTag("about_license_card"),
            )
            AboutDeveloperCard(
                title = stringResource(
                    R.string.settings_about_developer_title,
                ),
                body = stringResource(R.string.settings_about_developer),
                modifier = Modifier.weight(1f).fillMaxHeight()
                    .testTag("about_developer_card"),
            )
        }
        Spacer(Modifier.height(10.dp))
        AboutInfoCard(
            icon = Icons.Filled.LibraryMusic,
            title = stringResource(R.string.settings_about_credits_title),
            body = stringResource(R.string.settings_about_credits),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(20.dp))
        AboutSection(
            icon = Icons.Filled.Favorite,
            title = stringResource(R.string.settings_about_contribute_title),
            body = stringResource(R.string.settings_about_contribute),
        )
        // Combo A (Aster): 2x2 grid of pill chip-cards, circular icon
        // badge, title + subtitle, no raw URL text anywhere.
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AboutLinkChip(
                    icon = Icons.Filled.Code,
                    label = stringResource(R.string.settings_about_link_repo),
                    subtitle = stringResource(
                        R.string.settings_about_link_repo_sub,
                    ),
                    url = NavoraLinks.REPOSITORY,
                    modifier = Modifier.weight(1f),
                )
                AboutLinkChip(
                    icon = Icons.Filled.BugReport,
                    label = stringResource(R.string.settings_about_link_bug),
                    subtitle = stringResource(
                        R.string.settings_about_link_bug_sub,
                    ),
                    url = NavoraLinks.NEW_BUG_REPORT,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AboutLinkChip(
                    icon = Icons.Filled.Lightbulb,
                    label = stringResource(R.string.settings_about_link_idea),
                    subtitle = stringResource(
                        R.string.settings_about_link_idea_sub,
                    ),
                    url = NavoraLinks.NEW_IDEA,
                    modifier = Modifier.weight(1f),
                )
                AboutLinkChip(
                    icon = Icons.Filled.Forum,
                    label = stringResource(R.string.settings_about_link_issues),
                    subtitle = stringResource(
                        R.string.settings_about_link_issues_sub,
                    ),
                    url = NavoraLinks.ISSUES,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        // Formats
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.MusicNote,
                contentDescription = null,
                tint = NavoraIdentity.LiveRed,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.size(8.dp))
            Text(
                text = stringResource(R.string.settings_about_formats_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.settings_about_formats_playable),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("MP3", "M4A/AAC", "OGG/Opus", "FLAC", "WAV").forEach {
                AboutFormatChip(it, playable = true)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(
                R.string.settings_about_formats_declared_title,
            ),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("APE", "DSD", "WavPack", "TTA", "MPC", "Tracker").forEach {
                AboutFormatChip(it, playable = false)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.settings_about_formats_declared),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.settings_about_formats_alac),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Public project links shown in About. The repository has no issue
 * templates, so bug/idea entry points use the plain new-issue page
 * with a preselected label.
 */
object NavoraLinks {
    const val REPOSITORY = "https://github.com/AsterLywin/Navora"
    const val ISSUES = "https://github.com/AsterLywin/Navora/issues"
    const val NEW_BUG_REPORT =
        "https://github.com/AsterLywin/Navora/issues/new?labels=bug"
    const val NEW_IDEA =
        "https://github.com/AsterLywin/Navora/issues/new?labels=enhancement"
}

/**
 * One About link chip-card (combo A): pill shape, circular icon badge,
 * title + short subtitle, no visible URL. Opens in the browser.
 */
@Composable
private fun AboutLinkChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    subtitle: String,
    url: String,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    Row(
        modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
            )
            .clickable { uriHandler.openUri(url) }
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(NavoraIdentity.LiveRed.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = NavoraIdentity.LiveRed,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AboutSection(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon,
            contentDescription = null,
            tint = NavoraIdentity.LiveRed,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
    }
    Spacer(Modifier.height(6.dp))
    Text(
        text = body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(20.dp))
}

/** Centred info card (combo B): icon, title, body, all centred. */
@Composable
private fun AboutInfoCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            )
            .padding(horizontal = 14.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(NavoraIdentity.LiveRed.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = NavoraIdentity.LiveRed,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Shared license/developer card layout: circular 52dp badge,
 * title + body column, identical padding/heights so the two
 * side-by-side cards always match dimensions.
 */
@Composable
private fun AboutBadgeCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    badge: @Composable () -> Unit,
) {
    Row(
        modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            )
            .padding(horizontal = 14.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        badge()
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** License card: same layout as the developer card, icon badge. */
@Composable
private fun AboutLicenseCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    AboutBadgeCard(title = title, body = body, modifier = modifier) {
        Box(
            Modifier
                .size(52.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(NavoraIdentity.LiveRed.copy(alpha = 0.16f))
                .border(
                    1.5.dp,
                    NavoraIdentity.LiveRed,
                    androidx.compose.foundation.shape.CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Info,
                contentDescription = null,
                tint = NavoraIdentity.LiveRed,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

/**
 * Developer card: Aster's GitHub profile picture (bundled asset,
 * fetched once at build-prep; no runtime network) as a circular
 * avatar beside the developer title and name.
 */
@Composable
private fun AboutDeveloperCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    AboutBadgeCard(title = title, body = body, modifier = modifier) {
        Image(
            painter = painterResource(
                R.drawable.github_avatar_asterlywin,
            ),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(52.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .border(
                    1.5.dp,
                    NavoraIdentity.LiveRed,
                    androidx.compose.foundation.shape.CircleShape,
                ),
        )
    }
}

/**
 * Format chip (combo A): playable = pill, red border, red check
 * badge; declared = dashed dim pill, clock badge. Names stay LTR.
 */
@Composable
private fun AboutFormatChip(name: String, playable: Boolean) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
    val outline = MaterialTheme.colorScheme.outline
    Row(
        Modifier
            .clip(shape)
            .background(
                if (playable) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.surface
                },
            )
            .then(
                if (playable) {
                    Modifier.border(1.dp, NavoraIdentity.LiveRed, shape)
                } else {
                    Modifier.drawBehind {
                        drawRoundRect(
                            color = outline.copy(alpha = 0.6f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = 1.dp.toPx(),
                                pathEffect = androidx.compose.ui.graphics
                                    .PathEffect.dashPathEffect(
                                        floatArrayOf(6f, 6f),
                                    ),
                            ),
                            cornerRadius = androidx.compose.ui.geometry
                                .CornerRadius(size.height / 2f),
                        )
                    }
                },
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(18.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(
                    if (playable) {
                        NavoraIdentity.LiveRed
                    } else {
                        outline.copy(alpha = 0.35f)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (playable) Icons.Filled.Check else Icons.Filled.Schedule,
                contentDescription = null,
                tint = androidx.compose.ui.graphics.Color.White,
                modifier = Modifier.size(12.dp),
            )
        }
        Spacer(Modifier.size(6.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.labelLarge,
            fontFamily = FontFamily.Monospace,
            color = if (playable) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}
