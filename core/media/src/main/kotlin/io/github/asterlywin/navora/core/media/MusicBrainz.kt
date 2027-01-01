package io.github.asterlywin.navora.core.media

import io.github.asterlywin.navora.core.json.BoundedJson
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * MusicBrainz lookup for EMPTY tag fields (Aster's choice: «جستجوی
 * آنلاین»). Explicit tap only — never during scans or browsing.
 * Suggestions are offered per empty field, never overwrite a filled
 * field, and only reach the file through the normal tag-save path
 * (consent flow, playing-track guard, metadata refresh) after the
 * user accepts them. Dismissing writes nothing.
 *
 * MusicBrainz asks clients to identify themselves with a meaningful
 * User-Agent and to stay at or below one request per second; both
 * are honored here (the client paces requests process-wide).
 */
enum class TagField {
    ALBUM, ALBUM_ARTIST, GENRE, YEAR, TRACK_NUMBER, DISC_NUMBER,
}

/** One suggested value for one empty field, with its source context. */
data class TagSuggestion(
    val field: TagField,
    val value: String,
    /** Release the value came from, shown as confidence context. */
    val sourceRelease: String,
    val sourceYear: Int?,
    /** MusicBrainz search score 0..100 of the recording it came from. */
    val score: Int,
)

/** A recording match with the releases it appears on. */
data class MusicBrainzRecording(
    val title: String,
    val artist: String,
    val score: Int,
    val genre: String?,
    val releases: List<MusicBrainzRelease>,
)

data class MusicBrainzRelease(
    val title: String,
    /** Release MBID, for Cover Art Archive lookup; null if absent. */
    val mbid: String? = null,
    val artist: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
)

sealed interface MusicBrainzResult {
    data class Found(val recordings: List<MusicBrainzRecording>) :
        MusicBrainzResult

    data object NoMatch : MusicBrainzResult
    data object Offline : MusicBrainzResult
    data object RateLimited : MusicBrainzResult
    data object ServerError : MusicBrainzResult
    data object BadResponse : MusicBrainzResult
}

object MusicBrainz {

    const val MAX_RESPONSE_BYTES = 1_000_000

    /** Lucene-escaped recording+artist search URL. */
    fun searchUrl(title: String, artist: String): String {
        val query = "recording:\"${escapeLucene(title.trim())}\" AND " +
            "artist:\"${escapeLucene(artist.trim())}\""
        return "https://musicbrainz.org/ws/2/recording/?query=" +
            URLEncoder.encode(query, "UTF-8") +
            "&fmt=json&limit=10"
    }

    private fun escapeLucene(value: String): String = buildString {
        for (ch in value) {
            if (ch in "+-!(){}[]^\"~*?:\\/") append('\\')
            append(ch)
        }
    }

    /**
     * Parse a recording-search response. Returns null on malformed
     * JSON (typed BadResponse upstream), empty list on no match.
     * Only fields MusicBrainz actually sent are kept; absent
     * genre/track/disc stay null instead of being invented.
     */
    fun parseSearchResponse(json: String): List<MusicBrainzRecording>? {
        val root = when (val parsed = BoundedJson.parse(json, 2_000_000)) {
            is BoundedJson.Result.Ok -> parsed.value as? Map<*, *>
                ?: return null
            else -> return null
        }
        val recordings = root["recordings"] as? List<*> ?: return null
        return recordings.mapNotNull { entry ->
            val rec = entry as? Map<*, *> ?: return@mapNotNull null
            val title = (rec["title"] as? String)?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val artist = artistCreditName(rec["artist-credit"])
                ?: return@mapNotNull null
            val score = (rec["score"] as? Number)?.toInt() ?: 0
            val genre = (rec["tags"] as? List<*>)
                ?.mapNotNull { it as? Map<*, *> }
                ?.maxByOrNull { (it["count"] as? Number)?.toInt() ?: 0 }
                ?.get("name") as? String
            val releases = (rec["releases"] as? List<*>)
                .orEmpty()
                .mapNotNull { relEntry ->
                    val rel = relEntry as? Map<*, *>
                        ?: return@mapNotNull null
                    val relTitle = (rel["title"] as? String)
                        ?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    val media = (rel["media"] as? List<*>)
                        ?.firstOrNull() as? Map<*, *>
                    val track = (media?.get("track") as? List<*>)
                        ?.firstOrNull() as? Map<*, *>
                    MusicBrainzRelease(
                        title = relTitle,
                        mbid = (rel["id"] as? String)
                            ?.takeIf { CoverArtArchive.isMbid(it) },
                        artist = artistCreditName(rel["artist-credit"]),
                        year = (rel["date"] as? String)
                            ?.take(4)?.toIntOrNull()
                            ?.takeIf { it in 1000..9999 },
                        trackNumber = (track?.get("number") as? String)
                            ?.filter { it.isDigit() }?.toIntOrNull()
                            ?: (track?.get("position") as? Number)?.toInt(),
                        discNumber = (media?.get("position") as? Number)
                            ?.toInt(),
                    )
                }
            MusicBrainzRecording(title, artist, score, genre, releases)
        }.sortedByDescending { it.score }
    }

    private fun artistCreditName(credit: Any?): String? {
        val parts = (credit as? List<*>).orEmpty()
            .mapNotNull { entry ->
                val map = entry as? Map<*, *> ?: return@mapNotNull null
                val name = (map["name"] as? String)
                    ?: ((map["artist"] as? Map<*, *>)?.get("name") as? String)
                val join = (map["joinphrase"] as? String).orEmpty()
                name?.let { it + join }
            }
        return parts.joinToString("").trim().takeIf { it.isNotBlank() }
    }

    /**
     * Suggestions for [emptyFields] only, from the best-scoring
     * recording's earliest dated release (original release beats a
     * later reissue for year/track context). A field with no data
     * in the match gets no suggestion — nothing is invented.
     */
    fun suggestions(
        emptyFields: Set<TagField>,
        recordings: List<MusicBrainzRecording>,
    ): List<TagSuggestion> {
        val best = recordings.maxByOrNull { it.score } ?: return emptyList()
        val release = best.releases
            .sortedWith(compareBy(nullsLast()) { it.year })
            .firstOrNull()
        val out = mutableListOf<TagSuggestion>()
        fun offer(field: TagField, value: String?) {
            if (field in emptyFields && !value.isNullOrBlank()) {
                out += TagSuggestion(
                    field = field,
                    value = value.trim(),
                    sourceRelease = release?.title ?: best.title,
                    sourceYear = release?.year,
                    score = best.score,
                )
            }
        }
        offer(TagField.ALBUM, release?.title)
        offer(TagField.ALBUM_ARTIST, release?.artist ?: best.artist)
        offer(TagField.GENRE, best.genre)
        offer(TagField.YEAR, release?.year?.toString())
        offer(TagField.TRACK_NUMBER, release?.trackNumber?.toString())
        offer(TagField.DISC_NUMBER, release?.discNumber?.toString())
        return out
    }

    /**
     * Alternative album values when the match is ambiguous: other
     * releases of the best recording, plus near-tied recordings
     * (within 5 score points) with a different album. Empty when
     * the best match stands alone.
     */
    fun alternativeAlbums(
        recordings: List<MusicBrainzRecording>,
    ): List<TagSuggestion> {
        val best = recordings.maxByOrNull { it.score } ?: return emptyList()
        val chosen = suggestions(setOf(TagField.ALBUM), recordings)
            .firstOrNull()?.value
        val seen = mutableSetOf<String>()
        val out = mutableListOf<TagSuggestion>()
        fun consider(rec: MusicBrainzRecording, rel: MusicBrainzRelease) {
            if (rel.title == chosen || !seen.add(rel.title)) return
            out += TagSuggestion(
                TagField.ALBUM, rel.title, rel.title, rel.year, rec.score,
            )
        }
        best.releases.forEach { consider(best, it) }
        recordings
            .filter { it !== best && best.score - it.score <= 5 }
            .forEach { rec -> rec.releases.forEach { consider(rec, it) } }
        // Only surface alternatives when there is a real choice to
        // make: a lone reissue of the same album is not ambiguity.
        return if (out.isEmpty()) out else out.take(4)
    }

    /**
     * Apply accepted suggestions to the editor's current values:
     * only the accepted fields change, and a field that is no
     * longer empty is never overwritten.
     */
    fun applyAccepted(
        current: Map<TagField, String>,
        accepted: List<TagSuggestion>,
    ): Map<TagField, String> {
        val out = current.toMutableMap()
        for (suggestion in accepted) {
            if (out[suggestion.field].isNullOrBlank()) {
                out[suggestion.field] = suggestion.value
            }
        }
        return out
    }
}

/**
 * Paced MusicBrainz client. [fetcher] and [clockMs]/[sleeper] are
 * injectable so tests run on recorded fixtures with no network.
 */
class MusicBrainzClient(
    private val appVersion: String,
    private val fetcher: suspend (url: String, userAgent: String) -> String =
        ::defaultFetch,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
) {
    suspend fun search(title: String, artist: String): MusicBrainzResult {
        if (title.isBlank() || artist.isBlank()) {
            return MusicBrainzResult.NoMatch
        }
        val body = try {
            pace()
            fetcher(
                MusicBrainz.searchUrl(title, artist),
                "Navora/$appVersion (https://github.com/AsterLywin/Navora)",
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: MusicBrainzHttpException) {
            return when (e.statusCode) {
                503, 429 -> MusicBrainzResult.RateLimited
                in 500..599 -> MusicBrainzResult.ServerError
                else -> MusicBrainzResult.BadResponse
            }
        } catch (e: IOException) {
            return MusicBrainzResult.Offline
        }
        val recordings = MusicBrainz.parseSearchResponse(body)
            ?: return MusicBrainzResult.BadResponse
        return if (recordings.isEmpty()) {
            MusicBrainzResult.NoMatch
        } else {
            MusicBrainzResult.Found(recordings)
        }
    }

    private suspend fun pace() {
        paceMutex.withLock {
            val wait = lastRequestAtMs + MIN_INTERVAL_MS - clockMs()
            if (wait > 0) sleeper(wait)
            lastRequestAtMs = clockMs()
        }
    }

    companion object {
        /** MusicBrainz rate limit: at most one request per second. */
        const val MIN_INTERVAL_MS = 1_100L
        private val paceMutex = Mutex()
        private var lastRequestAtMs = 0L

        /** Test seam: pacing is process-wide, tests reset it. */
        internal fun resetPacingForTest() {
            lastRequestAtMs = 0L
        }
    }
}

class MusicBrainzHttpException(val statusCode: Int) :
    Exception("HTTP $statusCode")

private suspend fun defaultFetch(url: String, userAgent: String): String =
    withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw MusicBrainzHttpException(code)
            val bytes = connection.inputStream.use { input ->
                val buffer = ByteArray(64 * 1024)
                val out = java.io.ByteArrayOutputStream()
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    if (out.size() + read > MusicBrainz.MAX_RESPONSE_BYTES) {
                        throw MusicBrainzHttpException(-2)
                    }
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
            bytes.decodeToString()
        } finally {
            connection.disconnect()
        }
    }
