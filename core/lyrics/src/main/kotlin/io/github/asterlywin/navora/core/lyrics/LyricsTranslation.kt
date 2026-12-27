package io.github.asterlywin.navora.core.lyrics

/**
 * User-pasted synced translation (Aster's idea): he copies the
 * original out, translates it elsewhere, pastes the translation back;
 * the translation inherits the original's timing — no separate
 * syncing with the singer.
 *
 * Alignment rules, never silent:
 * - timed LRC paste: each translation line goes to the nearest
 *   original line by timestamp;
 * - plain paste: lines map by order onto the original's alignable
 *   lines (blank lines and [Section] headers in EITHER text are
 *   skipped, so a [Chorus] header never shifts the pairing), with a
 *   user shift for count mismatches;
 * - counts are reported so the editor can show a mismatch honestly
 *   instead of misaligning quietly.
 */
enum class LyricsDisplayMode { ORIGINAL, BOTH, TRANSLATION }

data class AlignedTranslation(
    /** Translation per original line index; null = no pair. */
    val byOriginalIndex: List<String?>,
    /** Alignable original lines (non-blank, not a section header). */
    val originalCount: Int,
    /** Alignable translation lines. */
    val translationCount: Int,
    /** True when the paste carried its own timestamps. */
    val timed: Boolean,
) {
    val hasAny: Boolean get() = byOriginalIndex.any { it != null }
    val countsMatch: Boolean get() = originalCount == translationCount
}

object LyricsTranslationAligner {

    private val sectionHeader = Regex("""^\[.*\]$""")

    /** Blank lines and [Chorus]-style headers never take a pair. */
    fun isAlignable(text: String): Boolean {
        val trimmed = text.trim()
        return trimmed.isNotEmpty() && !sectionHeader.matches(trimmed)
    }

    fun align(
        original: List<LyricLine>,
        pasted: String,
        shift: Int = 0,
    ): AlignedTranslation {
        val result = MutableList<String?>(original.size) { null }
        val originalAlignable = original.indices.filter {
            isAlignable(original[it].text)
        }
        val parsed = LrcParser.parse(pasted)
        if (parsed.isSynced) {
            val timedOriginal = original.indices.filter {
                original[it].timeMs != null && isAlignable(original[it].text)
            }
            var count = 0
            for (line in parsed.lines) {
                val time = line.timeMs ?: continue
                if (!isAlignable(line.text)) continue
                count++
                if (timedOriginal.isEmpty()) continue
                val nearest = timedOriginal.minByOrNull { index ->
                    kotlin.math.abs(original[index].timeMs!! - time)
                } ?: continue
                // First translation for a line wins; a second timed
                // line landing on the same original is a duplicate
                // chorus repeat, not a replacement.
                if (result[nearest] == null) result[nearest] = line.text.trim()
            }
            return AlignedTranslation(
                byOriginalIndex = result,
                originalCount = originalAlignable.size,
                translationCount = count,
                timed = true,
            )
        }
        val translationLines = pasted.lines()
            .map { it.trim() }
            .filter { isAlignable(it) }
        translationLines.forEachIndexed { index, text ->
            val target = originalAlignable.getOrNull(index + shift)
            if (target != null) result[target] = text
        }
        return AlignedTranslation(
            byOriginalIndex = result,
            originalCount = originalAlignable.size,
            translationCount = translationLines.size,
            timed = false,
        )
    }

    /** Original text for the copy-out button: alignable lines only. */
    fun originalTextForCopy(original: List<LyricLine>): String =
        original.filter { isAlignable(it.text) }
            .joinToString("\n") { it.text.trim() }
}
