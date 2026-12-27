package io.github.asterlywin.navora

import android.Manifest
import android.content.Context
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.media.EnStrings
import io.github.asterlywin.navora.core.settingsschema.AppLanguage
import java.io.File
import java.util.Locale
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Regression: applying any downloaded pack crash-looped the app.
 * Resources.getString(id) internally calls getText(id); the pack
 * resources overrode getText -> getString and fell back via
 * super.getString(), recursing forever on the first key missing
 * from the (partial) pack. Every seed pack, both built-ins, and
 * corrupt-pack recovery are covered end to end on MainActivity.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w800dp-h1200dp")
class LanguagePackCrashTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    @After
    fun resetLocale() {
        Locale.setDefault(Locale.ENGLISH)
    }

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun packFile(code: String): File =
        File(File(context.filesDir, "language-packs"), "$code.json")

    private fun installPack(code: String, json: String) {
        packFile(code).parentFile?.mkdirs()
        packFile(code).writeText(json)
    }

    private fun grantAudio() {
        Shadows.shadowOf(
            context as android.app.Application,
        ).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
    }

    private fun setBootstrap(value: String) {
        context.getSharedPreferences(
            SettingsStore.PREFS_NAME,
            Context.MODE_PRIVATE,
        ).edit().putString(SettingsStore.KEY_LANGUAGE, value).commit()
    }

    private fun seedPackJson(code: String): String = listOf(
        File("translations/$code.json"),
        File("../translations/$code.json"),
        File("../../translations/$code.json"),
    ).first { it.isFile }.readText()

    @Test
    fun `every seed pack applies renders restarts and falls back`() {
        for (code in listOf("ar", "ru", "tr", "es", "de", "fr")) {
            val json = seedPackJson(code)
            val packStrings = JSONObject(json).getJSONObject("strings")
            val expectedTab = packStrings.getString("library_tab_songs")
            installPack(code, json)
            setBootstrap("pack:$code")
            grantAudio()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.waitForIdle()
                scenario.onActivity { activity ->
                    assertEquals(
                        "$code tab",
                        expectedTab,
                        activity.resources.getString(
                            io.github.asterlywin.navora.feature.library
                                .R.string.library_tab_songs,
                        ),
                    )
                    // A key missing from the partial pack must fall
                    // back to English, not recurse/crash.
                    val missingKey = EnStrings.strings.entries.first {
                        !packStrings.has(it.key) &&
                            !it.value.contains('%') &&
                            it.value.isNotBlank()
                    }
                    val id = activity.resources.getIdentifier(
                        missingKey.key,
                        "string",
                        activity.packageName,
                    )
                    assertNotEquals("$code missing id", 0, id)
                    assertEquals(
                        "$code fallback ${missingKey.key}",
                        missingKey.value,
                        activity.resources.getString(id),
                    )
                    assertEquals(
                        "$code fallback getText",
                        missingKey.value,
                        activity.resources.getText(id).toString(),
                    )
                }
                // At least one translated library tab is composed
                // (RTL can push the songs tab off-screen).
                val tabLabels = listOf(
                    "library_tab_songs", "library_tab_albums",
                    "library_tab_artists", "library_tab_favorites",
                ).map { packStrings.getString(it) }
                assertTrue(
                    "$code tab rendered",
                    tabLabels.any {
                        compose.onAllNodesWithText(it)
                            .fetchSemanticsNodes().isNotEmpty()
                    },
                )
                // Restart with the pack persisted: still renders.
                // (In the real flow the settings selection keeps
                // this bootstrap value; re-assert it here because
                // the test seeds only the bootstrap mirror.)
                setBootstrap("pack:$code")
                scenario.recreate()
                compose.waitForIdle()
                assertTrue(
                    "$code tab rendered after restart",
                    tabLabels.any {
                        compose.onAllNodesWithText(it)
                            .fetchSemanticsNodes().isNotEmpty()
                    },
                )
            }
        }
    }

    @Test
    fun `built in persian and english still render`() {
        setBootstrap(AppLanguage.PERSIAN.name)
        grantAudio()
            ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForIdle()
            compose.onAllNodesWithText("آهنگ‌ها")[0].assertExists()
        }
        setBootstrap(AppLanguage.ENGLISH.name)
        grantAudio()
            ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForIdle()
            compose.onAllNodesWithText("Songs")[0].assertExists()
        }
    }

    @Test
    fun `corrupt selected pack recovers instead of crash looping`() {
        installPack("tr", "{not json at all")
        setBootstrap("pack:tr")
        grantAudio()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitForIdle()
            // Built-in language renders.
            compose.onAllNodesWithText("Songs")[0].assertExists()
            // Recovery removes the damaged pack and clears flags.
            compose.waitUntil(timeoutMillis = 10_000) {
                !packFile("tr").exists()
            }
            val prefs = context.getSharedPreferences(
                SettingsStore.PREFS_NAME,
                Context.MODE_PRIVATE,
            )
            assertNull(
                prefs.getString(SettingsStore.KEY_PACK_RECOVERY, null),
            )
            assertNotEquals(
                "pack:tr",
                prefs.getString(SettingsStore.KEY_LANGUAGE, null),
            )
            // Relaunch is clean too.
            scenario.recreate()
            compose.waitForIdle()
            compose.onAllNodesWithText("Songs")[0].assertExists()
        }
    }

    @Test
    fun `incompatible pack with unknown keys recovers`() {
        val json = JSONObject(seedPackJson("de"))
        json.getJSONObject("strings")
            .put("key_from_a_newer_app_version", "Hallo")
        installPack("de", json.toString())
        setBootstrap("pack:de")
        grantAudio()
            ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForIdle()
            compose.onAllNodesWithText("Songs")[0].assertExists()
            compose.waitUntil(timeoutMillis = 10_000) {
                !packFile("de").exists()
            }
            assertTrue(true)
            assertFalse(packFile("de").exists())
        }
    }
}
