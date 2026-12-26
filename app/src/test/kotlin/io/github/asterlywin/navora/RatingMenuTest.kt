package io.github.asterlywin.navora

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.ui.ProfessionalTrackList
import io.github.asterlywin.navora.core.ui.RatingStars
import io.github.asterlywin.navora.core.ui.TrackListMode
import io.github.asterlywin.navora.core.ui.TrackMenuActions
import io.github.asterlywin.navora.core.ui.TrackSelection
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val ratingTrack = Track(
    id = 1,
    title = "Rated Song",
    artist = "Artist",
    album = "Album",
    durationMs = 200_000,
    uri = "content://media/1",
    rating = 3,
)

@Composable
private fun RatingHarness(recorded: MutableList<Int>) {
    var mode by remember { mutableStateOf(TrackListMode.NORMAL) }
    val selection = remember { TrackSelection() }
    NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Box(Modifier.fillMaxSize()) {
                ProfessionalTrackList(
                    tracks = listOf(ratingTrack),
                    currentTrackId = null,
                    mode = mode,
                    selection = selection,
                    onModeChange = { mode = it },
                    onPlay = {},
                    menuActions = {
                        TrackMenuActions(
                            play = {},
                            rating = ratingTrack.rating,
                            onSetRating = { recorded += it },
                        )
                    },
                )
            }
        }
    }
}

/** Rating page inside the track long-press menu (docs/RATING-fa.md). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w800dp-h1200dp")
class RatingMenuTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun openRatingPage(recorded: MutableList<Int>) {
        compose.setContent { RatingHarness(recorded) }
        compose.onNodeWithText("Rated Song")
            .performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("Rate").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `rating page sets a star and offers clear`() {
        val recorded = mutableListOf<Int>()
        openRatingPage(recorded)
        compose.onNodeWithText("Clear rating").assertExists()
        compose.onNodeWithContentDescription("5 of 5 stars").performClick()
        compose.waitForIdle()
        assertEquals(listOf(5), recorded)
    }

    @Test
    fun `clear option removes the rating`() {
        val recorded = mutableListOf<Int>()
        openRatingPage(recorded)
        compose.onNodeWithText("Clear rating").performClick()
        compose.waitForIdle()
        assertEquals(listOf(0), recorded)
    }

    @Test
    fun `tapping the current rating in the picker clears it`() {
        val recorded = mutableListOf<Int>()
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                RatingStars(rating = 3, onRate = { recorded += it })
            }
        }
        compose.onNodeWithContentDescription("3 of 5 stars").performClick()
        compose.waitForIdle()
        assertEquals(listOf(0), recorded)
    }

    @Test
    fun `sliding across the stars commits the release star`() {
        val recorded = mutableListOf<Int>()
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                RatingStars(rating = 0, onRate = { recorded += it })
            }
        }
        val first = compose.onNodeWithContentDescription("1 of 5 stars")
            .fetchSemanticsNode().boundsInRoot
        val start = first.center
        // Land inside the fourth star's segment.
        val end = Offset(start.x + first.width * 3f, start.y)
        compose.onRoot().performTouchInput { swipe(start, end, 300) }
        compose.waitForIdle()
        assertEquals(listOf(4), recorded)
    }
}
