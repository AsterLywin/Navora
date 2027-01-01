package io.github.asterlywin.navora.core.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.DragHandle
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.Track

/**
 * Host-level track actions shared by every list (library, playlists, queue,
 * search): the reference player menu items that need Android intents/SAF/MediaStore live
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

/** Reference-player list modes (audit appendix 2 §1-3): normal, manual sort, selection, search. */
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
 * Full the reference player track menu (audit §3-2: 11 items + Queue/Send-to submenus, plus
 * favorite/rate from the second menu §3-3). A null action hides the item —
 * never a dead item. In multi-selection Play/File-info are disabled by the
 * caller passing null, exactly as the reference player disables them.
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
    /** Reference-player "Go to album/artist" (§3-5); null hides when tag is blank. */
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
    /** Multi-select overflow only: invert sits above the batch actions. */
    invertSelection: (() -> Unit)? = null,
    /** Label override for the remove item (queue/playlist context). */
    deleteLabel: String? = null,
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
                MenuItem(R.string.action_invert_selection, invertSelection, onDismiss)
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
                if (deleteLabel != null && actions.removeFromDevice != null) {
                    DropdownMenuItem(
                        text = { Text(deleteLabel) },
                        onClick = {
                            onDismiss()
                            actions.removeFromDevice.invoke()
                        },
                    )
                } else {
                    MenuItem(R.string.menu_remove_from_device, actions.removeFromDevice, onDismiss)
                }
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
 * Live multi-select summary for the header: "count / duration / size"
 * (the reference player header line, e.g. "0 / 0:00 / 0 B"). Persian digits when
 * [persianDigits] (fa locale); size units stay Latin, as in the
 * reference. Pure logic, unit-testable.
 */
fun formatSelectionSummary(
    count: Int,
    durationMs: Long,
    sizeBytes: Long,
    persianDigits: Boolean,
): String {
    // Reference fa rendering: Persian count, Latin duration/size
    // ("۰ / 0:00 / 0 B") — only the count converts.
    val countText = count.coerceAtLeast(0).toString()
    return (if (persianDigits) countText.toPersianDigits() else countText) +
        " / " + formatDuration(durationMs) + " / " + formatSizeBytes(sizeBytes)
}

/** Decimal size like the library headers: B / KB / MB / GB. */
fun formatSizeBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe >= 1_000_000_000L -> "%.2f GB".format(safe / 1e9)
        safe >= 1_000_000L -> "%.1f MB".format(safe / 1e6)
        safe >= 1_000L -> "%.1f KB".format(safe / 1e3)
        else -> "$safe B"
    }
}

private fun String.toPersianDigits(): String = buildString(length) {
    for (ch in this@toPersianDigits) {
        append(if (ch in '0'..'9') '\u06F0' + (ch - '0') else ch)
    }
}

/**
 * Multi-select header (the reference player screenshot): up arrow exits selection,
 * title «حالت چند انتخابی» / Multi-select over the live
 * count / duration / size summary, home at the opposite (physical
 * right) side exits selection and returns to the library root.
 * Physical LTR order in every language, like the reference.
 * [statusBarPadding] when the shell hosts it as its top bar; inside a
 * screen the scaffold already applied the inset.
 */
@Composable
fun SelectionHeader(
    count: Int,
    durationMs: Long,
    sizeBytes: Long,
    onExit: () -> Unit,
    onHome: () -> Unit,
    modifier: Modifier = Modifier,
    statusBarPadding: Boolean = false,
) {
    val persianDigits =
        LocalConfiguration.current.locales[0]?.language == "fa"
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .then(if (statusBarPadding) Modifier.statusBarsPadding() else Modifier)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onExit) {
                Icon(
                    Icons.Filled.ArrowUpward,
                    contentDescription = stringResource(
                        R.string.action_close_selection,
                    ),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.multi_select_title),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatSelectionSummary(
                        count, durationMs, sizeBytes, persianDigits,
                    ),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            IconButton(onClick = onHome) {
                Icon(
                    Icons.Filled.Home,
                    contentDescription = stringResource(R.string.action_home),
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

/**
 * Shell bridge for library multi-select: the visible track list
 * publishes its selection here so the host shell can swap its top bar
 * for [SelectionHeader] and its bottom toolbar for [SelectionActionBar]
 * (the reference player structure) instead of overlaying a second bar above the
 * mini-player. Counts/sums are snapshot state (they drive the shell
 * recomposition); callbacks are plain vars refreshed on every publish
 * so publishing never loops recomposition. [batchActionsProvider] is
 * invoked when the overflow menu composes, so batch actions always
 * see the current selection.
 */
class SelectionToolbarState {
    var active by mutableStateOf(false)
        private set
    var count by mutableIntStateOf(0)
        private set
    var totalCount by mutableIntStateOf(0)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var sizeBytes by mutableLongStateOf(0L)
        private set

    var onExit: (() -> Unit)? = null
        private set
    var onHome: (() -> Unit)? = null
        private set
    var onSelectAll: (() -> Unit)? = null
        private set
    var onInvert: (() -> Unit)? = null
        private set
    var onAddToQueue: (() -> Unit)? = null
        private set
    var onSendToPlaylists: (() -> Unit)? = null
        private set
    var batchActionsProvider: (() -> TrackMenuActions)? = null
        private set

    fun publish(
        count: Int,
        totalCount: Int,
        durationMs: Long,
        sizeBytes: Long,
        onExit: () -> Unit,
        onHome: () -> Unit,
        onSelectAll: () -> Unit,
        onInvert: () -> Unit,
        onAddToQueue: (() -> Unit)?,
        onSendToPlaylists: (() -> Unit)?,
        batchActionsProvider: () -> TrackMenuActions,
    ) {
        if (!active) active = true
        if (this.count != count) this.count = count
        if (this.totalCount != totalCount) this.totalCount = totalCount
        if (this.durationMs != durationMs) this.durationMs = durationMs
        if (this.sizeBytes != sizeBytes) this.sizeBytes = sizeBytes
        this.onExit = onExit
        this.onHome = onHome
        this.onSelectAll = onSelectAll
        this.onInvert = onInvert
        this.onAddToQueue = onAddToQueue
        this.onSendToPlaylists = onSendToPlaylists
        this.batchActionsProvider = batchActionsProvider
    }

    fun clear() {
        if (active) active = false
        if (count != 0) count = 0
        if (totalCount != 0) totalCount = 0
        if (durationMs != 0L) durationMs = 0L
        if (sizeBytes != 0L) sizeBytes = 0L
        onExit = null
        onHome = null
        onSelectAll = null
        onInvert = null
        onAddToQueue = null
        onSendToPlaylists = null
        batchActionsProvider = null
    }
}

/**
 * Multi-select bottom toolbar (the reference player screenshot, Navora identity):
 * select-all/invert, the multi-select toggle highlighted active (tap
 * exits selection), then add-to-queue, add-to-playlist and overflow
 * at the physical right. Physical LTR order in every language.
 *
 * Select-all/invert is one dotted-square button: tap selects all, or
 * inverts when everything is already selected ([totalCount] known);
 * long-press always inverts, and invert also sits in the overflow
 * menu so it stays discoverable where [totalCount] is not supplied
 * (playlists/queue callers). The overflow menu carries the batch
 * actions ([batchActions]: bookmark/share/copy/move/favorite/rating/
 * delete/… via the caller's existing callbacks); a lone [onDelete]
 * (playlists/queue) merges into it with its context label
 * ([deleteContentDescription]) instead of a separate delete icon.
 * Queue/playlist/overflow disable at zero selection — no dead taps
 * on an empty batch.
 */
@OptIn(ExperimentalFoundationApi::class)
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
    totalCount: Int = 0,
    batchActions: TrackMenuActions? = null,
    containerColor: Color? = null,
    bordered: Boolean = true,
) {
    val allSelected = totalCount > 0 && count >= totalCount
    var overflowOpen by remember { mutableStateOf(false) }
    val effectiveBatch = when {
        batchActions == null && onDelete == null -> TrackMenuActions()
        batchActions == null -> TrackMenuActions(removeFromDevice = onDelete)
        batchActions.removeFromDevice == null && onDelete != null ->
            TrackMenuActions(
                play = batchActions.play,
                fileInfo = batchActions.fileInfo,
                addBookmark = batchActions.addBookmark,
                addToQueue = batchActions.addToQueue,
                insertAfterPlaying = batchActions.insertAfterPlaying,
                queueManager = batchActions.queueManager,
                addToQueueBeginning = batchActions.addToQueueBeginning,
                removeFromQueue = batchActions.removeFromQueue,
                clearQueue = batchActions.clearQueue,
                share = batchActions.share,
                copyTo = batchActions.copyTo,
                moveTo = batchActions.moveTo,
                sendToPlaylists = batchActions.sendToPlaylists,
                setRingtone = batchActions.setRingtone,
                removeFromPlaylist = batchActions.removeFromPlaylist,
                removeFromDevice = onDelete,
                queueRemove = batchActions.queueRemove,
                toggleFavorite = batchActions.toggleFavorite,
                isFavorite = batchActions.isFavorite,
                rating = batchActions.rating,
                onSetRating = batchActions.onSetRating,
                goToAlbum = batchActions.goToAlbum,
                goToArtist = batchActions.goToArtist,
            )
        else -> batchActions
    }
    ModeBar(modifier, containerColor, bordered) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val selectAllLabel = stringResource(R.string.action_select_all)
                val invertLabel = stringResource(R.string.action_invert_selection)
                Box(
                    Modifier
                        .size(48.dp)
                        .combinedClickable(
                            onClickLabel = if (allSelected) {
                                invertLabel
                            } else {
                                selectAllLabel
                            },
                            onLongClickLabel = invertLabel,
                            onClick = {
                                if (allSelected) onInvert() else onSelectAll()
                            },
                            onLongClick = onInvert,
                        )
                        .semantics {
                            contentDescription = if (allSelected) {
                                invertLabel
                            } else {
                                selectAllLabel
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    // Dotted square, as in the reference select-all icon.
                    val glyphColor = MaterialTheme.colorScheme.onSurface
                    Canvas(Modifier.size(24.dp)) {
                        drawRect(
                            color = glyphColor,
                            topLeft = Offset(2f, 2f),
                            size = androidx.compose.ui.geometry.Size(
                                size.width - 4f, size.height - 4f,
                            ),
                            style = Stroke(
                                width = 5f,
                                pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(7f, 6f),
                                ),
                            ),
                        )
                    }
                }
                // Active multi-select toggle: highlighted identity pill,
                // tap exits selection (the old close button's job).
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .background(
                            NavoraIdentity.LiveRed.copy(alpha = 0.18f),
                            RoundedCornerShape(12.dp),
                        )
                        .border(
                            1.dp,
                            NavoraIdentity.LiveRed,
                            RoundedCornerShape(12.dp),
                        ),
                ) {
                    Icon(
                        Icons.Filled.Checklist,
                        contentDescription = stringResource(
                            R.string.selection_mode,
                        ),
                        tint = NavoraIdentity.LiveRed,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (onAddToQueue != null) {
                    IconButton(onClick = onAddToQueue, enabled = count > 0) {
                        Icon(
                            Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = stringResource(
                                R.string.menu_add_to_queue,
                            ),
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                if (onSendToPlaylists != null) {
                    IconButton(
                        onClick = onSendToPlaylists,
                        enabled = count > 0,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = stringResource(
                                R.string.menu_send_to_playlists,
                            ),
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Box {
                    IconButton(
                        onClick = { overflowOpen = true },
                        enabled = count > 0,
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                if (overflowOpen) {
                                    MaterialTheme.colorScheme.surface
                                } else {
                                    Color.Transparent
                                },
                                RoundedCornerShape(12.dp),
                            ),
                    ) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = stringResource(
                                R.string.core_ui_more,
                            ),
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    TrackContextMenu(
                        expanded = overflowOpen,
                        title = stringResource(R.string.multi_select_title),
                        actions = effectiveBatch,
                        onDismiss = { overflowOpen = false },
                        invertSelection = onInvert,
                        deleteLabel = deleteContentDescription,
                    )
                }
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
private fun ModeBar(
    modifier: Modifier,
    containerColor: Color? = null,
    bordered: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    androidx.compose.material3.Surface(
        color = containerColor ?: MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    ) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.7.dp)
            .then(
                if (bordered) {
                    Modifier.border(
                        1.dp,
                        MaterialTheme.colorScheme.outline,
                        RoundedCornerShape(0.dp),
                    )
                } else {
                    Modifier
                },
            )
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
 * (the reference player), selection mode toggles on tap, manual-sort mode drags by the grip.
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
    /**
     * Card/thumbnail grid instead of rows (library view settings).
     * Sorting mode always falls back to rows (drag needs fixed rows).
     */
    layout: LibraryLayout = LibraryLayout.ROWS,
    gridColumns: Int = 3,
    isPlaying: Boolean = false,
    /** Stable saved-state identity for scroll; distinct per host list. */
    saveableKey: String = "navora.trackList",
) {
    BackHandler(enabled = mode == TrackListMode.SELECTION || mode == TrackListMode.SORTING) {
        selection.clear()
        onModeChange(TrackListMode.NORMAL)
    }
    // Menu anchored to the row's occurrence key, not its index: a list
    // change under an open menu must not move it to a different track.
    var menuKey by remember { mutableStateOf<String?>(null) }
    val listState = androidx.compose.runtime.saveable.rememberSaveable(
        saver = androidx.compose.foundation.lazy.LazyListState.Saver,
        key = "$saveableKey.scroll",
    ) { androidx.compose.foundation.lazy.LazyListState() }
    val density = LocalDensity.current
    val skin = LocalLayoutSkinSpec.current
    val rowHeightPx = with(density) { skin.libraryRowHeightDp.dp.toPx() }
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

    if (layout != LibraryLayout.ROWS && mode != TrackListMode.SORTING) {
        TrackCardGrid(
            tracks = shown,
            keys = shownKeys,
            currentTrackId = currentTrackId,
            mode = mode,
            selection = selection,
            onPlay = onPlay,
            menuActions = menuActions,
            menuActionsAt = menuActionsAt,
            sectionLabel = sectionLabel,
            compact = layout == LibraryLayout.THUMBNAILS,
            columns = if (layout == LibraryLayout.CARDS) {
                gridColumns.coerceIn(2, 3)
            } else {
                gridColumns.coerceIn(2, 6)
            },
            modifier = modifier,
        )
        return
    }
    Box(modifier) {
        LazyColumn(state = listState, userScrollEnabled = mode != TrackListMode.SORTING, modifier = Modifier.fillMaxWidth()) {
            itemsIndexed(shown, key = { index, _ -> shownKeys[index] }, contentType = { _, _ -> "track-row" }) { index, track ->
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
                        // Selection keeps the row menu too (the ⋮ stays
                        // in the reference); only sorting suppresses it.
                        if (currentMode != TrackListMode.SORTING) {
                            menuKey = itemKey
                        }
                    }
                }
                val reducedMotion = rememberReducedMotion()
                Box(
                    Modifier
                        // Item placement/fade animation; the dragged
                        // row is excluded so manual reorder stays 1:1
                        // with the finger.
                        .then(
                            animateItemUnlessReducedMotion(
                                isDragging || reducedMotion,
                            ),
                        )
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragging) dragOffsetPx else 0f
                            if (isDragging) shadowElevation = 8f
                        },
                ) {
                    TrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isPlaying = isPlaying && track.id == currentTrackId,
                        queueNumber = if (showQueueNumbers) index + 1 else null,
                        selected = if (mode == TrackListMode.SELECTION) {
                            selection.isSelected(index, track.id)
                        } else {
                            null
                        },
                        onClick = rowClick,
                        onLongClick = rowLongClick,
                        onOverflow = if (mode != TrackListMode.SORTING) {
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

/**
 * Card/thumbnail form of [ProfessionalTrackList]: same tap-to-play,
 * long-press menu and selection semantics as the rows, cover-first
 * cards in a grid. Grouping headers span the full row. This is what
 * makes the library «دید کارتی» toggle actually change Tracks /
 * Favorites / group-detail lists (they previously always rendered
 * rows, so the toggle appeared dead).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackCardGrid(
    tracks: List<Track>,
    keys: List<String>,
    currentTrackId: Long?,
    mode: TrackListMode,
    selection: TrackSelection,
    onPlay: (index: Int) -> Unit,
    menuActions: (tracks: List<Track>) -> TrackMenuActions,
    menuActionsAt: ((index: Int, tracks: List<Track>) -> TrackMenuActions)?,
    sectionLabel: ((Track) -> String)?,
    compact: Boolean,
    columns: Int,
    modifier: Modifier = Modifier,
) {
    var menuKey by remember { mutableStateOf<String?>(null) }
    val skin = LocalLayoutSkinSpec.current
    val cardGridReducedMotion = rememberReducedMotion()
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(skin.libraryGridSpacingDp.dp),
        horizontalArrangement =
            Arrangement.spacedBy(skin.libraryGridSpacingDp.dp),
        verticalArrangement =
            Arrangement.spacedBy(skin.libraryGridSpacingDp.dp),
    ) {
        tracks.forEachIndexed { index, track ->
            val itemKey = keys[index]
            if (sectionLabel != null) {
                val label = sectionLabel(track)
                val prev = tracks.getOrNull(index - 1)?.let(sectionLabel)
                if (label.isNotBlank() && label != prev) {
                    item(
                        key = "header:$itemKey",
                        contentType = "track-header",
                        span = { GridItemSpan(maxLineSpan) },
                    ) {
                        Row(
                            Modifier.fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                )
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            item(key = itemKey, contentType = "track-card") {
                Box(animateItemUnlessReducedMotion(cardGridReducedMotion)) {
                val isCurrent = track.id == currentTrackId
                val selected = if (mode == TrackListMode.SELECTION) {
                    selection.isSelected(index, track.id)
                } else {
                    null
                }
                Box {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(
                                when {
                                    selected == true ->
                                        MaterialTheme.colorScheme
                                            .surfaceVariant
                                    isCurrent -> NavoraIdentity.LiveRed
                                        .copy(alpha = 0.14f)
                                    else -> MaterialTheme.colorScheme.surface
                                },
                            )
                            .border(
                                width = if (isCurrent || selected == true) {
                                    1.5.dp
                                } else {
                                    1.dp
                                },
                                color = when {
                                    isCurrent -> NavoraIdentity.LiveRed
                                    selected == true ->
                                        MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme
                                        .outlineVariant
                                },
                            )
                            .combinedClickable(
                                onClick = {
                                    if (mode == TrackListMode.SELECTION) {
                                        selection.toggle(index, track.id)
                                    } else {
                                        onPlay(index)
                                    }
                                },
                                onLongClick = { menuKey = itemKey },
                            )
                            .padding(6.dp),
                    ) {
                        Box(Modifier.fillMaxWidth()) {
                            Artwork(
                                track.artworkUri,
                                null,
                                Modifier.fillMaxWidth().aspectRatio(1f),
                                requestSizePx = if (compact) 256 else 512,
                                cornerDp = skin.cornerDp.coerceAtMost(6f),
                                crossfade = true,
                            )
                            if (selected == true) {
                                Box(
                                    Modifier.align(Alignment.TopEnd)
                                        .size(24.dp)
                                        .background(
                                            MaterialTheme.colorScheme.primary,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme
                                            .onPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            IconButton(
                                onClick = { menuKey = itemKey },
                                // 48dp minimum touch target;
                                // the glyph stays 18dp.
                                modifier = Modifier.align(Alignment.TopStart)
                                    .size(48.dp),
                            ) {
                                Icon(
                                    Icons.Filled.MoreVert,
                                    contentDescription = stringResource(
                                        R.string.core_ui_more,
                                    ),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isCurrent) {
                                NavoraIdentity.LiveRed
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = if (compact) 1 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!compact) {
                            Text(
                                text = track.artistDisplay,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = formatDuration(track.durationMs),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    if (menuKey == itemKey) {
                        TrackContextMenu(
                            expanded = true,
                            title = track.title,
                            actions = menuActionsAt
                                ?.invoke(index, listOf(track))
                                ?: menuActions(listOf(track)),
                            onDismiss = { menuKey = null },
                        )
                    }
                }
                }
            }
        }
    }
}
