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
import androidx.compose.ui.draw.clipToBounds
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
import io.github.asterlywin.navora.core.ui.artworkRequestBucket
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun NowPlayingScreen(
    controller: PlaybackController,
    onToggleFavorite: (Track) -> Unit,
    onOpenEqualizer: () -> Unit,
    modifier: Modifier = Modifier,
    repository: LibraryRepository? = null,
    onSmartShuffleChanged: (Boolean) -> Unit = {},
    /** Local lyrics loader (sidecar/embedded); null hides the lyrics button. */
    lyricsLoader: (suspend (Track) -> LyricsDocument?)? = null,
    showLyrics: Boolean = true,
    onOpenFileInfo: ((Track) -> Unit)? = null,
    /** Phase 7: fetch online lyrics (LRCLIB) for a track, on explicit tap. */
    onlineLyricsFetcher: (suspend (Track) -> OnlineLyricsResult)? = null,
    /** Applies a candidate the user picked by hand. */
    onlineLyricsAccept: (suspend (Track, OnlineLyricsCandidate) -> OnlineLyricsResult)? = null,
    /** Fetch online automatically when local lyrics are missing (opt-in). */
    onlineLyricsAuto: Boolean = false,
    /** Embeds shown lyrics into the audio file on explicit confirm. */
    tagEditor: TagEditor? = null,
    /** Saves shown lyrics as a `.lrc` next to the file on explicit confirm. */
    lyricsSidecarWriter: LyricsSidecarWriter? = null,
    /** Highlight the active line word by word. */
    wordByWordLyrics: Boolean = true,
    trackActions: io.github.asterlywin.navora.core.ui.TrackActionCallbacks? = null,
    /** Playback speed (settings-owned; W3 speed row cycles presets). */
    speed: Float = 1f,
    onSpeedChange: (Float) -> Unit = {},
    /** W6 cover gestures (audit §4-6); disabled = plain cover. */
    gesturesEnabled: Boolean = false,
    gestureActions: Map<GestureSlot, GestureAction> = DEFAULT_GESTURE_ACTIONS,
    onGestureAction: (GestureAction) -> Unit = {},
    onVolumeSteps: (Int) -> Unit = {},
    /** Tempo scroll steps (batch 3); host owns the real playback speed. */
    onTempoSteps: (Int) -> Unit = {},
    /** Gesture feedback flash owned by the host (auto-hide there). */
    gestureFeedback: GestureFeedback? = null,
    onGestureFeedback: (GestureFeedback) -> Unit = {},
    /** Configured seek step for transport hold-to-seek repeats. */
    seekStepSeconds: Int = 15,
    /** Live DSP state for the EQ long-press quick-effects menu. */
    dspSettings: DspSettings? = null,
    onDspSettingsChange: (DspSettings) -> Unit = {},
    /** Full-resolution embedded cover loader; null = artworkUri only. */
    fullArtworkLoader: (suspend (Track) -> String?)? = null,
    /** W7 managers (audit G12); null = open as an overlay on this screen. */
    onOpenQueueManager: (() -> Unit)? = null,
    onOpenBookmarkManager: (() -> Unit)? = null,
    /** Hamburger: open the shell drawer; null hides the button. */
    onOpenDrawer: (() -> Unit)? = null,
    /** Overflow "go to album"; null (or a blank album) hides the item. */
    onGoToAlbum: ((Track) -> Unit)? = null,
    /**
     * Overflow "go to playlist": the host shows the queue/playlist
     * manager; null falls back to the queue manager overlay here.
     */
    onGoToPlaylist: (() -> Unit)? = null,
    /** Drag-down on player chrome / swipe-down closes to content. */
    onClosePlayer: (() -> Unit)? = null,
    /**
     * Interactive sheet close: drag callbacks driving the host's
     * player sheet. Chrome drag-down only (top bar / title row):
     * a drag starting on the cover is volume in both directions
     * and never closes. Release decides close vs spring-back.
     * Null keeps the old threshold-fire close.
     */
    closeDrag: CloseDragCallbacks? = null,
    /** Horizontal swipe-to-close from non-cover areas (second mode). */
    horizontalCloseDrag: HorizontalCloseDragCallbacks? = null,
    /** Sheet state for the cover depth scale; null = no scaling. */
    sheetState: PlayerSheetState? = null,
) {
    // Chrome state with the position zeroed + distinct: the service
    // ticks position 2x/s, and collecting the raw state recomposed
    // this whole screen (cover, title, transport) on every tick.
    // Position ticks go into a holder instead — written from the
    // collector below, never read in this composition — and reach
    // only the seek/disc/lyrics leaves as State, where they are read
    // in draw phases or behind derivedStateOf gates. Everything else
    // (queue, shuffle/repeat, A-B, sleep, stream title, duration)
    // still flows through [state] exactly as before.
    val state by remember(controller) {
        controller.state
            .map { it.copy(positionMs = 0L, positionSampledAtUptimeMs = 0L) }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = remember(controller) {
            controller.state.value.copy(
                positionMs = 0L, positionSampledAtUptimeMs = 0L,
            )
        },
    )
    val positionSampleState = remember(controller) {
        mutableStateOf(
            controller.state.value.let { sample ->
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
    LaunchedEffect(controller, speed) {
        controller.state.collect { sample ->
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
    val track = state.currentTrack
    // Layout skin dimensions (CLASSIC = the shipped classic-structure
    // player). Gestures/swipe-close below are skin-independent.
    val skin = LocalLayoutSkinSpec.current
    var queueOpen by rememberSaveable(key = "navora.nowplaying.NowPlayingScreen.queueOpen") { mutableStateOf(false) }
    var tabName by rememberSaveable(key = "navora.nowplaying.NowPlayingScreen.tabName") { mutableStateOf(NowPlayingTab.INFO.name) }
    // classic-style inline lyrics: single tap on the pill swaps the
    // title block for the current lines in place; only long-press
    // opens the full lyrics section (Aster: no double-tap). Persists
    // across track changes and process death (saveable), like tab.
    var inlineLyrics by rememberSaveable(key = "navora.nowplaying.NowPlayingScreen.inlineLyrics") { mutableStateOf(false) }
    // Cover/root bounds for close-drag arbitration: a drag starting
    // on the cover belongs to the cover (volume/carousel), never to
    // either close mode. Plain vars: read only in gesture callbacks.
    val coverBoundsHolder = remember { arrayOfNulls<Rect>(1) }
    val rootBoundsHolder = remember { arrayOfNulls<Rect>(1) }
    // Swallow the second tap of a double-tap for 300ms after an
    // accepted pill tap: double-tap does nothing special (one
    // toggle, no flicker) and single tap stays instant (no
    // double-tap window delay, which onDoubleTap would impose).
    val pillTapGuard = remember { mutableStateOf(false) }
    val tab = NowPlayingTab.entries.firstOrNull { it.name == tabName }
        ?: NowPlayingTab.INFO
    var bookmarksOpen by rememberSaveable(key = "navora.nowplaying.NowPlayingScreen.bookmarksOpen") { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    // Transport hold-to-seek: -1/+1 while prev/next is held, else 0.
    var seekHoldDirection by remember { mutableStateOf(0) }
    LaunchedEffect(seekHoldDirection) {
        val direction = seekHoldDirection
        if (direction == 0) return@LaunchedEffect
        var tick = 0
        while (true) {
            val current = controller.state.value
            val step = TransportSeek.stepMs(
                seekStepSeconds.coerceIn(5, 60) * 1_000L, tick,
            )
            val target = (current.positionMs + direction * step)
                .coerceIn(0L, current.durationMs.coerceAtLeast(0L))
            controller.seekTo(target)
            onGestureFeedback(
                GestureFeedback(
                    action = if (direction > 0) {
                        GestureAction.SEEK_FORWARD
                    } else {
                        GestureAction.SEEK_BACKWARD
                    },
                    valueText = formatDuration(target),
                    direction = direction,
                ),
            )
            tick++
            delay(TransportSeek.REPEAT_MS)
        }
    }
    val bookmarkAddedMessage = stringResource(R.string.bookmark_added)
    val bookmarkRemovedMessage = stringResource(R.string.bookmark_removed)
    val bookmarkUndoLabel = stringResource(R.string.bookmark_undo)
    val bookmarkSaveFailedMessage =
        stringResource(R.string.bookmark_save_failed)
    val bookmarkRemoveFailedMessage =
        stringResource(R.string.bookmark_remove_failed)
    // Bookmark icon state: filled red (like the heart) while the
    // current track has at least one USER bookmark, outline when
    // none. Observed live, so adding one here, returning to a
    // bookmarked track, and deleting the last one in the manager all
    // flip it immediately. Tap toggles: outline adds at the position,
    // filled removes the track's user bookmarks (with undo).
    val trackBookmarks by remember(repository, track?.id) {
        val repo = repository
        val id = track?.id
        if (repo != null && id != null) {
            repo.observeBookmarksForTrack(id)
        } else {
            flowOf(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val hasBookmark = track != null &&
        hasUserBookmark(trackBookmarks, track.id)
    var scrubbing by remember(track?.id) { mutableStateOf<Float?>(null) }
    // MediaStore's albumart URI serves a downscaled thumbnail, which is
    // what made the big cover look blurry; the embedded picture is the
    // full-resolution source. Load it per track, fall back to the
    // thumbnail URI while loading / when the file has no embedded art.
    var fullArtworkUri by remember(track?.id, track?.uri) {
        mutableStateOf<String?>(null)
    }
    LaunchedEffect(track?.id, track?.uri, fullArtworkLoader) {
        val current = track ?: return@LaunchedEffect
        val loader = fullArtworkLoader ?: return@LaunchedEffect
        fullArtworkUri = runCatching { loader(current) }.getOrNull()
    }
    val coverUri = fullArtworkUri ?: track?.artworkUri
    // Carousel direction from the queue-index change (next = forward:
    // cover exits left, enters from right — physical LTR transport
    // order in every language). Flip CAROUSEL_FORWARD_SIGN alone if
    // the preview verdict ever reverses it.
    // Synchronous float state, written in the pointer event:
    // Animatable + scope.launch { snapTo() } per touch sample
    // queued a coroutine per move and the cover trailed the
    // finger (same lag class as the player sheet close).
    val dragOffset = remember { mutableFloatStateOf(0f) }
    var dragSettleGeneration by remember { mutableStateOf(0) }
    var dragCommitTrackId by remember { mutableStateOf<Long?>(null) }
    var lastCarouselIndex by remember { mutableStateOf(state.currentIndex) }
    var lastCarouselTrackId by remember { mutableStateOf(track?.id) }
    val carouselDirection = remember(track?.id) {
        if (track?.id == dragCommitTrackId) {
            0
        } else if (track?.id == lastCarouselTrackId) {
            0
        } else {
            carouselDirection(
                previousIndex = lastCarouselIndex,
                newIndex = state.currentIndex,
                queueSize = state.queue.size,
            )
        }
    }
    androidx.compose.runtime.SideEffect {
        lastCarouselIndex = state.currentIndex
        lastCarouselTrackId = track?.id
    }
    // Interactive drag carousel: offset follows the finger; commit
    // continues from the drag offset to full exit, then the track
    // changes with the AnimatedContent transition suppressed (the
    // peeked neighbor is already centered — no snap, no double anim).
    // Drag offset is read ONLY behind derived gates / in layer
    // lambdas: reading dragOffset.floatValue in composition recomposed
    // this whole screen on every drag frame (carousel hitch).
    val dragActiveState = remember {
        derivedStateOf { dragOffset.floatValue != 0f }
    }
    val dragNextState = remember {
        derivedStateOf { dragOffset.floatValue < 0f }
    }
    val neighborTrack = carouselNeighbor(
        queue = state.queue,
        currentIndex = state.currentIndex,
        next = dragNextState.value,
        repeatAll = state.repeat == RepeatMode.ALL,
    )
    // Preload neighbor covers at player size after the transition
    // settles, so next/previous never decodes or swaps a
    // placeholder mid-animation. Embedded full art too: the
    // thumbnail -> full swap was a second hitch after landing.
    val preloadContext = androidx.compose.ui.platform.LocalContext.current
    // Same decode bucket the cover composable asks for (cover is
    // capped by screen width), so preload warms the right entry.
    val coverBucketPx = artworkRequestBucket(
        with(androidx.compose.ui.platform.LocalDensity.current) {
            (androidx.compose.ui.platform.LocalConfiguration.current
                .screenWidthDp - 32).dp.toPx()
        },
    )
    LaunchedEffect(track?.id, state.currentIndex, state.queue) {
        delay(CAROUSEL_DURATION_MS + 250L)
        listOf(true, false).forEach { next ->
            val neighbor = carouselNeighbor(
                queue = state.queue,
                currentIndex = state.currentIndex,
                next = next,
                repeatAll = state.repeat == RepeatMode.ALL,
            ) ?: return@forEach
            preloadArtwork(preloadContext, neighbor.artworkUri, coverBucketPx)
            val full = fullArtworkLoader?.let {
                runCatching { it(neighbor) }.getOrNull()
            }
            preloadArtwork(preloadContext, full, coverBucketPx)
        }
    }

    if (track == null) {
        Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            ShadowShards(Modifier.fillMaxSize())
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                MaskDiscEmblem(Modifier.size(120.dp))
                Spacer(Modifier.size(24.dp))
            Text(
                text = stringResource(R.string.nowplaying_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            }
        }
        return
    }

    Box(modifier.fillMaxSize()) {
        ShadowShards(Modifier.fillMaxSize())
        // Fixed player surface (the reference player model): no page scroll — cover/info
        // or lyrics live in the flexible middle, seek + transport are
        // always on screen. Only the lyrics list scrolls, internally.
        Column(
            Modifier.fillMaxSize()
                .onGloballyPositioned {
                    rootBoundsHolder[0] = it.boundsInRoot()
                }
                // Both close modes from non-cover areas. Root-level
                // with cover-bounds exclusion by start position;
                // children that claim a drag (seek, transport,
                // lyrics) also consume it before closing can steal.
                .dragDownToClose(
                    onClosePlayer != null,
                    closeDrag = closeDrag,
                    horizontalCloseDrag = horizontalCloseDrag,
                    excludeDown = { position ->
                        val cover = coverBoundsHolder[0]
                        val root = rootBoundsHolder[0]
                        cover != null && root != null &&
                            cover.translate(-root.left, -root.top)
                                .contains(position)
                    },
                ) {
                    onClosePlayer?.invoke()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar (the reference player layout, physical order in every language):
            // hamburger at the left, favorite / equalizer / sleep timer
            // at the right. Bookmark + overflow live by the title block.
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Ltr,
            ) {
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onOpenDrawer != null) {
                    IconButton(
                        onClick = onOpenDrawer,
                        modifier = Modifier.size(skin.playerTopButtonDp.dp),
                    ) {
                        Icon(
                            Icons.Filled.Menu,
                            contentDescription = stringResource(
                                R.string.nowplaying_open_menu,
                            ),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = { onToggleFavorite(track) },
                    modifier = Modifier.size(skin.playerTopButtonDp.dp),
                ) {
                    Icon(
                        if (track.isFavorite) Icons.Filled.Favorite
                        else Icons.Filled.FavoriteBorder,
                        contentDescription = stringResource(R.string.nowplaying_favorite),
                        modifier = Modifier.pulseOnChange(track.isFavorite),
                        tint = if (track.isFavorite) {
                            NavoraIdentity.LiveRed
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
                // Tap opens the full DSP page; long-press is the reference player's
                // quick-effects menu over the same live DSP state.
                Box {
                    var eqMenuOpen by remember { mutableStateOf(false) }
                    Box(
                        Modifier.size(skin.playerTopButtonDp.dp).combinedClickable(
                            onClick = onOpenEqualizer,
                            onLongClick = {
                                if (dspSettings != null) eqMenuOpen = true
                            },
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Equalizer,
                            contentDescription = stringResource(
                                R.string.nowplaying_equalizer,
                            ),
                            tint = if (dspSettings?.equalizer?.enabled == true) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                    if (dspSettings != null) {
                        EqQuickMenu(
                            expanded = eqMenuOpen,
                            dsp = dspSettings,
                            onDismiss = { eqMenuOpen = false },
                            onChange = onDspSettingsChange,
                            onOpenFull = {
                                eqMenuOpen = false
                                onOpenEqualizer()
                            },
                        )
                    }
                }
                IconButton(
                    onClick = { sleepOpen = true },
                    modifier = Modifier.size(skin.playerTopButtonDp.dp),
                ) {
                    Icon(
                        Icons.Filled.Snooze,
                        contentDescription = stringResource(
                            R.string.nowplaying_sleep_timer,
                        ),
                        tint = if (state.sleepTimer != null) {
                            NavoraIdentity.LiveRed
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
            }

            // Flexible middle: the large cover, or the internally
            // scrolling synced lyrics when the LYRICS pill is on. The
            // pill, title block, waveform and transport below never move.
            val lyricsAvailable = showLyrics && lyricsLoader != null
            val showLyricsTab = tab == NowPlayingTab.LYRICS && lyricsAvailable
            Box(
                Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = showLyricsTab,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        (fadeIn(tween(200)) + scaleIn(
                            initialScale = 0.97f,
                            animationSpec = tween(200),
                        )) togetherWith (fadeOut(tween(160)) + scaleOut(
                            targetScale = 0.97f,
                            animationSpec = tween(160),
                        ))
                    },
                    label = "coverLyrics",
                ) { lyricsShown ->
                if (lyricsShown) {
                    LyricsContent(
                        track = track,
                        positionSampleState = positionSampleState,
                        loader = lyricsLoader!!,
                        onSeek = { controller.seekTo(it) },
                        onlineFetcher = onlineLyricsFetcher,
                        onlineAccept = onlineLyricsAccept,
                        onlineAuto = onlineLyricsAuto,
                        tagEditor = tagEditor,
                        onRewriteStarted = {
                            controller.onTrackFileRewriteStarted(track.id)
                        },
                        onRewriteFinished = { rewritten ->
                            controller.onTrackFileRewriteFinished(track.id, rewritten)
                        },
                        lyricsSidecarWriter = lyricsSidecarWriter,
                        wordByWord = wordByWordLyrics,
                        repository = repository,
                        snackbar = snackbar,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    // Cover takes whatever height is left, capped by
                    // width: always fully visible, never pushes the
                    // controls off-screen.
                    BoxWithConstraints(
                        Modifier.fillMaxSize().padding(
                            horizontal = skin.playerCoverHorizontalPaddingDp.dp,
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        val tabletLayout = LocalIsTabletLayout.current
                        val coverSize = minOf(
                            maxWidth,
                            maxHeight,
                            // Tablet layout: cover stops growing
                            // instead of filling a huge window.
                            if (tabletLayout) 520.dp else maxWidth,
                            // Layout-skin cap: compact/minimal keep a
                            // deliberately smaller cover even though
                            // their shorter transport frees height.
                            skin.playerCoverMaxDp.dp,
                        ).coerceAtLeast(0.dp)
                        // Carousel: next exits left / enters from
                        // right, previous mirrored; slight scale+fade
                        // for depth. Keyed by track id, so repeat-one
                        // (same id) never animates and rapid taps
                        // interrupt cleanly instead of stacking.
                        val density = androidx.compose.ui.platform
                            .LocalDensity.current
                        val coverWidthPx = with(density) {
                            coverSize.toPx()
                        }
                        val carouselGapPx = with(density) {
                            CAROUSEL_GAP_DP.dp.toPx()
                        }
                        val hasNeighbor = neighborTrack != null
                        fun dragFracOf(effectiveDragPx: Float): Float =
                            if (coverWidthPx > 0f) {
                                (kotlin.math.abs(effectiveDragPx) /
                                    coverWidthPx).coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                        Box(
                            Modifier.playerSheetCover(sheetState)
                                .onGloballyPositioned {
                                    coverBoundsHolder[0] =
                                        it.boundsInRoot()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                        // Neighbor peek: suppressed under shuffle (the
                        // real next may differ from queue-next; never
                        // peek a wrong cover).
                        if (dragActiveState.value &&
                            neighborTrack != null && !state.shuffle
                        ) {
                            Artwork(
                                artworkUri = neighborTrack.artworkUri,
                                contentDescription = neighborTrack.album,
                                modifier = Modifier.size(coverSize)
                                    .graphicsLayer {
                                        // Layer-phase reads only: the
                                        // drag never recomposes.
                                        val rawDragPx = dragOffset.floatValue
                                        val sign =
                                            if (rawDragPx < 0f) 1f else -1f
                                        val effectiveDragPx =
                                            carouselEffectiveOffsetPx(
                                                rawDragPx, hasNeighbor,
                                            )
                                        val dragFrac =
                                            dragFracOf(effectiveDragPx)
                                        translationX = effectiveDragPx +
                                            sign * (coverWidthPx +
                                                carouselGapPx)
                                        scaleX = 0.82f + 0.18f * dragFrac
                                        scaleY = 0.82f + 0.18f * dragFrac
                                        alpha = 0.45f + 0.55f * dragFrac
                                        rotationY = -sign * 20f *
                                            (1f - dragFrac)
                                        cameraDistance =
                                            12f * density.density
                                    },
                                placeholder = ArtworkPlaceholder.MaskDisc,
                                // Same size as the main cover: the
                                // peek decode is the transition
                                // decode (one cache entry).
                                requestSizePx = artworkRequestBucket(coverWidthPx),
                                cornerDp = skin.playerCoverCornerDp,
                            )
                        }
                        AnimatedContent(
                            targetState = track,
                            contentKey = { it.id },
                            modifier = Modifier
                                .graphicsLayer {
                                    val rawDragPx = dragOffset.floatValue
                                    val effectiveDragPx =
                                        carouselEffectiveOffsetPx(
                                            rawDragPx, hasNeighbor,
                                        )
                                    val dragFrac =
                                        dragFracOf(effectiveDragPx)
                                    translationX = effectiveDragPx
                                    scaleX = 1f - 0.18f * dragFrac
                                    scaleY = 1f - 0.18f * dragFrac
                                    alpha = 1f - 0.45f * dragFrac
                                    rotationY = 18f * dragFrac *
                                        if (rawDragPx < 0f) 1f else -1f
                                    cameraDistance = 12f * density.density
                                },
                            transitionSpec = {
                                carouselTransition(
                                    carouselDirection,
                                    gapPx = carouselGapPx.toInt(),
                                )
                            },
                            label = "coverCarousel",
                        ) { shown ->
                            Artwork(
                                artworkUri = if (shown.id == track.id) {
                                    coverUri
                                } else {
                                    shown.artworkUri
                                },
                                contentDescription = shown.album,
                                modifier = Modifier.size(coverSize)
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline,
                                    )
                                    .coverGestures(
                                        enabled = gesturesEnabled,
                                        actions = gestureActions,
                                        onAction = onGestureAction,
                                        onVolumeSteps = onVolumeSteps,
                                        onTempoSteps = onTempoSteps,
                                        carouselDrag = if (
                                            gesturesEnabled
                                        ) {
                                            CarouselDragCallbacks(
                                                canDrag = { next ->
                                                    carouselCanDrag(
                                                        next = next,
                                                        actions =
                                                            gestureActions,
                                                    )
                                                },
                                                onDrag = { dxPx ->
                                                    dragSettleGeneration++
                                                    dragOffset.floatValue =
                                                        dxPx
                                                },
                                                onRelease = {
                                                    dxPx, velocityX ->
                                                    val next = dxPx < 0f
                                                    val neighbor =
                                                        carouselNeighbor(
                                                            queue =
                                                                state.queue,
                                                            currentIndex =
                                                                state
                                                                    .currentIndex,
                                                            next = next,
                                                            repeatAll =
                                                                state.repeat ==
                                                                    RepeatMode.ALL,
                                                        )
                                                    val commit =
                                                        neighbor != null &&
                                                            carouselCommit(
                                                                dxPx = dxPx,
                                                                widthPx =
                                                                    coverWidthPx,
                                                                velocityXPxPerSec =
                                                                    velocityX,
                                                            )
                                                    val generation =
                                                        ++dragSettleGeneration
                                                    scope.launch {
                                                        if (commit) {
                                                            animate(
                                                                initialValue =
                                                                    dragOffset
                                                                        .floatValue,
                                                                targetValue =
                                                                    if (next) {
                                                                        -(coverWidthPx +
                                                                            carouselGapPx)
                                                                    } else {
                                                                        coverWidthPx +
                                                                            carouselGapPx
                                                                    },
                                                                animationSpec =
                                                                    tween(200),
                                                            ) { value, _ ->
                                                                if (generation ==
                                                                    dragSettleGeneration
                                                                ) {
                                                                    dragOffset
                                                                        .floatValue =
                                                                        value
                                                                }
                                                            }
                                                            dragCommitTrackId =
                                                                neighbor?.id
                                                            if (next) {
                                                                controller
                                                                    .next()
                                                            } else {
                                                                controller
                                                                    .previous()
                                                            }
                                                            dragOffset
                                                                .floatValue = 0f
                                                        } else {
                                                            animate(
                                                                initialValue =
                                                                    dragOffset
                                                                        .floatValue,
                                                                targetValue = 0f,
                                                                animationSpec =
                                                                    spring(),
                                                            ) { value, _ ->
                                                                if (generation ==
                                                                    dragSettleGeneration
                                                                ) {
                                                                    dragOffset
                                                                        .floatValue =
                                                                        value
                                                                }
                                                            }
                                                        }
                                                    }
                                                },
                                            )
                                        } else {
                                            null
                                        },
                                        // No closeDrag here: cover
                                        // vertical drags are volume
                                        // up AND down; sheet close
                                        // lives on non-cover chrome.
                                        verticalScrollOwnsDrag = true,
                                    ),
                                placeholder = ArtworkPlaceholder.MaskDisc,
                                requestSizePx = artworkRequestBucket(coverWidthPx),
                                cornerDp = skin.playerCoverCornerDp,
                            )
                        }
                        }
                    }
                }
                }
            }

            // LYRICS/INFO pill (the reference player): tap swaps title block <->
            // inline lyrics in place; long-press opens the full
            // lyrics section. Single tap never navigates.
            if (lyricsAvailable) {
                val pillActive = showLyricsTab || inlineLyrics
                val pillDesc = stringResource(
                    if (pillActive) {
                        R.string.nowplaying_info_pill_desc
                    } else {
                        R.string.nowplaying_lyrics_pill_desc
                    },
                )
                Box(
                    Modifier
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (pillActive) {
                                NavoraIdentity.LiveRed.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        )
                        .border(
                            1.dp,
                            if (pillActive) {
                                NavoraIdentity.LiveRed
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                            RoundedCornerShape(50),
                        )
                        .semantics {
                            contentDescription = pillDesc
                            role = androidx.compose.ui.semantics.Role.Button
                            onClick {
                                if (showLyricsTab) {
                                    tabName = NowPlayingTab.INFO.name
                                    inlineLyrics = false
                                } else {
                                    inlineLyrics = !inlineLyrics
                                }
                                true
                            }
                        }
                        // Standard tap detector, not a raw event loop.
                        // Long-press is the only way into the full
                        // lyrics section (Aster removed double-tap);
                        // single tap toggles/closes inline. No
                        // onDoubleTap handler: it would delay every
                        // single tap by the double-tap window. The
                        // second tap of a double-tap is swallowed by
                        // the 300ms guard below, so double-tap does
                        // exactly one toggle with no flicker.
                        .pointerInput(showLyricsTab) {
                            detectTapGestures(
                                onLongPress = {
                                    if (!showLyricsTab) {
                                        tabName = NowPlayingTab.LYRICS.name
                                        inlineLyrics = false
                                    }
                                },
                                onTap = {
                                    if (!pillTapGuard.value) {
                                        pillTapGuard.value = true
                                        scope.launch {
                                            delay(300L)
                                            pillTapGuard.value = false
                                        }
                                        if (showLyricsTab) {
                                            tabName = NowPlayingTab.INFO.name
                                            inlineLyrics = false
                                        } else {
                                            inlineLyrics = !inlineLyrics
                                        }
                                    }
                                },
                            )
                        }
                        .padding(horizontal = 22.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(
                            if (pillActive) {
                                R.string.nowplaying_info_pill
                            } else {
                                R.string.nowplaying_lyrics_pill
                            },
                        ),
                        fontSize = 13.3.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (pillActive) {
                            NavoraIdentity.LiveRed
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                    )
                }
            }

            // Bookmark + centered title/artist/album + overflow, in
            // physical order (bookmark left, overflow right) like the
            // reference, in every language. Tap bookmark = toggle
            // (add here / remove with undo), long-press = the bookmark
            // manager. Rating stars are gone
            // from this screen on purpose: rating lives in the track
            // long-press menu and the media session only.
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Ltr,
            ) {
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val addBookmarkLabel = stringResource(R.string.action_add_bookmark)
                val removeBookmarkLabel = stringResource(
                    R.string.action_remove_bookmark,
                )
                val bookmarksLabel = stringResource(R.string.bookmarks_title)
                Box(
                    Modifier.size(skin.playerTopButtonDp.dp).combinedClickable(
                        onClickLabel = if (hasBookmark) {
                            removeBookmarkLabel
                        } else {
                            addBookmarkLabel
                        },
                        onLongClickLabel = bookmarksLabel,
                        onClick = {
                            // Live tick, read at tap time (the chrome
                            // state's position is zeroed, see above).
                            val position = controller.state.value.positionMs
                            val repo = repository
                            scope.launch {
                                if (repo == null) return@launch
                                if (hasBookmark) {
                                    // Toggle off: remove all user
                                    // bookmarks of this track; undo
                                    // restores exactly what was removed.
                                    val removed = runCatching {
                                        repo.removeUserBookmarks(track.id)
                                    }.onFailure {
                                        Log.w(
                                            "NowPlaying",
                                            "Bookmark remove failed: " +
                                                it.javaClass.simpleName,
                                        )
                                        snackbar.showSnackbar(
                                            bookmarkRemoveFailedMessage,
                                        )
                                    }.getOrDefault(emptyList())
                                    if (removed.isNotEmpty()) {
                                        // Replace any showing snackbar
                                        // (e.g. "added") so Undo is
                                        // reachable immediately.
                                        snackbar.currentSnackbarData?.dismiss()
                                        val result = snackbar.showSnackbar(
                                            message = bookmarkRemovedMessage,
                                            actionLabel = bookmarkUndoLabel,
                                        )
                                        if (result ==
                                            SnackbarResult.ActionPerformed
                                        ) {
                                            runCatching {
                                                repo.restoreBookmarks(removed)
                                            }.onFailure {
                                                Log.w(
                                                    "NowPlaying",
                                                    "Bookmark undo failed: " +
                                                        it.javaClass
                                                            .simpleName,
                                                )
                                                snackbar.showSnackbar(
                                                    bookmarkSaveFailedMessage,
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    runCatching {
                                        repo.addBookmark(track.id, position)
                                    }.onSuccess {
                                        snackbar.showSnackbar(
                                            bookmarkAddedMessage.format(
                                                formatDuration(position),
                                            ),
                                        )
                                    }.onFailure {
                                        Log.w(
                                            "NowPlaying",
                                            "Bookmark save failed: " +
                                                it.javaClass.simpleName,
                                        )
                                        snackbar.showSnackbar(
                                            bookmarkSaveFailedMessage,
                                        )
                                    }
                                }
                            }
                        },
                        onLongClick = {
                            if (onOpenBookmarkManager != null) {
                                onOpenBookmarkManager()
                            } else {
                                bookmarksOpen = true
                            }
                        },
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (hasBookmark) Icons.Filled.Bookmark
                        else Icons.Filled.BookmarkBorder,
                        modifier = Modifier.pulseOnChange(hasBookmark),
                        contentDescription = if (hasBookmark) {
                            removeBookmarkLabel
                        } else {
                            addBookmarkLabel
                        },
                        tint = if (hasBookmark) {
                            NavoraIdentity.LiveRed
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
                Column(
                    Modifier.weight(1f).padding(horizontal = 4.dp)
                        .graphicsLayer {
                            // Title identity shifts partially with drag.
                            translationX = dragOffset.floatValue / 4f
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                  AnimatedContent(
                    targetState = inlineLyrics && lyricsAvailable &&
                        !showLyricsTab,
                    transitionSpec = {
                        (fadeIn(tween(200)) + scaleIn(
                            initialScale = 0.97f,
                            animationSpec = tween(200),
                        )) togetherWith (fadeOut(tween(160)) + scaleOut(
                            targetScale = 0.97f,
                            animationSpec = tween(160),
                        ))
                    },
                    label = "inlineLyricsTitle",
                  ) { showInline ->
                  if (showInline) {
                    InlineLyrics(
                        track = track,
                        positionSampleState = positionSampleState,
                        loader = lyricsLoader!!,
                        repository = repository,
                        wordByWord = wordByWordLyrics,
                    )
                  } else {
                  AnimatedContent(
                    targetState = track,
                    contentKey = { it.id },
                    modifier = Modifier.clipToBounds(),
                    transitionSpec = {
                        carouselTransition(carouselDirection, title = true)
                    },
                    label = "titleCarousel",
                  ) { shown ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                    // Marquee starts only after the carousel
                    // transition settles, so it never fights the
                    // slide/fade for the same pixels.
                    var marqueeReady by remember(shown.id) {
                        mutableStateOf(false)
                    }
                    LaunchedEffect(shown.id) {
                        delay(CAROUSEL_DURATION_MS + 100L)
                        marqueeReady = true
                    }
                    Text(
                        text = shown.title,
                        fontSize = skin.playerTitleSp.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = if (marqueeReady) {
                            Modifier.basicMarquee()
                        } else {
                            Modifier
                        },
                    )
                    state.streamTitle?.takeIf { it.isNotBlank() }
                        ?.let { liveTitle ->
                            Text(
                                text = liveTitle,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    if (state.reconnecting) {
                        Text(
                            text = stringResource(
                                R.string.nowplaying_reconnecting,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (shown.artistDisplay.isNotBlank()) {
                        Text(
                            text = shown.artistDisplay,
                            fontSize = skin.playerSubtitleSp.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (skin.playerShowAlbumLine && shown.album.isNotBlank()) {
                        Text(
                            text = shown.album,
                            fontSize = skin.playerSubtitleSp.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                    }
                  }
                  }
                  }
                    if (skin.playerShowStatsLine &&
                        (track.playCount > 0 || track.totalListenedMs > 0)
                    ) {
                        Text(
                            text = stringResource(
                                R.string.track_stats,
                                track.playCount,
                                formatDuration(track.totalListenedMs),
                            ),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                PlayerOverflowMenu(
                    track = track,
                    onFileInfo = onOpenFileInfo
                        ?: trackActions?.let { actions ->
                            { t: Track -> actions.onFileInfo(t) }
                        },
                    onToggleFavorite = { onToggleFavorite(track) },
                    onGoToAlbum = onGoToAlbum?.takeIf {
                        track.album.isNotBlank()
                    }?.let { go -> { go(track) } },
                    onGoToPlaylist = {
                        when {
                            onGoToPlaylist != null -> onGoToPlaylist()
                            onOpenQueueManager != null -> onOpenQueueManager()
                            else -> queueOpen = true
                        }
                    },
                    onShare = trackActions?.let { actions ->
                        { actions.onShare(listOf(track)) }
                    },
                    onSendToPlaylists = trackActions?.let { actions ->
                        { actions.onSendToPlaylists(listOf(track)) }
                    },
                    onRemoveFromPlaylist = {
                        controller.removeFromQueue(state.currentIndex)
                    },
                    onRemoveFromDevice = trackActions?.let { actions ->
                        { actions.onRemoveFromDevice(listOf(track)) }
                    },
                )
            }
            }

            // Waveform seekbar (audit §4.1: 53.3dp, 21.3dp side margins).
            // Own composable so the interpolated position (20fps) only
            // recomposes the bar + times, not the whole screen; the
            // service tick alone made both jump twice a second.
            SeekSection(
                track = track,
                nextTrack = state.queue.getOrNull(state.currentIndex + 1),
                positionSampleState = positionSampleState,
                durationMs = state.durationMs,
                abRepeatStartMs = state.abRepeatStartMs,
                abRepeatEndMs = state.abRepeatEndMs,
                scrubbing = scrubbing,
                onScrubbingChange = { scrubbing = it },
                onSeek = { controller.seekTo(it) },
            )
            if (state.queueSuspended) {
                Text(
                    text = stringResource(R.string.queue_suspended_warning),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = NavoraIdentity.LiveRed,
                    modifier = Modifier
                        .border(1.dp, NavoraIdentity.LiveRed)
                        .clickable {
                            if (onOpenQueueManager != null) {
                                onOpenQueueManager()
                            } else {
                                queueOpen = true
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            if (state.errorMessage != null) {
                Text(
                    text = stringResource(R.string.nowplaying_error),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }

            var tempoOpen by rememberSaveable(key = "navora.nowplaying.NowPlayingScreen.tempoOpen") { mutableStateOf(false) }
            // Bottom transport surface (charcoal in the identity theme,
            // where the reference player paints orange): shuffle / prev / big
            // play-pause / next / repeat, then speed / queue position
            // / A-B. Physical LTR in every language.
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outline)
                    .navigationBarsPadding()
                    .padding(horizontal = 10.7.dp, vertical = 8.dp),
            ) {
                // Transport direction is physical (prev left of play,
                // next right) in every language — RTL must not mirror it.
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Ltr,
                ) {
                Row(
                    Modifier.fillMaxWidth().height(skin.playerTransportRowHeightDp.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Position as State, read only in the disc's
                    // Canvas draw below: the 20x/s steps must not
                    // recompose this transport row.
                    val discPositionState =
                        rememberInterpolatedPositionState(
                            positionSampleState,
                        )
                    val prevSlide = rememberSkipSlideState()
                    val nextSlide = rememberSkipSlideState()
                    val reducedMotion = rememberReducedMotion()
                    TransportToggle(
                        active = state.shuffle,
                        icon = Icons.Filled.Shuffle,
                        contentDescription = stringResource(
                            if (state.shuffle) {
                                R.string.nowplaying_shuffle_on
                            } else {
                                R.string.nowplaying_shuffle_off
                            },
                        ),
                        sizeDp = skin.playerTransportButtonDp,
                        onClick = { controller.setShuffle(!state.shuffle) },
                    )
                    // Hold = repeat seek every 333ms, accelerating
                    // (audit transport hold); tap still goes previous.
                    Box(
                        Modifier.size(skin.playerTransportButtonDp.dp).transportHold(
                            contentDescription = stringResource(
                                R.string.nowplaying_previous,
                            ),
                            onClick = {
                                controller.previous()
                                scope.launch {
                                    prevSlide.trigger(false, reducedMotion)
                                }
                            },
                            onHoldStart = { seekHoldDirection = -1 },
                            onHoldEnd = { seekHoldDirection = 0 },
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        SkipGlyph(
                            next = false,
                            slide = prevSlide,
                            sizeDp = (skin.playerTransportButtonDp * 0.62f).dp,
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    DiscPlayButton(
                        isPlaying = state.isPlaying,
                        isBuffering = state.isBuffering,
                        progress = {
                            scrubbing ?: discProgressFraction(
                                discPositionState.value, state.durationMs,
                            )
                        },
                        contentDescription = stringResource(
                            if (state.isPlaying) R.string.nowplaying_pause
                            else R.string.nowplaying_play,
                        ),
                        sizeDp = skin.playerPlayButtonDp.dp,
                        onClick = { controller.togglePlayPause() },
                        onLongClick = { controller.stop() },
                    )
                    Box(
                        Modifier.size(skin.playerTransportButtonDp.dp).transportHold(
                            contentDescription = stringResource(
                                R.string.nowplaying_next,
                            ),
                            onClick = {
                                controller.next()
                                scope.launch {
                                    nextSlide.trigger(true, reducedMotion)
                                }
                            },
                            onHoldStart = { seekHoldDirection = 1 },
                            onHoldEnd = { seekHoldDirection = 0 },
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        SkipGlyph(
                            next = true,
                            slide = nextSlide,
                            sizeDp = (skin.playerTransportButtonDp * 0.62f).dp,
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    TransportToggle(
                        active = state.repeat != RepeatMode.OFF,
                        icon = if (state.repeat == RepeatMode.ONE) {
                            Icons.Filled.RepeatOne
                        } else {
                            Icons.Filled.Repeat
                        },
                        contentDescription = stringResource(
                            when (state.repeat) {
                                RepeatMode.OFF ->
                                    R.string.nowplaying_repeat_off
                                RepeatMode.ALL ->
                                    R.string.nowplaying_repeat_all
                                RepeatMode.ONE ->
                                    R.string.nowplaying_repeat_one
                            },
                        ),
                        sizeDp = skin.playerTransportButtonDp,
                        onClick = {
                            controller.setRepeat(
                                when (state.repeat) {
                                    RepeatMode.OFF -> RepeatMode.ALL
                                    RepeatMode.ALL -> RepeatMode.ONE
                                    RepeatMode.ONE -> RepeatMode.OFF
                                },
                            )
                        },
                    )
                }
                // Second row (audit): speed / queue info / A-B. Hidden
                // while the speed ruler is open so the smart-shuffle
                // chip is never pushed off the bottom.
                if (!tempoOpen) Row(
                    Modifier.fillMaxWidth().height(skin.playerSecondRowHeightDp.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = localizedDigits("%.2f×".format(speed)),
                        fontSize = 12.7.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (speed != 1f) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .clickable(
                                onClickLabel = stringResource(R.string.nowplaying_speed),
                            ) { tempoOpen = !tempoOpen }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                    Text(
                        text = stringResource(
                            R.string.nowplaying_queue_position,
                            localizedDigits((state.currentIndex + 1).toString()),
                            localizedDigits(state.queue.size.toString()),
                        ),
                        fontSize = 12.7.sp,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(
                                onClickLabel = stringResource(R.string.nowplaying_queue),
                            ) {
                                if (onOpenQueueManager != null) {
                                    onOpenQueueManager()
                                } else {
                                    queueOpen = true
                                }
                            }
                            .padding(vertical = 8.dp),
                    )
                    // A-B: tap cycles off -> A set -> A-B on -> off;
                    // long-press shows a guide for the current state
                    // without triggering the tap.
                    var showAbGuide by remember { mutableStateOf(false) }
                    Box {
                        LongPressGuide(
                            text = stringResource(
                                when {
                                    state.abRepeatEndMs != null ->
                                        R.string.nowplaying_ab_guide_active
                                    state.abRepeatStartMs != null ->
                                        R.string.nowplaying_ab_guide_a_set
                                    else ->
                                        R.string.nowplaying_ab_guide_off
                                },
                            ),
                            visible = showAbGuide,
                            onDismiss = { showAbGuide = false },
                        )
                        Text(
                            text = when {
                                state.abRepeatEndMs != null ->
                                    stringResource(
                                        R.string.nowplaying_ab_active,
                                    )
                                state.abRepeatStartMs != null ->
                                    stringResource(
                                        R.string.nowplaying_ab_set_a,
                                    )
                                else -> "A-B"
                            },
                            fontSize = 12.7.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (
                                state.abRepeatStartMs != null
                            ) {
                                FontWeight.Bold
                            } else {
                                FontWeight.Normal
                            },
                            color = if (state.abRepeatStartMs != null) {
                                NavoraIdentity.LiveRed
                            } else {
                                MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            },
                            modifier = Modifier
                                .combinedClickable(
                                    onClickLabel = stringResource(
                                        R.string.nowplaying_ab_repeat,
                                    ),
                                    onClick = {
                                        showAbGuide = false
                                        controller.cycleAbRepeat()
                                    },
                                    onLongClick = {
                                        showAbGuide = true
                                    },
                                )
                                .padding(
                                    horizontal = 12.dp, vertical = 8.dp,
                                ),
                        )
                    }
                }
                }
                // Speed ruler on the player: tap the speed value in the
                // second row to open; ruler drag sets speed live with
                // preset detents, double-tap / value tap resets 1.00x.
                if (tempoOpen) {
                    SpeedMinimalControl(
                        speed = speed,
                        onSpeedChange = onSpeedChange,
                        onClose = { tempoOpen = false },
                    )
                }
                // Smart shuffle as a toggle chip — no settings switch on
                // this screen (audit G7). Layout skins may hide the chip;
                // the setting itself stays in Settings → Playback.
                if (skin.playerShowSmartShuffleChip) Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    // Red only when effective: smart preference on
                    // AND shuffle actually running. Tapping enables
                    // both; tapping again drops to plain shuffle.
                    val smartEffective =
                        state.smartShuffle && state.shuffle
                    val smartShuffleDesc = stringResource(
                        if (smartEffective) {
                            R.string.smart_shuffle_on
                        } else {
                            R.string.smart_shuffle_off
                        },
                    )
                    Text(
                        text = stringResource(R.string.smart_shuffle),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (smartEffective) {
                            NavoraIdentity.LiveRed
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .background(
                                if (smartEffective) {
                                    NavoraIdentity.LiveRed
                                        .copy(alpha = 0.14f)
                                } else {
                                    Color.Transparent
                                },
                            )
                            .border(
                                1.dp,
                                if (smartEffective) {
                                    NavoraIdentity.LiveRed
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                            )
                            .semantics {
                                contentDescription = smartShuffleDesc
                            }
                            .clickable {
                                val enabled = !smartEffective
                                controller.setSmartShuffle(enabled)
                                onSmartShuffleChanged(enabled)
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            SnackbarHost(snackbar)
        }
        GestureFeedbackOverlay(
            feedback = gestureFeedback,
            modifier = Modifier.align(Alignment.Center),
        )
    }

    if (sleepOpen) {
        SleepTimerDialog(
            active = state.sleepTimer,
            onArm = { controller.setSleepTimerPlan(it) },
            onStop = { controller.setSleepTimerPlan(null) },
            onDismiss = { sleepOpen = false },
        )
    }

    // W7 dedicated managers as full-screen overlays (audit G12) when the
    // host does not provide its own navigation for them.
    AnimatedOverlay(
        target = if (bookmarksOpen && repository != null) true else null,
        modifier = Modifier.fillMaxSize(),
    ) {
        androidx.compose.material3.Surface(
            Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            repository?.let { repo ->
            BookmarkManagerScreen(
                controller = controller,
                repository = repo,
                onBack = { bookmarksOpen = false },
                trackActions = trackActions,
            )
            }
        }
    }
    AnimatedOverlay(
        target = if (queueOpen) true else null,
        modifier = Modifier.fillMaxSize(),
    ) {
        androidx.compose.material3.Surface(
            Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            QueueManagerScreen(
                controller = controller,
                repository = repository,
                onBack = { queueOpen = false },
                trackActions = trackActions,
            )
        }
    }
}

