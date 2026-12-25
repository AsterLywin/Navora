package io.github.asterlywin.navora.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TheaterComedy
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.TextButton
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import java.util.Locale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.ui.Artwork
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.MaskDiscEmblem
import io.github.asterlywin.navora.core.ui.ShadowShards
import io.github.asterlywin.navora.core.ui.RatingStars
import io.github.asterlywin.navora.core.ui.ProfessionalTrackList
import io.github.asterlywin.navora.core.ui.SelectionActionBar
import io.github.asterlywin.navora.core.ui.TrackActionCallbacks
import io.github.asterlywin.navora.core.ui.TrackListMode
import io.github.asterlywin.navora.core.ui.TrackMenuActions
import io.github.asterlywin.navora.core.ui.TrackSelection
import io.github.asterlywin.navora.player.api.PlaybackController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    controller: PlaybackController,
    onAddToPlaylist: (List<Track>) -> Unit,
    trackActions: io.github.asterlywin.navora.core.ui.TrackActionCallbacks? = null,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playback by controller.state.collectAsStateWithLifecycle()
    var sortMenuOpen by remember { mutableStateOf(false) }
    var detailTitle by rememberSaveable { mutableStateOf<String?>(null) }
    var detailIds by rememberSaveable { mutableStateOf<List<Long>>(emptyList()) }
    val detailTracks = remember(detailIds, state.tracks) {
        val byId = state.tracks.associateBy { it.id }
        detailIds.mapNotNull { byId[it] }
    }
    val context = LocalContext.current
    val voicePrompt = stringResource(R.string.library_voice_prompt)
    // Voice search (phase 5): system speech recognition fills the search box.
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

    Column(modifier.fillMaxSize()) {
        if (detailTitle != null) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { detailTitle = null }) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.library_back),
                    )
                }
                Text(
                    text = detailTitle.orEmpty(),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = {
                    if (detailTracks.isNotEmpty()) controller.playQueue(detailTracks, 0)
                }) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.library_play_all),
                    )
                }
            }
            TrackList(
                tracks = detailTracks,
                currentTrackId = playback.currentTrack?.id,
                controller = controller,
                viewModel = viewModel,
                onAddToPlaylist = onAddToPlaylist,
                trackActions = trackActions,
            )
            return@Column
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
                }
            }) {
                Icon(
                    Icons.Filled.Mic,
                    contentDescription = stringResource(R.string.library_voice_search),
                )
            }
            Box {
                IconButton(onClick = { sortMenuOpen = true }) {
                    Icon(
                        Icons.AutoMirrored.Filled.Sort,
                        contentDescription = stringResource(R.string.library_sort),
                    )
                }
                DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                    SortItem(R.string.library_sort_title, TrackSort.TITLE, state.sort) {
                        viewModel.setSort(it); sortMenuOpen = false
                    }
                    SortItem(R.string.library_sort_artist, TrackSort.ARTIST, state.sort) {
                        viewModel.setSort(it); sortMenuOpen = false
                    }
                    SortItem(R.string.library_sort_album, TrackSort.ALBUM, state.sort) {
                        viewModel.setSort(it); sortMenuOpen = false
                    }
                    SortItem(R.string.sort_year, TrackSort.YEAR, state.sort) {
                        viewModel.setSort(it); sortMenuOpen = false
                    }
                    SortItem(R.string.sort_duration, TrackSort.DURATION, state.sort) {
                        viewModel.setSort(it); sortMenuOpen = false
                    }
                    SortItem(R.string.library_sort_date_added, TrackSort.DATE_ADDED, state.sort) {
                        viewModel.setSort(it); sortMenuOpen = false
                    }
                    SortItem(R.string.sort_rating, TrackSort.RATING, state.sort) {
                        viewModel.setSort(it); sortMenuOpen = false
                    }
                    SortItem(R.string.sort_play_count, TrackSort.PLAY_COUNT, state.sort) {
                        viewModel.setSort(it); sortMenuOpen = false
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (state.sortAscending) {
                                        R.string.sort_descending
                                    } else {
                                        R.string.sort_ascending
                                    },
                                ),
                            )
                        },
                        onClick = {
                            viewModel.setSortAscending(!state.sortAscending)
                            sortMenuOpen = false
                        },
                    )
                }
            }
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

        when (state.tab) {
            LibraryTab.SONGS -> {
                if (state.tracks.isEmpty()) {
                    EmptyLibrary(searching = state.query.isNotEmpty())
                } else {
                    TrackList(
                        tracks = state.tracks,
                        currentTrackId = playback.currentTrack?.id,
                        controller = controller,
                        viewModel = viewModel,
                        onAddToPlaylist = onAddToPlaylist,
                        trackActions = trackActions,
                    )
                }
            }
            LibraryTab.FAVORITES -> {
                if (state.favorites.isEmpty()) {
                    EmptyLibrary(searching = false, favorites = true)
                } else {
                    TrackList(
                        tracks = state.favorites,
                        currentTrackId = playback.currentTrack?.id,
                        controller = controller,
                        viewModel = viewModel,
                        onAddToPlaylist = onAddToPlaylist,
                        trackActions = trackActions,
                    )
                }
            }
            LibraryTab.ALBUMS -> {
                LazyColumn(Modifier.fillMaxSize()) {
                    // Pair key: "a|b"+"c" must not collide with "a"+"b|c" (duplicate-key crash).
                    items(state.albums, key = { it.title to it.artist }) { album ->
                        ListItem(
                            headlineContent = {
                                Text(album.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            supportingContent = {
                                Text(
                                    text = listOf(
                                        album.artist,
                                        pluralStringResource(
                                            R.plurals.library_track_count,
                                            album.trackCount,
                                            album.trackCount,
                                        ),
                                    ).filter { it.isNotBlank() }.joinToString(" • "),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingContent = {
                                Artwork(album.artworkUri, null, Modifier.size(48.dp))
                            },
                            modifier = Modifier.clickable {
                                detailTitle = album.title
                                detailIds = album.trackIds
                            },
                        )
                    }
                }
            }
            LibraryTab.GENRES -> {
                if (state.genres.isEmpty()) {
                    EmptyLibrary(searching = state.query.isNotEmpty())
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(state.genres, key = { "genre:" + it.name }) { genre ->
                            val label = genre.name.ifBlank {
                                stringResource(R.string.unknown_genre)
                            }
                            ListItem(
                                headlineContent = {
                                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                                supportingContent = {
                                    Text(
                                        pluralStringResource(
                                            R.plurals.library_track_count,
                                            genre.trackCount,
                                            genre.trackCount,
                                        ),
                                    )
                                },
                                leadingContent = {
                                    Artwork(genre.artworkUri, null, Modifier.size(48.dp))
                                },
                                modifier = Modifier.clickable {
                                    detailTitle = label
                                    detailIds = genre.trackIds
                                },
                            )
                        }
                    }
                }
            }
            LibraryTab.YEARS -> {
                if (state.years.isEmpty()) {
                    EmptyLibrary(searching = state.query.isNotEmpty())
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(state.years, key = { "year:" + it.year }) { yearGroup ->
                            val label = if (yearGroup.year > 0) {
                                yearGroup.year.toString()
                            } else {
                                stringResource(R.string.unknown_year)
                            }
                            ListItem(
                                headlineContent = { Text(label, maxLines = 1) },
                                supportingContent = {
                                    Text(
                                        pluralStringResource(
                                            R.plurals.library_track_count,
                                            yearGroup.trackCount,
                                            yearGroup.trackCount,
                                        ),
                                    )
                                },
                                leadingContent = {
                                    Artwork(yearGroup.artworkUri, null, Modifier.size(48.dp))
                                },
                                modifier = Modifier.clickable {
                                    detailTitle = label
                                    detailIds = yearGroup.trackIds
                                },
                            )
                        }
                    }
                }
            }
            LibraryTab.FOLDERS -> {
                if (state.folders.isEmpty()) {
                    EmptyLibrary(searching = state.query.isNotEmpty())
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(state.folders, key = { "folder:" + it.path }) { folder ->
                            val label = folder.path.ifBlank {
                                stringResource(R.string.root_folder)
                            }
                            ListItem(
                                headlineContent = {
                                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                                supportingContent = {
                                    Text(
                                        pluralStringResource(
                                            R.plurals.library_track_count,
                                            folder.trackCount,
                                            folder.trackCount,
                                        ),
                                    )
                                },
                                leadingContent = {
                                    Icon(Icons.Filled.Folder, contentDescription = null)
                                },
                                modifier = Modifier.clickable {
                                    detailTitle = label
                                    detailIds = folder.trackIds
                                },
                            )
                        }
                    }
                }
            }
            LibraryTab.ARTISTS -> {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(state.artists, key = { it.name }) { artist ->
                        ListItem(
                            headlineContent = {
                                Text(artist.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            supportingContent = {
                                Text(
                                    pluralStringResource(
                                        R.plurals.library_track_count,
                                        artist.trackCount,
                                        artist.trackCount,
                                    ),
                                )
                            },
                            leadingContent = {
                                Icon(Icons.Filled.Person, contentDescription = null)
                            },
                            modifier = Modifier.clickable {
                                detailTitle = artist.name
                                detailIds = artist.trackIds
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SortItem(
    labelRes: Int,
    value: TrackSort,
    current: TrackSort,
    onPick: (TrackSort) -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(labelRes)) },
        onClick = { onPick(value) },
        trailingIcon = {
            if (value == current) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
            }
        },
    )
}

@Composable
private fun TrackList(
    tracks: List<Track>,
    currentTrackId: Long?,
    controller: PlaybackController,
    viewModel: LibraryViewModel,
    onAddToPlaylist: (List<Track>) -> Unit,
    trackActions: TrackActionCallbacks? = null,
) {
    var ratingTrack by remember { mutableStateOf<Track?>(null) }
    var mode by remember { mutableStateOf(TrackListMode.NORMAL) }
    val selection = remember { TrackSelection() }
    ratingTrack?.let { track ->
        AlertDialog(
            onDismissRequest = { ratingTrack = null },
            title = { Text(stringResource(R.string.rate_track_title)) },
            text = {
                Column {
                    Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.size(12.dp))
                    RatingStars(
                        rating = track.rating,
                        onRate = { stars ->
                            viewModel.setRating(track, stars)
                            ratingTrack = null
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setRating(track, 0)
                    ratingTrack = null
                }) { Text(stringResource(R.string.clear_rating)) }
            },
            dismissButton = {
                TextButton(onClick = { ratingTrack = null }) {
                    Text(stringResource(R.string.library_back))
                }
            },
        )
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (mode == TrackListMode.NORMAL) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { mode = TrackListMode.SELECTION }) {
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
                onModeChange = { mode = it },
                onPlay = { index -> controller.playQueue(tracks, index) },
                menuActions = { selected ->
                    val track = selected.first()
                    TrackMenuActions(
                        play = {
                            val index = tracks.indexOfFirst { it.id == track.id }
                            if (index >= 0) controller.playQueue(tracks, index)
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
                        rate = { ratingTrack = track },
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
                    mode = TrackListMode.NORMAL
                },
                onSelectAll = { selection.selectAll(tracks.map { it.id }) },
                onInvert = { selection.invert(tracks.map { it.id }) },
                onAddToQueue = {
                    controller.addAllToQueue(tracks.filter { it.id in selection.selectedIds })
                    selection.clear()
                    mode = TrackListMode.NORMAL
                },
                onSendToPlaylists = {
                    onAddToPlaylist(tracks.filter { it.id in selection.selectedIds })
                    selection.clear()
                    mode = TrackListMode.NORMAL
                },
                onDelete = trackActions?.let { actions ->
                    {
                        actions.onRemoveFromDevice(
                            tracks.filter { it.id in selection.selectedIds },
                        )
                        selection.clear()
                        mode = TrackListMode.NORMAL
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun EmptyLibrary(searching: Boolean, favorites: Boolean = false) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        ShadowShards(Modifier.fillMaxSize())
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            MaskDiscEmblem(Modifier.size(110.dp))
            Spacer(Modifier.size(16.dp))
            Text(
                text = stringResource(
                    when {
                        favorites -> R.string.library_empty_favorites
                        searching -> R.string.library_empty_search
                        else -> R.string.library_empty
                    },
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
