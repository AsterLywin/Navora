package io.github.asterlywin.navora.feature.playlists

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.SortTemplate
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.ui.NavoraChoiceRow
import io.github.asterlywin.navora.core.ui.NavoraDialog
import io.github.asterlywin.navora.core.ui.formatDuration

/**
 * Move-to-group picker (the reference player playlist folders): existing groups, a new
 * group name, and Ungroup when the playlist is grouped.
 */
@Composable
internal fun PlaylistGroupDialog(
    playlist: Playlist,
    existingGroups: List<String>,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var newGroup by remember(playlist.id) { mutableStateOf("") }
    val trimmed = newGroup.trim()
    NavoraDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.playlist_group_title),
        subtitle = playlist.name,
        confirmText = stringResource(R.string.playlist_group_create),
        confirmEnabled = trimmed.isNotEmpty(),
        onConfirm = { if (trimmed.isNotEmpty()) onPick(trimmed) },
    ) {
        existingGroups.forEach { group ->
            NavoraChoiceRow(
                label = group,
                selected = playlist.group == group,
                onClick = { onPick(group) },
            )
        }
        if (playlist.group != null) {
            NavoraChoiceRow(
                label = stringResource(R.string.playlist_ungroup),
                selected = false,
                onClick = { onPick(null) },
            )
        }
        if (existingGroups.isNotEmpty() || playlist.group != null) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
        }
        OutlinedTextField(
            value = newGroup,
            onValueChange = { newGroup = it },
            label = { Text(stringResource(R.string.playlist_group_new_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Reference-player Resume/Restart choice for a playlist with a resume point. */
@Composable
internal fun PlaylistResumeDialog(
    playlist: Playlist,
    resumeTrackTitle: String?,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onDismiss: () -> Unit,
) {
    NavoraDialog(
        onDismiss = onDismiss,
        title = playlist.name,
        subtitle = stringResource(R.string.playlist_resume_subtitle),
    ) {
        NavoraChoiceRow(
            label = stringResource(R.string.playlist_resume),
            selected = false,
            subtitle = resumeTrackTitle?.let { title ->
                stringResource(
                    R.string.playlist_resume_from,
                    title,
                    formatDuration(playlist.resumePositionMs),
                )
            },
            onClick = onResume,
        )
        NavoraChoiceRow(
            label = stringResource(R.string.playlist_restart),
            selected = false,
            onClick = onRestart,
        )
    }
}

@Composable
internal fun PlaylistDetailsDialog(
    playlist: Playlist,
    repository: LibraryRepository,
    onDismiss: () -> Unit,
) {
    var durationMs by remember(playlist.id) { mutableStateOf<Long?>(null) }
    androidx.compose.runtime.LaunchedEffect(playlist.id) {
        durationMs = runCatching {
            repository.playlistTracksOnce(playlist.id).sumOf { it.durationMs }
        }.getOrNull()
    }
    val dateFormat = remember { DateFormat.getDateTimeInstance() }
    fun dateText(ms: Long): String =
        if (ms > 0) dateFormat.format(Date(ms)) else "—"
    NavoraDialog(
        onDismiss = onDismiss,
        title = playlist.name,
        subtitle = stringResource(R.string.playlist_details),
        dismissText = stringResource(
            io.github.asterlywin.navora.core.ui.R.string.dialog_close,
        ),
    ) {
        DetailRow(
            stringResource(R.string.playlist_details_kind),
            stringResource(
                if (playlist.isSmart) {
                    R.string.playlist_details_smart
                } else {
                    R.string.playlist_details_manual
                },
            ),
        )
        DetailRow(
            stringResource(R.string.playlist_details_tracks),
            playlist.trackCount.toString(),
        )
        DetailRow(
            stringResource(R.string.playlist_details_duration),
            durationMs?.let { formatDuration(it) } ?: "—",
        )
        DetailRow(
            stringResource(R.string.playlist_details_created),
            dateText(playlist.createdAtMs),
        )
        DetailRow(
            stringResource(R.string.playlist_details_modified),
            dateText(maxOf(playlist.modifiedAtMs, playlist.createdAtMs)),
        )
        if (playlist.isSmart) {
            DetailRow(
                stringResource(R.string.smart_auto_update),
                stringResource(
                    if (playlist.autoUpdate) {
                        R.string.playlist_yes
                    } else {
                        R.string.playlist_no
                    },
                ),
            )
        }
    }
}

@Composable
internal fun DetailRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

/**
 * Reference-player playlist sorting dialog: template list + Reverse order. Applying
 * reorders the playlist itself (persisted), exactly like the reference player. Sorting
 * inside the detail group headers lives in the detail menu (audit 18).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistSortDialog(
    initialTemplate: SortTemplate,
    initialReverse: Boolean,
    onDismiss: () -> Unit,
    onApply: (SortTemplate, Boolean) -> Unit,
) {
    var template by remember { mutableStateOf(initialTemplate) }
    var reverse by remember { mutableStateOf(initialReverse) }
    NavoraDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.playlist_sort_templates),
        subtitle = stringResource(R.string.playlist_sort_note),
        confirmText = stringResource(R.string.playlist_sort_apply),
        onConfirm = { onApply(template, reverse) },
    ) {
        Column(
            Modifier
                .heightIn(max = 480.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = reverse,
                    onClick = { reverse = !reverse },
                    enabled = template != SortTemplate.SHUFFLE,
                    label = { Text(stringResource(R.string.sort_reverse)) },
                )
            }
            SortTemplate.entries.forEach { entry ->
                NavoraChoiceRow(
                    label = stringResource(sortTemplateLabelRes(entry)),
                    selected = entry == template,
                    onClick = { template = entry },
                )
            }
        }
    }
}

/**
 * Queue sorting: title/artist/album/duration (+ the rest of the field
 * set) with direction, or shuffle the queue order itself. Applied via
 * controller moves, so the playing track stays the playing track.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QueueSortDialog(
    queueSize: Int,
    onDismiss: () -> Unit,
    onApply: (TrackSort, Boolean, Boolean) -> Unit,
) {
    var sort by remember { mutableStateOf(TrackSort.TITLE) }
    var ascending by remember { mutableStateOf(true) }
    var shuffle by remember { mutableStateOf(false) }
    val fields = listOf(
        TrackSort.TITLE,
        TrackSort.ARTIST,
        TrackSort.ALBUM,
        TrackSort.DURATION,
        TrackSort.YEAR,
        TrackSort.GENRE,
        TrackSort.FILE_NAME,
        TrackSort.RATING,
        TrackSort.PLAY_COUNT,
    )
    NavoraDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.queue_sort),
        subtitle = stringResource(R.string.queue_sort_count, queueSize),
        confirmText = stringResource(R.string.playlist_sort_apply),
        onConfirm = { onApply(sort, ascending, shuffle) },
    ) {
        Column(
            Modifier
                .heightIn(max = 480.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = ascending && !shuffle,
                    onClick = {
                        ascending = true
                        shuffle = false
                    },
                    label = { Text(stringResource(R.string.sort_ascending)) },
                )
                FilterChip(
                    selected = !ascending && !shuffle,
                    onClick = {
                        ascending = false
                        shuffle = false
                    },
                    label = { Text(stringResource(R.string.sort_descending)) },
                )
                FilterChip(
                    selected = shuffle,
                    onClick = { shuffle = true },
                    label = { Text(stringResource(R.string.template_shuffle)) },
                )
            }
            fields.forEach { field ->
                NavoraChoiceRow(
                    label = stringResource(queueSortLabelRes(field)),
                    selected = field == sort && !shuffle,
                    onClick = {
                        sort = field
                        shuffle = false
                    },
                )
            }
        }
    }
}
