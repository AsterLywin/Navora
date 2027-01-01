package io.github.asterlywin.navora.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import io.github.asterlywin.navora.core.model.GoToTarget
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.goToAlbumTarget
import io.github.asterlywin.navora.core.model.goToArtistTarget
import io.github.asterlywin.navora.core.ui.MaskDiscEmblem
import io.github.asterlywin.navora.core.ui.ProfessionalTrackList
import io.github.asterlywin.navora.core.ui.SelectionActionBar
import io.github.asterlywin.navora.core.ui.SelectionHeader
import io.github.asterlywin.navora.core.ui.SelectionToolbarState
import io.github.asterlywin.navora.core.ui.ShadowShards
import io.github.asterlywin.navora.core.ui.TrackActionCallbacks
import io.github.asterlywin.navora.core.ui.TrackListMode
import io.github.asterlywin.navora.core.ui.TrackMenuActions
import io.github.asterlywin.navora.core.ui.TrackSelection
import io.github.asterlywin.navora.player.api.PlaybackController

@Composable
internal fun TrackList(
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
    /** Stable saved-state identity; each library list keeps its own. */
    saveableKey: String = "navora.library.trackList",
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
    var modeName by rememberSaveable(key = "$saveableKey.modeName") { mutableStateOf(TrackListMode.NORMAL.name) }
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
                saveableKey = saveableKey,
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
internal fun EmptyLibrary(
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
