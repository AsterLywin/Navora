package io.github.asterlywin.navora.feature.nowplaying

import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.model.Bookmark
import kotlinx.coroutines.flow.flowOf
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.ui.Artwork
import io.github.asterlywin.navora.core.ui.ArtworkPlaceholder
import io.github.asterlywin.navora.core.ui.MaskDiscEmblem
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.ShadowShards
import io.github.asterlywin.navora.core.ui.LocalIsTabletLayout
import io.github.asterlywin.navora.core.ui.LocalLayoutSkinSpec
import io.github.asterlywin.navora.core.ui.WaveformSeekBar
import io.github.asterlywin.navora.core.ui.WaveformZoom
import io.github.asterlywin.navora.core.ui.SpeedRuler
import io.github.asterlywin.navora.core.ui.WaveformPeaksState
import io.github.asterlywin.navora.core.ui.prefetchWaveformPeaks
import io.github.asterlywin.navora.core.ui.LongPressGuide
import io.github.asterlywin.navora.core.ui.preloadArtwork
import io.github.asterlywin.navora.core.ui.rememberTagEditWithConsent
import io.github.asterlywin.navora.core.ui.rememberWaveformPeaks
import io.github.asterlywin.navora.core.ui.GestureFeedback
import io.github.asterlywin.navora.core.ui.GestureFeedbackOverlay
import io.github.asterlywin.navora.core.ui.NavoraDropdownMenu
import io.github.asterlywin.navora.core.ui.TransportSeek
import io.github.asterlywin.navora.core.ui.CarouselDragCallbacks
import io.github.asterlywin.navora.core.ui.CloseDragCallbacks
import io.github.asterlywin.navora.core.ui.HorizontalCloseDragCallbacks
import io.github.asterlywin.navora.core.ui.PlayerSheetState
import io.github.asterlywin.navora.core.ui.playerSheetCover
import io.github.asterlywin.navora.core.ui.coverGestures
import io.github.asterlywin.navora.core.ui.dragDownToClose
import io.github.asterlywin.navora.core.ui.transportHold
import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.EqualizerPreset
import io.github.asterlywin.navora.core.settingsschema.DEFAULT_GESTURE_ACTIONS
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.settingsschema.GestureSlot
import io.github.asterlywin.navora.core.ui.formatDuration
import io.github.asterlywin.navora.core.ui.LYRICS_POSITION_STEP_MS
import io.github.asterlywin.navora.core.ui.DiscPlayButton
import io.github.asterlywin.navora.core.ui.SkipGlyph
import io.github.asterlywin.navora.core.ui.discProgressFraction
import io.github.asterlywin.navora.core.ui.PlaybackPositionSample
import io.github.asterlywin.navora.core.ui.elapsedWholeSeconds
import io.github.asterlywin.navora.core.ui.rememberInterpolatedPositionState
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import io.github.asterlywin.navora.core.ui.AnimatedOverlay
import io.github.asterlywin.navora.core.ui.pulseOnChange
import io.github.asterlywin.navora.core.ui.rememberSkipSlideState
import io.github.asterlywin.navora.core.ui.NavoraDialog
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.RepeatMode
import io.github.asterlywin.navora.core.lyrics.LrcParser
import io.github.asterlywin.navora.core.lyrics.LyricsDisplayMode
import io.github.asterlywin.navora.core.lyrics.LyricsDocument
import io.github.asterlywin.navora.core.lyrics.LyricsTranslationAligner
import io.github.asterlywin.navora.core.lyrics.isRtlText
import io.github.asterlywin.navora.core.lyrics.LyricsWordTiming
import io.github.asterlywin.navora.core.lyrics.OnlineLyricsCandidate
import io.github.asterlywin.navora.core.lyrics.OnlineLyricsError
import io.github.asterlywin.navora.core.lyrics.OnlineLyricsResult
import android.net.Uri
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import io.github.asterlywin.navora.core.media.LyricsSidecarWriter
import io.github.asterlywin.navora.core.media.SidecarWriteOutcome
import io.github.asterlywin.navora.core.media.TagChanges
import io.github.asterlywin.navora.core.media.TagEditOutcome
import io.github.asterlywin.navora.core.media.TagEditor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * True when [bookmarks] holds at least one user (non-auto) bookmark
 * for [trackId] — the filled-bookmark icon state. Auto resume
 * bookmarks never fill it.
 */
internal fun hasUserBookmark(bookmarks: List<Bookmark>, trackId: Long): Boolean =
    bookmarks.any { it.trackId == trackId && !it.isAuto }

/**
 * Carousel direction sign: +1 = next/forward (entering cover comes
 * from the physical right, exiting leaves left), -1 = previous.
 * THE one place to flip if the preview verdict reverses direction.
 */
internal const val CAROUSEL_FORWARD_SIGN = 1

/** Visible air gap between carousel covers (mock proportion). */
internal const val CAROUSEL_GAP_DP = 20f

/** Carousel duration; standard easing, no bounce. */
internal const val CAROUSEL_DURATION_MS = 400

/**
 * Direction from a queue-index change. Wrap-around is honoured
 * (last -> first is forward, first -> last is backward); same index
 * or unknowable positions default forward. Repeat-one keeps the same
 * track id, so AnimatedContent never animates it at all.
 */
internal fun carouselDirection(
    previousIndex: Int,
    newIndex: Int,
    queueSize: Int,
): Int = when {
    queueSize > 1 && previousIndex == queueSize - 1 && newIndex == 0 ->
        CAROUSEL_FORWARD_SIGN
    queueSize > 1 && previousIndex == 0 && newIndex == queueSize - 1 ->
        -CAROUSEL_FORWARD_SIGN
    newIndex < previousIndex -> -CAROUSEL_FORWARD_SIGN
    else -> CAROUSEL_FORWARD_SIGN
}

/** Slide + slight scale/fade carousel transition (title: smaller). */
internal fun carouselTransition(
    direction: Int,
    title: Boolean = false,
    gapPx: Int = 0,
): androidx.compose.animation.ContentTransform {
    if (direction == 0) {
        return fadeIn(tween(CAROUSEL_DURATION_MS)) togetherWith
            fadeOut(tween(CAROUSEL_DURATION_MS))
    }
    if (title) {
        // Sequenced, not simultaneous: the old title fades out fast
        // while sliding a third of the width, the new one fades in
        // after a short delay. Equal 400ms crossfades at width/4
        // left both titles semi-transparent on top of each other
        // (the Dernière Danse overlap in Aster's test6 video).
        // Clipped size transform keeps the block height stable.
        return (
            slideInHorizontally(
                tween(300, delayMillis = 70),
            ) { width -> direction * width / 3 } +
                fadeIn(tween(260, delayMillis = 70))
            ) togetherWith (
            slideOutHorizontally(tween(220)) { width ->
                -direction * width / 3
            } + fadeOut(tween(150))
            )
    }
    val enterFrom = { width: Int -> direction * (width + gapPx) }
    val exitTo = { width: Int -> -direction * (width + gapPx) }
    return (
        slideInHorizontally(tween(CAROUSEL_DURATION_MS), enterFrom) +
            fadeIn(tween(CAROUSEL_DURATION_MS)) +
            scaleIn(tween(CAROUSEL_DURATION_MS), initialScale = 0.82f)
        ) togetherWith (
        slideOutHorizontally(tween(CAROUSEL_DURATION_MS), exitTo) +
            fadeOut(tween(CAROUSEL_DURATION_MS)) +
            scaleOut(tween(CAROUSEL_DURATION_MS), targetScale = 0.82f)
        )
}

/** Drag commit threshold: fraction of cover width. */
internal const val CAROUSEL_COMMIT_FRACTION = 0.28f

/** Drag fling commit velocity, in cover-widths per second. */
internal const val CAROUSEL_FLING_WIDTHS_PER_SEC = 1.5f

/** Queue-edge rubber-band resistance factor. */
internal const val CAROUSEL_RUBBER_BAND = 0.35f

/**
 * Drag only while the direction's swipe slot still holds its track
 * action; a reassigned slot keeps its action and the cover stays.
 */
internal fun carouselCanDrag(
    next: Boolean,
    actions: Map<GestureSlot, GestureAction>,
): Boolean = if (next) {
    actions[GestureSlot.SWIPE_RIGHT_TO_LEFT] == GestureAction.NEXT_TRACK
} else {
    actions[GestureSlot.SWIPE_LEFT_TO_RIGHT] ==
        GestureAction.PREVIOUS_TRACK
}

/** Neighbor in drag direction; wraps only under repeat-all. */
internal fun carouselNeighbor(
    queue: List<Track>,
    currentIndex: Int,
    next: Boolean,
    repeatAll: Boolean,
): Track? {
    if (queue.isEmpty() || currentIndex !in queue.indices) return null
    val index = if (next) currentIndex + 1 else currentIndex - 1
    return when {
        index in queue.indices -> queue[index]
        repeatAll && queue.size > 1 ->
            queue[if (next) 0 else queue.lastIndex]
        else -> null
    }
}

/** Rubber-banded offset at a queue edge (no neighbor to peek). */
internal fun carouselEffectiveOffsetPx(
    rawDragPx: Float,
    hasNeighbor: Boolean,
): Float = if (hasNeighbor) rawDragPx else rawDragPx * CAROUSEL_RUBBER_BAND

/**
 * Release decision: commit past the width threshold, or on a fling
 * whose velocity runs in the drag direction. One commit per gesture
 * (the gesture layer reports release exactly once).
 */
internal fun carouselCommit(
    dxPx: Float,
    widthPx: Float,
    velocityXPxPerSec: Float,
): Boolean {
    if (widthPx <= 0f || dxPx == 0f) return false
    if (kotlin.math.abs(dxPx) >= CAROUSEL_COMMIT_FRACTION * widthPx) {
        return true
    }
    val fling = CAROUSEL_FLING_WIDTHS_PER_SEC * widthPx
    return kotlin.math.abs(velocityXPxPerSec) >= fling &&
        (velocityXPxPerSec > 0f) == (dxPx > 0f)
}


