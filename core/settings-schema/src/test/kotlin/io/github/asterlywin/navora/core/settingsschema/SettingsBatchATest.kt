package io.github.asterlywin.navora.core.settingsschema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Half-fix batch A settings: start action (+ legacy migration),
 * manual crossfade, pause-between-tracks, previous threshold.
 */
class SettingsBatchATest {

    @Test
    fun `new fields round trip through the flat map`() {
        val settings = NavoraSettings(
            startAction = StartAction.SHUFFLE,
            manualCrossfadeEnabled = true,
            manualCrossfadeMs = 4_500L,
            pauseBetweenTracksMs = 2_500,
            previousRestartThresholdSeconds = 12,
        )
        val restored = NavoraSettings.fromMap(settings.toMap())
        assertEquals(StartAction.SHUFFLE, restored.startAction)
        assertTrue(restored.manualCrossfadeEnabled)
        assertEquals(4_500L, restored.manualCrossfadeMs)
        assertEquals(2_500, restored.pauseBetweenTracksMs)
        assertEquals(12, restored.previousRestartThresholdSeconds)
    }

    @Test
    fun `start action migrates from the legacy resume toggle`() {
        assertEquals(
            StartAction.RESUME,
            NavoraSettings.fromMap(mapOf("resume_on_start" to "true")).startAction,
        )
        assertEquals(
            StartAction.PAUSE,
            NavoraSettings.fromMap(mapOf("resume_on_start" to "false")).startAction,
        )
        // No keys at all: defaults keep the old resume behaviour.
        assertEquals(
            StartAction.RESUME,
            NavoraSettings.fromMap(emptyMap()).startAction,
        )
        // An explicit start action wins over the legacy key.
        assertEquals(
            StartAction.PLAY,
            NavoraSettings.fromMap(
                mapOf("resume_on_start" to "false", "start_action" to "PLAY"),
            ).startAction,
        )
        // Broken values fall back, never crash.
        assertEquals(
            StartAction.RESUME,
            NavoraSettings.fromMap(mapOf("start_action" to "bogus")).startAction,
        )
    }

    @Test
    fun `legacy resume key mirrors the effective action`() {
        assertEquals(
            "false",
            NavoraSettings(resumeOnStart = false, startAction = StartAction.PAUSE)
                .toMap()[NavoraSettings.KEY_RESUME],
        )
        assertEquals(
            "true",
            NavoraSettings(startAction = StartAction.SHUFFLE)
                .toMap()[NavoraSettings.KEY_RESUME],
        )
        // The toggle still overrides the RESUME/PAUSE pair.
        assertEquals(
            "false",
            NavoraSettings(resumeOnStart = false, startAction = StartAction.RESUME)
                .toMap()[NavoraSettings.KEY_RESUME],
        )
    }

    @Test
    fun `new numeric fields are clamped on read`() {
        val restored = NavoraSettings.fromMap(
            mapOf(
                "manual_crossfade_ms" to "999999",
                "pause_between_tracks_ms" to "-5",
                "previous_restart_threshold_seconds" to "999",
            ),
        )
        assertEquals(12_000L, restored.manualCrossfadeMs)
        assertEquals(0, restored.pauseBetweenTracksMs)
        assertEquals(30, restored.previousRestartThresholdSeconds)
        assertFalse(restored.manualCrossfadeEnabled)
    }

    @Test
    fun `effective start action keeps explicit choices`() {
        assertEquals(
            StartAction.PAUSE, effectiveStartAction(false, StartAction.RESUME),
        )
        assertEquals(
            StartAction.RESUME, effectiveStartAction(true, StartAction.PAUSE),
        )
        assertEquals(
            StartAction.PLAY, effectiveStartAction(false, StartAction.PLAY),
        )
        assertEquals(
            StartAction.SHUFFLE, effectiveStartAction(true, StartAction.SHUFFLE),
        )
    }
}
