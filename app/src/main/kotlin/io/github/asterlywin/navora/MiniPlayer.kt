package io.github.asterlywin.navora
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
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
import io.github.asterlywin.navora.core.ui.PlaybackPositionSample
import io.github.asterlywin.navora.core.ui.rememberInterpolatedPositionState
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import io.github.asterlywin.navora.core.ui.rememberSkipSlideState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch


/**
 * Mini-player in the reference player shell: linear seek full width above the bar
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
    // Chrome state with the position zeroed + distinct: the 2x/s
    // position ticks must not recompose the whole mini-player. Ticks
    // go into a holder (written from the collector, never read in
    // composition) and reach only the seek/disc draw phases.
    val playback by remember(container) {
        container.controller.state
            .map { it.copy(positionMs = 0L, positionSampledAtUptimeMs = 0L) }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = remember(container) {
            container.controller.state.value.copy(
                positionMs = 0L, positionSampledAtUptimeMs = 0L,
            )
        },
    )
    val positionSampleState = remember(container) {
        mutableStateOf(
            container.controller.state.value.let { sample ->
                PlaybackPositionSample(
                    positionMs = sample.positionMs,
                    sampledAtUptimeMs = sample.positionSampledAtUptimeMs,
                    isPlaying = sample.isPlaying,
                    durationMs = sample.durationMs,
                    speed = speed,
                    resetKey = sample.currentTrack?.id,
                )
            },
        )
    }
    LaunchedEffect(container, speed) {
        container.controller.state.collect { sample ->
            positionSampleState.value = PlaybackPositionSample(
                positionMs = sample.positionMs,
                sampledAtUptimeMs = sample.positionSampledAtUptimeMs,
                isPlaying = sample.isPlaying,
                durationMs = sample.durationMs,
                speed = speed,
                resetKey = sample.currentTrack?.id,
            )
        }
    }
    // Whole bar expands/fades in when the first track arrives and
    // collapses when playback clears, instead of the bottom bar
    // height jumping. Last playback is retained for the exit.
    val retainedPlayback = remember { mutableStateOf(playback) }
    if (playback.currentTrack != null) retainedPlayback.value = playback
    val hostReducedMotion = rememberReducedMotion()
    AnimatedVisibility(
        visible = playback.currentTrack != null,
        enter = if (hostReducedMotion) fadeIn(tween(0)) else
            expandVertically(tween(220)) + fadeIn(tween(200)),
        exit = if (hostReducedMotion) fadeOut(tween(0)) else
            shrinkVertically(tween(220)) + fadeOut(tween(180)),
    ) {
    MiniPlayer(
        positionSampleState = positionSampleState,
        playback = retainedPlayback.value,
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
}

@Composable
internal fun MiniPlayer(
    playback: io.github.asterlywin.navora.player.api.PlaybackState,
    /**
     * Live position ticks as state (host-fed); null falls back to the
     * position fields of [playback] for direct callers/tests.
     */
    positionSampleState: State<PlaybackPositionSample>? = null,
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
    // Interpolated position as state: read only inside the seek
    // bar's and disc's draw phases, never in this composition, so
    // the 20x/s steps do not recompose the bar/title/transport.
    val fallbackSampleState = rememberUpdatedState(
        PlaybackPositionSample(
            positionMs = playback.positionMs,
            sampledAtUptimeMs = playback.positionSampledAtUptimeMs,
            isPlaying = playback.isPlaying,
            durationMs = playback.durationMs,
            speed = speed,
            resetKey = track.id,
        ),
    )
    val interpolatedState = rememberInterpolatedPositionState(
        positionSampleState ?: fallbackSampleState,
    )
    // Scrub preview read here (user-driven, not tick-driven) so the
    // provider lambda below is recreated when it changes.
    val scrubFraction = scrubbing
    Column(Modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        LinearSeekBar(
            fractionProvider = {
                scrubFraction
                    ?: (interpolatedState.value.toFloat() / duration)
                        .coerceIn(0f, 1f)
            },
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
            // Track change: cover+title crossfade with a small
            // horizontal slide (same family as the player cover
            // carousel), instead of an abrupt swap.
            val previousTrack = remember { mutableStateOf(track) }
            val shownTrack = track
            AnimatedContent(
                targetState = track.id,
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else {
                        (slideInHorizontally(tween(200)) { it / 8 } +
                            fadeIn(tween(180))) togetherWith
                            (slideOutHorizontally(tween(200)) { -it / 8 } +
                                fadeOut(tween(150)))
                    }
                },
                label = "miniTrack",
            ) { trackId ->
            val displayTrack = if (trackId == shownTrack.id) {
                shownTrack
            } else {
                previousTrack.value
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(
                displayTrack.artworkUri, null,
                Modifier.size(skin.miniCoverDp.dp),
                requestSizePx = 160,
                cornerDp = skin.cornerDp.coerceAtMost(6f),
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp),
            ) {
                Text(
                    text = displayTrack.title,
                    fontSize = skin.miniTitleSp.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // Artist and album on their own lines (three-line
                // mini-player); a blank field drops its line instead of
                // showing a placeholder. Position lives on the seek bar
                // above and in now-playing.
                if (skin.miniShowArtistLine && displayTrack.artistDisplay.isNotBlank()) {
                    Text(
                        text = displayTrack.artistDisplay,
                        fontSize = skin.miniSubtitleSp.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (skin.miniShowAlbumLine && displayTrack.album.isNotBlank()) {
                    Text(
                        text = displayTrack.album,
                        fontSize = skin.miniSubtitleSp.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            }
            }
            LaunchedEffect(shownTrack.id) {
                kotlinx.coroutines.delay(240)
                previousTrack.value = shownTrack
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
                    // Read in DiscPlayButton's Canvas draw phase.
                    scrubFraction ?: discProgressFraction(
                        interpolatedState.value, playback.durationMs,
                    )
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

