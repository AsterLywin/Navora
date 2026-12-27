package io.github.asterlywin.navora.core.lyrics

/**
 * Per-line lyric direction from the line's own content (first strong
 * directional character), never the app locale: English lyrics in
 * the Persian UI must read left-aligned LTR with the "?" at the
 * logical end, Persian lyrics in the English UI right-aligned RTL.
 * Digits and punctuation are weak — they never decide direction, so
 * "123 go?" is LTR and "؟سلام" is RTL.
 */
fun isRtlText(text: String): Boolean {
    for (ch in text) {
        when (Character.getDirectionality(ch)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
            -> return true
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
            else -> Unit // weak/neutral: keep scanning
        }
    }
    return false
}
