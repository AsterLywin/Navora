package io.github.asterlywin.navora.feature.playlists

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.domain.SmartPlaylistEngine
import io.github.asterlywin.navora.core.model.SmartCondition
import io.github.asterlywin.navora.core.model.SmartField
import io.github.asterlywin.navora.core.model.SmartMatch
import io.github.asterlywin.navora.core.model.SmartOperator
import io.github.asterlywin.navora.core.model.SmartPlaylistRules
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.ui.NameValidation
import io.github.asterlywin.navora.core.ui.validateName

/**
 * Rule editor for smart playlists: conditions (field/operator/value),
 * all/any, sort, limit, auto-update, with a live match count against the
 * current library so the user sees the result before saving.
 */
@Composable
fun SmartPlaylistEditor(
    initialName: String,
    initialRules: SmartPlaylistRules,
    initialAutoUpdate: Boolean,
    library: List<Track>,
    /** W7: names already taken; duplicates are refused like every dialog. */
    existingNames: Collection<String> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (name: String, rules: SmartPlaylistRules, autoUpdate: Boolean) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var conditions by remember { mutableStateOf(initialRules.conditions) }
    var match by remember { mutableStateOf(initialRules.match) }
    var sort by remember { mutableStateOf(initialRules.sort) }
    var ascending by remember { mutableStateOf(initialRules.ascending) }
    var limitText by remember {
        mutableStateOf(if (initialRules.limit > 0) initialRules.limit.toString() else "")
    }
    var autoUpdate by remember { mutableStateOf(initialAutoUpdate) }
    var nameTouched by remember { mutableStateOf(false) }
    // Editing may keep its own name; creating (initial "") may not reuse one.
    val nameValidation = validateName(
        name, existingNames, excludeName = initialName.ifBlank { null },
    )

    val rules = SmartPlaylistRules(
        conditions = conditions,
        match = match,
        sort = sort,
        ascending = ascending,
        limit = limitText.toIntOrNull()?.coerceIn(0, SmartPlaylistEngine.MAX_LIMIT) ?: 0,
    )
    // Live preview evaluated the whole library on the main thread per
    // keystroke in a condition value. Debounce + evaluate on Default;
    // the previous count stays up while the next one computes.
    val previewCount by produceState(initialValue = 0, rules, library) {
        kotlinx.coroutines.delay(150)
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            SmartPlaylistEngine.evaluate(library, rules).size
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.smart_edit_title)) },
        text = {
            Column(
                Modifier
                    // Cap by screen height: a fixed 520dp pushed the
                    // buttons off short landscape screens.
                    .heightIn(
                        max = minOf(
                            520.dp,
                            (LocalConfiguration.current.screenHeightDp * 0.62f).dp,
                        ),
                    )
                    .verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; nameTouched = true },
                    label = { Text(stringResource(R.string.smart_name)) },
                    singleLine = true,
                    isError = nameTouched && nameValidation != NameValidation.OK,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (nameTouched && nameValidation != NameValidation.OK) {
                    Text(
                        text = stringResource(
                            if (nameValidation == NameValidation.DUPLICATE) {
                                io.github.asterlywin.navora.core.ui.R.string
                                    .dialog_name_duplicate
                            } else {
                                io.github.asterlywin.navora.core.ui.R.string
                                    .dialog_name_empty
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.size(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(
                            if (match == SmartMatch.ALL) {
                                R.string.smart_match_all
                            } else {
                                R.string.smart_match_any
                            },
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = match == SmartMatch.ANY,
                        onCheckedChange = {
                            match = if (it) SmartMatch.ANY else SmartMatch.ALL
                        },
                    )
                }
                if (conditions.isEmpty()) {
                    Text(
                        text = stringResource(R.string.smart_no_rules),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                conditions.forEachIndexed { index, condition ->
                    ConditionRow(
                        condition = condition,
                        onChange = { updated ->
                            conditions = conditions.toMutableList()
                                .also { it[index] = updated }
                        },
                        onRemove = {
                            conditions = conditions.filterIndexed { i, _ -> i != index }
                        },
                    )
                }
                TextButton(
                    onClick = {
                        if (conditions.size < SmartPlaylistEngine.MAX_CONDITIONS) {
                            conditions = conditions + SmartCondition(
                                SmartField.ARTIST,
                                SmartOperator.CONTAINS,
                                "",
                            )
                        }
                    },
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.smart_add_rule))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.smart_sort),
                        modifier = Modifier.weight(1f),
                    )
                    ChoiceMenu(
                        label = stringResource(sortLabelRes(sort)),
                        options = TrackSort.entries
                            .filter { it != TrackSort.DATE_ADDED_TO_PLAYLIST }
                            .map { it to sortLabelRes(it) },
                        onPick = { sort = it },
                    )
                    TextButton(onClick = { ascending = !ascending }) {
                        Text(
                            stringResource(
                                if (ascending) R.string.sort_ascending
                                else R.string.sort_descending,
                            ),
                        )
                    }
                }
                OutlinedTextField(
                    value = limitText,
                    onValueChange = { limitText = it.filter { c -> c.isDigit() }.take(6) },
                    label = { Text(stringResource(R.string.smart_limit)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.smart_auto_update))
                        Text(
                            text = stringResource(R.string.smart_auto_update_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = autoUpdate, onCheckedChange = { autoUpdate = it })
                }
                Spacer(Modifier.size(8.dp))
                Text(
                    text = stringResource(R.string.smart_preview, previewCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (nameValidation == NameValidation.OK) {
                        onConfirm(name.trim(), rules, autoUpdate)
                    }
                },
                enabled = nameValidation == NameValidation.OK,
            ) { Text(stringResource(R.string.playlists_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.playlists_cancel))
            }
        },
    )
}

@Composable
private fun ConditionRow(
    condition: SmartCondition,
    onChange: (SmartCondition) -> Unit,
    onRemove: () -> Unit,
) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChoiceMenu(
                label = stringResource(fieldLabelRes(condition.field)),
                options = SmartField.entries.map { it to fieldLabelRes(it) },
                onPick = { field ->
                    onChange(
                        condition.copy(
                            field = field,
                            operator = defaultOperator(field),
                            value = "",
                        ),
                    )
                },
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.smart_remove_rule),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChoiceMenu(
                label = stringResource(operatorLabelRes(condition.operator)),
                options = operatorsFor(condition.field).map { it to operatorLabelRes(it) },
                onPick = { onChange(condition.copy(operator = it)) },
                modifier = Modifier.weight(1f),
            )
            if (condition.field != SmartField.FAVORITE) {
                Spacer(Modifier.size(8.dp))
                OutlinedTextField(
                    value = condition.value,
                    onValueChange = { onChange(condition.copy(value = it.take(200))) },
                    label = { Text(stringResource(R.string.smart_value)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (isNumeric(condition.field)) {
                            KeyboardType.Number
                        } else {
                            KeyboardType.Text
                        },
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun <T> ChoiceMenu(
    label: String,
    options: List<Pair<T, Int>>,
    onPick: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Column(modifier) {
        OutlinedButton(onClick = { open = true }) {
            Text(label, maxLines = 1)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (value, labelRes) ->
                DropdownMenuItem(
                    text = { Text(stringResource(labelRes)) },
                    onClick = {
                        onPick(value)
                        open = false
                    },
                )
            }
        }
    }
}

private fun isNumeric(field: SmartField): Boolean = field !in setOf(
    SmartField.TITLE, SmartField.ARTIST, SmartField.ALBUM,
    SmartField.GENRE, SmartField.FOLDER, SmartField.FAVORITE,
)

private fun defaultOperator(field: SmartField): SmartOperator = when (field) {
    SmartField.FAVORITE -> SmartOperator.IS_TRUE
    SmartField.TITLE, SmartField.ARTIST, SmartField.ALBUM,
    SmartField.GENRE, SmartField.FOLDER -> SmartOperator.CONTAINS
    else -> SmartOperator.AT_LEAST
}

private fun operatorsFor(field: SmartField): List<SmartOperator> = when (field) {
    SmartField.FAVORITE -> listOf(SmartOperator.IS_TRUE, SmartOperator.IS_FALSE)
    SmartField.TITLE, SmartField.ARTIST, SmartField.ALBUM,
    SmartField.GENRE, SmartField.FOLDER -> listOf(
        SmartOperator.CONTAINS, SmartOperator.EQUALS, SmartOperator.NOT_EQUALS,
    )
    else -> listOf(
        SmartOperator.AT_LEAST, SmartOperator.AT_MOST,
        SmartOperator.GREATER_THAN, SmartOperator.LESS_THAN,
        SmartOperator.EQUALS, SmartOperator.NOT_EQUALS,
    )
}

private fun fieldLabelRes(field: SmartField): Int = when (field) {
    SmartField.TITLE -> R.string.field_title
    SmartField.ARTIST -> R.string.field_artist
    SmartField.ALBUM -> R.string.field_album
    SmartField.GENRE -> R.string.field_genre
    SmartField.FOLDER -> R.string.field_folder
    SmartField.YEAR -> R.string.field_year
    SmartField.DURATION_SEC -> R.string.field_duration
    SmartField.RATING -> R.string.field_rating
    SmartField.PLAY_COUNT -> R.string.field_play_count
    SmartField.DATE_ADDED_SEC -> R.string.field_date_added
    SmartField.LAST_PLAYED_DAYS_AGO -> R.string.field_last_played
    SmartField.FAVORITE -> R.string.field_favorite
}

private fun operatorLabelRes(operator: SmartOperator): Int = when (operator) {
    SmartOperator.CONTAINS -> R.string.op_contains
    SmartOperator.EQUALS -> R.string.op_equals
    SmartOperator.NOT_EQUALS -> R.string.op_not_equals
    SmartOperator.GREATER_THAN -> R.string.op_greater
    SmartOperator.LESS_THAN -> R.string.op_less
    SmartOperator.AT_LEAST -> R.string.op_at_least
    SmartOperator.AT_MOST -> R.string.op_at_most
    SmartOperator.IS_TRUE -> R.string.op_is_true
    SmartOperator.IS_FALSE -> R.string.op_is_false
}

private fun sortLabelRes(sort: TrackSort): Int = when (sort) {
    TrackSort.TITLE -> R.string.sort_title
    TrackSort.ARTIST -> R.string.sort_artist
    TrackSort.ALBUM -> R.string.sort_album
    TrackSort.YEAR -> R.string.sort_year
    TrackSort.DURATION -> R.string.sort_duration
    TrackSort.DATE_ADDED -> R.string.sort_date_added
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
