package io.github.asterlywin.navora.core.ui

import io.github.asterlywin.navora.core.settingsschema.GestureSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GesturesTest {

    @Test
    fun `swipe classification is physical and thresholded`() {
        assertNull(GestureClassifier.swipeSlot(50f, 0f, 72f))
        assertEquals(
            GestureSlot.SWIPE_LEFT_TO_RIGHT,
            GestureClassifier.swipeSlot(100f, 10f, 72f),
        )
        assertEquals(
            GestureSlot.SWIPE_RIGHT_TO_LEFT,
            GestureClassifier.swipeSlot(-100f, 10f, 72f),
        )
        assertEquals(
            GestureSlot.SWIPE_TOP_TO_BOTTOM,
            GestureClassifier.swipeSlot(10f, 100f, 72f),
        )
        assertEquals(
            GestureSlot.SWIPE_BOTTOM_TO_TOP,
            GestureClassifier.swipeSlot(10f, -100f, 72f),
        )
    }

    @Test
    fun `double tap zones use physical thirds`() {
        assertEquals(
            GestureSlot.DOUBLE_TAP_LEFT,
            GestureClassifier.doubleTapSlot(10f, 50f, 300f, 300f),
        )
        assertEquals(
            GestureSlot.DOUBLE_TAP_RIGHT,
            GestureClassifier.doubleTapSlot(290f, 50f, 300f, 300f),
        )
        assertEquals(
            GestureSlot.DOUBLE_TAP_TOP,
            GestureClassifier.doubleTapSlot(150f, 10f, 300f, 300f),
        )
        assertEquals(
            GestureSlot.DOUBLE_TAP_BOTTOM,
            GestureClassifier.doubleTapSlot(150f, 290f, 300f, 300f),
        )
        // Centre falls back to the nearest edge.
        assertEquals(
            GestureSlot.DOUBLE_TAP_LEFT,
            GestureClassifier.doubleTapSlot(120f, 150f, 300f, 300f),
        )
    }

    @Test
    fun `volume steps drag up is louder`() {
        assertEquals(2, GestureClassifier.volumeSteps(-60f, 28f))
        assertEquals(-1, GestureClassifier.volumeSteps(30f, 28f))
        assertEquals(0, GestureClassifier.volumeSteps(10f, 28f))
    }

    @Test
    fun `shake needs two peaks then cools down`() {
        val detector = ShakeDetector(sensitivity = 5)
        // Resting gravity never triggers.
        assertFalse(detector.feed(0f, 0f, 9.8f, 0L))
        assertFalse(detector.feed(0f, 0f, 9.8f, 200L))
        // First peak alone does not trigger.
        assertFalse(detector.feed(30f, 0f, 0f, 400L))
        // Too close to count as the second peak.
        assertFalse(detector.feed(-30f, 0f, 0f, 450L))
        // Second peak inside the window triggers once.
        assertTrue(detector.feed(-30f, 0f, 0f, 650L))
        // Cooldown swallows the rest of the same shake.
        assertFalse(detector.feed(30f, 0f, 0f, 800L))
        assertFalse(detector.feed(-30f, 0f, 0f, 1_100L))
    }

    @Test
    fun `shake sensitivity changes threshold and stale peaks expire`() {
        assertTrue(ShakeDetector(10).threshold < ShakeDetector(1).threshold)
        val detector = ShakeDetector(sensitivity = 10)
        assertFalse(detector.feed(20f, 0f, 0f, 0L))
        // Second peak after the window starts a new pair instead.
        assertFalse(detector.feed(-20f, 0f, 0f, 2_000L))
        assertTrue(detector.feed(20f, 0f, 0f, 2_300L))
    }
}
