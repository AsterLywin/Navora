package io.github.asterlywin.navora.feature.files

/**
 * Parsing for the tag editor's numeric fields (year, track, disc).
 *
 * Blank is a deliberate clear. A non-blank value that is not a whole
 * number in range is [Invalid] and must abort the save with a field
 * error — it used to parse to null, which the save path read as
 * "unchanged", so the user got "Tags saved" while their edit was
 * silently dropped. Persian/Arabic digits are accepted and read as
 * their Latin equivalents (the fa keyboard can produce them).
 */
internal sealed interface TagNumberParse {
    data object Blank : TagNumberParse
    data class Value(val value: Int) : TagNumberParse
    data object Invalid : TagNumberParse
}

/** Year/track/disc share the library's stored range (see sanitized()). */
internal const val TAG_NUMBER_MAX = 9_999

internal fun parseTagNumber(raw: String): TagNumberParse {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return TagNumberParse.Blank
    val latin = trimmed.map { ch ->
        when (ch) {
            in '۰'..'۹' -> '0' + (ch - '۰')
            in '٠'..'٩' -> '0' + (ch - '٠')
            else -> ch
        }
    }.joinToString("")
    val value = latin.toIntOrNull() ?: return TagNumberParse.Invalid
    return if (value in 0..TAG_NUMBER_MAX) {
        TagNumberParse.Value(value)
    } else {
        TagNumberParse.Invalid
    }
}

internal fun isValidTagNumber(raw: String): Boolean =
    parseTagNumber(raw) != TagNumberParse.Invalid

/**
 * The TagChanges value for one numeric field: null = leave untouched,
 * 0 = clear. [TagNumberParse.Invalid] also yields null here, so the
 * caller must check [isValidTagNumber] first and abort the save —
 * this function alone must never be the validation.
 */
internal fun tagNumberChange(raw: String, original: Int): Int? =
    when (val parsed = parseTagNumber(raw)) {
        TagNumberParse.Blank -> if (original != 0) 0 else null
        is TagNumberParse.Value -> parsed.value.takeIf { it != original }
        TagNumberParse.Invalid -> null
    }
