package io.github.asterlywin.navora.feature.library

import android.app.Activity
import android.util.Log
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.TheaterComedy
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import io.github.asterlywin.navora.core.domain.LibraryStatistics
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
import io.github.asterlywin.navora.core.ui.MaskDiscEmblem
import io.github.asterlywin.navora.core.ui.NavoraChoiceRow
import io.github.asterlywin.navora.core.ui.NavoraDialog
import io.github.asterlywin.navora.core.ui.NavoraPullToRefresh
import io.github.asterlywin.navora.core.ui.ProfessionalTrackList
import io.github.asterlywin.navora.core.ui.SelectionActionBar
import io.github.asterlywin.navora.core.ui.ShadowShards
import io.github.asterlywin.navora.core.ui.TrackActionCallbacks
import io.github.asterlywin.navora.core.ui.TrackListMode
import io.github.asterlywin.navora.core.ui.TrackMenuActions
import io.github.asterlywin.navora.core.ui.TrackSelection
import io.github.asterlywin.navora.player.api.PlaybackController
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
    var layoutMenuOpen by remember { mutableStateOf(false) }
    var statsOpen by remember { mutableStateOf(false) }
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
        detailSubtitle = group.subtitle
        detailArtwork = group.artworkUri
        detailIds = group.trackIds
    }
    fun tracksOf(group: GroupItem): List<Track> {
        val byId = state.allTracks.associateBy { it.id }
        return group.trackIds.mapNotNull { byId[it] }
    }
    /**
     * Land on a track's album/artist (AIMP go-to): open the group detail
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

    if (statsOpen) {
        StatisticsDialog(
            title = stringResource(R.string.library_statistics),
            stats = state.stats,
            onDismiss = { statsOpen = false },
        )
    }
    groupStats?.let { (title, stats) ->
        StatisticsDialog(title = title, stats = stats, onDismiss = { groupStats = null })
    }

    Column(modifier.fillMaxSize()) {
        if (detailTitle != null) {
            BackHandler { detailTitle = null }
            // Group summary header (audit: 100dp summary, 86.7dp cover).
            Row(
                Modifier.fillMaxWidth().height(100.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { detailTitle = null }) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.library_back),
                    )
                }
                Artwork(detailArtwork, null, Modifier.size(86.7.dp), requestSizePx = 256)
                Spacer(Modifier.width(10.dp))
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
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val groupStat = remember(detailTracks) {
                        LibraryStatistics.of(detailTracks)
                    }
                    Text(
                        text = pluralStringResource(
                            R.plurals.library_track_count,
                            groupStat.trackCount,
                            groupStat.trackCount,
                        ) + " • " + formatDuration(groupStat.totalDurationMs),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {
                    playAll(detailTracks)
                }) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.library_play_all),
                    )
                }
                IconButton(onClick = { playShuffled(detailTracks) }) {
                    Icon(
                        Icons.Filled.Shuffle,
                        contentDescription = stringResource(R.string.library_play_shuffled),
                    )
                }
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
                    onGoTo = { openGoTo(it) },
                )
            }
            }
            return@Column
        }

        // Compact header: title + live counts/stats (audit page menu Statistics).
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.library_title),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                )
                Text(
                    text = stringResource(
                        R.string.library_stats_line,
                        state.stats.trackCount,
                        state.stats.albumCount,
                        state.stats.artistCount,
                        formatDuration(state.stats.totalDurationMs),
                    ),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box {
                IconButton(onClick = { layoutMenuOpen = true }) {
                    Icon(
                        Icons.Filled.GridView,
                        contentDescription = stringResource(R.string.library_layout),
                    )
                }
                DropdownMenu(
                    expanded = layoutMenuOpen,
                    onDismissRequest = { layoutMenuOpen = false },
                ) {
                    LayoutItem(R.string.library_layout_rows, LibraryLayout.ROWS, state.layout) {
                        viewModel.setLayout(it); layoutMenuOpen = false
                    }
                    LayoutItem(R.string.library_layout_cards, LibraryLayout.CARDS, state.layout) {
                        viewModel.setLayout(it); layoutMenuOpen = false
                    }
                    LayoutItem(
                        R.string.library_layout_thumbnails,
                        LibraryLayout.THUMBNAILS,
                        state.layout,
                    ) {
                        viewModel.setLayout(it); layoutMenuOpen = false
                    }
                    if (state.layout != LibraryLayout.ROWS) {
                        HorizontalDivider()
                        (2..6).forEach { columns ->
                            DropdownMenuItem(
                                text = {
                                    Text(stringResource(R.string.library_grid_columns, columns))
                                },
                                onClick = {
                                    viewModel.setGridColumns(columns)
                                    layoutMenuOpen = false
                                },
                                trailingIcon = {
                                    if (columns == state.gridColumns) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                    }
                                },
                            )
                        }
                    }
                }
            }
            IconButton(onClick = { missingFilesOpen = true }) {
                Icon(
                    Icons.Filled.SearchOff,
                    contentDescription = stringResource(R.string.missing_title),
                )
            }
            IconButton(onClick = { statsOpen = true }) {
                Icon(
                    Icons.Filled.BarChart,
                    contentDescription = stringResource(R.string.library_statistics),
                )
            }
        }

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
                                contentDescription = stringResource(R.string.library_clear_search),
                            )
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = {
                runCatching {
                    voiceLauncher.launch(
                        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(
                                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                            )
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                            putExtra(RecognizerIntent.EXTRA_PROMPT, voicePrompt)
                        },
                    )
                }.onFailure { Log.e("LibraryScreen", "Voice search launch failed", it) }
            }) {
                Icon(
                    Icons.Filled.Mic,
                    contentDescription = stringResource(R.string.library_voice_search),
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
        }

        if (state.filter.isActive) {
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

        PrimaryScrollableTabRow(selectedTabIndex = state.tab.ordinal, edgePadding = 8.dp) {
            Tab(
                selected = state.tab == LibraryTab.SONGS,
                onClick = { viewModel.setTab(LibraryTab.SONGS) },
                text = { Text(stringResource(R.string.library_tab_songs)) },
                icon = { Icon(Icons.Filled.LibraryMusic, contentDescription = null) },
            )
            Tab(
                selected = state.tab == LibraryTab.ALBUMS,
                onClick = { viewModel.setTab(LibraryTab.ALBUMS) },
                text = { Text(stringResource(R.string.library_tab_albums)) },
                icon = { Icon(Icons.Filled.Album, contentDescription = null) },
            )
            Tab(
                selected = state.tab == LibraryTab.ARTISTS,
                onClick = { viewModel.setTab(LibraryTab.ARTISTS) },
                text = { Text(stringResource(R.string.library_tab_artists)) },
                icon = { Icon(Icons.Filled.Person, contentDescription = null) },
            )
            Tab(
                selected = state.tab == LibraryTab.GENRES,
                onClick = { viewModel.setTab(LibraryTab.GENRES) },
                text = { Text(stringResource(R.string.tab_genres)) },
                icon = { Icon(Icons.Filled.TheaterComedy, contentDescription = null) },
            )
            Tab(
                selected = state.tab == LibraryTab.YEARS,
                onClick = { viewModel.setTab(LibraryTab.YEARS) },
                text = { Text(stringResource(R.string.tab_years)) },
                icon = { Icon(Icons.Filled.CalendarMonth, contentDescription = null) },
            )
            Tab(
                selected = state.tab == LibraryTab.FOLDERS,
                onClick = { viewModel.setTab(LibraryTab.FOLDERS) },
                text = { Text(stringResource(R.string.tab_folders)) },
                icon = { Icon(Icons.Filled.Folder, contentDescription = null) },
            )
            Tab(
                selected = state.tab == LibraryTab.FAVORITES,
                onClick = { viewModel.setTab(LibraryTab.FAVORITES) },
                text = { Text(stringResource(R.string.library_tab_favorites)) },
                icon = { Icon(Icons.Filled.Favorite, contentDescription = null) },
            )
        }

        if (state.tab == LibraryTab.SONGS) {
            // Tracks sub-views (audit §3-6) with live counts.
            Row(
                Modifier.fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TrackSubView.entries.forEach { view ->
                    FilterChip(
                        selected = state.subView == view,
                        onClick = { viewModel.setSubView(view) },
                        label = {
                            Text(
                                stringResource(subViewLabel(view)) +
                                    " · " + (state.subViewCounts[view] ?: 0),
                                maxLines = 1,
                            )
                        },
                    )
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
        when (state.tab) {
            LibraryTab.SONGS -> {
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
                        sectionLabel = sectionLabelFor(state.sort, state.subView),
                        onGoTo = { openGoTo(it) },
                    )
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
                        sectionLabel = sectionLabelFor(state.sort, TrackSubView.ALL),
                        onGoTo = { openGoTo(it) },
                    )
                }
            }
            LibraryTab.ALBUMS -> GroupList(
                groups = state.albums.map { album ->
                    GroupItem(
                        key = "album:${album.title}|${album.artist}",
                        title = album.title,
                        subtitle = listOf(
                            album.artist,
                            if (album.year > 0) album.year.toString() else "",
                            pluralStringResource(
                                R.plurals.library_track_count,
                                album.trackCount,
                                album.trackCount,
                            ),
                        ).filter { it.isNotBlank() }.joinToString(" • "),
                        artworkUri = album.artworkUri,
                        trackIds = album.trackIds,
                    )
                },
                layout = state.layout,
                columns = state.gridColumns,
                actions = groupActions,
                emptyTextRes = if (state.query.isNotEmpty()) {
                    R.string.library_empty_search
                } else {
                    R.string.library_empty_albums
                },
            )
            LibraryTab.ARTISTS -> GroupList(
                groups = state.artists.map { artist ->
                    GroupItem(
                        key = "artist:${artist.name}",
                        title = artist.name,
                        subtitle = pluralStringResource(
                            R.plurals.library_track_count,
                            artist.trackCount,
                            artist.trackCount,
                        ),
                        artworkUri = artistArtwork[artist.name],
                        trackIds = artist.trackIds,
                        icon = Icons.Filled.Person,
                    )
                },
                layout = state.layout,
                columns = state.gridColumns,
                actions = groupActions,
                emptyTextRes = if (state.query.isNotEmpty()) {
                    R.string.library_empty_search
                } else {
                    R.string.library_empty_artists
                },
            )
            LibraryTab.GENRES -> GroupList(
                groups = state.genres.map { genre ->
                    GroupItem(
                        key = "genre:${genre.name}",
                        title = genre.name.ifBlank {
                            stringResource(R.string.unknown_genre)
                        },
                        subtitle = pluralStringResource(
                            R.plurals.library_track_count,
                            genre.trackCount,
                            genre.trackCount,
                        ),
                        artworkUri = genre.artworkUri,
                        trackIds = genre.trackIds,
                        icon = Icons.Filled.TheaterComedy,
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
                        subtitle = pluralStringResource(
                            R.plurals.library_track_count,
                            yearGroup.trackCount,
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
                        title = folder.path.ifBlank {
                            stringResource(R.string.root_folder)
                        },
                        subtitle = listOf(
                            if (pinned) stringResource(R.string.library_pinned) else "",
                            pluralStringResource(
                                R.plurals.library_track_count,
                                folder.trackCount,
                                folder.trackCount,
                            ),
                        ).filter { it.isNotBlank() }.joinToString(" • "),
                        artworkUri = folder.artworkUri,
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

private fun subViewLabel(view: TrackSubView): Int = when (view) {
    TrackSubView.ALL -> R.string.library_subview_all
    TrackSubView.NEW -> R.string.library_subview_new
    TrackSubView.NOT_PLAYED -> R.string.library_subview_not_played
    TrackSubView.RECENTLY_PLAYED -> R.string.library_subview_recent
    TrackSubView.FORGOTTEN -> R.string.library_subview_forgotten
    TrackSubView.TOP_100 -> R.string.library_subview_top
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
    when (layout) {
        LibraryLayout.ROWS -> androidx.compose.foundation.lazy.LazyColumn(
            Modifier.fillMaxSize(),
        ) {
            listItems(groups, key = { it.key }) { group ->
                GroupRow(group, actions)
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
                contentPadding = PaddingValues(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(groups, key = { it.key }) { group ->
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


/** Dense group row: 46.7dp (audit group row), long-press / ⋮ = group menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupRow(group: GroupItem, actions: GroupActions) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().height(46.7.dp)
                .combinedClickable(
                    onClick = { actions.onOpen(group) },
                    onLongClick = { menuOpen = true },
                )
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (group.artworkUri != null) {
                Artwork(group.artworkUri, null, Modifier.size(42.7.dp), requestSizePx = 128)
            } else if (group.icon != null) {
                Box(Modifier.size(42.7.dp), contentAlignment = Alignment.Center) {
                    Icon(group.icon, contentDescription = null)
                }
            } else {
                Artwork(null, null, Modifier.size(42.7.dp), requestSizePx = 128)
            }
            Spacer(Modifier.width(10.dp))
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
    HorizontalDivider(Modifier.padding(start = 64.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupCard(group: GroupItem, compact: Boolean, actions: GroupActions) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier.fillMaxWidth()
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline,
                    RoundedCornerShape(6.dp),
                )
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(6.dp))
                .combinedClickable(
                    onClick = { actions.onOpen(group) },
                    onLongClick = { menuOpen = true },
                )
                .padding(6.dp),
        ) {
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
                        modifier = Modifier.size(40.dp),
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

/** AIMP group/folder menu (audit §3-6): open, play, shuffled, queue, send, stats, pin. */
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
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
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.library_close))
            }
        },
    )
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

    NavoraDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.library_sort_filter),
        subtitle = stringResource(
            R.string.library_filter_active,
            state.filteredCount,
            state.totalCount,
        ),
        confirmText = stringResource(R.string.library_filter_apply),
        onConfirm = { onApply(draftSort, draftAscending, draftFilter()) },
        extraActions = {
            TextButton(onClick = {
                draft = TrackFilter.EMPTY
                minMinutes = ""
                maxMinutes = ""
                yearFrom = ""
                yearTo = ""
                onClearFilter()
            }) {
                Text(stringResource(R.string.library_filter_clear))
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
            TrackSort.entries.forEach { sort ->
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
    sectionLabel: ((Track) -> String)? = null,
    onGoTo: (GoToTarget) -> Unit = {},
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
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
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
            ProfessionalTrackList(
                tracks = tracks,
                currentTrackId = currentTrackId,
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
                        toggleFavorite = { viewModel.toggleFavorite(track) },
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
                        toggleFavorite = { viewModel.toggleFavorite(track) },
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
                modifier = Modifier.weight(1f),
            )
        }
        if (mode == TrackListMode.SELECTION) {
            SelectionActionBar(
                count = selection.count,
                onClose = {
                    selection.clear()
                    setMode(TrackListMode.NORMAL)
                },
                onSelectAll = { selection.selectAll(tracks.map { it.id }) },
                onInvert = { selection.invert(tracks.map { it.id }) },
                onAddToQueue = {
                    controller.addAllToQueue(selection.selectedTracks(tracks))
                    selection.clear()
                    setMode(TrackListMode.NORMAL)
                },
                onSendToPlaylists = {
                    onAddToPlaylist(selection.selectedTracks(tracks))
                    selection.clear()
                    setMode(TrackListMode.NORMAL)
                },
                onDelete = trackActions?.let { actions ->
                    {
                        actions.onRemoveFromDevice(selection.selectedTracks(tracks))
                        selection.clear()
                        setMode(TrackListMode.NORMAL)
                    }
                },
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
