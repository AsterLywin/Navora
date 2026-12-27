package io.github.asterlywin.navora.feature.nowplaying

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType

/**
 * Jump-to-time parsing (the reference player parity): "mm:ss", "h:mm:ss" or plain
 * seconds, tolerant of Persian (۰-۹) and Arabic-Indic (٠-٩) digits and
 * of '.' / '٫' / full-width '：' as the separator. Out-of-range fields
 * carry ("1:90" = 2:30); the result clamps to [0, durationMs] when the
 * duration is known. Blank, negative, non-numeric or >3 fields = null.
 */
fun parseJumpToTimeMs(input: String, durationMs: Long): Long? {
    val normalized = buildString {
        for (ch in input.trim()) {
            when (ch) {
                in '۰'..'۹' -> append('0' + (ch - '۰'))
                in '٠'..'٩' -> append('0' + (ch - '٠'))
                '：' -> append(':')
                // '.'/'٫' separate only without an explicit colon, so
                // "1:30.5" (fractional seconds) stays invalid.
                '.', '٫', '٬' -> append(
                    if (input.contains(':') || input.contains('：')) ch else ':',
                )
                ' ', '‌' -> Unit // spaces / ZWNJ are ignored
                else -> append(ch)
            }
        }
    }
    if (normalized.isEmpty()) return null
    val parts = normalized.split(':')
    if (parts.size > 3 || parts.any { it.isEmpty() || it.any { c -> !c.isDigit() } }) {
        return null
    }
    val values = parts.map { it.toLongOrNull() ?: return null }
    // Guard against absurd fields overflowing the millisecond math.
    if (values.any { it > 1_000_000L }) return null
    val totalSeconds = when (values.size) {
        1 -> values[0]
        2 -> values[0] * 60 + values[1]
        else -> values[0] * 3_600 + values[1] * 60 + values[2]
    }
    val ms = totalSeconds * 1_000L
    return if (durationMs > 0) ms.coerceIn(0L, durationMs) else ms.coerceAtLeast(0L)
}

@Composable
fun JumpToTimeDialog(
    initialText: String,
    durationMs: Long,
    onDismiss: () -> Unit,
    onJump: (Long) -> Unit,
) {
    var text by remember { mutableStateOf(initialText) }
    var error by remember { mutableStateOf(false) }
    fun confirm() {
        val target = parseJumpToTimeMs(text, durationMs)
        if (target == null) {
            error = true
        } else {
            onJump(target)
            onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.nowplaying_jump_to_time)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        error = false
                    },
                    label = { Text(stringResource(R.string.nowplaying_jump_hint)) },
                    singleLine = true,
                    isError = error,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { confirm() }),
                )
                if (error) {
                    Text(
                        text = stringResource(R.string.nowplaying_jump_error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = ::confirm) {
                Text(stringResource(R.string.nowplaying_jump_go))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.nowplaying_jump_cancel))
            }
        },
    )
}
