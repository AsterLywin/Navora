package io.github.asterlywin.navora.feature.library

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.domain.GroupSorting
import io.github.asterlywin.navora.core.domain.LibraryGrouping
import io.github.asterlywin.navora.core.domain.TrackFiltering
import io.github.asterlywin.navora.core.domain.LibraryStatistics
import io.github.asterlywin.navora.core.domain.LibraryStats
import io.github.asterlywin.navora.core.domain.LibrarySubViews
import io.github.asterlywin.navora.core.domain.TrackSubView
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.Album
import io.github.asterlywin.navora.core.model.Artist
import io.github.asterlywin.navora.core.model.FolderExclusions
import io.github.asterlywin.navora.core.model.FolderGroup
import io.github.asterlywin.navora.core.model.Genre
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackFilter
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.model.YearGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTab { SONGS, ALBUMS, ARTISTS, GENRES, YEARS, FOLDERS, FAVORITES }

data class LibraryUiState(
    val tab: LibraryTab = LibraryTab.SONGS,
    val query: String = "",
    val sort: TrackSort = TrackSort.TITLE,
    val sortAscending: Boolean = true,
    val tracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val genres: List<Genre> = emptyList(),
    val years: List<YearGroup> = emptyList(),
    val folders: List<FolderGroup> = emptyList(),
    val favorites: List<Track> = emptyList(),
    val totalCount: Int = 0,
    val isLoading: Boolean = true,
    /** W4: Tracks sub-view (audit §3-6) applied to [tracks] on the songs tab. */
    val subView: TrackSubView = TrackSubView.ALL,
    val subViewCounts: Map<TrackSubView, Int> = emptyMap(),
    /** Every visible track before the sub-view filter (detail lookup, stats). */
    val allTracks: List<Track> = emptyList(),
    val stats: LibraryStats = LibraryStats(),
    val layout: LibraryLayout = LibraryLayout.ROWS,
    val gridColumns: Int = 3,
    val pinnedFolders: Set<String> = emptySet(),
    /** Active library filter; [TrackFilter.EMPTY] = no filtering. */
    val filter: TrackFilter = TrackFilter.EMPTY,
    /** Genre/format values present in the (unfiltered) library, for chips. */
    val availableGenres: List<String> = emptyList(),
    val availableFormats: List<String> = emptyList(),
    /** Tracks after search + filter (before the sub-view), vs [totalCount]. */
    val filteredCount: Int = 0,
    /** Section/letter grouping headers for the current tab (view sheet). */
    val groupingEnabled: Boolean = true,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class LibraryViewModel(
    /** Exposed for library maintenance (find missing files) in the screen. */
    val repository: LibraryRepository,
    excludedFolders: StateFlow<Set<String>>,
    initialSort: TrackSort = TrackSort.TITLE,
    initialAscending: Boolean = true,
    private val onSortChanged: (TrackSort, Boolean) -> Unit = { _, _ -> },
    initialLayout: LibraryLayout = LibraryLayout.ROWS,
    initialGridColumns: Int = 3,
    initialPinnedFolders: Set<String> = emptySet(),
    private val onLayoutChanged: (LibraryLayout, Int) -> Unit = { _, _ -> },
    private val onPinnedFoldersChanged: (Set<String>) -> Unit = {},
    initialTabSorts: Map<String, Pair<TrackSort, Boolean>> = emptyMap(),
    private val onTabSortChanged: (String, TrackSort, Boolean) -> Unit =
        { _, _, _ -> },
    initialFilter: TrackFilter = TrackFilter.EMPTY,
    private val onFilterChanged: (TrackFilter) -> Unit = {},
    initialGroupingTabs: Set<String> = emptySet(),
    private val onGroupingChanged: (Set<String>) -> Unit = {},
    initialTabLayouts: Map<String, LibraryLayout> = emptyMap(),
    private val onTabLayoutChanged: (String, LibraryLayout, Int) -> Unit =
        { _, _, _ -> },
) : ViewModel() {

    /** Legacy global layout: fallback for tabs with no per-tab entry.
     *  A flow, not a val: the cold-start reconcile replaces the
     *  default seed with the persisted value and the UI must repaint. */
    private val fallbackLayout = MutableStateFlow(initialLayout)

    private val tab = MutableStateFlow(LibraryTab.SONGS)
    private val query = MutableStateFlow("")
    // Per-view sort (audit §4-1): every tab remembers its own order.
    // Songs/favorites seed from the persisted global sort so existing
    // installs keep the order they had; group tabs seed from the order
    // their name implies (years newest-first).
    private val tabSorts = MutableStateFlow(
        DEFAULT_TAB_SORTS + mapOf(
            LibraryTab.SONGS.name to (initialSort to initialAscending),
            LibraryTab.FAVORITES.name to (initialSort to initialAscending),
        ) + initialTabSorts.filterKeys { name ->
            LibraryTab.entries.any { it.name == name }
        },
    )
    private val filter = MutableStateFlow(initialFilter.sanitized())

    private fun sortOf(tabValue: LibraryTab): Pair<TrackSort, Boolean> =
        tabSorts.value[tabValue.name]
            ?: DEFAULT_TAB_SORTS.getValue(tabValue.name)
    private val subView = MutableStateFlow(TrackSubView.ALL)
    // Per-tab layout: cards on Tracks must not flip Albums/Artists,
    // and each tab's choice persists on its own.
    private val tabLayouts = MutableStateFlow(
        initialTabLayouts.filterKeys { name ->
            LibraryTab.entries.any { it.name == name }
        },
    )

    private fun layoutOf(tabValue: LibraryTab): LibraryLayout =
        tabLayouts.value[tabValue.name] ?: defaultLayout(tabValue)

    private fun defaultLayout(tabValue: LibraryTab): LibraryLayout =
        // Albums were a cover grid even under the old global ROWS
        // (forceGrid); keep that look until the user picks rows there.
        if (tabValue == LibraryTab.ALBUMS &&
            fallbackLayout.value == LibraryLayout.ROWS
        ) {
            LibraryLayout.CARDS
        } else {
            fallbackLayout.value
        }

    // Aspects the user already changed in this session. The cold-start
    // reconcile ([applyPersistedLibrarySettings]) must never overwrite
    // a choice made while DataStore was still loading.
    private var sortDirty = false
    private var filterDirty = false
    private var layoutDirty = false
    private var groupingDirty = false
    private var pinnedDirty = false

    /**
     * Cold-start reconcile: the host creates this VM on first
     * composition, before SettingsStore's DataStore load lands, so the
     * initial* seeds are defaults on every cold start and viewModel()
     * caches that instance — persisted sort/filter/layout/grouping
     * never reached the UI («تنظیمات حفظ نمیشن», card view dead after
     * restart). The host calls this once when settings finish loading;
     * aspects the user already touched this session keep their value.
     * No persistence callbacks fire here (that would write the loaded
     * values straight back).
     */
    fun applyPersistedLibrarySettings(
        sort: TrackSort,
        ascending: Boolean,
        tabSortsValue: Map<String, Pair<TrackSort, Boolean>>,
        filterValue: TrackFilter,
        layoutValue: LibraryLayout,
        tabLayoutsValue: Map<String, LibraryLayout>,
        gridColumnsValue: Int,
        pinnedFoldersValue: Set<String>,
        groupingOffTabsValue: Set<String>,
    ) {
        if (!sortDirty) {
            tabSorts.value = DEFAULT_TAB_SORTS + mapOf(
                LibraryTab.SONGS.name to (sort to ascending),
                LibraryTab.FAVORITES.name to (sort to ascending),
            ) + tabSortsValue.filterKeys { name ->
                LibraryTab.entries.any { it.name == name }
            }
        }
        if (!filterDirty) filter.value = filterValue.sanitized()
        if (!layoutDirty) {
            fallbackLayout.value = layoutValue
            tabLayouts.value = tabLayoutsValue.filterKeys { name ->
                LibraryTab.entries.any { it.name == name }
            }
            gridColumns.value = gridColumnsValue.coerceIn(2, 6)
        }
        if (!pinnedDirty) pinnedFolders.value = pinnedFoldersValue
        if (!groupingDirty) {
            groupingOffTabs.value = groupingOffTabsValue.filter { name ->
                LibraryTab.entries.any { it.name == name }
            }.toSet()
        }
    }
    private val gridColumns = MutableStateFlow(initialGridColumns.coerceIn(2, 6))
    private val pinnedFolders = MutableStateFlow(initialPinnedFolders)
    // Tabs where grouping headers are OFF (view sheet checkbox). Empty =
    // grouping everywhere. Persistence is host-wired via
    // [onGroupingChanged]; without it the choice lives for the session.
    private val groupingOffTabs = MutableStateFlow(
        initialGroupingTabs.filter { name ->
            LibraryTab.entries.any { it.name == name }
        }.toSet(),
    )

    // Search is debounced (typing must not re-query per keystroke); the raw
    // query still reaches the UI state immediately for the text field.
    private val visibleTracks = combine(
        query.debounce(SEARCH_DEBOUNCE_MS).distinctUntilChanged()
            .flatMapLatest { q -> repository.search(q) },
        excludedFolders,
    ) { tracks, excluded ->
        // Source-scoped keys: a SAF relative path must not collide with
        // an excluded MediaStore folder of the same name.
        FolderExclusions.filterVisible(tracks, excluded)
    }.flowOn(Dispatchers.Default)

    // Heavy derivation (sort + every grouping + stats over the whole
    // library) depends only on the tracks and ordering inputs. It used to
    // sit in the same combine as the raw query/tab, so every search
    // keystroke and tab tap regrouped the entire library on Default and
    // re-emitted fresh lists to the whole screen. Now cheap UI state
    // (tab/query/layout) overlays the cached derivation.
    private data class Derived(
        val tracks: List<Track>,
        val albums: List<Album>,
        val artists: List<Artist>,
        val genres: List<Genre>,
        val years: List<YearGroup>,
        val folders: List<FolderGroup>,
        val favorites: List<Track>,
        val totalCount: Int,
        val filteredCount: Int,
        val subViewCounts: Map<TrackSubView, Int>,
        val allTracks: List<Track>,
        val stats: LibraryStats,
        val availableGenres: List<String>,
        val availableFormats: List<String>,
    )

    private val derived = combine(
        visibleTracks,
        repository.observeFavorites(),
        combine(tabSorts, subView, pinnedFolders, filter) { sorts, sv, pf, f ->
            listOf(sorts, sv, pf, f)
        },
    ) { tracks, favorites, ordering ->
        @Suppress("UNCHECKED_CAST")
        val sorts = ordering[0] as Map<String, Pair<TrackSort, Boolean>>
        val subViewValue = ordering[1] as TrackSubView
        @Suppress("UNCHECKED_CAST")
        val pinnedValue = ordering[2] as Set<String>
        val filterValue = ordering[3] as TrackFilter
        fun viewSort(tabValue: LibraryTab): Pair<TrackSort, Boolean> =
            sorts[tabValue.name] ?: DEFAULT_TAB_SORTS.getValue(tabValue.name)
        val nowMs = System.currentTimeMillis()
        // Filter first: every tab (songs, groups, favorites) shows the
        // same filtered library. Chip values come from the unfiltered
        // set so choosing a genre never hides the other genres.
        val filtered = TrackFiltering.apply(tracks, filterValue)
        val filteredIds = filtered.mapTo(HashSet()) { it.id }
        val (songsSort, songsAsc) = viewSort(LibraryTab.SONGS)
        val sortedAll = LibraryGrouping.sortTracks(filtered, songsSort, songsAsc)
        val (albumsSort, albumsAsc) = viewSort(LibraryTab.ALBUMS)
        val (artistsSort, artistsAsc) = viewSort(LibraryTab.ARTISTS)
        val (genresSort, genresAsc) = viewSort(LibraryTab.GENRES)
        val (yearsSort, yearsAsc) = viewSort(LibraryTab.YEARS)
        val (foldersSort, foldersAsc) = viewSort(LibraryTab.FOLDERS)
        val (favoritesSort, favoritesAsc) = viewSort(LibraryTab.FAVORITES)
        Derived(
            tracks = if (subViewValue == TrackSubView.ALL) {
                sortedAll
            } else {
                LibrarySubViews.tracks(sortedAll, subViewValue, nowMs)
            },
            albums = GroupSorting.albums(
                LibraryGrouping.albums(filtered), albumsSort, albumsAsc,
            ),
            artists = GroupSorting.artists(
                LibraryGrouping.artists(filtered), artistsSort, artistsAsc,
            ),
            genres = GroupSorting.genres(
                LibraryGrouping.genres(filtered), genresSort, genresAsc,
            ),
            years = GroupSorting.years(
                LibraryGrouping.years(filtered), yearsSort, yearsAsc,
            ),
            // Pinned folders stay on top; the view sort orders each part.
            folders = GroupSorting.folders(
                LibraryGrouping.folders(filtered), foldersSort, foldersAsc,
            ).sortedByDescending { it.path in pinnedValue },
            favorites = LibraryGrouping.sortTracks(
                favorites.filter { fav -> fav.id in filteredIds },
                favoritesSort,
                favoritesAsc,
            ),
            totalCount = tracks.size,
            filteredCount = filtered.size,
            subViewCounts = LibrarySubViews.counts(filtered, nowMs),
            allTracks = sortedAll,
            stats = LibraryStatistics.of(filtered),
            availableGenres = TrackFiltering.availableGenres(tracks),
            availableFormats = TrackFiltering.availableFormats(tracks),
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<LibraryUiState> = combine(
        combine(tab, query, tabSorts, filter) { t, q, sorts, f ->
            listOf(t, q, sorts, f)
        },
        combine(
            combine(
                subView, tabLayouts, gridColumns, pinnedFolders,
                groupingOffTabs,
            ) { sv, l, c, pf, go ->
                listOf<Any>(sv, l, c, pf, go)
            },
            fallbackLayout,
        ) { tail, fb -> tail + fb },
        derived,
    ) { head, tail, d ->
        @Suppress("UNCHECKED_CAST")
        val tabValue = head[0] as LibraryTab
        @Suppress("UNCHECKED_CAST")
        val sorts = head[2] as Map<String, Pair<TrackSort, Boolean>>
        val (sortValue, ascending) = sorts[tabValue.name]
            ?: DEFAULT_TAB_SORTS.getValue(tabValue.name)
        @Suppress("UNCHECKED_CAST")
        LibraryUiState(
            tab = tabValue,
            query = head[1] as String,
            sort = sortValue,
            sortAscending = ascending,
            tracks = d.tracks,
            albums = d.albums,
            artists = d.artists,
            genres = d.genres,
            years = d.years,
            folders = d.folders,
            favorites = d.favorites,
            totalCount = d.totalCount,
            filteredCount = d.filteredCount,
            isLoading = false,
            subView = tail[0] as TrackSubView,
            subViewCounts = d.subViewCounts,
            allTracks = d.allTracks,
            stats = d.stats,
            layout = (tail[1] as Map<String, LibraryLayout>)[tabValue.name]
                ?: defaultLayout(tabValue),
            gridColumns = tail[2] as Int,
            pinnedFolders = tail[3] as Set<String>,
            groupingEnabled = tabValue.name !in (tail[4] as Set<String>),
            filter = head[3] as TrackFilter,
            availableGenres = d.availableGenres,
            availableFormats = d.availableFormats,
        )
    }.catch { e ->
        if (e is kotlinx.coroutines.CancellationException) throw e
        Log.e(TAG, "Library state failed", e)
        emit(LibraryUiState(isLoading = false))
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        // Seed the first frame with the real tab layout/sort so a
        // persisted card view does not flash rows on cold start.
        LibraryUiState(
            sort = sortOf(LibraryTab.SONGS).first,
            sortAscending = sortOf(LibraryTab.SONGS).second,
            layout = layoutOf(LibraryTab.SONGS),
            gridColumns = gridColumns.value,
            filter = filter.value,
        ),
    )

    fun setTab(value: LibraryTab) {
        tab.value = value
    }

    fun setQuery(value: String) {
        query.value = value
    }

    /** Sets the sort of the CURRENT tab (per-view sort, audit §4-1). */
    fun setSort(value: TrackSort) {
        sortDirty = true
        val current = tab.value
        val ascending = sortOf(current).second
        tabSorts.value = tabSorts.value + (current.name to (value to ascending))
        onTabSortChanged(current.name, value, ascending)
        onSortChanged(value, ascending)
    }

    fun setSortAscending(value: Boolean) {
        sortDirty = true
        val current = tab.value
        val sortValue = sortOf(current).first
        tabSorts.value = tabSorts.value + (current.name to (sortValue to value))
        onTabSortChanged(current.name, sortValue, value)
        onSortChanged(sortValue, value)
    }

    fun setFilter(value: TrackFilter) {
        filterDirty = true
        val safe = value.sanitized()
        filter.value = safe
        onFilterChanged(safe)
    }

    fun clearFilter() = setFilter(TrackFilter.EMPTY)

    /** Grouping headers on/off for one tab (view sheet). */
    fun setGroupingEnabled(tabValue: LibraryTab, enabled: Boolean) {
        groupingDirty = true
        groupingOffTabs.value =
            if (enabled) groupingOffTabs.value - tabValue.name
            else groupingOffTabs.value + tabValue.name
        onGroupingChanged(groupingOffTabs.value)
    }

    fun setSubView(value: TrackSubView) {
        subView.value = value
    }

    /** Sets the layout of the CURRENT tab only (per-tab persistence). */
    fun setLayout(value: LibraryLayout) {
        layoutDirty = true
        val current = tab.value
        tabLayouts.value = tabLayouts.value + (current.name to value)
        onTabLayoutChanged(current.name, value, gridColumns.value)
        onLayoutChanged(value, gridColumns.value)
    }

    fun setGridColumns(value: Int) {
        layoutDirty = true
        gridColumns.value = value.coerceIn(2, 6)
        onLayoutChanged(layoutOf(tab.value), gridColumns.value)
    }

    fun togglePinnedFolder(path: String) {
        pinnedDirty = true
        pinnedFolders.value =
            if (path in pinnedFolders.value) pinnedFolders.value - path
            else pinnedFolders.value + path
        onPinnedFoldersChanged(pinnedFolders.value)
    }

    fun toggleFavorite(track: Track) {
        viewModelScope.launch {
            runCatching { repository.setFavorite(track.id, !track.isFavorite) }
                .onFailure { Log.e(TAG, "Favorite toggle failed", it) }
        }
    }

    fun setRating(track: Track, rating: Int) {
        viewModelScope.launch {
            runCatching { repository.setRating(track.id, rating) }
                .onFailure { Log.e(TAG, "Rating failed", it) }
        }
    }

    companion object {
        private const val TAG = "LibraryViewModel"
        private const val SEARCH_DEBOUNCE_MS = 150L

        /** View defaults when a tab has no stored sort of its own. */
        val DEFAULT_TAB_SORTS: Map<String, Pair<TrackSort, Boolean>> = mapOf(
            LibraryTab.SONGS.name to (TrackSort.TITLE to true),
            LibraryTab.ALBUMS.name to (TrackSort.ALBUM to true),
            LibraryTab.ARTISTS.name to (TrackSort.ARTIST to true),
            LibraryTab.GENRES.name to (TrackSort.GENRE to true),
            LibraryTab.YEARS.name to (TrackSort.YEAR to false),
            LibraryTab.FOLDERS.name to (TrackSort.FOLDER to true),
            LibraryTab.FAVORITES.name to (TrackSort.TITLE to true),
        )

        fun factory(
            repository: LibraryRepository,
            excludedFolders: StateFlow<Set<String>>,
            initialSort: TrackSort = TrackSort.TITLE,
            initialAscending: Boolean = true,
            onSortChanged: (TrackSort, Boolean) -> Unit = { _, _ -> },
            initialLayout: LibraryLayout = LibraryLayout.ROWS,
            initialGridColumns: Int = 3,
            initialPinnedFolders: Set<String> = emptySet(),
            onLayoutChanged: (LibraryLayout, Int) -> Unit = { _, _ -> },
            onPinnedFoldersChanged: (Set<String>) -> Unit = {},
            initialTabSorts: Map<String, Pair<TrackSort, Boolean>> = emptyMap(),
            onTabSortChanged: (String, TrackSort, Boolean) -> Unit =
                { _, _, _ -> },
            initialFilter: TrackFilter = TrackFilter.EMPTY,
            onFilterChanged: (TrackFilter) -> Unit = {},
            initialGroupingTabs: Set<String> = emptySet(),
            onGroupingChanged: (Set<String>) -> Unit = {},
            initialTabLayouts: Map<String, LibraryLayout> = emptyMap(),
            onTabLayoutChanged: (String, LibraryLayout, Int) -> Unit =
                { _, _, _ -> },
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                LibraryViewModel(
                    repository,
                    excludedFolders,
                    initialSort,
                    initialAscending,
                    onSortChanged,
                    initialLayout,
                    initialGridColumns,
                    initialPinnedFolders,
                    onLayoutChanged,
                    onPinnedFoldersChanged,
                    initialTabSorts,
                    onTabSortChanged,
                    initialFilter,
                    onFilterChanged,
                    initialGroupingTabs,
                    onGroupingChanged,
                    initialTabLayouts,
                    onTabLayoutChanged,
                ) as T
        }
    }
}
