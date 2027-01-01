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
    var path by rememberSaveable(key = "navora.settings.SettingsScreen.path") { mutableStateOf<List<String>>(emptyList()) }
    var searchQuery by rememberSaveable(key = "navora.settings.SettingsScreen.searchQuery") { mutableStateOf("") }
    var choiceLeafId by rememberSaveable(key = "navora.settings.SettingsScreen.choiceLeafId") { mutableStateOf<String?>(null) }
    var highlightLeafId by rememberSaveable(key = "navora.settings.SettingsScreen.highlightLeafId") { mutableStateOf<String?>(null) }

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
    val builderContext = SettingsBuilderContext(
        settings = settings, set = ::set, folders = folders, onRescan = onRescan,
        versionName = versionName, onCreateBackup = onCreateBackup,
        onRestoreBackup = onRestoreBackup, onExportSettings = onExportSettings,
        onImportSettings = onImportSettings, onOpenSound = onOpenSound,
        onOpenNotificationSettings = onOpenNotificationSettings,
        onOpenPermissions = onOpenPermissions, onRemoveMissing = onRemoveMissing,
        onFlushCoverCache = onFlushCoverCache,
    )
    val rootBuilders: List<Pair<String, @Composable () -> SettingsPage>> = listOf(
        "interface" to { builderContext.interfacePage() },
        "sound" to { builderContext.soundPage() },
        "playback" to { builderContext.playbackPage() },
        "adding_files" to { builderContext.addingFilesPage() },
        "playlists" to { builderContext.playlistsPage() },
        "library" to { builderContext.libraryPage() },
        "bookmarks" to { builderContext.bookmarksPage() },
        "album_arts" to { builderContext.albumArtsPage() },
        "control" to { builderContext.controlPage() },
        "integration" to { builderContext.integrationPage() },
        "network" to { builderContext.networkPage() },
        "backup" to { builderContext.backupPage() },
        "about" to { builderContext.aboutPage() },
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
    val registry: List<RegistryEntry> =
        if (searchQuery.isBlank() && choiceLeafId == null) {
            emptyList()
        } else {
            buildRegistry(roots, separator, settingsTitle)
        }

    // -- Row rendering -------------------------------------------------------
    val rowContext = SettingsRowContext(
        settings = settings, onSettingsChange = onSettingsChange, set = ::set,
        folders = folders, versionName = versionName,
        installedThemes = installedThemes, onImportTheme = onImportTheme,
        onExportTheme = onExportTheme, onDeleteTheme = onDeleteTheme,
        updateState = updateState, onCheckUpdate = onCheckUpdate,
        onDownloadUpdate = onDownloadUpdate, onInstallUpdate = onInstallUpdate,
        onOpenBatterySettings = onOpenBatterySettings, proxyConfig = proxyConfig,
        proxyHasPassword = proxyHasPassword, onSaveProxy = onSaveProxy,
        proxyTestState = proxyTestState, onTestProxy = onTestProxy,
        languagePackState = languagePackState,
        onFetchLanguageIndex = onFetchLanguageIndex,
        onDownloadLanguagePack = onDownloadLanguagePack,
        onDeleteLanguagePack = onDeleteLanguagePack,
        highlightLeafId = highlightLeafId, separator = separator,
        onChoice = { choiceLeafId = it },
        onNavigate = { path = path + it; highlightLeafId = null },
    )

    // -- Screen --------------------------------------------------------------
    val currentPage = path.lastOrNull()?.let { pagesById[it] }
    // Root scroll survives drilling in and back (remember(path) reset it
    // on every navigation); page scroll resets per page as before.
    val rootListState = rememberSaveable(
        saver = androidx.compose.foundation.lazy.LazyListState.Saver,
        key = "navora.settings.rootScroll",
    ) { androidx.compose.foundation.lazy.LazyListState() }
    val pageListState = remember(path) {
        androidx.compose.foundation.lazy.LazyListState()
    }
    val searchListState = rememberSaveable(
        saver = androidx.compose.foundation.lazy.LazyListState.Saver,
        key = "navora.settings.searchScroll",
    ) { androidx.compose.foundation.lazy.LazyListState() }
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
                    ) { group -> rowContext.GroupCard(group) }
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
                                rowContext.sectionValue(section.first)?.let { value ->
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

