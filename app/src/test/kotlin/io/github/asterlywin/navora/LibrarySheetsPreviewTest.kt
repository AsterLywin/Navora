package io.github.asterlywin.navora

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.database.NavoraDatabase
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.feature.library.LibraryScreen
import io.github.asterlywin.navora.feature.library.LibraryViewModel
import io.github.asterlywin.navora.feature.library.SortSheet
import io.github.asterlywin.navora.feature.library.ViewSheet
import io.github.asterlywin.navora.feature.settings.AboutBlock
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.PlaybackState
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private class SheetsFakeController : PlaybackController {
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state
    override fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) {}
    override fun playNext(track: Track) {}
    override fun addToQueue(track: Track) {}
    override fun removeFromQueue(index: Int) {}
    override fun moveInQueue(fromIndex: Int, toIndex: Int) {}
    override fun clearQueue() {}
    override fun play() {}
    override fun pause() {}
    override fun togglePlayPause() {}
    override fun next() {}
    override fun previous() {}
    override fun seekTo(positionMs: Long) {}
    override fun seekToIndex(index: Int) {}
    override fun setShuffle(enabled: Boolean) {}
    override fun setSmartShuffle(enabled: Boolean) {}
    override fun setRepeat(mode: io.github.asterlywin.navora.player.api.RepeatMode) {}
    override fun setSleepTimer(minutes: Int) {}
    override fun cycleAbRepeat() {}
    override fun stop() {}
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "fa-w411dp-h891dp")
class LibrarySheetsPreviewTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun capture(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val out = previewFile(name)
        out.parentFile?.mkdirs()
        FileOutputStream(out).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(out.length() > 0)
    }

    @Test
    fun `sort sheet dense sections pinned reverse apply on tap`() {
        val applied = mutableListOf<String>()
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize()) {
                        SortSheet(
                            currentSort = TrackSort.DATE_ADDED,
                            ascending = true,
                            defaultSort = TrackSort.TITLE,
                            lastChoiceId = "date_added",
                            onDismiss = {},
                            onApply = { id, sort, ascending ->
                                applied += "$id:$sort:$ascending"
                            },
                            onOpenAdvanced = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("ترتیب با…").assertExists()
        // Reverse pinned visible above the scroll.
        compose.onNodeWithText("ترتیب معکوس").assertExists()
        compose.onNodeWithText("اصلی").assertExists()
        compose.onNodeWithText("تاریخ اضافه شدن").assertExists()
        // Apply-on-tap: no confirm step.
        compose.onNodeWithText("عنوان").performClick()
        compose.waitForIdle()
        assertEquals(listOf("title:TITLE:true"), applied)
        compose.onNodeWithText("ترتیب معکوس").performClick()
        compose.waitForIdle()
        assertEquals(
            listOf("title:TITLE:true", "title:TITLE:false"),
            applied,
        )
        capture("navora-sort-sheet-preview.png")
    }

    @Test
    fun `view sheet apply on tap rows cards thumbnails grouping`() {
        var layout by mutableStateOf(LibraryLayout.ROWS)
        var grouping by mutableStateOf(true)
        var columns by mutableStateOf(3)
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize()) {
                        ViewSheet(
                            layout = layout,
                            groupingEnabled = grouping,
                            gridColumns = columns,
                            onDismiss = {},
                            onLayout = { layout = it },
                            onGrouping = { grouping = it },
                            onColumns = { columns = it },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("سطرها").assertExists()
        compose.onNodeWithText("دید کارتی").performClick()
        compose.waitForIdle()
        assertEquals(LibraryLayout.CARDS, layout)
        compose.onNodeWithText("گروه‌بندی آیتم‌ها").performClick()
        compose.waitForIdle()
        assertEquals(false, grouping)
    }

    @Test
    fun `cards view renders on tracks landing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(
            context, NavoraDatabase::class.java,
        ).allowMainThreadQueries().build()
        val repository = LibraryRepository(db)
        runBlocking {
            repository.applyScan(
                (1..6).map { i ->
                    Track(
                        id = i.toLong(), title = "Song $i",
                        artist = "Artist $i", album = "Album $i",
                        uri = "content://media/$i",
                        durationMs = 180_000,
                    )
                },
            )
        }
        val vm = LibraryViewModel(
            repository,
            MutableStateFlow(emptySet()),
            initialTabLayouts = mapOf("SONGS" to LibraryLayout.CARDS),
        )
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.width(411.dp)) {
                        LibraryScreen(
                            viewModel = vm,
                            controller = SheetsFakeController(),
                            onAddToPlaylist = {},
                        )
                    }
                }
            }
        }
        // Wait for the library derivation (search debounce + grouping)
        // so the capture shows loaded cards, not the first frame.
        runBlocking {
            kotlinx.coroutines.withTimeout(10_000) {
                vm.uiState.first {
                    it.layout == LibraryLayout.CARDS && it.totalCount == 6
                }
            }
        }
        compose.waitForIdle()
        // Sub-view cards (not rows) on the Tracks landing.
        compose.onNodeWithText("آهنگ‌ها").assertExists()
        capture("navora-cards-view-preview.png")
        db.close()
    }

    @Test
    fun `about page hero sections and honest formats`() {
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(
                        Modifier.width(411.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                    ) {
                        AboutBlock(versionName = "0.5.0")
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Navora").assertExists()
        compose.onNodeWithText("Navora 0.5.0").assertExists()
        compose.onNodeWithText(
            "پخش‌کنندهٔ موسیقی آزاد و اوپن‌سورس، با یک نقاب.",
        ).assertExists()
        compose.onNodeWithText("لایسنس").assertExists()
        // Developer card carries the GitHub avatar beside the name;
        // the header circle is the app emblem, not the avatar.
        compose.onNodeWithText("توسعه‌دهنده").assertExists()
        compose.onNodeWithText("توسعه‌یافته توسط Aster.").assertExists()
        // License and developer cards: identical dimensions.
        val licenseBounds = compose.onNodeWithTag("about_license_card")
            .fetchSemanticsNode().boundsInRoot
        val developerBounds = compose
            .onNodeWithTag("about_developer_card")
            .fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertEquals(
            licenseBounds.width,
            developerBounds.width,
            1f,
        )
        org.junit.Assert.assertEquals(
            licenseBounds.height,
            developerBounds.height,
            1f,
        )
        compose.onNodeWithText("اعتبارها").assertExists()
        compose.onNodeWithText("فرمت‌ها").assertExists()
        compose.onNodeWithText("MP3").assertExists()
        compose.onNodeWithText("APE").assertExists()
        capture("navora-about-preview.png")
    }
}
