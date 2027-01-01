package io.github.asterlywin.navora

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.core.content.FileProvider
import io.github.asterlywin.navora.core.database.LibraryRepository
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * User-shared diagnostic report (audit C1).
 *
 * The report is a plain local text file the user shares by hand
 * through the system share sheet; nothing is ever sent automatically.
 * It carries only app/device versions, a timestamp, library COUNTS
 * (never titles, paths, server hosts or credentials) and recent
 * own-process log lines after [redactDiagnosticLine] has stripped
 * URIs, paths, hosts, addresses and secret-looking values.
 */

/** Library sizes only; null means the count could not be read. */
internal data class DiagnosticCounts(
    val tracks: Int? = null,
    val playlists: Int? = null,
    val bookmarks: Int? = null,
    val favorites: Int? = null,
)

internal data class DiagnosticReportInput(
    val appVersionName: String,
    val appVersionCode: Long,
    val androidRelease: String,
    val androidSdk: Int,
    val deviceManufacturer: String,
    val deviceModel: String,
    val timestampIso: String,
    val counts: DiagnosticCounts,
    val logLines: List<String>,
)

/** At most this many log lines ride along, newest last. */
internal const val DIAGNOSTIC_MAX_LOG_LINES = 200

/** A single log line longer than this is cut, never wrapped. */
internal const val DIAGNOSTIC_MAX_LINE_CHARS = 300

private val URI_PATTERN = Regex("""[A-Za-z][A-Za-z0-9+.-]*://\S+""")
private val SECRET_PATTERN = Regex(
    """(?i)\b(password|passwd|pwd|token|secret|authorization|api[_-]?key)\s*[:=]\s*\S+""",
)
private val EMAIL_PATTERN = Regex("""\b[\w.+-]+@[\w-]+(?:\.[\w-]+)+\b""")
private val IPV4_PATTERN = Regex("""\b(?:\d{1,3}\.){3}\d{1,3}(?::\d{1,5})?\b""")
private val HOST_PATTERN = Regex(
    """\b(?:[A-Za-z0-9-]+\.)+(?:com|net|org|io|ir|local|lan|home|internal)(?::\d{1,5})?\b""",
)
private val UNIX_PATH_PATTERN = Regex(
    """/(?:[A-Za-z_][\w.@-]*)(?:/[\w.@%+-]+)+""",
)
private val WINDOWS_PATH_PATTERN = Regex("""\b[A-Za-z]:\\[^\s"']*""")
private val QUOTED_PATTERN = Regex(""""[^"\n]{2,}"""")
private val LONG_HEX_PATTERN = Regex("""\b[0-9A-Fa-f]{32,}\b""")
private val LONG_TOKEN_PATTERN = Regex("""\b[A-Za-z0-9+/=_-]{40,}\b""")

/**
 * Strips anything personal or secret-looking from one log line:
 * URIs (content/file/http and friends), absolute paths, e-mail
 * addresses, IP addresses and host names, `key=value` secrets,
 * double-quoted text (where titles usually sit) and long
 * hex/token blobs. The tag, level and plain wording survive so the
 * line stays useful for debugging.
 */
internal fun redactDiagnosticLine(line: String): String {
    var out = line
    out = SECRET_PATTERN.replace(out) { match ->
        match.groupValues[1] + "=<redacted>"
    }
    out = URI_PATTERN.replace(out, "<redacted-uri>")
    out = WINDOWS_PATH_PATTERN.replace(out, "<redacted-path>")
    out = UNIX_PATH_PATTERN.replace(out, "<redacted-path>")
    out = EMAIL_PATTERN.replace(out, "<redacted-email>")
    out = IPV4_PATTERN.replace(out, "<redacted-host>")
    out = HOST_PATTERN.replace(out, "<redacted-host>")
    out = QUOTED_PATTERN.replace(out, "\"<redacted>\"")
    out = LONG_HEX_PATTERN.replace(out, "<redacted-token>")
    out = LONG_TOKEN_PATTERN.replace(out, "<redacted-token>")
    return out.take(DIAGNOSTIC_MAX_LINE_CHARS)
}

/** The whole report text; pure so the format/redaction is unit-tested. */
internal fun formatDiagnosticReport(input: DiagnosticReportInput): String {
    fun count(value: Int?): String = value?.toString() ?: "unknown"
    val lines = input.logLines
        .map { redactDiagnosticLine(it) }
        .filter { it.isNotBlank() }
        .takeLast(DIAGNOSTIC_MAX_LOG_LINES)
    return buildString {
        appendLine("Navora diagnostic report")
        appendLine("Generated: " + input.timestampIso)
        appendLine(
            "App: " + input.appVersionName +
                " (" + input.appVersionCode + ")",
        )
        appendLine(
            "Android: " + input.androidRelease +
                " (API " + input.androidSdk + ")",
        )
        appendLine(
            "Device: " + input.deviceManufacturer + " " +
                input.deviceModel,
        )
        appendLine()
        appendLine("Library counts (numbers only):")
        appendLine("Tracks: " + count(input.counts.tracks))
        appendLine("Playlists: " + count(input.counts.playlists))
        appendLine("Bookmarks: " + count(input.counts.bookmarks))
        appendLine("Favorites: " + count(input.counts.favorites))
        appendLine()
        appendLine("Recent app log lines (redacted):")
        if (lines.isEmpty()) {
            appendLine("(none available)")
        } else {
            lines.forEach { appendLine(it) }
        }
    }
}

/**
 * Recent lines from this process's own log buffer. An app may read
 * its own logcat output without any permission; when that is not
 * possible the report simply says none were available.
 */
private fun recentOwnLogLines(): List<String> = runCatching {
    val process = ProcessBuilder(
        "logcat", "-d", "-t", "300",
        "--pid=" + Process.myPid(), "-v", "brief",
    ).redirectErrorStream(true).start()
    try {
        process.inputStream.bufferedReader().useLines { sequence ->
            sequence
                .filter { !it.startsWith("---------") }
                .toList()
        }
    } finally {
        process.destroy()
    }
}.onFailure {
    Log.w(TAG, "Diagnostic log capture failed: " + it.javaClass.simpleName)
}.getOrDefault(emptyList())

private suspend fun countOrNull(block: suspend () -> Int): Int? =
    try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Diagnostic count failed: " + e.javaClass.simpleName)
        null
    }

private suspend fun diagnosticCounts(
    repository: LibraryRepository,
): DiagnosticCounts = withTimeoutOrNull(5_000L) {
    DiagnosticCounts(
        tracks = countOrNull { repository.observeTracks().first().size },
        playlists = countOrNull {
            repository.observePlaylists().first().size
        },
        bookmarks = countOrNull { repository.observeBookmarkCount().first() },
        favorites = countOrNull { repository.observeFavoriteCount().first() },
    )
} ?: DiagnosticCounts()

/**
 * Writes the report under cache/diagnostics (the FileProvider path
 * declared in file_paths.xml) and returns the file. Older reports
 * are removed first so the cache never accumulates them.
 */
internal suspend fun writeDiagnosticReport(
    context: Context,
    repository: LibraryRepository,
): File = withContext(Dispatchers.IO) {
    val now = Date()
    val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(now)
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(now)
    val text = formatDiagnosticReport(
        DiagnosticReportInput(
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE.toLong(),
            androidRelease = Build.VERSION.RELEASE ?: "unknown",
            androidSdk = Build.VERSION.SDK_INT,
            deviceManufacturer = Build.MANUFACTURER ?: "unknown",
            deviceModel = Build.MODEL ?: "unknown",
            timestampIso = iso,
            counts = diagnosticCounts(repository),
            logLines = recentOwnLogLines(),
        ),
    )
    val dir = File(context.cacheDir, "diagnostics")
    dir.mkdirs()
    dir.listFiles()?.forEach { old ->
        runCatching { old.delete() }
            .onFailure {
                Log.w(TAG, "Old diagnostic cleanup failed: " +
                    it.javaClass.simpleName)
            }
    }
    File(dir, "navora-diagnostics-$stamp.txt").apply {
        writeText(text, Charsets.UTF_8)
    }
}

/** Share-sheet intent for a written report; the user picks the target. */
internal fun diagnosticShareIntent(context: Context, file: File): Intent {
    val uri = FileProvider.getUriForFile(
        context,
        context.packageName + ".fileprovider",
        file,
    )
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(
            Intent.EXTRA_SUBJECT,
            context.getString(R.string.diagnostic_report_subject),
        )
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return Intent.createChooser(
        send,
        context.getString(R.string.diagnostic_report_share_title),
    ).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

/**
 * Builds the report and opens the share sheet. Returns failure
 * instead of throwing so the caller can show a plain message; the
 * file itself stays local until the user shares it.
 */
internal suspend fun shareDiagnosticReport(
    context: Context,
    repository: LibraryRepository,
): Result<Unit> = try {
    val file = writeDiagnosticReport(context, repository)
    withContext(Dispatchers.Main) {
        context.startActivity(diagnosticShareIntent(context, file))
    }
    Result.success(Unit)
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w(TAG, "Diagnostic report failed: " + e.javaClass.simpleName)
    Result.failure(e)
}

private const val TAG = "Diagnostics"
