package io.github.asterlywin.navora.player.api

import io.github.asterlywin.navora.core.settingsschema.ButtonAction
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.StartAction
import io.github.asterlywin.navora.core.settingsschema.UserAgentChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Half-fix batch A pure logic: cold settings mirror, headset keys
 * beyond the hook, shake guard, crossfade choice, auto-close idle,
 * pause-between, previous threshold, start action.
 */
class ColdStartLogicTest {

    // -- Cold settings mirror ------------------------------------------

    @Test
    fun `mirror carries every cold-start setting from persisted values`() {
        val settings = NavoraSettings(
            resumeOnStart = false,
            startAction = StartAction.PAUSE,
            autoBookmark = false,
            smartShuffle = false,
            shakeEnabled = true,
            shakeSensitivity = 8,
            manualCrossfadeEnabled = true,
            manualCrossfadeMs = 4_000L,
            pauseBetweenTracksMs = 2_000,
            previousRestartThresholdSeconds = 10,
            showLibraryInAuto = false,
            showFavoritesInAuto = false,
            showFoldersInAuto = false,
            autoCloseIdleMinutes = 30,
            playPauseFadeMs = 1_200,
            headsetSinglePress = ButtonAction.NEXT,
            streamBufferSeconds = 45,
            userAgent = UserAgentChoice.BROWSER,
        )
        val control = settings.toControlSettings()
        assertFalse(control.resumeOnStart)
        assertEquals(StartAction.PAUSE, control.startAction)
        assertFalse(control.autoBookmarkEnabled)
        assertFalse(control.smartShuffle)
        assertTrue(control.shakeEnabled)
        assertEquals(8, control.shakeSensitivity)
        assertTrue(control.manualCrossfadeEnabled)
        assertEquals(4_000L, control.manualCrossfadeMs)
        assertEquals(2_000, control.pauseBetweenTracksMs)
        assertEquals(10, control.previousRestartThresholdSeconds)
        assertFalse(control.showLibraryInAuto)
        assertFalse(control.showFavoritesInAuto)
        assertFalse(control.showFoldersInAuto)
        assertEquals(30, control.autoCloseIdleMinutes)
        assertEquals(1_200, control.playPauseFadeMs)
        assertEquals(ButtonAction.NEXT, control.headsetSinglePress)

        val stream = settings.toStreamSettings()
        assertEquals(45, stream.bufferSeconds)
        assertEquals(UserAgentChoice.BROWSER_USER_AGENT, stream.userAgent)
    }

    @Test
    fun `defaults restore paused and never autoplay`() {
        // 0.5.0 regression: fresh defaults (and unmarked persisted
        // maps, covered in SettingsBatchATest) must decide PAUSE.
        val control = NavoraSettings().toControlSettings()
        assertFalse(control.resumeOnStart)
        assertEquals(StartAction.PAUSE, control.startAction)
        assertFalse(StartActionLogic.decide(control.startAction).play)
        // Explicit choices still play.
        assertTrue(StartActionLogic.decide(StartAction.RESUME).play)
        assertTrue(StartActionLogic.decide(StartAction.PLAY).play)
    }

    @Test
    fun `legacy resume toggle overrides the resume pause pair only`() {
        assertEquals(
            StartAction.PAUSE,
            NavoraSettings(resumeOnStart = false, startAction = StartAction.RESUME)
                .toControlSettings().startAction,
        )
        assertEquals(
            StartAction.RESUME,
            NavoraSettings(resumeOnStart = true, startAction = StartAction.PAUSE)
                .toControlSettings().startAction,
        )
        assertEquals(
            StartAction.SHUFFLE,
            NavoraSettings(resumeOnStart = false, startAction = StartAction.SHUFFLE)
                .toControlSettings().startAction,
        )
    }

    @Test
    fun `control settings sanitize the new fields`() {
        val safe = ControlSettings(
            shakeSensitivity = 99,
            manualCrossfadeMs = 99_999L,
            pauseBetweenTracksMs = 99_999,
            previousRestartThresholdSeconds = 99,
        ).sanitized()
        assertEquals(10, safe.shakeSensitivity)
        assertEquals(12_000L, safe.manualCrossfadeMs)
        assertEquals(30_000, safe.pauseBetweenTracksMs)
        assertEquals(30, safe.previousRestartThresholdSeconds)
    }

    // -- Headset keys beyond the hook -----------------------------------

    private fun decide(
        keyCode: Int,
        down: Boolean = true,
        repeat: Int = 0,
        single: ButtonAction = ButtonAction.PLAY_PAUSE,
        double: ButtonAction = ButtonAction.NEXT,
        triple: ButtonAction = ButtonAction.PREVIOUS,
    ) = HeadsetKeyLogic.decide(keyCode, down, repeat, single, double, triple)

    @Test
    fun `dedicated keys act directly and never toggle`() {
        assertEquals(
            HeadsetKeyLogic.Decision.PLAY,
            decide(HeadsetKeyLogic.KEYCODE_MEDIA_PLAY),
        )
        assertEquals(
            HeadsetKeyLogic.Decision.PAUSE,
            decide(HeadsetKeyLogic.KEYCODE_MEDIA_PAUSE),
        )
        assertEquals(
            HeadsetKeyLogic.Decision.NEXT,
            decide(HeadsetKeyLogic.KEYCODE_MEDIA_NEXT),
        )
        assertEquals(
            HeadsetKeyLogic.Decision.PREVIOUS,
            decide(HeadsetKeyLogic.KEYCODE_MEDIA_PREVIOUS),
        )
        assertEquals(
            HeadsetKeyLogic.Decision.STOP,
            decide(HeadsetKeyLogic.KEYCODE_MEDIA_STOP),
        )
    }

    @Test
    fun `hook counts presses, long-press fires once, repeats are consumed`() {
        assertEquals(
            HeadsetKeyLogic.Decision.PRESS_GESTURE,
            decide(HeadsetKeyLogic.KEYCODE_HEADSETHOOK),
        )
        assertEquals(
            HeadsetKeyLogic.Decision.PRESS_GESTURE,
            decide(HeadsetKeyLogic.KEYCODE_MEDIA_PLAY_PAUSE),
        )
        assertEquals(
            HeadsetKeyLogic.Decision.LONG_PRESS,
            decide(HeadsetKeyLogic.KEYCODE_HEADSETHOOK, repeat = 1),
        )
        assertEquals(
            HeadsetKeyLogic.Decision.IGNORE,
            decide(HeadsetKeyLogic.KEYCODE_HEADSETHOOK, repeat = 5),
        )
        assertEquals(
            HeadsetKeyLogic.Decision.IGNORE,
            decide(HeadsetKeyLogic.KEYCODE_HEADSETHOOK, down = false),
        )
    }

    @Test
    fun `dedicated repeats do not machine-gun but ff rew keep seeking`() {
        assertEquals(
            HeadsetKeyLogic.Decision.IGNORE,
            decide(HeadsetKeyLogic.KEYCODE_MEDIA_NEXT, repeat = 3),
        )
        assertEquals(
            HeadsetKeyLogic.Decision.SEEK_FORWARD,
            decide(HeadsetKeyLogic.KEYCODE_MEDIA_FAST_FORWARD, repeat = 3),
        )
        assertEquals(
            HeadsetKeyLogic.Decision.SEEK_BACK,
            decide(HeadsetKeyLogic.KEYCODE_MEDIA_REWIND, repeat = 3),
        )
    }

    @Test
    fun `all-none headset actions silence dedicated keys too`() {
        assertEquals(
            HeadsetKeyLogic.Decision.IGNORE,
            decide(
                HeadsetKeyLogic.KEYCODE_MEDIA_PLAY,
                single = ButtonAction.NONE,
                double = ButtonAction.NONE,
                triple = ButtonAction.NONE,
            ),
        )
        // Unknown keys still pass through to the session default.
        assertEquals(
            HeadsetKeyLogic.Decision.PASS_THROUGH,
            decide(24), // KEYCODE_VOLUME_UP
        )
    }

    @Test
    fun `press window shrinks when no triple is configured`() {
        assertEquals(
            0L,
            headsetPressWindowMs(
                ButtonAction.PLAY_PAUSE, ButtonAction.NONE, ButtonAction.NONE,
            ),
        )
        assertEquals(
            320L,
            headsetPressWindowMs(
                ButtonAction.PLAY_PAUSE, ButtonAction.NEXT, ButtonAction.NONE,
            ),
        )
        assertEquals(
            420L,
            headsetPressWindowMs(
                ButtonAction.PLAY_PAUSE, ButtonAction.NEXT, ButtonAction.PREVIOUS,
            ),
        )
    }

    // -- Shake guard ------------------------------------------------------

    @Test
    fun `shake registers and fires only while playing with a queue`() {
        assertTrue(ShakeGuard.shouldRegister(true, isPlaying = true, queueSize = 3))
        assertFalse(ShakeGuard.shouldRegister(false, isPlaying = true, queueSize = 3))
        assertFalse(ShakeGuard.shouldRegister(true, isPlaying = false, queueSize = 3))
        assertFalse(ShakeGuard.shouldRegister(true, isPlaying = true, queueSize = 0))
        assertTrue(
            ShakeGuard.shouldFire(true, isPlaying = true, queueSize = 3, proximityNear = false),
        )
        // Pocket: proximity covered suppresses the shake.
        assertFalse(
            ShakeGuard.shouldFire(true, isPlaying = true, queueSize = 3, proximityNear = true),
        )
    }

    @Test
    fun `proximity near handles binary ranged and missing sensors`() {
        assertTrue(ShakeGuard.isProximityNear(0f, 5f))
        assertFalse(ShakeGuard.isProximityNear(5f, 5f))
        assertTrue(ShakeGuard.isProximityNear(2f, 10f))
        assertFalse(ShakeGuard.isProximityNear(-1f, 5f))
        assertFalse(ShakeGuard.isProximityNear(Float.NaN, 5f))
        assertFalse(ShakeGuard.isProximityNear(0f, 0f))
    }

    @Test
    fun `shake detector needs two peaks and cools down`() {
        val detector = ShakeDetector(sensitivity = 10)
        assertFalse(detector.feed(30f, 0f, 0f, 1_000L))
        assertTrue(detector.feed(30f, 0f, 0f, 1_300L))
        // Cooldown: an immediate second shake does not re-fire.
        assertFalse(detector.feed(30f, 0f, 0f, 1_600L))
        assertFalse(detector.feed(0f, 0f, 9.8f, 5_000L))
    }

    // -- Crossfade choice ---------------------------------------------------

    @Test
    fun `manual crossfade uses its own length only when enabled`() {
        assertEquals(
            0L,
            CrossfadeChoice.manualFadeMs(false, 3_000L, 200_000L, 200_000L),
        )
        assertEquals(
            3_000L,
            CrossfadeChoice.manualFadeMs(true, 3_000L, 200_000L, 200_000L),
        )
        // Short tracks still refuse a fade longer than half of them.
        assertEquals(
            0L,
            CrossfadeChoice.manualFadeMs(true, 3_000L, 4_000L, 200_000L),
        )
        assertEquals(
            0L,
            CrossfadeChoice.manualFadeMs(true, 0L, 200_000L, 200_000L),
        )
    }

    // -- Auto-close idle ------------------------------------------------------

    @Test
    fun `auto-close idle covers paused ended and stuck streams`() {
        val window = 10 * 60_000L
        assertFalse(
            AutoCloseLogic.isIdle(
                isPlaying = true, playWhenReady = true,
                playbackEnded = false, msSincePositionProgress = window * 2,
                idleWindowMs = window,
            ),
        )
        assertTrue(
            AutoCloseLogic.isIdle(
                isPlaying = false, playWhenReady = false,
                playbackEnded = false, msSincePositionProgress = 0L,
                idleWindowMs = window,
            ),
        )
        assertTrue(
            AutoCloseLogic.isIdle(
                isPlaying = false, playWhenReady = true,
                playbackEnded = true, msSincePositionProgress = 0L,
                idleWindowMs = window,
            ),
        )
        // Buffering for less than the window is not idle yet.
        assertFalse(
            AutoCloseLogic.isIdle(
                isPlaying = false, playWhenReady = true,
                playbackEnded = false, msSincePositionProgress = window - 1,
                idleWindowMs = window,
            ),
        )
        // No progress for the whole window: stuck stream is idle.
        assertTrue(
            AutoCloseLogic.isIdle(
                isPlaying = false, playWhenReady = true,
                playbackEnded = false, msSincePositionProgress = window,
                idleWindowMs = window,
            ),
        )
    }

    // -- Pause between / previous / start action ------------------------------

    @Test
    fun `pause-between advance honours repeat modes`() {
        assertEquals(
            2, PauseBetweenLogic.nextIndexAfterEnd(1, 3, RepeatMode.OFF),
        )
        assertEquals(
            null, PauseBetweenLogic.nextIndexAfterEnd(2, 3, RepeatMode.OFF),
        )
        assertEquals(
            0, PauseBetweenLogic.nextIndexAfterEnd(2, 3, RepeatMode.ALL),
        )
        assertEquals(
            2, PauseBetweenLogic.nextIndexAfterEnd(2, 3, RepeatMode.ONE),
        )
        assertEquals(
            null, PauseBetweenLogic.nextIndexAfterEnd(0, 0, RepeatMode.ALL),
        )
    }

    @Test
    fun `previous restarts only past the threshold`() {
        assertFalse(PreviousLogic.shouldRestart(3_000L, 3))
        assertTrue(PreviousLogic.shouldRestart(3_001L, 3))
        assertFalse(PreviousLogic.shouldRestart(0L, 0))
        assertTrue(PreviousLogic.shouldRestart(1L, 0))
        assertFalse(PreviousLogic.shouldRestart(10_000L, 30))
    }

    @Test
    fun `start actions decide play restart shuffle`() {
        assertEquals(
            StartActionLogic.Decision(true, false, false),
            StartActionLogic.decide(StartAction.RESUME),
        )
        assertEquals(
            StartActionLogic.Decision(false, false, false),
            StartActionLogic.decide(StartAction.PAUSE),
        )
        assertEquals(
            StartActionLogic.Decision(true, true, false),
            StartActionLogic.decide(StartAction.PLAY),
        )
        assertEquals(
            StartActionLogic.Decision(true, false, true),
            StartActionLogic.decide(StartAction.SHUFFLE),
        )
    }
}
