package io.github.asterlywin.navora

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * Saved state must survive composition restructuring (file splits moving
 * code into helper composables) and app updates. Auto-generated
 * rememberSaveable keys depend on the composition group, so every call
 * site carries an explicit stable key; this proves a value saved under
 * such a key restores inside a differently-shaped composition.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SaveableKeysTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val phase = mutableStateOf(0)
    private val savedState =
        mutableStateOf<Map<String, List<Any?>>?>(null)

    @Composable
    private fun BeforeSplit(onValue: (String) -> Unit) {
        var destination by rememberSaveable(
            key = "navora.app.NavoraApp.destination",
        ) { mutableStateOf("LIBRARY") }
        onValue(destination)
        // Simulate the user navigating before process death / update.
        androidx.compose.runtime.LaunchedEffect(Unit) { destination = "SETTINGS" }
    }

    @Composable
    private fun AfterSplit(onValue: (String) -> Unit) {
        // Extra wrapper layers, as after extracting helper composables.
        Column {
            Box {
                var destination by rememberSaveable(
                    key = "navora.app.NavoraApp.destination",
                ) { mutableStateOf("LIBRARY") }
                onValue(destination)
            }
        }
    }

    @Test
    fun `explicit key restores across restructured composition`() {
        val registry = SaveableStateRegistry(emptyMap()) { true }
        var seen = ""
        var restored = ""
        compose.setContent {
            androidx.compose.runtime.key(phase.value) {
                if (phase.value == 0) {
                    CompositionLocalProvider(
                        LocalSaveableStateRegistry provides registry,
                    ) { BeforeSplit { seen = it } }
                } else {
                    val savedNow = savedState.value
                    if (savedNow != null) {
                        CompositionLocalProvider(
                            LocalSaveableStateRegistry provides
                                SaveableStateRegistry(savedNow) { true },
                        ) { AfterSplit { restored = it } }
                    }
                }
            }
        }
        compose.waitForIdle()
        assertEquals("SETTINGS", seen)

        val saved = registry.performSave()
        assertTrue(saved.containsKey("navora.app.NavoraApp.destination"))

        // New process / updated app: fresh registry, restructured tree.
        // key(phase) disposes the old composition entirely, like a
        // process restart; only the saved registry carries over.
        savedState.value = saved
        phase.value = 1
        compose.waitForIdle()
        assertEquals("SETTINGS", restored)
    }
}
