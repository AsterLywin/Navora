package io.github.asterlywin.navora.core.media

import io.github.asterlywin.navora.core.json.BoundedJson
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Downloadable language packs (fa + en stay built-in). A pack is
 * untrusted external data injected into the app's UI, so it is
 * treated strictly:
 *
 * - Only ever fetched from the pinned official source
 *   ([LanguagePacks.BASE_URL], HTTPS, no redirects to other hosts).
 * - The index carries a SHA-256 per pack; the hash is verified
 *   before install. Honest limit: hash and index come from the
 *   same repository, so this proves the download was not corrupted
 *   or swapped in transit — it is NOT a signature and does not
 *   protect against a compromised repository.
 * - Strict schema: exact structure, known keys only (unknown keys
 *   reject the pack), string values only, per-string and total
 *   size caps, placeholder set per key must match the English
 *   source. Duplicate JSON keys are rejected by [BoundedJson].
 * - Text only: values are never interpreted as markup/code, and
 *   control + bidi-override characters are stripped so a pack
 *   cannot spoof UI text direction.
 * - Atomic install: download to a temp file, validate fully, then
 *   rename into place. A corrupt update never replaces a working
 *   pack. Storage is app-private only.
 * - Explicit tap only; nothing here runs on its own.
 */
data class LanguagePackMeta(
    val code: String,
    val nativeName: String,
    val englishName: String,
    val rtl: Boolean,
    val version: Int,
)

data class LanguagePack(
    val meta: LanguagePackMeta,
    val strings: Map<String, String>,
    val plurals: Map<String, Map<String, String>>,
) {
    /** Honest completeness: translated keys / total known keys. */
    val completenessPercent: Int
        get() {
            val total = EnStrings.strings.size + EnStrings.plurals.size
            if (total == 0) return 100
            val have = strings.size + plurals.size
            return (have * 100 / total).coerceIn(0, 100)
        }

    /** Pack value or English fallback; never blank, never crashes. */
    fun string(key: String): String? =
        strings[key]?.takeIf { it.isNotBlank() } ?: EnStrings.strings[key]

    fun plural(key: String, quantity: String): String? =
        plurals[key]?.get(quantity)?.takeIf { it.isNotBlank() }
            ?: plurals[key]?.get("other")?.takeIf { it.isNotBlank() }
            ?: EnStrings.plurals[key]?.get(quantity)
            ?: EnStrings.plurals[key]?.get("other")
}

/** One entry of translations/index.json. */
data class LanguageIndexEntry(
    val code: String,
    val nativeName: String,
    val englishName: String,
    val rtl: Boolean,
    val version: Int,
    val completenessPercent: Int,
    val file: String,
    val sha256: String,
)

sealed interface LanguagePackError {
    data object Offline : LanguagePackError
    data object Server : LanguagePackError
    data object HashMismatch : LanguagePackError
    data object TooLarge : LanguagePackError
    data class Invalid(val reason: String) : LanguagePackError
}

sealed interface LanguagePackResult<out T> {
    data class Ok<T>(val value: T) : LanguagePackResult<T>
    data class Failed(val error: LanguagePackError) :
        LanguagePackResult<Nothing>
}

object LanguagePacks {

    /** Pinned official source; the only host ever contacted. */
    const val BASE_URL =
        "https://raw.githubusercontent.com/AsterLywin/Navora/main/translations/"
    const val INDEX_URL = BASE_URL + "index.json"

    /** Hard caps: a full pack is ~80KB of JSON today. */
    const val MAX_PACK_BYTES = 2_000_000
    const val MAX_INDEX_BYTES = 256_000
    const val MAX_STRING_CHARS = 2_000
    const val MAX_NAME_CHARS = 80

    private val CODE_PATTERN = Regex("[a-z]{2,3}(-[A-Za-z]{2,4})?")
    private val FILE_PATTERN = Regex("[a-z]{2,3}(-[A-Za-z]{2,4})?\\.json")
    private val SHA_PATTERN = Regex("[0-9a-f]{64}")
    private val PLACEHOLDER = Regex("%(\\d+)\\$[a-zA-Z]|%%")

    fun isValidCode(code: String): Boolean = CODE_PATTERN.matches(code)

    /**
     * URL for an index entry's file, or null when the entry tries
     * to point anywhere but a plain `<code>.json` under [BASE_URL]
     * (path traversal, absolute URLs, other hosts all refuse).
     */
    fun packUrl(entry: LanguageIndexEntry): String? {
        if (!FILE_PATTERN.matches(entry.file)) return null
        if (entry.file != entry.code + ".json") return null
        return BASE_URL + entry.file
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /** Placeholder signature, e.g. ["%1$s", "%2$d"]; %% is literal. */
    fun placeholders(text: String): List<String> =
        PLACEHOLDER.findAll(text).map { it.value }
            .filter { it != "%%" }.sorted().toList()

    /**
     * Strip characters that must never come from a pack: C0/C1
     * controls (except newline/tab), bidi overrides/isolates
     * (U+202A-202E, U+2066-2069) and other direction marks that
     * spoof UI, and cap zero-width runs. The result is plain text
     * rendered as-is; markup in a pack shows literally.
     */
    fun sanitize(text: String): String {
        val out = StringBuilder(text.length)
        var zeroWidthRun = 0
        for (ch in text) {
            val code = ch.code
            val banned = when {
                code < 0x20 && ch != '\n' && ch != '\t' -> true
                code in 0x7F..0x9F -> true
                code in 0x202A..0x202E -> true
                code in 0x2066..0x2069 -> true
                code == 0x200E || code == 0x200F -> true
                code == 0xFEFF -> true
                else -> false
            }
            if (banned) continue
            if (code == 0x200B || code == 0x2060) {
                if (++zeroWidthRun > 2) continue
            } else {
                zeroWidthRun = 0
            }
            out.append(ch)
        }
        return out.toString()
    }

    /** Parse + strictly validate translations/index.json. */
    fun parseIndex(json: String): LanguagePackResult<List<LanguageIndexEntry>> {
        if (json.length > MAX_INDEX_BYTES) {
            return LanguagePackResult.Failed(LanguagePackError.TooLarge)
        }
        val root = parseObject(json)
            ?: return invalid("index is not a JSON object")
        if (root.keys != setOf("languages")) {
            return invalid("index must contain only 'languages'")
        }
        val list = root["languages"] as? List<*>
            ?: return invalid("index.languages must be a list")
        if (list.size > 200) return invalid("too many languages")
        val entries = mutableListOf<LanguageIndexEntry>()
        for (item in list) {
            val map = item as? Map<*, *>
                ?: return invalid("language entry must be an object")
            val expected = setOf(
                "code", "nativeName", "englishName", "rtl", "version",
                "completeness", "file", "sha256",
            )
            if (map.keys != expected) {
                return invalid("language entry has wrong fields")
            }
            val code = map["code"] as? String
                ?: return invalid("code must be a string")
            if (!isValidCode(code)) return invalid("bad language code")
            val nativeName = cleanName(map["nativeName"])
                ?: return invalid("bad nativeName")
            val englishName = cleanName(map["englishName"])
                ?: return invalid("bad englishName")
            val rtl = map["rtl"] as? Boolean
                ?: return invalid("rtl must be a boolean")
            val version = (map["version"] as? Number)?.toInt()
                ?.takeIf { it in 1..1_000_000 }
                ?: return invalid("bad version")
            val completeness = (map["completeness"] as? Number)?.toInt()
                ?.takeIf { it in 0..100 }
                ?: return invalid("bad completeness")
            val file = map["file"] as? String
                ?: return invalid("file must be a string")
            val sha = map["sha256"] as? String
                ?: return invalid("sha256 must be a string")
            if (!SHA_PATTERN.matches(sha)) return invalid("bad sha256")
            val entry = LanguageIndexEntry(
                code, nativeName, englishName, rtl, version,
                completeness, file, sha,
            )
            if (packUrl(entry) == null) {
                return invalid("file must be <code>.json")
            }
            entries += entry
        }
        if (entries.distinctBy { it.code }.size != entries.size) {
            return invalid("duplicate language codes")
        }
        return LanguagePackResult.Ok(entries)
    }

    /**
     * Parse + strictly validate one pack. Unknown keys reject the
     * whole pack (a pack built for a newer app version must not
     * half-apply); placeholder mismatches reject too, so a broken
     * translation can never crash String.format at runtime.
     */
    fun parsePack(
        json: String,
        expectedCode: String? = null,
    ): LanguagePackResult<LanguagePack> {
        if (json.length > MAX_PACK_BYTES) {
            return LanguagePackResult.Failed(LanguagePackError.TooLarge)
        }
        val root = parseObject(json)
            ?: return invalid("pack is not a JSON object")
        if (!root.keys.all { it in setOf("meta", "strings", "plurals") } ||
            "meta" !in root || "strings" !in root
        ) {
            return invalid("pack must contain meta + strings (+plurals)")
        }
        val metaMap = root["meta"] as? Map<*, *>
            ?: return invalid("meta must be an object")
        if (metaMap.keys != setOf(
                "code", "nativeName", "englishName", "rtl", "version",
            )
        ) {
            return invalid("meta has wrong fields")
        }
        val code = metaMap["code"] as? String
            ?: return invalid("meta.code must be a string")
        if (!isValidCode(code)) return invalid("bad meta.code")
        if (expectedCode != null && code != expectedCode) {
            return invalid("pack code does not match index")
        }
        val meta = LanguagePackMeta(
            code = code,
            nativeName = cleanName(metaMap["nativeName"])
                ?: return invalid("bad meta.nativeName"),
            englishName = cleanName(metaMap["englishName"])
                ?: return invalid("bad meta.englishName"),
            rtl = metaMap["rtl"] as? Boolean
                ?: return invalid("meta.rtl must be a boolean"),
            version = (metaMap["version"] as? Number)?.toInt()
                ?.takeIf { it in 1..1_000_000 }
                ?: return invalid("bad meta.version"),
        )
        val stringsMap = root["strings"] as? Map<*, *>
            ?: return invalid("strings must be an object")
        if (stringsMap.size > EnStrings.strings.size) {
            return invalid("more strings than known keys")
        }
        val strings = mutableMapOf<String, String>()
        for ((key, value) in stringsMap) {
            val name = key as? String ?: return invalid("non-string key")
            val source = EnStrings.strings[name]
                ?: return invalid("unknown key: $name")
            val text = value as? String
                ?: return invalid("value for $name must be a string")
            validateText(name, text, source)?.let { return it }
            strings[name] = sanitize(text)
        }
        val plurals = mutableMapOf<String, Map<String, String>>()
        val pluralsMap = root["plurals"] as? Map<*, *>
        if (root.containsKey("plurals") && pluralsMap == null) {
            return invalid("plurals must be an object")
        }
        for ((key, value) in pluralsMap.orEmpty()) {
            val name = key as? String ?: return invalid("non-string key")
            val sourceForms = EnStrings.plurals[name]
                ?: return invalid("unknown plurals key: $name")
            val forms = value as? Map<*, *>
                ?: return invalid("plurals.$name must be an object")
            val cleaned = mutableMapOf<String, String>()
            for ((quantity, formValue) in forms) {
                val q = quantity as? String
                    ?: return invalid("non-string quantity")
                if (q !in QUANTITIES) return invalid("bad quantity: $q")
                val text = formValue as? String
                    ?: return invalid("plural form must be a string")
                val source = sourceForms[q] ?: sourceForms["other"]
                    ?: return invalid("no source form for $name/$q")
                validateText("$name/$q", text, source)?.let { return it }
                cleaned[q] = sanitize(text)
            }
            if (cleaned.isNotEmpty()) plurals[name] = cleaned
        }
        return LanguagePackResult.Ok(LanguagePack(meta, strings, plurals))
    }

    private val QUANTITIES =
        setOf("zero", "one", "two", "few", "many", "other")

    private fun validateText(
        name: String,
        text: String,
        source: String,
    ): LanguagePackResult.Failed? {
        if (text.length > MAX_STRING_CHARS) {
            return invalid("string too long: $name")
        }
        if (placeholders(text) != placeholders(source)) {
            return invalid("placeholder mismatch: $name")
        }
        return null
    }

    private fun cleanName(value: Any?): String? {
        val text = value as? String ?: return null
        val cleaned = sanitize(text).trim()
        return cleaned.takeIf {
            it.isNotEmpty() && it.length <= MAX_NAME_CHARS
        }
    }

    private fun parseObject(json: String): Map<*, *>? =
        when (val parsed = BoundedJson.parse(json, MAX_PACK_BYTES)) {
            is BoundedJson.Result.Ok -> parsed.value as? Map<*, *>
            else -> null
        }

    private fun invalid(reason: String): LanguagePackResult.Failed =
        LanguagePackResult.Failed(LanguagePackError.Invalid(reason))
}

/** What first launch should do about the system language. */
enum class LanguagePromptDecision {
    /** fa/en device, or user already chose: current behaviour. */
    NONE,

    /** Pack for the system language installed: apply, don't ask. */
    APPLY_INSTALLED,

    /** Offer: download the system language or continue in English. */
    PROMPT,
}

/**
 * First-run language decision. Prompting never touches the
 * network by itself: the dialog explains, and only tapping
 * Download fetches the index (then the pack, if it exists).
 * Dismissal is remembered per language code, so a changed system
 * language prompts again while the same one never nags.
 */
fun languagePromptDecision(
    systemLanguageCode: String,
    userChoseBuiltIn: Boolean,
    activePackCode: String,
    installedCodes: Set<String>,
    dismissedCodes: Set<String>,
): LanguagePromptDecision {
    val code = systemLanguageCode.lowercase()
    if (code == "fa" || code == "en" || !LanguagePacks.isValidCode(code)) {
        return LanguagePromptDecision.NONE
    }
    if (userChoseBuiltIn || activePackCode.isNotBlank()) {
        return LanguagePromptDecision.NONE
    }
    if (code in installedCodes) {
        return LanguagePromptDecision.APPLY_INSTALLED
    }
    if (code in dismissedCodes) return LanguagePromptDecision.NONE
    return LanguagePromptDecision.PROMPT
}

/**
 * App-private pack storage with atomic install. [dir] must be
 * inside the app's private files directory.
 */
class LanguagePackStore(private val dir: File) {

    init {
        dir.mkdirs()
    }

    private fun packFile(code: String): File? =
        if (LanguagePacks.isValidCode(code)) File(dir, "$code.json")
        else null

    fun installedCodes(): List<String> =
        dir.listFiles().orEmpty()
            .map { it.name }
            .filter { it.endsWith(".json") }
            .map { it.removeSuffix(".json") }
            .filter { LanguagePacks.isValidCode(it) }
            .sorted()

    /** Load + validate an installed pack; corrupt file = null. */
    fun load(code: String): LanguagePack? {
        val file = packFile(code) ?: return null
        if (!file.isFile || file.length() > LanguagePacks.MAX_PACK_BYTES) {
            return null
        }
        val json = runCatching { file.readText(Charsets.UTF_8) }
            .getOrNull() ?: return null
        return when (val result = LanguagePacks.parsePack(json, code)) {
            is LanguagePackResult.Ok -> result.value
            is LanguagePackResult.Failed -> null
        }
    }

    /**
     * Validate [bytes] against the index entry (hash first, then
     * schema) and install atomically: temp file in the same
     * directory, fsync-free rename over the old pack. Any failure
     * leaves the previously installed pack untouched.
     */
    fun install(
        entry: LanguageIndexEntry,
        bytes: ByteArray,
    ): LanguagePackResult<LanguagePack> {
        if (bytes.size > LanguagePacks.MAX_PACK_BYTES) {
            return LanguagePackResult.Failed(LanguagePackError.TooLarge)
        }
        if (LanguagePacks.sha256Hex(bytes) != entry.sha256) {
            return LanguagePackResult.Failed(
                LanguagePackError.HashMismatch,
            )
        }
        val json = bytes.decodeToString()
        val pack = when (val result = LanguagePacks.parsePack(json, entry.code)) {
            is LanguagePackResult.Ok -> result.value
            is LanguagePackResult.Failed -> return result
        }
        if (pack.meta.version != entry.version) {
            return LanguagePackResult.Failed(
                LanguagePackError.Invalid("version does not match index"),
            )
        }
        val target = packFile(entry.code)
            ?: return LanguagePackResult.Failed(
                LanguagePackError.Invalid("bad code"),
            )
        val temp = File(dir, ".tmp-${entry.code}-${System.nanoTime()}")
        return try {
            temp.writeBytes(bytes)
            if (!temp.renameTo(target)) {
                // Same-directory rename should not fail; if it does,
                // the old pack is still in place — report, don't copy.
                temp.delete()
                LanguagePackResult.Failed(LanguagePackError.Server)
            } else {
                LanguagePackResult.Ok(pack)
            }
        } catch (e: IOException) {
            temp.delete()
            LanguagePackResult.Failed(LanguagePackError.Server)
        }
    }

    fun delete(code: String): Boolean =
        packFile(code)?.delete() ?: false
}

/**
 * Pinned-source downloader. [fetcher] is injectable for tests; the
 * real one refuses redirects outright (raw.githubusercontent.com
 * serves the file directly; a redirect means something is wrong)
 * and caps size while streaming.
 */
class LanguagePackDownloader(
    private val store: LanguagePackStore,
    private val fetcher: suspend (url: String, maxBytes: Int) -> ByteArray =
        ::pinnedFetch,
) {
    suspend fun fetchIndex():
        LanguagePackResult<List<LanguageIndexEntry>> {
        val bytes = try {
            fetcher(LanguagePacks.INDEX_URL, LanguagePacks.MAX_INDEX_BYTES)
        } catch (e: CancellationException) {
            throw e
        } catch (e: LanguagePackHttpException) {
            return LanguagePackResult.Failed(
                if (e.statusCode == -2) {
                    LanguagePackError.TooLarge
                } else {
                    LanguagePackError.Server
                },
            )
        } catch (e: IOException) {
            return LanguagePackResult.Failed(LanguagePackError.Offline)
        }
        return LanguagePacks.parseIndex(bytes.decodeToString())
    }

    suspend fun downloadAndInstall(
        entry: LanguageIndexEntry,
    ): LanguagePackResult<LanguagePack> {
        val url = LanguagePacks.packUrl(entry)
            ?: return LanguagePackResult.Failed(
                LanguagePackError.Invalid("file must be <code>.json"),
            )
        val bytes = try {
            fetcher(url, LanguagePacks.MAX_PACK_BYTES)
        } catch (e: CancellationException) {
            throw e
        } catch (e: LanguagePackHttpException) {
            return LanguagePackResult.Failed(
                if (e.statusCode == -2) {
                    LanguagePackError.TooLarge
                } else {
                    LanguagePackError.Server
                },
            )
        } catch (e: IOException) {
            return LanguagePackResult.Failed(LanguagePackError.Offline)
        }
        return withContext(Dispatchers.IO) { store.install(entry, bytes) }
    }
}

class LanguagePackHttpException(val statusCode: Int) :
    Exception("HTTP $statusCode")

/**
 * HTTPS GET from the pinned host only. Redirects are NOT followed:
 * a 3xx is an error, so a pack can never be silently served from
 * another host.
 */
private suspend fun pinnedFetch(url: String, maxBytes: Int): ByteArray =
    withContext(Dispatchers.IO) {
        require(url.startsWith(LanguagePacks.BASE_URL)) {
            "language packs only come from the pinned source"
        }
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw LanguagePackHttpException(code)
            connection.inputStream.use { input ->
                val buffer = ByteArray(64 * 1024)
                val out = java.io.ByteArrayOutputStream()
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    if (out.size() + read > maxBytes) {
                        throw LanguagePackHttpException(-2)
                    }
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }
