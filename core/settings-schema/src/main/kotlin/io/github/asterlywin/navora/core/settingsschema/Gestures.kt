package io.github.asterlywin.navora.core.settingsschema

import kotlin.math.roundToInt

/**
 * W6 configurable gestures (the reference player audit §4-6) + batch-3 touch behaviours:
 * 11 slots on the cover / now-playing surface, each assignable to one of
 * these actions. Every action maps to a real Navora capability; the reference player's
 * next/previous playlist/group collapse to next/previous album in the
 * queue (Navora has no playlist-tab model), VOLUME is the vertical-scroll
 * default and TEMPO is the reference player's vertical-scroll tempo (real playback speed).
 */
enum class GestureAction {
    NONE,
    PLAY_PAUSE,
    NEXT_TRACK,
    PREVIOUS_TRACK,
    NEXT_ALBUM,
    PREVIOUS_ALBUM,
    SEEK_FORWARD,
    SEEK_BACKWARD,
    RESTART_TRACK,
    TOGGLE_SHUFFLE,
    CYCLE_REPEAT,
    ADD_BOOKMARK,
    TOGGLE_FAVORITE,
    SEND_TO_PLAYLIST,
    GO_TO_LIBRARY,
    GO_TO_PLAYLISTS,
    CLOSE_PLAYER,
    STOP,
    VOLUME,
    TEMPO,
}

/**
 * The 11 assignable gesture slots (audit: swipe x4, double-tap x4, scroll;
 * batch 3 adds the plain tap and the long press on the cover).
 */
enum class GestureSlot {
    SWIPE_LEFT_TO_RIGHT,
    SWIPE_RIGHT_TO_LEFT,
    SWIPE_TOP_TO_BOTTOM,
    SWIPE_BOTTOM_TO_TOP,
    DOUBLE_TAP_LEFT,
    DOUBLE_TAP_RIGHT,
    DOUBLE_TAP_TOP,
    DOUBLE_TAP_BOTTOM,
    SCROLL_VERTICALLY,
    TAP,
    LONG_PRESS,
}

/** Reference-player defaults (audit §4-6): swipe = prev/next, double-tap sides = seek,
 *  vertical scroll = volume; tap/long-press and the rest start unassigned
 *  (an unassigned tap keeps its surface default, e.g. the mini-player
 *  still opens now-playing). */
val DEFAULT_GESTURE_ACTIONS: Map<GestureSlot, GestureAction> = mapOf(
    GestureSlot.SWIPE_LEFT_TO_RIGHT to GestureAction.PREVIOUS_TRACK,
    GestureSlot.SWIPE_RIGHT_TO_LEFT to GestureAction.NEXT_TRACK,
    GestureSlot.SWIPE_TOP_TO_BOTTOM to GestureAction.CLOSE_PLAYER,
    GestureSlot.SWIPE_BOTTOM_TO_TOP to GestureAction.NONE,
    GestureSlot.DOUBLE_TAP_LEFT to GestureAction.SEEK_BACKWARD,
    GestureSlot.DOUBLE_TAP_RIGHT to GestureAction.SEEK_FORWARD,
    GestureSlot.DOUBLE_TAP_TOP to GestureAction.NONE,
    GestureSlot.DOUBLE_TAP_BOTTOM to GestureAction.NONE,
    GestureSlot.SCROLL_VERTICALLY to GestureAction.VOLUME,
    GestureSlot.TAP to GestureAction.NONE,
    GestureSlot.LONG_PRESS to GestureAction.NONE,
)

/** Encoded as `SLOT=ACTION;SLOT=ACTION` so backup/settings stay one key. */
fun encodeGestureActions(actions: Map<GestureSlot, GestureAction>): String =
    GestureSlot.entries.joinToString(";") { slot ->
        "${slot.name}=${(actions[slot] ?: DEFAULT_GESTURE_ACTIONS.getValue(slot)).name}"
    }

/** Tolerant: unknown slots/actions are dropped, missing slots default. */
fun decodeGestureActions(raw: String?): Map<GestureSlot, GestureAction> {
    val result = DEFAULT_GESTURE_ACTIONS.toMutableMap()
    raw?.split(";")?.forEach { part ->
        val pieces = part.split("=", limit = 2)
        if (pieces.size != 2) return@forEach
        val slot = GestureSlot.entries.firstOrNull { it.name == pieces[0].trim() }
            ?: return@forEach
        val action = GestureAction.entries.firstOrNull { it.name == pieces[1].trim() }
            ?: return@forEach
        result[slot] = action
    }
    return result
}

/** One tempo scroll step, in speed multiplier (the reference player tempo scroll). */
const val TEMPO_STEP = 0.05f

/**
 * Speed after [steps] tempo-scroll steps from [current]: 0.05x per step,
 * clamped to the real playback range and rounded to hundredths so repeated
 * steps never accumulate float drift (1.0 + 20 steps is exactly 2.0).
 */
fun tempoAfterSteps(current: Float, steps: Int): Float {
    val base = if (current.isFinite() && current > 0f) current else 1f
    val next = base + steps * TEMPO_STEP
    val rounded = (next * 100f).roundToInt() / 100f
    return rounded.coerceIn(TEMPO_MIN_SPEED, TEMPO_MAX_SPEED)
}

const val TEMPO_MIN_SPEED = 0.25f
const val TEMPO_MAX_SPEED = 3f
