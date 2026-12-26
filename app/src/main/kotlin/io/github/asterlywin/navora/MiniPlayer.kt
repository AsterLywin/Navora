package io.github.asterlywin.navora
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.ui.Artwork
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.LinearSeekBar
import io.github.asterlywin.navora.core.ui.GestureFeedback
import io.github.asterlywin.navora.core.ui.GestureFeedbackOverlay
import io.github.asterlywin.navora.core.ui.coverGestures
import io.github.asterlywin.navora.core.ui.rememberInterpolatedPositionMs
import kotlinx.coroutines.flow.first


/**
 * Mini-player in the AIMP shell: linear seek 13.3dp full width above a
 * 72dp bar — cover 56dp, three text lines (title 14.7sp, artist and
 * album 10.7sp each), prev/next 32dp, play 37.3dp, on the same
 * surfaceVariant as the toolbar row fused under it. The whole bar
 * (cover included) is the gesture zone: tap opens now-playing,
 * swipe/double-tap/scroll run their assigned actions, and the
 * transport buttons keep their own presses.
 */
@Composable
internal fun MiniPlayerHost(
    container: AppContainer,
    speed: Float,
    gesturesEnabled: Boolean,
    gestureActions: Map<io.github.asterlywin.navora.core.settingsschema.GestureSlot, GestureAction>,
    onOpen: () -> Unit,
    onGestureAction: (GestureAction) -> Unit,
    onVolumeSteps: (Int) -> Unit,
    onTempoSteps: (Int) -> Unit = {},
    gestureFeedback: GestureFeedback? = null,
) {
    val playback by container.controller.state.collectAsStateWithLifecycle()
    if (playback.currentTrack == null) return
    MiniPlayer(
        playback = playback,
        onOpen = onOpen,
        onTogglePlayPause = { container.controller.togglePlayPause() },
        onPrevious = { container.controller.previous() },
        onNext = { container.controller.next() },
        onSeek = { container.controller.seekTo(it) },
        speed = speed,
        gesturesEnabled = gesturesEnabled,
        gestureActions = gestureActions,
        onGestureAction = onGestureAction,
        onVolumeSteps = onVolumeSteps,
        onTempoSteps = onTempoSteps,
        gestureFeedback = gestureFeedback,
    )
}

@Composable
internal fun MiniPlayer(
    playback: io.github.asterlywin.navora.player.api.PlaybackState,
    onOpen: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    speed: Float = 1f,
    gesturesEnabled: Boolean = false,
    gestureActions: Map<
        io.github.asterlywin.navora.core.settingsschema.GestureSlot,
        GestureAction,
        > = io.github.asterlywin.navora.core.settingsschema.DEFAULT_GESTURE_ACTIONS,
    onGestureAction: (GestureAction) -> Unit = {},
    onVolumeSteps: (Int) -> Unit = {},
    onTempoSteps: (Int) -> Unit = {},
    gestureFeedback: GestureFeedback? = null,
) {
    val track = playback.currentTrack ?: return
    val seekLabel = stringResource(R.string.mini_seek)
    val duration = playback.durationMs.coerceAtLeast(1L)
    // Keyed by track: a scrub fraction left over from the previous track
    // must not be applied to the next one.
    var scrubbing by remember(track.id) { mutableStateOf<Float?>(null) }
    val interpolated = rememberInterpolatedPositionMs(
        positionMs = playback.positionMs,
        isPlaying = playback.isPlaying,
        durationMs = playback.durationMs,
        speed = speed,
        resetKey = track.id,
    )
    val shownPosition = scrubbing?.let { (it * duration).toLong() }
        ?: interpolated
    Column(Modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        LinearSeekBar(
            fraction = (shownPosition.toFloat() / duration).coerceIn(0f, 1f),
            contentDescription = seekLabel,
            onSeekFraction = { fraction ->
                scrubbing = fraction
                onSeek((fraction * duration).toLong())
                scrubbing = null
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(13.3.dp),
        )
        Box {
        Row(
            Modifier
                .fillMaxWidth()
                .height(72.dp)
                // Whole bar incl. cover is the gesture zone. Tap opens
                // (delayed only while a double-tap could still land);
                // transport buttons consume their own presses first.
                .coverGestures(
                    enabled = gesturesEnabled,
                    actions = gestureActions,
                    onAction = onGestureAction,
                    onVolumeSteps = onVolumeSteps,
                    onTempoSteps = onTempoSteps,
                    onTap = onOpen,
                )
                .padding(horizontal = 5.3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(track.artworkUri, null, Modifier.size(56.dp), requestSizePx = 160)
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp),
            ) {
                Text(
                    text = track.title,
                    fontSize = 14.7.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // Artist and album on their own lines (three-line
                // mini-player); a blank field drops its line instead of
                // showing a placeholder. Position lives on the seek bar
                // above and in now-playing.
                if (track.artistDisplay.isNotBlank()) {
                    Text(
                        text = track.artistDisplay,
                        fontSize = 10.7.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (track.album.isNotBlank()) {
                    Text(
                        text = track.album,
                        fontSize = 10.7.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // Physical transport order in every language (RTL-safe).
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalLayoutDirection provides
                    androidx.compose.ui.unit.LayoutDirection.Ltr,
            ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPrevious, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Filled.SkipPrevious,
                    contentDescription = stringResource(R.string.mini_previous),
                    modifier = Modifier.size(24.dp),
                )
            }
            IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(37.3.dp)) {
                Icon(
                    if (playback.isPlaying) Icons.Filled.Pause
                    else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(
                        if (playback.isPlaying) R.string.mini_pause
                        else R.string.mini_play,
                    ),
                    tint = if (playback.isPlaying) {
                        NavoraIdentity.LiveRed
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.size(28.dp),
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Filled.SkipNext,
                    contentDescription = stringResource(R.string.mini_next),
                    modifier = Modifier.size(24.dp),
                )
            }
            }
            }
        }
        GestureFeedbackOverlay(
            feedback = gestureFeedback,
            modifier = Modifier.align(Alignment.Center),
        )
        }
    }
}

