package io.github.asterlywin.navora.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Swipe-down-to-close sheet: release decision + mock transform
 * values (scale 0.84, corner 26dp, mini entrance over last 45%).
 */
class PlayerSheetTest {

    private val height = 2000f
    private val density = 2.625f

    @Test
    fun `release below threshold springs back`() {
        assertFalse(
            PlayerSheetMotion.shouldClose(
                offsetPx = height * 0.10f,
                velocityYPxPerSec = 0f,
                heightPx = height,
                density = density,
            ),
        )
    }

    @Test
    fun `release past threshold closes`() {
        assertTrue(
            PlayerSheetMotion.shouldClose(
                offsetPx = height * 0.30f,
                velocityYPxPerSec = 0f,
                heightPx = height,
                density = density,
            ),
        )
    }

    @Test
    fun `downward fling closes from a short drag`() {
        assertTrue(
            PlayerSheetMotion.shouldClose(
                offsetPx = 40f * density,
                velocityYPxPerSec = 900f * density,
                heightPx = height,
                density = density,
            ),
        )
    }

    @Test
    fun `tiny drag with fling velocity does not close`() {
        assertFalse(
            PlayerSheetMotion.shouldClose(
                offsetPx = 8f * density,
                velocityYPxPerSec = 900f * density,
                heightPx = height,
                density = density,
            ),
        )
    }

    @Test
    fun `upward flick back never closes`() {
        assertFalse(
            PlayerSheetMotion.shouldClose(
                offsetPx = height * 0.5f,
                velocityYPxPerSec = -900f * density,
                heightPx = height,
                density = density,
            ),
        )
    }

    @Test
    fun `velocity projection carries a near-threshold release over`() {
        // 24% dragged + downward velocity projecting past 28%.
        assertTrue(
            PlayerSheetMotion.shouldClose(
                offsetPx = height * 0.24f,
                velocityYPxPerSec = height * 0.5f,
                heightPx = height,
                density = density,
            ),
        )
    }

    @Test
    fun `zero height or offset never closes`() {
        assertFalse(PlayerSheetMotion.shouldClose(500f, 5000f, 0f, density))
        assertFalse(PlayerSheetMotion.shouldClose(0f, 5000f, height, density))
    }

    @Test
    fun `transform matches approved mock at full travel`() {
        assertEquals(1f, PlayerSheetMotion.sheetScale(0f), 0.001f)
        assertEquals(0.84f, PlayerSheetMotion.sheetScale(1f), 0.001f)
        assertEquals(0.75f, PlayerSheetMotion.sheetAlpha(1f), 0.001f)
        assertEquals(26f, PlayerSheetMotion.sheetCornerDp(1f), 0.001f)
        assertEquals(0.92f, PlayerSheetMotion.coverScale(1f), 0.001f)
        // Cover scale compounds with the sheet scale for depth.
        assertTrue(
            PlayerSheetMotion.sheetScale(0.5f) *
                PlayerSheetMotion.coverScale(0.5f) <
                PlayerSheetMotion.sheetScale(0.5f),
        )
    }

    @Test
    fun `mini entrance runs over last part of travel`() {
        assertEquals(0f, PlayerSheetMotion.miniProgress(0.4f), 0.001f)
        assertEquals(0f, PlayerSheetMotion.miniProgress(0.55f), 0.001f)
        assertEquals(0.5f, PlayerSheetMotion.miniProgress(0.775f), 0.001f)
        assertEquals(1f, PlayerSheetMotion.miniProgress(1f), 0.001f)
    }

    @Test
    fun `progress clamps`() {
        assertEquals(0f, PlayerSheetMotion.progress(-10f, height), 0.001f)
        assertEquals(1f, PlayerSheetMotion.progress(height * 2, height), 0.001f)
        assertEquals(0f, PlayerSheetMotion.progress(100f, 0f), 0.001f)
    }

    @Test
    fun `drag writes offset synchronously without a coroutine`() {
        // Regression: drag used Animatable.snapTo via a launched
        // coroutine per move sample, trailing the finger.
        val state = PlayerSheetState()
        state.dragToX(123f)
        assertEquals(123f, state.offsetXPx.value, 0.001f)
        state.dragToX(-45f)
        assertEquals(-45f, state.offsetXPx.value, 0.001f)
        state.dragTo(80f)
        assertEquals(80f, state.offsetPx.value, 0.001f)
        state.reset()
        assertEquals(0f, state.offsetXPx.value, 0.001f)
        assertEquals(0f, state.offsetPx.value, 0.001f)
    }

    @Test
    fun `corner radius is quantized and shape instance cached`() {
        // Per-frame shape allocation + clip rebuild hitched the
        // vertical close drag; steps of 2dp, same instance inside
        // a step.
        assertEquals(0f, PlayerSheetMotion.sheetCornerStepDp(0f), 0.001f)
        assertEquals(
            PlayerSheetMotion.sheetCornerStepDp(0.50f),
            PlayerSheetMotion.sheetCornerStepDp(0.52f),
            0.001f,
        )
        assertTrue(
            PlayerSheetMotion.sheetCornerStepDp(1f) in 24f..26f,
        )
        val state = PlayerSheetState()
        val first = state.cornerShape(0.50f)
        assertTrue(first === state.cornerShape(0.52f))
        assertTrue(first !== state.cornerShape(0.90f))
    }

    @Test
    fun `interacting flag tracks drag and reset`() {
        val state = PlayerSheetState()
        assertFalse(state.isInteracting)
        state.dragTo(10f)
        assertTrue(state.isInteracting)
        state.reset()
        assertFalse(state.isInteracting)
        state.dragToX(-10f)
        assertTrue(state.isInteracting)
    }

    @Test
    fun `prepareOpen arms sheet off-screen before composition`() {
        val state = PlayerSheetState()
        // Unknown height (first open): sentinel keeps it off-screen.
        state.prepareOpen()
        assertTrue(state.offsetPx.value > 0f)
        // Known height: exactly one full height below rest, so
        // progress is 1 and the mini-player starts visible.
        state.onHeightChanged(2000)
        state.prepareOpen()
        assertEquals(2000f, state.offsetPx.value, 0.001f)
        assertEquals(1f, state.progress, 0.001f)
        assertEquals(0f, state.offsetXPx.value, 0.001f)
    }

    @Test
    fun `horizontal close threshold fling and transform`() {
        // density from fixture: threshold 110dp.
        val threshold = PlayerSheetMotion.H_CLOSE_THRESHOLD_DP * density
        assertTrue(
            PlayerSheetMotion.shouldCloseHorizontal(
                threshold, 0f, density,
            ),
        )
        assertTrue(
            PlayerSheetMotion.shouldCloseHorizontal(
                -threshold, 0f, density,
            ),
        )
        assertFalse(
            PlayerSheetMotion.shouldCloseHorizontal(
                threshold * 0.5f, 0f, density,
            ),
        )
        // Same-direction fling closes short; flick back never does.
        assertTrue(
            PlayerSheetMotion.shouldCloseHorizontal(
                40f * density, 800f * density, density,
            ),
        )
        assertFalse(
            PlayerSheetMotion.shouldCloseHorizontal(
                40f * density, -800f * density, density,
            ),
        )
        // Mock transform at threshold: scale 0.94, rotate dx/28.
        assertEquals(
            1f, PlayerSheetMotion.horizontalFrac(threshold, density),
            0.001f,
        )
        assertEquals(
            0.94f, PlayerSheetMotion.horizontalScale(1f), 0.001f,
        )
        assertEquals(
            110f / 28f,
            PlayerSheetMotion.horizontalRotationDeg(threshold, density),
            0.001f,
        )
        assertEquals(
            -110f / 28f,
            PlayerSheetMotion.horizontalRotationDeg(-threshold, density),
            0.001f,
        )
    }
}
