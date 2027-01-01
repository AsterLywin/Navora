package io.github.asterlywin.navora.core.media

import io.github.asterlywin.navora.core.json.BoundedJson
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Internet cover lookup (Aster's approval 2027-01-01): explicit tap
 * only, never automatic. MusicBrainz finds the releases a track
 * appears on; Cover Art Archive serves their front covers. The user
 * picks one in the editor and saving embeds it through the normal
 * tag-save path (consent flow, metadata refresh) — this file only
 * searches and downloads, it never writes to the track file.
 */
data class CoverCandidate(
    val releaseTitle: String,
    val releaseYear: Int?,
    /** MusicBrainz search score 0..100 of the recording it came from. */
    val score: Int,
    val thumbnailUrl: String,
    val imageUrl: String,
)

sealed interface CoverSearchResult {
    data class Found(val candidates: List<CoverCandidate>) :
        CoverSearchResult

    data object NoCover : CoverSearchResult
    data object Offline : CoverSearchResult
    data object Failed : CoverSearchResult
}

object CoverArtArchive {

    const val MAX_JSON_BYTES = 1_000_000
    const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
    const val MAX_THUMBNAIL_BYTES = 2 * 1024 * 1024

    /** Releases probed per search; each probe is one HTTPS request. */
    const val MAX_RELEASES = 8
    const val MAX_CANDIDATES = 12

    private val MBID_PATTERN = Regex(
        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-" +
            "[0-9a-fA-F]{4}-[0-9a-fA-F]{12}",
    )

    fun isMbid(value: String?): Boolean =
        value != null && MBID_PATTERN.matches(value)

    fun coverArtUrl(mbid: String): String =
        "https://coverartarchive.org/release/$mbid"

    /**
     * Releases worth probing, best recording first (earliest dated
     * release first inside a recording, matching the tag-suggestion
     * choice), deduplicated by MBID and capped.
     */
    fun releasesToProbe(
        recordings: List<MusicBrainzRecording>,
    ): List<Pair<MusicBrainzRecording, MusicBrainzRelease>> {
        val seen = mutableSetOf<String>()
        val out = mutableListOf<Pair<MusicBrainzRecording, MusicBrainzRelease>>()
        for (recording in recordings.sortedByDescending { it.score }) {
            val releases = recording.releases
                .sortedWith(compareBy(nullsLast()) { it.year })
            for (release in releases) {
                val mbid = release.mbid ?: continue
                if (!seen.add(mbid)) continue
                out += recording to release
                if (out.size >= MAX_RELEASES) return out
            }
        }
        return out
    }

    /**
     * Parse a Cover Art Archive release response, keeping front
     * covers only. Null on malformed JSON; empty when the release
     * has no usable front image. Only HTTPS URLs on the archive's
     * own hosts are accepted.
     */
    fun parseCoverArt(
        json: String,
        releaseTitle: String,
        releaseYear: Int?,
        score: Int,
    ): List<CoverCandidate>? {
        val root = when (val parsed = BoundedJson.parse(json, 2_000_000)) {
            is BoundedJson.Result.Ok -> parsed.value as? Map<*, *>
                ?: return null
            else -> return null
        }
        val images = root["images"] as? List<*> ?: return null
        return images.mapNotNull { entry ->
            val image = entry as? Map<*, *> ?: return@mapNotNull null
            val types = (image["types"] as? List<*>)
                ?.mapNotNull { it as? String }.orEmpty()
            val isFront = image["front"] == true ||
                types.any { it.equals("Front", ignoreCase = true) }
            if (!isFront) return@mapNotNull null
            val full = (image["image"] as? String)
                ?.takeIf { isAllowedUrl(it) } ?: return@mapNotNull null
            val thumbs = image["thumbnails"] as? Map<*, *>
            val thumbnail = listOf("500", "250", "small", "large", "1200")
                .firstNotNullOfOrNull { key ->
                    (thumbs?.get(key) as? String)
                        ?.takeIf { isAllowedUrl(it) }
                } ?: full
            CoverCandidate(releaseTitle, releaseYear, score, thumbnail, full)
        }
    }

    /** HTTPS on coverartarchive.org / archive.org (incl. subdomains). */
    fun isAllowedUrl(url: String): Boolean {
        val parsed = runCatching { URL(url) }.getOrNull() ?: return false
        if (parsed.protocol != "https") return false
        val host = parsed.host.lowercase()
        return host == "coverartarchive.org" ||
            host.endsWith(".coverartarchive.org") ||
            host == "archive.org" ||
            host.endsWith(".archive.org")
    }

    /** Image MIME from magic bytes; null for anything else. */
    fun sniffImageMime(bytes: ByteArray): String? {
        if (bytes.size < 4) return null
        val b = { i: Int -> bytes[i].toInt() and 0xFF }
        return when {
            b(0) == 0xFF && b(1) == 0xD8 && b(2) == 0xFF -> "image/jpeg"
            b(0) == 0x89 && b(1) == 0x50 && b(2) == 0x4E && b(3) == 0x47 ->
                "image/png"
            bytes.size >= 12 &&
                bytes.decodeToString(0, 4) == "RIFF" &&
                bytes.decodeToString(8, 12) == "WEBP" -> "image/webp"
            bytes.decodeToString(0, 3) == "GIF" -> "image/gif"
            else -> null
        }
    }
}

class CoverArtHttpException(val statusCode: Int) :
    Exception("HTTP $statusCode")

/**
 * Cover Art Archive client. Fetchers are injectable so tests run on
 * recorded fixtures with no network.
 */
class CoverArtClient(
    private val appVersion: String,
    private val jsonFetcher: suspend (url: String, userAgent: String) -> String =
        { url, ua ->
            defaultFetch(url, ua, CoverArtArchive.MAX_JSON_BYTES)
                .decodeToString()
        },
    private val bytesFetcher: suspend (
        url: String,
        userAgent: String,
        maxBytes: Int,
    ) -> ByteArray = ::defaultFetch,
) {
    private val userAgent =
        "Navora/$appVersion (https://github.com/AsterLywin/Navora)"

    /**
     * Probe the releases of [recordings] for front covers. A release
     * with no art (404) is skipped, not an error; the search only
     * fails when every probe failed for a real reason.
     */
    suspend fun search(
        recordings: List<MusicBrainzRecording>,
    ): CoverSearchResult {
        val probes = CoverArtArchive.releasesToProbe(recordings)
        if (probes.isEmpty()) return CoverSearchResult.NoCover
        val candidates = mutableListOf<CoverCandidate>()
        var failures = 0
        var offline = false
        for ((recording, release) in probes) {
            val mbid = release.mbid ?: continue
            try {
                val body = jsonFetcher(
                    CoverArtArchive.coverArtUrl(mbid),
                    userAgent,
                )
                val found = CoverArtArchive.parseCoverArt(
                    body, release.title, release.year, recording.score,
                )
                if (found == null) failures++ else candidates += found
            } catch (e: CancellationException) {
                throw e
            } catch (e: CoverArtHttpException) {
                // 404 = this release simply has no cover art.
                if (e.statusCode != 404) failures++
            } catch (e: IOException) {
                failures++
                offline = true
            }
            if (candidates.size >= CoverArtArchive.MAX_CANDIDATES) break
        }
        return when {
            candidates.isNotEmpty() -> CoverSearchResult.Found(
                candidates
                    .distinctBy { it.imageUrl }
                    .take(CoverArtArchive.MAX_CANDIDATES),
            )
            failures > 0 && offline -> CoverSearchResult.Offline
            failures > 0 -> CoverSearchResult.Failed
            else -> CoverSearchResult.NoCover
        }
    }

    /** Thumbnail bytes for the picker, or null. Sniffed like covers. */
    suspend fun downloadThumbnail(candidate: CoverCandidate): ByteArray? =
        download(candidate.thumbnailUrl, CoverArtArchive.MAX_THUMBNAIL_BYTES)
            ?.first

    /**
     * Full cover bytes + sniffed MIME for embedding, or null when the
     * download failed, exceeded the cap, or is not a real image.
     */
    suspend fun downloadCover(
        candidate: CoverCandidate,
    ): Pair<ByteArray, String>? =
        download(candidate.imageUrl, CoverArtArchive.MAX_IMAGE_BYTES)

    private suspend fun download(
        url: String,
        maxBytes: Int,
    ): Pair<ByteArray, String>? {
        if (!CoverArtArchive.isAllowedUrl(url)) return null
        val bytes = try {
            bytesFetcher(url, userAgent, maxBytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
        if (bytes.isEmpty() || bytes.size > maxBytes) return null
        val mime = CoverArtArchive.sniffImageMime(bytes) ?: return null
        return bytes to mime
    }
}

private suspend fun defaultFetch(
    url: String,
    userAgent: String,
    maxBytes: Int,
): ByteArray = withContext(Dispatchers.IO) {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.apply {
        connectTimeout = 10_000
        readTimeout = 15_000
        setRequestProperty("User-Agent", userAgent)
        setRequestProperty("Accept", "application/json, image/*")
    }
    try {
        val code = connection.responseCode
        if (code !in 200..299) throw CoverArtHttpException(code)
        // Redirects may land on archive.org; never accept a final
        // URL outside the allowed HTTPS hosts.
        if (!CoverArtArchive.isAllowedUrl(connection.url.toString())) {
            throw CoverArtHttpException(-3)
        }
        connection.inputStream.use { input ->
            val buffer = ByteArray(64 * 1024)
            val out = ByteArrayOutputStream()
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                if (out.size() + read > maxBytes) {
                    throw CoverArtHttpException(-2)
                }
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    } finally {
        connection.disconnect()
    }
}
