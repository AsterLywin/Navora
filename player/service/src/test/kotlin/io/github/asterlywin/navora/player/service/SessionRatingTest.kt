package io.github.asterlywin.navora.player.service

import androidx.media3.common.HeartRating
import androidx.media3.common.PercentageRating
import androidx.media3.common.StarRating
import androidx.media3.common.ThumbRating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Media-session rating mapping (docs/RATING-fa.md). */
class SessionRatingTest {

    @Test
    fun `star rating maps to database stars`() {
        assertEquals(
            SessionRatingAction.SetStars(4),
            sessionRatingAction(StarRating(5, 4f)),
        )
        assertEquals(
            SessionRatingAction.SetStars(0),
            sessionRatingAction(StarRating(5)),
        )
        // Other scales rescale onto 0..5.
        assertEquals(
            SessionRatingAction.SetStars(5),
            sessionRatingAction(StarRating(10, 10f)),
        )
        assertEquals(
            SessionRatingAction.SetStars(3),
            sessionRatingAction(StarRating(10, 5f)),
        )
        assertEquals(
            SessionRatingAction.SetStars(2),
            sessionRatingAction(StarRating(3, 1f)),
        )
    }

    @Test
    fun `percentage rating maps to stars`() {
        assertEquals(
            SessionRatingAction.SetStars(5),
            sessionRatingAction(PercentageRating(100f)),
        )
        assertEquals(
            SessionRatingAction.SetStars(3),
            sessionRatingAction(PercentageRating(60f)),
        )
        assertEquals(
            SessionRatingAction.SetStars(0),
            sessionRatingAction(PercentageRating()),
        )
    }

    @Test
    fun `heart rating toggles favorite like the reference player`() {
        assertEquals(
            SessionRatingAction.SetFavorite(true),
            sessionRatingAction(HeartRating(true)),
        )
        assertEquals(
            SessionRatingAction.SetFavorite(false),
            sessionRatingAction(HeartRating(false)),
        )
        assertEquals(
            SessionRatingAction.SetFavorite(false),
            sessionRatingAction(HeartRating()),
        )
    }

    @Test
    fun `thumb rating is unsupported not invented`() {
        assertEquals(
            SessionRatingAction.Unsupported,
            sessionRatingAction(ThumbRating(true)),
        )
    }

    @Test
    fun `media id forms resolve to track id`() {
        assertEquals(42L, trackIdFromMediaId("42"))
        assertEquals(42L, trackIdFromMediaId("track:42"))
        assertEquals(-7L, trackIdFromMediaId("-7"))
        assertNull(trackIdFromMediaId("album:42"))
        assertNull(trackIdFromMediaId("root"))
    }

    @Test
    fun `user rating metadata exposes stars or unrated`() {
        val rated = userRatingOf(4)
        assertTrue(rated.isRated)
        assertEquals(5, rated.maxStars)
        assertEquals(4f, rated.starRating, 0f)
        assertFalse(userRatingOf(0).isRated)
        assertEquals(5f, userRatingOf(99).starRating, 0f)
    }
}
