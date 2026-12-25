package io.github.asterlywin.navora.core.json

/**
 * Bounded, strict JSON for Navora's own files and the two online responses it
 * reads (LRCLIB, GitHub releases). Pure Kotlin so the Windows version shares
 * it. Hostile input is refused, never crashed on: hard caps on input size,
 * nesting depth, node count and string length; duplicate object keys and
 * trailing content are rejected.
 *
 * Values are Map<String, Any?>, List<Any?>, String, Long, Double, Boolean,
 * null. Numbers without fraction/exponent parse as Long when they fit.
 */
object BoundedJson {

    const val MAX_INPUT_CHARS: Int = 4_000_000
    const val MAX_DEPTH: Int = 32
    const val MAX_NODES: Int = 200_000
    const val MAX_STRING_CHARS: Int = 1_000_000

    sealed interface Result {
        data class Ok(val value: Any?) : Result
        data object Invalid : Result
        data object TooLarge : Result
    }

    fun parse(text: String, maxInputChars: Int = MAX_INPUT_CHARS): Result {
        if (text.length > maxInputChars) return Result.TooLarge
        val parser = Parser(text)
        return try {
            val value = parser.parseValue(0)
            parser.skipWhitespace()
            if (!parser.atEnd()) Result.Invalid else Result.Ok(value)
        } catch (e: InvalidException) {
            Result.Invalid
        } catch (e: StackOverflowError) {
            Result.Invalid
        }
    }

    /** Escapes a string as a JSON string literal (including the quotes). */
    fun quote(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> if (ch < ' ') {
                    append("\\u%04x".format(ch.code))
                } else {
                    append(ch)
                }
            }
        }
        append('"')
    }

    private class InvalidException : Exception()

    private class Parser(private val text: String) {
        private var pos = 0
        private var nodes = 0

        fun atEnd(): Boolean = pos >= text.length

        fun skipWhitespace() {
            while (pos < text.length && text[pos] in " \t\n\r") pos++
        }

        fun parseValue(depth: Int): Any? {
            if (depth > MAX_DEPTH) throw InvalidException()
            if (++nodes > MAX_NODES) throw InvalidException()
            skipWhitespace()
            if (pos >= text.length) throw InvalidException()
            return when (text[pos]) {
                '{' -> parseObject(depth)
                '[' -> parseArray(depth)
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                else -> parseNumber()
            }
        }

        private fun parseObject(depth: Int): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (pos >= text.length || text[pos] != '"') throw InvalidException()
                val key = parseString()
                if (key.length > 512) throw InvalidException()
                if (map.containsKey(key)) throw InvalidException() // duplicate key
                skipWhitespace()
                if (pos >= text.length || text[pos] != ':') throw InvalidException()
                pos++
                map[key] = parseValue(depth + 1)
                skipWhitespace()
                if (pos >= text.length) throw InvalidException()
                when (text[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw InvalidException()
                }
            }
        }

        private fun parseArray(depth: Int): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue(depth + 1))
                skipWhitespace()
                if (pos >= text.length) throw InvalidException()
                when (text[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw InvalidException()
                }
            }
        }

        private fun parseString(): String {
            pos++ // opening quote
            val builder = StringBuilder()
            while (true) {
                if (pos >= text.length) throw InvalidException()
                val ch = text[pos++]
                when {
                    ch == '"' -> return builder.toString()
                    ch == '\\' -> {
                        if (pos >= text.length) throw InvalidException()
                        when (val esc = text[pos++]) {
                            '"' -> builder.append('"')
                            '\\' -> builder.append('\\')
                            '/' -> builder.append('/')
                            'b' -> builder.append('\b')
                            'f' -> builder.append('\u000C')
                            'n' -> builder.append('\n')
                            'r' -> builder.append('\r')
                            't' -> builder.append('\t')
                            'u' -> builder.append(parseUnicodeEscape())
                            else -> throw InvalidException()
                        }
                    }
                    ch < ' ' -> throw InvalidException() // raw control char
                    else -> builder.append(ch)
                }
                if (builder.length > MAX_STRING_CHARS) throw InvalidException()
            }
        }

        private fun parseUnicodeEscape(): String {
            val first = readHex4()
            // Combine a surrogate pair when present; a lone surrogate is kept
            // as-is (providers do emit them) but never crashes the parser.
            if (first in 0xD800..0xDBFF &&
                pos + 1 < text.length && text[pos] == '\\' && text[pos + 1] == 'u'
            ) {
                val saved = pos
                pos += 2
                val second = runCatching { readHex4() }.getOrNull()
                if (second != null && second in 0xDC00..0xDFFF) {
                    val codePoint = 0x10000 + ((first - 0xD800) shl 10) + (second - 0xDC00)
                    return String(Character.toChars(codePoint))
                }
                pos = saved
            }
            return first.toChar().toString()
        }

        private fun readHex4(): Int {
            if (pos + 4 > text.length) throw InvalidException()
            var value = 0
            repeat(4) {
                val digit = text[pos++].digitToIntOrNull(16) ?: throw InvalidException()
                value = value * 16 + digit
            }
            return value
        }

        private fun parseNumber(): Any {
            val start = pos
            if (pos < text.length && text[pos] == '-') pos++
            if (pos >= text.length || !text[pos].isDigit()) throw InvalidException()
            if (text[pos] == '0') {
                pos++
            } else {
                while (pos < text.length && text[pos].isDigit()) pos++
            }
            var isDouble = false
            if (pos < text.length && text[pos] == '.') {
                isDouble = true
                pos++
                if (pos >= text.length || !text[pos].isDigit()) throw InvalidException()
                while (pos < text.length && text[pos].isDigit()) pos++
            }
            if (pos < text.length && (text[pos] == 'e' || text[pos] == 'E')) {
                isDouble = true
                pos++
                if (pos < text.length && (text[pos] == '+' || text[pos] == '-')) pos++
                if (pos >= text.length || !text[pos].isDigit()) throw InvalidException()
                while (pos < text.length && text[pos].isDigit()) pos++
            }
            val raw = text.substring(start, pos)
            if (raw.length > 64) throw InvalidException()
            return if (isDouble) {
                raw.toDoubleOrNull()?.takeIf { it.isFinite() } ?: throw InvalidException()
            } else {
                raw.toLongOrNull()
                    ?: raw.toDoubleOrNull()?.takeIf { it.isFinite() }
                    ?: throw InvalidException()
            }
        }

        private fun parseLiteral(word: String, value: Any?): Any? {
            if (!text.regionMatches(pos, word, 0, word.length)) throw InvalidException()
            pos += word.length
            return value
        }
    }
}

/** Typed accessors over [BoundedJson] values; every mismatch yields null. */
@Suppress("UNCHECKED_CAST")
fun Any?.asJsonObject(): Map<String, Any?>? = this as? Map<String, Any?>

fun Any?.asJsonArray(): List<Any?>? = this as? List<*>

fun Map<String, Any?>.jsonString(key: String): String? = this[key] as? String

fun Map<String, Any?>.jsonLong(key: String): Long? = when (val v = this[key]) {
    is Long -> v
    is Double -> if (v.isFinite() && v == v.toLong().toDouble()) v.toLong() else null
    else -> null
}

fun Map<String, Any?>.jsonDouble(key: String): Double? = when (val v = this[key]) {
    is Long -> v.toDouble()
    is Double -> v.takeIf { it.isFinite() }
    else -> null
}

fun Map<String, Any?>.jsonBoolean(key: String): Boolean? = this[key] as? Boolean
