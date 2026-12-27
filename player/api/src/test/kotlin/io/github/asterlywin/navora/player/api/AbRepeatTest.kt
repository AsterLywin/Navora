package io.github.asterlywin.navora.player.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A-B tap sequence. Regression: second tap showed no reaction and
 * the button stayed stuck until app restart (guard required
 * position > A + 500ms, silently re-setting A otherwise).
 */
class AbRepeatTest {

    @Test
    fun `tap sequence sets A then B then clears`() {
        var state = AbRepeatState()
        state = nextAbRepeat(state, positionMs = 10_000, durationMs = 180_000)
        assertEquals(10_000L, state.startMs)
        assertNull(state.endMs)
        state = nextAbRepeat(state, positionMs = 25_000, durationMs = 180_000)
        assertEquals(10_000L, state.startMs)
        assertEquals(25_000L, state.endMs)
        assertTrue(state.isActive)
        state = nextAbRepeat(state, positionMs = 26_000, durationMs = 180_000)
        assertNull(state.startMs)
        assertNull(state.endMs)
    }

    @Test
    fun `second tap while paused at A still sets B`() {
        var state = nextAbRepeat(AbRepeatState(), 10_000, 180_000)
        // Paused: position has not moved. Old code re-set A here,
        // forever. Now B lands a default loop window ahead.
        state = nextAbRepeat(state, 10_000, 180_000)
        assertEquals(10_000L, state.startMs)
        assertEquals(10_000L + AB_DEFAULT_LOOP_MS, state.endMs)
        assertTrue(state.isActive)
        // Third tap clears — never stuck.
        state = nextAbRepeat(state, 10_000, 180_000)
        assertNull(state.startMs)
    }

    @Test
    fun `quick second tap and seek back both advance`() {
        var state = nextAbRepeat(AbRepeatState(), 10_000, 180_000)
        state = nextAbRepeat(state, 10_200, 180_000)
        assertEquals(10_200L, state.endMs)
        var back = nextAbRepeat(AbRepeatState(), 30_000, 180_000)
        back = nextAbRepeat(back, 5_000, 180_000)
        assertEquals(30_000L, back.startMs)
        assertEquals(35_000L, back.endMs)
    }

    @Test
    fun `A at track end clears instead of sticking`() {
        var state = nextAbRepeat(AbRepeatState(), 179_000, 180_000)
        state = nextAbRepeat(state, 179_000, 180_000)
        assertEquals(180_000L, state.endMs)
        var end = nextAbRepeat(AbRepeatState(), 180_000, 180_000)
        end = nextAbRepeat(end, 180_000, 180_000)
        assertNull(end.startMs)
        assertNull(end.endMs)
    }
}
