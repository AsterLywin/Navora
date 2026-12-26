package io.github.asterlywin.navora

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.database.NavoraDatabase
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackFilter
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.feature.library.LibraryTab
import io.github.asterlywin.navora.feature.library.LibraryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Regression suite for «تنظیمات اعمال شده اصلا حفظ نمیشن» + dead card
 * view: the LibraryViewModel is created on first composition before
 * DataStore loads, so it seeded from defaults every cold start and
 * viewModel() cached it. The reconcile must land persisted
 * sort/filter/layout/grouping, per-tab layout must stick per tab,
 * and the store itself must round-trip through a fresh instance
 * (simulated process death).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class LibraryPersistenceTest {

    private lateinit var db: NavoraDatabase
    private lateinit var repository: LibraryRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LibraryRepository(db)
        runBlocking {
            repository.applyScan(
                listOf(
                    Track(
                        id = 1, title = "Alpha", artist = "One",
                        album = "First", uri = "content://media/1",
                    ),
                    Track(
                        id = 2, title = "Beta", artist = "Two",
                        album = "Second", uri = "content://media/2",
                    ),
                ),
            )
        }
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `cold start reconcile lands persisted sort filter layout grouping`() =
        runBlocking {
            // Seeded from defaults, exactly like first composition
            // before DataStore load lands.
            val vm = LibraryViewModel(repository, MutableStateFlow(emptySet()))
            vm.applyPersistedLibrarySettings(
                sort = TrackSort.DATE_ADDED,
                ascending = false,
                tabSortsValue = mapOf(
                    "SONGS" to (TrackSort.DATE_ADDED to false),
                ),
                filterValue = TrackFilter(favoritesOnly = true),
                layoutValue = LibraryLayout.ROWS,
                tabLayoutsValue = mapOf("SONGS" to LibraryLayout.CARDS),
                gridColumnsValue = 2,
                pinnedFoldersValue = setOf("Music/Rock"),
                groupingOffTabsValue = setOf("SONGS"),
            )
            val state = withTimeout(10_000) {
                vm.uiState.first {
                    it.layout == LibraryLayout.CARDS &&
                        it.sort == TrackSort.DATE_ADDED
                }
            }
            assertEquals(false, state.sortAscending)
            assertTrue(state.filter.favoritesOnly)
            assertEquals(2, state.gridColumns)
            assertEquals(setOf("Music/Rock"), state.pinnedFolders)
            assertEquals(false, state.groupingEnabled)
            // Per-tab: Albums keeps its own (cards default), Artists rows.
            vm.setTab(LibraryTab.ARTISTS)
            val artists = withTimeout(10_000) {
                vm.uiState.first { it.tab == LibraryTab.ARTISTS }
            }
            assertEquals(LibraryLayout.ROWS, artists.layout)
            assertEquals(true, artists.groupingEnabled)
        }

    @Test
    fun `in-session choice wins over late reconcile`() = runBlocking {
        val vm = LibraryViewModel(repository, MutableStateFlow(emptySet()))
        // User picks rows + title sort before the load lands.
        vm.setLayout(LibraryLayout.ROWS)
        vm.setSort(TrackSort.TITLE)
        vm.applyPersistedLibrarySettings(
            sort = TrackSort.DATE_ADDED,
            ascending = false,
            tabSortsValue = emptyMap(),
            filterValue = TrackFilter.EMPTY,
            layoutValue = LibraryLayout.CARDS,
            tabLayoutsValue = mapOf("SONGS" to LibraryLayout.CARDS),
            gridColumnsValue = 3,
            pinnedFoldersValue = emptySet(),
            groupingOffTabsValue = emptySet(),
        )
        val state = withTimeout(10_000) {
            vm.uiState.first { it.tracks.isNotEmpty() }
        }
        assertEquals(LibraryLayout.ROWS, state.layout)
        assertEquals(TrackSort.TITLE, state.sort)
    }

    @Test
    fun `layout is per tab and reports the tab`() = runBlocking {
        val reported = mutableListOf<String>()
        val vm = LibraryViewModel(
            repository,
            MutableStateFlow(emptySet()),
            onTabLayoutChanged = { tab, layout, _ ->
                reported += "$tab:$layout"
            },
        )
        vm.setLayout(LibraryLayout.CARDS) // SONGS
        vm.setTab(LibraryTab.ALBUMS)
        vm.setLayout(LibraryLayout.ROWS) // ALBUMS only
        assertEquals(
            listOf("SONGS:CARDS", "ALBUMS:ROWS"),
            reported,
        )
        vm.setTab(LibraryTab.SONGS)
        val songs = withTimeout(10_000) {
            vm.uiState.first {
                it.tab == LibraryTab.SONGS &&
                    it.layout == LibraryLayout.CARDS
            }
        }
        assertEquals(LibraryLayout.CARDS, songs.layout)
    }

    @Test
    fun `settings survive kill and restore in a new store`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SettingsStore(context)
        withTimeout(10_000) { store.loaded.first { it } }
        store.update {
            it.copy(
                librarySort = TrackSort.DATE_ADDED,
                librarySortAscending = false,
                libraryTabSorts = mapOf(
                    "SONGS" to (TrackSort.DATE_ADDED to false),
                ),
                libraryFilter = TrackFilter(favoritesOnly = true),
                libraryLayout = LibraryLayout.CARDS,
                libraryTabLayouts = mapOf(
                    "SONGS" to LibraryLayout.CARDS,
                    "ALBUMS" to LibraryLayout.ROWS,
                ),
                libraryGridColumns = 2,
                libraryGroupingOffTabs = setOf("SONGS"),
            )
        }
        store.flush()
        // Wait until the write is actually on disk (DataStore IO can
        // be slow under Robolectric), then simulate process death
        // with a brand-new store instance over the same file.
        withTimeout(20_000) {
            io.github.asterlywin.navora.player.service.PersistedSettings
                .dataStore(context).data.first { prefs ->
                    prefs.asMap().entries.any {
                        it.key.name == "library_sort" &&
                            it.value == "DATE_ADDED"
                    }
                }
        }
        val restored = SettingsStore(context)
        withTimeout(10_000) { restored.loaded.first { it } }
        val settings = restored.settings.value
        assertEquals(TrackSort.DATE_ADDED, settings.librarySort)
        assertEquals(false, settings.librarySortAscending)
        assertEquals(
            TrackSort.DATE_ADDED to false,
            settings.libraryTabSorts["SONGS"],
        )
        assertTrue(settings.libraryFilter.favoritesOnly)
        assertEquals(LibraryLayout.CARDS, settings.libraryLayout)
        assertEquals(
            LibraryLayout.CARDS, settings.libraryTabLayouts["SONGS"],
        )
        assertEquals(
            LibraryLayout.ROWS, settings.libraryTabLayouts["ALBUMS"],
        )
        assertEquals(2, settings.libraryGridColumns)
        assertEquals(setOf("SONGS"), settings.libraryGroupingOffTabs)
    }
}
