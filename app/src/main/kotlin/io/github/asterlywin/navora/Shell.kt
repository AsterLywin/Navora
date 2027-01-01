package io.github.asterlywin.navora
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.playlistSections
import io.github.asterlywin.navora.core.ui.LocalLayoutSkinSpec
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.TransportMotion
import io.github.asterlywin.navora.core.ui.animateItemUnlessReducedMotion
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import io.github.asterlywin.navora.feature.library.LibraryScreen
import io.github.asterlywin.navora.feature.library.LibraryTab
import io.github.asterlywin.navora.feature.playlists.PlaylistsScreen
import io.github.asterlywin.navora.feature.files.FilesScreen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Unwrap the hosting Activity for the drawer Exit entry. */
internal fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

/**
 * Shell top bar: hamburger on the physical left, then — on the library
 * destination — the five text-only tabs (Folders/Genres/Tracks/Albums/
 * Artists) with a red underline on the selected one; other destinations
 * show their title instead. In fa the tab order is reversed inside the
 * forced-LTR row so folders sits rightmost and artists next to the
 * hamburger, matching the reference screenshots; en reads left-to-right.
 *
 * Tabs are clickable only, deliberately no HorizontalPager: paging
 * around LibraryScreen would fight its list gestures, detail navigation
 * and back handling and would duplicate tab state. The shell requests a
 * tab through requestedTab and mirrors the result via onTabChanged.
 * YEARS/FAVORITES have no top-bar tab (favorites is a drawer entry), so
 * neither shows an underline here.
 */
@Composable
internal fun ShellTopBar(
    destination: Destination,
    libraryTab: LibraryTab,
    onOpenDrawer: () -> Unit,
    onTabSelected: (LibraryTab) -> Unit,
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val tabs = listOf(
        LibraryTab.FOLDERS to R.string.shell_tab_folders,
        LibraryTab.GENRES to R.string.shell_tab_genres,
        LibraryTab.SONGS to R.string.shell_tab_tracks,
        LibraryTab.ALBUMS to R.string.shell_tab_albums,
        LibraryTab.ARTISTS to R.string.shell_tab_artists,
    )
    val displayedTabs = if (isRtl) tabs.reversed() else tabs
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .statusBarsPadding()
                .height(LocalLayoutSkinSpec.current.topBarHeightDp.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(
                    Icons.Filled.Menu,
                    contentDescription = stringResource(R.string.shell_open_menu),
                )
            }
            if (destination == Destination.LIBRARY) {
                // Sliding underline: each tab reports its measured
                // position/width; one underline springs between
                // them instead of blinking per tab.
                val tabBounds = remember {
                    mutableStateOf<Map<LibraryTab, Pair<Float, Float>>>(
                        emptyMap(),
                    )
                }
                val reducedMotion = rememberReducedMotion()
                val density = LocalDensity.current
                val selectedBounds = tabBounds.value[libraryTab]
                val underlineSpec = if (reducedMotion) {
                    tween<Float>(0)
                } else {
                    spring<Float>(
                        dampingRatio = TransportMotion.DAMPING_RATIO,
                        stiffness = 520f,
                    )
                }
                val underlineX by animateFloatAsState(
                    targetValue = selectedBounds?.first ?: 0f,
                    animationSpec = underlineSpec,
                    label = "tabUnderlineX",
                )
                val underlineWidth by animateFloatAsState(
                    targetValue = selectedBounds?.second ?: 0f,
                    animationSpec = underlineSpec,
                    label = "tabUnderlineWidth",
                )
                Box(Modifier.weight(1f)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    displayedTabs.forEach { (tab, labelRes) ->
                        val selected = libraryTab == tab
                        Box(
                            Modifier
                                .onGloballyPositioned { coords ->
                                    val inset = with(density) { 12.dp.toPx() }
                                    val bounds = coords.positionInParent().x +
                                        inset to
                                        (coords.size.width - inset * 2)
                                            .coerceAtLeast(0f)
                                    if (tabBounds.value[tab] != bounds) {
                                        tabBounds.value =
                                            tabBounds.value + (tab to bounds)
                                    }
                                }
                                .clickable { onTabSelected(tab) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Column(Modifier.width(IntrinsicSize.Max)) {
                                Text(
                                    text = stringResource(labelRes),
                                    fontSize = 15.sp,
                                    fontWeight = if (selected) {
                                        FontWeight.SemiBold
                                    } else {
                                        FontWeight.Normal
                                    },
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Spacer(Modifier.height(7.dp))
                            }
                        }
                    }
                }
                if (selectedBounds != null) {
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .graphicsLayer {
                                translationX = underlineX
                                translationY = 14.dp.toPx()
                            }
                            .width(with(density) { underlineWidth.toDp() })
                            .height(3.dp)
                            .background(NavoraIdentity.LiveRed),
                    )
                }
                }
            } else {
                Text(
                    text = stringResource(
                        when (destination) {
                            Destination.PLAYLISTS -> R.string.nav_playlists
                            Destination.FILES -> R.string.nav_files
                            Destination.SOUND -> R.string.nav_sound
                            Destination.SETTINGS -> R.string.nav_settings
                            Destination.LIBRARY -> R.string.nav_library
                        },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                )
            }
        }
    }
}

/**
 * Contextual bottom toolbar, fused under the mini-player. Physical LTR
 * order in every language, like the reference: +, multi-select
 * checklist, sort-lines, then search and overflow at the physical
 * right. Mapping (no dead buttons — every entry is a real host action):
 * - LIBRARY: add/select/sort/search are forwarded to LibraryScreen as
 *   shellAction strings. Overflow opens the shell menu anchored above
 *   the toolbar (sort by…/statistics…/update content/view settings
 *   dispatch "sort"/"stats"/"refresh"/"view"; settings navigates), so
 *   "overflow" itself is no longer dispatched.
 * - PLAYLISTS: PlaylistsScreen takes no shell actions, so + creates a
 *   real playlist through the repository, the next two open the queue
 *   and bookmark managers, search lands on library search, and overflow
 *   is a menu of managers + destinations (settings always present;
 *   library-only entries are not shown where nothing is wired).
 * - FILES: FilesScreen takes no shell actions either, so +/sort are not
 *   shown; the row is destination shortcuts, library search, and the
 *   same overflow menu.
 * - SOUND/SETTINGS: no toolbar row at all (host hides it); the
 *   mini-player stays.
 * The overflow button keeps a highlighted rounded background while its
 * menu is open, like the reference.
 */
@Composable
internal fun ShellToolbar(
    destination: Destination,
    onLibraryAction: (String) -> Unit,
    onCreatePlaylist: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onSearchLibrary: () -> Unit,
    onNavigate: (Destination) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    // Captured before the forced-LTR row: menu labels align to the
    // physical right in fa (icon left, label right, as in the
    // reference) and next to the icon in en.
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val overflowButton: @Composable (List<Triple<ImageVector, Int, () -> Unit>>) -> Unit =
        { items ->
            Box {
                ShellToolbarButton(
                    Icons.Filled.MoreVert,
                    R.string.shell_toolbar_more,
                    highlighted = menuOpen,
                ) { menuOpen = true }
                ShellOverflowMenu(
                    expanded = menuOpen,
                    isRtl = isRtl,
                    items = items,
                    onDismiss = { menuOpen = false },
                )
            }
        }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(LocalLayoutSkinSpec.current.bottomToolbarHeightDp.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (destination) {
                Destination.LIBRARY -> {
                    ShellToolbarButton(
                        Icons.Filled.Add, R.string.shell_toolbar_add,
                    ) { onLibraryAction("add") }
                    ShellToolbarButton(
                        Icons.Filled.Checklist, R.string.shell_toolbar_select,
                    ) { onLibraryAction("select") }
                    ShellToolbarButton(
                        Icons.AutoMirrored.Filled.Sort,
                        R.string.shell_toolbar_sort,
                    ) { onLibraryAction("sort") }
                    Spacer(Modifier.weight(1f))
                    ShellToolbarButton(
                        Icons.Filled.Search, R.string.shell_toolbar_search,
                    ) { onLibraryAction("search") }
                    overflowButton(
                        listOf(
                            Triple(
                                Icons.AutoMirrored.Filled.Sort,
                                R.string.shell_menu_sort_by,
                            ) { onLibraryAction("sort") },
                            Triple(
                                Icons.Filled.Info,
                                R.string.shell_menu_stats,
                            ) { onLibraryAction("stats") },
                            Triple(
                                Icons.Filled.Refresh,
                                R.string.shell_menu_refresh,
                            ) { onLibraryAction("refresh") },
                            Triple(
                                Icons.Filled.Visibility,
                                R.string.shell_menu_view,
                            ) { onLibraryAction("view") },
                            Triple(
                                Icons.Filled.Settings,
                                R.string.nav_settings,
                            ) { onNavigate(Destination.SETTINGS) },
                        ),
                    )
                }
                Destination.PLAYLISTS -> {
                    ShellToolbarButton(
                        Icons.Filled.Add, R.string.shell_create_playlist,
                    ) { onCreatePlaylist() }
                    ShellToolbarButton(
                        Icons.Filled.QueueMusic, R.string.shell_queue,
                    ) { onOpenQueue() }
                    ShellToolbarButton(
                        Icons.Filled.Bookmark, R.string.shell_bookmarks,
                    ) { onOpenBookmarks() }
                    Spacer(Modifier.weight(1f))
                    ShellToolbarButton(
                        Icons.Filled.Search, R.string.shell_toolbar_search,
                    ) { onSearchLibrary() }
                    overflowButton(
                        shellDestinationMenuItems(
                            onOpenQueue, onOpenBookmarks, onNavigate,
                        ),
                    )
                }
                Destination.FILES -> {
                    ShellToolbarButton(
                        Icons.Filled.LibraryMusic, R.string.nav_library,
                    ) { onNavigate(Destination.LIBRARY) }
                    ShellToolbarButton(
                        Icons.Filled.QueueMusic, R.string.nav_playlists,
                    ) { onNavigate(Destination.PLAYLISTS) }
                    ShellToolbarButton(
                        Icons.Filled.Equalizer, R.string.nav_sound,
                    ) { onNavigate(Destination.SOUND) }
                    Spacer(Modifier.weight(1f))
                    ShellToolbarButton(
                        Icons.Filled.Search, R.string.shell_toolbar_search,
                    ) { onSearchLibrary() }
                    overflowButton(
                        shellDestinationMenuItems(
                            onOpenQueue, onOpenBookmarks, onNavigate,
                        ),
                    )
                }
                Destination.SOUND, Destination.SETTINGS -> Unit
            }
        }
    }
}

/** Overflow items where no shell actions are wired: managers + places. */
internal fun shellDestinationMenuItems(
    onOpenQueue: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onNavigate: (Destination) -> Unit,
): List<Triple<ImageVector, Int, () -> Unit>> = listOf(
    Triple(Icons.Filled.QueueMusic, R.string.shell_queue) { onOpenQueue() },
    Triple(Icons.Filled.Bookmark, R.string.shell_bookmarks) {
        onOpenBookmarks()
    },
    Triple(Icons.Filled.LibraryMusic, R.string.nav_library) {
        onNavigate(Destination.LIBRARY)
    },
    Triple(Icons.Filled.Folder, R.string.nav_files) {
        onNavigate(Destination.FILES)
    },
    Triple(Icons.Filled.Equalizer, R.string.nav_sound) {
        onNavigate(Destination.SOUND)
    },
    Triple(Icons.Filled.Settings, R.string.nav_settings) {
        onNavigate(Destination.SETTINGS)
    },
)

@Composable
internal fun ShellToolbarButton(
    icon: ImageVector,
    labelRes: Int,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            // Skin button size, floored at the 48dp minimum touch
            // target (COMPACT/MINIMAL skins sized it 42/44dp); the
            // glyph stays 26dp and every skin toolbar is >=48dp.
            .size(
                maxOf(
                    48f,
                    LocalLayoutSkinSpec.current.bottomToolbarButtonDp,
                ).dp,
            )
            .background(
                if (highlighted) {
                    MaterialTheme.colorScheme.surface
                } else {
                    Color.Transparent
                },
                RoundedCornerShape(12.dp),
            ),
    ) {
        Icon(
            icon,
            contentDescription = stringResource(labelRes),
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(26.dp),
        )
    }
}

/**
 * Overflow menu anchored to the toolbar button; anchored at the bottom
 * of the screen it opens above the toolbar. Identity surface with
 * rounded corners; each row is icon at the physical left and label at
 * the physical right in fa (next to the icon in en).
 */
@Composable
internal fun ShellOverflowMenu(
    expanded: Boolean,
    isRtl: Boolean,
    items: List<Triple<ImageVector, Int, () -> Unit>>,
    onDismiss: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = 240.dp, max = 320.dp),
        shape = RoundedCornerShape(12.dp),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        items.forEach { (icon, labelRes, action) ->
            DropdownMenuItem(
                text = {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(icon, contentDescription = null)
                        if (isRtl) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            Spacer(Modifier.width(16.dp))
                        }
                        Text(stringResource(labelRes), maxLines = 1)
                    }
                },
                onClick = {
                    onDismiss()
                    action()
                },
            )
        }
    }
}

/**
 * Drawer content (forced LTR by the host, like the reference): home,
 * my music, sound effects, bookmarks/favorites with live counts, queue,
 * the PLAYLISTS section (create +, manage, grouped collapsible list),
 * files / radio & network / themes / settings, and a pinned bottom row
 * with exit, settings and about. Selected entry carries the red start
 * bar on a surfaceVariant wash — Navora identity, not the reference player orange.
 */
@Composable
internal fun ShellDrawer(
    repository: LibraryRepository,
    destination: Destination,
    libraryTab: LibraryTab,
    onHome: () -> Unit,
    onMyMusic: () -> Unit,
    onSound: () -> Unit,
    onBookmarks: () -> Unit,
    onFavorites: () -> Unit,
    onQueue: () -> Unit,
    onCreatePlaylist: () -> Unit,
    onManagePlaylists: () -> Unit,
    onPlaylist: (Playlist) -> Unit,
    onFiles: () -> Unit,
    onRadioNetwork: () -> Unit,
    onThemes: () -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit = onSettings,
    // Builds a local diagnostic text file and opens the share sheet;
    // the user shares it by hand, nothing is sent automatically.
    onDiagnosticReport: () -> Unit = {},
    onExit: () -> Unit,
) {
    // Counts only: mapping to size + distinct keeps list churn (a
    // favorite toggled, a bookmark moved) from recomposing the drawer
    // when the number itself did not change.
    val bookmarkCount by remember(repository) {
        repository.observeBookmarkCount().distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = 0)
    val favoriteCount by remember(repository) {
        repository.observeFavoriteCount().distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = 0)
    val playlists by repository.observePlaylists()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val drawerReducedMotion = rememberReducedMotion()
    var collapsedGroups by rememberSaveable(key = "navora.app.Shell.collapsedGroups",
        saver = listSaver<androidx.compose.runtime.MutableState<Set<String>>, String>(
            save = { it.value.toList() },
            restore = { mutableStateOf(it.toSet()) },
        ),
    ) { mutableStateOf<Set<String>>(emptySet()) }

    Column(
        Modifier
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            item {
                ShellDrawerEntry(
                    icon = Icons.Filled.Home,
                    labelRes = R.string.shell_home,
                    selected = destination == Destination.LIBRARY &&
                        libraryTab == LibraryTab.SONGS,
                    onClick = onHome,
                )
                ShellDrawerEntry(
                    icon = Icons.Filled.LibraryMusic,
                    labelRes = R.string.shell_my_music,
                    selected = destination == Destination.LIBRARY &&
                        libraryTab != LibraryTab.SONGS &&
                        libraryTab != LibraryTab.FAVORITES,
                    onClick = onMyMusic,
                )
                ShellDrawerEntry(
                    icon = Icons.Filled.GraphicEq,
                    labelRes = R.string.shell_sound_effects,
                    selected = destination == Destination.SOUND,
                    onClick = onSound,
                )
                ShellDrawerEntry(
                    icon = Icons.Filled.Bookmark,
                    labelRes = R.string.shell_bookmarks,
                    count = bookmarkCount,
                    onClick = onBookmarks,
                )
                ShellDrawerEntry(
                    icon = Icons.Filled.Favorite,
                    labelRes = R.string.shell_favorites,
                    selected = destination == Destination.LIBRARY &&
                        libraryTab == LibraryTab.FAVORITES,
                    count = favoriteCount,
                    onClick = onFavorites,
                )
                ShellDrawerEntry(
                    icon = Icons.Filled.QueueMusic,
                    labelRes = R.string.shell_queue,
                    onClick = onQueue,
                )
            }
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.shell_playlists_header),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    HorizontalDivider(
                        Modifier.weight(1f).padding(horizontal = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    IconButton(onClick = onCreatePlaylist) {
                        Icon(
                            Icons.Filled.AddCircleOutline,
                            contentDescription = stringResource(
                                R.string.shell_create_playlist,
                            ),
                        )
                    }
                    HorizontalDivider(
                        Modifier.weight(1f).padding(horizontal = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    IconButton(onClick = onManagePlaylists) {
                        Icon(
                            Icons.Filled.Edit,
                            contentDescription = stringResource(
                                R.string.shell_manage_playlists,
                            ),
                        )
                    }
                }
            }
            // Grouped playlists get collapsible group headers; with no
            // groups playlistSections is empty and the list stays flat.
            val sections = playlistSections(playlists)
            if (sections.isEmpty()) {
                items(playlists, key = { it.id }) { playlist ->
                    Box(animateItemUnlessReducedMotion(drawerReducedMotion)) {
                        ShellDrawerPlaylist(playlist) { onPlaylist(playlist) }
                    }
                }
            } else {
                sections.forEach { section ->
                    val groupKey = section.groupName ?: ""
                    item(key = "group:$groupKey") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clickable {
                                    collapsedGroups = if (
                                        groupKey in collapsedGroups
                                    ) {
                                        collapsedGroups - groupKey
                                    } else {
                                        collapsedGroups + groupKey
                                    }
                                }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = section.groupName ?: stringResource(
                                    R.string.shell_ungrouped,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            val chevronRotation by animateFloatAsState(
                                targetValue = if (
                                    groupKey in collapsedGroups
                                ) {
                                    0f
                                } else {
                                    180f
                                },
                                animationSpec = tween(180),
                                label = "drawerGroupChevron",
                            )
                            Icon(
                                Icons.Filled.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.graphicsLayer {
                                    rotationZ = chevronRotation
                                },
                            )
                        }
                    }
                    if (groupKey !in collapsedGroups) {
                        items(section.playlists, key = { it.id }) { playlist ->
                            Box(animateItemUnlessReducedMotion(drawerReducedMotion)) {
                                ShellDrawerPlaylist(playlist) {
                                    onPlaylist(playlist)
                                }
                            }
                        }
                    }
                }
            }
            item {
                HorizontalDivider(
                    Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                ShellDrawerEntry(
                    icon = Icons.Filled.Folder,
                    labelRes = R.string.nav_files,
                    selected = destination == Destination.FILES,
                    onClick = onFiles,
                )
                ShellDrawerEntry(
                    icon = Icons.Filled.Radio,
                    labelRes = R.string.shell_radio_network,
                    onClick = onRadioNetwork,
                )
                ShellDrawerEntry(
                    icon = Icons.Filled.Palette,
                    labelRes = R.string.shell_themes,
                    onClick = onThemes,
                )
                ShellDrawerEntry(
                    icon = Icons.Filled.Settings,
                    labelRes = R.string.nav_settings,
                    selected = destination == Destination.SETTINGS,
                    onClick = onSettings,
                )
                ShellDrawerEntry(
                    icon = Icons.Filled.BugReport,
                    labelRes = R.string.diagnostic_report,
                    onClick = onDiagnosticReport,
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .clickable { onExit() }
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ExitToApp,
                    contentDescription = null,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.shell_exit),
                    fontSize = 16.sp,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onSettings) {
                Icon(
                    Icons.Filled.Settings,
                    contentDescription = stringResource(R.string.nav_settings),
                )
            }
            IconButton(onClick = onAbout) {
                Icon(
                    Icons.Filled.Info,
                    contentDescription = stringResource(R.string.shell_about),
                )
            }
        }
    }
}

@Composable
internal fun ShellDrawerEntry(
    icon: ImageVector,
    labelRes: Int,
    selected: Boolean = false,
    count: Int? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    Color.Transparent
                },
            )
            .clickable { onClick() }
            .padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(4.dp)
                .fillMaxHeight()
                .background(
                    if (selected) NavoraIdentity.LiveRed else Color.Transparent,
                ),
        )
        Spacer(Modifier.width(16.dp))
        Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Text(
            text = stringResource(labelRes),
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (count != null) {
            Box(
                Modifier
                    .background(
                        MaterialTheme.colorScheme.background,
                        RoundedCornerShape(2.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            ) {
                Text(text = count.toString(), fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun ShellDrawerPlaylist(
    playlist: Playlist,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable { onClick() }
            .padding(start = 20.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.MusicNote,
            contentDescription = null,
            tint = NavoraIdentity.LiveRed,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = playlist.name,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = playlist.trackCount.toString(),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
