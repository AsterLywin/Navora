package io.github.asterlywin.navora

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.lyrics.OnlineLyricsError
import io.github.asterlywin.navora.core.lyrics.OnlineLyricsResult
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import io.github.asterlywin.navora.core.settingsschema.ThemeFileCodec
import io.github.asterlywin.navora.core.settingsschema.ThemeFileResult
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 7 end-to-end on the JVM: online lyrics with a fake LRCLIB, update
 * check with a fake GitHub, theme import -> apply -> corrupt fallback.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase7Test {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val track = Track(
        id = 1,
        title = "Daramet",
        artist = "Themoons",
        album = "Single",
        durationMs = 200_000,
        uri = "content://media/external/audio/media/1",
    )

    private class FakeFetcher(
        val handler: (String) -> String,
    ) : HttpFetcher {
        val urls = mutableListOf<String>()
        override suspend fun get(url: String, maxBytes: Int): String {
            urls.add(url)
            return handler(url)
        }
    }

    @Test
    fun `online lyrics precise match then cache`() = runTest {
        var calls = 0
        val fetcher = FakeFetcher { url ->
            calls++
            assertTrue(url.startsWith("https://lrclib.net/api/get?"))
            """{"id":7,"trackName":"Daramet","artistName":"Themoons",
                "albumName":"Single","duration":200,"instrumental":false,
                "plainLyrics":"hello","syncedLyrics":"[00:01.00]hello"}"""
        }
        val repo = OnlineLyricsRepository(
            File(context.cacheDir, "t1-${System.nanoTime()}"),
            fetcher,
        )
        val first = repo.fetch(track)
        assertTrue(first is OnlineLyricsResult.Found)
        assertEquals(false, (first as OnlineLyricsResult.Found).fromCache)
        assertEquals("hello", first.document.lines[0].text)

        val second = repo.fetch(track)
        assertTrue(second is OnlineLyricsResult.Found)
        assertEquals(true, (second as OnlineLyricsResult.Found).fromCache)
        assertEquals(1, calls) // cache served it, provider not hit again
    }

    @Test
    fun `wrong match is not attached, user can pick`() = runTest {
        val fetcher = FakeFetcher { url ->
            if (url.contains("/api/get")) throw HttpException(404)
            """[{"id":9,"trackName":"Daramet","artistName":"Someone Else",
                 "albumName":"Other","duration":200,"instrumental":false,
                 "syncedLyrics":"[00:01.00]wrong song"}]"""
        }
        val repo = OnlineLyricsRepository(
            File(context.cacheDir, "t2-${System.nanoTime()}"),
            fetcher,
        )
        val result = repo.fetch(track)
        assertTrue(result is OnlineLyricsResult.Choose)
        val candidate = (result as OnlineLyricsResult.Choose).candidates.single()
        val accepted = repo.accept(track, candidate)
        assertTrue(accepted is OnlineLyricsResult.Found)
    }

    @Test
    fun `offline and rate limit are typed errors`() = runTest {
        val offline = OnlineLyricsRepository(
            File(context.cacheDir, "t3-${System.nanoTime()}"),
            FakeFetcher { throw java.io.IOException("no network") },
        )
        val offlineResult = offline.fetch(track)
        assertEquals(
            OnlineLyricsError.OFFLINE,
            (offlineResult as OnlineLyricsResult.Failed).error,
        )

        val limited = OnlineLyricsRepository(
            File(context.cacheDir, "t4-${System.nanoTime()}"),
            FakeFetcher { throw HttpException(429, retryAfterSec = 120) },
        )
        val limitedResult = limited.fetch(track)
        assertEquals(
            OnlineLyricsError.RATE_LIMITED,
            (limitedResult as OnlineLyricsResult.Failed).error,
        )
    }

    @Test
    fun `update check with fake github`() = runTest {
        val fetcher = FakeFetcher {
            """{"tag_name":"v0.3.0","name":"Navora 0.3.0","body":"new",
                "html_url":"https://github.com/AsterLywin/Navora/releases/tag/v0.3.0",
                "draft":false,"prerelease":false,
                "assets":[{"name":"navora.apk","size":10,
                  "browser_download_url":
                    "https://github.com/AsterLywin/Navora/releases/download/v0.3.0/navora.apk",
                  "digest":"sha256:${"b".repeat(64)}"}]}"""
        }
        val manager = UpdateManager(context, fetcher, currentVersionName = "0.2.0")
        val result = manager.check()
        assertTrue(result is UpdateCheckResult.Available)
        assertEquals(
            "0.3.0",
            (result as UpdateCheckResult.Available).release.versionName,
        )

        val current = UpdateManager(context, fetcher, currentVersionName = "0.3.0")
        assertEquals(UpdateCheckResult.UpToDate, current.check())

        val broken = UpdateManager(
            context,
            FakeFetcher { "garbage" },
            currentVersionName = "0.2.0",
        )
        assertTrue(broken.check() is UpdateCheckResult.Failed)
        assertEquals(
            UpdateError.BAD_RESPONSE,
            (broken.check() as UpdateCheckResult.Failed).error,
        )

        // Response classes: 404 no release yet (the real repo state),
        // 403/429 rate limit, 5xx server, IO offline.
        suspend fun errorFor(status: Int): UpdateError {
            val m = UpdateManager(
                context,
                FakeFetcher { throw HttpException(status) },
                currentVersionName = "0.2.0",
            )
            return (m.check() as UpdateCheckResult.Failed).error
        }
        assertEquals(UpdateError.NO_RELEASE, errorFor(404))
        assertEquals(UpdateError.RATE_LIMITED, errorFor(403))
        assertEquals(UpdateError.RATE_LIMITED, errorFor(429))
        assertEquals(UpdateError.SERVER, errorFor(503))
        val offline = UpdateManager(
            context,
            FakeFetcher { throw java.io.IOException("no net") },
            currentVersionName = "0.2.0",
        )
        assertEquals(
            UpdateError.OFFLINE,
            (offline.check() as UpdateCheckResult.Failed).error,
        )
    }

    @Test
    fun `theme import apply and corrupt fallback`() {
        val store = ThemeStore(File(context.filesDir, "t5-${System.nanoTime()}"))
        val theme = FileTheme(
            name = "Test Theme",
            author = "Aster",
            dark = true,
            background = 0xFF050607,
            card = 0xFF101214,
            border = 0xFF2A2E33,
            text = 0xFFF2F3F5,
            textSecondary = 0xFF9AA3AD,
            accent = 0xFFC7CDD6,
            live = 0xFFE11D2E,
        )
        val installed = store.install(ThemeFileCodec.encode(theme))
        assertTrue(installed is ThemeFileResult.Ok)
        assertEquals(listOf(theme), store.list())
        assertEquals(theme, store.get("test-theme"))

        // Corrupt import refused, installed set unchanged.
        assertTrue(store.install("{broken") is ThemeFileResult.Failed)
        assertEquals(1, store.list().size)

        // Traversal ids never resolve to a file.
        assertNull(store.get("../../etc/passwd"))
        assertEquals(false, store.delete("../../etc/passwd"))

        // A stored file corrupted on disk is skipped: fallback, no crash.
        val dir = File(context.filesDir, "t6-${System.nanoTime()}")
        val store2 = ThemeStore(dir)
        store2.install(ThemeFileCodec.encode(theme))
        File(dir, "themes/test-theme.json").writeText("corrupted!")
        assertTrue(store2.list().isEmpty())
        assertNull(store2.get("test-theme"))

        assertTrue(store.delete("test-theme"))
        assertTrue(store.list().isEmpty())
    }
}
