package io.github.asterlywin.navora.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Small guide card shown above a control on long-press: explains
 * the current state and what the next tap does. Dismisses on tap
 * (on the card) or after [timeoutMs]; showing it never triggers
 * the control's tap action. Currently used by the A-B repeat
 * button; reusable for other cryptic transport controls.
 */
@Composable
fun LongPressGuide(
    text: String,
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    timeoutMs: Long = 4_000L,
) {
    if (!visible) return
    LaunchedEffect(text) {
        delay(timeoutMs)
        onDismiss()
    }
    Box(
        modifier = modifier
            .widthIn(max = 280.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, NavoraIdentity.LiveRed)
            .clickable { onDismiss() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics { contentDescription = text },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
