package io.github.asterlywin.navora.player.service

import androidx.media3.common.HeartRating
import androidx.media3.common.PercentageRating
import androidx.media3.common.Rating
import androidx.media3.common.StarRating
import kotlin.math.roundToInt

/**
 * What a media-session rating means for Navora (docs/RATING-fa.md).
 *
 * Reference-player evidence (jadx `vn0`/`y8`): its session `onSetRating` only handles
 * the heart style — heart on adds the track to favorites, heart off
 * removes it; star ratings never travel through its session. Navora keeps
 * that heart behaviour and additionally accepts star/percentage ratings
 * into the 0..5 database rating, which is what Media3 controllers that
 * show stars send. Thumb ratings have no evidenced meaning here and are
 * reported unsupported instead of inventing a mapping.
 */
sealed interface SessionRatingAction {
    /** Set the 0..5 star rating; 0 clears it. */
    data class SetStars(val stars: Int) : SessionRatingAction

    /** Heart on/off: add to / remove from favorites (the reference player behaviour). */
    data class SetFavorite(val favorite: Boolean) : SessionRatingAction

    data object Unsupported : SessionRatingAction
}

/** Pure mapping from a Media3 [Rating] to a Navora action; unit-tested. */
fun sessionRatingAction(rating: Rating): SessionRatingAction = when (rating) {
    is StarRating -> SessionRatingAction.SetStars(
        if (!rating.isRated) {
            0
        } else {
            val max = rating.maxStars.coerceAtLeast(1)
            (rating.starRating / max * 5f).roundToInt().coerceIn(0, 5)
        },
    )
    is PercentageRating -> SessionRatingAction.SetStars(
        if (!rating.isRated) {
            0
        } else {
            (rating.percent / 20f).roundToInt().coerceIn(0, 5)
        },
    )
    is HeartRating -> SessionRatingAction.SetFavorite(
        rating.isRated && rating.isHeart,
    )
    else -> SessionRatingAction.Unsupported
}

/**
 * Track id behind a session mediaId: plain ids from our own media items,
 * `track:<id>` from Android Auto browse. Null for folders/unknown forms.
 */
fun trackIdFromMediaId(mediaId: String): Long? =
    mediaId.removePrefix("track:").toLongOrNull()

/** The user rating exposed in media metadata for a 0..5 database rating. */
fun userRatingOf(rating: Int): StarRating =
    if (rating > 0) StarRating(5, rating.coerceIn(0, 5).toFloat()) else StarRating(5)
