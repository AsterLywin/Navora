package io.github.asterlywin.navora.core.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import androidx.compose.ui.platform.LocalContext
import io.github.asterlywin.navora.core.media.ArtworkReloadSignal
import io.github.asterlywin.navora.core.model.Track

/**
 * W5 flush cover cache: clear Coil's memory + disk caches (call off
 * main) and request embedded-cover re-extraction on the next scan.
 * The row artwork cache files themselves are left in place — stored
 * artworkUris keep resolving until the rescan rewrites them — only the
 * reload signal is raised (ArtworkReloadSignal).
 */
/**
 * Warm Coil's cache for a cover that is about to be shown (carousel
 * neighbors) at the exact request size the player will ask for, so
 * the transition never waits on a decode or swaps placeholder ->
 * bitmap mid-animation. Fire-and-forget; decode stays off-main.
 */
/**
 * Decode-size bucket for a cover displayed at [displayPx]: rounded
 * up to a 128px step, capped at 1024. Display and preload must ask
 * Coil for the SAME bucket or the preload warms a different cache
 * entry and the transition decodes again. A fixed 1024 request on
 * a ~900px cover also decoded (and GPU-scaled) more pixels than
 * shown, twice per transition (entering + exiting cover).
 */
fun artworkRequestBucket(displayPx: Float): Int {
    if (displayPx <= 0f) return 1024
    val stepped = ((displayPx + 127f) / 128f).toInt() * 128
    return stepped.coerceIn(128, 1024)
}

/**
 * Cover URIs that already failed to load in this process (corrupt
 * embedded JPEG, dead MediaStore albumart, ...). Coil does not
 * negative-cache errors, so without this every row that scrolls
 * back into view re-ran the failing decode and re-logged
 * "Corrupt JPEG data" (diagnostic log 2027-01-01). A failed URI
 * shows the emblem immediately for the rest of the process;
 * [clearArtworkCache] (reload artwork / flush cover cache) resets
 * the set so fixed covers are retried. Bounded.
 */
private val failedArtworkUris: MutableSet<String> =
    java.util.Collections.synchronizedSet(LinkedHashSet())

internal fun markArtworkUriFailed(uri: String) {
    synchronized(failedArtworkUris) {
        if (failedArtworkUris.size >= 512) failedArtworkUris.clear()
        failedArtworkUris.add(uri)
    }
}

internal fun isArtworkUriFailed(uri: String?): Boolean =
    uri != null && uri in failedArtworkUris

internal fun clearFailedArtworkUris() {
    failedArtworkUris.clear()
}

fun preloadArtwork(context: Context, artworkUri: String?, sizePx: Int) {
    val uri = artworkUri?.takeIf { it.isNotBlank() } ?: return
    if (isArtworkUriFailed(uri)) return
    SingletonImageLoader.get(context).enqueue(
        ImageRequest.Builder(context).data(uri)
            .size(sizePx.coerceAtLeast(1)).build(),
    )
}

fun clearArtworkCache(context: Context) {
    clearFailedArtworkUris()
    val loader = SingletonImageLoader.get(context)
    loader.memoryCache?.clear()
    loader.diskCache?.clear()
    ArtworkReloadSignal.requestReload()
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
    /** Corner radius; layout skins shape the player cover with it. */
    cornerDp: Float = 6f,
    /** Coil crossfade on load; grid/large cards only, never
     *  scrolling rows (per-row fade cost on weak GPUs). */
    crossfade: Boolean = false,
) {
    // Keyed by URI so a recycled row never inherits the last track's state.
    var failed by remember(artworkUri, requestSizePx) {
        mutableStateOf(isArtworkUriFailed(artworkUri))
    }
    val context = LocalContext.current
    val reducedMotion = rememberReducedMotion()
    val request = remember(artworkUri, requestSizePx, context, crossfade, reducedMotion) {
        artworkUri?.let {
            ImageRequest.Builder(context).data(it)
                .size(requestSizePx.coerceAtLeast(1))
                .crossfade(if (crossfade && !reducedMotion) 150 else 0)
                .build()
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerDp.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                1.dp, MaterialTheme.colorScheme.outline,
                RoundedCornerShape(cornerDp.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        // Emblem only when there is truly no cover. Drawing the
        // complex disc path under every loading cover made each
        // new row entering during a scroll pay a full Canvas path
        // draw that the bitmap then covered a frame later — a
        // per-row hitch on weak GPUs in every theme. While loading,
        // the flat surfaceVariant background is the placeholder.
        if (artworkUri == null || failed) {
            val emblemModifier = Modifier.matchParentSize().padding(6.dp)
            val emblemColor = MaterialTheme.colorScheme.onSurface
            // Only the emblem that ends up visible carries the description;
            // while loading, the AsyncImage on top owns it.
            val emblemDescription = contentDescription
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
                onError = {
                    artworkUri?.let { markArtworkUriFailed(it) }
                    failed = true
                },
            )
        }
    }
}

/**
 * One track in a list — dense fixed row at the layout skin's density (CLASSIC = the reference player's
 * measured common.playlist.card 160px @density3 = 53.3dp, cover
 * 128px = 42.7dp) in Navora's mask identity. The now-playing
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
    /** Current track is actually playing (equalizer bars move). */
    isPlaying: Boolean = false,
) {
    val skin = LocalLayoutSkinSpec.current
    // Highlight fades between rows on track change (200ms)
    // instead of jumping.
    val rowReducedMotion = rememberReducedMotion()
    val rowBackground by animateColorAsState(
        targetValue = when {
            isCurrent -> NavoraIdentity.LiveRed.copy(alpha = 0.22f)
            selected == true -> NavoraIdentity.LiveRed.copy(alpha = 0.10f)
            else -> MaterialTheme.colorScheme.background
        },
        animationSpec = tween(if (rowReducedMotion) 0 else 200),
        label = "trackRowHighlight",
    )
    Column(modifier.fillMaxWidth()) {
      Box(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(skin.libraryRowHeightDp.dp)
                .background(rowBackground)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!skin.libraryShowCover) {
                // No cover to overlay the playing indicator on
                // (MINIMAL skin): reserve its slot in every row so
                // the text never shifts when the current track
                // changes. With a cover the indicator overlays the
                // artwork instead and no slot is needed.
                val nowPlayingDescription = if (isCurrent) {
                    stringResource(R.string.core_ui_now_playing)
                } else {
                    null
                }
                Box(
                    Modifier.width(20.dp).semantics {
                        nowPlayingDescription?.let {
                            contentDescription = it
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isCurrent) {
                        EqualizerIndicator(
                            isPlaying = isPlaying,
                            color = NavoraIdentity.LiveRed,
                        )
                    }
                }
            }
            if (selected != null) {
                // Reference-player multi-select: a leading sharp square per row
                // (Navora identity: silver outline, red fill + check
                // when selected), before the cover — not a badge on it.
                Box(
                    Modifier
                        .size(26.dp)
                        .background(
                            if (selected) NavoraIdentity.LiveRed else Color.Transparent,
                            RoundedCornerShape(2.dp),
                        )
                        .border(
                            2.dp,
                            if (selected) {
                                NavoraIdentity.LiveRed
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            RoundedCornerShape(2.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = NavoraIdentity.TextPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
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
            if (skin.libraryShowCover) {
                Box(Modifier.size(skin.libraryCoverDp.dp)) {
                    Artwork(
                        artworkUri = track.artworkUri,
                        contentDescription = null,
                        modifier = Modifier.matchParentSize(),
                        requestSizePx = 128,
                        cornerDp = skin.cornerDp.coerceAtMost(6f),
                    )
                    if (isCurrent) {
                        // Overlay, never in flow: appearing or
                        // disappearing must not move the title,
                        // cover or any other row content.
                        val nowPlayingDescription = stringResource(
                            R.string.core_ui_now_playing,
                        )
                        Box(
                            Modifier
                                .align(Alignment.BottomStart)
                                .background(
                                    Color.Black.copy(alpha = 0.55f),
                                    RoundedCornerShape(2.dp),
                                )
                                .padding(horizontal = 3.dp, vertical = 2.dp)
                                .semantics {
                                    contentDescription =
                                        nowPlayingDescription
                                },
                        ) {
                            EqualizerIndicator(
                                isPlaying = isPlaying,
                                color = NavoraIdentity.LiveRed,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = skin.libraryTitleSp.sp,
                        lineHeight = (skin.libraryTitleSp + 3f).sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = listOf(track.artistDisplay, track.album)
                    .filter { it.isNotBlank() }
                    .joinToString(" - ")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = skin.librarySubtitleSp.sp,
                                lineHeight = (skin.librarySubtitleSp + 2f).sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (track.rating > 0) {
                        if (subtitle.isNotEmpty()) Spacer(Modifier.width(6.dp))
                        // Inline in the subtitle line: rated rows keep the
                        // fixed row height, unrated rows show nothing.
                        val ratingDescription = stringResource(
                            R.string.rating_stars,
                            track.rating.coerceIn(0, 5),
                        )
                        Row(
                            Modifier.semantics {
                                contentDescription = ratingDescription
                            },
                        ) {
                            repeat(track.rating.coerceIn(0, 5)) {
                                Icon(
                                    imageVector = Icons.Filled.Star,
                                    contentDescription = null,
                                    tint = NavoraIdentity.LiveRed,
                                    modifier = Modifier.size(11.dp),
                                )
                            }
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
            // Favourite heart: width slot animates and the icon
            // pulses on toggle; always composed so the pulse has
            // a previous state to animate from.
            val favoriteSlot by animateDpAsState(
                targetValue = if (track.isFavorite) 21.dp else 0.dp,
                animationSpec = tween(180),
                label = "favoriteSlot",
            )
            Box(
                Modifier.width(favoriteSlot),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (track.isFavorite) {
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = stringResource(
                            R.string.core_ui_favorite,
                        ),
                        tint = NavoraIdentity.LiveRed,
                        modifier = Modifier
                            .size(15.dp)
                            .pulseOnChange(track.isFavorite),
                    )
                }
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
                // 48dp minimum touch target; the glyph stays 20dp.
                IconButton(onClick = onOverflow, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.core_ui_more),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        if (isCurrent) {
            // Red edge bar as an overlay on the row's start edge:
            // in flow it pushed every other element sideways when
            // the current track changed.
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .width(3.dp)
                    .height((skin.libraryRowHeightDp - 13.3f).dp)
                    .background(NavoraIdentity.LiveRed),
            )
        }
      }
    }
}

/**
 * m:ss, or h:mm:ss past an hour. Digits stay Latin, as in classic
 * players (callers never wrap this in localizedDigits, in fa or en).
 * Hand-rolled: String.format allocated a Formatter per call, and
 * this runs per track row / per elapsed-second tick.
 */
fun formatDuration(durationMs: Long): String {
    val totalSec = (durationMs / 1000).coerceAtLeast(0)
    val hours = totalSec / 3600
    val minutes = (totalSec % 3600) / 60
    val seconds = totalSec % 60
    return buildString(if (hours > 0) 8 else 5) {
        if (hours > 0) {
            append(hours)
            append(':')
            appendTwoDigits(minutes)
        } else {
            append(minutes)
        }
        append(':')
        appendTwoDigits(seconds)
    }
}

private fun StringBuilder.appendTwoDigits(value: Long) {
    append(('0'.code + (value / 10).toInt()).toChar())
    append(('0'.code + (value % 10).toInt()).toChar())
}
