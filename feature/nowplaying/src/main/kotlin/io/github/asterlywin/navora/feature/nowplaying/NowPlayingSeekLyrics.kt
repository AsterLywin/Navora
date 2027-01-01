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

@Composable
internal fun SeekSection(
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
    var waveformZoom by rememberSaveable(track.id, key = "navora.nowplaying.NowPlayingSeekLyrics.waveformZoom:${track.id}") {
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
internal fun ElapsedTimeText(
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
internal fun karaokeAnnotatedString(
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
internal fun InlineLyrics(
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
        // After the track-change transition settles (note shows
        // meanwhile); rapid skips cancel before any file/DB read.
        delay(450L)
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

internal enum class NowPlayingTab { LYRICS, INFO }

