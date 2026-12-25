package io.github.asterlywin.navora

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** W1 (audit G1): real back stack logic. */
class NavBackStackTest {
    @Test
    fun `back pops destinations and stops at root`() {
        val stack = NavBackStack()
        assertEquals(Destination.LIBRARY, stack.current)
        assertFalse(stack.back())
        stack.navigate(Destination.PLAYLISTS)
        stack.navigate(Destination.FILES)
        stack.navigate(Destination.SETTINGS)
        assertEquals(Destination.SETTINGS, stack.current)
        assertTrue(stack.back())
        assertEquals(Destination.FILES, stack.current)
        assertTrue(stack.back())
        assertTrue(stack.back())
        assertEquals(Destination.LIBRARY, stack.current)
        assertFalse(stack.back())
    }

    @Test
    fun `every destination reachable and revisiting pops to it`() {
        val stack = NavBackStack()
        Destination.entries.forEach { stack.navigate(it) }
        assertEquals(Destination.SETTINGS, stack.current)
        stack.navigate(Destination.LIBRARY)
        assertEquals(Destination.LIBRARY, stack.current)
        assertFalse(stack.canGoBack)
        stack.navigate(Destination.LIBRARY)
        assertFalse(stack.canGoBack)
    }
}

/**
 * W1 end-to-end on the real activity: navigate to a sub-screen, system back
 * returns instead of closing, and every bottom destination is reachable.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w800dp-h1200dp")
class NavigationFlowTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun `back from sub-screen returns and destinations reachable`() {
        Shadows.shadowOf(compose.activity.application)
            .grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()

        // Library is the root destination.
        compose.onAllNodesWithText("Library")[0].assertIsDisplayed()

        // Go to Settings, then system back must return to Library,
        // not close the app.
        compose.onAllNodesWithText("Settings").let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Search settings").assertIsDisplayed()
        (compose.activity as ComponentActivity).onBackPressedDispatcher.onBackPressed()
        compose.waitForIdle()
        compose.onAllNodesWithText("Library")[0].assertIsDisplayed()
        assertFalse(compose.activity.isFinishing)

        // Every remaining destination is reachable from the nav bar/rail.
        listOf("Playlists", "Files", "Sound", "Settings", "Library").forEach { label ->
            compose.onAllNodesWithText(label)
                .let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()
            compose.waitForIdle()
            compose.onAllNodesWithText(label)[0].assertIsDisplayed()
        }
    }
}
