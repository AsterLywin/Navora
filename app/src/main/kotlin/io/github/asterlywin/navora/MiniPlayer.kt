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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.ui.Artwork
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.LinearSeekBar
import io.github.asterlywin.navora.core.ui.LocalLayoutSkinSpec
import io.github.asterlywin.navora.core.ui.GestureFeedback
import io.github.asterlywin.navora.core.ui.GestureFeedbackOverlay
import io.github.asterlywin.navora.core.ui.coverGestures
import io.github.asterlywin.navora.core.ui.DiscPlayButton
import io.github.asterlywin.navora.core.ui.SkipGlyph
import io.github.asterlywin.navora.core.ui.discProgressFraction
import io.github.asterlywin.navora.core.ui.rememberInterpolatedPositionMs
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import io.github.asterlywin.navora.core.ui.rememberSkipSlideState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch


/**
 * Mini-player in the AIMP shell: linear seek full width above the bar
 * (CLASSIC skin: seek 13.3dp, bar 72dp, cover 56dp, three text lines,
 * prev/next 32dp, play 37.3dp; other layout skins resize/hide lines),
 * on the same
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
    val skin = LocalLayoutSkinSpec.current
    val seekLabel = stringResource(R.string.mini_seek)
    val duration = playback.durationMs.coerceAtLeast(1L)
    // Keyed by track: a scrub fraction left over from the previous track
    // must not be applied to the next one.
    var scrubbing by remember(track.id) { mutableStateOf<Float?>(null) }
    val miniScope = rememberCoroutineScope()
    val prevSlide = rememberSkipSlideState()
    val nextSlide = rememberSkipSlideState()
    val reducedMotion = rememberReducedMotion()
    val interpolated = rememberInterpolatedPositionMs(
        positionMs = playback.positionMs,
        isPlaying = playback.isPlaying,
        durationMs = playback.durationMs,
        speed = speed,
        resetKey = track.id,
        sampledAtUptimeMs = playback.positionSampledAtUptimeMs,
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
                .height(skin.miniSeekHeightDp.dp),
        )
        Box {
        Row(
            Modifier
                .fillMaxWidth()
                .height(skin.miniHeightDp.dp)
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
            Artwork(
                track.artworkUri, null, Modifier.size(skin.miniCoverDp.dp),
                requestSizePx = 160,
                cornerDp = skin.cornerDp.coerceAtMost(6f),
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp),
            ) {
                Text(
                    text = track.title,
                    fontSize = skin.miniTitleSp.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // Artist and album on their own lines (three-line
                // mini-player); a blank field drops its line instead of
                // showing a placeholder. Position lives on the seek bar
                // above and in now-playing.
                if (skin.miniShowArtistLine && track.artistDisplay.isNotBlank()) {
                    Text(
                        text = track.artistDisplay,
                        fontSize = skin.miniSubtitleSp.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (skin.miniShowAlbumLine && track.album.isNotBlank()) {
                    Text(
                        text = track.album,
                        fontSize = skin.miniSubtitleSp.sp,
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
            val miniPreviousDesc = stringResource(R.string.mini_previous)
            val miniNextDesc = stringResource(R.string.mini_next)
            Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = {
                    onPrevious()
                    miniScope.launch {
                        prevSlide.trigger(false, reducedMotion)
                    }
                },
                modifier = Modifier.size(skin.miniTransportButtonDp.dp),
            ) {
                SkipGlyph(
                    next = false,
                    slide = prevSlide,
                    sizeDp = 24.dp,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics {
                        contentDescription = miniPreviousDesc
                    },
                )
            }
            DiscPlayButton(
                isPlaying = playback.isPlaying,
                isBuffering = playback.isBuffering,
                progress = {
                    discProgressFraction(interpolated, playback.durationMs)
                },
                contentDescription = stringResource(
                    if (playback.isPlaying) R.string.mini_pause
                    else R.string.mini_play,
                ),
                sizeDp = skin.miniPlayButtonDp.dp,
                onClick = onTogglePlayPause,
            )
            IconButton(
                onClick = {
                    onNext()
                    miniScope.launch {
                        nextSlide.trigger(true, reducedMotion)
                    }
                },
                modifier = Modifier.size(skin.miniTransportButtonDp.dp),
            ) {
                SkipGlyph(
                    next = true,
                    slide = nextSlide,
                    sizeDp = 24.dp,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics {
                        contentDescription = miniNextDesc
                    },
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

