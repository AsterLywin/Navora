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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay

/**
 * Small guide card shown above a control on long-press: explains
 * the current state and what the next tap does. Dismisses on tap
 * (on the card, or anywhere outside it) or after [timeoutMs];
 * showing it never triggers the control's tap action. Currently
 * used by the A-B repeat button; reusable for other cryptic
 * transport controls.
 *
 * Rendered in a [Popup], NOT in the layout tree: the first version
 * was a Box aligned BottomEnd with 40dp bottom padding inside the
 * transport second row (fixed 42.7dp height), so the card was laid
 * out almost entirely above the row and clipped by its ancestors —
 * on device the long-press appeared to do nothing. A popup escapes
 * ancestor clipping and cannot shift the row layout; its position
 * is clamped inside the window.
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
    val gapPx = with(LocalDensity.current) { 8.dp.roundToPx() }
    val marginPx = with(LocalDensity.current) { 8.dp.roundToPx() }
    val positionProvider = remember(gapPx, marginPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                // Above the anchor, end-aligned with it, clamped so
                // the whole card stays inside the window in both
                // layout directions (A-B sits at a screen edge).
                val x = (anchorBounds.right - popupContentSize.width)
                    .coerceIn(
                        marginPx,
                        (windowSize.width - popupContentSize.width - marginPx)
                            .coerceAtLeast(marginPx),
                    )
                val y = (anchorBounds.top - popupContentSize.height - gapPx)
                    .coerceAtLeast(marginPx)
                return IntOffset(x, y)
            }
        }
    }
    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false),
    ) {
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
}
