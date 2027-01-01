package io.github.asterlywin.navora

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import io.github.asterlywin.navora.core.domain.UpdateChecker
import io.github.asterlywin.navora.core.domain.UpdateRelease
import io.github.asterlywin.navora.core.lyrics.LrclibCodec
import io.github.asterlywin.navora.core.lyrics.LyricsDocument
import io.github.asterlywin.navora.core.lyrics.LyricsMatcher
import io.github.asterlywin.navora.core.lyrics.LyricsQuery
import io.github.asterlywin.navora.core.lyrics.OnlineLyricsCandidate
import io.github.asterlywin.navora.core.lyrics.OnlineLyricsError
import io.github.asterlywin.navora.core.lyrics.OnlineLyricsResult
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.sources.network.javaProxyFor
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import io.github.asterlywin.navora.core.settingsschema.ThemeFileCodec
import io.github.asterlywin.navora.core.settingsschema.ThemeFileResult
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Phase 7 online layer: LRCLIB lyrics, GitHub updates, installed file
 * themes. Internet is opt-in (settings or an explicit tap), every response
 * is size-capped and validated by the pure core parsers, and every failure
 * is a typed result the UI turns into a fa/en message — never a crash.
 */

/** One HTTP GET; injectable so tests use a fake server/fetcher. */
fun interface HttpFetcher {
    /** Returns body text, or throws [HttpException] with the status code. */
    suspend fun get(url: String, maxBytes: Int): String
}

class HttpException(val statusCode: Int, val retryAfterSec: Long? = null) :
    Exception("HTTP $statusCode")

/**
 * Real fetcher: HTTPS only, timeouts, size cap, honest User-Agent.
 * The user's proxy applies (read per request, so changes are live); the
 * User-Agent deliberately stays Navora's own — LRCLIB/GitHub ask clients
 * to identify themselves, unlike radio streams.
 */
class UrlConnectionFetcher(
    private val userAgent: String,
    private val proxyProvider: () -> Pair<ProxyConfig, String?> =
        { ProxyConfig() to null },
) : HttpFetcher {
    override suspend fun get(url: String, maxBytes: Int): String =
        withContext(Dispatchers.IO) {
            require(url.startsWith("https://")) { "HTTPS only" }
            val target = URL(url)
            val (proxyConfig, proxyPassword) = proxyProvider()
            val javaProxy = proxyConfig.javaProxyFor(target.host, proxyPassword)
            val connection = (
                if (javaProxy == null) target.openConnection()
                else target.openConnection(javaProxy)
                ) as HttpURLConnection
            connection.apply {
                connectTimeout = 15_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    val retryAfter = connection.getHeaderField("Retry-After")
                        ?.toLongOrNull()?.coerceIn(1L, 3600L)
                    throw HttpException(code, retryAfter)
                }
                val bytes = connection.inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    val out = java.io.ByteArrayOutputStream()
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        if (out.size() + read > maxBytes) {
                            throw HttpException(-2)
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
}


/**
 * LRCLIB client with a disk cache and polite pacing (at most one request
 * per second, Retry-After honored). Only precise matches are auto-applied;
 * local lyrics/tags are never touched — results live in Navora's cache.
 */
class OnlineLyricsRepository(
    cacheDir: File,
    private val fetcher: HttpFetcher,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val dir = File(cacheDir, "online-lyrics").apply { mkdirs() }
    private val mutex = Mutex()
    private var lastRequestAtMs: Long = 0L
    private var rateLimitedUntilMs: Long = 0L

    suspend fun fetch(track: Track): OnlineLyricsResult {
        val query = LyricsQuery(
            title = track.title,
            artist = track.artistDisplay,
            album = track.album,
            durationMs = track.durationMs,
        )
        readCache(query)?.let { return it }
        return try {
            // Exact lookup first; LRCLIB matches by title/artist/album/duration.
            val exactUrl = buildString {
                append("https://lrclib.net/api/get?")
                append("track_name=").append(encode(query.title))
                append("&artist_name=").append(encode(query.artist))
                if (query.album.isNotBlank()) {
                    append("&album_name=").append(encode(query.album))
                }
                if (query.durationMs > 0) {
                    append("&duration=").append(query.durationMs / 1000)
                }
            }
            val exact = runCatching { pace(); fetcher.get(exactUrl, MAX_RESPONSE_BYTES) }
                .getOrElse { error ->
                    if (error is HttpException && error.statusCode == 404) {
                        null
                    } else {
                        throw error
                    }
                }?.let { LrclibCodec.parseTrack(it) }
            if (exact != null && LyricsMatcher.score(query, exact) >= LyricsMatcher.ACCEPT_SCORE) {
                return found(query, exact)
            }
            // Fall back to search and keep only a precise match; otherwise
            // hand the candidates to the user instead of guessing.
            val searchUrl = "https://lrclib.net/api/search?" +
                "track_name=${encode(query.title)}&artist_name=${encode(query.artist)}"
            pace()
            val candidates = LrclibCodec.parseSearch(fetcher.get(searchUrl, MAX_RESPONSE_BYTES))
                .filter { it.hasLyrics && !it.instrumental }
            val best = LyricsMatcher.bestMatch(query, candidates)
            when {
                best != null -> found(query, best)
                candidates.isNotEmpty() ->
                    OnlineLyricsResult.Choose(candidates.take(MAX_CHOICES))
                else -> OnlineLyricsResult.Failed(OnlineLyricsError.NOT_FOUND)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            Log.w(TAG, "LRCLIB request failed: ${e.statusCode}")
            OnlineLyricsResult.Failed(
                when (e.statusCode) {
                    404 -> OnlineLyricsError.NOT_FOUND
                    429 -> {
                        rateLimitedUntilMs = clockMs() + (e.retryAfterSec ?: 60L) * 1000
                        OnlineLyricsError.RATE_LIMITED
                    }
                    in 500..599 -> OnlineLyricsError.SERVER
                    else -> OnlineLyricsError.BAD_RESPONSE
                },
            )
        } catch (e: Exception) {
            Log.w(TAG, "LRCLIB request failed", e)
            OnlineLyricsResult.Failed(OnlineLyricsError.OFFLINE)
        }
    }

    /** Applies a candidate the user picked by hand; cached like a match. */
    suspend fun accept(track: Track, candidate: OnlineLyricsCandidate): OnlineLyricsResult {
        val query = LyricsQuery(track.title, track.artistDisplay, track.album, track.durationMs)
        return found(query, candidate)
    }

    suspend fun clearCache() {
        withContext(Dispatchers.IO) {
            runCatching { dir.listFiles()?.forEach { it.delete() } }
        }
    }

    private fun found(
        query: LyricsQuery,
        candidate: OnlineLyricsCandidate,
    ): OnlineLyricsResult {
        val document = candidate.document()
            ?: return OnlineLyricsResult.Failed(OnlineLyricsError.NOT_FOUND)
        writeCache(query, candidate)
        return OnlineLyricsResult.Found(document, candidate, fromCache = false)
    }

    /** At most one provider request per second; honors a 429 cooldown. */
    private suspend fun pace() {
        mutex.withLock {
            val now = clockMs()
            if (now < rateLimitedUntilMs) throw HttpException(429)
            val wait = MIN_INTERVAL_MS - (now - lastRequestAtMs)
            if (wait > 0) delay(wait)
            lastRequestAtMs = clockMs()
        }
    }

    private fun cacheFile(query: LyricsQuery): File {
        val key = listOf(
            LyricsMatcher.normalize(query.title),
            LyricsMatcher.normalize(query.artist),
            LyricsMatcher.normalize(query.album),
            (query.durationMs / 1000).toString(),
        ).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.encodeToByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$digest.json")
    }

    private fun readCache(query: LyricsQuery): OnlineLyricsResult.Found? {
        val file = cacheFile(query)
        if (!file.isFile) return null
        // Cache entries expire; lyrics databases improve over time.
        if (clockMs() - file.lastModified() > CACHE_TTL_MS) return null
        val candidate = runCatching {
            if (file.length() > MAX_RESPONSE_BYTES) return null
            LrclibCodec.parseTrack(file.readText())
        }.onFailure {
            Log.w(TAG, "Lyrics cache read failed: " + it.javaClass.simpleName)
        }.getOrNull() ?: return null
        val document = candidate.document() ?: return null
        return OnlineLyricsResult.Found(document, candidate, fromCache = true)
    }

    private fun writeCache(query: LyricsQuery, candidate: OnlineLyricsCandidate) {
        runCatching {
            val json = buildString {
                append("{")
                append("\"id\":${candidate.id},")
                append("\"trackName\":${quote(candidate.trackName)},")
                append("\"artistName\":${quote(candidate.artistName)},")
                append("\"albumName\":${quote(candidate.albumName)},")
                append("\"duration\":${candidate.durationSec},")
                append("\"instrumental\":${candidate.instrumental},")
                append("\"plainLyrics\":${candidate.plainLyrics?.let(::quote) ?: "null"},")
                append("\"syncedLyrics\":${candidate.syncedLyrics?.let(::quote) ?: "null"}")
                append("}")
            }
            val file = cacheFile(query)
            val temp = File(dir, file.name + ".tmp")
            temp.writeText(json)
            if (!temp.renameTo(file)) {
                file.writeText(json)
                temp.delete()
            }
        }.onFailure { Log.w(TAG, "Lyrics cache write failed", it) }
    }

    private fun quote(value: String): String =
        io.github.asterlywin.navora.core.json.BoundedJson.quote(value)

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    companion object {
        private const val TAG = "OnlineLyrics"
        const val MAX_RESPONSE_BYTES: Int = 2 * 1024 * 1024
        const val MIN_INTERVAL_MS: Long = 1_000L
        const val CACHE_TTL_MS: Long = 30L * 24 * 60 * 60 * 1000
        const val MAX_CHOICES: Int = 10
    }
}

enum class UpdateError {
    OFFLINE, SERVER, BAD_RESPONSE, NO_RELEASE, RATE_LIMITED,
    DOWNLOAD_FAILED, DIGEST_MISMATCH, SIGNATURE_MISMATCH, NOT_NEWER,
}

sealed interface UpdateCheckResult {
    data class Available(val release: UpdateRelease) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Failed(val error: UpdateError) : UpdateCheckResult
}

sealed interface UpdateDownloadResult {
    data class Ready(val file: File, val release: UpdateRelease) : UpdateDownloadResult
    data class Failed(val error: UpdateError) : UpdateDownloadResult
}

/**
 * GitHub update flow: check on demand (or at start when the user enabled
 * it), download only on the user's tap, then verify SHA-256 digest (when
 * GitHub provides one), package name, higher versionCode and the exact same
 * signing certificate as the installed app before offering installation.
 * The system installer still asks the user; nothing installs silently.
 */
class UpdateManager(
    private val context: Context,
    private val fetcher: HttpFetcher,
    private val currentVersionName: String,
    private val proxyProvider: () -> Pair<ProxyConfig, String?> =
        { ProxyConfig() to null },
) {
    suspend fun check(): UpdateCheckResult = try {
        val json = fetcher.get(UpdateChecker.LATEST_RELEASE_API, MAX_RELEASE_BYTES)
        val release = UpdateChecker.parseLatestRelease(
            json,
            android.os.Build.SUPPORTED_ABIS.toList(),
        )
            ?: return UpdateCheckResult.Failed(UpdateError.BAD_RESPONSE)
        if (UpdateChecker.isNewer(release, currentVersionName)) {
            UpdateCheckResult.Available(release)
        } else {
            UpdateCheckResult.UpToDate
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        // Status classes the user can act on, never one opaque error:
        // 404 = repo has no release yet (Aster's phone case: Navora
        // has no GitHub Release, so /releases/latest is a 404),
        // 403/429 = GitHub rate limit, 5xx = GitHub down.
        Log.w(TAG, "Update check HTTP ${e.statusCode}")
        UpdateCheckResult.Failed(
            when {
                e.statusCode == 404 -> UpdateError.NO_RELEASE
                e.statusCode == 403 || e.statusCode == 429 ->
                    UpdateError.RATE_LIMITED
                e.statusCode in 500..599 -> UpdateError.SERVER
                else -> UpdateError.BAD_RESPONSE
            },
        )
    } catch (e: Exception) {
        Log.w(TAG, "Update check failed", e)
        UpdateCheckResult.Failed(UpdateError.OFFLINE)
    }

    suspend fun download(release: UpdateRelease): UpdateDownloadResult =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Only the asset name from our own repo, never a path.
            val safeName = release.apkName.substringAfterLast('/').substringAfterLast('\\')
            val target = File(dir, safeName)
            val temp = File(dir, "$safeName.part")
            try {
                val apkTarget = URL(release.apkUrl)
                val (proxyConfig, proxyPassword) = proxyProvider()
                val javaProxy = proxyConfig.javaProxyFor(apkTarget.host, proxyPassword)
                val connection = (
                    if (javaProxy == null) apkTarget.openConnection()
                    else apkTarget.openConnection(javaProxy)
                    ) as HttpURLConnection
                connection.apply {
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", userAgent(context))
                }
                try {
                    if (connection.responseCode !in 200..299) {
                        return@withContext UpdateDownloadResult.Failed(
                            UpdateError.DOWNLOAD_FAILED,
                        )
                    }
                    val digest = MessageDigest.getInstance("SHA-256")
                    var total = 0L
                    connection.inputStream.use { input ->
                        temp.outputStream().use { out ->
                            val buffer = ByteArray(128 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                if (read == 0) continue
                                total += read
                                if (total > MAX_APK_BYTES) {
                                    return@withContext UpdateDownloadResult.Failed(
                                        UpdateError.DOWNLOAD_FAILED,
                                    )
                                }
                                digest.update(buffer, 0, read)
                                out.write(buffer, 0, read)
                            }
                        }
                    }
                    if (release.apkSizeBytes > 0 && total != release.apkSizeBytes) {
                        return@withContext UpdateDownloadResult.Failed(
                            UpdateError.DOWNLOAD_FAILED,
                        )
                    }
                    val expected = release.apkSha256
                    if (expected != null) {
                        val actual = digest.digest().joinToString("") { "%02x".format(it) }
                        if (!actual.equals(expected, ignoreCase = true)) {
                            return@withContext UpdateDownloadResult.Failed(
                                UpdateError.DIGEST_MISMATCH,
                            )
                        }
                    }
                } finally {
                    connection.disconnect()
                }
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                when (val verdict = verifyApk(target)) {
                    null -> UpdateDownloadResult.Ready(target, release)
                    else -> UpdateDownloadResult.Failed(verdict)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Update download failed", e)
                UpdateDownloadResult.Failed(UpdateError.DOWNLOAD_FAILED)
            } finally {
                runCatching { temp.delete() }
            }
        }

    /**
     * Null when the APK may be offered for install: same package, higher
     * versionCode, and signing certificates identical to the installed app.
     */
    internal fun verifyApk(file: File): UpdateError? {
        val pm = context.packageManager
        val archive = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageArchiveInfo(
                    file.absolutePath,
                    PackageManager.PackageInfoFlags.of(
                        PackageManager.GET_SIGNING_CERTIFICATES.toLong(),
                    ),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(
                    file.absolutePath,
                    PackageManager.GET_SIGNING_CERTIFICATES,
                )
            }
        }.onFailure {
            Log.w(
                TAG,
                "Update APK parse failed: " + it.javaClass.simpleName,
            )
        }.getOrNull() ?: return UpdateError.SIGNATURE_MISMATCH
        if (archive.packageName != context.packageName) {
            return UpdateError.SIGNATURE_MISMATCH
        }
        val installed = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(
                        PackageManager.GET_SIGNING_CERTIFICATES.toLong(),
                    ),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES,
                )
            }
        }.onFailure {
            Log.w(
                TAG,
                "Installed package read failed: " +
                    it.javaClass.simpleName,
            )
        }.getOrNull() ?: return UpdateError.SIGNATURE_MISMATCH
        val archiveVersion = if (Build.VERSION.SDK_INT >= 28) {
            archive.longVersionCode
        } else {
            @Suppress("DEPRECATION") archive.versionCode.toLong()
        }
        val installedVersion = if (Build.VERSION.SDK_INT >= 28) {
            installed.longVersionCode
        } else {
            @Suppress("DEPRECATION") installed.versionCode.toLong()
        }
        if (archiveVersion <= installedVersion) return UpdateError.NOT_NEWER
        val archiveCerts = certDigests(archive.signingInfo?.apkContentsSigners)
        val installedCerts = certDigests(installed.signingInfo?.apkContentsSigners)
        if (archiveCerts.isEmpty() || archiveCerts != installedCerts) {
            return UpdateError.SIGNATURE_MISMATCH
        }
        return null
    }

    private fun certDigests(
        signers: Array<android.content.pm.Signature>?,
    ): Set<String> = signers?.map { signature ->
        MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }?.toSet() ?: emptySet()

    /** System installer intent for a verified APK; user confirms there. */
    fun installIntent(file: File): Intent {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            context.packageName + ".fileprovider",
            file,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    companion object {
        private const val TAG = "UpdateManager"
        const val MAX_RELEASE_BYTES: Int = 1024 * 1024
        const val MAX_APK_BYTES: Long = 300L * 1024 * 1024

        fun userAgent(context: Context): String {
            val version = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull() ?: "0"
            return "Navora/$version (https://github.com/AsterLywin/Navora)"
        }
    }
}

/**
 * Installed file themes: one validated JSON file per theme in private
 * storage. Import validates before anything is written; a corrupt stored
 * file is skipped (fallback to the ready theme), never a crash. File names
 * are slugs only — no path traversal from theme names.
 */
class ThemeStore(filesDir: File) {
    private val dir = File(filesDir, "themes").apply { mkdirs() }

    fun list(): List<FileTheme> = runCatching {
        dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".json") }
            ?.sortedBy { it.name }
            ?.mapNotNull { file ->
                if (file.length() > ThemeFileCodec.MAX_BYTES) {
                    null
                } else {
                    (ThemeFileCodec.decode(file.readText()) as? ThemeFileResult.Ok)?.theme
                }
            }
            ?.take(ThemeFileCodec.MAX_INSTALLED)
            ?: emptyList()
    }.onFailure {
        Log.w(TAG, "Theme list failed: " + it.javaClass.simpleName)
    }.getOrDefault(emptyList())

    fun get(id: String?): FileTheme? {
        if (id.isNullOrBlank()) return null
        if (!id.matches(Regex("[a-z0-9][a-z0-9-]*"))) return null
        val file = File(dir, "$id.json")
        if (!file.isFile || file.length() > ThemeFileCodec.MAX_BYTES) return null
        return runCatching {
            (ThemeFileCodec.decode(file.readText()) as? ThemeFileResult.Ok)?.theme
        }.getOrNull()
    }

    /** Validates then installs atomically. Returns the typed failure, if any. */
    fun install(text: String): ThemeFileResult {
        val decoded = ThemeFileCodec.decode(text)
        if (decoded !is ThemeFileResult.Ok) return decoded
        val theme = decoded.theme
        val existing = list()
        if (existing.none { it.id == theme.id } &&
            existing.size >= ThemeFileCodec.MAX_INSTALLED
        ) {
            return ThemeFileResult.Failed(
                io.github.asterlywin.navora.core.settingsschema.ThemeFileError.TOO_LARGE,
            )
        }
        return runCatching {
            val target = File(dir, "${theme.id}.json")
            val temp = File(dir, "${theme.id}.json.tmp")
            temp.writeText(ThemeFileCodec.encode(theme))
            if (!temp.renameTo(target)) {
                target.writeText(ThemeFileCodec.encode(theme))
                temp.delete()
            }
            ThemeFileResult.Ok(theme)
        }.getOrElse {
            Log.w(TAG, "Theme install failed", it)
            ThemeFileResult.Failed(
                io.github.asterlywin.navora.core.settingsschema.ThemeFileError.CORRUPT,
            )
        }
    }

    fun delete(id: String): Boolean {
        if (!id.matches(Regex("[a-z0-9][a-z0-9-]*"))) return false
        return runCatching { File(dir, "$id.json").delete() }
            .onFailure {
                Log.w(TAG, "Theme delete failed: " + it.javaClass.simpleName)
            }
            .getOrDefault(false)
    }

    companion object {
        private const val TAG = "ThemeStore"
    }
}
