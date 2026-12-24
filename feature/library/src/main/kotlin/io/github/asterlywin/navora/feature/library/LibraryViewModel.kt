package io.github.asterlywin.navora.feature.library

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.domain.LibraryGrouping
import io.github.asterlywin.navora.core.model.Album
import io.github.asterlywin.navora.core.model.Artist
import io.github.asterlywin.navora.core.model.FolderGroup
import io.github.asterlywin.navora.core.model.Genre
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.model.YearGroup
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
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
)

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val repository: LibraryRepository,
    excludedFolders: StateFlow<Set<String>>,
    initialSort: TrackSort = TrackSort.TITLE,
    initialAscending: Boolean = true,
    private val onSortChanged: (TrackSort, Boolean) -> Unit = { _, _ -> },
) : ViewModel() {

    private val tab = MutableStateFlow(LibraryTab.SONGS)
    private val query = MutableStateFlow("")
    private val sort = MutableStateFlow(initialSort)
    private val sortAscending = MutableStateFlow(initialAscending)

    private val visibleTracks = combine(
        query.flatMapLatest { q -> repository.search(q) },
        excludedFolders,
    ) { tracks, excluded ->
        if (excluded.isEmpty()) tracks
        else tracks.filter { it.folderPath !in excluded }
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        combine(tab, query, sort, sortAscending) { t, q, s, asc -> listOf(t, q, s, asc) },
        visibleTracks,
        repository.observeFavorites(),
    ) { head, tracks, favorites ->
        @Suppress("UNCHECKED_CAST")
        val tabValue = head[0] as LibraryTab
        val queryValue = head[1] as String
        val sortValue = head[2] as TrackSort
        val ascending = head[3] as Boolean
        LibraryUiState(
            tab = tabValue,
            query = queryValue,
            sort = sortValue,
            sortAscending = ascending,
            tracks = LibraryGrouping.sortTracks(tracks, sortValue, ascending),
            albums = LibraryGrouping.albums(tracks),
            artists = LibraryGrouping.artists(tracks),
            genres = LibraryGrouping.genres(tracks),
            years = LibraryGrouping.years(tracks),
            folders = LibraryGrouping.folders(tracks),
            favorites = LibraryGrouping.sortTracks(
                favorites.filter { fav -> tracks.any { it.id == fav.id } },
                sortValue,
                ascending,
            ),
            totalCount = tracks.size,
            isLoading = false,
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

        fun factory(
            repository: LibraryRepository,
            excludedFolders: StateFlow<Set<String>>,
            initialSort: TrackSort = TrackSort.TITLE,
            initialAscending: Boolean = true,
            onSortChanged: (TrackSort, Boolean) -> Unit = { _, _ -> },
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                LibraryViewModel(
                    repository,
                    excludedFolders,
                    initialSort,
                    initialAscending,
                    onSortChanged,
                ) as T
        }
    }
}
