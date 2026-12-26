package io.github.asterlywin.navora
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

import android.util.Log
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.model.Playlist
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.BackupSection
import io.github.asterlywin.navora.core.model.NavoraBackup
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
internal fun AddToPlaylistDialog(
    container: AppContainer,
    tracks: List<Track>,
    askPlaylistName: Boolean = true,
    showMessage: (String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val playlists by container.repository.observePlaylists()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    val resources = androidx.compose.ui.platform.LocalResources.current
    var namingNew by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }

    /**
     * Only real library tracks can join a playlist: radio/network/external
     * entries carry negative ids and rows the library no longer has would be
     * pruned as orphans. Skips are reported, never silent.
     */
    suspend fun validTracks(): List<Track> {
        val libraryIds = runCatching { container.repository.allTracksOnce() }
            .onFailure { Log.e("NavoraApp", "Load library for playlist failed", it) }
            .getOrDefault(emptyList())
            .mapTo(HashSet()) { it.id }
        return tracks.filter { it.id > 0 && it.id in libraryIds }
    }

    fun report(validCount: Int) {
        val skipped = tracks.size - validCount
        showMessage(
            when {
                validCount == 0 ->
                    resources.getString(R.string.add_to_playlist_none)
                skipped > 0 -> resources.getString(
                    R.string.add_to_playlist_skipped,
                    validCount,
                    skipped,
                )
                else -> resources.getString(R.string.add_to_playlist_done)
            },
        )
    }

    fun addTo(playlistId: Long) {
        scope.launch {
            val valid = validTracks()
            if (valid.isNotEmpty()) {
                runCatching {
                    container.repository.addToPlaylist(playlistId, valid.map { it.id })
                }.onFailure {
                    Log.e("NavoraApp", "Add to playlist failed", it)
                    showMessage(resources.getString(R.string.add_to_playlist_failed))
                    return@launch
                }
            }
            report(valid.size)
        }
        onDismiss()
    }

    fun createAndAdd(name: String) {
        scope.launch {
            val valid = validTracks()
            if (valid.isEmpty()) {
                report(0)
                return@launch
            }
            runCatching {
                val id = container.repository.createPlaylist(name)
                container.repository.addToPlaylist(id, valid.map { it.id })
            }.onFailure {
                Log.e("NavoraApp", "Create playlist failed", it)
                showMessage(resources.getString(R.string.add_to_playlist_failed))
                return@launch
            }
            report(valid.size)
        }
        onDismiss()
    }

    if (namingNew) {
        AlertDialog(
            onDismissRequest = { namingNew = false },
            title = { Text(stringResource(R.string.add_to_playlist_new)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(stringResource(R.string.playlist_name_label)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        namingNew = false
                        createAndAdd(newName.trim())
                    },
                    enabled = newName.isNotBlank(),
                ) { Text(stringResource(R.string.playlist_create_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { namingNew = false }) {
                    Text(stringResource(R.string.playlist_create_cancel))
                }
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_to_playlist_title)) },
        text = {
            // Scrollable with a height cap: many playlists must not push the
            // dialog off screen. Smart playlists own their contents; only
            // manual ones accept tracks.
            val manual = playlists.filter { !it.isSmart }
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                itemsIndexed(
                    manual,
                    key = { _, playlist -> playlist.id },
                ) { _, playlist ->
                    TextButton(
                        onClick = { addTo(playlist.id) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(playlist.name, Modifier.fillMaxWidth())
                    }
                }
                item(key = "new-playlist") {
                    TextButton(
                        onClick = {
                            if (askPlaylistName) {
                                newName = tracks.firstOrNull()?.title.orEmpty()
                                namingNew = true
                            } else {
                                createAndAdd(
                                    tracks.firstOrNull()?.title
                                        ?.takeIf { it.isNotBlank() } ?: "Playlist",
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(R.string.add_to_playlist_new),
                            Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.nav_library))
            }
        },
    )
}

/** Localized label with carried count for one restore section. */
@Composable
internal fun restoreSectionLabel(
    backup: NavoraBackup,
    section: BackupSection,
): String = when (section) {
    BackupSection.SETTINGS -> stringResource(R.string.restore_section_settings)
    BackupSection.PLAYLISTS -> stringResource(
        R.string.restore_section_playlists, backup.playlists.size,
    )
    BackupSection.TRACK_DATA -> stringResource(
        R.string.restore_section_track_data, backup.trackData.size,
    )
    BackupSection.BOOKMARKS -> stringResource(
        R.string.restore_section_bookmarks, backup.bookmarks.size,
    )
    BackupSection.NETWORK_SOURCES -> stringResource(
        R.string.restore_section_network,
        backup.networkSources?.size ?: 0,
    )
    BackupSection.RADIO_STATIONS -> stringResource(
        R.string.restore_section_radio,
        backup.radioStations?.size ?: 0,
    )
    BackupSection.FILE_THEMES -> stringResource(
        R.string.restore_section_themes,
        backup.fileThemes?.size ?: 0,
    )
    BackupSection.QUEUE -> stringResource(
        R.string.restore_section_queue,
        backup.queue?.tracks?.size ?: 0,
    )
    BackupSection.WIDGET_CONFIGS -> stringResource(
        R.string.restore_section_widgets,
        backup.widgetConfigs?.size ?: 0,
    )
    BackupSection.PROXY -> stringResource(R.string.restore_section_proxy)
}
