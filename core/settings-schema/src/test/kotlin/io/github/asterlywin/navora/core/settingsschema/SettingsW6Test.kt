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
}
