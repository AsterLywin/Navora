package io.github.asterlywin.navora.core.domain

import io.github.asterlywin.navora.core.json.BoundedJson
import io.github.asterlywin.navora.core.json.asJsonArray
import io.github.asterlywin.navora.core.json.asJsonObject
import io.github.asterlywin.navora.core.json.jsonBoolean
import io.github.asterlywin.navora.core.json.jsonLong
import io.github.asterlywin.navora.core.json.jsonString

/**
 * GitHub update check (phase 7), pure logic: parse the latest-release
 * response of AsterLywin/Navora and compare versions. Downloading, digest
 * and signing-certificate verification live in the app layer; nothing here
 * touches the network. A release is only ever offered when its tag is a
 * strictly newer version than the installed one and it carries an APK asset
 * from this repository.
 */
data class UpdateRelease(
    val versionName: String,
    val tagName: String,
    val title: String,
    val notes: String,
    val pageUrl: String,
    val apkName: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    /** SHA-256 hex from the GitHub asset digest, when the API provides it. */
    val apkSha256: String?,
)

object UpdateChecker {

    const val REPO_OWNER: String = "AsterLywin"
    const val REPO_NAME: String = "Navora"
    const val LATEST_RELEASE_API: String =
        "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val RELEASES_PAGE: String =
        "https://github.com/$REPO_OWNER/$REPO_NAME/releases"

    private const val MAX_NOTES_CHARS: Int = 8_000
    private const val MAX_APK_BYTES: Long = 512L * 1024 * 1024
    private val SHA256_HEX = Regex("[0-9a-f]{64}")
    private const val MAX_ASSETS: Int = 64

    /**
     * Parses a GitHub latest-release JSON body. Returns null for drafts,
     * prereleases, missing APK assets, foreign download URLs, or anything
     * malformed — a bad response is "no update", never a crash.
     */
    fun parseLatestRelease(
        json: String,
        supportedAbis: List<String> = emptyList(),
    ): UpdateRelease? {
        val root = when (val result = BoundedJson.parse(json)) {
            is BoundedJson.Result.Ok -> result.value.asJsonObject()
            else -> null
        } ?: return null
        if (root.jsonBoolean("draft") == true) return null
        if (root.jsonBoolean("prerelease") == true) return null
        val tag = root.jsonString("tag_name")?.trim()?.take(64)
            ?.takeIf { it.isNotEmpty() } ?: return null
        val version = tag.removePrefix("v").removePrefix("V")
        if (parseVersion(version) == null) return null
        val pageUrl = root.jsonString("html_url")?.trim()?.take(2_048)
            ?.takeIf { it.startsWith("https://github.com/$REPO_OWNER/$REPO_NAME/") }
            ?: RELEASES_PAGE
        val assets = root["assets"].asJsonArray() ?: return null
        val apkAssets = assets.take(MAX_ASSETS)
            .mapNotNull { it.asJsonObject() }
            .filter { asset ->
                val name = asset.jsonString("name") ?: return@filter false
                name.endsWith(".apk", ignoreCase = true)
            }
        val apkNameForPick = selectApkAssetName(
            apkAssets.mapNotNull { it.jsonString("name") },
            supportedAbis,
        ) ?: return null
        val apk = apkAssets.first { it.jsonString("name") == apkNameForPick }
        val apkName = apk.jsonString("name")?.trim()?.take(128)
            ?.takeIf { it.isNotEmpty() && '/' !in it && '\\' !in it } ?: return null
        val apkUrl = apk.jsonString("browser_download_url")?.trim()
            ?.takeIf { it.length <= 2_048 }
            ?.takeIf {
                it.startsWith(
                    "https://github.com/$REPO_OWNER/$REPO_NAME/releases/download/",
                )
            } ?: return null
        val digest = apk.jsonString("digest")?.trim()?.lowercase()
            ?.removePrefix("sha256:")
            ?.takeIf { it.matches(SHA256_HEX) }
        return UpdateRelease(
            versionName = version,
            tagName = tag,
            title = root.jsonString("name")?.trim()?.take(256) ?: tag,
            notes = root.jsonString("body")?.take(MAX_NOTES_CHARS) ?: "",
            pageUrl = pageUrl,
            apkName = apkName,
            apkUrl = apkUrl,
            // A size beyond the downloader's own cap can never be a real
            // Navora APK; report unknown instead of trusting it.
            apkSizeBytes = (apk.jsonLong("size") ?: 0L)
                .takeIf { it in 0..MAX_APK_BYTES } ?: 0L,
            apkSha256 = digest,
        )
    }

    /** "1.2.3" -> [1,2,3]; suffixes like "-beta" make it a prerelease (null). */
    fun parseVersion(raw: String): List<Int>? {
        val text = raw.trim().removePrefix("v").removePrefix("V")
        if (text.isEmpty() || text.length > 32) return null
        if (text.any { it == '-' || it == '+' }) return null
        val parts = text.split(".")
        if (parts.size !in 1..4) return null
        return parts.map { part ->
            if (part.isEmpty() || part.length > 6 || !part.all { it.isDigit() }) return null
            part.toIntOrNull() ?: return null
        }
    }

    /** Negative/zero/positive like compareTo; unparseable counts as oldest. */
    fun compareVersions(a: String, b: String): Int {
        val left = parseVersion(a) ?: return -1
        val right = parseVersion(b) ?: return 1
        val size = maxOf(left.size, right.size)
        for (index in 0 until size) {
            val diff = (left.getOrElse(index) { 0 }) - (right.getOrElse(index) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    /**
     * Picks the release APK for this device: exact ABI asset first
     * (Navora-<version>-arm64-v8a.apk), then universal, then any APK.
     * Pure and unit-tested.
     */
    fun selectApkAssetName(
        assetNames: List<String>,
        supportedAbis: List<String>,
    ): String? {
        val apks = assetNames.filter {
            it.endsWith(".apk", ignoreCase = true)
        }
        if (apks.isEmpty()) return null
        for (abi in supportedAbis) {
            apks.firstOrNull {
                it.contains(abi, ignoreCase = true)
            }?.let { return it }
        }
        apks.firstOrNull {
            it.contains("universal", ignoreCase = true)
        }?.let { return it }
        return apks.first()
    }

    fun isNewer(release: UpdateRelease, currentVersionName: String): Boolean =
        compareVersions(release.versionName, currentVersionName) > 0
}
