package io.github.asterlywin.navora.feature.library

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.domain.LibraryGrouping
import io.github.asterlywin.navora.core.domain.TrackSort
import io.github.asterlywin.navora.core.model.Album
import io.github.asterlywin.navora.core.model.Artist
import io.github.asterlywin.navora.core.model.Track
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTab { SONGS, ALBUMS, ARTISTS, FAVORITES }

data class LibraryUiState(
    val tab: LibraryTab = LibraryTab.SONGS,
    val query: String = "",
    val sort: TrackSort = TrackSort.TITLE,
    val tracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val favorites: List<Track> = emptyList(),
    val totalCount: Int = 0,
    val isLoading: Boolean = true,
)

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val repository: LibraryRepository,
    excludedFolders: StateFlow<Set<String>>,
) : ViewModel() {

    private val tab = MutableStateFlow(LibraryTab.SONGS)
    private val query = MutableStateFlow("")
    private val sort = MutableStateFlow(TrackSort.TITLE)

    private val visibleTracks = combine(
        query.flatMapLatest { q -> repository.search(q) },
        excludedFolders,
    ) { tracks, excluded ->
        if (excluded.isEmpty()) tracks
        else tracks.filter { it.folderPath !in excluded }
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        tab,
        query,
        sort,
        visibleTracks,
        repository.observeFavorites(),
    ) { tabValue, queryValue, sortValue, tracks, favorites ->
        LibraryUiState(
            tab = tabValue,
            query = queryValue,
            sort = sortValue,
            tracks = LibraryGrouping.sortTracks(tracks, sortValue),
            albums = LibraryGrouping.albums(tracks),
            artists = LibraryGrouping.artists(tracks),
            favorites = favorites,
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
    }

    fun toggleFavorite(track: Track) {
        viewModelScope.launch {
            runCatching { repository.setFavorite(track.id, !track.isFavorite) }
                .onFailure { Log.e(TAG, "Favorite toggle failed", it) }
        }
    }

    companion object {
        private const val TAG = "LibraryViewModel"

        fun factory(
            repository: LibraryRepository,
            excludedFolders: StateFlow<Set<String>>,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                LibraryViewModel(repository, excludedFolders) as T
        }
    }
}
