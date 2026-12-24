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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.domain.TrackSort
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.ui.Artwork
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.MaskEmblem
import io.github.asterlywin.navora.core.ui.ShadowShards
import io.github.asterlywin.navora.core.ui.TrackRow
import io.github.asterlywin.navora.player.api.PlaybackController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    controller: PlaybackController,
    onAddToPlaylist: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playback by controller.state.collectAsStateWithLifecycle()
    var sortMenuOpen by remember { mutableStateOf(false) }
    var detailTitle by remember { mutableStateOf<String?>(null) }
    var detailTracks by remember { mutableStateOf<List<Track>>(emptyList()) }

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
                placeholder = { Text(stringResource(R.string.library_search_hint)) },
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
                    SortItem(R.string.library_sort_date_added, TrackSort.DATE_ADDED, state.sort) {
                        viewModel.setSort(it); sortMenuOpen = false
                    }
                }
            }
        }

        PrimaryTabRow(selectedTabIndex = state.tab.ordinal) {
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
                                val byId = state.tracks.associateBy { it.id }
                                detailTracks = album.trackIds.mapNotNull { byId[it] }
                            },
                        )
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
                                val byId = state.tracks.associateBy { it.id }
                                detailTracks = artist.trackIds.mapNotNull { byId[it] }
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
    onAddToPlaylist: (Track) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
            var menuOpen by remember(track.id) { mutableStateOf(false) }
            Box {
                TrackRow(
                    track = track,
                    isCurrent = track.id == currentTrackId,
                    onClick = { controller.playQueue(tracks, index) },
                    onOverflow = { menuOpen = true },
                )
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.library_play_next)) },
                        onClick = { controller.playNext(track); menuOpen = false },
                        leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.library_add_to_queue)) },
                        onClick = { controller.addToQueue(track); menuOpen = false },
                        leadingIcon = { Icon(Icons.Filled.QueueMusic, contentDescription = null) },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (track.isFavorite) {
                                        R.string.library_remove_favorite
                                    } else {
                                        R.string.library_add_favorite
                                    },
                                ),
                            )
                        },
                        onClick = { viewModel.toggleFavorite(track); menuOpen = false },
                        leadingIcon = { Icon(Icons.Filled.Favorite, contentDescription = null) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.library_add_to_playlist)) },
                        onClick = { onAddToPlaylist(track); menuOpen = false },
                        leadingIcon = { Icon(Icons.Filled.QueueMusic, contentDescription = null) },
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyLibrary(searching: Boolean, favorites: Boolean = false) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        ShadowShards(Modifier.fillMaxSize())
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            MaskEmblem(Modifier.size(110.dp))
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
