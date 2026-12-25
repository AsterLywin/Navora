package io.github.asterlywin.navora.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import io.github.asterlywin.navora.core.model.Track

/** W5 flush cover cache: clear Coil's memory + disk caches (call off main). */
fun clearArtworkCache(context: Context) {
    val loader = SingletonImageLoader.get(context)
    loader.memoryCache?.clear()
    loader.diskCache?.clear()
}

/** Which emblem stands in for missing cover art. */
enum class ArtworkPlaceholder {
    /** Cracked disc — lists, albums, mini-player. */
    Disc,

    /** Combined mask+disc — the large now-playing cover. */
    MaskDisc,
}

/**
 * Album artwork; without cover art it shows an identity emblem (disc by
 * default, combined mask+disc on now-playing) on a flat card with a 1dp
 * silver border, never a generic music note. The emblem is also the
 * loading placeholder and the error fallback: a cover URI that fails to
 * load (deleted album, stale MediaStore art) must not leave a blank card.
 */
@Composable
fun Artwork(
    artworkUri: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    placeholder: ArtworkPlaceholder = ArtworkPlaceholder.Disc,
    // Explicit decode bound: rows must not decode a full-size cover just
    // because layout constraints were unbounded on the first frame, and
    // the now-playing cover must not reuse a row-sized bitmap. Callers
    // pass ~3x their dp size (128 rows, 160 mini, 512 grid, 1024 NP).
    requestSizePx: Int = 256,
) {
    // Keyed by URI so a recycled row never inherits the last track's state.
    var loaded by remember(artworkUri, requestSizePx) { mutableStateOf(false) }
    var failed by remember(artworkUri, requestSizePx) { mutableStateOf(false) }
    val context = LocalContext.current
    val request = remember(artworkUri, requestSizePx, context) {
        artworkUri?.let {
            ImageRequest.Builder(context).data(it)
                .size(requestSizePx.coerceAtLeast(1)).build()
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (artworkUri == null || failed || !loaded) {
            val emblemModifier = Modifier.matchParentSize().padding(6.dp)
            val emblemColor = MaterialTheme.colorScheme.onSurface
            // Only the emblem that ends up visible carries the description;
            // while loading, the AsyncImage on top owns it.
            val emblemDescription =
                if (artworkUri == null || failed) contentDescription else null
            when (placeholder) {
                ArtworkPlaceholder.Disc -> DiscEmblem(
                    modifier = emblemModifier,
                    color = emblemColor,
                    contentDescription = emblemDescription,
                )
                ArtworkPlaceholder.MaskDisc -> MaskDiscEmblem(
                    modifier = emblemModifier,
                    color = emblemColor,
                    contentDescription = emblemDescription,
                )
            }
        }
        if (artworkUri != null && !failed) {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
                onSuccess = { loaded = true },
                onError = { failed = true },
            )
        }
    }
}

/**
 * One track in a list — dense fixed row at AIMP's measured density
 * (audit: common.playlist.card 160px @density3 = 53.3dp, cover 128px =
 * 42.7dp, text margin 200px) in Navora's mask identity. The now-playing
 * track is marked in mask-eye red with a red edge bar. [selected] non-null
 * means multi-selection mode; [queueNumber] shows the queue position;
 * [dragHandle] is the manual-sort grip supplied by the list.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onOverflow: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean? = null,
    queueNumber: Int? = null,
    dragHandle: (@Composable () -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(53.3.dp)
                .background(
                    when {
                        selected == true -> MaterialTheme.colorScheme.secondaryContainer
                        isCurrent -> MaterialTheme.colorScheme.surfaceVariant
                        else -> MaterialTheme.colorScheme.background
                    },
                )
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isCurrent) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(40.dp)
                        .background(NavoraIdentity.LiveRed),
                )
                Spacer(Modifier.width(6.dp))
            }
            if (queueNumber != null) {
                Text(
                    text = queueNumber.toString(),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    color = if (isCurrent) {
                        NavoraIdentity.LiveRed
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.width(28.dp),
                )
            }
            Box {
                Artwork(
                    artworkUri = track.artworkUri,
                    contentDescription = null,
                    modifier = Modifier.size(42.7.dp),
                    requestSizePx = 128,
                )
                if (selected != null) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(18.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                            )
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outline,
                                RoundedCornerShape(4.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        lineHeight = 18.sp,
                    ),
                    color = if (isCurrent) {
                        NavoraIdentity.LiveRed
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = listOf(track.artistDisplay, track.album)
                    .filter { it.isNotBlank() }
                    .joinToString(" \u2022 ")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                lineHeight = 14.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (track.rating > 0) {
                        if (subtitle.isNotEmpty()) Spacer(Modifier.width(6.dp))
                        repeat(track.rating.coerceIn(0, 5)) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(11.dp),
                            )
                        }
                    }
                    if (track.playCount > 0) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.plays_count, track.playCount),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (track.isFavorite) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = stringResource(R.string.core_ui_favorite),
                    tint = NavoraIdentity.LiveRed,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            if (track.durationMs > 0) {
                Text(
                    text = formatDuration(track.durationMs),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (dragHandle != null) {
                dragHandle()
            } else if (onOverflow != null) {
                IconButton(onClick = onOverflow, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.core_ui_more),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(start = 65.dp)
                .height(0.7.dp)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
    }
}

/** m:ss, or h:mm:ss past an hour. Digits stay Latin, as in classic players. */
fun formatDuration(durationMs: Long): String {
    val totalSec = (durationMs / 1000).coerceAtLeast(0)
    val hours = totalSec / 3600
    val minutes = (totalSec % 3600) / 60
    val seconds = totalSec % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

/** Five-star rating picker; filled stars in silver, empty ones outlined. */
@Composable
fun RatingStars(
    rating: Int,
    onRate: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier) {
        for (star in 1..5) {
            IconButton(onClick = { onRate(star) }) {
                Icon(
                    imageVector = if (star <= rating) {
                        Icons.Filled.Star
                    } else {
                        Icons.Outlined.StarBorder
                    },
                    contentDescription = stringResource(R.string.rating_stars, star),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
    }
}
