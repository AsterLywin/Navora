package io.github.asterlywin.navora.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    private fun releaseJson(
        tag: String = "v0.3.0",
        draft: Boolean = false,
        prerelease: Boolean = false,
        apkUrl: String =
            "https://github.com/AsterLywin/Navora/releases/download/v0.3.0/navora.apk",
        digest: String? = "sha256:" + "a".repeat(64),
    ): String = """
        {"tag_name":"$tag","name":"Navora $tag","body":"notes",
         "html_url":"https://github.com/AsterLywin/Navora/releases/tag/$tag",
         "draft":$draft,"prerelease":$prerelease,
         "assets":[{"name":"navora.apk","size":12345,
                    "browser_download_url":"$apkUrl"
                    ${if (digest != null) ",\"digest\":\"$digest\"" else ""}}]}
    """.trimIndent()

    @Test
    fun `parses a valid release with digest`() {
        val release = UpdateChecker.parseLatestRelease(releaseJson())
        assertNotNull(release)
        assertEquals("0.3.0", release!!.versionName)
        assertEquals("a".repeat(64), release.apkSha256)
        assertTrue(UpdateChecker.isNewer(release, "0.2.0"))
        assertFalse(UpdateChecker.isNewer(release, "0.3.0"))
        assertFalse(UpdateChecker.isNewer(release, "0.10.0"))
    }

    @Test
    fun `draft prerelease foreign and malformed are refused`() {
        assertNull(UpdateChecker.parseLatestRelease(releaseJson(draft = true)))
        assertNull(UpdateChecker.parseLatestRelease(releaseJson(prerelease = true)))
        assertNull(UpdateChecker.parseLatestRelease(releaseJson(tag = "v0.3.0-beta")))
        assertNull(
            UpdateChecker.parseLatestRelease(
                releaseJson(
                    apkUrl = "https://evil.example.com/AsterLywin/Navora/navora.apk",
                ),
            ),
        )
        assertNull(UpdateChecker.parseLatestRelease("not json"))
        assertNull(UpdateChecker.parseLatestRelease("""{"tag_name":"v1.0.0"}"""))
    }

    @Test
    fun `version comparison is numeric`() {
        assertTrue(UpdateChecker.compareVersions("0.10.0", "0.9.9") > 0)
        assertTrue(UpdateChecker.compareVersions("1.0", "1.0.0") == 0)
        assertTrue(UpdateChecker.compareVersions("v2.0.0", "1.9.9") > 0)
        assertNull(UpdateChecker.parseVersion("1.0-beta"))
        assertNull(UpdateChecker.parseVersion(""))
        assertNull(UpdateChecker.parseVersion("a.b.c"))
    }

    @Test
    fun `abi asset selection picks matching then universal then any`() {
        val assets = listOf(
            "Navora-0.8.0-armeabi-v7a.apk",
            "Navora-0.8.0-arm64-v8a.apk",
            "Navora-0.8.0-universal.apk",
        )
        assertEquals(
            "Navora-0.8.0-arm64-v8a.apk",
            UpdateChecker.selectApkAssetName(
                assets, listOf("arm64-v8a", "armeabi-v7a"),
            ),
        )
        assertEquals(
            "Navora-0.8.0-armeabi-v7a.apk",
            UpdateChecker.selectApkAssetName(assets, listOf("armeabi-v7a")),
        )
        // Unknown ABI (x86) -> universal.
        assertEquals(
            "Navora-0.8.0-universal.apk",
            UpdateChecker.selectApkAssetName(assets, listOf("x86_64")),
        )
        // Missing ABI asset -> universal fallback.
        assertEquals(
            "Navora-0.8.0-universal.apk",
            UpdateChecker.selectApkAssetName(
                listOf("Navora-0.8.0-universal.apk"), listOf("arm64-v8a"),
            ),
        )
        // No universal either -> any APK; no APK -> null.
        assertEquals(
            "navora.apk",
            UpdateChecker.selectApkAssetName(
                listOf("navora.apk"), listOf("arm64-v8a"),
            ),
        )
        assertNull(
            UpdateChecker.selectApkAssetName(
                listOf("notes.txt"), listOf("arm64-v8a"),
            ),
        )
    }
}
