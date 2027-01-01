package io.github.asterlywin.navora.feature.settings

import android.content.Context
import android.os.PowerManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.domain.UpdateRelease
import io.github.asterlywin.navora.core.media.LanguageIndexEntry
import io.github.asterlywin.navora.core.dspmath.EqQuality
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import io.github.asterlywin.navora.core.model.FolderExclusions
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.model.ProxyType
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.AppFont
import io.github.asterlywin.navora.core.settingsschema.AppLanguage
import io.github.asterlywin.navora.core.settingsschema.ButtonAction
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.settingsschema.GestureSlot
import io.github.asterlywin.navora.core.settingsschema.LayoutForce
import io.github.asterlywin.navora.core.settingsschema.LayoutSkin
import io.github.asterlywin.navora.core.settingsschema.spec
import io.github.asterlywin.navora.core.settingsschema.NotificationButton
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.ReadyTheme
import io.github.asterlywin.navora.core.settingsschema.ScreenOrientation
import io.github.asterlywin.navora.core.settingsschema.StartAction
import io.github.asterlywin.navora.core.settingsschema.effectiveStartAction
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.settingsschema.UserAgentChoice
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import io.github.asterlywin.navora.core.ui.MaskEmblem
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.NavoraDialog

/** Update flow states, driven by the app layer (unchanged from phase 7). */
@Composable
internal fun UpdateBlock(
    updateState: UpdateUiState,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: (UpdateRelease) -> Unit,
    onInstallUpdate: () -> Unit,
) {
    when (val state = updateState) {
        UpdateUiState.Idle -> Button(
            onClick = onCheckUpdate,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.update_check)) }
        UpdateUiState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.update_checking))
        }
        is UpdateUiState.UpToDate -> Column {
            Text(
                text = stringResource(
                    R.string.update_up_to_date, state.currentVersion,
                ),
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.size(8.dp))
            Button(onClick = onCheckUpdate, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.update_check))
            }
        }
        is UpdateUiState.Available -> Column {
            Text(
                text = stringResource(
                    R.string.update_available, state.release.versionName,
                ),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (state.release.notes.isNotBlank()) {
                Spacer(Modifier.size(8.dp))
                Text(
                    text = state.release.notes.take(1000),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(12.dp))
            Button(
                onClick = { onDownloadUpdate(state.release) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.update_download)) }
            Text(
                text = stringResource(R.string.update_verify_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        UpdateUiState.Downloading -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.update_downloading))
        }
        is UpdateUiState.Ready -> Column {
            Text(
                text = stringResource(R.string.update_ready, state.release.versionName),
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.size(12.dp))
            Button(onClick = onInstallUpdate, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.update_install))
            }
        }
        is UpdateUiState.Failed -> Column {
            Text(
                text = stringResource(state.messageRes),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.size(8.dp))
            Button(onClick = onCheckUpdate, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.update_check))
            }
        }
    }
}

/** Update flow state shown in settings; driven by the app layer. */
sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val currentVersion: String) : UpdateUiState
    data class Available(val release: UpdateRelease) : UpdateUiState
    data object Downloading : UpdateUiState
    data class Ready(val release: UpdateRelease) : UpdateUiState
    data class Failed(val messageRes: Int) : UpdateUiState
}


/**
 * Button action labels (volume double-press, headset presses). Reuses
 * the gesture action strings: same actions, same words, fa/en parity
 * already held by those entries.
 */
internal fun ButtonAction.labelRes(): Int = when (this) {
    ButtonAction.NONE -> R.string.gesture_action_none
    ButtonAction.PLAY_PAUSE -> R.string.gesture_action_play_pause
    ButtonAction.NEXT -> R.string.gesture_action_next
    ButtonAction.PREVIOUS -> R.string.gesture_action_previous
    ButtonAction.SEEK_FORWARD -> R.string.gesture_action_seek_forward
    ButtonAction.SEEK_BACK -> R.string.gesture_action_seek_backward
    ButtonAction.STOP -> R.string.gesture_action_stop
    ButtonAction.FAVORITE -> R.string.gesture_action_favorite
}

/** W6 gesture action labels (settings Control > Gestures). */
internal fun GestureAction.labelRes(): Int = when (this) {
    GestureAction.NONE -> R.string.gesture_action_none
    GestureAction.PLAY_PAUSE -> R.string.gesture_action_play_pause
    GestureAction.NEXT_TRACK -> R.string.gesture_action_next
    GestureAction.PREVIOUS_TRACK -> R.string.gesture_action_previous
    GestureAction.NEXT_ALBUM -> R.string.gesture_action_next_album
    GestureAction.PREVIOUS_ALBUM -> R.string.gesture_action_previous_album
    GestureAction.SEEK_FORWARD -> R.string.gesture_action_seek_forward
    GestureAction.SEEK_BACKWARD -> R.string.gesture_action_seek_backward
    GestureAction.RESTART_TRACK -> R.string.gesture_action_restart
    GestureAction.TOGGLE_SHUFFLE -> R.string.gesture_action_shuffle
    GestureAction.CYCLE_REPEAT -> R.string.gesture_action_repeat
    GestureAction.ADD_BOOKMARK -> R.string.gesture_action_bookmark
    GestureAction.TOGGLE_FAVORITE -> R.string.gesture_action_favorite
    GestureAction.SEND_TO_PLAYLIST -> R.string.gesture_action_send_playlist
    GestureAction.GO_TO_LIBRARY -> R.string.gesture_action_go_library
    GestureAction.GO_TO_PLAYLISTS -> R.string.gesture_action_go_playlists
    GestureAction.CLOSE_PLAYER -> R.string.gesture_action_close_player
    GestureAction.STOP -> R.string.gesture_action_stop
    GestureAction.VOLUME -> R.string.gesture_action_volume
    GestureAction.TEMPO -> R.string.gesture_action_tempo
}

