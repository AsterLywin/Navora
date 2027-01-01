package io.github.asterlywin.navora.feature.library

import android.app.Activity
import android.util.Log
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import io.github.asterlywin.navora.core.domain.LibraryStatistics
import io.github.asterlywin.navora.core.domain.LibrarySubViews
import io.github.asterlywin.navora.core.domain.LibraryStats
import io.github.asterlywin.navora.core.domain.TrackSubView
import io.github.asterlywin.navora.core.model.GoToTarget
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.ui.Artwork
import io.github.asterlywin.navora.core.ui.clearArtworkCache
import io.github.asterlywin.navora.core.ui.LocalLayoutSkinSpec
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.NavoraPullToRefresh
import io.github.asterlywin.navora.core.ui.SelectionToolbarState
import io.github.asterlywin.navora.core.ui.TrackActionCallbacks
import io.github.asterlywin.navora.player.api.PlaybackController
import java.util.Locale

/** One library group (album/artist/genre/year/folder) in any layout. */
internal data class GroupItem(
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
    var sortSheetChoice by rememberSaveable(key = "navora.library.LibraryScreen.sortSheetChoice") { mutableStateOf<String?>(null) }
    // Search field is collapsed (the reference player keeps search in the bottom toolbar);
    // it expands on the shell "search" action or while a query is present.
    var searchExpanded by rememberSaveable(key = "navora.library.LibraryScreen.searchExpanded") { mutableStateOf(false) }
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
    var songsListOpen by rememberSaveable(key = "navora.library.LibraryScreen.songsListOpen") { mutableStateOf(false) }
    var detailIsFolder by rememberSaveable(key = "navora.library.LibraryScreen.detailIsFolder") { mutableStateOf(false) }
    var detailTitle by rememberSaveable(key = "navora.library.LibraryScreen.detailTitle") { mutableStateOf<String?>(null) }
    var detailSubtitle by rememberSaveable(key = "navora.library.LibraryScreen.detailSubtitle") { mutableStateOf("") }
    var detailArtwork by rememberSaveable(key = "navora.library.LibraryScreen.detailArtwork") { mutableStateOf<String?>(null) }
    var detailIds by rememberSaveable(key = "navora.library.LibraryScreen.detailIds") { mutableStateOf<List<Long>>(emptyList()) }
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
                    saveableKey = "navora.library.trackList.detail",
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
                                    saveableKey = "navora.library.trackList.songs",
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
                        saveableKey = "navora.library.trackList.favorites",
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
