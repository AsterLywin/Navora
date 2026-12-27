package io.github.asterlywin.navora.core.media

import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Language-pack security + behaviour: pinned source, hash check,
 * strict schema, placeholder validation, bidi stripping, atomic
 * install, fallback, and the first-run prompt decision matrix.
 * Fixtures only — no live network.
 */
class LanguagePackTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun packJson(
        code: String = "ru",
        version: Int = 1,
        strings: String = """"settings_section_language":"Язык"""",
        rtl: Boolean = false,
    ): String = """
        {"meta":{"code":"$code","nativeName":"Русский",
         "englishName":"Russian","rtl":$rtl,"version":$version},
         "strings":{$strings}}
    """.trimIndent()

    private fun entry(
        bytes: ByteArray,
        code: String = "ru",
        version: Int = 1,
        file: String = "$code.json",
    ) = LanguageIndexEntry(
        code = code,
        nativeName = "Русский",
        englishName = "Russian",
        rtl = false,
        version = version,
        completenessPercent = 1,
        file = file,
        sha256 = LanguagePacks.sha256Hex(bytes),
    )

    @Test
    fun `valid pack parses with english fallback`() {
        val result = LanguagePacks.parsePack(packJson(), "ru")
        val pack = (result as LanguagePackResult.Ok).value
        assertEquals("Язык", pack.string("settings_section_language"))
        // Missing key falls back to English, never blank.
        assertEquals(
            EnStrings.strings["settings_language_system"],
            pack.string("settings_language_system"),
        )
        assertTrue(pack.completenessPercent in 0..1)
    }

    @Test
    fun `unknown keys and wrong structure reject the pack`() {
        val unknown = LanguagePacks.parsePack(
            packJson(strings = """"no_such_key":"x""""),
        )
        assertTrue(unknown is LanguagePackResult.Failed)
        val nested = LanguagePacks.parsePack(
            packJson(strings = """"settings_section_language":{"a":"b"}"""),
        )
        assertTrue(nested is LanguagePackResult.Failed)
        val extraTop = LanguagePacks.parsePack(
            packJson().dropLast(1) + ""","evil":{}}""",
        )
        assertTrue(extraTop is LanguagePackResult.Failed)
        // Duplicate JSON keys are rejected by the bounded parser.
        val duplicate = LanguagePacks.parsePack(
            """{"meta":{"code":"ru","code":"ru","nativeName":"x",
               "englishName":"x","rtl":false,"version":1},
               "strings":{}}""",
        )
        assertTrue(duplicate is LanguagePackResult.Failed)
    }

    @Test
    fun `placeholder mismatch rejects, reordering is fine`() {
        // Find a real key with a placeholder from the inventory.
        val key = EnStrings.strings.entries
            .first { "%1\$s" in it.value }.key
        val broken = LanguagePacks.parsePack(
            packJson(strings = """"$key":"no placeholder""""),
        )
        assertTrue(broken is LanguagePackResult.Failed)
        val ok = LanguagePacks.parsePack(
            packJson(strings = "\"" + key + "\":\"значение %1\$s\""),
        )
        assertTrue(ok is LanguagePackResult.Ok)
    }

    @Test
    fun `bidi and control characters are stripped`() {
        val dirty = "abc\u202Edef\u2066ghi\u0007jkl\u200E"
        assertEquals("abcdefghijkl", LanguagePacks.sanitize(dirty))
        val result = LanguagePacks.parsePack(
            packJson(
                strings = "\"settings_section_language\":" +
                    "\"Яз\u202Eык\"",
            ),
        )
        val pack = (result as LanguagePackResult.Ok).value
        assertEquals("Язык", pack.string("settings_section_language"))
    }

    @Test
    fun `oversized pack and long strings reject`() {
        val huge = "x".repeat(LanguagePacks.MAX_PACK_BYTES + 1)
        assertTrue(
            LanguagePacks.parsePack(huge) is LanguagePackResult.Failed,
        )
        val longString = LanguagePacks.parsePack(
            packJson(
                strings = "\"settings_section_language\":\"" +
                    "x".repeat(LanguagePacks.MAX_STRING_CHARS + 1) + "\"",
            ),
        )
        assertTrue(longString is LanguagePackResult.Failed)
    }

    @Test
    fun `index parsing and pinned file rule`() {
        val bytes = packJson().toByteArray()
        val sha = LanguagePacks.sha256Hex(bytes)
        val index = """
            {"languages":[{"code":"ru","nativeName":"Русский",
             "englishName":"Russian","rtl":false,"version":1,
             "completeness":1,"file":"ru.json","sha256":"$sha"}]}
        """.trimIndent()
        val parsed = LanguagePacks.parseIndex(index)
        val entries = (parsed as LanguagePackResult.Ok).value
        assertEquals(1, entries.size)
        assertEquals(
            LanguagePacks.BASE_URL + "ru.json",
            LanguagePacks.packUrl(entries[0]),
        )
        // Traversal / other-host files refuse.
        assertNull(
            LanguagePacks.packUrl(
                entries[0].copy(file = "../ru.json"),
            ),
        )
        assertNull(
            LanguagePacks.packUrl(
                entries[0].copy(file = "https://evil.example/ru.json"),
            ),
        )
        assertNull(
            LanguagePacks.packUrl(entries[0].copy(file = "de.json")),
        )
        // Empty index is valid (no packs published yet).
        val empty = LanguagePacks.parseIndex("""{"languages":[]}""")
        assertEquals(
            emptyList<LanguageIndexEntry>(),
            (empty as LanguagePackResult.Ok).value,
        )
    }

    @Test
    fun `hash mismatch rejects and keeps working pack`() {
        val store = LanguagePackStore(temp.newFolder("packs"))
        val good = packJson().toByteArray()
        val installed = store.install(entry(good), good)
        assertTrue(installed is LanguagePackResult.Ok)
        // Corrupt update: same entry hash, different bytes.
        val corrupt = packJson(version = 2).toByteArray()
        val rejected = store.install(entry(good, version = 2), corrupt)
        assertEquals(
            LanguagePackError.HashMismatch,
            (rejected as LanguagePackResult.Failed).error,
        )
        // Atomicity: the working v1 pack is untouched.
        assertEquals(1, store.load("ru")?.meta?.version)
        // Delete works.
        assertTrue(store.delete("ru"))
        assertNull(store.load("ru"))
    }

    @Test
    fun `downloader refuses non-pinned and maps failures`() = runBlocking {
        val store = LanguagePackStore(temp.newFolder("packs2"))
        val good = packJson().toByteArray()
        val seenUrls = mutableListOf<String>()
        val downloader = LanguagePackDownloader(store) { url, _ ->
            seenUrls += url
            if (url.endsWith("index.json")) {
                """{"languages":[]}""".toByteArray()
            } else {
                good
            }
        }
        val index = downloader.fetchIndex()
        assertTrue(index is LanguagePackResult.Ok)
        val installed = downloader.downloadAndInstall(entry(good))
        assertTrue(installed is LanguagePackResult.Ok)
        assertTrue(
            seenUrls.all { it.startsWith(LanguagePacks.BASE_URL) },
        )
        // Redirect/other-host style entry never reaches the fetcher.
        val evil = entry(good).copy(file = "https://evil.example/ru.json")
        val refused = downloader.downloadAndInstall(evil)
        assertTrue(refused is LanguagePackResult.Failed)
        assertTrue(seenUrls.none { "evil" in it })
        // Offline maps to a typed error, language untouched.
        val offline = LanguagePackDownloader(store) { _, _ ->
            throw IOException("filtered")
        }
        val failed = offline.fetchIndex()
        assertEquals(
            LanguagePackError.Offline,
            (failed as LanguagePackResult.Failed).error,
        )
        // Oversized download maps to TooLarge.
        val huge = LanguagePackDownloader(store) { _, _ ->
            throw LanguagePackHttpException(-2)
        }
        assertEquals(
            LanguagePackError.TooLarge,
            (huge.fetchIndex() as LanguagePackResult.Failed).error,
        )
    }

    @Test
    fun `first run prompt decision matrix`() {
        fun decide(
            system: String,
            choseBuiltIn: Boolean = false,
            activePack: String = "",
            installed: Set<String> = emptySet(),
            dismissed: Set<String> = emptySet(),
        ) = languagePromptDecision(
            system, choseBuiltIn, activePack, installed, dismissed,
        )
        // fa/en devices: no prompt, current behaviour.
        assertEquals(LanguagePromptDecision.NONE, decide("fa"))
        assertEquals(LanguagePromptDecision.NONE, decide("en"))
        // Russian device, nothing installed: prompt.
        assertEquals(LanguagePromptDecision.PROMPT, decide("ru"))
        // Installed pack applies without asking.
        assertEquals(
            LanguagePromptDecision.APPLY_INSTALLED,
            decide("ru", installed = setOf("ru")),
        )
        // Dismissed for ru: silent; system switches to de: prompt.
        assertEquals(
            LanguagePromptDecision.NONE,
            decide("ru", dismissed = setOf("ru")),
        )
        assertEquals(
            LanguagePromptDecision.PROMPT,
            decide("de", dismissed = setOf("ru")),
        )
        // User already chose in settings: respected over system.
        assertEquals(
            LanguagePromptDecision.NONE,
            decide("ru", choseBuiltIn = true),
        )
        assertEquals(
            LanguagePromptDecision.NONE,
            decide("ru", activePack = "de"),
        )
    }

    @Test
    fun `rtl flag survives parse`() {
        val result = LanguagePacks.parsePack(
            packJson(code = "ar", rtl = true), "ar",
        )
        val pack = (result as LanguagePackResult.Ok).value
        assertTrue(pack.meta.rtl)
    }

    @Test
    fun `store rejects path traversal codes`() {
        val store = LanguagePackStore(temp.newFolder("packs3"))
        assertNull(store.load("../secret"))
        assertEquals(false, store.delete("../../etc/passwd"))
        assertTrue(store.installedCodes().isEmpty())
        // A stray non-pack file is ignored, not loaded.
        File(temp.root, "packs3/notes.txt").writeText("hi")
        assertTrue(store.installedCodes().isEmpty())
    }

    @Test
    fun `seeded packs validate with hash and completeness math`() {
        // The packs shipped in translations/ must pass the same
        // validator the app runs, with index hashes matching.
        val dir = listOf(
            File("../../translations"),
            File("translations"),
            File("../translations"),
        ).firstOrNull { File(it, "index.json").isFile }
            ?: error("translations/ not found from ${File(".").absolutePath}")
        val indexJson = File(dir, "index.json").readText()
        val entries = (LanguagePacks.parseIndex(indexJson)
            as LanguagePackResult.Ok).value
        assertEquals(
            setOf("ar", "de", "es", "fr", "ru", "tr"),
            entries.map { it.code }.toSet(),
        )
        for (entry in entries) {
            val bytes = File(dir, entry.file).readBytes()
            assertEquals(
                entry.code + " hash",
                entry.sha256, LanguagePacks.sha256Hex(bytes),
            )
            val pack = (LanguagePacks.parsePack(
                bytes.decodeToString(), entry.code,
            ) as LanguagePackResult.Ok).value
            assertEquals(entry.code, pack.meta.code)
            assertEquals(entry.rtl, pack.meta.rtl)
            assertEquals(
                entry.code + " completeness",
                entry.completenessPercent, pack.completenessPercent,
            )
            assertTrue(pack.strings.isNotEmpty())
        }
        // Arabic is the RTL seed.
        assertTrue(entries.first { it.code == "ar" }.rtl)
    }
}
