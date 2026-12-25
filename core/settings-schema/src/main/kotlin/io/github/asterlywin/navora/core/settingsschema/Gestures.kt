package io.github.asterlywin.navora.core.settingsschema

/**
 * W6 configurable gestures (AIMP audit §4-6): 9 slots on the cover /
 * now-playing surface, each assignable to one of these actions. Every
 * action maps to a real Navora capability; AIMP's next/previous
 * playlist/group collapse to next/previous album in the queue (Navora
 * has no playlist-tab model), and VOLUME is the vertical-scroll default.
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
    STOP,
    VOLUME,
}

/** The 9 assignable gesture slots (audit: swipe x4, double-tap x4, scroll). */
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
}

/** AIMP defaults (audit §4-6): swipe = prev/next, double-tap sides = seek,
 *  vertical scroll = volume; the rest start unassigned. */
val DEFAULT_GESTURE_ACTIONS: Map<GestureSlot, GestureAction> = mapOf(
    GestureSlot.SWIPE_LEFT_TO_RIGHT to GestureAction.PREVIOUS_TRACK,
    GestureSlot.SWIPE_RIGHT_TO_LEFT to GestureAction.NEXT_TRACK,
    GestureSlot.SWIPE_TOP_TO_BOTTOM to GestureAction.NONE,
    GestureSlot.SWIPE_BOTTOM_TO_TOP to GestureAction.NONE,
    GestureSlot.DOUBLE_TAP_LEFT to GestureAction.SEEK_BACKWARD,
    GestureSlot.DOUBLE_TAP_RIGHT to GestureAction.SEEK_FORWARD,
    GestureSlot.DOUBLE_TAP_TOP to GestureAction.NONE,
    GestureSlot.DOUBLE_TAP_BOTTOM to GestureAction.NONE,
    GestureSlot.SCROLL_VERTICALLY to GestureAction.VOLUME,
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
