package io.github.asterlywin.navora.core.json

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundedJsonTest {

    @Test
    fun `parses nested values and numbers`() {
        val result = BoundedJson.parse(
            """{"a":[1,2.5,"x",true,null],"b":{"c":-12}}""",
        )
        val root = (result as BoundedJson.Result.Ok).value.asJsonObject()!!
        val list = root["a"].asJsonArray()!!
        assertEquals(1L, list[0])
        assertEquals(2.5, list[1])
        assertEquals("x", list[2])
        assertEquals(true, list[3])
        assertEquals(null, list[4])
        assertEquals(-12L, root["b"].asJsonObject()!!.jsonLong("c"))
    }

    @Test
    fun `unicode escapes and surrogate pairs`() {
        val result = BoundedJson.parse("\"\\u0633\\u0644\\u0627\\u0645 \\ud83d\\ude00\"")
        assertEquals("سلام 😀", (result as BoundedJson.Result.Ok).value)
    }

    @Test
    fun `hostile input is refused not crashed`() {
        val hostile = listOf(
            "",
            "{",
            "[1,2",
            """{"a":1,"a":2}""", // duplicate key
            """{"a":1} trailing""",
            "[01]",
            "[1.]",
            "[NaN]",
            "[Infinity]",
            "\"unterminated",
            "\"bad\\xescape\"",
            "[".repeat(200) + "]".repeat(200), // too deep
            """{"a":}""",
            "'single quotes'",
        )
        for (input in hostile) {
            val result = BoundedJson.parse(input)
            assertTrue("expected Invalid for: $input", result is BoundedJson.Result.Invalid)
        }
    }

    @Test
    fun `oversized input is too large`() {
        val big = "\"" + "x".repeat(10_000) + "\""
        assertTrue(BoundedJson.parse(big, maxInputChars = 1_000) is BoundedJson.Result.TooLarge)
    }

    @Test
    fun `quote round trips`() {
        val original = "a\"b\\c\nسلام\t"
        val parsed = BoundedJson.parse(BoundedJson.quote(original))
        assertEquals(original, (parsed as BoundedJson.Result.Ok).value)
    }
}
