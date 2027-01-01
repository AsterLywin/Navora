package io.github.asterlywin.navora.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.map
import io.github.asterlywin.navora.core.domain.LibraryStatistics
import io.github.asterlywin.navora.core.domain.LibraryStats
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.ui.NavoraChoiceRow
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.NavoraDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun StatisticsDialog(title: String, stats: LibraryStats, onDismiss: () -> Unit) {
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
internal fun StatRow(labelRes: Int, value: String) {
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
internal fun LayoutItem(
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
internal fun LibrarySheet(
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
internal fun SheetButtons(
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
internal fun SheetCloseButton(onDismiss: () -> Unit) {
    Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.library_sheet_close))
    }
}

/** Dense section label inside the sheets. */
@Composable
internal fun SheetSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
    )
}

/** Dense checkbox row (44dp): custom box, no 48dp touch-target bloat. */
@Composable
internal fun DenseCheckRow(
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

internal data class SortSheetOption(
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
internal val SORT_SHEET_OPTIONS = listOf(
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
internal fun MyMusicStatsSheet(tracks: List<Track>, onDismiss: () -> Unit) {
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
internal fun StatSheetRow(labelRes: Int, value: String) {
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
internal fun RefreshSheet(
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
internal fun RefreshToggleRow(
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
