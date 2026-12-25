package io.github.asterlywin.navora.feature.library

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.domain.LibraryGrouping
import io.github.asterlywin.navora.core.domain.LibraryStatistics
import io.github.asterlywin.navora.core.domain.LibraryStats
import io.github.asterlywin.navora.core.domain.LibrarySubViews
import io.github.asterlywin.navora.core.domain.TrackSubView
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.Album
import io.github.asterlywin.navora.core.model.Artist
import io.github.asterlywin.navora.core.model.FolderGroup
import io.github.asterlywin.navora.core.model.Genre
import io.github.asterlywin.navora.core.model.Track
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
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class LibraryViewModel(
    private val repository: LibraryRepository,
    excludedFolders: StateFlow<Set<String>>,
    initialSort: TrackSort = TrackSort.TITLE,
    initialAscending: Boolean = true,
    private val onSortChanged: (TrackSort, Boolean) -> Unit = { _, _ -> },
    initialLayout: LibraryLayout = LibraryLayout.ROWS,
    initialGridColumns: Int = 3,
    initialPinnedFolders: Set<String> = emptySet(),
    private val onLayoutChanged: (LibraryLayout, Int) -> Unit = { _, _ -> },
    private val onPinnedFoldersChanged: (Set<String>) -> Unit = {},
) : ViewModel() {

    private val tab = MutableStateFlow(LibraryTab.SONGS)
    private val query = MutableStateFlow("")
    private val sort = MutableStateFlow(initialSort)
    private val sortAscending = MutableStateFlow(initialAscending)
    private val subView = MutableStateFlow(TrackSubView.ALL)
    private val layout = MutableStateFlow(initialLayout)
    private val gridColumns = MutableStateFlow(initialGridColumns.coerceIn(2, 6))
    private val pinnedFolders = MutableStateFlow(initialPinnedFolders)

    // Search is debounced (typing must not re-query per keystroke); the raw
    // query still reaches the UI state immediately for the text field.
    private val visibleTracks = combine(
        query.debounce(SEARCH_DEBOUNCE_MS).distinctUntilChanged()
            .flatMapLatest { q -> repository.search(q) },
        excludedFolders,
    ) { tracks, excluded ->
        if (excluded.isEmpty()) tracks
        else tracks.filter { it.folderPath !in excluded }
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
        val subViewCounts: Map<TrackSubView, Int>,
        val allTracks: List<Track>,
        val stats: LibraryStats,
    )

    private val derived = combine(
        visibleTracks,
        repository.observeFavorites(),
        combine(sort, sortAscending, subView, pinnedFolders) { s, asc, sv, pf ->
            listOf(s, asc, sv, pf)
        },
    ) { tracks, favorites, ordering ->
        @Suppress("UNCHECKED_CAST")
        val sortValue = ordering[0] as TrackSort
        val ascending = ordering[1] as Boolean
        val subViewValue = ordering[2] as TrackSubView
        @Suppress("UNCHECKED_CAST")
        val pinnedValue = ordering[3] as Set<String>
        val nowMs = System.currentTimeMillis()
        val visibleIds = tracks.mapTo(HashSet()) { it.id }
        val sortedAll = LibraryGrouping.sortTracks(tracks, sortValue, ascending)
        Derived(
            tracks = if (subViewValue == TrackSubView.ALL) {
                sortedAll
            } else {
                LibrarySubViews.tracks(sortedAll, subViewValue, nowMs)
            },
            albums = LibraryGrouping.albums(tracks),
            artists = LibraryGrouping.artists(tracks),
            genres = LibraryGrouping.genres(tracks),
            years = LibraryGrouping.years(tracks),
            folders = LibraryGrouping.folders(tracks)
                .sortedWith(
                    compareByDescending<FolderGroup> { it.path in pinnedValue }
                        .thenBy { LibraryGrouping.sortKey(it.path) },
                ),
            favorites = LibraryGrouping.sortTracks(
                favorites.filter { fav -> fav.id in visibleIds },
                sortValue,
                ascending,
            ),
            totalCount = tracks.size,
            subViewCounts = LibrarySubViews.counts(tracks, nowMs),
            allTracks = sortedAll,
            stats = LibraryStatistics.of(tracks),
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<LibraryUiState> = combine(
        combine(tab, query, sort, sortAscending) { t, q, s, asc -> listOf(t, q, s, asc) },
        combine(subView, layout, gridColumns, pinnedFolders) { sv, l, c, pf ->
            listOf(sv, l, c, pf)
        },
        derived,
    ) { head, tail, d ->
        @Suppress("UNCHECKED_CAST")
        LibraryUiState(
            tab = head[0] as LibraryTab,
            query = head[1] as String,
            sort = head[2] as TrackSort,
            sortAscending = head[3] as Boolean,
            tracks = d.tracks,
            albums = d.albums,
            artists = d.artists,
            genres = d.genres,
            years = d.years,
            folders = d.folders,
            favorites = d.favorites,
            totalCount = d.totalCount,
            isLoading = false,
            subView = tail[0] as TrackSubView,
            subViewCounts = d.subViewCounts,
            allTracks = d.allTracks,
            stats = d.stats,
            layout = tail[1] as LibraryLayout,
            gridColumns = tail[2] as Int,
            pinnedFolders = tail[3] as Set<String>,
        )
    }.catch { e ->
        if (e is kotlinx.coroutines.CancellationException) throw e
        Log.e(TAG, "Library state failed", e)
        emit(LibraryUiState(isLoading = false))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun setTab(value: LibraryTab) {
        tab.value = value
    }

    fun setQuery(value: String) {
        query.value = value
    }

    fun setSort(value: TrackSort) {
        sort.value = value
        onSortChanged(value, sortAscending.value)
    }

    fun setSubView(value: TrackSubView) {
        subView.value = value
    }

    fun setLayout(value: LibraryLayout) {
        layout.value = value
        onLayoutChanged(value, gridColumns.value)
    }

    fun setGridColumns(value: Int) {
        gridColumns.value = value.coerceIn(2, 6)
        onLayoutChanged(layout.value, gridColumns.value)
    }

    fun togglePinnedFolder(path: String) {
        pinnedFolders.value =
            if (path in pinnedFolders.value) pinnedFolders.value - path
            else pinnedFolders.value + path
        onPinnedFoldersChanged(pinnedFolders.value)
    }

    fun setSortAscending(value: Boolean) {
        sortAscending.value = value
        onSortChanged(sort.value, value)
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
                ) as T
        }
    }
}
