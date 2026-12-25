package io.github.asterlywin.navora.feature.nowplaying

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.ui.Artwork
import io.github.asterlywin.navora.core.ui.ArtworkPlaceholder
import io.github.asterlywin.navora.core.ui.RatingStars
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.MaskDiscEmblem
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.ShadowShards
import io.github.asterlywin.navora.core.ui.WaveformSeekBar
import io.github.asterlywin.navora.core.ui.coverGestures
import io.github.asterlywin.navora.core.settingsschema.DEFAULT_GESTURE_ACTIONS
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.settingsschema.GestureSlot
import io.github.asterlywin.navora.core.ui.formatDuration
import io.github.asterlywin.navora.core.ui.rememberInterpolatedPositionMs
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.RepeatMode
import io.github.asterlywin.navora.core.lyrics.LyricsDocument
import io.github.asterlywin.navora.core.lyrics.OnlineLyricsCandidate
import io.github.asterlywin.navora.core.lyrics.OnlineLyricsError
import io.github.asterlywin.navora.core.lyrics.OnlineLyricsResult
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
    /** W7 managers (audit G12); null = open as an overlay on this screen. */
    onOpenQueueManager: (() -> Unit)? = null,
    onOpenBookmarkManager: (() -> Unit)? = null,
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val track = state.currentTrack
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    var tabName by rememberSaveable { mutableStateOf(NowPlayingTab.INFO.name) }
    val tab = NowPlayingTab.entries.firstOrNull { it.name == tabName }
        ?: NowPlayingTab.INFO
    var bookmarksOpen by rememberSaveable { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val bookmarkAddedMessage = stringResource(R.string.bookmark_added)
    var scrubbing by remember(track?.id) { mutableStateOf<Float?>(null) }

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
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top action row (audit §4.1: 47.3dp buttons — favorite /
            // equalizer / sleep timer; bookmark + file info kept beside).
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { onToggleFavorite(track) },
                    modifier = Modifier.size(47.3.dp),
                ) {
                    Icon(
                        if (track.isFavorite) Icons.Filled.Favorite
                        else Icons.Filled.FavoriteBorder,
                        contentDescription = stringResource(R.string.nowplaying_favorite),
                        tint = if (track.isFavorite) {
                            NavoraIdentity.LiveRed
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                IconButton(onClick = onOpenEqualizer, modifier = Modifier.size(47.3.dp)) {
                    Icon(
                        Icons.Filled.Equalizer,
                        contentDescription = stringResource(R.string.nowplaying_equalizer),
                    )
                }
                IconButton(
                    onClick = { sleepOpen = true },
                    modifier = Modifier.size(47.3.dp),
                ) {
                    Icon(
                        Icons.Filled.Snooze,
                        contentDescription = stringResource(
                            R.string.nowplaying_sleep_timer,
                        ),
                        tint = if (state.sleepTimer != null) {
                            NavoraIdentity.LiveRed
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = {
                        val position = state.positionMs
                        scope.launch {
                            runCatching { repository?.addBookmark(track.id, position) }
                                .onSuccess {
                                    snackbar.showSnackbar(
                                        bookmarkAddedMessage.format(
                                            formatDuration(position),
                                        ),
                                    )
                                }
                        }
                    },
                    modifier = Modifier.size(47.3.dp),
                ) {
                    Icon(
                        Icons.Filled.BookmarkAdd,
                        contentDescription = stringResource(R.string.action_add_bookmark),
                    )
                }
                IconButton(
                    onClick = {
                        if (onOpenBookmarkManager != null) {
                            onOpenBookmarkManager()
                        } else {
                            bookmarksOpen = true
                        }
                    },
                    modifier = Modifier.size(47.3.dp),
                ) {
                    Icon(
                        Icons.Filled.Bookmark,
                        contentDescription = stringResource(R.string.bookmarks_title),
                    )
                }
                if (onOpenFileInfo != null) {
                    IconButton(
                        onClick = { onOpenFileInfo(track) },
                        modifier = Modifier.size(47.3.dp),
                    ) {
                        Icon(
                            Icons.Filled.Info,
                            contentDescription = stringResource(
                                R.string.nowplaying_file_info,
                            ),
                        )
                    }
                }
            }

            // Square cover, sharp identity border (audit: stretched square).
            Artwork(
                artworkUri = track.artworkUri,
                contentDescription = track.album,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 21.3.dp)
                    .aspectRatio(1f)
                    .border(1.dp, MaterialTheme.colorScheme.outline)
                    .coverGestures(
                        enabled = gesturesEnabled,
                        actions = gestureActions,
                        onAction = onGestureAction,
                        onVolumeSteps = onVolumeSteps,
                    ),
                placeholder = ArtworkPlaceholder.MaskDisc,
                requestSizePx = 1024,
            )
            Spacer(Modifier.size(12.dp))

            // LYRICS / INFO tabs (audit §4.1: 66.7x25.3dp, 13.3sp bold,
            // INFO is the default page).
            val lyricsAvailable = showLyrics && lyricsLoader != null
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (lyricsAvailable) {
                    TrackInfoTab(
                        text = stringResource(R.string.nowplaying_tab_lyrics),
                        selected = tab == NowPlayingTab.LYRICS,
                        onClick = { tabName = NowPlayingTab.LYRICS.name },
                    )
                }
                TrackInfoTab(
                    text = stringResource(R.string.nowplaying_tab_info),
                    selected = tab == NowPlayingTab.INFO || !lyricsAvailable,
                    onClick = { tabName = NowPlayingTab.INFO.name },
                )
            }
            CrackDivider(Modifier.fillMaxWidth().padding(horizontal = 16.dp))

            if (tab == NowPlayingTab.LYRICS && lyricsAvailable) {
                LyricsContent(
                    track = track,
                    positionMs = state.positionMs,
                    loader = lyricsLoader!!,
                    onSeek = { controller.seekTo(it) },
                    onlineFetcher = onlineLyricsFetcher,
                    onlineAccept = onlineLyricsAccept,
                    onlineAuto = onlineLyricsAuto,
                    wordByWord = wordByWordLyrics,
                )
            } else {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = track.title,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.basicMarquee(),
                    )
                    state.streamTitle?.takeIf { it.isNotBlank() }?.let { liveTitle ->
                        Text(
                            text = liveTitle,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (state.reconnecting) {
                        Text(
                            text = stringResource(R.string.nowplaying_reconnecting),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (track.artistDisplay.isNotBlank()) {
                        Text(
                            text = track.artistDisplay,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (track.album.isNotBlank()) {
                        Text(
                            text = track.album,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.size(4.dp))
                    RatingStars(
                        rating = track.rating,
                        onRate = { stars ->
                            scope.launch {
                                runCatching { repository?.setRating(track.id, stars) }
                            }
                        },
                    )
                    if (track.playCount > 0 || track.totalListenedMs > 0) {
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
            }

            // Waveform seekbar (audit §4.1: 53.3dp, 21.3dp side margins).
            // Own composable so the interpolated position (20fps) only
            // recomposes the bar + times, not the whole screen; the
            // service tick alone made both jump twice a second.
            SeekSection(
                trackId = track.id,
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                isPlaying = state.isPlaying,
                speed = speed,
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

            // Bottom bar (audit §4.1: 122.7dp, two rows).
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline)
                    .padding(horizontal = 10.7.dp, vertical = 10.7.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().height(66.7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { controller.setShuffle(!state.shuffle) },
                        modifier = Modifier.size(53.3.dp),
                    ) {
                        Icon(
                            Icons.Filled.Shuffle,
                            contentDescription = stringResource(
                                R.string.nowplaying_shuffle,
                            ),
                            tint = if (state.shuffle) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    // Long-press = seek step (audit transport hold).
                    Box(
                        Modifier.size(53.3.dp).combinedClickable(
                            onClick = { controller.previous() },
                            onLongClick = { controller.seekBackward() },
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.SkipPrevious,
                            contentDescription = stringResource(R.string.nowplaying_previous),
                            modifier = Modifier.size(36.dp),
                        )
                    }
                    Box(
                        Modifier
                            .size(66.7.dp)
                            .clip(CircleShape)
                            .background(NavoraIdentity.Background)
                            .border(
                                width = 2.dp,
                                color = if (state.isPlaying) {
                                    NavoraIdentity.LiveRed
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                shape = CircleShape,
                            )
                            .combinedClickable(
                                onClick = { controller.togglePlayPause() },
                                onLongClick = { controller.stop() },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (state.isPlaying) Icons.Filled.Pause
                            else Icons.Filled.PlayArrow,
                            contentDescription = stringResource(
                                if (state.isPlaying) R.string.nowplaying_pause
                                else R.string.nowplaying_play,
                            ),
                            tint = NavoraIdentity.TextPrimary,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                    // Long-press = seek step (audit transport hold).
                    Box(
                        Modifier.size(53.3.dp).combinedClickable(
                            onClick = { controller.next() },
                            onLongClick = { controller.seekForward() },
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.SkipNext,
                            contentDescription = stringResource(R.string.nowplaying_next),
                            modifier = Modifier.size(36.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            controller.setRepeat(
                                when (state.repeat) {
                                    RepeatMode.OFF -> RepeatMode.ALL
                                    RepeatMode.ALL -> RepeatMode.ONE
                                    RepeatMode.ONE -> RepeatMode.OFF
                                },
                            )
                        },
                        modifier = Modifier.size(53.3.dp),
                    ) {
                        Icon(
                            if (state.repeat == RepeatMode.ONE) Icons.Filled.RepeatOne
                            else Icons.Filled.Repeat,
                            contentDescription = stringResource(
                                R.string.nowplaying_repeat,
                            ),
                            tint = if (state.repeat != RepeatMode.OFF) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                // Second row (audit): speed / queue info / A-B.
                Row(
                    Modifier.fillMaxWidth().height(42.7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "%.2f×".format(speed),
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
                            ) {
                                val presets = listOf(
                                    0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f,
                                )
                                val next = presets.firstOrNull { it > speed + 0.01f }
                                    ?: presets.first()
                                onSpeedChange(next)
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                    Text(
                        text = stringResource(
                            R.string.nowplaying_queue_position,
                            state.currentIndex + 1,
                            state.queue.size,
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
                    Text(
                        text = when {
                            state.abRepeatEndMs != null -> "A-B"
                            state.abRepeatStartMs != null ->
                                stringResource(R.string.nowplaying_ab_set_a)
                            else -> "A-B"
                        },
                        fontSize = 12.7.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (state.abRepeatStartMs != null) {
                            FontWeight.Bold
                        } else {
                            FontWeight.Normal
                        },
                        color = if (state.abRepeatStartMs != null) {
                            NavoraIdentity.LiveRed
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .clickable(
                                onClickLabel = stringResource(
                                    R.string.nowplaying_ab_repeat,
                                ),
                            ) { controller.cycleAbRepeat() }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                // Smart shuffle as a toggle chip — no settings switch on
                // this screen (audit G7).
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(R.string.smart_shuffle),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.smartShuffle) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .border(
                                1.dp,
                                if (state.smartShuffle) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                            )
                            .clickable {
                                val enabled = !state.smartShuffle
                                controller.setSmartShuffle(enabled)
                                onSmartShuffleChanged(enabled)
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            SnackbarHost(snackbar)
        }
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
    if (bookmarksOpen && repository != null) {
        androidx.compose.material3.Surface(
            Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            BookmarkManagerScreen(
                controller = controller,
                repository = repository,
                onBack = { bookmarksOpen = false },
                trackActions = trackActions,
            )
        }
    }
    if (queueOpen) {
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
    trackId: Long,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    speed: Float,
    abRepeatStartMs: Long?,
    abRepeatEndMs: Long?,
    scrubbing: Float?,
    onScrubbingChange: (Float?) -> Unit,
    onSeek: (Long) -> Unit,
) {
    val duration = durationMs.coerceAtLeast(1L)
    val interpolated = rememberInterpolatedPositionMs(
        positionMs = positionMs,
        isPlaying = isPlaying,
        durationMs = durationMs,
        speed = speed,
        resetKey = trackId,
    )
    val shownPosition = scrubbing?.let { (it * duration).toLong() }
        ?: interpolated
    WaveformSeekBar(
        fraction = (shownPosition.toFloat() / duration).coerceIn(0f, 1f),
        seed = trackId,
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 21.3.dp)
            .height(53.3.dp),
    )
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 21.3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            formatDuration(shownPosition),
            fontSize = 12.7.sp,
            fontFamily = FontFamily.Monospace,
        )
        Text(
            formatDuration(durationMs),
            fontSize = 12.7.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}
private enum class NowPlayingTab { LYRICS, INFO }

/** LYRICS/INFO tab at audit size 66.7x25.3dp, 13.3sp bold (§4.1). */
@Composable
private fun TrackInfoTab(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .width(66.7.dp)
            .height(25.3.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = text,
                fontSize = 13.3.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
            )
            Box(
                Modifier
                    .width(66.7.dp)
                    .height(2.dp)
                    .background(
                        if (selected) NavoraIdentity.LiveRed
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                    ),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LyricsContent(
    track: Track,
    positionMs: Long,
    loader: suspend (Track) -> LyricsDocument?,
    onSeek: (Long) -> Unit,
    onlineFetcher: (suspend (Track) -> OnlineLyricsResult)? = null,
    onlineAccept: (suspend (Track, OnlineLyricsCandidate) -> OnlineLyricsResult)? = null,
    onlineAuto: Boolean = false,
    wordByWord: Boolean = true,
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
    val scope = rememberCoroutineScope()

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
            (document == null || document?.lines.isNullOrEmpty())
        ) {
            fetchOnline()
        }
    }
    Column(Modifier.fillMaxWidth()) {
        val doc = document
        when {
            !loaded -> Box(
                Modifier.fillMaxWidth().padding(32.dp),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator(Modifier.size(24.dp)) }
            doc == null || doc.lines.isEmpty() -> Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            ) {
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
                val active = if (doc.isSynced) doc.activeIndex(positionMs) else -1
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
                                (active - 2).coerceAtLeast(0),
                            )
                        } finally {
                            autoScrolling = false
                        }
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().heightIn(
                        min = 160.dp,
                        max = minOf(
                            420.dp,
                            (LocalConfiguration.current.screenHeightDp * 0.45f).dp,
                        ),
                    ),
                ) {
                    itemsIndexed(doc.lines, key = { index, line -> "$index-${line.timeMs}" }) {
                        index, line ->
                        val isActive = index == active
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = line.timeMs != null) {
                                    line.timeMs?.let(onSeek)
                                }
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isActive) {
                                Box(
                                    Modifier
                                        .size(width = 3.dp, height = 22.dp)
                                        .background(NavoraIdentity.LiveRed),
                                )
                                Spacer(Modifier.size(10.dp))
                            }
                            if (isActive && wordByWord && line.timeMs != null) {
                                // Word-by-word: sung words in live red, the
                                // rest of the line in primary text.
                                val nextTime = doc.lines.getOrNull(index + 1)?.timeMs
                                val sung = line.sungWordCount(positionMs, nextTime)
                                // Remembered: split + Regex compile ran
                                // on every 500ms tick for the active line.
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
                                Text(
                                    text = buildAnnotatedString {
                                        words.forEachIndexed { wordIndex, word ->
                                            if (wordIndex > 0) append(" ")
                                            withStyle(
                                                SpanStyle(
                                                    color = if (wordIndex < sung) {
                                                        sungColor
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
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            } else {
                                Text(
                                    text = line.text,
                                    style = if (isActive) {
                                        MaterialTheme.typography.titleMedium
                                    } else {
                                        MaterialTheme.typography.bodyLarge
                                    },
                                    color = if (isActive) {
                                        NavoraIdentity.LiveRed
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }
                }
                if (onlineFetcher != null && onlineSource == null) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        OnlineLyricsActions(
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

@Composable
private fun OnlineLyricsActions(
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
        Text(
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
