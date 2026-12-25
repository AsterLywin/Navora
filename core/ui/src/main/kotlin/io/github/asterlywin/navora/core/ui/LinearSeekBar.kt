package io.github.asterlywin.navora.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntSize

/**
 * Thin linear seekbar (audit §4.2: 13.3dp full width above the mini-player)
 * with the identity diamond thumb and live-red centre. Tap/drag seeks;
 * semantics expose progress + setProgress like a slider.
 */
@Composable
fun LinearSeekBar(
    fraction: Float,
    contentDescription: String,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val played = MaterialTheme.colorScheme.primary
    val unplayed = MaterialTheme.colorScheme.outline
    val thumb = MaterialTheme.colorScheme.onSurface
    var size by remember { mutableStateOf(IntSize.Zero) }
    val clamped = fraction.coerceIn(0f, 1f)
    Canvas(
        modifier
            .onSizeChanged { size = it }
            .semantics {
                this.contentDescription = contentDescription
                progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f)
                setProgress { target ->
                    onSeekFraction(target.coerceIn(0f, 1f))
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (size.width > 0) {
                        onSeekFraction((offset.x / size.width).coerceIn(0f, 1f))
                    }
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    if (size.width > 0) {
                        onSeekFraction((change.position.x / size.width).coerceIn(0f, 1f))
                    }
                }
            },
    ) {
        val cy = size.height / 2f
        val liveX = clamped * size.width
        drawRect(
            color = unplayed.copy(alpha = 0.55f),
            topLeft = Offset(0f, cy - 1f),
            size = Size(size.width.toFloat(), 2f),
        )
        drawRect(
            color = played,
            topLeft = Offset(0f, cy - 1f),
            size = Size(liveX, 2f),
        )
        val r = size.height * 0.42f
        val diamond = androidx.compose.ui.graphics.Path().apply {
            moveTo(liveX, cy - r)
            lineTo(liveX + r, cy)
            lineTo(liveX, cy + r)
            lineTo(liveX - r, cy)
            close()
        }
        drawPath(diamond, color = thumb)
        drawCircle(color = NavoraIdentity.LiveRed, radius = r * 0.32f, center = Offset(liveX, cy))
    }
}
