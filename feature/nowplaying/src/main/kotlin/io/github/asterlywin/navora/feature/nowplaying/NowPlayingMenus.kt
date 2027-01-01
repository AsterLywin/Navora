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
 * Player overflow menu (the reference player order): file info, favorite, go to
 * album / playlist, share, send to playlists, remove from playlist,
 * remove from device. A null action hides its item — never a dead
 * item. In RTL the icon sits at the physical left with the label
 * right-aligned, exactly like the reference screenshot.
 */
@Composable
internal fun PlayerOverflowMenu(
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
internal fun localizedDigits(text: String): String {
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
internal fun LyricsContent(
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
    // Host snackbar: manual translation save/delete failures surface
    // here instead of failing silently.
    snackbar: SnackbarHostState,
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
    var displayMode by rememberSaveable(track.id, key = "navora.nowplaying.NowPlayingMenus.displayMode:${track.id}") {
        mutableStateOf(LyricsDisplayMode.BOTH)
    }
    var translationEditorOpen by remember(track.id) { mutableStateOf(false) }
    val translationSaveFailedMessage =
        stringResource(R.string.lyrics_translation_save_failed)
    val translationDeleteFailedMessage =
        stringResource(R.string.lyrics_translation_delete_failed)
    val lyricsSaveFailedMessage =
        stringResource(R.string.lyrics_user_save_failed)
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
                }.onFailure {
                    Log.w(
                        "NowPlaying",
                        "Imported lyrics save failed: " +
                            it.javaClass.simpleName,
                    )
                    snackbar.showSnackbar(lyricsSaveFailedMessage)
                }
            }
        }
    }
    fun saveUserLyrics(text: String) {
        val repo = repository ?: return
        scope.launch {
            runCatching { repo.saveUserLyrics(track.id, text) }
                .onFailure {
                    Log.w(
                        "NowPlaying",
                        "User lyrics save failed: " +
                            it.javaClass.simpleName,
                    )
                    snackbar.showSnackbar(lyricsSaveFailedMessage)
                }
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
            }.onFailure {
                // Automatic read-back, not a manual save: log only.
                Log.w(
                    "NowPlaying",
                    "Embedded translation read-back save failed: " +
                        it.javaClass.simpleName,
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
                        .onFailure {
                            Log.w(
                                "NowPlaying",
                                "User lyrics delete failed: " +
                                    it.javaClass.simpleName,
                            )
                            snackbar.showSnackbar(lyricsSaveFailedMessage)
                        }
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
                                }.onFailure {
                                    Log.w(
                                        "NowPlaying",
                                        "Translation save failed: " +
                                            it.javaClass.simpleName,
                                    )
                                    snackbar.showSnackbar(
                                        translationSaveFailedMessage,
                                    )
                                }
                            }
                        },
                        onDelete = {
                            translationEditorOpen = false
                            scope.launch {
                                runCatching {
                                    repository.deleteLyricsTranslation(track.id)
                                }.onFailure {
                                    Log.w(
                                        "NowPlaying",
                                        "Translation delete failed: " +
                                            it.javaClass.simpleName,
                                    )
                                    snackbar.showSnackbar(
                                        translationDeleteFailedMessage,
                                    )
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
                val listState = rememberSaveable(saver = androidx.compose.foundation.lazy.LazyListState.Saver, key = "navora.nowplaying.lyricsScroll") { androidx.compose.foundation.lazy.LazyListState() }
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
internal fun LyricsTranslationEditor(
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
internal fun OnlineLyricsActions(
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

internal val WHITESPACE_REGEX = Regex("\\s+")

