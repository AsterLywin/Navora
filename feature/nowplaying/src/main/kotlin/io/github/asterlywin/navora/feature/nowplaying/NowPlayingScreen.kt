package io.github.asterlywin.navora.feature.nowplaying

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
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    var tabName by rememberSaveable { mutableStateOf(NowPlayingTab.INFO.name) }
    // classic-style inline lyrics: single tap on the pill swaps the
    // title block for the current lines in place; only long-press
    // opens the full lyrics section (Aster: no double-tap). Persists
    // across track changes and process death (saveable), like tab.
    var inlineLyrics by rememberSaveable { mutableStateOf(false) }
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
    var bookmarksOpen by rememberSaveable { mutableStateOf(false) }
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
    LaunchedEffect(track?.id, state.currentIndex, state.queue) {
        delay(CAROUSEL_DURATION_MS + 50L)
        listOf(true, false).forEach { next ->
            val neighbor = carouselNeighbor(
                queue = state.queue,
                currentIndex = state.currentIndex,
                next = next,
                repeatAll = state.repeat == RepeatMode.ALL,
            ) ?: return@forEach
            preloadArtwork(preloadContext, neighbor.artworkUri, 1024)
            val full = fullArtworkLoader?.let {
                runCatching { it(neighbor) }.getOrNull()
            }
            preloadArtwork(preloadContext, full, 1024)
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
                                        rotationY = -sign * 38f *
                                            (1f - dragFrac)
                                        cameraDistance =
                                            12f * density.density
                                    },
                                placeholder = ArtworkPlaceholder.MaskDisc,
                                // Same size as the main cover: the
                                // peek decode is the transition
                                // decode (one cache entry).
                                requestSizePx = 1024,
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
                                    rotationY = 32f * dragFrac *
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
                                requestSizePx = 1024,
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

            var tempoOpen by rememberSaveable { mutableStateOf(false) }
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

@Composable
private fun SeekSection(
    track: Track,
    nextTrack: Track? = null,
    positionSampleState: State<PlaybackPositionSample>,
    durationMs: Long,
    abRepeatStartMs: Long?,
    abRepeatEndMs: Long?,
    scrubbing: Float?,
    onScrubbingChange: (Float?) -> Unit,
    onSeek: (Long) -> Unit,
) {
    val skin = LocalLayoutSkinSpec.current
    val duration = durationMs.coerceAtLeast(1L)
    // Interpolated position as State: the waveform reads it in its
    // draw phase and the elapsed label behind a whole-seconds
    // derived gate, so the 20x/s steps recompose neither this
    // section nor the screen around it.
    val interpolatedState = rememberInterpolatedPositionState(
        positionSampleState,
    )
    // Real decoded peaks land asynchronously; until then the bar is a
    // neutral flat line (no fake shape to deform into the real one).
    val peaksState = rememberWaveformPeaks(track)
    // Once this track's shape is in, decode the next track's peaks in
    // the background so advancing draws the real shape immediately.
    val appContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(peaksState, nextTrack?.id, nextTrack?.uri) {
        val next = nextTrack
        if (peaksState is WaveformPeaksState.Ready && next != null &&
            next.id != track.id
        ) {
            prefetchWaveformPeaks(appContext, next)
        }
    }
    var jumpOpen by remember(track.id) { mutableStateOf(false) }
    // Captured at tap time: reading the live position in composition
    // while the dialog is open would recompose behind it at 20x/s.
    var jumpInitialMs by remember(track.id) { mutableLongStateOf(-1_000L) }
    var waveformZoom by rememberSaveable(track.id) {
        mutableStateOf(WaveformZoom.MIN_ZOOM)
    }
    if (jumpOpen) {
        JumpToTimeDialog(
            initialText = formatDuration(jumpInitialMs),
            durationMs = durationMs,
            onDismiss = { jumpOpen = false },
            onJump = onSeek,
        )
    }
    WaveformSeekBar(
        fractionProvider = {
            scrubbing
                ?: (interpolatedState.value.toFloat() / duration)
                    .coerceIn(0f, 1f)
        },
        seed = track.id,
        peaksState = peaksState,
        contentDescription = stringResource(R.string.nowplaying_seek),
        // Drag previews only; the seek fires once on release, and
        // the preview position stays until then.
        onScrubFraction = { fraction -> onScrubbingChange(fraction) },
        onSeekFraction = { fraction ->
            onScrubbingChange(fraction)
            onSeek((fraction * duration).toLong())
            onScrubbingChange(null)
        },
        abStartFraction = abRepeatStartMs?.let { it.toFloat() / duration },
        abEndFraction = abRepeatEndMs?.let { it.toFloat() / duration },
        zoom = waveformZoom,
        onZoomChange = { waveformZoom = it },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 21.3.dp)
            .height(skin.playerWaveformHeightDp.dp),
    )
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 21.3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Tap the elapsed time to jump to an exact position (mm:ss).
        ElapsedTimeText(
            interpolatedState = interpolatedState,
            scrubbing = scrubbing,
            durationMs = duration,
            onTap = {
                jumpInitialMs = scrubbing?.let { (it * duration).toLong() }
                    ?: interpolatedState.value
                jumpOpen = true
            },
        )
        // Waveform zoom pill: magnifier buttons in a bordered pill so
        // it reads as waveform zoom, never as playback speed. Pinch on
        // the bar drives the same state.
        WaveformZoomPill(
            zoom = waveformZoom,
            onZoomChange = { waveformZoom = it },
        )
        Text(
            formatDuration(durationMs),
            fontSize = 12.7.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
    }
}

/**
 * Elapsed-time label leaf: recomposes only when the whole second
 * (or the scrub preview) changes, never at the 20x/s position step.
 */
@Composable
private fun ElapsedTimeText(
    interpolatedState: State<Long>,
    scrubbing: Float?,
    durationMs: Long,
    onTap: () -> Unit,
) {
    val secondsState = remember(scrubbing, durationMs) {
        derivedStateOf {
            elapsedWholeSeconds(
                scrubbing?.let { (it * durationMs).toLong() }
                    ?: interpolatedState.value,
            )
        }
    }
    Text(
        formatDuration(secondsState.value * 1_000L),
        fontSize = 12.7.sp,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier.clickable(
            onClickLabel = stringResource(R.string.nowplaying_jump_to_time),
        ) { onTap() },
    )
}

/**
 * What the lyrics UI actually displays for a position: recomposition
 * is gated on this value changing, not on the position step itself.
 */
internal data class LyricsGate(
    val activeIndex: Int,
    val sungWordCount: Int,
    val instrumental: Boolean = false,
)

/** Slowed position step while only the inline-lyrics note shows. */
internal const val LYRICS_NOTE_STEP_MS = 100L

/**
 * Inline lyrics show only the note when there is nothing singable at
 * [positionMs]: not loaded yet, no/unsynced lyrics, before the first
 * line, a blank line, or long past the last line.
 */
internal fun inlineLyricsInstrumental(
    loaded: Boolean,
    synced: Boolean,
    activeIndex: Int,
    currentText: String?,
    positionMs: Long,
    lastTimeMs: Long?,
    isLastLine: Boolean,
): Boolean =
    !loaded || !synced || activeIndex < 0 || currentText.isNullOrBlank() ||
        (lastTimeMs != null && positionMs > lastTimeMs + 12_000L &&
            isLastLine)

/** Karaoke line: sung words in live red + bold, the rest plain. */
private fun karaokeAnnotatedString(
    words: List<String>,
    sung: Int,
    restColor: Color,
): AnnotatedString = buildAnnotatedString {
    words.forEachIndexed { wordIndex, word ->
        if (wordIndex > 0) append(" ")
        withStyle(
            SpanStyle(
                color = if (wordIndex < sung) {
                    NavoraIdentity.LiveRed
                } else {
                    restColor
                },
                fontWeight = if (wordIndex < sung) {
                    FontWeight.Bold
                } else {
                    FontWeight.Normal
                },
            ),
        ) { append(word) }
    }
}

/**
 * classic-style inline lyrics in the title block: current line
 * prominent (karaoke words when synced), translation pair under it
 * when one is saved, next line dimmed. Instrumental gaps, before
 * the first line, after the last, unsynced or missing lyrics show
 * ONLY a music note (Aster: «نه فقط نوت بیاد هیچ توضیحی نیار») —
 * no visible text, accessibility label only. Height is reserved so
 * the layout never jumps.
 */
@Composable
private fun InlineLyrics(
    track: Track,
    positionSampleState: State<PlaybackPositionSample>,
    loader: suspend (Track) -> LyricsDocument?,
    repository: LibraryRepository? = null,
    wordByWord: Boolean = true,
) {
    var document by remember(track.id, track.uri) {
        mutableStateOf<LyricsDocument?>(null)
    }
    var loaded by remember(track.id, track.uri) { mutableStateOf(false) }
    LaunchedEffect(track.id, track.uri) {
        val userText = repository?.let {
            runCatching { it.userLyrics(track.id)?.text }.getOrNull()
        }
        document = if (!userText.isNullOrBlank()) {
            LrcParser.parse(userText).takeIf { it.lines.isNotEmpty() }
                ?: runCatching { loader(track) }.getOrNull()
        } else {
            runCatching { loader(track) }.getOrNull()
        }
        loaded = true
    }
    val translationEntity by remember(repository, track.id) {
        repository?.observeLyricsTranslation(track.id)
            ?: kotlinx.coroutines.flow.flowOf(null)
    }.collectAsStateWithLifecycle(initialValue = null)
    // Position as State behind a derived gate: the 25ms steps only
    // re-run the cheap gate calculation (binary search + word count)
    // and recompose this block when (active line, sung words,
    // instrumental) actually changes — not 40x/s. While only the
    // note shows, the step slows to 100ms (the loop cannot stop
    // outright: it is what notices the next line starting).
    val stepMsState = remember {
        mutableLongStateOf(LYRICS_POSITION_STEP_MS)
    }
    val interpolatedState = rememberInterpolatedPositionState(
        positionSampleState,
        stepMs = LYRICS_POSITION_STEP_MS,
        stepMsState = stepMsState,
    )
    val doc = document
    val wordTiming = remember(doc) {
        doc?.let { LyricsWordTiming(it.lines) }
    }
    val gateState = remember(doc, loaded, wordTiming, wordByWord) {
        derivedStateOf {
            val positionMs = interpolatedState.value
            val active = if (doc?.isSynced == true) {
                doc.activeIndex(positionMs)
            } else {
                -1
            }
            val current = doc?.lines?.getOrNull(active)
            val instrumental = inlineLyricsInstrumental(
                loaded = loaded,
                synced = doc?.isSynced == true,
                activeIndex = active,
                currentText = current?.text,
                positionMs = positionMs,
                lastTimeMs = doc?.lines
                    ?.lastOrNull { it.timeMs != null }?.timeMs,
                isLastLine = doc != null &&
                    active == doc.lines.lastIndex,
            )
            val sung = if (
                !instrumental && wordByWord && current?.timeMs != null
            ) {
                wordTiming?.sungWordCount(active, positionMs) ?: 0
            } else {
                0
            }
            LyricsGate(active, sung, instrumental)
        }
    }
    val gate = gateState.value
    androidx.compose.runtime.SideEffect {
        stepMsState.longValue = if (gate.instrumental) {
            LYRICS_NOTE_STEP_MS
        } else {
            LYRICS_POSITION_STEP_MS
        }
    }
    val active = gate.activeIndex
    val current = doc?.lines?.getOrNull(active)
    val instrumental = gate.instrumental
    Box(
        Modifier.fillMaxWidth().heightIn(min = 88.dp)
            .animateContentSize(tween(200)),
        contentAlignment = Alignment.Center,
    ) {
        if (instrumental || current == null) {
            val reducedMotion = rememberReducedMotion()
            // Pulse alpha read in graphicsLayer (draw phase), never
            // in composition: the infinite transition must not
            // recompose this block every frame.
            val pulseState = if (reducedMotion) {
                null
            } else {
                val transition =
                    androidx.compose.animation.core.rememberInfiniteTransition(
                        label = "notePulse",
                    )
                transition.animateFloat(
                    initialValue = 0.35f,
                    targetValue = 0.75f,
                    animationSpec =
                        androidx.compose.animation.core.infiniteRepeatable(
                            animation = androidx.compose.animation.core.tween(
                                1400,
                            ),
                            repeatMode =
                                androidx.compose.animation.core.RepeatMode.Reverse,
                        ),
                    label = "noteAlpha",
                )
            }
            Icon(
                Icons.Filled.MusicNote,
                contentDescription = stringResource(
                    R.string.lyrics_inline_note_desc,
                ),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp).graphicsLayer {
                    alpha = pulseState?.value ?: 0.55f
                },
            )
        } else {
            val aligned = remember(doc, translationEntity) {
                val entity = translationEntity
                if (doc != null && entity != null) {
                    LyricsTranslationAligner.align(
                        doc.lines, entity.text, entity.shift,
                    )
                } else {
                    null
                }
            }
            // Line change: fade + small vertical slide keyed by
            // line index; the outgoing line keeps its own text
            // (derived from the transition index, not live state).
            // Karaoke word timing inside the active line is
            // untouched.
            AnimatedContent(
                targetState = active,
                transitionSpec = {
                    (fadeIn(tween(200)) + slideInVertically(
                        tween(200),
                    ) { it / 4 }) togetherWith (fadeOut(tween(160)) +
                        slideOutVertically(tween(160)) { -it / 4 })
                },
                label = "inlineLyricLine",
            ) { lineIndex ->
            val line = doc.lines.getOrNull(lineIndex) ?: current
            val translation = aligned?.byOriginalIndex?.getOrNull(lineIndex)
            val next = doc.lines.getOrNull(lineIndex + 1)?.text.orEmpty()
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (
                        isRtlText(line.text)
                    ) {
                        LayoutDirection.Rtl
                    } else {
                        LayoutDirection.Ltr
                    },
                ) {
                    if (wordByWord && line.timeMs != null) {
                        val sung = if (lineIndex == active) gate.sungWordCount else Int.MAX_VALUE
                        val words = remember(line) {
                            if (line.words.isNotEmpty()) {
                                line.words.map { it.text }
                            } else {
                                line.text.split(WHITESPACE_REGEX)
                                    .filter { it.isNotEmpty() }
                            }
                        }
                        val sungColor = NavoraIdentity.LiveRed
                        val restColor = MaterialTheme.colorScheme.onSurface
                        // Cached by line + sung count: rebuilding the
                        // annotated string ran at the position step.
                        val annotated = remember(words, sung, restColor) {
                            karaokeAnnotatedString(words, sung, restColor)
                        }
                        Text(
                            text = annotated,
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            text = line.text,
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (translation != null) {
                    CompositionLocalProvider(
                        LocalLayoutDirection provides if (
                            isRtlText(translation)
                        ) {
                            LayoutDirection.Rtl
                        } else {
                            LayoutDirection.Ltr
                        },
                    ) {
                        Text(
                            text = translation,
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                            color = NavoraIdentity.LiveRed.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (next.isNotBlank()) {
                    CompositionLocalProvider(
                        LocalLayoutDirection provides if (isRtlText(next)) {
                            LayoutDirection.Rtl
                        } else {
                            LayoutDirection.Ltr
                        },
                    ) {
                        Text(
                            text = next,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            }
        }
    }
}

private enum class NowPlayingTab { LYRICS, INFO }

/**
 * Player overflow menu (the reference player order): file info, favorite, go to
 * album / playlist, share, send to playlists, remove from playlist,
 * remove from device. A null action hides its item — never a dead
 * item. In RTL the icon sits at the physical left with the label
 * right-aligned, exactly like the reference screenshot.
 */
@Composable
private fun PlayerOverflowMenu(
    track: Track,
    onFileInfo: ((Track) -> Unit)?,
    onToggleFavorite: () -> Unit,
    onGoToAlbum: (() -> Unit)?,
    onGoToPlaylist: () -> Unit,
    onShare: (() -> Unit)?,
    onSendToPlaylists: (() -> Unit)?,
    onRemoveFromPlaylist: () -> Unit,
    onRemoveFromDevice: (() -> Unit)?,
) {
    var open by remember { mutableStateOf(false) }
    val skin = LocalLayoutSkinSpec.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box {
        IconButton(
            onClick = { open = true },
            modifier = Modifier.size(skin.playerTopButtonDp.dp),
        ) {
            Icon(
                Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.nowplaying_more),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        NavoraDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable
            fun item(
                labelRes: Int,
                icon: androidx.compose.ui.graphics.vector.ImageVector,
                action: (() -> Unit)?,
            ) {
                if (action == null) return
                DropdownMenuItem(
                    text = { Text(stringResource(labelRes)) },
                    onClick = {
                        open = false
                        action()
                    },
                    leadingIcon = if (rtl) null else {
                        { Icon(icon, contentDescription = null) }
                    },
                    trailingIcon = if (rtl) {
                        { Icon(icon, contentDescription = null) }
                    } else {
                        null
                    },
                )
            }
            item(
                R.string.menu_player_file_info,
                Icons.Filled.Info,
                onFileInfo?.let { info -> { info(track) } },
            )
            item(
                if (track.isFavorite) {
                    R.string.menu_player_remove_favorite
                } else {
                    R.string.menu_player_add_favorite
                },
                if (track.isFavorite) {
                    Icons.Filled.Favorite
                } else {
                    Icons.Filled.FavoriteBorder
                },
                onToggleFavorite,
            )
            HorizontalDivider()
            item(
                R.string.menu_player_go_to_album,
                Icons.Filled.Album,
                onGoToAlbum,
            )
            item(
                R.string.menu_player_go_to_playlist,
                Icons.AutoMirrored.Filled.QueueMusic,
                onGoToPlaylist,
            )
            HorizontalDivider()
            item(R.string.menu_player_share, Icons.Filled.Share, onShare)
            item(
                R.string.menu_player_send_to_playlists,
                Icons.AutoMirrored.Filled.ArrowForward,
                onSendToPlaylists,
            )
            HorizontalDivider()
            item(
                R.string.menu_player_remove_from_playlist,
                Icons.Filled.Delete,
                onRemoveFromPlaylist,
            )
            item(
                R.string.menu_player_remove_from_device,
                Icons.Filled.Close,
                onRemoveFromDevice,
            )
        }
    }
}

/** Persian digits in the fa locale; Latin digits everywhere else. */
@Composable
private fun localizedDigits(text: String): String {
    val persian = LocalConfiguration.current.locales[0]?.language == "fa"
    if (!persian) return text
    return buildString(text.length) {
        for (ch in text) {
            append(if (ch in '0'..'9') '\u06F0' + (ch - '0') else ch)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LyricsContent(
    track: Track,
    positionSampleState: State<PlaybackPositionSample>,
    loader: suspend (Track) -> LyricsDocument?,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onlineFetcher: (suspend (Track) -> OnlineLyricsResult)? = null,
    onlineAccept: (suspend (Track, OnlineLyricsCandidate) -> OnlineLyricsResult)? = null,
    onlineAuto: Boolean = false,
    tagEditor: TagEditor? = null,
    onRewriteStarted: () -> Unit = {},
    onRewriteFinished: (fileRewritten: Boolean) -> Unit = {},
    lyricsSidecarWriter: LyricsSidecarWriter? = null,
    wordByWord: Boolean = true,
    repository: LibraryRepository? = null,
) {
    var document by remember(track.id, track.uri) { mutableStateOf<LyricsDocument?>(null) }
    var loaded by remember(track.id, track.uri) { mutableStateOf(false) }
    var onlineSource by remember(track.id, track.uri) {
        mutableStateOf<OnlineLyricsCandidate?>(null)
    }
    var onlineBusy by remember(track.id, track.uri) { mutableStateOf(false) }
    var onlineError by remember(track.id, track.uri) {
        mutableStateOf<OnlineLyricsError?>(null)
    }
    var choices by remember(track.id, track.uri) {
        mutableStateOf<List<OnlineLyricsCandidate>>(emptyList())
    }
    // Lyrics save (embed / .lrc sidecar): only ever on explicit confirm,
    // never automatically after an online fetch.
    var pendingSave by remember(track.id, track.uri) {
        mutableStateOf<PendingLyricsSave?>(null)
    }
    var saveBusy by remember(track.id, track.uri) { mutableStateOf(false) }
    var saveFeedback by remember(track.id, track.uri) {
        mutableStateOf<LyricsSaveFeedback?>(null)
    }
    val scope = rememberCoroutineScope()
    // Embed goes through the MediaStore write-consent flow (system
    // dialog + automatic retry) instead of failing ReadOnly.
    val embedEditor = rememberTagEditWithConsent(tagEditor)
    // User-pasted translation (DB, per track; survives rescan).
    val translationEntity by remember(repository, track.id) {
        repository?.observeLyricsTranslation(track.id)
            ?: kotlinx.coroutines.flow.flowOf(null)
    }.collectAsStateWithLifecycle(initialValue = null)
    var displayMode by rememberSaveable(track.id) {
        mutableStateOf(LyricsDisplayMode.BOTH)
    }
    var translationEditorOpen by remember(track.id) { mutableStateOf(false) }
    // User-supplied lyrics (import/paste/sync editor): DB row wins
    // over embedded/sidecar so a timed file never needs re-tagging.
    val userLyricsEntity by remember(repository, track.id) {
        repository?.observeUserLyrics(track.id)
            ?: kotlinx.coroutines.flow.flowOf(null)
    }.collectAsStateWithLifecycle(initialValue = null)
    var pasteEditorOpen by remember(track.id) { mutableStateOf(false) }
    var syncEditorOpen by remember(track.id) { mutableStateOf(false) }
    var importFailed by remember(track.id) { mutableStateOf(false) }
    val lyricsContext = androidx.compose.ui.platform.LocalContext.current
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null || repository == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = runCatching {
                kotlinx.coroutines.withContext(
                    kotlinx.coroutines.Dispatchers.IO,
                ) {
                    lyricsContext.contentResolver.openInputStream(uri)
                        ?.use { input ->
                            val bytes = input.readBytes()
                                .take(2_000_000).toByteArray()
                            decodeImportedLyrics(bytes)
                        }
                }
            }.getOrNull()
            val parsed = text?.let { LrcParser.parse(it) }
            if (parsed == null || parsed.lines.isEmpty()) {
                importFailed = true
            } else {
                importFailed = false
                runCatching {
                    repository.saveUserLyrics(track.id, text.trim())
                }
            }
        }
    }
    fun saveUserLyrics(text: String) {
        val repo = repository ?: return
        scope.launch {
            runCatching { repo.saveUserLyrics(track.id, text) }
        }
    }
    val alignedTranslation = remember(document, translationEntity) {
        val doc = document
        val entity = translationEntity
        if (doc != null && entity != null) {
            LyricsTranslationAligner.align(doc.lines, entity.text, entity.shift)
        } else {
            null
        }
    }

    LaunchedEffect(userLyricsEntity?.text, loaded) {
        if (!loaded) return@LaunchedEffect
        val text = userLyricsEntity?.text
        if (!text.isNullOrBlank()) {
            val parsed = LrcParser.parse(text)
            if (parsed.lines.isNotEmpty()) {
                document = parsed
                onlineSource = null
            }
        }
    }

    // Read-back: a translation embedded in the file populates the
    // DB when the DB has none (DB stays source of truth afterwards).
    LaunchedEffect(track.id, document != null, translationEntity == null) {
        val repo = repository ?: return@LaunchedEffect
        val editor = tagEditor ?: return@LaunchedEffect
        if (document == null || translationEntity != null) {
            return@LaunchedEffect
        }
        val embedded = runCatching {
            editor.readTags(Uri.parse(track.uri))?.lyricsTranslation
        }.getOrNull()
        if (!embedded.isNullOrBlank()) {
            runCatching {
                repo.saveLyricsTranslation(
                    track.id, plainTranslationText(embedded), 0,
                )
            }
        }
    }

    fun requestSave(kind: LyricsSaveKind) {
        val doc = document ?: return
        if (saveBusy || doc.lines.isEmpty()) return
        val text = if (kind == LyricsSaveKind.EMBED_TRANSLATION) {
            val entity = translationEntity ?: return
            translationTextForEmbed(
                doc,
                alignedTranslation?.byOriginalIndex ?: emptyList(),
                entity.text,
            )
        } else {
            lyricsTextForSave(doc, onlineSource)
        }
        if (text.isBlank()) return
        saveFeedback = null
        scope.launch {
            val targetName = when (kind) {
                LyricsSaveKind.EMBED,
                LyricsSaveKind.EMBED_TRANSLATION -> tagEditor
                    ?.let { runCatching { it.displayNameOf(Uri.parse(track.uri)) } }
                    ?.getOrNull()
                LyricsSaveKind.SIDECAR -> lyricsSidecarWriter
                    ?.let { runCatching { it.targetName(track) } }
                    ?.getOrNull()
            } ?: track.title
            pendingSave = PendingLyricsSave(kind, targetName, text, doc.isSynced)
        }
    }

    fun confirmSave(pending: PendingLyricsSave) {
        if (saveBusy) return
        saveBusy = true
        saveFeedback = null
        scope.launch {
            try {
                when (pending.kind) {
                    LyricsSaveKind.EMBED,
                    LyricsSaveKind.EMBED_TRANSLATION -> {
                        val outcome = runCatching {
                            embedEditor.edit(
                                Uri.parse(track.uri),
                                if (pending.kind ==
                                    LyricsSaveKind.EMBED_TRANSLATION
                                ) {
                                    TagChanges(
                                        lyricsTranslation =
                                            pending.lyricsText,
                                    )
                                } else {
                                    TagChanges(lyrics = pending.lyricsText)
                                },
                                onRewriteStarted = onRewriteStarted,
                                onRewriteFinished = onRewriteFinished,
                            )
                        }.getOrElse { TagEditOutcome.Failed(it.message ?: "failed") }
                        saveFeedback = embedFeedback(outcome)
                        if (outcome is TagEditOutcome.Success) {
                            // The lyrics are in the file now: drop the
                            // online marker and show what is stored.
                            onlineSource = null
                            choices = emptyList()
                            onlineError = null
                            val reloaded = runCatching { loader(track) }.getOrNull()
                            if (!reloaded?.lines.isNullOrEmpty()) {
                                document = reloaded
                            }
                        }
                    }
                    LyricsSaveKind.SIDECAR -> {
                        val writer = lyricsSidecarWriter
                        val outcome = if (writer == null) {
                            SidecarWriteOutcome.Failed("no sidecar writer")
                        } else {
                            runCatching { writer.write(track, pending.lyricsText) }
                                .getOrElse {
                                    SidecarWriteOutcome.Failed(it.message ?: "failed")
                                }
                        }
                        saveFeedback = sidecarFeedback(outcome)
                        if (outcome is SidecarWriteOutcome.Success) {
                            // Saved beside the file; no longer online-only.
                            onlineSource = null
                            choices = emptyList()
                            onlineError = null
                        }
                    }
                }
            } finally {
                saveBusy = false
            }
        }
    }

    fun applyOnline(result: OnlineLyricsResult) {
        when (result) {
            is OnlineLyricsResult.Found -> {
                document = result.document
                onlineSource = result.candidate
                choices = emptyList()
                onlineError = null
            }
            is OnlineLyricsResult.Choose -> {
                choices = result.candidates
                onlineError = null
            }
            is OnlineLyricsResult.Failed -> onlineError = result.error
        }
    }

    fun fetchOnline() {
        val fetcher = onlineFetcher ?: return
        if (onlineBusy) return
        onlineBusy = true
        onlineError = null
        scope.launch {
            try {
                applyOnline(runCatching { fetcher(track) }.getOrElse {
                    OnlineLyricsResult.Failed(OnlineLyricsError.OFFLINE)
                })
            } finally {
                onlineBusy = false
            }
        }
    }

    LaunchedEffect(track.id, track.uri) {
        document = runCatching { loader(track) }.getOrNull()
        loaded = true
        // Opt-in only: automatic online fetch when local lyrics are missing.
        if (onlineAuto && onlineFetcher != null &&
            (document == null || document?.lines.isNullOrEmpty() ||
                document?.isSynced == false)
        ) {
            fetchOnline()
        }
    }
    // Interpolated position as State behind a derived gate (see
    // InlineLyrics): anchored at the service's sample time, stepped
    // at 25ms, but this whole section recomposes only when the
    // active line or sung-word count changes — not 40x/s. With no
    // synced lyrics there is no highlight to move, so the step
    // slows right down.
    val stepMsState = remember {
        mutableLongStateOf(LYRICS_POSITION_STEP_MS)
    }
    val interpolatedState = rememberInterpolatedPositionState(
        positionSampleState,
        stepMs = LYRICS_POSITION_STEP_MS,
        stepMsState = stepMsState,
    )
    // Document-calibrated word timing (rate from the file itself);
    // rebuilt only when the document changes, not per position tick.
    val wordTiming = remember(document) {
        document?.let { LyricsWordTiming(it.lines) }
    }
    val gateState = remember(document, wordTiming, wordByWord) {
        derivedStateOf {
            val doc = document
            val positionMs = interpolatedState.value
            val active = if (doc?.isSynced == true) {
                doc.activeIndex(positionMs)
            } else {
                -1
            }
            val sung = if (
                active >= 0 && wordByWord &&
                doc?.lines?.getOrNull(active)?.timeMs != null
            ) {
                wordTiming?.sungWordCount(active, positionMs) ?: 0
            } else {
                0
            }
            LyricsGate(active, sung)
        }
    }
    val gate = gateState.value
    androidx.compose.runtime.SideEffect {
        stepMsState.longValue = if (document?.isSynced == true) {
            LYRICS_POSITION_STEP_MS
        } else {
            LYRICS_NOTE_STEP_MS * 4
        }
    }
    if (pasteEditorOpen && repository != null) {
        PasteLyricsDialog(
            initialText = userLyricsEntity?.text
                ?: document?.let { lyricsTextForSave(it, onlineSource) }
                ?: "",
            hasSaved = userLyricsEntity != null,
            onDismiss = { pasteEditorOpen = false },
            onSave = { text ->
                pasteEditorOpen = false
                saveUserLyrics(text)
            },
            onDelete = {
                pasteEditorOpen = false
                scope.launch {
                    runCatching { repository.deleteUserLyrics(track.id) }
                    document = runCatching { loader(track) }.getOrNull()
                }
            },
        )
    }
    if (syncEditorOpen && repository != null && document != null) {
        SyncEditorDialog(
            initial = document!!,
            positionMs = { interpolatedState.value },
            onSeek = onSeek,
            onDismiss = { syncEditorOpen = false },
            onSave = { text ->
                syncEditorOpen = false
                saveUserLyrics(text)
            },
        )
    }
    Column(modifier) {
        val doc = document
        when {
            !loaded -> Box(
                Modifier.fillMaxWidth().padding(32.dp),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator(Modifier.size(24.dp)) }
            doc == null || doc.lines.isEmpty() -> Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            ) {
                if (repository != null) {
                    UserLyricsActions(
                        canSync = false,
                        importFailed = importFailed,
                        onImport = {
                            importLauncher.launch(
                                arrayOf(
                                    "text/*",
                                    "application/octet-stream",
                                    "*/*",
                                ),
                            )
                        },
                        onPaste = { pasteEditorOpen = true },
                        onSync = {},
                    )
                }
                Text(
                    text = stringResource(R.string.lyrics_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OnlineLyricsActions(
                    busy = onlineBusy,
                    error = onlineError,
                    choices = choices,
                    canFetch = onlineFetcher != null,
                    onFetch = { fetchOnline() },
                    onChoose = { candidate ->
                        val accept = onlineAccept
                        if (accept != null && !onlineBusy) {
                            onlineBusy = true
                            scope.launch {
                                try {
                                    applyOnline(
                                        runCatching { accept(track, candidate) }
                                            .getOrElse {
                                                OnlineLyricsResult.Failed(
                                                    OnlineLyricsError.OFFLINE,
                                                )
                                            },
                                    )
                                } finally {
                                    onlineBusy = false
                                }
                            }
                        }
                    },
                )
            }
            else -> {
                // Source line: online lyrics always say where they came from
                // and which recording they matched; local lyrics say nothing.
                onlineSource?.let { candidate ->
                    Text(
                        text = stringResource(
                            R.string.lyrics_online_source,
                            candidate.trackName,
                            candidate.artistName,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                // Save actions: shown whenever lyrics are on screen
                // (online or local), so fetched lyrics can be kept.
                // Both ask first; nothing is ever written automatically.
                if (tagEditor != null || lyricsSidecarWriter != null) {
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (tagEditor != null) {
                            Button(
                                onClick = { requestSave(LyricsSaveKind.EMBED) },
                                enabled = !saveBusy,
                            ) {
                                Text(stringResource(R.string.lyrics_embed))
                            }
                            Spacer(Modifier.size(8.dp))
                        }
                        if (lyricsSidecarWriter != null) {
                            OutlinedButton(
                                onClick = { requestSave(LyricsSaveKind.SIDECAR) },
                                enabled = !saveBusy,
                            ) {
                                Text(stringResource(R.string.lyrics_save_lrc))
                            }
                        }
                        if (saveBusy) {
                            Spacer(Modifier.size(12.dp))
                            CircularProgressIndicator(Modifier.size(18.dp))
                        }
                    }
                    saveFeedback?.let { feedback ->
                        Text(
                            text = if (feedback.argument == null) {
                                stringResource(feedback.messageRes)
                            } else {
                                stringResource(feedback.messageRes, feedback.argument)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (feedback.isError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
                pendingSave?.let { pending ->
                    NavoraDialog(
    onDismiss = { if (!saveBusy) pendingSave = null },
    title = stringResource(
                                        when (pending.kind) {
                                            LyricsSaveKind.EMBED ->
                                                R.string.lyrics_embed_title
                                            LyricsSaveKind.EMBED_TRANSLATION ->
                                                R.string
                                                    .lyrics_embed_translation_title
                                            LyricsSaveKind.SIDECAR ->
                                                R.string.lyrics_save_lrc_title
                                        },
                                    ),
    confirmText = stringResource(R.string.lyrics_save_confirm),
    onConfirm = {
                                        pendingSave = null
                                        confirmSave(pending)
                                    },
    confirmEnabled = !saveBusy,
    dismissText = stringResource(R.string.lyrics_save_cancel),
    onDismissButton = { pendingSave = null },
) {
Text(
                                if (pending.kind ==
                                    LyricsSaveKind.EMBED_TRANSLATION
                                ) {
                                    stringResource(
                                        R.string
                                            .lyrics_embed_translation_body,
                                        pending.targetName,
                                    )
                                } else stringResource(
                                    if (pending.kind == LyricsSaveKind.EMBED) {
                                        R.string.lyrics_embed_confirm_body
                                    } else {
                                        R.string.lyrics_save_lrc_confirm_body
                                    },
                                    stringResource(
                                        if (pending.synced) {
                                            R.string.lyrics_kind_synced
                                        } else {
                                            R.string.lyrics_kind_plain
                                        },
                                    ),
                                    pending.targetName,
                                ),
                            )
}
                }
                if (repository != null) {
                    UserLyricsActions(
                        canSync = true,
                        importFailed = importFailed,
                        onImport = {
                            importLauncher.launch(
                                arrayOf(
                                    "text/*",
                                    "application/octet-stream",
                                    "*/*",
                                ),
                            )
                        },
                        onPaste = { pasteEditorOpen = true },
                        onSync = { syncEditorOpen = true },
                    )
                }
                // Translation: mode toggle + add/edit. User-pasted
                // only; the translation inherits the original timing.
                if (repository != null) {
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (alignedTranslation?.hasAny == true) {
                            LyricsDisplayMode.entries.forEach { mode ->
                                val selected = displayMode == mode
                                TextButton(onClick = { displayMode = mode }) {
                                    Text(
                                        text = stringResource(
                                            when (mode) {
                                                LyricsDisplayMode.ORIGINAL ->
                                                    R.string.lyrics_mode_original
                                                LyricsDisplayMode.BOTH ->
                                                    R.string.lyrics_mode_both
                                                LyricsDisplayMode.TRANSLATION ->
                                                    R.string.lyrics_mode_translation
                                            },
                                        ),
                                        color = if (selected) {
                                            NavoraIdentity.LiveRed
                                        } else {
                                            MaterialTheme.colorScheme
                                                .onSurfaceVariant
                                        },
                                        fontWeight = if (selected) {
                                            FontWeight.Bold
                                        } else {
                                            FontWeight.Normal
                                        },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        if (tagEditor != null &&
                            translationEntity != null
                        ) {
                            OutlinedButton(
                                onClick = {
                                    requestSave(
                                        LyricsSaveKind.EMBED_TRANSLATION,
                                    )
                                },
                                enabled = !saveBusy,
                            ) {
                                Text(
                                    stringResource(
                                        R.string.lyrics_embed_translation,
                                    ),
                                )
                            }
                            Spacer(Modifier.size(8.dp))
                        }
                        OutlinedButton(
                            onClick = { translationEditorOpen = true },
                        ) {
                            Text(
                                stringResource(
                                    if (translationEntity != null) {
                                        R.string.lyrics_translation_edit
                                    } else {
                                        R.string.lyrics_translation_add
                                    },
                                ),
                            )
                        }
                    }
                }
                if (translationEditorOpen && repository != null) {
                    LyricsTranslationEditor(
                        original = doc.lines,
                        initialText = translationEntity?.text.orEmpty(),
                        initialShift = translationEntity?.shift ?: 0,
                        hasExisting = translationEntity != null,
                        onDismiss = { translationEditorOpen = false },
                        onSave = { text, shift ->
                            translationEditorOpen = false
                            scope.launch {
                                runCatching {
                                    repository.saveLyricsTranslation(
                                        track.id, text, shift,
                                    )
                                }
                            }
                        },
                        onDelete = {
                            translationEditorOpen = false
                            scope.launch {
                                runCatching {
                                    repository.deleteLyricsTranslation(track.id)
                                }
                            }
                        },
                    )
                }
                if (!doc.isSynced) {
                    // Honest label: plain embedded text has no timing, so
                    // nothing can highlight — say so and offer the synced
                    // online fetch right here, not buried under the list.
                    Column(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .border(1.dp, NavoraIdentity.LiveRed)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.lyrics_unsynced),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = NavoraIdentity.LiveRed,
                        )
                        OnlineLyricsActions(
                            busy = onlineBusy,
                            error = onlineError,
                            choices = choices,
                            canFetch = onlineFetcher != null &&
                                onlineSource == null,
                            onFetch = { fetchOnline() },
                            onChoose = { candidate ->
                                val accept = onlineAccept
                                if (accept != null && !onlineBusy) {
                                    onlineBusy = true
                                    scope.launch {
                                        try {
                                            applyOnline(
                                                runCatching {
                                                    accept(track, candidate)
                                                }.getOrElse {
                                                    OnlineLyricsResult.Failed(
                                                        OnlineLyricsError.OFFLINE,
                                                    )
                                                },
                                            )
                                        } finally {
                                            onlineBusy = false
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
                val active = gate.activeIndex
                val listState = rememberLazyListState()
                // Auto-scroll must not fight the user: a manual scroll
                // pauses following for a few seconds (the animate below
                // also reports scroll-in-progress, hence the flag).
                var autoScrolling by remember { mutableStateOf(false) }
                var followPausedUntilMs by remember { mutableStateOf(0L) }
                LaunchedEffect(listState) {
                    androidx.compose.runtime.snapshotFlow {
                        listState.isScrollInProgress
                    }.collect { scrolling ->
                        if (scrolling && !autoScrolling) {
                            followPausedUntilMs =
                                android.os.SystemClock.uptimeMillis() + 5_000L
                        }
                    }
                }
                LaunchedEffect(active) {
                    if (active >= 0 &&
                        android.os.SystemClock.uptimeMillis() >= followPausedUntilMs
                    ) {
                        autoScrolling = true
                        try {
                            listState.animateScrollToItem(
                                active,
                                scrollOffset = -160,
                            )
                        } finally {
                            autoScrolling = false
                        }
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                ) {
                    itemsIndexed(doc.lines, key = { index, line -> "$index-${line.timeMs}" }) {
                        index, line ->
                        val isActive = index == active
                        val translation =
                            alignedTranslation?.byOriginalIndex?.getOrNull(index)
                        val showOriginal =
                            displayMode != LyricsDisplayMode.TRANSLATION ||
                                translation == null
                        val showTranslation =
                            displayMode != LyricsDisplayMode.ORIGINAL &&
                                translation != null
                        // Per-line direction from content, not app
                        // locale: English lyrics in the fa UI read
                        // LTR left-aligned ("...go?" not "?That..."),
                        // Persian lines RTL right-aligned. The active
                        // bar sits at the line's start edge.
                        CompositionLocalProvider(
                            LocalLayoutDirection provides if (
                                isRtlText(
                                    if (showOriginal) line.text
                                    else translation.orEmpty(),
                                )
                            ) {
                                LayoutDirection.Rtl
                            } else {
                                LayoutDirection.Ltr
                            },
                        ) {
                        // Highlight fades (150ms) between lines
                        // instead of snapping; auto-scroll unchanged.
                        val lineBackground by animateColorAsState(
                            targetValue = if (isActive) {
                                NavoraIdentity.LiveRed.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.background
                                    .copy(alpha = 0f)
                            },
                            animationSpec = tween(150),
                            label = "lyricLineHighlight",
                        )
                        val lineTextColor by animateColorAsState(
                            targetValue = if (isActive) {
                                NavoraIdentity.LiveRed
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            animationSpec = tween(150),
                            label = "lyricLineColor",
                        )
                        val barAlpha by animateFloatAsState(
                            targetValue = if (isActive) 1f else 0f,
                            animationSpec = tween(150),
                            label = "lyricLineBar",
                        )
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(lineBackground)
                                .clickable(enabled = line.timeMs != null) {
                                    line.timeMs?.let(onSeek)
                                }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(width = 13.dp, height = 22.dp)
                                    .graphicsLayer { alpha = barAlpha },
                            ) {
                                Box(
                                    Modifier
                                        .size(width = 3.dp, height = 22.dp)
                                        .background(NavoraIdentity.LiveRed),
                                )
                            }
                            Column(Modifier.weight(1f)) {
                            if (showOriginal) {
                            if (isActive && wordByWord && line.timeMs != null) {
                                // Word-by-word: sung words in live red, the
                                // rest of the line in primary text. The
                                // count comes from the derived gate, and
                                // the annotated string is cached by
                                // line + sung count.
                                val sung = gate.sungWordCount
                                val words = remember(line) {
                                    if (line.words.isNotEmpty()) {
                                        line.words.map { it.text }
                                    } else {
                                        line.text.split(WHITESPACE_REGEX)
                                            .filter { it.isNotEmpty() }
                                    }
                                }
                                val restColor = MaterialTheme.colorScheme.onSurface
                                val annotated = remember(words, sung, restColor) {
                                    karaokeAnnotatedString(words, sung, restColor)
                                }
                                Text(
                                    text = annotated,
                                    fontSize = 20.sp,
                                    lineHeight = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            } else {
                                Text(
                                    text = line.text,
                                    fontSize = if (isActive) 20.sp else 16.sp,
                                    lineHeight = if (isActive) 26.sp else 22.sp,
                                    fontWeight = if (isActive) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.Normal
                                    },
                                    color = lineTextColor,
                                )
                            }
                            }
                            if (showTranslation && translation != null) {
                                // Translation: own direction under the
                                // original, smaller and dimmer; the
                                // active pair highlights together.
                                CompositionLocalProvider(
                                    LocalLayoutDirection provides if (
                                        isRtlText(translation)
                                    ) {
                                        LayoutDirection.Rtl
                                    } else {
                                        LayoutDirection.Ltr
                                    },
                                ) {
                                    Text(
                                        text = translation,
                                        fontSize = if (isActive) 16.sp else 14.sp,
                                        lineHeight = 20.sp,
                                        fontWeight = if (isActive) {
                                            FontWeight.Bold
                                        } else {
                                            FontWeight.Normal
                                        },
                                        color = if (isActive) {
                                            NavoraIdentity.LiveRed
                                                .copy(alpha = 0.85f)
                                        } else {
                                            MaterialTheme.colorScheme
                                                .onSurfaceVariant
                                                .copy(alpha = 0.75f)
                                        },
                                        textAlign = TextAlign.Start,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            }
                        }
                        }
                    }
                }
                if (doc.isSynced && onlineFetcher != null && onlineSource == null) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        OnlineLyricsActions(
                            compact = true,
                            busy = onlineBusy,
                            error = onlineError,
                            choices = choices,
                            canFetch = true,
                            onFetch = { fetchOnline() },
                            onChoose = { candidate ->
                                val accept = onlineAccept
                                if (accept != null && !onlineBusy) {
                                    onlineBusy = true
                                    scope.launch {
                                        try {
                                            applyOnline(
                                                runCatching { accept(track, candidate) }
                                                    .getOrElse {
                                                        OnlineLyricsResult.Failed(
                                                            OnlineLyricsError.OFFLINE,
                                                        )
                                                    },
                                            )
                                        } finally {
                                            onlineBusy = false
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Paste-translation editor: copy the original out, paste the
 * translation back, see the pairing (counts + shift stepper +
 * preview pairs) before saving. A count mismatch is shown, never
 * silently misaligned. Empty save / delete ask first.
 */
@Composable
private fun LyricsTranslationEditor(
    original: List<io.github.asterlywin.navora.core.lyrics.LyricLine>,
    initialText: String,
    initialShift: Int,
    hasExisting: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, Int) -> Unit,
    onDelete: () -> Unit,
) {
    var text by remember { mutableStateOf(initialText) }
    var shift by remember { mutableStateOf(initialShift) }
    var confirmDelete by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val copiedMessage = stringResource(R.string.lyrics_translation_copied)
    var copied by remember { mutableStateOf(false) }
    val aligned = remember(original, text, shift) {
        LyricsTranslationAligner.align(original, text, shift)
    }
    if (confirmDelete) {
        NavoraDialog(
    onDismiss = { confirmDelete = false },
    title = stringResource(R.string.lyrics_translation_delete),
    confirmText = stringResource(R.string.lyrics_translation_delete),
    onConfirm = onDelete,
    dismissText = stringResource(R.string.lyrics_save_cancel),
    onDismissButton = { confirmDelete = false },
) {
Text(
                    stringResource(
                        R.string.lyrics_translation_delete_confirm,
                    ),
                )
}
        return
    }
    NavoraDialog(
    onDismiss = onDismiss,
    title = stringResource(R.string.lyrics_translation_title),
    extraActions = {
    if (hasExisting) {
                        TextButton(onClick = { confirmDelete = true }) {
                            Text(
                                stringResource(R.string.lyrics_translation_delete),
                                color = NavoraIdentity.LiveRed,
                            )
                        }
                    }
    },
    confirmText = stringResource(R.string.lyrics_translation_save),
    onConfirm = {
                        if (text.isBlank() && hasExisting) {
                            confirmDelete = true
                        } else {
                            onSave(text, shift)
                        }
                    },
    dismissText = stringResource(R.string.lyrics_save_cancel),
    onDismissButton = onDismiss,
) {
Column(
                Modifier.verticalScroll(
                    androidx.compose.foundation.rememberScrollState(),
                ),
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = {
                        Text(stringResource(R.string.lyrics_translation_hint))
                    },
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = 140.dp, max = 260.dp),
                )
                Spacer(Modifier.size(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = {
                        clipboard.setText(
                            AnnotatedString(
                                LyricsTranslationAligner
                                    .originalTextForCopy(original),
                            ),
                        )
                        copied = true
                    }) {
                        Text(
                            stringResource(
                                R.string.lyrics_translation_copy_original,
                            ),
                        )
                    }
                    if (copied) {
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = copiedMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.size(8.dp))
                Text(
                    text = stringResource(
                        R.string.lyrics_translation_counts,
                        aligned.originalCount,
                        aligned.translationCount,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (aligned.countsMatch) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        NavoraIdentity.LiveRed
                    },
                )
                if (!aligned.countsMatch && !aligned.timed) {
                    Text(
                        text = stringResource(
                            R.string.lyrics_translation_mismatch,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = NavoraIdentity.LiveRed,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(
                                R.string.lyrics_translation_shift,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.size(8.dp))
                        OutlinedButton(onClick = { shift-- }) { Text("−") }
                        Text(
                            text = shift.toString(),
                            modifier = Modifier.padding(horizontal = 12.dp),
                            fontWeight = FontWeight.Bold,
                        )
                        OutlinedButton(onClick = { shift++ }) { Text("+") }
                    }
                }
                // Preview pairs: first lines exactly as they will show.
                Spacer(Modifier.size(8.dp))
                original.indices
                    .filter {
                        LyricsTranslationAligner.isAlignable(
                            original[it].text,
                        )
                    }
                    .take(6)
                    .forEach { index ->
                        Text(
                            text = original[index].text,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = aligned.byOriginalIndex[index] ?: "—",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
            }
}
}

@Composable
private fun OnlineLyricsActions(
    compact: Boolean = false,
    busy: Boolean,
    error: OnlineLyricsError?,
    choices: List<OnlineLyricsCandidate>,
    canFetch: Boolean,
    onFetch: () -> Unit,
    onChoose: (OnlineLyricsCandidate) -> Unit,
) {
    if (!canFetch) return
    Spacer(Modifier.size(12.dp))
    if (busy) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(
                text = stringResource(R.string.lyrics_online_loading),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    } else {
        Button(onClick = onFetch) {
            Text(stringResource(R.string.lyrics_online_fetch))
        }
        if (!compact) Text(
            text = stringResource(R.string.lyrics_online_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    error?.let {
        Spacer(Modifier.size(8.dp))
        Text(
            text = stringResource(
                when (it) {
                    OnlineLyricsError.OFFLINE -> R.string.lyrics_online_offline
                    OnlineLyricsError.NOT_FOUND -> R.string.lyrics_online_not_found
                    OnlineLyricsError.RATE_LIMITED -> R.string.lyrics_online_rate_limited
                    OnlineLyricsError.SERVER -> R.string.lyrics_online_server
                    OnlineLyricsError.BAD_RESPONSE -> R.string.lyrics_online_bad
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (choices.isNotEmpty()) {
        Spacer(Modifier.size(12.dp))
        Text(
            text = stringResource(R.string.lyrics_online_choose),
            style = MaterialTheme.typography.titleMedium,
        )
        choices.forEach { candidate ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable { onChoose(candidate) }
                    .padding(vertical = 8.dp),
            ) {
                Text(
                    text = candidate.trackName,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOf(candidate.artistName, candidate.albumName)
                        .filter { it.isNotBlank() }.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private val WHITESPACE_REGEX = Regex("\\s+")

/**
 * Reference-player quick-effects menu (long-press on the EQ button): real toggles and
 * built-in presets over the live [DspSettings] — the same state the DSP
 * page edits, applied by the host through settings (DspBus) immediately.
 * The menu stays open across toggles so several can flip in one visit;
 * picking a preset enables the EQ, matching the DSP page's preset row.
 */
@Composable
private fun EqQuickMenu(
    expanded: Boolean,
    dsp: DspSettings,
    onDismiss: () -> Unit,
    onChange: (DspSettings) -> Unit,
    onOpenFull: () -> Unit,
) {
    NavoraDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        EqToggleRow(
            labelRes = R.string.eq_quick_equalizer,
            checked = dsp.equalizer.enabled,
        ) { onChange(dsp.copy(equalizer = dsp.equalizer.copy(enabled = it))) }
        EqToggleRow(
            labelRes = R.string.eq_quick_limiter,
            checked = dsp.limiterEnabled,
        ) { onChange(dsp.copy(limiterEnabled = it)) }
        EqToggleRow(
            labelRes = R.string.eq_quick_normalizer,
            checked = dsp.normalizerEnabled,
        ) { onChange(dsp.copy(normalizerEnabled = it)) }
        EqToggleRow(
            labelRes = R.string.eq_quick_mono,
            checked = dsp.mono,
        ) { onChange(dsp.copy(mono = it)) }
        HorizontalDivider()
        EqualizerPreset.entries
            .filter {
                it != EqualizerPreset.CUSTOM && it != EqualizerPreset.USER
            }
            .forEach { preset ->
                DropdownMenuItem(
                    text = { Text(stringResource(preset.quickLabelRes())) },
                    onClick = {
                        onChange(
                            dsp.copy(
                                equalizer = dsp.equalizer
                                    .withPreset(preset)
                                    .copy(enabled = true),
                            ),
                        )
                    },
                    leadingIcon = {
                        if (dsp.equalizer.preset == preset &&
                            dsp.equalizer.enabled
                        ) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = NavoraIdentity.LiveRed,
                            )
                        } else {
                            Spacer(Modifier.size(24.dp))
                        }
                    },
                )
            }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.eq_quick_open_full)) },
            onClick = onOpenFull,
            leadingIcon = {
                Icon(Icons.Filled.Equalizer, contentDescription = null)
            },
        )
    }
}

@Composable
private fun EqToggleRow(
    labelRes: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(labelRes)) },
        onClick = { onCheckedChange(!checked) },
        trailingIcon = {
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        },
    )
}

private fun EqualizerPreset.quickLabelRes(): Int = when (this) {
    EqualizerPreset.FLAT -> R.string.eq_preset_flat
    EqualizerPreset.BASS -> R.string.eq_preset_bass
    EqualizerPreset.BASS_CUT -> R.string.eq_preset_bass_cut
    EqualizerPreset.TREBLE -> R.string.eq_preset_treble
    EqualizerPreset.VOCAL -> R.string.eq_preset_vocal
    EqualizerPreset.ROCK -> R.string.eq_preset_rock
    EqualizerPreset.POP -> R.string.eq_preset_pop
    EqualizerPreset.JAZZ -> R.string.eq_preset_jazz
    EqualizerPreset.CLASSICAL -> R.string.eq_preset_classical
    EqualizerPreset.ELECTRONIC -> R.string.eq_preset_electronic
    EqualizerPreset.ACOUSTIC -> R.string.eq_preset_acoustic
    EqualizerPreset.LOUDNESS -> R.string.eq_preset_loudness
    EqualizerPreset.METAL -> R.string.eq_preset_metal
    EqualizerPreset.HIP_HOP -> R.string.eq_preset_hip_hop
    EqualizerPreset.DANCE -> R.string.eq_preset_dance
    EqualizerPreset.BLUES -> R.string.eq_preset_blues
    EqualizerPreset.FOLK -> R.string.eq_preset_folk
    EqualizerPreset.COUNTRY -> R.string.eq_preset_country
    EqualizerPreset.RNB -> R.string.eq_preset_rnb
    EqualizerPreset.REGGAE -> R.string.eq_preset_reggae
    EqualizerPreset.PIANO -> R.string.eq_preset_piano
    EqualizerPreset.SPEECH -> R.string.eq_preset_speech
    EqualizerPreset.SOFT -> R.string.eq_preset_soft
    EqualizerPreset.POWERFUL -> R.string.eq_preset_powerful
    EqualizerPreset.CUSTOM -> R.string.eq_preset_flat
    EqualizerPreset.USER -> R.string.eq_preset_flat
}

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
    val enterFrom = if (title) {
        { width: Int -> direction * width / 4 }
    } else {
        { width: Int -> direction * (width + gapPx) }
    }
    val exitTo = if (title) {
        { width: Int -> -direction * width / 4 }
    } else {
        { width: Int -> -direction * (width + gapPx) }
    }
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


/**
 * Transport toggle with an unmistakable active state: LiveRed tint
 * plus a red dot under the icon (state never reads by color alone).
 * Dot space is always reserved, so the row never shifts.
 */
@Composable
internal fun TransportToggle(
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    sizeDp: Float,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(sizeDp.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                icon,
                contentDescription = contentDescription,
                tint = if (active) {
                    NavoraIdentity.LiveRed
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.semantics {
                    stateDescription = contentDescription
                },
            )
            Spacer(Modifier.height(2.dp))
            val dotScale by androidx.compose.animation.core
                .animateFloatAsState(
                    targetValue = if (active) 1f else 0f,
                    animationSpec = androidx.compose.animation.core.spring(
                        dampingRatio = 0.8f,
                        stiffness = 700f,
                    ),
                    label = "toggleDot",
                )
            Box(
                Modifier.size(5.dp)
                    .graphicsLayer {
                        scaleX = dotScale
                        scaleY = dotScale
                    }
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(
                        if (active) {
                            NavoraIdentity.LiveRed
                        } else {
                            Color.Transparent
                        },
                    )
                    .semantics {
                        this.contentDescription =
                            if (active) "toggle-dot-on" else "toggle-dot-off"
                    },
            )
        }
    }
}

/**
 * Waveform zoom pill (Aster: the bare - 1x + read as playback speed;
 * later: the pill itself was too big). Magnifier buttons in a bordered
 * pill, red while zoomed, disabled at the limits, tap the level to
 * reset to 1x. Visual pill is 28dp tall / 104dp wide (was 40x124)
 * while touch targets stay 36dp: the bordered background is a 28dp
 * layer centred inside the 36dp touch row.
 */
@Composable
private fun WaveformZoomPill(zoom: Float, onZoomChange: (Float) -> Unit) {
    val zoomed = zoom > WaveformZoom.MIN_ZOOM
    val accent = if (zoomed) {
        NavoraIdentity.LiveRed
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        Modifier
            .height(36.dp)
            .semantics {
                contentDescription = "waveform-zoom-pill"
            },
    ) {
        Box(
            Modifier
                .align(Alignment.Center)
                .width(104.dp)
                .height(28.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    1.dp,
                    if (zoomed) {
                        NavoraIdentity.LiveRed
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                    RoundedCornerShape(50),
                ),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { onZoomChange(WaveformZoom.zoomOut(zoom)) },
                enabled = zoom > WaveformZoom.MIN_ZOOM,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    Icons.Filled.ZoomOut,
                    contentDescription = stringResource(
                        R.string.nowplaying_waveform_zoom_out,
                    ),
                    tint = accent,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = if (zoom <= WaveformZoom.MIN_ZOOM) {
                    "1×"
                } else if (zoom % 1f == 0f) {
                    "%.0f×".format(zoom)
                } else {
                    "%.1f×".format(zoom)
                },
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (zoomed) FontWeight.Bold else FontWeight.Normal,
                color = accent,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .width(32.dp)
                    .height(36.dp)
                    .clickable(
                        onClickLabel = stringResource(
                            R.string.nowplaying_waveform_zoom_reset,
                        ),
                    ) { onZoomChange(WaveformZoom.MIN_ZOOM) }
                    .wrapContentHeight(Alignment.CenterVertically)
                    .semantics {
                        contentDescription = "waveform-zoom-level"
                    },
            )
            IconButton(
                onClick = { onZoomChange(WaveformZoom.zoomIn(zoom)) },
                enabled = zoom < WaveformZoom.MAX_ZOOM,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    Icons.Filled.ZoomIn,
                    contentDescription = stringResource(
                        R.string.nowplaying_waveform_zoom_in,
                    ),
                    tint = accent,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * Minimal playback-speed slider (Aster chose design 1 «اسلایدر مینیمال»
 * over the tick ruler): big centred value (tap resets to 1.00x), thin
 * track, circular thumb, red fill from the 1.00 position to the thumb,
 * end labels 0.5x / 1x / 2x. Preset detents (0.5/0.75/1.0/1.25/1.5/2.0)
 * snap while dragging with a light haptic; free 0.05 values between.
 * Range unchanged: 0.5x..2.0x. Double-tap on the track also resets.
 */
@Composable
private fun SpeedMinimalControl(
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    onClose: () -> Unit = {},
) {
    val speedLabel = stringResource(R.string.nowplaying_speed)
    val resetLabel = stringResource(R.string.nowplaying_speed_reset)
    val current = SpeedRuler.sanitize(speed)
    val active = current != 1f
    val trackColor = MaterialTheme.colorScheme.outline
    val detentColor = MaterialTheme.colorScheme.onSurfaceVariant
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    var lastSnapped by remember { mutableStateOf<Float?>(null) }
    fun applyTouch(fraction: Float) {
        val next = SpeedRuler.speedAt(fraction)
        if (SpeedRuler.isPreset(next) && next != lastSnapped) {
            lastSnapped = next
            haptics.performHapticFeedback(
                androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove,
            )
        } else if (!SpeedRuler.isPreset(next)) {
            lastSnapped = null
        }
        onSpeedChange(next)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Box(Modifier.fillMaxWidth()) {
            // Label tap closes the control (the second row that opened
            // it is hidden while it is open).
            Text(
                text = speedLabel,
                fontSize = 12.7.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .clickable { onClose() }
                    .padding(vertical = 4.dp),
            )
            Text(
                text = localizedDigits("×%.2f".format(current)),
                fontSize = 28.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = if (active) {
                    NavoraIdentity.LiveRed
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier
                    .align(Alignment.Center)
                    .clickable(onClickLabel = resetLabel) { onSpeedChange(1f) }
                    .padding(horizontal = 12.dp, vertical = 2.dp)
                    .semantics { contentDescription = "speed-value" },
            )
        }
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(46.dp)
                .semantics {
                    contentDescription = speedLabel
                    progressBarRangeInfo =
                        androidx.compose.ui.semantics.ProgressBarRangeInfo(
                            current = current,
                            range = SpeedRuler.MIN_SPEED..SpeedRuler.MAX_SPEED,
                        )
                    setProgress { target ->
                        onSpeedChange(SpeedRuler.sanitize(target))
                        true
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { offset ->
                            applyTouch(offset.x / size.width)
                        },
                        onDoubleTap = { onSpeedChange(1f) },
                    )
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        applyTouch(change.position.x / size.width)
                    }
                },
        ) {
            val widthPx = constraints.maxWidth.toFloat()
            Canvas(Modifier.fillMaxSize()) {
                val midY = 16.dp.toPx()
                val oneX = SpeedRuler.fraction(1f) * size.width
                val thumbX = SpeedRuler.fraction(current) * size.width
                // Thin base track.
                drawLine(
                    color = trackColor.copy(alpha = 0.55f),
                    start = Offset(0f, midY),
                    end = Offset(size.width, midY),
                    strokeWidth = 2.dp.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
                // Red fill from the 1.00 position to the thumb.
                if (active) {
                    drawLine(
                        color = NavoraIdentity.LiveRed,
                        start = Offset(minOf(oneX, thumbX), midY),
                        end = Offset(maxOf(oneX, thumbX), midY),
                        strokeWidth = 3.dp.toPx(),
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                }
                // Preset detent dots on the track.
                SpeedRuler.PRESETS.forEach { preset ->
                    drawCircle(
                        color = if (preset == 1f) {
                            NavoraIdentity.LiveRed
                        } else {
                            detentColor.copy(alpha = 0.7f)
                        },
                        radius = 2.dp.toPx(),
                        center = Offset(
                            SpeedRuler.fraction(preset) * size.width,
                            midY,
                        ),
                    )
                }
                // Circular thumb with a dark core ring.
                drawCircle(
                    color = if (active) {
                        NavoraIdentity.LiveRed
                    } else {
                        detentColor
                    },
                    radius = 10.dp.toPx(),
                    center = Offset(thumbX, midY),
                )
                drawCircle(
                    color = androidx.compose.ui.graphics.Color.White,
                    radius = 4.dp.toPx(),
                    center = Offset(thumbX, midY),
                )
            }
            // End labels at their true positions: 0.5x / 1x / 2x.
            listOf(0.5f, 1.0f, 2.0f).forEach { preset ->
                val fraction = SpeedRuler.fraction(preset)
                Text(
                    text = localizedDigits(
                        if (preset % 1f == 0f) {
                            "%.0f×".format(preset)
                        } else {
                            "%.1f×".format(preset)
                        },
                    ),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = if (preset == current) {
                        NavoraIdentity.LiveRed
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset(
                            x = with(
                                androidx.compose.ui.platform.LocalDensity.current,
                            ) {
                                ((fraction * widthPx) - 12f)
                                    .coerceIn(0f, widthPx - 24f)
                                    .toDp()
                            },
                        )
                        .clickable { onSpeedChange(preset) }
                        .padding(horizontal = 2.dp, vertical = 1.dp),
                )
            }
        }
    }
}
