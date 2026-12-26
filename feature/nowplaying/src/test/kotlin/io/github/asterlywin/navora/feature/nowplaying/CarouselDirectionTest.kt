package io.github.asterlywin.navora.feature.nowplaying

import org.junit.Assert.assertEquals
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.DEFAULT_GESTURE_ACTIONS
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.settingsschema.GestureSlot
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Item 8: carousel direction from queue-index changes. */
class CarouselDirectionTest {

    @Test
    fun `next is forward previous is backward`() {
        assertEquals(1, carouselDirection(2, 3, 10))
        assertEquals(-1, carouselDirection(3, 2, 10))
    }

    @Test
    fun `wrap around keeps direction`() {
        assertEquals(1, carouselDirection(9, 0, 10))
        assertEquals(-1, carouselDirection(0, 9, 10))
    }

    @Test
    fun `same or unknowable index defaults forward`() {
        assertEquals(1, carouselDirection(4, 4, 10))
        assertEquals(1, carouselDirection(-1, 0, 10))
        assertEquals(1, carouselDirection(0, 0, 1))
    }

    @Test
    fun `commit past threshold or fling, spring back below`() {
        assertEquals(true, carouselCommit(-300f, 1000f, 0f))
        assertEquals(true, carouselCommit(300f, 1000f, 0f))
        assertEquals(false, carouselCommit(-200f, 1000f, 0f))
        assertEquals(true, carouselCommit(-100f, 1000f, -1600f))
        // Fling back toward center never commits.
        assertEquals(false, carouselCommit(-100f, 1000f, 1600f))
        assertEquals(false, carouselCommit(0f, 1000f, -5000f))
    }

    @Test
    fun `edge rubber band and neighbor wrap`() {
        val queue = listOf(
            Track(id = 1, title = "A", artist = "", album = "",
                durationMs = 1, uri = "content://1"),
            Track(id = 2, title = "B", artist = "", album = "",
                durationMs = 1, uri = "content://2"),
        )
        assertNull(carouselNeighbor(queue, 1, next = true, repeatAll = false))
        assertEquals(1L, carouselNeighbor(queue, 1, true, true)?.id)
        assertNull(carouselNeighbor(queue, 0, next = false, repeatAll = false))
        assertEquals(2L, carouselNeighbor(queue, 0, false, true)?.id)
        assertEquals(35f, carouselEffectiveOffsetPx(100f, false), 0.001f)
        assertEquals(100f, carouselEffectiveOffsetPx(100f, true), 0.001f)
    }

    @Test
    fun `reassigned swipe slot disables drag for that direction`() {
        assertEquals(true, carouselCanDrag(true, DEFAULT_GESTURE_ACTIONS))
        assertEquals(true, carouselCanDrag(false, DEFAULT_GESTURE_ACTIONS))
        val reassigned = DEFAULT_GESTURE_ACTIONS +
            (GestureSlot.SWIPE_RIGHT_TO_LEFT to GestureAction.VOLUME)
        assertFalse(carouselCanDrag(true, reassigned))
        assertEquals(true, carouselCanDrag(false, reassigned))
    }
}
