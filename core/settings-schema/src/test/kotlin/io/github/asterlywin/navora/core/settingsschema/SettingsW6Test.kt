package io.github.asterlywin.navora.core.settingsschema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsW6Test {

    @Test
    fun `gesture defaults match audit`() {
        val defaults = NavoraSettings()
        assertTrue(defaults.gesturesEnabled)
        assertEquals(
            GestureAction.PREVIOUS_TRACK,
            defaults.gestureActions[GestureSlot.SWIPE_LEFT_TO_RIGHT],
        )
        assertEquals(
            GestureAction.NEXT_TRACK,
            defaults.gestureActions[GestureSlot.SWIPE_RIGHT_TO_LEFT],
        )
        assertEquals(
            GestureAction.SEEK_BACKWARD,
            defaults.gestureActions[GestureSlot.DOUBLE_TAP_LEFT],
        )
        assertEquals(
            GestureAction.SEEK_FORWARD,
            defaults.gestureActions[GestureSlot.DOUBLE_TAP_RIGHT],
        )
        assertEquals(
            GestureAction.VOLUME,
            defaults.gestureActions[GestureSlot.SCROLL_VERTICALLY],
        )
        // Shake is opt-in.
        assertEquals(false, defaults.shakeEnabled)
    }

    @Test
    fun `gesture and shake settings round trip through backup map`() {
        val original = NavoraSettings(
            gesturesEnabled = false,
            gestureActions = DEFAULT_GESTURE_ACTIONS +
                (GestureSlot.SWIPE_TOP_TO_BOTTOM to GestureAction.TOGGLE_FAVORITE) +
                (GestureSlot.DOUBLE_TAP_BOTTOM to GestureAction.GO_TO_LIBRARY),
            shakeEnabled = true,
            shakeSensitivity = 8,
        )
        assertEquals(original, NavoraSettings.fromMap(original.toMap()))
        val encoded = BackupCodec.encodeSettings(original)
        val decoded = BackupCodec.decodeSettings(encoded)
        assertTrue(decoded is BackupResult.Ok)
        assertEquals(original, (decoded as BackupResult.Ok).value)
    }

    @Test
    fun `hostile gesture map falls back safely`() {
        val parsed = NavoraSettings.fromMap(
            mapOf(
                NavoraSettings.KEY_GESTURE_ACTIONS to
                    "SWIPE_LEFT_TO_RIGHT=BOGUS;NOPE=NEXT_TRACK;broken;" +
                    "DOUBLE_TAP_LEFT=STOP",
                NavoraSettings.KEY_SHAKE_SENSITIVITY to "999",
            ),
        )
        assertEquals(
            GestureAction.PREVIOUS_TRACK,
            parsed.gestureActions[GestureSlot.SWIPE_LEFT_TO_RIGHT],
        )
        assertEquals(
            GestureAction.STOP,
            parsed.gestureActions[GestureSlot.DOUBLE_TAP_LEFT],
        )
        assertEquals(10, parsed.shakeSensitivity)
        // Old backups without the keys keep defaults.
        val old = NavoraSettings.fromMap(emptyMap())
        assertEquals(DEFAULT_GESTURE_ACTIONS, old.gestureActions)
        assertEquals(false, old.shakeEnabled)
    }

    @Test
    fun `tap and long press slots default unassigned and round trip`() {
        assertEquals(
            GestureAction.NONE,
            DEFAULT_GESTURE_ACTIONS[GestureSlot.TAP],
        )
        assertEquals(
            GestureAction.NONE,
            DEFAULT_GESTURE_ACTIONS[GestureSlot.LONG_PRESS],
        )
        val custom = DEFAULT_GESTURE_ACTIONS +
            (GestureSlot.TAP to GestureAction.PLAY_PAUSE) +
            (GestureSlot.LONG_PRESS to GestureAction.TOGGLE_FAVORITE) +
            (GestureSlot.SCROLL_VERTICALLY to GestureAction.TEMPO)
        assertEquals(custom, decodeGestureActions(encodeGestureActions(custom)))
        // A pre-batch-3 backup (9 slots) decodes with the new slots NONE.
        val old = decodeGestureActions(
            "SWIPE_LEFT_TO_RIGHT=PREVIOUS_TRACK;SCROLL_VERTICALLY=VOLUME",
        )
        assertEquals(GestureAction.NONE, old[GestureSlot.TAP])
        assertEquals(GestureAction.NONE, old[GestureSlot.LONG_PRESS])
        assertEquals(11, old.size)
    }

    @Test
    fun `tempo steps are exact and clamped to playback range`() {
        assertEquals(1.05f, tempoAfterSteps(1f, 1), 0.0001f)
        assertEquals(0.95f, tempoAfterSteps(1f, -1), 0.0001f)
        // No float drift over many steps.
        var speed = 1f
        repeat(20) { speed = tempoAfterSteps(speed, 1) }
        assertEquals(2f, speed, 0.0001f)
        assertEquals(3f, tempoAfterSteps(2.95f, 10), 0.0001f)
        assertEquals(0.25f, tempoAfterSteps(0.3f, -10), 0.0001f)
        assertEquals(1.05f, tempoAfterSteps(Float.NaN, 1), 0.0001f)
    }
}
