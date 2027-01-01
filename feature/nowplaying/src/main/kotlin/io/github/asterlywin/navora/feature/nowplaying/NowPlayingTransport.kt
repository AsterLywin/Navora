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
internal fun WaveformZoomPill(zoom: Float, onZoomChange: (Float) -> Unit) {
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
                modifier = Modifier.size(48.dp),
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
                modifier = Modifier.size(48.dp),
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
internal fun SpeedMinimalControl(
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
