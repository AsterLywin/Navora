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
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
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
import io.github.asterlywin.navora.core.ui.ProfessionalTrackList
import io.github.asterlywin.navora.core.ui.SelectionActionBar
import io.github.asterlywin.navora.core.ui.TrackListMode
import io.github.asterlywin.navora.core.ui.TrackMenuActions
import io.github.asterlywin.navora.core.ui.TrackSelection
import io.github.asterlywin.navora.core.ui.formatDuration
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
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val track = state.currentTrack
    var queueOpen by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(NowPlayingTab.INFO) }
    var bookmarksOpen by remember { mutableStateOf(false) }
    var sleepMenuOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val bookmarkAddedMessage = stringResource(R.string.bookmark_added)
    var scrubbing by remember { mutableStateOf<Float?>(null) }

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
                Box {
                    IconButton(
                        onClick = { sleepMenuOpen = true },
                        modifier = Modifier.size(47.3.dp),
                    ) {
                        Icon(
                            Icons.Filled.Snooze,
                            contentDescription = stringResource(
                                R.string.nowplaying_sleep_timer,
                            ),
                            tint = if (state.sleepTimerEndsAtMs != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    DropdownMenu(
                        expanded = sleepMenuOpen,
                        onDismissRequest = { sleepMenuOpen = false },
                    ) {
                        listOf(0, 5, 10, 15, 30, 45, 60, 90).forEach { minutes ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (minutes == 0) {
                                            stringResource(R.string.nowplaying_sleep_off)
                                        } else {
                                            stringResource(
                                                R.string.nowplaying_sleep_minutes, minutes,
                                            )
                                        },
                                    )
                                },
                                onClick = {
                                    controller.setSleepTimer(minutes)
                                    sleepMenuOpen = false
                                },
                            )
                        }
                    }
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
                    onClick = { bookmarksOpen = true },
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
                        onClick = { tab = NowPlayingTab.LYRICS },
                    )
                }
                TrackInfoTab(
                    text = stringResource(R.string.nowplaying_tab_info),
                    selected = tab == NowPlayingTab.INFO || !lyricsAvailable,
                    onClick = { tab = NowPlayingTab.INFO },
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
            val duration = state.durationMs.coerceAtLeast(1L)
            val shownPosition = scrubbing?.let { (it * duration).toLong() }
                ?: state.positionMs
            WaveformSeekBar(
                fraction = (shownPosition.toFloat() / duration).coerceIn(0f, 1f),
                seed = track.id,
                contentDescription = stringResource(R.string.nowplaying_seek),
                onSeekFraction = { fraction ->
                    scrubbing = fraction
                    controller.seekTo((fraction * duration).toLong())
                    scrubbing = null
                },
                abStartFraction = state.abRepeatStartMs?.let {
                    it.toFloat() / duration
                },
                abEndFraction = state.abRepeatEndMs?.let { it.toFloat() / duration },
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
                    formatDuration(state.durationMs),
                    fontSize = 12.7.sp,
                    fontFamily = FontFamily.Monospace,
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
                            ) { queueOpen = true }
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

    if (bookmarksOpen && repository != null) {
        val bookmarks by repository.observeBookmarksForTrack(track.id)
            .collectAsStateWithLifecycle(initialValue = emptyList())
        ModalBottomSheet(onDismissRequest = { bookmarksOpen = false }) {
            Text(
                text = stringResource(R.string.bookmarks_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (bookmarks.isEmpty()) {
                Text(
                    text = stringResource(R.string.bookmarks_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            LazyColumn(Modifier.fillMaxWidth()) {
                itemsIndexed(bookmarks, key = { _, b -> b.id }) { _, bookmark ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                controller.seekTo(bookmark.positionMs)
                                controller.play()
                                bookmarksOpen = false
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Bookmark, contentDescription = null)
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (bookmark.isAuto) {
                                    stringResource(R.string.bookmark_auto)
                                } else {
                                    bookmark.label.ifBlank { track.title }
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = formatDuration(bookmark.positionMs),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = {
                            scope.launch {
                                runCatching { repository.deleteBookmark(bookmark.id) }
                            }
                        }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.bookmark_delete),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.size(24.dp))
        }
    }

    if (queueOpen) {
        var queueMode by remember { mutableStateOf(TrackListMode.NORMAL) }
        val queueSelection = remember { TrackSelection() }
        ModalBottomSheet(onDismissRequest = { queueOpen = false }) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.nowplaying_queue),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = {
                    queueMode = if (queueMode == TrackListMode.SORTING) {
                        TrackListMode.NORMAL
                    } else {
                        TrackListMode.SORTING
                    }
                }) {
                    Icon(
                        Icons.Filled.SwapVert,
                        contentDescription = stringResource(
                            io.github.asterlywin.navora.core.ui.R.string.action_manual_sort,
                        ),
                    )
                }
                IconButton(onClick = {
                    queueMode = if (queueMode == TrackListMode.SELECTION) {
                        queueSelection.clear()
                        TrackListMode.NORMAL
                    } else {
                        TrackListMode.SELECTION
                    }
                }) {
                    Icon(
                        Icons.Filled.CheckBox,
                        contentDescription = stringResource(
                            io.github.asterlywin.navora.core.ui.R.string.selection_mode,
                        ),
                    )
                }
                if (repository != null && state.queue.isNotEmpty()) {
                    IconButton(onClick = {
                        scope.launch {
                            runCatching {
                                val id = repository.createPlaylist(
                                    state.currentTrack?.title ?: "Queue",
                                )
                                repository.addToPlaylist(id, state.queue.map { it.id })
                            }
                        }
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = stringResource(R.string.queue_save_playlist),
                        )
                    }
                }
                IconButton(
                    onClick = { controller.clearQueue() },
                    enabled = state.queue.isNotEmpty(),
                ) {
                    Icon(
                        Icons.Filled.DeleteSweep,
                        contentDescription = stringResource(
                            io.github.asterlywin.navora.core.ui.R.string.menu_clear_queue,
                        ),
                    )
                }
            }
            Box(Modifier.fillMaxWidth()) {
                ProfessionalTrackList(
                    tracks = state.queue,
                    currentTrackId = state.currentTrack?.id,
                    mode = queueMode,
                    selection = queueSelection,
                    onModeChange = { queueMode = it },
                    onPlay = { index ->
                        controller.seekToIndex(index)
                        queueOpen = false
                    },
                    showQueueNumbers = true,
                    menuActions = { selected ->
                        val item = selected.first()
                        TrackMenuActions(
                            play = {
                                val index = state.queue.indexOfFirst { it.id == item.id }
                                if (index >= 0) {
                                    controller.seekToIndex(index)
                                    queueOpen = false
                                }
                            },
                            fileInfo = trackActions?.let { { it.onFileInfo(item) } },
                            addBookmark = trackActions?.let { { it.onAddBookmark(selected) } },
                            addToQueue = { controller.addAllToQueue(selected) },
                            insertAfterPlaying = { controller.playNextAll(selected) },
                            addToQueueBeginning = {
                                controller.addToQueueBeginning(selected)
                            },
                            removeFromQueue = {
                                state.queue.indices.reversed()
                                    .filter { state.queue[it].id == item.id }
                                    .forEach { controller.removeFromQueue(it) }
                            },
                            clearQueue = { controller.clearQueue() },
                            share = trackActions?.let { { it.onShare(selected) } },
                            copyTo = trackActions?.let { { it.onCopyTo(selected) } },
                            moveTo = trackActions?.let { { it.onMoveTo(selected) } },
                            sendToPlaylists = trackActions?.let {
                                { it.onSendToPlaylists(selected) }
                            },
                            setRingtone = trackActions?.let { { it.onSetRingtone(item) } },
                            removeFromDevice = trackActions?.let {
                                { it.onRemoveFromDevice(selected) }
                            },
                        )
                    },
                    onReorder = { order ->
                        // Live drag: mirror each step into the real queue.
                        val currentIds = controller.state.value.queue.map { it.id }
                        val targetIds = order.map { it.id }
                        if (currentIds.size == targetIds.size &&
                            currentIds.toSet() == targetIds.toSet()
                        ) {
                            val from = currentIds.indices.firstOrNull {
                                currentIds[it] != targetIds[it]
                            }
                            if (from != null) {
                                val to = targetIds.indexOf(currentIds[from])
                                if (to >= 0) controller.moveInQueue(from, to)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (queueMode == TrackListMode.SELECTION) {
                    SelectionActionBar(
                        count = queueSelection.count,
                        onClose = {
                            queueSelection.clear()
                            queueMode = TrackListMode.NORMAL
                        },
                        onSelectAll = {
                            queueSelection.selectAll(state.queue.map { it.id })
                        },
                        onInvert = { queueSelection.invert(state.queue.map { it.id }) },
                        onSendToPlaylists = trackActions?.let { actions ->
                            {
                                actions.onSendToPlaylists(
                                    state.queue.filter { it.id in queueSelection.selectedIds },
                                )
                                queueSelection.clear()
                                queueMode = TrackListMode.NORMAL
                            }
                        },
                        onDelete = {
                            state.queue.indices.reversed()
                                .filter { state.queue[it].id in queueSelection.selectedIds }
                                .forEach { controller.removeFromQueue(it) }
                            queueSelection.clear()
                            queueMode = TrackListMode.NORMAL
                        },
                        deleteContentDescription = stringResource(
                            io.github.asterlywin.navora.core.ui.R.string
                                .menu_remove_from_queue,
                        ),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
            Spacer(Modifier.size(24.dp))
        }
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
                LaunchedEffect(active) {
                    if (active >= 0) {
                        listState.animateScrollToItem(
                            (active - 2).coerceAtLeast(0),
                        )
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 420.dp),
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
                                val words = if (line.words.isNotEmpty()) {
                                    line.words.map { it.text }
                                } else {
                                    line.text.split(Regex("\\s+"))
                                        .filter { it.isNotEmpty() }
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
