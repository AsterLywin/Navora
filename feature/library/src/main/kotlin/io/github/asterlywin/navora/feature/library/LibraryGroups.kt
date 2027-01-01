package io.github.asterlywin.navora.feature.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import io.github.asterlywin.navora.core.ui.animateItemUnlessReducedMotion
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.asterlywin.navora.core.domain.TrackSorting
import io.github.asterlywin.navora.core.domain.TrackSubView
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.ui.Artwork
import io.github.asterlywin.navora.core.ui.LocalLayoutSkinSpec
import io.github.asterlywin.navora.core.ui.NavoraIdentity

internal fun subViewLabel(view: TrackSubView): Int = when (view) {
    TrackSubView.ALL -> R.string.library_subview_all
    TrackSubView.NEW -> R.string.library_subview_new
    TrackSubView.NOT_PLAYED -> R.string.library_subview_not_played
    TrackSubView.RECENTLY_PLAYED -> R.string.library_subview_recent
    TrackSubView.FORGOTTEN -> R.string.library_subview_forgotten
    TrackSubView.TOP_100 -> R.string.library_subview_top
}

/** Reference-player Tracks landing order (screenshot), not enum order. */
internal val SUB_VIEW_ORDER = listOf(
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
internal fun SubViewRow(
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
internal fun ArtistLetterList(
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
internal fun LayoutMenuItems(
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
internal fun sectionLabelFor(sort: TrackSort, subView: TrackSubView): ((Track) -> String)? {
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

internal class GroupActions(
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
internal fun GroupList(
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
internal fun GroupRow(group: GroupItem, actions: GroupActions) {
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
internal fun GroupCard(group: GroupItem, compact: Boolean, actions: GroupActions) {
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
internal fun GroupMenu(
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
