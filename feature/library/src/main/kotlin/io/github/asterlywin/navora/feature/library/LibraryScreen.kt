package io.github.asterlywin.navora.feature.library

import android.app.Activity
import android.util.Log
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import io.github.asterlywin.navora.core.ui.animateItemUnlessReducedMotion
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import io.github.asterlywin.navora.core.domain.LibraryStatistics
import io.github.asterlywin.navora.core.domain.LibrarySubViews
import io.github.asterlywin.navora.core.domain.LibraryStats
import io.github.asterlywin.navora.core.domain.TrackSorting
import io.github.asterlywin.navora.core.domain.TrackSubView
import io.github.asterlywin.navora.core.model.GoToTarget
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.goToAlbumTarget
import io.github.asterlywin.navora.core.model.goToArtistTarget
import io.github.asterlywin.navora.core.model.PlayedState
import io.github.asterlywin.navora.core.model.TrackFilter
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.ui.Artwork
import io.github.asterlywin.navora.core.ui.clearArtworkCache
import io.github.asterlywin.navora.core.ui.LocalLayoutSkinSpec
import io.github.asterlywin.navora.core.ui.MaskDiscEmblem
import io.github.asterlywin.navora.core.ui.NavoraChoiceRow
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.NavoraPullToRefresh
import io.github.asterlywin.navora.core.ui.ProfessionalTrackList
import io.github.asterlywin.navora.core.ui.SelectionActionBar
import io.github.asterlywin.navora.core.ui.SelectionHeader
import io.github.asterlywin.navora.core.ui.SelectionToolbarState
import io.github.asterlywin.navora.core.ui.ShadowShards
import io.github.asterlywin.navora.core.ui.TrackActionCallbacks
import io.github.asterlywin.navora.core.ui.TrackListMode
import io.github.asterlywin.navora.core.ui.TrackMenuActions
import io.github.asterlywin.navora.core.ui.TrackSelection
import io.github.asterlywin.navora.core.ui.NavoraDialog
import io.github.asterlywin.navora.player.api.PlaybackController
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One library group (album/artist/genre/year/folder) in any layout. */
private data class GroupItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val artworkUri: String?,
    val trackIds: List<Long>,
    val icon: ImageVector? = null,
    val folderPath: String? = null,
    /** Currently-playing group (genre of the playing track): red tint row. */
    val highlighted: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    controller: PlaybackController,
    onAddToPlaylist: (List<Track>) -> Unit,
    trackActions: TrackActionCallbacks? = null,
    /** Opens Now Playing after a track tap / play-all (host navigation). */
    onTrackPlayed: () -> Unit = {},
    /** Pull-to-refresh: host runs the real library rescan. */
    refreshing: Boolean = false,
    onRefresh: (suspend () -> Unit)? = null,
    /**
     * "Go to album/artist" landing request from another surface (track
     * menu in playlists / now playing): the host switches to the library
     * destination and passes the target; consumed once, then
     * [onGoToHandled] clears it host-side.
     */
    goToRequest: GoToTarget? = null,
    onGoToHandled: () -> Unit = {},
    /**
     * Shell contract: the host shell owns the top tabs
     * (Folders/Genres/Tracks/Albums/Artists) and the bottom toolbar.
     * [requestedTab] syncs the view-model tab (drawer favorites and the
     * overflow years entry also land here); every tab change is reported
     * back through [onTabChanged]. [shellAction] is one of
     * "add" / "select" / "sort" / "search" / "overflow" / "stats" /
     * "refresh" / "view", consumed once
     * and cleared host-side via [onShellActionHandled].
     */
    requestedTab: LibraryTab? = null,
    onTabChanged: (LibraryTab) -> Unit = {},
    shellAction: String? = null,
    onShellActionHandled: () -> Unit = {},
    /**
     * Multi-select shell bridge: when supplied, the visible track list
     * publishes its selection here and the host shell swaps its top
     * bar / bottom toolbar for the selection header / toolbar (the reference player).
     * Without it the list renders its own header + bottom bar.
     */
    selectionToolbar: SelectionToolbarState? = null,
    modifier: Modifier = Modifier,
) {
    val refreshScope = rememberCoroutineScope()
    val pullRefresh: () -> Unit = {
        if (onRefresh != null && !refreshing) {
            refreshScope.launch { onRefresh() }
        }
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Only the current track id is read here; collecting the whole
    // playback state recomposed the entire library screen (group mapping
    // included) on every 500ms position tick.
    val currentTrackId by remember(controller) {
        controller.state
            .map { it.currentTrack?.id }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)
    var sortFilterOpen by remember { mutableStateOf(false) }
    var missingFilesOpen by remember { mutableStateOf(false) }
    var addMenuOpen by remember { mutableStateOf(false) }
    var overflowMenuOpen by remember { mutableStateOf(false) }
    var sortSheetOpen by remember { mutableStateOf(false) }
    var statsSheetOpen by remember { mutableStateOf(false) }
    var refreshSheetOpen by remember { mutableStateOf(false) }
    var viewSheetOpen by remember { mutableStateOf(false) }
    // Last sort-sheet row picked: several the reference player rows map to one TrackSort
    // chain (album vs album/track), so the sheet remembers the exact row.
    var sortSheetChoice by rememberSaveable { mutableStateOf<String?>(null) }
    // Search field is collapsed (the reference player keeps search in the bottom toolbar);
    // it expands on the shell "search" action or while a query is present.
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var searchFocusPending by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }
    // Monotonic counter handed to the visible track list: a bump enters
    // multi-select there (group tabs have no track list to select in).
    var selectRequest by remember { mutableStateOf(0) }
    // True while the visible track list is in multi-select: the page
    // headers (detail / sub-view / favorites / search) hide so the
    // selection header is the only header, as in the reference.
    var trackSelecting by remember { mutableStateOf(false) }
    // Songs tab landing is the sub-view row list; tapping a row opens its
    // track list, back returns to the rows.
    var songsListOpen by rememberSaveable { mutableStateOf(false) }
    var detailIsFolder by rememberSaveable { mutableStateOf(false) }
    var detailTitle by rememberSaveable { mutableStateOf<String?>(null) }
    var detailSubtitle by rememberSaveable { mutableStateOf("") }
    var detailArtwork by rememberSaveable { mutableStateOf<String?>(null) }
    var detailIds by rememberSaveable { mutableStateOf<List<Long>>(emptyList()) }
    val detailTracks = remember(detailIds, state.allTracks) {
        if (detailIds.isEmpty()) {
            emptyList()
        } else {
            val byId = state.allTracks.associateBy { it.id }
            detailIds.mapNotNull { byId[it] }
        }
    }
    // Artist tile cover: prefer artwork from a track with a real album
    // name. Only computed on the artists tab — grouping the whole library
    // on the main thread for every other tab was wasted work per emission.
    val artistArtwork = remember(state.allTracks, state.tab) {
        if (state.tab != LibraryTab.ARTISTS) {
            emptyMap()
        } else {
            val byArtist = state.allTracks.groupBy { it.artistDisplay }
            byArtist.mapValues { (_, artistTracks) ->
                artistTracks.firstOrNull {
                    it.artworkUri != null && it.album.isNotBlank()
                }?.artworkUri ?: artistTracks.firstNotNullOfOrNull { it.artworkUri }
            }
        }
    }
    // Genre row subtitle (the reference player rule): artist count when the genre spans
    // several artists, track count otherwise. Only on the genres tab.
    val genreArtistCounts = remember(state.allTracks, state.tab) {
        if (state.tab != LibraryTab.GENRES) {
            emptyMap()
        } else {
            state.allTracks
                .groupBy { it.genre?.trim().orEmpty() }
                .mapValues { (_, genreTracks) ->
                    genreTracks.map { it.artistDisplay }.distinct().size
                }
        }
    }
    // Genre of the currently playing track: its row is highlighted.
    val currentGenre = remember(currentTrackId, state.allTracks) {
        state.allTracks.firstOrNull { it.id == currentTrackId }
            ?.genre?.trim().orEmpty()
    }
    var groupStats by remember { mutableStateOf<Pair<String, LibraryStats>?>(null) }
    val context = LocalContext.current
    val voicePrompt = stringResource(R.string.library_voice_prompt)
    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) viewModel.setQuery(spoken)
        }
    }

    fun openGroup(group: GroupItem) {
        detailTitle = group.title
        detailSubtitle = group.folderPath ?: group.subtitle
        detailArtwork = group.artworkUri
        detailIds = group.trackIds
        detailIsFolder = group.folderPath != null
    }
    fun tracksOf(group: GroupItem): List<Track> {
        val byId = state.allTracks.associateBy { it.id }
        return group.trackIds.mapNotNull { byId[it] }
    }
    /**
     * Land on a track's album/artist (the reference player go-to): open the group detail
     * from the visible library; when the group is filtered out of view,
     * fall back to its tab with the search cleared instead of a dead end.
     */
    fun openGoTo(target: GoToTarget) {
        val all = state.allTracks
        when (target) {
            is GoToTarget.Album -> {
                val albumTracks = all.filter {
                    it.album == target.title && it.albumArtist == target.artist
                }
                if (albumTracks.isEmpty()) {
                    viewModel.setQuery("")
                    viewModel.setTab(LibraryTab.ALBUMS)
                } else {
                    openGroup(
                        GroupItem(
                            key = "album:${target.title}|${target.artist}",
                            title = target.title,
                            subtitle = target.artist,
                            artworkUri = albumTracks
                                .firstNotNullOfOrNull { it.artworkUri },
                            trackIds = albumTracks.map { it.id },
                        ),
                    )
                }
            }
            is GoToTarget.Artist -> {
                val artistTracks = all.filter { it.artistDisplay == target.name }
                if (artistTracks.isEmpty()) {
                    viewModel.setQuery("")
                    viewModel.setTab(LibraryTab.ARTISTS)
                } else {
                    openGroup(
                        GroupItem(
                            key = "artist:${target.name}",
                            title = target.name,
                            subtitle = "",
                            artworkUri = artistTracks
                                .firstNotNullOfOrNull { it.artworkUri },
                            trackIds = artistTracks.map { it.id },
                            icon = Icons.Filled.Person,
                        ),
                    )
                }
            }
        }
    }

    LaunchedEffect(goToRequest) {
        val target = goToRequest ?: return@LaunchedEffect
        openGoTo(target)
        onGoToHandled()
    }

    // Shell tab sync: a requested tab wins over whatever is showing
    // (an open group detail closes so the tab is actually visible).
    LaunchedEffect(requestedTab) {
        val tab = requestedTab ?: return@LaunchedEffect
        detailTitle = null
        if (tab == LibraryTab.SONGS) {
            songsListOpen = false
            viewModel.setSubView(TrackSubView.ALL)
        }
        viewModel.setTab(tab)
    }
    LaunchedEffect(state.tab) { onTabChanged(state.tab) }

    LaunchedEffect(shellAction) {
        when (shellAction) {
            null -> return@LaunchedEffect
            "add" -> addMenuOpen = true
            "select" -> {
                val hasTrackList = detailTitle != null ||
                    state.tab == LibraryTab.FAVORITES ||
                    (state.tab == LibraryTab.SONGS &&
                        (songsListOpen || state.query.isNotEmpty()))
                if (hasTrackList) selectRequest++
            }
            "sort" -> sortSheetOpen = true
            "stats" -> statsSheetOpen = true
            "refresh" -> refreshSheetOpen = true
            "view" -> viewSheetOpen = true
            "search" -> {
                searchExpanded = true
                searchFocusPending = true
            }
            "overflow" -> overflowMenuOpen = true
        }
        onShellActionHandled()
    }
    LaunchedEffect(searchExpanded, searchFocusPending, detailTitle) {
        if (searchExpanded && searchFocusPending && detailTitle == null) {
            runCatching { searchFocusRequester.requestFocus() }
                .onSuccess { searchFocusPending = false }
        }
    }

    if (missingFilesOpen) {
        MissingFilesDialog(
            repository = viewModel.repository,
            onDismiss = { missingFilesOpen = false },
        )
    }

    fun playShuffled(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        controller.playQueue(tracks, 0, 0L, shuffle = true)
        onTrackPlayed()
    }
    fun playAll(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        controller.playQueue(tracks, 0)
        onTrackPlayed()
    }
    /** Home icon: library root = Tracks sub-view list. */
    fun goHome() {
        detailTitle = null
        songsListOpen = false
        viewModel.setSubView(TrackSubView.ALL)
        viewModel.setTab(LibraryTab.SONGS)
    }

    groupStats?.let { (title, stats) ->
        StatisticsDialog(title = title, stats = stats, onDismiss = { groupStats = null })
    }
    if (sortFilterOpen) {
        SortFilterDialog(
            state = state,
            onDismiss = { sortFilterOpen = false },
            onApply = { sort, ascending, filter ->
                viewModel.setSort(sort)
                viewModel.setSortAscending(ascending)
                viewModel.setFilter(filter)
                sortFilterOpen = false
            },
            onClearFilter = { viewModel.clearFilter() },
        )
    }
    if (sortSheetOpen) {
        SortSheet(
            currentSort = state.sort,
            ascending = state.sortAscending,
            defaultSort = LibraryViewModel.DEFAULT_TAB_SORTS
                .getValue(state.tab.name).first,
            lastChoiceId = sortSheetChoice,
            onDismiss = { sortSheetOpen = false },
            onApply = { choiceId, sort, ascending ->
                sortSheetChoice = choiceId
                viewModel.setSort(sort)
                viewModel.setSortAscending(ascending)
            },
            onOpenAdvanced = {
                sortSheetOpen = false
                sortFilterOpen = true
            },
        )
    }
    if (statsSheetOpen) {
        MyMusicStatsSheet(
            tracks = state.allTracks,
            onDismiss = { statsSheetOpen = false },
        )
    }
    if (refreshSheetOpen) {
        RefreshSheet(
            enabled = onRefresh != null && !refreshing,
            onDismiss = { refreshSheetOpen = false },
            onExecute = { reloadArtwork ->
                refreshSheetOpen = false
                if (onRefresh != null && !refreshing) {
                    refreshScope.launch {
                        if (reloadArtwork) {
                            withContext(Dispatchers.IO) {
                                clearArtworkCache(context)
                            }
                        }
                        onRefresh()
                    }
                }
            },
        )
    }
    if (viewSheetOpen) {
        ViewSheet(
            layout = state.layout,
            groupingEnabled = state.groupingEnabled,
            gridColumns = state.gridColumns,
            onDismiss = { viewSheetOpen = false },
            onLayout = { viewModel.setLayout(it) },
            onGrouping = { viewModel.setGroupingEnabled(state.tab, it) },
            onColumns = { viewModel.setGridColumns(it) },
        )
    }

    Column(modifier.fillMaxSize()) {
        // Shell "+" / overflow menus. The toolbar itself lives in the
        // shell; these 1dp anchors only position the dropdowns.
        Box(Modifier.fillMaxWidth().height(1.dp)) {
            Box(Modifier.align(Alignment.TopStart).size(1.dp)) {
                DropdownMenu(
                    expanded = addMenuOpen,
                    onDismissRequest = { addMenuOpen = false },
                ) {
                    Text(
                        text = stringResource(R.string.library_add),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.library_rescan)) },
                        onClick = { addMenuOpen = false; pullRefresh() },
                        leadingIcon = {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                        },
                        enabled = onRefresh != null && !refreshing,
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.missing_title)) },
                        onClick = { addMenuOpen = false; missingFilesOpen = true },
                        leadingIcon = {
                            Icon(Icons.Filled.SearchOff, contentDescription = null)
                        },
                    )
                    HorizontalDivider()
                    LayoutMenuItems(
                        layout = state.layout,
                        columns = state.gridColumns,
                        onLayout = { viewModel.setLayout(it); addMenuOpen = false },
                        onColumns = {
                            viewModel.setGridColumns(it); addMenuOpen = false
                        },
                    )
                }
            }
            Box(Modifier.align(Alignment.TopEnd).size(1.dp)) {
                DropdownMenu(
                    expanded = overflowMenuOpen,
                    onDismissRequest = { overflowMenuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.library_sort_by)) },
                        onClick = { overflowMenuOpen = false; sortSheetOpen = true },
                        leadingIcon = {
                            Icon(Icons.Filled.Tune, contentDescription = null)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.library_statistics)) },
                        onClick = { overflowMenuOpen = false; statsSheetOpen = true },
                        leadingIcon = {
                            Icon(Icons.Filled.BarChart, contentDescription = null)
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(stringResource(R.string.library_refresh_content))
                        },
                        onClick = {
                            overflowMenuOpen = false; refreshSheetOpen = true
                        },
                        leadingIcon = {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(stringResource(R.string.library_view_settings))
                        },
                        onClick = { overflowMenuOpen = false; viewSheetOpen = true },
                        leadingIcon = {
                            Icon(Icons.Filled.GridView, contentDescription = null)
                        },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.missing_title)) },
                        onClick = {
                            overflowMenuOpen = false; missingFilesOpen = true
                        },
                        leadingIcon = {
                            Icon(Icons.Filled.SearchOff, contentDescription = null)
                        },
                    )
                    // Years/favorites have no shell top tab: reachable here
                    // (favorites also from the shell drawer).
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.tab_years)) },
                        onClick = {
                            overflowMenuOpen = false
                            detailTitle = null
                            viewModel.setTab(LibraryTab.YEARS)
                        },
                        leadingIcon = {
                            Icon(Icons.Filled.CalendarMonth, contentDescription = null)
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(stringResource(R.string.library_tab_favorites))
                        },
                        onClick = {
                            overflowMenuOpen = false
                            detailTitle = null
                            viewModel.setTab(LibraryTab.FAVORITES)
                        },
                        leadingIcon = {
                            Icon(Icons.Filled.Favorite, contentDescription = null)
                        },
                    )
                }
            }
        }
        if (detailTitle != null) {
            BackHandler { detailTitle = null }
            if (!trackSelecting) {
            // Drill header (the reference player folder page): big emblem in a circle,
            // name, path/subtitle, mono count / duration / size line,
            // play + shuffle at the end side.
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { detailTitle = null }) {
                    Icon(
                        Icons.Filled.ArrowUpward,
                        contentDescription = stringResource(R.string.library_back),
                    )
                }
                if (detailIsFolder) {
                    Box(
                        Modifier.size(88.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Artwork(detailArtwork, null, Modifier.size(88.dp), requestSizePx = 256)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = detailTitle.orEmpty(),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (detailSubtitle.isNotBlank()) {
                        Text(
                            text = detailSubtitle,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = if (detailIsFolder) {
                                    FontFamily.Monospace
                                } else {
                                    FontFamily.Default
                                },
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val groupStat = remember(detailTracks) {
                        LibraryStatistics.of(detailTracks)
                    }
                    Text(
                        text = groupStat.trackCount.toString() + " / " +
                            formatDuration(groupStat.totalDurationMs) + " / " +
                            formatSize(groupStat.totalSizeBytes),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                IconButton(onClick = { playAll(detailTracks) }) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.library_play_all),
                        modifier = Modifier.size(34.dp),
                        tint = NavoraIdentity.LiveRed,
                    )
                }
                IconButton(onClick = { playShuffled(detailTracks) }) {
                    Icon(
                        Icons.Filled.Shuffle,
                        contentDescription = stringResource(
                            R.string.library_play_shuffled,
                        ),
                        modifier = Modifier.size(28.dp),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(onClick = { goHome() }) {
                    Icon(
                        Icons.Filled.Home,
                        contentDescription = stringResource(R.string.library_home),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { controller.addAllToQueue(detailTracks) }) {
                    Icon(
                        Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = stringResource(R.string.library_add_to_queue),
                    )
                }
                IconButton(onClick = { onAddToPlaylist(detailTracks) }) {
                    Icon(
                        Icons.AutoMirrored.Filled.PlaylistAdd,
                        contentDescription = stringResource(R.string.library_add_to_playlist),
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = {
                    groupStats = detailTitle.orEmpty() to
                        LibraryStatistics.of(detailTracks)
                }) {
                    Icon(
                        Icons.Filled.BarChart,
                        contentDescription = stringResource(R.string.library_statistics),
                    )
                }
            }
            HorizontalDivider()
            }
            NavoraPullToRefresh(
                isRefreshing = refreshing,
                onRefresh = pullRefresh,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
            if (detailTracks.isEmpty()) {
                EmptyLibrary(searching = false)
            } else {
                TrackList(
                    tracks = detailTracks,
                    currentTrackId = currentTrackId,
                    controller = controller,
                    viewModel = viewModel,
                    onAddToPlaylist = onAddToPlaylist,
                    trackActions = trackActions,
                    onTrackPlayed = onTrackPlayed,
                    showHeaderActions = false,
                    selectRequest = selectRequest,
                    onGoTo = { openGoTo(it) },
                    onHome = { goHome() },
                    selectionToolbar = selectionToolbar,
                    onSelectionActiveChanged = { trackSelecting = it },
                    layout = state.layout,
                    gridColumns = state.gridColumns,
                )
            }
            }
            return@Column
        }

        // No internal title/stats header and no tab row: the shell owns
        // the top tabs and bottom toolbar (the reference player structure). Library
        // statistics live in the overflow menu, keeping the page clean.
        // Years/favorites have no shell tab, so they get a compact
        // header with a way back to Songs.
        if (!trackSelecting &&
            (state.tab == LibraryTab.YEARS || state.tab == LibraryTab.FAVORITES)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { viewModel.setTab(LibraryTab.SONGS) }) {
                    Icon(
                        Icons.Filled.ArrowUpward,
                        contentDescription = stringResource(R.string.library_back),
                    )
                }
                Text(
                    text = stringResource(
                        if (state.tab == LibraryTab.YEARS) {
                            R.string.tab_years
                        } else {
                            R.string.library_tab_favorites
                        },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { goHome() }) {
                    Icon(
                        Icons.Filled.Home,
                        contentDescription = stringResource(R.string.library_home),
                    )
                }
            }
        }

        // Collapsed search: hidden until the shell "search" action (or a
        // live query). Voice + sort/filter stay in the expanded row.
        // AnimatedVisibility in the same Column slot (not a lazy
        // header): the search field keeps its composition slot, so
        // focus/keyboard survive the expand animation.
        AnimatedVisibility(
            visible = !trackSelecting &&
                (searchExpanded || state.query.isNotEmpty()),
            enter = expandVertically(tween(180)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(150)),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::setQuery,
                    placeholder = {
                        Text(
                            stringResource(R.string.library_search_hint),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setQuery("") }) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = stringResource(
                                        R.string.library_clear_search,
                                    ),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                        .focusRequester(searchFocusRequester),
                )
                IconButton(onClick = {
                    runCatching {
                        voiceLauncher.launch(
                            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(
                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                                )
                                putExtra(
                                    RecognizerIntent.EXTRA_LANGUAGE,
                                    Locale.getDefault(),
                                )
                                putExtra(RecognizerIntent.EXTRA_PROMPT, voicePrompt)
                            },
                        )
                    }.onFailure {
                        Log.e("LibraryScreen", "Voice search launch failed", it)
                    }
                }) {
                    Icon(
                        Icons.Filled.Mic,
                        contentDescription = stringResource(
                            R.string.library_voice_search,
                        ),
                    )
                }
                Box {
                    IconButton(onClick = { sortFilterOpen = true }) {
                        Icon(
                            Icons.Filled.Tune,
                            contentDescription = stringResource(
                                R.string.library_sort_filter,
                            ),
                        )
                    }
                    if (state.filter.isActive) {
                        // Active-filter badge: count of constrained arms.
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .background(
                                    MaterialTheme.colorScheme.error,
                                    RoundedCornerShape(50),
                                )
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = state.filter.activeCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onError,
                            )
                        }
                    }
                }
                if (state.query.isEmpty()) {
                    IconButton(onClick = { searchExpanded = false }) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.library_close),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !trackSelecting && state.filter.isActive,
            enter = expandVertically(tween(180)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(150)),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        R.string.library_filter_active,
                        state.filteredCount,
                        state.totalCount,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = { viewModel.clearFilter() }) {
                    Text(stringResource(R.string.library_filter_clear))
                }
            }
        }
        val groupActions = GroupActions(
            onOpen = ::openGroup,
            onPlay = { group -> playAll(tracksOf(group)) },
            onPlayShuffled = { group -> playShuffled(tracksOf(group)) },
            onAddToQueue = { group -> controller.addAllToQueue(tracksOf(group)) },
            onSendToPlaylists = { group -> onAddToPlaylist(tracksOf(group)) },
            onStatistics = { group ->
                groupStats = group.title to LibraryStatistics.of(tracksOf(group))
            },
            onTogglePin = { group ->
                group.folderPath?.let { viewModel.togglePinnedFolder(it) }
            },
            pinnedFolders = state.pinnedFolders,
        )

        NavoraPullToRefresh(
            isRefreshing = refreshing,
            onRefresh = pullRefresh,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
        val tabReducedMotion = rememberReducedMotion()
        val tabRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        AnimatedContent(
            targetState = state.tab,
            transitionSpec = {
                if (tabReducedMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    val order = listOf(
                        LibraryTab.FOLDERS, LibraryTab.GENRES,
                        LibraryTab.SONGS, LibraryTab.ALBUMS,
                        LibraryTab.ARTISTS, LibraryTab.YEARS,
                        LibraryTab.FAVORITES,
                    )
                    val forward = order.indexOf(targetState) >
                        order.indexOf(initialState)
                    val dir = if (forward xor tabRtl) 1 else -1
                    (slideInHorizontally(tween(200)) { dir * it / 6 } +
                        fadeIn(tween(180))) togetherWith
                        (slideOutHorizontally(tween(200)) { -dir * it / 6 } +
                            fadeOut(tween(150)))
                }
            },
            label = "libraryTab",
        ) { tab ->
        when (tab) {
            LibraryTab.SONGS -> {
                if (!songsListOpen && state.query.isEmpty()) {
                    // Reference-player Tracks landing: sub-view rows with counts, in
                    // screenshot order. Menu actions resolve the sub-view
                    // tracks on demand, never during composition.
                    fun subViewTracks(view: TrackSubView): List<Track> =
                        LibrarySubViews.tracks(
                            state.allTracks,
                            view,
                            System.currentTimeMillis(),
                        )
                    // Card/thumbnail layout applies here too: this
                    // landing used to ignore the layout entirely, so
                    // «دید کارتی» on Tracks changed nothing on screen.
                    val subViewContent: @Composable (TrackSubView, Boolean) -> Unit =
                        { view, card ->
                            SubViewRow(
                                title = stringResource(subViewLabel(view)),
                                count = state.subViewCounts[view] ?: 0,
                                card = card,
                                onOpen = {
                                    viewModel.setSubView(view)
                                    songsListOpen = true
                                },
                                onPlay = { playAll(subViewTracks(view)) },
                                onPlayShuffled = {
                                    playShuffled(subViewTracks(view))
                                },
                                onAddToQueue = {
                                    controller.addAllToQueue(subViewTracks(view))
                                },
                                onSendToPlaylists = {
                                    onAddToPlaylist(subViewTracks(view))
                                },
                                onStatistics = { title ->
                                    groupStats = title to LibraryStatistics.of(
                                        subViewTracks(view),
                                    )
                                },
                            )
                        }
                    if (state.layout == LibraryLayout.ROWS) {
                        LazyColumn(Modifier.fillMaxSize()) {
                            listItems(
                                SUB_VIEW_ORDER,
                                key = { it.name },
                                contentType = { "sub-view-row" },
                            ) { view -> subViewContent(view, false) }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(
                                if (state.layout == LibraryLayout.CARDS) {
                                    state.gridColumns.coerceIn(2, 3)
                                } else {
                                    state.gridColumns.coerceIn(2, 6)
                                },
                            ),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                LocalLayoutSkinSpec.current
                                    .libraryGridSpacingDp.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(
                                LocalLayoutSkinSpec.current
                                    .libraryGridSpacingDp.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(
                                LocalLayoutSkinSpec.current
                                    .libraryGridSpacingDp.dp,
                            ),
                        ) {
                            items(
                                SUB_VIEW_ORDER,
                                key = { it.name },
                                contentType = { "sub-view-card" },
                            ) { view -> subViewContent(view, true) }
                        }
                    }
                } else {
                    BackHandler(
                        enabled = songsListOpen && state.query.isEmpty(),
                    ) {
                        songsListOpen = false
                        viewModel.setSubView(TrackSubView.ALL)
                    }
                    Column(Modifier.fillMaxSize()) {
                        if (!trackSelecting && state.query.isEmpty()) {
                            // Drill header: up to the sub-view rows,
                            // title + mono count / duration / size,
                            // home to the library root at the end side.
                            Row(
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(onClick = {
                                    songsListOpen = false
                                    viewModel.setSubView(TrackSubView.ALL)
                                }) {
                                    Icon(
                                        Icons.Filled.ArrowUpward,
                                        contentDescription = stringResource(
                                            R.string.library_back,
                                        ),
                                    )
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(
                                            subViewLabel(state.subView),
                                        ),
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val summary = remember(state.tracks) {
                                        LibraryStatistics.of(state.tracks)
                                    }
                                    Text(
                                        text = summary.trackCount.toString() +
                                            " / " +
                                            formatDuration(
                                                summary.totalDurationMs,
                                            ) + " / " +
                                            formatSize(summary.totalSizeBytes),
                                        style = MaterialTheme.typography.bodySmall
                                            .copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                                IconButton(onClick = { goHome() }) {
                                    Icon(
                                        Icons.Filled.Home,
                                        contentDescription = stringResource(
                                            R.string.library_home,
                                        ),
                                    )
                                }
                            }
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            if (state.tracks.isEmpty()) {
                                EmptyLibrary(
                                    searching = state.query.isNotEmpty(),
                                    subView = state.subView != TrackSubView.ALL &&
                                        state.query.isEmpty(),
                                    textRes = if (state.filter.isActive &&
                                        state.query.isEmpty()
                                    ) {
                                        R.string.library_empty_filter
                                    } else {
                                        null
                                    },
                                )
                            } else {
                                TrackList(
                                    tracks = state.tracks,
                                    currentTrackId = currentTrackId,
                                    controller = controller,
                                    viewModel = viewModel,
                                    onAddToPlaylist = onAddToPlaylist,
                                    trackActions = trackActions,
                                    onTrackPlayed = onTrackPlayed,
                                    sectionLabel = if (state.groupingEnabled) {
                                        sectionLabelFor(state.sort, state.subView)
                                    } else {
                                        null
                                    },
                                    selectRequest = selectRequest,
                                    onGoTo = { openGoTo(it) },
                                    onHome = { goHome() },
                                    selectionToolbar = selectionToolbar,
                                    onSelectionActiveChanged = {
                                        trackSelecting = it
                                    },
                                    layout = state.layout,
                                    gridColumns = state.gridColumns,
                                )
                            }
                        }
                    }
                }
            }
            LibraryTab.FAVORITES -> {
                if (state.favorites.isEmpty()) {
                    EmptyLibrary(searching = false, favorites = true)
                } else {
                    TrackList(
                        tracks = state.favorites,
                        currentTrackId = currentTrackId,
                        controller = controller,
                        viewModel = viewModel,
                        onAddToPlaylist = onAddToPlaylist,
                        trackActions = trackActions,
                        onTrackPlayed = onTrackPlayed,
                        sectionLabel = if (state.groupingEnabled) {
                            sectionLabelFor(state.sort, TrackSubView.ALL)
                        } else {
                            null
                        },
                        selectRequest = selectRequest,
                        onGoTo = { openGoTo(it) },
                        onHome = { goHome() },
                        selectionToolbar = selectionToolbar,
                        onSelectionActiveChanged = { trackSelecting = it },
                        layout = state.layout,
                        gridColumns = state.gridColumns,
                    )
                }
            }
            LibraryTab.ALBUMS -> GroupList(
                groups = state.albums.map { album ->
                    GroupItem(
                        key = "album:${album.title}|${album.artist}",
                        title = album.title.ifBlank {
                            stringResource(R.string.unknown_album)
                        },
                        subtitle = album.artist.ifBlank {
                            stringResource(R.string.unknown_artist)
                        },
                        artworkUri = album.artworkUri,
                        trackIds = album.trackIds,
                    )
                },
                // Albums default to cards (VM per-tab default, the reference player
                // screenshot) but rows/thumbnails now really switch.
                layout = state.layout,
                columns = state.gridColumns,
                actions = groupActions,
                emptyTextRes = if (state.query.isNotEmpty()) {
                    R.string.library_empty_search
                } else {
                    R.string.library_empty_albums
                },
            )
            LibraryTab.ARTISTS -> {
                val artistGroups = state.artists.map { artist ->
                    GroupItem(
                        key = "artist:${artist.name}",
                        title = artist.name.ifBlank {
                            stringResource(R.string.unknown_artist)
                        },
                        subtitle = stringResource(
                            R.string.library_songs_count,
                            artist.trackCount,
                        ),
                        artworkUri = artistArtwork[artist.name],
                        trackIds = artist.trackIds,
                        icon = Icons.Filled.Person,
                    )
                }
                val nameSorted = state.sort == TrackSort.ARTIST ||
                    state.sort == TrackSort.ALBUM_ARTIST ||
                    state.sort == TrackSort.TITLE
                if (state.layout == LibraryLayout.ROWS && nameSorted &&
                    state.groupingEnabled
                ) {
                    ArtistLetterList(
                        groups = artistGroups,
                        actions = groupActions,
                        emptyTextRes = if (state.query.isNotEmpty()) {
                            R.string.library_empty_search
                        } else {
                            R.string.library_empty_artists
                        },
                    )
                } else {
                    GroupList(
                        groups = artistGroups,
                        layout = state.layout,
                        columns = state.gridColumns,
                        actions = groupActions,
                        emptyTextRes = if (state.query.isNotEmpty()) {
                            R.string.library_empty_search
                        } else {
                            R.string.library_empty_artists
                        },
                    )
                }
            }
            LibraryTab.GENRES -> GroupList(
                groups = state.genres.map { genre ->
                    val artistCount = genreArtistCounts[genre.name] ?: 0
                    GroupItem(
                        key = "genre:${genre.name}",
                        title = genre.name.ifBlank {
                            stringResource(R.string.unknown_genre)
                        },
                        subtitle = if (artistCount > 1) {
                            stringResource(
                                R.string.library_artists_count,
                                artistCount,
                            )
                        } else {
                            stringResource(
                                R.string.library_songs_count,
                                genre.trackCount,
                            )
                        },
                        // Reference-player genre rows always show the note emblem,
                        // never a stray cover.
                        artworkUri = null,
                        trackIds = genre.trackIds,
                        icon = Icons.Filled.MusicNote,
                        highlighted = currentTrackId != null &&
                            genre.name == currentGenre,
                    )
                },
                layout = state.layout,
                columns = state.gridColumns,
                actions = groupActions,
                emptyTextRes = R.string.genre_empty,
            )
            LibraryTab.YEARS -> GroupList(
                groups = state.years.map { yearGroup ->
                    GroupItem(
                        key = "year:${yearGroup.year}",
                        title = if (yearGroup.year > 0) {
                            yearGroup.year.toString()
                        } else {
                            stringResource(R.string.unknown_year)
                        },
                        subtitle = stringResource(
                            R.string.library_songs_count,
                            yearGroup.trackCount,
                        ),
                        artworkUri = yearGroup.artworkUri,
                        trackIds = yearGroup.trackIds,
                        icon = Icons.Filled.CalendarMonth,
                    )
                },
                layout = state.layout,
                columns = state.gridColumns,
                actions = groupActions,
                emptyTextRes = R.string.year_empty,
            )
            LibraryTab.FOLDERS -> GroupList(
                groups = state.folders.map { folder ->
                    val pinned = folder.path in state.pinnedFolders
                    GroupItem(
                        key = "folder:${folder.path}",
                        title = folder.path.trimEnd('/')
                            .substringAfterLast('/')
                            .ifBlank { stringResource(R.string.root_folder) },
                        subtitle = listOf(
                            if (pinned) stringResource(R.string.library_pinned) else "",
                            stringResource(
                                R.string.library_songs_count,
                                folder.trackCount,
                            ),
                        ).filter { it.isNotBlank() }.joinToString(" • "),
                        artworkUri = null,
                        trackIds = folder.trackIds,
                        icon = Icons.Filled.Folder,
                        folderPath = folder.path,
                    )
                },
                layout = state.layout,
                columns = state.gridColumns,
                actions = groupActions,
                emptyTextRes = R.string.folder_empty,
            )
        }
        }
        }
    }
}

private fun subViewLabel(view: TrackSubView): Int = when (view) {
    TrackSubView.ALL -> R.string.library_subview_all
    TrackSubView.NEW -> R.string.library_subview_new
    TrackSubView.NOT_PLAYED -> R.string.library_subview_not_played
    TrackSubView.RECENTLY_PLAYED -> R.string.library_subview_recent
    TrackSubView.FORGOTTEN -> R.string.library_subview_forgotten
    TrackSubView.TOP_100 -> R.string.library_subview_top
}

/** Reference-player Tracks landing order (screenshot), not enum order. */
private val SUB_VIEW_ORDER = listOf(
    TrackSubView.ALL,
    TrackSubView.NEW,
    TrackSubView.RECENTLY_PLAYED,
    TrackSubView.NOT_PLAYED,
    TrackSubView.FORGOTTEN,
    TrackSubView.TOP_100,
)

/** One Tracks sub-view row: name, count line, overflow menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SubViewRow(
    title: String,
    count: Int,
    card: Boolean = false,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onPlayShuffled: () -> Unit,
    onAddToQueue: () -> Unit,
    onSendToPlaylists: () -> Unit,
    onStatistics: (String) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        if (card) {
            Column(
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                    )
                    .combinedClickable(
                        onClick = onOpen,
                        onLongClick = { menuOpen = true },
                    )
                    .padding(12.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(44.dp)
                            .clip(CircleShape)
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.LibraryMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme
                                .onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = stringResource(
                                R.string.library_group_menu,
                            ),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = title,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.library_songs_count, count),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        } else Row(
            Modifier.fillMaxWidth().height(64.dp)
                .combinedClickable(
                    onClick = onOpen,
                    onLongClick = { menuOpen = true },
                )
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.library_songs_count, count),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.library_group_menu),
                )
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.library_group_open)) },
                onClick = { menuOpen = false; onOpen() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.library_play_all)) },
                onClick = { menuOpen = false; onPlay() },
                leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.library_play_shuffled)) },
                onClick = { menuOpen = false; onPlayShuffled() },
                leadingIcon = { Icon(Icons.Filled.Shuffle, contentDescription = null) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.library_add_to_queue)) },
                onClick = { menuOpen = false; onAddToQueue() },
                leadingIcon = {
                    Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.library_add_to_playlist)) },
                onClick = { menuOpen = false; onSendToPlaylists() },
                leadingIcon = {
                    Icon(
                        Icons.AutoMirrored.Filled.PlaylistAdd,
                        contentDescription = null,
                    )
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.library_statistics)) },
                onClick = { menuOpen = false; onStatistics(title) },
                leadingIcon = { Icon(Icons.Filled.BarChart, contentDescription = null) },
            )
        }
    }
}

/**
 * Artists with letter section headers (the reference player): letter, count and a
 * collapse chevron per section. Only used for name sorts in rows layout.
 */
@Composable
private fun ArtistLetterList(
    groups: List<GroupItem>,
    actions: GroupActions,
    emptyTextRes: Int,
) {
    if (groups.isEmpty()) {
        EmptyLibrary(searching = false, textRes = emptyTextRes)
        return
    }
    var collapsed by remember { mutableStateOf<Set<String>>(emptySet()) }
    val artistListReducedMotion = rememberReducedMotion()
    val sections = remember(groups) {
        groups.groupBy { group ->
            val first = group.title.trim().firstOrNull()
            if (first != null && first.isLetter()) {
                first.uppercaseChar().toString()
            } else {
                "#"
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        sections.forEach { (letter, artists) ->
            item(key = "letter:$letter", contentType = "letter-header") {
                Row(
                    Modifier.fillMaxWidth()
                        .clickable {
                            collapsed = if (letter in collapsed) {
                                collapsed - letter
                            } else {
                                collapsed + letter
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = letter,
                        fontSize = 17.sp,
                        color = NavoraIdentity.LiveRed,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = artists.size.toString(),
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val chevronRotation by animateFloatAsState(
                        targetValue = if (letter in collapsed) 0f else 180f,
                        animationSpec = tween(180),
                        label = "letterChevron",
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
            if (letter !in collapsed) {
                listItems(artists, key = { it.key }, contentType = { "group-row" }) { group ->
                    Box(
                        animateItemUnlessReducedMotion(
                            artistListReducedMotion,
                        ),
                    ) { GroupRow(group, actions) }
                }
            }
        }
    }
}

/** Layout rows/cards/thumbnails + grid columns, shared by both menus. */
@Composable
private fun LayoutMenuItems(
    layout: LibraryLayout,
    columns: Int,
    onLayout: (LibraryLayout) -> Unit,
    onColumns: (Int) -> Unit,
) {
    Text(
        text = stringResource(R.string.library_layout),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
    LayoutItem(R.string.library_layout_rows, LibraryLayout.ROWS, layout, onLayout)
    LayoutItem(R.string.library_layout_cards, LibraryLayout.CARDS, layout, onLayout)
    LayoutItem(
        R.string.library_layout_thumbnails,
        LibraryLayout.THUMBNAILS,
        layout,
        onLayout,
    )
    if (layout != LibraryLayout.ROWS) {
        HorizontalDivider()
        (2..6).forEach { columnCount ->
            DropdownMenuItem(
                text = {
                    Text(stringResource(R.string.library_grid_columns, columnCount))
                },
                onClick = { onColumns(columnCount) },
                trailingIcon = {
                    if (columnCount == columns) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    }
                },
            )
        }
    }
}

/**
 * Grouping header label following the active sort (audit §4-1 grouping):
 * artist/album/genre/folder/year sorts head their groups; title heads by
 * first letter. Unknown values (blank genre, year 0) get the localized
 * "unknown" label instead of a blank header.
 */
@Composable
private fun sectionLabelFor(sort: TrackSort, subView: TrackSubView): ((Track) -> String)? {
    if (subView != TrackSubView.ALL) return null
    val unknownGenre = stringResource(R.string.unknown_genre)
    val unknownYear = stringResource(R.string.unknown_year)
    val unknownFolder = stringResource(R.string.root_folder)
    if (sort == TrackSort.TITLE) {
        return { track ->
            track.title.trim().firstOrNull()?.uppercaseChar()?.toString().orEmpty()
        }
    }
    val grouping = TrackSorting.groupingFor(sort) ?: return null
    return { track ->
        val key = TrackSorting.groupKey(track, grouping)
        key.ifBlank {
            when (sort) {
                TrackSort.GENRE -> unknownGenre
                TrackSort.YEAR -> unknownYear
                TrackSort.FOLDER -> unknownFolder
                else -> ""
            }
        }
    }
}

private class GroupActions(
    val onOpen: (GroupItem) -> Unit,
    val onPlay: (GroupItem) -> Unit,
    val onPlayShuffled: (GroupItem) -> Unit,
    val onAddToQueue: (GroupItem) -> Unit,
    val onSendToPlaylists: (GroupItem) -> Unit,
    val onStatistics: (GroupItem) -> Unit,
    val onTogglePin: (GroupItem) -> Unit,
    val pinnedFolders: Set<String>,
)

@Composable
private fun GroupList(
    groups: List<GroupItem>,
    layout: LibraryLayout,
    columns: Int,
    actions: GroupActions,
    emptyTextRes: Int,
) {
    if (groups.isEmpty()) {
        EmptyLibrary(searching = false, textRes = emptyTextRes)
        return
    }
    val groupListReducedMotion = rememberReducedMotion()
    when (layout) {
        LibraryLayout.ROWS -> LazyColumn(
            Modifier.fillMaxSize(),
        ) {
            listItems(groups, key = { it.key }, contentType = { "group-row" }) { group ->
                Box(
                    animateItemUnlessReducedMotion(
                        groupListReducedMotion,
                    ),
                ) { GroupRow(group, actions) }
            }
        }
        LibraryLayout.CARDS, LibraryLayout.THUMBNAILS -> {
            val gridColumns = if (layout == LibraryLayout.CARDS) {
                columns.coerceAtMost(3)
            } else {
                columns
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    LocalLayoutSkinSpec.current.libraryGridSpacingDp.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(
                    LocalLayoutSkinSpec.current.libraryGridSpacingDp.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(
                    LocalLayoutSkinSpec.current.libraryGridSpacingDp.dp,
                ),
            ) {
                items(groups, key = { it.key }, contentType = { "group-card" }) { group ->
                    Box(animateItemUnlessReducedMotion(groupListReducedMotion)) {
                    GroupCard(
                        group = group,
                        compact = layout == LibraryLayout.THUMBNAILS,
                        actions = actions,
                    )
                    }
                }
            }
        }
    }
}


/**
 * Group row (the reference player): cover, or the group emblem in a silver circle when
 * there is no cover (genre note, artist person, folder). The
 * currently-playing group gets a spare red tint, never orange.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupRow(group: GroupItem, actions: GroupActions) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().height(62.dp)
                .background(
                    if (group.highlighted) {
                        NavoraIdentity.LiveRed.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.background
                    },
                )
                .combinedClickable(
                    onClick = { actions.onOpen(group) },
                    onLongClick = { menuOpen = true },
                )
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (group.artworkUri != null) {
                Artwork(group.artworkUri, null, Modifier.size(48.dp), requestSizePx = 128)
            } else if (group.icon != null) {
                Box(
                    Modifier.size(48.dp)
                        .clip(CircleShape)
                        .background(
                            if (group.highlighted) {
                                NavoraIdentity.LiveRed.copy(alpha = 0.28f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        group.icon,
                        contentDescription = null,
                        tint = if (group.highlighted) {
                            NavoraIdentity.LiveRed
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            } else {
                Artwork(null, null, Modifier.size(48.dp), requestSizePx = 128)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = group.title,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = group.subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.library_group_menu),
                )
            }
        }
        GroupMenu(group, actions, menuOpen) { menuOpen = false }
    }
    HorizontalDivider(Modifier.padding(start = 72.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupCard(group: GroupItem, compact: Boolean, actions: GroupActions) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier.fillMaxWidth()
                .combinedClickable(
                    onClick = { actions.onOpen(group) },
                    onLongClick = { menuOpen = true },
                ),
        ) {
            Box(Modifier.fillMaxWidth()) {
                if (group.artworkUri != null || group.icon == null) {
                    Artwork(
                        group.artworkUri,
                        null,
                        Modifier.fillMaxWidth().aspectRatio(1f),
                        requestSizePx = 512,
                    )
                } else {
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(1f)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            group.icon,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.align(Alignment.TopEnd).size(48.dp),
                ) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = stringResource(
                            R.string.library_group_menu,
                        ),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .background(
                                MaterialTheme.colorScheme.background.copy(
                                    alpha = 0.45f,
                                ),
                                CircleShape,
                            )
                            .padding(2.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = group.title,
                fontSize = if (compact) 12.sp else 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = group.subtitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        GroupMenu(group, actions, menuOpen) { menuOpen = false }
    }
}

/** Reference-player group/folder menu (audit §3-6): open, play, shuffled, queue, send, stats, pin. */
@Composable
private fun GroupMenu(
    group: GroupItem,
    actions: GroupActions,
    expanded: Boolean,
    onDismiss: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Text(
            text = group.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.library_group_open)) },
            onClick = { onDismiss(); actions.onOpen(group) },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.library_play_all)) },
            onClick = { onDismiss(); actions.onPlay(group) },
            leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.library_play_shuffled)) },
            onClick = { onDismiss(); actions.onPlayShuffled(group) },
            leadingIcon = { Icon(Icons.Filled.Shuffle, contentDescription = null) },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.library_add_to_queue)) },
            onClick = { onDismiss(); actions.onAddToQueue(group) },
            leadingIcon = {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null)
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.library_add_to_playlist)) },
            onClick = { onDismiss(); actions.onSendToPlaylists(group) },
            leadingIcon = {
                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null)
            },
        )
        if (group.folderPath != null) {
            val pinned = group.folderPath in actions.pinnedFolders
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (pinned) {
                                R.string.library_unpin_folder
                            } else {
                                R.string.library_pin_folder
                            },
                        ),
                    )
                },
                onClick = { onDismiss(); actions.onTogglePin(group) },
                leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) },
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.library_statistics)) },
            onClick = { onDismiss(); actions.onStatistics(group) },
            leadingIcon = { Icon(Icons.Filled.BarChart, contentDescription = null) },
        )
    }
}

@Composable
private fun StatisticsDialog(title: String, stats: LibraryStats, onDismiss: () -> Unit) {
    NavoraDialog(
    onDismiss = onDismiss,
    title = title,
    confirmText = stringResource(R.string.library_close),
    onConfirm = onDismiss,
) {
// Nine rows overflow short landscape screens; cap + scroll.
            val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.55f).dp
            Column(
                Modifier
                    .heightIn(max = maxHeight)
                    .verticalScroll(rememberScrollState()),
            ) {
                StatRow(R.string.library_stats_tracks, stats.trackCount.toString())
                StatRow(R.string.library_stats_albums, stats.albumCount.toString())
                StatRow(R.string.library_stats_artists, stats.artistCount.toString())
                StatRow(
                    R.string.library_stats_duration,
                    formatDuration(stats.totalDurationMs),
                )
                StatRow(R.string.library_stats_size, formatSize(stats.totalSizeBytes))
                StatRow(R.string.library_stats_favorites, stats.favoriteCount.toString())
                StatRow(R.string.library_stats_played, stats.playedCount.toString())
                StatRow(R.string.library_stats_plays, stats.totalPlays.toString())
                StatRow(
                    R.string.library_stats_listened,
                    formatDuration(stats.totalListenedMs),
                )
            }
}
}

@Composable
private fun StatRow(labelRes: Int, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = FontFamily.Monospace,
            ),
        )
    }
}

internal fun formatDuration(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000)
    val hours = totalSec / 3600
    val minutes = (totalSec % 3600) / 60
    val seconds = totalSec % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

internal fun formatSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe >= 1_000_000_000L -> "%.2f GB".format(safe / 1e9)
        safe >= 1_000_000L -> "%.1f MB".format(safe / 1e6)
        safe >= 1_000L -> "%.1f KB".format(safe / 1e3)
        else -> "$safe B"
    }
}

@Composable
private fun LayoutItem(
    labelRes: Int,
    value: LibraryLayout,
    current: LibraryLayout,
    onPick: (LibraryLayout) -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(labelRes)) },
        onClick = { onPick(value) },
        leadingIcon = {
            Icon(
                when (value) {
                    LibraryLayout.ROWS -> Icons.Filled.LibraryMusic
                    LibraryLayout.CARDS -> Icons.Filled.ViewModule
                    LibraryLayout.THUMBNAILS -> Icons.Filled.GridView
                },
                contentDescription = null,
            )
        },
        trailingIcon = {
            if (value == current) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
            }
        },
    )
}

/** Localized label for every sort order (shared by the sort/filter sheet). */
internal fun trackSortLabelRes(sort: TrackSort): Int = when (sort) {
    TrackSort.TITLE -> R.string.library_sort_title
    TrackSort.ARTIST -> R.string.library_sort_artist
    TrackSort.ALBUM -> R.string.library_sort_album
    TrackSort.YEAR -> R.string.sort_year
    TrackSort.DURATION -> R.string.sort_duration
    TrackSort.DATE_ADDED -> R.string.library_sort_date_added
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
    TrackSort.DATE_ADDED_TO_PLAYLIST -> R.string.sort_date_added_to_playlist
}

/**
 * Reference-player bottom sheets (overflow menu): sort by, my-music statistics,
 * refresh content, view settings. Identity colours only: silver text,
 * spare red for the selected radio / switch track, sharp top corners.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibrarySheet(
    title: String,
    onDismiss: () -> Unit,
    headerExtra: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = NavoraIdentity.LiveRed,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(
                            R.string.library_sheet_close,
                        ),
                    )
                }
            }
            headerExtra?.invoke()
            content()
            if (footer != null) {
                HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 10.dp))
                footer()
            }
        }
    }
}

/** Full-width pinned footer: cancel outlined, confirm filled. The old
 *  end-aligned text buttons landed bottom-left in RTL and read as
 *  lost; two equal buttons cannot be missed. */
@Composable
private fun SheetButtons(
    confirmText: String,
    confirmEnabled: Boolean = true,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.library_cancel))
        }
        Button(
            onClick = onConfirm,
            enabled = confirmEnabled,
            modifier = Modifier.weight(1f),
        ) {
            Text(confirmText)
        }
    }
}

@Composable
private fun SheetCloseButton(onDismiss: () -> Unit) {
    Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.library_sheet_close))
    }
}

/** Dense section label inside the sheets. */
@Composable
private fun SheetSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
    )
}

/** Dense checkbox row (44dp): custom box, no 48dp touch-target bloat. */
@Composable
private fun DenseCheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .height(44.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(22.dp)
                .border(
                    1.5.dp,
                    if (checked) {
                        NavoraIdentity.LiveRed
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                )
                .background(
                    if (checked) {
                        NavoraIdentity.LiveRed
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onError,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private data class SortSheetOption(
    val id: String,
    val labelRes: Int,
    /** Null = the tab's default sort. */
    val sort: TrackSort?,
    /** Section label resource; shown when it changes down the list. */
    val sectionRes: Int,
)

/**
 * Reference-player "Sort by" rows mapped onto the existing TrackSort chains.
 * "Last modified date" is real since Room v6 stored the file mtime.
 * Album vs
 * album/track (and the year/artist variants) share one chain each —
 * those chains already end in disc/track number.
 */
private val SORT_SHEET_OPTIONS = listOf(
    SortSheetOption(
        "default", R.string.library_sort_default, null,
        R.string.library_sort_section_main,
    ),
    SortSheetOption(
        "title", R.string.library_sort_title_option, TrackSort.TITLE,
        R.string.library_sort_section_main,
    ),
    SortSheetOption(
        "album", R.string.library_sort_album, TrackSort.ALBUM,
        R.string.library_sort_section_main,
    ),
    SortSheetOption(
        "album_track", R.string.library_sort_album_track, TrackSort.ALBUM,
        R.string.library_sort_section_main,
    ),
    SortSheetOption(
        "year_album", R.string.library_sort_year_album, TrackSort.YEAR,
        R.string.library_sort_section_main,
    ),
    SortSheetOption(
        "year_album_track", R.string.library_sort_year_album_track,
        TrackSort.YEAR, R.string.library_sort_section_main,
    ),
    SortSheetOption(
        "artist_year_album", R.string.library_sort_artist_year_album,
        TrackSort.ALBUM_ARTIST, R.string.library_sort_section_main,
    ),
    SortSheetOption(
        "artist_year_album_track",
        R.string.library_sort_artist_year_album_track,
        TrackSort.ALBUM_ARTIST, R.string.library_sort_section_main,
    ),
    SortSheetOption(
        "date_added", R.string.library_sort_date_added_option,
        TrackSort.DATE_ADDED, R.string.library_sort_section_dates,
    ),
    SortSheetOption(
        "play_date", R.string.library_sort_play_date, TrackSort.LAST_PLAYED,
        R.string.library_sort_section_dates,
    ),
    SortSheetOption(
        "play_count", R.string.library_sort_play_count_option,
        TrackSort.PLAY_COUNT, R.string.library_sort_section_dates,
    ),
    SortSheetOption(
        "date_modified", R.string.sort_date_modified,
        TrackSort.DATE_MODIFIED, R.string.library_sort_section_dates,
    ),
    SortSheetOption(
        "file_name", R.string.sort_file_name, TrackSort.FILE_NAME,
        R.string.library_sort_section_file,
    ),
    SortSheetOption(
        "folder_displayed", R.string.library_sort_folder_displayed,
        TrackSort.FOLDER, R.string.library_sort_section_file,
    ),
)

/**
 * Dense classic-style sort sheet: compact highlighted rows grouped in
 * sections, reverse toggle pinned above the scroll (always visible),
 * apply-on-tap — no sparse radio list, no confirm hunt. The sheet
 * stays open so reverse can be flipped against the live order;
 * Close (or swipe) dismisses.
 */
@Composable
fun SortSheet(
    currentSort: TrackSort,
    ascending: Boolean,
    defaultSort: TrackSort,
    lastChoiceId: String?,
    onDismiss: () -> Unit,
    onApply: (String, TrackSort, Boolean) -> Unit,
    onOpenAdvanced: () -> Unit,
) {
    fun resolved(option: SortSheetOption): TrackSort = option.sort ?: defaultSort
    var selectedId by remember {
        mutableStateOf(
            SORT_SHEET_OPTIONS.firstOrNull {
                it.id == lastChoiceId && resolved(it) == currentSort
            }?.id ?: SORT_SHEET_OPTIONS.firstOrNull {
                resolved(it) == currentSort
            }?.id ?: "default",
        )
    }
    var reverse by remember { mutableStateOf(!ascending) }
    fun apply(option: SortSheetOption, reversed: Boolean) {
        selectedId = option.id
        reverse = reversed
        onApply(option.id, resolved(option), !reversed)
    }
    LibrarySheet(
        title = stringResource(R.string.library_sort_by),
        onDismiss = onDismiss,
        headerExtra = {
            // Pinned: reverse is never below the fold again.
            DenseCheckRow(
                label = stringResource(R.string.library_sort_reverse),
                checked = reverse,
                onCheckedChange = { checked ->
                    val option = SORT_SHEET_OPTIONS
                        .first { it.id == selectedId }
                    apply(option, checked)
                },
            )
            HorizontalDivider()
        },
        footer = {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenAdvanced,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.library_sort_filter))
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.library_sheet_close))
                }
            }
        },
    ) {
        Column(
            Modifier.heightIn(max = 480.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            var lastSection = 0
            SORT_SHEET_OPTIONS.forEach { option ->
                if (option.sectionRes != lastSection) {
                    lastSection = option.sectionRes
                    SheetSectionLabel(stringResource(option.sectionRes))
                }
                NavoraChoiceRow(
                    label = stringResource(option.labelRes),
                    selected = selectedId == option.id,
                    onClick = { apply(option, reverse) },
                )
            }
        }
    }
}

/** Reference-player "My music" statistics sheet, wired to real track data. */
@Composable
private fun MyMusicStatsSheet(tracks: List<Track>, onDismiss: () -> Unit) {
    val stats = remember(tracks) { LibraryStatistics.of(tracks) }
    val lastPlayedMs = remember(tracks) {
        tracks.maxOfOrNull { it.lastPlayedAtMs } ?: 0L
    }
    val addedSec = remember(tracks) {
        tracks.map { it.dateAddedSec }.filter { it > 0 }.minOrNull() ?: 0L
    }
    LibrarySheet(
        title = stringResource(R.string.library_my_music),
        onDismiss = onDismiss,
    ) {
        StatSheetRow(
            R.string.library_stats_tracks,
            stats.trackCount.toString(),
        )
        StatSheetRow(R.string.library_stats_plays, stats.totalPlays.toString())
        StatSheetRow(
            R.string.library_stats_listened,
            "~" + formatDuration(stats.totalListenedMs),
        )
        if (lastPlayedMs > 0) {
            StatSheetRow(
                R.string.library_stats_last_played,
                formatDateTime(lastPlayedMs),
            )
        }
        if (addedSec > 0) {
            StatSheetRow(
                R.string.library_stats_added,
                formatDateTime(addedSec * 1000),
            )
        }
        // No "modified" row: Track stores no file mtime to report.
        Spacer(Modifier.height(12.dp))
        SheetCloseButton(onDismiss)
    }
}

@Composable
private fun StatSheetRow(labelRes: Int, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(labelRes) + ":",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontFamily = FontFamily.Monospace,
            ),
        )
    }
}

internal fun formatDateTime(ms: Long): String =
    SimpleDateFormat("yyyy.MM.dd HH:mm:ss", Locale.getDefault())
        .format(Date(ms))

/**
 * Reference-player "Refresh content": the rescan is one full MediaStore scan with a
 * diff upsert, so finding new files and reloading tags are the same real
 * operation; reloading artwork additionally clears the Coil cache first.
 */
@Composable
private fun RefreshSheet(
    enabled: Boolean,
    onDismiss: () -> Unit,
    onExecute: (reloadArtwork: Boolean) -> Unit,
) {
    var findNew by remember { mutableStateOf(true) }
    var reloadTags by remember { mutableStateOf(true) }
    var reloadArtwork by remember { mutableStateOf(true) }
    LibrarySheet(
        title = stringResource(R.string.library_refresh_content),
        onDismiss = onDismiss,
    ) {
        RefreshToggleRow(
            labelRes = R.string.library_refresh_find_new,
            checked = findNew,
            onCheckedChange = { findNew = it },
        )
        RefreshToggleRow(
            labelRes = R.string.library_refresh_reload_tags,
            checked = reloadTags,
            onCheckedChange = { reloadTags = it },
        )
        RefreshToggleRow(
            labelRes = R.string.library_refresh_reload_artwork,
            checked = reloadArtwork,
            onCheckedChange = { reloadArtwork = it },
        )
        Text(
            text = stringResource(R.string.library_refresh_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(Modifier.height(14.dp))
        SheetButtons(
            confirmText = stringResource(R.string.library_run),
            confirmEnabled = enabled && (findNew || reloadTags || reloadArtwork),
            onConfirm = { onExecute(reloadArtwork) },
            onCancel = onDismiss,
        )
    }
}

@Composable
private fun RefreshToggleRow(
    labelRes: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * Reference-player "View settings", dense and apply-on-tap: rows / card view /
 * thumbnails for the CURRENT tab, grouping checkbox, grid columns
 * stepper when a grid is active. Every tap applies and persists
 * immediately (per tab), so the sheet never hides a confirm step.
 */
@Composable
fun ViewSheet(
    layout: LibraryLayout,
    groupingEnabled: Boolean,
    gridColumns: Int,
    onDismiss: () -> Unit,
    onLayout: (LibraryLayout) -> Unit,
    onGrouping: (Boolean) -> Unit,
    onColumns: (Int) -> Unit,
) {
    LibrarySheet(
        title = stringResource(R.string.library_view_settings),
        onDismiss = onDismiss,
        footer = { SheetCloseButton(onDismiss) },
    ) {
        Column(
            Modifier.heightIn(max = 480.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            SheetSectionLabel(stringResource(R.string.library_layout))
            NavoraChoiceRow(
                label = stringResource(R.string.library_view_rows),
                selected = layout == LibraryLayout.ROWS,
                onClick = { onLayout(LibraryLayout.ROWS) },
            )
            NavoraChoiceRow(
                label = stringResource(R.string.library_view_cards),
                selected = layout == LibraryLayout.CARDS,
                onClick = { onLayout(LibraryLayout.CARDS) },
            )
            NavoraChoiceRow(
                label = stringResource(R.string.library_layout_thumbnails),
                selected = layout == LibraryLayout.THUMBNAILS,
                onClick = { onLayout(LibraryLayout.THUMBNAILS) },
            )
            if (layout != LibraryLayout.ROWS) {
                Row(
                    Modifier.fillMaxWidth().height(48.dp)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.library_view_columns),
                        fontSize = 15.sp,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { onColumns(gridColumns - 1) },
                        enabled = gridColumns > 2,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            Icons.Filled.Remove,
                            contentDescription = stringResource(
                                R.string.library_columns_decrease,
                            ),
                        )
                    }
                    Text(
                        text = gridColumns.toString(),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(28.dp),
                    )
                    IconButton(
                        onClick = { onColumns(gridColumns + 1) },
                        enabled = gridColumns < 6,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = stringResource(
                                R.string.library_columns_increase,
                            ),
                        )
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            DenseCheckRow(
                label = stringResource(R.string.library_view_grouping),
                checked = groupingEnabled,
                onCheckedChange = onGrouping,
            )
        }
    }
}

/**
 * Dense sort + filter sheet for the current view: every [TrackSort] with
 * direction, then the [TrackFilter] arms (favorites, rating, played,
 * cover, genre, format, duration/year ranges, folder). Edits are a draft
 * until Apply; Clear resets the filter immediately and in the draft.
 */
@Composable
private fun SortFilterDialog(
    state: LibraryUiState,
    onDismiss: () -> Unit,
    onApply: (TrackSort, Boolean, TrackFilter) -> Unit,
    onClearFilter: () -> Unit,
) {
    var draftSort by remember { mutableStateOf(state.sort) }
    var draftAscending by remember { mutableStateOf(state.sortAscending) }
    var draft by remember { mutableStateOf(state.filter) }
    var minMinutes by remember {
        mutableStateOf(
            if (state.filter.minDurationMs > 0) {
                (state.filter.minDurationMs / 60_000).toString()
            } else {
                ""
            },
        )
    }
    var maxMinutes by remember {
        mutableStateOf(
            if (state.filter.maxDurationMs > 0) {
                (state.filter.maxDurationMs / 60_000).toString()
            } else {
                ""
            },
        )
    }
    var yearFrom by remember {
        mutableStateOf(
            if (state.filter.yearFrom > 0) state.filter.yearFrom.toString() else "",
        )
    }
    var yearTo by remember {
        mutableStateOf(
            if (state.filter.yearTo > 0) state.filter.yearTo.toString() else "",
        )
    }
    fun draftFilter(): TrackFilter = draft.copy(
        minDurationMs = (minMinutes.toLongOrNull() ?: 0L).coerceAtLeast(0L) * 60_000,
        maxDurationMs = (maxMinutes.toLongOrNull() ?: 0L).coerceAtLeast(0L) * 60_000,
        yearFrom = yearFrom.toIntOrNull() ?: 0,
        yearTo = yearTo.toIntOrNull() ?: 0,
    ).sanitized()

    LibrarySheet(
        title = stringResource(R.string.library_sort_filter),
        onDismiss = onDismiss,
        headerExtra = {
            Text(
                text = stringResource(
                    R.string.library_filter_active,
                    state.filteredCount,
                    state.totalCount,
                ),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
        },
        footer = {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        draft = TrackFilter.EMPTY
                        minMinutes = ""
                        maxMinutes = ""
                        yearFrom = ""
                        yearTo = ""
                        onClearFilter()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.library_filter_clear))
                }
                Button(
                    onClick = {
                        onApply(draftSort, draftAscending, draftFilter())
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.library_filter_apply))
                }
            }
        },
    ) {
        Column(
            Modifier
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = stringResource(R.string.library_sort),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = draftAscending,
                    onClick = { draftAscending = true },
                    label = { Text(stringResource(R.string.sort_ascending)) },
                )
                FilterChip(
                    selected = !draftAscending,
                    onClick = { draftAscending = false },
                    label = { Text(stringResource(R.string.sort_descending)) },
                )
            }
            TrackSort.entries.filter { it != TrackSort.DATE_ADDED_TO_PLAYLIST }
                .forEach { sort ->
                    NavoraChoiceRow(
                        label = stringResource(trackSortLabelRes(sort)),
                        selected = sort == draftSort,
                        onClick = { draftSort = sort },
                    )
                }
            HorizontalDivider(Modifier.padding(vertical = 10.dp))
            Text(
                text = stringResource(R.string.library_filter),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = draft.favoritesOnly,
                    onClick = {
                        draft = draft.copy(favoritesOnly = !draft.favoritesOnly)
                    },
                    label = {
                        Text(stringResource(R.string.library_filter_favorites))
                    },
                )
                PlayedState.entries.forEach { played ->
                    FilterChip(
                        selected = draft.playedState == played,
                        onClick = { draft = draft.copy(playedState = played) },
                        label = {
                            Text(
                                stringResource(
                                    when (played) {
                                        PlayedState.ANY ->
                                            R.string.library_filter_played_any
                                        PlayedState.PLAYED ->
                                            R.string.library_filter_played
                                        PlayedState.UNPLAYED ->
                                            R.string.library_filter_unplayed
                                    },
                                ),
                            )
                        },
                    )
                }
            }
            Text(
                text = stringResource(R.string.library_filter_min_rating),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                (0..5).forEach { rating ->
                    FilterChip(
                        selected = draft.minRating == rating,
                        onClick = { draft = draft.copy(minRating = rating) },
                        label = {
                            Text(
                                if (rating == 0) {
                                    stringResource(
                                        R.string.library_filter_rating_any,
                                    )
                                } else {
                                    stringResource(
                                        R.string.library_filter_rating_at_least,
                                        rating,
                                    )
                                },
                            )
                        },
                    )
                }
            }
            Text(
                text = stringResource(R.string.library_filter_cover),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf<Boolean?>(null, true, false).forEach { cover ->
                    FilterChip(
                        selected = draft.hasCover == cover,
                        onClick = { draft = draft.copy(hasCover = cover) },
                        label = {
                            Text(
                                stringResource(
                                    when (cover) {
                                        null -> R.string.library_filter_cover_any
                                        true -> R.string.library_filter_cover_with
                                        false ->
                                            R.string.library_filter_cover_without
                                    },
                                ),
                            )
                        },
                    )
                }
            }
            if (state.availableGenres.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.sort_genre),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.availableGenres.forEach { genre ->
                        val selected = draft.genres.any {
                            it.equals(genre, ignoreCase = true)
                        }
                        FilterChip(
                            selected = selected,
                            onClick = {
                                draft = draft.copy(
                                    genres = if (selected) {
                                        draft.genres.filterNot {
                                            it.equals(genre, ignoreCase = true)
                                        }.toSet()
                                    } else {
                                        draft.genres + genre
                                    },
                                )
                            },
                            label = { Text(genre, maxLines = 1) },
                        )
                    }
                }
            }
            if (state.availableFormats.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.library_filter_format),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.availableFormats.forEach { format ->
                        val selected = format in draft.formats
                        FilterChip(
                            selected = selected,
                            onClick = {
                                draft = draft.copy(
                                    formats = if (selected) {
                                        draft.formats - format
                                    } else {
                                        draft.formats + format
                                    },
                                )
                            },
                            label = {
                                Text(
                                    format.uppercase(Locale.ROOT),
                                    maxLines = 1,
                                )
                            },
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = minMinutes,
                    onValueChange = { value ->
                        minMinutes = value.filter { it.isDigit() }.take(5)
                    },
                    label = {
                        Text(stringResource(R.string.library_filter_duration_min))
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = maxMinutes,
                    onValueChange = { value ->
                        maxMinutes = value.filter { it.isDigit() }.take(5)
                    },
                    label = {
                        Text(stringResource(R.string.library_filter_duration_max))
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = yearFrom,
                    onValueChange = { value ->
                        yearFrom = value.filter { it.isDigit() }.take(4)
                    },
                    label = {
                        Text(stringResource(R.string.library_filter_year_from))
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = yearTo,
                    onValueChange = { value ->
                        yearTo = value.filter { it.isDigit() }.take(4)
                    },
                    label = {
                        Text(stringResource(R.string.library_filter_year_to))
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            OutlinedTextField(
                value = draft.folderContains,
                onValueChange = { value ->
                    draft = draft.copy(folderContains = value.take(256))
                },
                label = {
                    Text(stringResource(R.string.library_filter_folder))
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun TrackList(
    tracks: List<Track>,
    currentTrackId: Long?,
    controller: PlaybackController,
    viewModel: LibraryViewModel,
    onAddToPlaylist: (List<Track>) -> Unit,
    trackActions: TrackActionCallbacks? = null,
    onTrackPlayed: () -> Unit = {},
    /** Songs/Favorites header: play-all / shuffle / enqueue (group detail
     *  already has its own header row, so it turns this off). */
    showHeaderActions: Boolean = true,
    /** Shell "select" action counter; a bump enters multi-select. */
    selectRequest: Int = 0,
    sectionLabel: ((Track) -> String)? = null,
    onGoTo: (GoToTarget) -> Unit = {},
    /** Selection-header home: exit selection, library root (host). */
    onHome: () -> Unit = {},
    /** Shell bridge; null = this list renders its own header/bar. */
    selectionToolbar: SelectionToolbarState? = null,
    onSelectionActiveChanged: (Boolean) -> Unit = {},
    /** Per-tab layout: cards/thumbnails render a cover grid here. */
    layout: LibraryLayout = LibraryLayout.ROWS,
    gridColumns: Int = 3,
) {
    fun playAt(index: Int) {
        val track = tracks.getOrNull(index) ?: return
        if (track.id == currentTrackId) {
            // Tapping the current track toggles instead of restarting it.
            controller.togglePlayPause()
        } else {
            controller.playQueue(tracks, index)
        }
        onTrackPlayed()
    }
    var modeName by rememberSaveable { mutableStateOf(TrackListMode.NORMAL.name) }
    val mode = TrackListMode.entries.firstOrNull { it.name == modeName }
        ?: TrackListMode.NORMAL
    fun setMode(value: TrackListMode) {
        modeName = value.name
    }
    val selection = remember { TrackSelection() }
    // Only a bump after this list first composed counts: a stale counter
    // must not drop a freshly opened list straight into selection.
    val initialSelectRequest = remember { selectRequest }
    LaunchedEffect(selectRequest) {
        if (selectRequest > initialSelectRequest) {
            setMode(TrackListMode.SELECTION)
        }
    }
    val selecting = mode == TrackListMode.SELECTION
    fun exitSelection() {
        selection.clear()
        setMode(TrackListMode.NORMAL)
    }
    // Live summary over the selected occurrences (duplicates kept).
    val selectedTracks = if (selecting) {
        selection.selectedTracks(tracks)
    } else {
        emptyList()
    }
    val selectedDurationMs = selectedTracks.sumOf { it.durationMs }
    val selectedSizeBytes = selectedTracks.sumOf { it.sizeBytes }
    /**
     * Batch actions for the selection overflow, all through the
     * existing single-track callbacks with the whole selection.
     * One-shot sends (queue/playlist/share/copy/move/bookmark/delete)
     * exit selection like the old bar did; favorite/rating stay in
     * selection so the header summary remains visible while applying.
     * Play/file-info/ringtone/go-to are single-track only: absent.
     */
    fun batchActions(): TrackMenuActions {
        val selected = selection.selectedTracks(tracks)
        return TrackMenuActions(
            addBookmark = trackActions?.let { actions ->
                { actions.onAddBookmark(selected); exitSelection() }
            },
            addToQueue = {
                controller.addAllToQueue(selected); exitSelection()
            },
            insertAfterPlaying = {
                controller.playNextAll(selected); exitSelection()
            },
            queueManager = trackActions?.let { actions ->
                { exitSelection(); actions.onOpenQueue() }
            },
            addToQueueBeginning = {
                controller.addToQueueBeginning(selected); exitSelection()
            },
            removeFromQueue = {
                val ids = selected.map { it.id }.toSet()
                val queue = controller.state.value.queue
                queue.indices.reversed()
                    .filter { queue[it].id in ids }
                    .forEach { controller.removeFromQueue(it) }
                exitSelection()
            },
            share = trackActions?.let { actions ->
                { actions.onShare(selected); exitSelection() }
            },
            copyTo = trackActions?.let { actions ->
                { actions.onCopyTo(selected); exitSelection() }
            },
            moveTo = trackActions?.let { actions ->
                { actions.onMoveTo(selected); exitSelection() }
            },
            sendToPlaylists = {
                onAddToPlaylist(selected); exitSelection()
            },
            removeFromDevice = trackActions?.let { actions ->
                { actions.onRemoveFromDevice(selected); exitSelection() }
            },
            toggleFavorite = {
                // Favorite the whole batch, or unfavorite it when it
                // already is all-favorite; only tracks that change
                // are toggled (mixed batches never invert).
                val target = selected.any { !it.isFavorite }
                selected.filter { it.isFavorite != target }
                    .forEach {
                        viewModel.toggleFavorite(it)
                        controller.onTrackFavoriteChanged(it.id, target)
                    }
            },
            isFavorite = selected.isNotEmpty() && selected.all { it.isFavorite },
            rating = selected.map { it.rating }.distinct()
                .singleOrNull() ?: 0,
            onSetRating = { stars ->
                selected.forEach { track ->
                    viewModel.setRating(track, stars)
                    controller.onTrackRated(track.id, stars)
                }
            },
        )
    }
    // Publish to the shell bridge (header + bottom toolbar swap) and
    // report the mode up so page headers hide. Back exits selection
    // first via ProfessionalTrackList's BackHandler.
    LaunchedEffect(selecting) { onSelectionActiveChanged(selecting) }
    SideEffect {
        if (selectionToolbar != null) {
            if (selecting) {
                selectionToolbar.publish(
                    count = selection.count,
                    totalCount = tracks.size,
                    durationMs = selectedDurationMs,
                    sizeBytes = selectedSizeBytes,
                    onExit = { exitSelection() },
                    onHome = { exitSelection(); onHome() },
                    onSelectAll = {
                        selection.selectAll(tracks.map { it.id })
                    },
                    onInvert = { selection.invert(tracks.map { it.id }) },
                    onAddToQueue = {
                        controller.addAllToQueue(
                            selection.selectedTracks(tracks),
                        )
                        exitSelection()
                    },
                    onSendToPlaylists = {
                        onAddToPlaylist(selection.selectedTracks(tracks))
                        exitSelection()
                    },
                    batchActionsProvider = { batchActions() },
                )
            } else {
                selectionToolbar.clear()
            }
        }
    }
    DisposableEffect(selectionToolbar) {
        onDispose {
            selectionToolbar?.clear()
            onSelectionActiveChanged(false)
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selecting && selectionToolbar == null) {
                SelectionHeader(
                    count = selection.count,
                    durationMs = selectedDurationMs,
                    sizeBytes = selectedSizeBytes,
                    onExit = { exitSelection() },
                    onHome = { exitSelection(); onHome() },
                )
            }
            if (mode == TrackListMode.NORMAL) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showHeaderActions) {
                        IconButton(
                            onClick = {
                                if (tracks.isNotEmpty()) {
                                    controller.playQueue(tracks, 0)
                                    onTrackPlayed()
                                }
                            },
                            enabled = tracks.isNotEmpty(),
                        ) {
                            Icon(
                                Icons.Filled.PlayArrow,
                                contentDescription = stringResource(
                                    R.string.library_play_all,
                                ),
                            )
                        }
                        IconButton(
                            onClick = {
                                if (tracks.isNotEmpty()) {
                                    controller.playQueue(tracks, 0, 0L, shuffle = true)
                                    onTrackPlayed()
                                }
                            },
                            enabled = tracks.isNotEmpty(),
                        ) {
                            Icon(
                                Icons.Filled.Shuffle,
                                contentDescription = stringResource(
                                    R.string.library_play_shuffled,
                                ),
                            )
                        }
                        IconButton(
                            onClick = { controller.addAllToQueue(tracks) },
                            enabled = tracks.isNotEmpty(),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = stringResource(
                                    R.string.library_add_to_queue,
                                ),
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { setMode(TrackListMode.SELECTION) }) {
                        Icon(
                            Icons.Filled.CheckBox,
                            contentDescription = stringResource(
                                io.github.asterlywin.navora.core.ui.R.string.selection_mode,
                            ),
                        )
                    }
                }
            }
            val isPlaying by remember(controller) {
                controller.state.map { it.isPlaying }.distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = false)
            ProfessionalTrackList(
                tracks = tracks,
                currentTrackId = currentTrackId,
                isPlaying = isPlaying,
                mode = mode,
                selection = selection,
                onModeChange = { setMode(it) },
                onPlay = { index -> playAt(index) },
                sectionLabel = sectionLabel,
                menuActions = { selected ->
                    val track = selected.first()
                    TrackMenuActions(
                        play = {
                            val index = tracks.indexOfFirst { it.id == track.id }
                            if (index >= 0) playAt(index)
                        },
                        fileInfo = trackActions?.let { { it.onFileInfo(track) } },
                        addBookmark = trackActions?.let { { it.onAddBookmark(selected) } },
                        addToQueue = { controller.addAllToQueue(selected) },
                        insertAfterPlaying = { controller.playNextAll(selected) },
                        queueManager = trackActions?.let { { it.onOpenQueue() } },
                        addToQueueBeginning = { controller.addToQueueBeginning(selected) },
                        removeFromQueue = {
                            val queue = controller.state.value.queue
                            queue.indices.reversed()
                                .filter { queue[it].id == track.id }
                                .forEach { controller.removeFromQueue(it) }
                        },
                        clearQueue = { controller.clearQueue() },
                        share = trackActions?.let { { it.onShare(selected) } },
                        copyTo = trackActions?.let { { it.onCopyTo(selected) } },
                        moveTo = trackActions?.let { { it.onMoveTo(selected) } },
                        sendToPlaylists = { onAddToPlaylist(selected) },
                        setRingtone = trackActions?.let { { it.onSetRingtone(track) } },
                        removeFromDevice = trackActions?.let {
                            { it.onRemoveFromDevice(selected) }
                        },
                        toggleFavorite = {
                            viewModel.toggleFavorite(track)
                            controller.onTrackFavoriteChanged(
                                track.id, !track.isFavorite,
                            )
                        },
                        isFavorite = track.isFavorite,
                        rating = track.rating,
                        onSetRating = { stars ->
                            viewModel.setRating(track, stars)
                            controller.onTrackRated(track.id, stars)
                        },
                        goToAlbum = goToAlbumTarget(track)?.let { target -> { onGoTo(target) } },
                        goToArtist = goToArtistTarget(track)?.let { target -> { onGoTo(target) } },
                    )
                },
                menuActionsAt = { index, selected ->
                    val track = selected.first()
                    TrackMenuActions(
                        play = { playAt(index) },
                        fileInfo = trackActions?.let { { it.onFileInfo(track) } },
                        addBookmark = trackActions?.let { { it.onAddBookmark(selected) } },
                        addToQueue = { controller.addAllToQueue(selected) },
                        insertAfterPlaying = { controller.playNextAll(selected) },
                        queueManager = trackActions?.let { { it.onOpenQueue() } },
                        addToQueueBeginning = { controller.addToQueueBeginning(selected) },
                        removeFromQueue = {
                            val queue = controller.state.value.queue
                            queue.indices.reversed()
                                .filter { queue[it].id == track.id }
                                .forEach { controller.removeFromQueue(it) }
                        },
                        clearQueue = { controller.clearQueue() },
                        share = trackActions?.let { { it.onShare(selected) } },
                        copyTo = trackActions?.let { { it.onCopyTo(selected) } },
                        moveTo = trackActions?.let { { it.onMoveTo(selected) } },
                        sendToPlaylists = { onAddToPlaylist(selected) },
                        setRingtone = trackActions?.let { { it.onSetRingtone(track) } },
                        removeFromDevice = trackActions?.let {
                            { it.onRemoveFromDevice(selected) }
                        },
                        toggleFavorite = {
                            viewModel.toggleFavorite(track)
                            controller.onTrackFavoriteChanged(
                                track.id, !track.isFavorite,
                            )
                        },
                        isFavorite = track.isFavorite,
                        rating = track.rating,
                        onSetRating = { stars ->
                            viewModel.setRating(track, stars)
                            controller.onTrackRated(track.id, stars)
                        },
                        goToAlbum = goToAlbumTarget(track)?.let { target -> { onGoTo(target) } },
                        goToArtist = goToArtistTarget(track)?.let { target -> { onGoTo(target) } },
                    )
                },
                layout = layout,
                gridColumns = gridColumns,
                modifier = Modifier.weight(1f),
            )
        }
        if (selecting && selectionToolbar == null) {
            SelectionActionBar(
                count = selection.count,
                totalCount = tracks.size,
                onClose = { exitSelection() },
                onSelectAll = { selection.selectAll(tracks.map { it.id }) },
                onInvert = { selection.invert(tracks.map { it.id }) },
                onAddToQueue = {
                    controller.addAllToQueue(selection.selectedTracks(tracks))
                    exitSelection()
                },
                onSendToPlaylists = {
                    onAddToPlaylist(selection.selectedTracks(tracks))
                    exitSelection()
                },
                batchActions = batchActions(),
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun EmptyLibrary(
    searching: Boolean,
    favorites: Boolean = false,
    subView: Boolean = false,
    textRes: Int? = null,
) {
    // Scrollable root: pull-to-refresh must engage on the empty state too.
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize()) {
        item {
    Box(
        Modifier.fillParentMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        ShadowShards(Modifier.fillMaxSize())
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            MaskDiscEmblem(Modifier.size(88.dp))
            Spacer(Modifier.size(12.dp))
            Text(
                text = stringResource(
                    textRes ?: when {
                        favorites -> R.string.library_empty_favorites
                        searching -> R.string.library_empty_search
                        subView -> R.string.library_empty_subview
                        else -> R.string.library_empty
                    },
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
        }
    }
}
