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
)

/** AIMP list modes (audit appendix 2 §1-3): normal, manual sort, selection, search. */
enum class TrackListMode { NORMAL, SORTING, SELECTION, SEARCH }

/**
 * Multi-selection over track ids (ids, not positions, so a rescan/reorder
 * cannot silently retarget the selection). Pure logic, unit-tested.
 */
class TrackSelection {
    var selectedIds: Set<Long> by mutableStateOf(emptySet())
        private set

    val count: Int get() = selectedIds.size
    val isEmpty: Boolean get() = selectedIds.isEmpty()

    fun toggle(id: Long) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun selectOnly(id: Long) {
        selectedIds = setOf(id)
    }

    fun selectAll(ids: Collection<Long>) {
        selectedIds = ids.toSet()
    }

    fun invert(ids: Collection<Long>) {
        selectedIds = ids.toSet() - selectedIds
    }

    fun retain(ids: Collection<Long>) {
        selectedIds = selectedIds intersect ids.toSet()
    }

    fun clear() {
        selectedIds = emptySet()
    }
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
    val toggleFavorite: (() -> Unit)? = null,
    val isFavorite: Boolean = false,
    val rate: (() -> Unit)? = null,
)

private enum class MenuPage { MAIN, QUEUE, SEND_TO }

@Composable
fun TrackContextMenu(
    expanded: Boolean,
    title: String,
    actions: TrackMenuActions,
    onDismiss: () -> Unit,
) {
    var page by remember(expanded) { mutableStateOf(MenuPage.MAIN) }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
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
                MenuItem(R.string.menu_rate, actions.rate, onDismiss)
                MenuItem(R.string.menu_set_ringtone, actions.setRingtone, onDismiss)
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
    var menuTrack by remember { mutableStateOf<Track?>(null) }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val rowHeightPx = with(density) { 53.3.dp.toPx() }
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var dragOrder by remember { mutableStateOf<List<Track>?>(null) }
    val shown = dragOrder ?: tracks

    Box(modifier) {
        LazyColumn(state = listState, userScrollEnabled = mode != TrackListMode.SORTING, modifier = Modifier.fillMaxWidth()) {
            itemsIndexed(shown, key = { _, t -> t.id }) { index, track ->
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
                            track.id in selection.selectedIds
                        } else {
                            null
                        },
                        onClick = {
                            if (mode == TrackListMode.SELECTION) {
                                selection.toggle(track.id)
                            } else if (mode != TrackListMode.SORTING) {
                                onPlay(index)
                            }
                        },
                        onLongClick = {
                            if (mode == TrackListMode.NORMAL ||
                                mode == TrackListMode.SEARCH
                            ) {
                                menuTrack = track
                            }
                        },
                        onOverflow = if (mode == TrackListMode.NORMAL ||
                            mode == TrackListMode.SEARCH
                        ) {
                            { menuTrack = track }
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
                                        .pointerInput(track.id) {
                                            detectDragGestures(
                                                onDragStart = {
                                                    draggingIndex = index
                                                    dragOffsetPx = 0f
                                                    dragOrder = shown
                                                },
                                                onDragEnd = {
                                                    val order = dragOrder
                                                    draggingIndex = -1
                                                    dragOffsetPx = 0f
                                                    dragOrder = null
                                                    if (order != null) {
                                                        onReorderEnd?.invoke(order)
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
                                                        onReorder(next)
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
                    if (menuTrack?.id == track.id && index == shown.indexOfFirst {
                            it.id == track.id
                        }
                    ) {
                        TrackContextMenu(
                            expanded = true,
                            title = track.title,
                            actions = menuActions(listOf(track)),
                            onDismiss = { menuTrack = null },
                        )
                    }
                }
            }
        }
    }
}
