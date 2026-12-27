package io.github.asterlywin.navora.core.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.asterlywin.navora.core.settingsschema.GestureAction

/**
 * One gesture-feedback flash: what fired, plus the resulting value when
 * there is one (volume %, tempo x, seek target time). [id] distinguishes
 * consecutive flashes of the same action so the host's auto-hide timer
 * restarts instead of cutting the second one short. The host owns the
 * state and the auto-hide; surfaces only render [GestureFeedbackOverlay].
 */
data class GestureFeedback(
    val action: GestureAction,
    val valueText: String? = null,
    /** Direction for volume/tempo icon choice; 0 = neutral. */
    val direction: Int = 0,
    val id: Long = System.nanoTime(),
)

/**
 * Identity-styled feedback pill (deep black card, silver edge, sharp
 * corner, spare red only on the value): icon + localized action label +
 * value. Rendered centred over the cover / mini-player by the host
 * surface; never intercepts touches.
 */
@Composable
fun GestureFeedbackOverlay(
    feedback: GestureFeedback?,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = feedback != null,
        enter = fadeIn() + scaleIn(initialScale = 0.9f),
        exit = fadeOut() + scaleOut(targetScale = 0.9f),
        modifier = modifier,
    ) {
        // Keep rendering the last feedback through the exit animation.
        val shown = feedback ?: return@AnimatedVisibility
        Column(
            Modifier
                .testTag("gesture_feedback")
                .clip(RoundedCornerShape(6.dp))
                .background(NavoraIdentity.Card.copy(alpha = 0.92f))
                .border(1.dp, NavoraIdentity.Border, RoundedCornerShape(6.dp))
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            when (shown.action) {
                GestureAction.NEXT_TRACK, GestureAction.NEXT_ALBUM ->
                    SkipGlyph(
                        next = true,
                        slide = rememberSkipSlideState(),
                        sizeDp = 34.dp,
                        tint = NavoraIdentity.Silver,
                    )
                GestureAction.PREVIOUS_TRACK,
                GestureAction.PREVIOUS_ALBUM ->
                    SkipGlyph(
                        next = false,
                        slide = rememberSkipSlideState(),
                        sizeDp = 34.dp,
                        tint = NavoraIdentity.Silver,
                    )
                else -> Icon(
                    imageVector = shown.action.feedbackIcon(shown.direction),
                    contentDescription = null,
                    tint = NavoraIdentity.Silver,
                    modifier = Modifier.size(34.dp),
                )
            }
            Text(
                text = stringResource(shown.action.feedbackLabelRes()),
                color = NavoraIdentity.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            if (shown.valueText != null) {
                Text(
                    text = shown.valueText,
                    color = NavoraIdentity.LiveRed,
                    fontSize = 15.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun GestureAction.feedbackIcon(direction: Int): ImageVector =
    when (this) {
        GestureAction.NONE -> Icons.Filled.PlayArrow
        // direction: +1 = now playing, -1 = now paused.
        GestureAction.PLAY_PAUSE ->
            if (direction < 0) Icons.Filled.PlayArrow else Icons.Filled.Pause
        GestureAction.NEXT_TRACK -> Icons.Filled.SkipNext
        GestureAction.PREVIOUS_TRACK -> Icons.Filled.SkipPrevious
        GestureAction.NEXT_ALBUM -> Icons.Filled.SkipNext
        GestureAction.PREVIOUS_ALBUM -> Icons.Filled.SkipPrevious
        GestureAction.SEEK_FORWARD -> Icons.Filled.FastForward
        GestureAction.SEEK_BACKWARD -> Icons.Filled.FastRewind
        GestureAction.RESTART_TRACK -> Icons.Filled.Replay
        GestureAction.TOGGLE_SHUFFLE -> Icons.Filled.Shuffle
        GestureAction.CYCLE_REPEAT -> Icons.Filled.Repeat
        GestureAction.ADD_BOOKMARK -> Icons.Filled.BookmarkAdd
        GestureAction.TOGGLE_FAVORITE -> Icons.Filled.Favorite
        GestureAction.SEND_TO_PLAYLIST ->
            Icons.AutoMirrored.Filled.PlaylistAdd
        GestureAction.GO_TO_LIBRARY -> Icons.Filled.LibraryMusic
        GestureAction.GO_TO_PLAYLISTS -> Icons.Filled.QueueMusic
        GestureAction.CLOSE_PLAYER -> Icons.Filled.KeyboardArrowDown
        GestureAction.STOP -> Icons.Filled.Stop
        GestureAction.VOLUME ->
            if (direction < 0) Icons.Filled.VolumeDown
            else Icons.Filled.VolumeUp
        GestureAction.TEMPO -> Icons.Filled.Speed
    }

private fun GestureAction.feedbackLabelRes(): Int = when (this) {
    GestureAction.NONE -> R.string.gesture_feedback_none
    GestureAction.PLAY_PAUSE -> R.string.gesture_feedback_play_pause
    GestureAction.NEXT_TRACK -> R.string.gesture_feedback_next
    GestureAction.PREVIOUS_TRACK -> R.string.gesture_feedback_previous
    GestureAction.NEXT_ALBUM -> R.string.gesture_feedback_next_album
    GestureAction.PREVIOUS_ALBUM -> R.string.gesture_feedback_previous_album
    GestureAction.SEEK_FORWARD -> R.string.gesture_feedback_seek_forward
    GestureAction.SEEK_BACKWARD -> R.string.gesture_feedback_seek_backward
    GestureAction.RESTART_TRACK -> R.string.gesture_feedback_restart
    GestureAction.TOGGLE_SHUFFLE -> R.string.gesture_feedback_shuffle
    GestureAction.CYCLE_REPEAT -> R.string.gesture_feedback_repeat
    GestureAction.ADD_BOOKMARK -> R.string.gesture_feedback_bookmark
    GestureAction.TOGGLE_FAVORITE -> R.string.gesture_feedback_favorite
    GestureAction.SEND_TO_PLAYLIST -> R.string.gesture_feedback_send_playlist
    GestureAction.GO_TO_LIBRARY -> R.string.gesture_feedback_go_library
    GestureAction.GO_TO_PLAYLISTS -> R.string.gesture_feedback_go_playlists
    GestureAction.CLOSE_PLAYER -> R.string.gesture_feedback_close_player
    GestureAction.STOP -> R.string.gesture_feedback_stop
    GestureAction.VOLUME -> R.string.gesture_feedback_volume
    GestureAction.TEMPO -> R.string.gesture_feedback_tempo
}
