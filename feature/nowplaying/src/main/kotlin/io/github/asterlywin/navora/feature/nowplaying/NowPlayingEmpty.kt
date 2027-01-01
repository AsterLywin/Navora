package io.github.asterlywin.navora.feature.nowplaying

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.MaskDiscEmblem
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.ShadowShards
import io.github.asterlywin.navora.core.ui.rememberReducedMotion

/**
 * Empty now-playing state, in two flavours that must never be
 * confused: [restorePending] is the cold-start window while the
 * persisted queue is still loading (a restored-open player sheet
 * used to flash "nothing is playing" here); only after the restore
 * settles with genuinely no track does the empty state with its
 * actions show.
 */
@Composable
internal fun NowPlayingEmpty(
    restorePending: Boolean,
    onOpenLibrary: (() -> Unit)?,
    onOpenFavorites: (() -> Unit)?,
    onShuffleAll: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    var entered by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) { entered = true }
    val enterAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(if (reducedMotion) 0 else 350),
        label = "emptyEnterAlpha",
    )
    val enterScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.96f,
        animationSpec = tween(if (reducedMotion) 0 else 350),
        label = "emptyEnterScale",
    )
    Box(
        modifier.fillMaxSize().clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        // Tasteful scatter only: the full-density shards read as
        // noise behind a centred empty state.
        ShadowShards(Modifier.fillMaxSize(), count = 12)
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .padding(horizontal = 32.dp, vertical = 24.dp)
                .graphicsLayer {
                    alpha = enterAlpha
                    scaleX = enterScale
                    scaleY = enterScale
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EmblemRing(loading = restorePending)
            Spacer(Modifier.height(28.dp))
            if (restorePending) {
                val loadingText = stringResource(R.string.nowplaying_loading)
                CircularProgressIndicator(
                    Modifier
                        .size(28.dp)
                        .semantics { contentDescription = loadingText },
                    color = NavoraIdentity.LiveRed,
                    strokeWidth = 3.dp,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = loadingText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            } else {
                Text(
                    text = stringResource(R.string.nowplaying_empty),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.nowplaying_empty_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))
                CrackDivider(Modifier.widthIn(max = 180.dp).fillMaxWidth())
                Spacer(Modifier.height(24.dp))
                if (onOpenLibrary != null) {
                    Button(
                        onClick = onOpenLibrary,
                        modifier = Modifier
                            .widthIn(max = 320.dp)
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NavoraIdentity.LiveRed,
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(
                            Icons.Filled.LibraryMusic,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(10.dp))
                        Text(
                            text = stringResource(
                                R.string.nowplaying_empty_open_library,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }
                if (onOpenFavorites != null || onShuffleAll != null) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.widthIn(max = 320.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (onOpenFavorites != null) {
                            OutlinedButton(
                                onClick = onOpenFavorites,
                                modifier = Modifier.weight(1f).height(48.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(
                                    Icons.Filled.Favorite,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = NavoraIdentity.LiveRed,
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    text = stringResource(
                                        R.string.nowplaying_empty_favorites,
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (onShuffleAll != null) {
                            OutlinedButton(
                                onClick = onShuffleAll,
                                modifier = Modifier.weight(1f).height(48.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(
                                    Icons.Filled.Shuffle,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    text = stringResource(
                                        R.string.nowplaying_empty_shuffle_all,
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Mask emblem in a silver ring with a faint red glow and arc. */
@Composable
private fun EmblemRing(loading: Boolean) {
    val outline = MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .size(176.dp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        NavoraIdentity.LiveRed.copy(alpha = 0.16f),
                        Color.Transparent,
                    ),
                ),
            )
            .border(1.dp, outline.copy(alpha = 0.45f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 2.dp.toPx()
            val inset = 10.dp.toPx()
            drawArc(
                color = NavoraIdentity.LiveRed.copy(
                    alpha = if (loading) 0.9f else 0.65f,
                ),
                startAngle = -90f,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = outline.copy(alpha = 0.35f),
                startAngle = 30f,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        MaskDiscEmblem(Modifier.size(118.dp))
    }
}
