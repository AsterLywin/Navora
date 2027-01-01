package io.github.asterlywin.navora.feature.library

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.model.PlayedState
import io.github.asterlywin.navora.core.model.TrackFilter
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.ui.NavoraChoiceRow
import java.util.Locale

/**
 * Dense sort + filter sheet for the current view: every [TrackSort] with
 * direction, then the [TrackFilter] arms (favorites, rating, played,
 * cover, genre, format, duration/year ranges, folder). Edits are a draft
 * until Apply; Clear resets the filter immediately and in the draft.
 */
@Composable
internal fun SortFilterDialog(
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

    LibrarySheet(
        title = stringResource(R.string.library_sort_filter),
        onDismiss = onDismiss,
        headerExtra = {
            Text(
                text = stringResource(
                    R.string.library_filter_active,
                    state.filteredCount,
                    state.totalCount,
                ),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
        },
        footer = {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        draft = TrackFilter.EMPTY
                        minMinutes = ""
                        maxMinutes = ""
                        yearFrom = ""
                        yearTo = ""
                        onClearFilter()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.library_filter_clear))
                }
                Button(
                    onClick = {
                        onApply(draftSort, draftAscending, draftFilter())
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.library_filter_apply))
                }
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
            TrackSort.entries.filter { it != TrackSort.DATE_ADDED_TO_PLAYLIST }
                .forEach { sort ->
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
