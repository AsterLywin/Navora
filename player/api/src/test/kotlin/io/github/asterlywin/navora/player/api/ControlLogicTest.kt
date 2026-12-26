package io.github.asterlywin.navora.player.api

import io.github.asterlywin.navora.core.settingsschema.ButtonAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Headset press-count mapping, volume double-press window and the
 * play/pause fade ramp math (items 5 and 9).
 */
class ControlLogicTest {

    // -- ButtonAction mapping --------------------------------------------

    @Test
    fun `every button action maps to its control command`() {
        assertNull(ButtonAction.NONE.toControlCommand())
        assertEquals(
            ControlCommand.TOGGLE, ButtonAction.PLAY_PAUSE.toControlCommand(),
        )
        assertEquals(ControlCommand.NEXT, ButtonAction.NEXT.toControlCommand())
        assertEquals(
            ControlCommand.PREVIOUS, ButtonAction.PREVIOUS.toControlCommand(),
        )
        assertEquals(
            ControlCommand.SEEK_FORWARD,
            ButtonAction.SEEK_FORWARD.toControlCommand(),
        )
        assertEquals(
            ControlCommand.SEEK_BACKWARD,
            ButtonAction.SEEK_BACK.toControlCommand(),
        )
        assertEquals(ControlCommand.STOP, ButtonAction.STOP.toControlCommand())
        assertEquals(
            ControlCommand.TOGGLE_FAVORITE,
            ButtonAction.FAVORITE.toControlCommand(),
        )
    }

    // -- Headset presses ---------------------------------------------------

    @Test
    fun `headset defaults reproduce the old fixed behaviour`() {
        val control = ControlSettings()
        assertEquals(ButtonAction.PLAY_PAUSE, control.headsetSinglePress)
        assertEquals(ButtonAction.NEXT, control.headsetDoublePress)
        assertEquals(ButtonAction.PREVIOUS, control.headsetTriplePress)
        // Single and double must wait: a higher press may still come.
        assertFalse(
            HeadsetPressLogic.shouldFireImmediately(
                1, control.headsetSinglePress,
                control.headsetDoublePress, control.headsetTriplePress,
            ),
        )
        assertFalse(
            HeadsetPressLogic.shouldFireImmediately(
                2, control.headsetSinglePress,
                control.headsetDoublePress, control.headsetTriplePress,
            ),
        )
        assertTrue(
            HeadsetPressLogic.shouldFireImmediately(
                3, control.headsetSinglePress,
                control.headsetDoublePress, control.headsetTriplePress,
            ),
        )
        assertEquals(
            ButtonAction.PLAY_PAUSE,
            HeadsetPressLogic.actionForCount(
                1, control.headsetSinglePress,
                control.headsetDoublePress, control.headsetTriplePress,
            ),
        )
        assertEquals(
            ButtonAction.NEXT,
            HeadsetPressLogic.actionForCount(
                2, control.headsetSinglePress,
                control.headsetDoublePress, control.headsetTriplePress,
            ),
        )
        assertEquals(
            ButtonAction.PREVIOUS,
            HeadsetPressLogic.actionForCount(
                3, control.headsetSinglePress,
                control.headsetDoublePress, control.headsetTriplePress,
            ),
        )
    }

    @Test
    fun `headset highest configured press fires without waiting`() {
        // Triple off: double fires at once, single still waits for it.
        assertTrue(
            HeadsetPressLogic.shouldFireImmediately(
                2, ButtonAction.PLAY_PAUSE, ButtonAction.NEXT, ButtonAction.NONE,
            ),
        )
        assertFalse(
            HeadsetPressLogic.shouldFireImmediately(
                1, ButtonAction.PLAY_PAUSE, ButtonAction.NEXT, ButtonAction.NONE,
            ),
        )
        // Single only: no window delay at all.
        assertTrue(
            HeadsetPressLogic.shouldFireImmediately(
                1, ButtonAction.FAVORITE, ButtonAction.NONE, ButtonAction.NONE,
            ),
        )
        // Double only: first press waits, second fires.
        assertFalse(
            HeadsetPressLogic.shouldFireImmediately(
                1, ButtonAction.NONE, ButtonAction.SEEK_FORWARD, ButtonAction.NONE,
            ),
        )
        assertTrue(
            HeadsetPressLogic.shouldFireImmediately(
                2, ButtonAction.NONE, ButtonAction.SEEK_FORWARD, ButtonAction.NONE,
            ),
        )
        // All NONE resolves immediately as a no-op.
        assertTrue(
            HeadsetPressLogic.shouldFireImmediately(
                1, ButtonAction.NONE, ButtonAction.NONE, ButtonAction.NONE,
            ),
        )
        assertEquals(
            0,
            HeadsetPressLogic.maxConfiguredPress(
                ButtonAction.NONE, ButtonAction.NONE, ButtonAction.NONE,
            ),
        )
        // Counts clamp: a fourth press is still the triple action.
        assertEquals(
            ButtonAction.STOP,
            HeadsetPressLogic.actionForCount(
                4, ButtonAction.NONE, ButtonAction.NONE, ButtonAction.STOP,
            ),
        )
    }

    // -- Volume double-press ----------------------------------------------

    @Test
    fun `volume double press needs same direction inside the window`() {
        val detector = VolumeDoublePressDetector(windowMs = 350)
        assertFalse(detector.onPress(key = 24, eventTimeMs = 1_000))
        // Second press of the same direction inside 350 ms: double.
        assertTrue(detector.onPress(key = 24, eventTimeMs = 1_350))
        // After a double the next press starts fresh (no triple action).
        assertFalse(detector.onPress(key = 24, eventTimeMs = 1_400))
        // Other direction is not a double of the pending press.
        assertFalse(detector.onPress(key = 25, eventTimeMs = 1_450))
        assertTrue(detector.onPress(key = 25, eventTimeMs = 1_700))
        // Too slow: two singles.
        assertFalse(detector.onPress(key = 24, eventTimeMs = 2_000))
        assertFalse(detector.onPress(key = 24, eventTimeMs = 2_351))
        // Reset (long-press repeat) forgets the pending press.
        detector.reset()
        assertFalse(detector.onPress(key = 24, eventTimeMs = 2_400))
    }

    // -- Play/pause fade ----------------------------------------------------

    @Test
    fun `fade ramp duration scales with distance and zero is instant`() {
        assertEquals(300L, PlayPauseFade.rampDurationMs(0f, 1f, 300))
        assertEquals(300L, PlayPauseFade.rampDurationMs(1f, 0f, 300))
        // Reversing a half-finished fade takes half the time.
        assertEquals(150L, PlayPauseFade.rampDurationMs(0.5f, 1f, 300))
        assertEquals(150L, PlayPauseFade.rampDurationMs(0.5f, 0f, 300))
        assertEquals(0L, PlayPauseFade.rampDurationMs(0f, 1f, 0))
        assertEquals(0L, PlayPauseFade.rampDurationMs(1f, 1f, 300))
        // Setting is clamped to the schema bound.
        assertEquals(
            PlayPauseFade.MAX_FADE_MS.toLong(),
            PlayPauseFade.rampDurationMs(0f, 1f, 60_000),
        )
    }

    @Test
    fun `fade gain hits exact endpoints and eases through the middle`() {
        assertEquals(0f, PlayPauseFade.gainAt(0f, 1f, 0, 300), 0f)
        assertEquals(1f, PlayPauseFade.gainAt(0f, 1f, 300, 300), 0f)
        assertEquals(1f, PlayPauseFade.gainAt(0f, 1f, 10_000, 300), 0f)
        assertEquals(0f, PlayPauseFade.gainAt(1f, 0f, 300, 300), 0f)
        assertEquals(0.5f, PlayPauseFade.gainAt(0f, 1f, 150, 300), 0.001f)
        // Monotonic in both directions, never overshoots.
        var previous = 0f
        for (elapsed in 0..300 step 10) {
            val gain = PlayPauseFade.gainAt(0f, 1f, elapsed.toLong(), 300)
            assertTrue(gain >= previous && gain in 0f..1f)
            previous = gain
        }
        previous = 1f
        for (elapsed in 0..300 step 10) {
            val gain = PlayPauseFade.gainAt(1f, 0f, elapsed.toLong(), 300)
            assertTrue(gain <= previous && gain in 0f..1f)
            previous = gain
        }
        // Zero duration is the target at once.
        assertEquals(1f, PlayPauseFade.gainAt(0f, 1f, 0, 0), 0f)
    }

    @Test
    fun `fade and crossfade gains compose multiplicatively`() {
        assertEquals(1f, PlayPauseFade.composeGain(1f, 1f), 0f)
        assertEquals(0f, PlayPauseFade.composeGain(0f, 1f), 0f)
        assertEquals(0f, PlayPauseFade.composeGain(1f, 0f), 0f)
        assertEquals(0.25f, PlayPauseFade.composeGain(0.5f, 0.5f), 0.001f)
        // Out-of-range inputs clamp instead of amplifying.
        assertEquals(1f, PlayPauseFade.composeGain(2f, 2f), 0f)
    }

    @Test
    fun `control settings sanitize the fade duration`() {
        assertEquals(300, ControlSettings().sanitized().playPauseFadeMs)
        assertEquals(
            0, ControlSettings(playPauseFadeMs = -50).sanitized().playPauseFadeMs,
        )
        assertEquals(
            PlayPauseFade.MAX_FADE_MS,
            ControlSettings(playPauseFadeMs = 99_999).sanitized().playPauseFadeMs,
        )
    }
}
