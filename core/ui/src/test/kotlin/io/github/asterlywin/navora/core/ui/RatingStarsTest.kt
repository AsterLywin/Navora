package io.github.asterlywin.navora.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Rating picker pure logic: tap-to-clear and slide mapping (RATING-fa). */
class RatingStarsTest {

    @Test
    fun `tapping current rating clears, other star sets`() {
        assertEquals(0, ratingAfterTap(current = 3, tapped = 3))
        assertEquals(0, ratingAfterTap(current = 5, tapped = 5))
        assertEquals(0, ratingAfterTap(current = 1, tapped = 1))
        assertEquals(4, ratingAfterTap(current = 3, tapped = 4))
        assertEquals(1, ratingAfterTap(current = 0, tapped = 1))
        assertEquals(5, ratingAfterTap(current = 0, tapped = 5))
    }

    @Test
    fun `tap clamps hostile values`() {
        // Both sides clamp to 5 first, so this is tap-current = clear.
        assertEquals(0, ratingAfterTap(current = 99, tapped = 99))
        assertEquals(0, ratingAfterTap(current = 99, tapped = 5))
        assertEquals(1, ratingAfterTap(current = -2, tapped = 0))
        assertEquals(5, ratingAfterTap(current = 3, tapped = 99))
    }

    @Test
    fun `drag x maps to stars left to right in LTR`() {
        val width = 200f
        assertEquals(1, ratingForDragX(0f, width, rtl = false))
        assertEquals(1, ratingForDragX(39f, width, rtl = false))
        assertEquals(2, ratingForDragX(40f, width, rtl = false))
        assertEquals(3, ratingForDragX(100f, width, rtl = false))
        assertEquals(5, ratingForDragX(199f, width, rtl = false))
        // Sliding past either end clamps to the nearest star.
        assertEquals(5, ratingForDragX(400f, width, rtl = false))
        assertEquals(1, ratingForDragX(-50f, width, rtl = false))
    }

    @Test
    fun `drag x mirrors in RTL`() {
        val width = 200f
        assertEquals(5, ratingForDragX(0f, width, rtl = true))
        assertEquals(4, ratingForDragX(40f, width, rtl = true))
        assertEquals(3, ratingForDragX(100f, width, rtl = true))
        assertEquals(1, ratingForDragX(199f, width, rtl = true))
        assertEquals(1, ratingForDragX(400f, width, rtl = true))
        assertEquals(5, ratingForDragX(-50f, width, rtl = true))
    }

    @Test
    fun `drag with zero width is safe`() {
        assertEquals(1, ratingForDragX(10f, 0f, rtl = false))
    }
}
