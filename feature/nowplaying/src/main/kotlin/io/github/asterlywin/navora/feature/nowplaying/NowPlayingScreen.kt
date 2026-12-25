package io.github.asterlywin.navora.feature.nowplaying

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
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
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Lyrics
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
import androidx.compose.material3.Switch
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import io.github.asterlywin.navora.core.ui.SharpSlider
import io.github.asterlywin.navora.core.ui.TrackRow
import io.github.asterlywin.navora.core.ui.formatDuration
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.RepeatMode
import io.github.asterlywin.navora.core.lyrics.LyricsDocument

@OptIn(ExperimentalMaterial3Api::class)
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
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val track = state.currentTrack
    var queueOpen by remember { mutableStateOf(false) }
    var lyricsOpen by remember { mutableStateOf(false) }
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
        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Artwork(
            artworkUri = track.artworkUri,
            contentDescription = track.album,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .padding(horizontal = 16.dp),
            placeholder = ArtworkPlaceholder.MaskDisc,
        )
        Spacer(Modifier.size(24.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        // Live radio title (ICY) and reconnect state, phase 6.
        state.streamTitle?.takeIf { it.isNotBlank() }?.let { liveTitle ->
            Text(
                text = liveTitle,
                style = MaterialTheme.typography.bodyLarge,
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
        val subtitle = listOf(track.artistDisplay, track.album)
            .filter { it.isNotBlank() }.joinToString(" • ")
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.size(8.dp))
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
        Spacer(Modifier.size(8.dp))
        CrackDivider(Modifier.fillMaxWidth(0.7f))
        Spacer(Modifier.size(8.dp))

        val duration = state.durationMs.coerceAtLeast(1L)
        val shownPosition = scrubbing?.let { (it * duration).toLong() } ?: state.positionMs
        SharpSlider(
            value = (shownPosition.toFloat() / duration).coerceIn(0f, 1f),
            onValueChange = { scrubbing = it },
            onValueChangeFinished = {
                scrubbing?.let { controller.seekTo((it * duration).toLong()) }
                scrubbing = null
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                formatDuration(shownPosition),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            )
            Text(
                formatDuration(state.durationMs),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            )
        }
        Spacer(Modifier.size(8.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { controller.setShuffle(!state.shuffle) }) {
                Icon(
                    Icons.Filled.Shuffle,
                    contentDescription = stringResource(R.string.nowplaying_shuffle),
                    tint = if (state.shuffle) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            IconButton(onClick = { controller.previous() }) {
                Icon(
                    Icons.Filled.SkipPrevious,
                    contentDescription = stringResource(R.string.nowplaying_previous),
                    modifier = Modifier.size(36.dp),
                )
            }
            Box(
                Modifier
                    .size(72.dp)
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
                    .clickable { controller.togglePlayPause() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(
                        if (state.isPlaying) R.string.nowplaying_pause else R.string.nowplaying_play,
                    ),
                    tint = NavoraIdentity.TextPrimary,
                    modifier = Modifier.size(40.dp),
                )
            }
            IconButton(onClick = { controller.next() }) {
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
            ) {
                Icon(
                    if (state.repeat == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    contentDescription = stringResource(R.string.nowplaying_repeat),
                    tint = if (state.repeat != RepeatMode.OFF) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        Spacer(Modifier.size(16.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { onToggleFavorite(track) }) {
                Icon(
                    if (track.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = stringResource(R.string.nowplaying_favorite),
                    tint = if (track.isFavorite) {
                        NavoraIdentity.LiveRed
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Box {
                IconButton(onClick = { sleepMenuOpen = true }) {
                    Icon(
                        Icons.Filled.Snooze,
                        contentDescription = stringResource(R.string.nowplaying_sleep_timer),
                        tint = if (state.sleepTimerEndsAtMs != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                DropdownMenu(expanded = sleepMenuOpen, onDismissRequest = { sleepMenuOpen = false }) {
                    listOf(0, 5, 10, 15, 30, 45, 60, 90).forEach { minutes ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (minutes == 0) {
                                        stringResource(R.string.nowplaying_sleep_off)
                                    } else {
                                        stringResource(R.string.nowplaying_sleep_minutes, minutes)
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
            IconButton(onClick = {
                val position = state.positionMs
                scope.launch {
                    runCatching { repository?.addBookmark(track.id, position) }
                        .onSuccess {
                            snackbar.showSnackbar(
                                bookmarkAddedMessage.format(formatDuration(position)),
                            )
                        }
                }
            }) {
                Icon(
                    Icons.Filled.BookmarkAdd,
                    contentDescription = stringResource(R.string.action_add_bookmark),
                )
            }
            IconButton(onClick = { bookmarksOpen = true }) {
                Icon(
                    Icons.Filled.Bookmark,
                    contentDescription = stringResource(R.string.bookmarks_title),
                )
            }
            if (showLyrics && lyricsLoader != null) {
                IconButton(onClick = { lyricsOpen = true }) {
                    Icon(
                        Icons.Filled.Lyrics,
                        contentDescription = stringResource(R.string.nowplaying_lyrics),
                    )
                }
            }
            if (onOpenFileInfo != null) {
                IconButton(onClick = { onOpenFileInfo(track) }) {
                    Icon(
                        Icons.Filled.Info,
                        contentDescription = stringResource(R.string.nowplaying_file_info),
                    )
                }
            }
            IconButton(onClick = onOpenEqualizer) {
                Icon(
                    Icons.Filled.Equalizer,
                    contentDescription = stringResource(R.string.nowplaying_equalizer),
                )
            }
            IconButton(onClick = { queueOpen = true }) {
                Icon(
                    Icons.Filled.QueueMusic,
                    contentDescription = stringResource(R.string.nowplaying_queue),
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.smart_shuffle),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.smart_shuffle_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = state.smartShuffle,
                onCheckedChange = { enabled ->
                    controller.setSmartShuffle(enabled)
                    onSmartShuffleChanged(enabled)
                },
            )
        }
        SnackbarHost(snackbar)

        if (state.errorMessage != null) {
            Spacer(Modifier.size(12.dp))
            Text(
                text = stringResource(R.string.nowplaying_error),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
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

    if (lyricsOpen && lyricsLoader != null) {
        LyricsSheet(
            track = track,
            positionMs = state.positionMs,
            loader = lyricsLoader,
            onSeek = { controller.seekTo(it) },
            onDismiss = { lyricsOpen = false },
        )
    }

    if (queueOpen) {
        ModalBottomSheet(onDismissRequest = { queueOpen = false }) {
            Text(
                text = stringResource(R.string.nowplaying_queue),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn(Modifier.fillMaxWidth()) {
                itemsIndexed(state.queue, key = { index, t -> "$index-${t.id}" }) { index, item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            TrackRow(
                                track = item,
                                isCurrent = index == state.currentIndex,
                                onClick = {
                                    controller.seekToIndex(index)
                                    queueOpen = false
                                },
                            )
                        }
                        IconButton(
                            onClick = { controller.moveInQueue(index, index - 1) },
                            enabled = index > 0,
                        ) {
                            Icon(
                                Icons.Filled.KeyboardArrowUp,
                                contentDescription = stringResource(R.string.nowplaying_move_up),
                            )
                        }
                        IconButton(
                            onClick = { controller.moveInQueue(index, index + 1) },
                            enabled = index < state.queue.lastIndex,
                        ) {
                            Icon(
                                Icons.Filled.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.nowplaying_move_down),
                            )
                        }
                        IconButton(onClick = { controller.removeFromQueue(index) }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.nowplaying_remove),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.size(24.dp))
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LyricsSheet(
    track: Track,
    positionMs: Long,
    loader: suspend (Track) -> LyricsDocument?,
    onSeek: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var document by remember(track.id, track.uri) { mutableStateOf<LyricsDocument?>(null) }
    var loaded by remember(track.id, track.uri) { mutableStateOf(false) }
    LaunchedEffect(track.id, track.uri) {
        document = runCatching { loader(track) }.getOrNull()
        loaded = true
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            text = stringResource(R.string.nowplaying_lyrics),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        val doc = document
        when {
            !loaded -> Box(
                Modifier.fillMaxWidth().padding(32.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.nowplaying_lyrics)) }
            doc == null || doc.lines.isEmpty() -> Text(
                text = stringResource(R.string.lyrics_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            )
            else -> {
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
                    modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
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
        }
        Spacer(Modifier.size(24.dp))
    }
}
