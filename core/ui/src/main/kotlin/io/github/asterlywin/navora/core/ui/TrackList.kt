package io.github.asterlywin.navora.core.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.asterlywin.navora.core.model.Track

/**
 * Host-level track actions shared by every list (library, playlists, queue,
 * search): the AIMP menu items that need Android intents/SAF/MediaStore live
 * here once, screens only wire them into [io.github.asterlywin.navora.core.ui.TrackMenuActions].
 */
class TrackActionCallbacks(
    val onFileInfo: (Track) -> Unit,
    val onAddBookmark: (List<Track>) -> Unit,
    val onShare: (List<Track>) -> Unit,
    val onCopyTo: (List<Track>) -> Unit,
    val onMoveTo: (List<Track>) -> Unit,
    val onSetRingtone: (Track) -> Unit,
    val onRemoveFromDevice: (List<Track>) -> Unit,
    val onSendToPlaylists: (List<Track>) -> Unit,
    val onOpenQueue: () -> Unit,
    /** Persist a 0..5 rating (0 clears) for one track. */
    val onSetRating: (Track, Int) -> Unit,
)

/** AIMP list modes (audit appendix 2 §1-3): normal, manual sort, selection, search. */
enum class TrackListMode { NORMAL, SORTING, SELECTION, SEARCH }

/**
 * Multi-selection over track occurrences: (index, id) pairs, so a playlist or
 * queue holding the same track twice can select/remove each occurrence on its
 * own instead of collapsing duplicates by id. The id-only calls stay for
 * callers that only know ids; they record the position in the id list they
 * were handed, which is the list order on screen. Pure logic, unit-tested.
 */
class TrackSelection {
    var selectedOccurrences: Set<Pair<Int, Long>> by mutableStateOf(emptySet())
        private set

    /** Ids of the selected occurrences (duplicates collapse in the set). */
    val selectedIds: Set<Long> get() = selectedOccurrences.mapTo(HashSet()) { it.second }

    val count: Int get() = selectedOccurrences.size
    val isEmpty: Boolean get() = selectedOccurrences.isEmpty()

    fun isSelected(index: Int, id: Long): Boolean =
        (index to id) in selectedOccurrences

    fun toggle(index: Int, id: Long) {
        val occurrence = index to id
        selectedOccurrences =
            if (occurrence in selectedOccurrences) {
                selectedOccurrences - occurrence
            } else {
                selectedOccurrences + occurrence
            }
    }

    fun toggle(id: Long) {
        val existing = selectedOccurrences.filter { it.second == id }
        selectedOccurrences = if (existing.isNotEmpty()) {
            selectedOccurrences - existing.toSet()
        } else {
            selectedOccurrences + (-1 to id)
        }
    }

    fun selectOnly(id: Long) {
        selectedOccurrences = setOf(-1 to id)
    }

    fun selectAll(ids: Collection<Long>) {
        selectedOccurrences = ids.mapIndexed { index, id -> index to id }.toSet()
    }

    fun invert(ids: Collection<Long>) {
        val all = ids.mapIndexed { index, id -> index to id }.toSet()
        selectedOccurrences = all - selectedOccurrences
    }

    fun retain(ids: Collection<Long>) {
        val keep = ids.toSet()
        selectedOccurrences = selectedOccurrences.filter { it.second in keep }.toSet()
    }

    fun clear() {
        selectedOccurrences = emptySet()
    }

    /** The selected occurrences of [tracks], in list order, duplicates kept. */
    fun selectedTracks(tracks: List<Track>): List<Track> =
        tracks.filterIndexed { index, track -> isSelected(index, track.id) }

    /** Indices of the selected occurrences of [tracks], ascending. */
    fun selectedIndices(tracks: List<Track>): List<Int> =
        tracks.indices.filter { isSelected(it, tracks[it].id) }
}

/**
 * Full AIMP track menu (audit §3-2: 11 items + Queue/Send-to submenus, plus
 * favorite/rate from the second menu §3-3). A null action hides the item —
 * never a dead item. In multi-selection Play/File-info are disabled by the
 * caller passing null, exactly as AIMP disables them.
 */
class TrackMenuActions(
    val play: (() -> Unit)? = null,
    val fileInfo: (() -> Unit)? = null,
    val addBookmark: (() -> Unit)? = null,
    val addToQueue: (() -> Unit)? = null,
    val insertAfterPlaying: (() -> Unit)? = null,
    val queueManager: (() -> Unit)? = null,
    val addToQueueBeginning: (() -> Unit)? = null,
    val removeFromQueue: (() -> Unit)? = null,
    val clearQueue: (() -> Unit)? = null,
    val share: (() -> Unit)? = null,
    val copyTo: (() -> Unit)? = null,
    val moveTo: (() -> Unit)? = null,
    val sendToPlaylists: (() -> Unit)? = null,
    val setRingtone: (() -> Unit)? = null,
    val removeFromPlaylist: (() -> Unit)? = null,
    val removeFromDevice: (() -> Unit)? = null,
    /** W7 queue-manager item menu: Remove sits on the main page (audit §3-8). */
    val queueRemove: (() -> Unit)? = null,
    val toggleFavorite: (() -> Unit)? = null,
    val isFavorite: Boolean = false,
    /** Current 0..5 rating, shown beside the Rate item and in its page. */
    val rating: Int = 0,
    /** Opens the rating page inside this menu; null hides the item. */
    val onSetRating: ((Int) -> Unit)? = null,
    /** AIMP "Go to album/artist" (§3-5); null hides when tag is blank. */
    val goToAlbum: (() -> Unit)? = null,
    val goToArtist: (() -> Unit)? = null,
)

private enum class MenuPage { MAIN, QUEUE, SEND_TO, RATING }

@Composable
fun TrackContextMenu(
    expanded: Boolean,
    title: String,
    actions: TrackMenuActions,
    onDismiss: () -> Unit,
) {
    var page by remember(expanded) { mutableStateOf(MenuPage.MAIN) }
    NavoraDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        HorizontalDivider()
        when (page) {
            MenuPage.MAIN -> {
                MenuItem(R.string.menu_play, actions.play, onDismiss)
                MenuItem(R.string.menu_file_info, actions.fileInfo, onDismiss)
                MenuItem(R.string.menu_add_bookmark, actions.addBookmark, onDismiss)
                MenuItem(R.string.menu_add_to_queue, actions.addToQueue, onDismiss)
                MenuItem(R.string.menu_insert_after, actions.insertAfterPlaying, onDismiss)
                if (actions.queueManager != null || actions.addToQueueBeginning != null ||
                    actions.removeFromQueue != null || actions.clearQueue != null
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_queue)) },
                        onClick = { page = MenuPage.QUEUE },
                    )
                }
                if (actions.share != null || actions.copyTo != null || actions.moveTo != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_send_to)) },
                        onClick = { page = MenuPage.SEND_TO },
                    )
                }
                MenuItem(R.string.menu_send_to_playlists, actions.sendToPlaylists, onDismiss)
                MenuItem(
                    if (actions.isFavorite) {
                        R.string.menu_remove_favorite
                    } else {
                        R.string.menu_add_favorite
                    },
                    actions.toggleFavorite,
                    onDismiss,
                )
                if (actions.onSetRating != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_rate)) },
                        trailingIcon = if (actions.rating > 0) {
                            {
                                Row {
                                    repeat(actions.rating.coerceIn(0, 5)) {
                                        Icon(
                                            imageVector = Icons.Filled.Star,
                                            contentDescription = null,
                                            tint = NavoraIdentity.LiveRed,
                                            modifier = Modifier.size(13.dp),
                                        )
                                    }
                                }
                            }
                        } else {
                            null
                        },
                        onClick = { page = MenuPage.RATING },
                    )
                }
                MenuItem(R.string.menu_go_to_album, actions.goToAlbum, onDismiss)
                MenuItem(R.string.menu_go_to_artist, actions.goToArtist, onDismiss)
                MenuItem(R.string.menu_set_ringtone, actions.setRingtone, onDismiss)
                MenuItem(R.string.menu_remove_from_queue, actions.queueRemove, onDismiss)
                MenuItem(R.string.menu_remove_from_playlist, actions.removeFromPlaylist, onDismiss)
                MenuItem(R.string.menu_remove_from_device, actions.removeFromDevice, onDismiss)
            }
            MenuPage.QUEUE -> {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_back)) },
                    onClick = { page = MenuPage.MAIN },
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    },
                )
                MenuItem(R.string.menu_queue_manager, actions.queueManager, onDismiss)
                MenuItem(R.string.menu_add_to_queue, actions.addToQueue, onDismiss)
                MenuItem(R.string.menu_add_queue_beginning, actions.addToQueueBeginning, onDismiss)
                MenuItem(R.string.menu_remove_from_queue, actions.removeFromQueue, onDismiss)
                MenuItem(R.string.menu_clear_queue, actions.clearQueue, onDismiss)
            }
            MenuPage.SEND_TO -> {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_back)) },
                    onClick = { page = MenuPage.MAIN },
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    },
                )
                MenuItem(R.string.menu_share, actions.share, onDismiss)
                MenuItem(R.string.menu_copy_to, actions.copyTo, onDismiss)
                MenuItem(R.string.menu_move_to, actions.moveTo, onDismiss)
            }
            MenuPage.RATING -> {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_back)) },
                    onClick = { page = MenuPage.MAIN },
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    },
                )
                // Tap sets, tapping the current rating clears, sliding
                // across the stars previews — same picker as now-playing.
                Box(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    RatingStars(
                        rating = actions.rating,
                        onRate = { stars ->
                            onDismiss()
                            actions.onSetRating?.invoke(stars)
                        },
                    )
                }
                if (actions.rating > 0) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.rating_clear)) },
                        onClick = {
                            onDismiss()
                            actions.onSetRating?.invoke(0)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuItem(labelRes: Int, action: (() -> Unit)?, onDismiss: () -> Unit) {
    if (action == null) return
    DropdownMenuItem(
        text = { Text(stringResource(labelRes)) },
        onClick = {
            onDismiss()
            action()
        },
    )
}

/**
 * Mode-dependent bottom action bar (audit: BottomBar 58.7dp, buttons swap by
 * mode). Selection variant: close, count, select-all, invert, queue,
 * send-to-playlists, delete/remove (context label via [deleteContentDescription]).
 */
@Composable
fun SelectionActionBar(
    count: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onInvert: () -> Unit,
    onAddToQueue: (() -> Unit)? = null,
    onSendToPlaylists: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    deleteContentDescription: String? = null,
    modifier: Modifier = Modifier,
) {
    ModeBar(modifier) {
        IconButton(onClick = onClose) {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.action_close_selection),
            )
        }
        Text(
            text = stringResource(R.string.selection_count, count),
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onSelectAll) {
            Icon(
                Icons.Filled.CheckBox,
                contentDescription = stringResource(R.string.action_select_all),
            )
        }
        IconButton(onClick = onInvert) {
            Icon(
                Icons.Filled.Flip,
                contentDescription = stringResource(R.string.action_invert_selection),
            )
        }
        if (onAddToQueue != null) {
            IconButton(onClick = onAddToQueue, enabled = count > 0) {
                Icon(
                    Icons.AutoMirrored.Filled.QueueMusic,
                    contentDescription = stringResource(R.string.menu_add_to_queue),
                )
            }
        }
        if (onSendToPlaylists != null) {
            IconButton(onClick = onSendToPlaylists, enabled = count > 0) {
                Icon(
                    Icons.AutoMirrored.Filled.PlaylistAdd,
                    contentDescription = stringResource(R.string.menu_send_to_playlists),
                )
            }
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete, enabled = count > 0) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = deleteContentDescription
                        ?: stringResource(R.string.menu_remove_from_device),
                    tint = NavoraIdentity.LiveRed,
                )
            }
        }
    }
}

/** Manual-sort bar: done, sort A–Z, Z–A, randomize (audit sorting templates). */
@Composable
fun SortingActionBar(
    onDone: () -> Unit,
    onSortAsc: () -> Unit,
    onSortDesc: () -> Unit,
    onRandomize: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ModeBar(modifier) {
        IconButton(onClick = onDone) {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.action_done),
            )
        }
        Text(
            text = stringResource(R.string.sorting_mode),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onSortAsc) {
            Icon(
                Icons.Filled.SortByAlpha,
                contentDescription = stringResource(R.string.action_sort_asc),
            )
        }
        IconButton(onClick = onSortDesc) {
            Icon(
                Icons.Filled.SortByAlpha,
                contentDescription = stringResource(R.string.action_sort_desc),
                modifier = Modifier.graphicsLayer(scaleY = -1f),
            )
        }
        IconButton(onClick = onRandomize) {
            Icon(
                Icons.Filled.Shuffle,
                contentDescription = stringResource(R.string.action_randomize),
            )
        }
    }
}

@Composable
private fun ModeBar(modifier: Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    androidx.compose.material3.Surface(
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    ) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.7.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(0.dp))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
    }
}

/**
 * Stable lazy keys for a track list that may hold the same track twice:
 * id + occurrence number. Index-based keys ("$index:${'$'}id") renumbered
 * every row below a removal/reorder, disposing row state (artwork,
 * menus) and restarting the drag detector mid-drag; occurrence keys
 * follow the track. Pure logic, unit-tested.
 */
internal fun occurrenceKeys(ids: List<Long>): List<String> {
    val seen = HashMap<Long, Int>()
    return ids.map { id ->
        val occurrence = seen.getOrDefault(id, 0)
        seen[id] = occurrence + 1
        "$id#$occurrence"
    }
}

/**
 * Dense professional track list shared by library, playlists, queue and
 * search results: fixed 53.3dp rows, long-press opens the full track menu
 * (AIMP), selection mode toggles on tap, manual-sort mode drags by the grip.
 * Back exits selection/sorting before leaving the screen.
 *
 * [onReorder] receives the full new order on every drag step (live) and
 * [onReorderEnd] once when the drag finishes (persist there).
 */
@Composable
fun ProfessionalTrackList(
    tracks: List<Track>,
    currentTrackId: Long?,
    mode: TrackListMode,
    selection: TrackSelection,
    onModeChange: (TrackListMode) -> Unit,
    onPlay: (index: Int) -> Unit,
    menuActions: (tracks: List<Track>) -> TrackMenuActions,
    /** Occurrence-aware menu: receives the tapped row index (duplicates). */
    menuActionsAt: ((index: Int, tracks: List<Track>) -> TrackMenuActions)? = null,
    modifier: Modifier = Modifier,
    showQueueNumbers: Boolean = false,
    onReorder: ((List<Track>) -> Unit)? = null,
    onReorderEnd: ((List<Track>) -> Unit)? = null,
    /** W4 grouping headers: section label per track; header shows on change. */
    sectionLabel: ((Track) -> String)? = null,
) {
    BackHandler(enabled = mode == TrackListMode.SELECTION || mode == TrackListMode.SORTING) {
        selection.clear()
        onModeChange(TrackListMode.NORMAL)
    }
    // Menu anchored to the row's occurrence key, not its index: a list
    // change under an open menu must not move it to a different track.
    var menuKey by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val rowHeightPx = with(density) { 53.3.dp.toPx() }
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var dragOrder by remember { mutableStateOf<List<Track>?>(null) }
    val shown = dragOrder ?: tracks
    val shownKeys = remember(shown) { occurrenceKeys(shown.map { it.id }) }
    // Drag callbacks read live values: the detector is keyed by occurrence
    // (below) and must not restart — or act on a stale list — mid-drag.
    val currentShown by rememberUpdatedState(shown)
    val currentOnReorder by rememberUpdatedState(onReorder)
    val currentOnReorderEnd by rememberUpdatedState(onReorderEnd)

    Box(modifier) {
        LazyColumn(state = listState, userScrollEnabled = mode != TrackListMode.SORTING, modifier = Modifier.fillMaxWidth()) {
            itemsIndexed(shown, key = { index, _ -> shownKeys[index] }) { index, track ->
                val itemKey = shownKeys[index]
                if (sectionLabel != null && mode != TrackListMode.SORTING) {
                    val label = sectionLabel(track)
                    val prev = shown.getOrNull(index - 1)?.let(sectionLabel)
                    if (label.isNotBlank() && label != prev) {
                        Row(
                            Modifier.fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                val isDragging = index == draggingIndex
                // Stable row lambdas (keyed by occurrence) so a parent
                // recomposition — selection toggle, current-track change —
                // can skip untouched rows instead of recomposing all visible.
                val currentIndex by rememberUpdatedState(index)
                val currentMode by rememberUpdatedState(mode)
                val currentOnPlay by rememberUpdatedState(onPlay)
                val rowClick = remember(itemKey, selection) {
                    {
                        if (currentMode == TrackListMode.SELECTION) {
                            selection.toggle(currentIndex, track.id)
                        } else if (currentMode != TrackListMode.SORTING) {
                            currentOnPlay(currentIndex)
                        }
                    }
                }
                val rowLongClick = remember(itemKey) {
                    {
                        if (currentMode == TrackListMode.NORMAL ||
                            currentMode == TrackListMode.SEARCH
                        ) {
                            menuKey = itemKey
                        }
                    }
                }
                Box(
                    Modifier
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragging) dragOffsetPx else 0f
                            if (isDragging) shadowElevation = 8f
                        },
                ) {
                    TrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        queueNumber = if (showQueueNumbers) index + 1 else null,
                        selected = if (mode == TrackListMode.SELECTION) {
                            selection.isSelected(index, track.id)
                        } else {
                            null
                        },
                        onClick = rowClick,
                        onLongClick = rowLongClick,
                        onOverflow = if (mode == TrackListMode.NORMAL ||
                            mode == TrackListMode.SEARCH
                        ) {
                            rowLongClick
                        } else {
                            null
                        },
                        dragHandle = if (mode == TrackListMode.SORTING &&
                            onReorder != null
                        ) {
                            {
                                Icon(
                                    Icons.Filled.DragHandle,
                                    contentDescription = stringResource(
                                        R.string.action_drag_handle,
                                    ),
                                    modifier = Modifier
                                        .size(44.dp)
                                        // Keyed by occurrence, NOT index: the
                                        // index changes as the row moves, and
                                        // restarting the detector there killed
                                        // the in-progress drag.
                                        .pointerInput(itemKey) {
                                            detectDragGestures(
                                                onDragStart = {
                                                    draggingIndex = currentIndex
                                                    dragOffsetPx = 0f
                                                    dragOrder = currentShown
                                                },
                                                onDragEnd = {
                                                    val order = dragOrder
                                                    draggingIndex = -1
                                                    dragOffsetPx = 0f
                                                    dragOrder = null
                                                    if (order != null) {
                                                        currentOnReorderEnd?.invoke(order)
                                                    }
                                                },
                                                onDragCancel = {
                                                    draggingIndex = -1
                                                    dragOffsetPx = 0f
                                                    dragOrder = null
                                                },
                                            ) { change, dragAmount ->
                                                change.consume()
                                                dragOffsetPx += dragAmount.y
                                                val current = dragOrder ?: return@detectDragGestures
                                                val from = draggingIndex
                                                if (from !in current.indices) {
                                                    return@detectDragGestures
                                                }
                                                val steps = (dragOffsetPx / rowHeightPx)
                                                    .toInt()
                                                if (steps != 0) {
                                                    val to = (from + steps)
                                                        .coerceIn(0, current.lastIndex)
                                                    if (to != from) {
                                                        val next = current
                                                            .toMutableList()
                                                        val item = next.removeAt(from)
                                                        next.add(to, item)
                                                        dragOrder = next
                                                        dragOffsetPx -=
                                                            (to - from) * rowHeightPx
                                                        draggingIndex = to
                                                        currentOnReorder?.invoke(next)
                                                    }
                                                }
                                            }
                                        },
                                )
                            }
                        } else {
                            null
                        },
                    )
                    if (menuKey == itemKey) {
                        TrackContextMenu(
                            expanded = true,
                            title = track.title,
                            actions = menuActionsAt?.invoke(index, listOf(track))
                                ?: menuActions(listOf(track)),
                            onDismiss = { menuKey = null },
                        )
                    }
                }
            }
        }
    }
}
