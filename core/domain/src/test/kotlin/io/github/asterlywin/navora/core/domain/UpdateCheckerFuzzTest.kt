package io.github.asterlywin.navora.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Hostile release JSON: absurd APK size / over-long download URL. */
class UpdateCheckerFuzzTest {

    private fun release(size: Long, url: String) = """
        {"tag_name":"v9.9.9","name":"x","body":"","draft":false,"prerelease":false,
         "html_url":"https://github.com/AsterLywin/Navora/releases/tag/v9.9.9",
         "assets":[{"name":"navora.apk","size":$size,
                     "browser_download_url":"$url"}]}
    """.trimIndent()

    private val goodUrl =
        "https://github.com/AsterLywin/Navora/releases/download/v9.9.9/navora.apk"

    @Test
    fun `absurd apk size is reported unknown`() {
        val parsed = UpdateChecker.parseLatestRelease(release(9_999_999_999_999L, goodUrl))
        assertEquals(0L, parsed?.apkSizeBytes)
        val negative = UpdateChecker.parseLatestRelease(release(-5L, goodUrl))
        assertEquals(0L, negative?.apkSizeBytes)
    }

    @Test
    fun `over long download url is refused`() {
        val longUrl = goodUrl + "?" + "a".repeat(5_000)
        assertNull(UpdateChecker.parseLatestRelease(release(1_000L, longUrl)))
    }
}
