package io.github.asterlywin.navora.feature.nowplaying

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.lyrics.LrcParser
import io.github.asterlywin.navora.core.lyrics.LyricsDocument

/**
 * Pure sync-editor state: line texts with optional stamps.
 * Tap-to-stamp, per-line nudge, global offset and undo-last-stamp
 * are plain functions so tests drive them with a fake clock.
 */
internal class SyncEditorState(initial: LyricsDocument) {

    data class Line(val text: String, val timeMs: Long?)

    var lines: List<Line> = initial.lines.map { Line(it.text, it.timeMs) }
        private set

    private val undoStack = ArrayDeque<Pair<Int, Long?>>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()

    fun stamp(index: Int, positionMs: Long) {
        if (index !in lines.indices) return
        undoStack.addLast(index to lines[index].timeMs)
        lines = lines.mapIndexed { i, line ->
            if (i == index) line.copy(timeMs = positionMs.coerceAtLeast(0L))
            else line
        }
    }

    fun undoLastStamp() {
        val (index, previous) = undoStack.removeLastOrNull() ?: return
        if (index !in lines.indices) return
        lines = lines.mapIndexed { i, line ->
            if (i == index) line.copy(timeMs = previous) else line
        }
    }

    fun nudge(index: Int, deltaMs: Long) {
        if (index !in lines.indices) return
        val current = lines[index].timeMs ?: return
        lines = lines.mapIndexed { i, line ->
            if (i == index) {
                line.copy(timeMs = (current + deltaMs).coerceAtLeast(0L))
            } else {
                line
            }
        }
    }

    fun offsetAll(deltaMs: Long) {
        lines = lines.map { line ->
            line.timeMs?.let {
                line.copy(timeMs = (it + deltaMs).coerceAtLeast(0L))
            } ?: line
        }
    }

    /** LRC text; unstamped lines stay plain at the end. */
    fun toLrc(): String {
        val stamped = lines.filter { it.timeMs != null }
            .sortedBy { it.timeMs }
        val plain = lines.filter { it.timeMs == null }
        val out = StringBuilder()
        for (line in stamped) {
            out.append('[')
                .append(formatSaveTimestamp(line.timeMs ?: 0L))
                .append(']').append(line.text).append('\n')
        }
        for (line in plain) out.append(line.text).append('\n')
        return out.toString().trim()
    }
}

/** Paste/import dialog: plain or timed LRC, auto-detected. */
@Composable
internal fun PasteLyricsDialog(
    initialText: String,
    hasSaved: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
) {
    var text by remember { mutableStateOf(initialText) }
    val parsed = remember(text) { LrcParser.parse(text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lyrics_paste_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = {
                        Text(stringResource(R.string.lyrics_paste_hint))
                    },
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = 160.dp, max = 320.dp),
                )
                if (parsed.lines.isNotEmpty()) {
                    Text(
                        text = stringResource(
                            if (parsed.isSynced) {
                                R.string.lyrics_paste_synced
                            } else {
                                R.string.lyrics_paste_plain
                            },
                            parsed.lines.size,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(text.trim()) },
                enabled = parsed.lines.isNotEmpty(),
            ) { Text(stringResource(R.string.lyrics_editor_save)) }
        },
        dismissButton = {
            Row {
                if (hasSaved) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.lyrics_editor_delete))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.lyrics_save_cancel))
                }
            }
        },
    )
}

/**
 * Sync editor dialog. [positionMs] is read at tap time (fake clock
 * in tests); [onSeek] plays from a stamped line.
 */
@Composable
fun SyncEditorDialog(
    initial: LyricsDocument,
    positionMs: () -> Long,
    onSeek: (Long) -> Unit,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val state = remember { SyncEditorState(initial) }
    var revision by remember { mutableStateOf(0) }
    fun mutate(block: () -> Unit) {
        block()
        revision++
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lyrics_sync_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.lyrics_sync_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.lyrics_sync_offset),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = { mutate { state.offsetAll(-100L) } }) {
                        Text("−0.1")
                    }
                    TextButton(onClick = { mutate { state.offsetAll(100L) } }) {
                        Text("+0.1")
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = { mutate { state.undoLastStamp() } },
                        enabled = revision >= 0 && state.canUndo,
                    ) { Text(stringResource(R.string.lyrics_sync_undo)) }
                }
                // revision read: recompose rows after every mutation.
                val lines = if (revision >= 0) state.lines else state.lines
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    itemsIndexed(lines) { index, line ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    mutate { state.stamp(index, positionMs()) }
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = line.timeMs?.let {
                                    formatSaveTimestamp(it)
                                } ?: "--:--.--",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                                modifier = Modifier.size(width = 64.dp, height = 20.dp),
                            )
                            Text(
                                text = line.text,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            val playLabel =
                                stringResource(R.string.lyrics_sync_play_from)
                            IconButton(
                                onClick = {
                                    line.timeMs?.let(onSeek)
                                },
                                enabled = line.timeMs != null,
                                modifier = Modifier.size(36.dp)
                                    .semantics {
                                        contentDescription = playLabel
                                    },
                            ) {
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            TextButton(
                                onClick = { mutate { state.nudge(index, -100L) } },
                                enabled = line.timeMs != null,
                            ) { Text("−.1") }
                            TextButton(
                                onClick = { mutate { state.nudge(index, 100L) } },
                                enabled = line.timeMs != null,
                            ) { Text("+.1") }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(state.toLrc()) }) {
                Text(stringResource(R.string.lyrics_editor_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.lyrics_save_cancel))
            }
        },
    )
}

/** Import / paste / sync-editor entry row (fa/en strings). */
@Composable
internal fun UserLyricsActions(
    canSync: Boolean,
    importFailed: Boolean,
    onImport: () -> Unit,
    onPaste: () -> Unit,
    onSync: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onImport) {
                Text(stringResource(R.string.lyrics_import_lrc))
            }
            TextButton(onClick = onPaste) {
                Text(stringResource(R.string.lyrics_paste))
            }
            if (canSync) {
                TextButton(onClick = onSync) {
                    Text(stringResource(R.string.lyrics_sync_editor))
                }
            }
        }
        if (importFailed) {
            Text(
                text = stringResource(R.string.lyrics_import_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** UTF-8 (BOM ok) with Windows-1256 fallback for Persian .lrc files. */
internal fun decodeImportedLyrics(bytes: ByteArray): String? {
    val stripped = if (
        bytes.size >= 3 &&
        bytes[0] == 0xEF.toByte() &&
        bytes[1] == 0xBB.toByte() &&
        bytes[2] == 0xBF.toByte()
    ) {
        bytes.copyOfRange(3, bytes.size)
    } else {
        bytes
    }
    val utf8 = runCatching {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(stripped)).toString()
    }.getOrNull()
    if (utf8 != null) return utf8
    return runCatching {
        String(stripped, java.nio.charset.Charset.forName("windows-1256"))
    }.getOrNull()
}
