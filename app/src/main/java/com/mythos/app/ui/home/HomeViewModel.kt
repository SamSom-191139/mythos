package com.mythos.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mythos.app.data.SettingsRepository
import com.mythos.app.data.api.TmdbApiClient
import com.mythos.app.data.api.TmdbApiService
import com.mythos.app.data.model.MediaItem
import com.mythos.app.data.model.MediaType
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ExploreCategory(val label: String) {
    MOVIES("Movies"),
    TV_SHOWS("TV Shows"),
    ANIME("Anime"),
    K_DRAMA("K-Drama")
}

data class HomeUiState(
    val hasApiKey: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val spotlight: MediaItem? = null,
    val trending: List<MediaItem> = emptyList(),
    val latestReleases: List<MediaItem> = emptyList(),
    val topRated: List<MediaItem> = emptyList(),
    val popularSeries: List<MediaItem> = emptyList(),
    val anime: List<MediaItem> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<MediaItem> = emptyList(),
    val isSearching: Boolean = false
)

data class ExploreUiState(
    val selectedCategory: ExploreCategory = ExploreCategory.MOVIES,
    val selectedLanguage: String = "all",
    val items: List<MediaItem> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val searchQuery: String = "",
    val searchResults: List<MediaItem> = emptyList(),
    val isSearching: Boolean = false
)

class HomeViewModel(
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private var currentApiKey: String = ""
    private val api: TmdbApiService = TmdbApiClient.create { currentApiKey }

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _exploreState = MutableStateFlow(ExploreUiState())
    val exploreState: StateFlow<ExploreUiState> = _exploreState.asStateFlow()

    private var homeSearchJob: Job? = null
    private var exploreSearchJob: Job? = null
    private var exploreLoadJob: Job? = null

    init {
        viewModelScope.launch {
            settingsRepository.ensureProvidersSeeded()
        }
        viewModelScope.launch {
            settingsRepository.tmdbApiKeyFlow.collectLatest { key ->
                currentApiKey = key
                val hasKey = key.isNotBlank()
                _homeState.update { it.copy(hasApiKey = hasKey) }
                if (hasKey) {
                    loadHomeFeed()
                    loadExploreFeed()
                }
            }
        }
    }

    fun loadHomeFeed() {
        if (currentApiKey.isBlank()) return
        viewModelScope.launch {
            _homeState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                coroutineScope {
                    val trendingDeferred = async { api.trendingAll() }
                    val nowPlayingDeferred = async { api.nowPlayingMovies() }
                    val topRatedDeferred = async { api.topRatedMovies() }
                    val popularTvDeferred = async { api.popularTv() }
                    val animeDeferred = async {
                        api.discoverTv(withGenres = "16", originalLanguage = "ja")
                    }

                    val trending = trendingDeferred.await().results
                        .mapNotNull { it.toMediaItem() }
                    val latest = nowPlayingDeferred.await().results
                        .mapNotNull { it.toMediaItem(MediaType.MOVIE) }
                    val topRated = topRatedDeferred.await().results
                        .mapNotNull { it.toMediaItem(MediaType.MOVIE) }
                    val series = popularTvDeferred.await().results
                        .mapNotNull { it.toMediaItem(MediaType.TV) }
                    val anime = animeDeferred.await().results
                        .mapNotNull { it.toMediaItem(MediaType.TV) }

                    _homeState.update {
                        it.copy(
                            isLoading = false,
                            spotlight = trending.firstOrNull { item -> item.backdropPath != null }
                                ?: trending.firstOrNull(),
                            trending = trending,
                            latestReleases = latest,
                            topRated = topRated,
                            popularSeries = series,
                            anime = anime
                        )
                    }
                }
            } catch (e: Exception) {
                _homeState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.localizedMessage ?: "Failed to load TMDB catalog"
                    )
                }
            }
        }
    }

    fun onHomeSearchQueryChange(query: String) {
        _homeState.update { it.copy(searchQuery = query) }
        homeSearchJob?.cancel()
        if (query.isBlank() || currentApiKey.isBlank()) {
            _homeState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        homeSearchJob = viewModelScope.launch {
            delay(350)
            _homeState.update { it.copy(isSearching = true) }
            try {
                val results = api.searchMulti(query.trim()).results
                    .mapNotNull { it.toMediaItem() }
                _homeState.update { it.copy(searchResults = results, isSearching = false) }
            } catch (_: Exception) {
                _homeState.update { it.copy(isSearching = false) }
            }
        }
    }

    fun selectExploreCategory(category: ExploreCategory) {
        _exploreState.update { it.copy(selectedCategory = category) }
        loadExploreFeed()
    }

    fun selectExploreLanguage(languageCode: String) {
        _exploreState.update { it.copy(selectedLanguage = languageCode) }
        loadExploreFeed()
    }

    fun loadExploreFeed() {
        if (currentApiKey.isBlank()) return
        exploreLoadJob?.cancel()
        exploreLoadJob = viewModelScope.launch {
            val state = _exploreState.value
            val langParam = state.selectedLanguage.takeUnless { it == "all" }
            _exploreState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val items = when (state.selectedCategory) {
                    ExploreCategory.MOVIES -> api.discoverMovies(
                        originalLanguage = langParam
                    ).results.mapNotNull { it.toMediaItem(MediaType.MOVIE) }

                    ExploreCategory.TV_SHOWS -> api.discoverTv(
                        originalLanguage = langParam
                    ).results.mapNotNull { it.toMediaItem(MediaType.TV) }

                    ExploreCategory.ANIME -> api.discoverTv(
                        withGenres = "16",
                        originalLanguage = langParam ?: "ja"
                    ).results.mapNotNull { it.toMediaItem(MediaType.TV) }

                    ExploreCategory.K_DRAMA -> api.discoverTv(
                        withGenres = "18",
                        originalLanguage = langParam ?: "ko"
                    ).results.mapNotNull { it.toMediaItem(MediaType.TV) }
                }
                _exploreState.update { it.copy(items = items, isLoading = false) }
            } catch (e: Exception) {
                _exploreState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.localizedMessage ?: "Failed to load Explore results"
                    )
                }
            }
        }
    }

    fun onExploreSearchQueryChange(query: String) {
        _exploreState.update { it.copy(searchQuery = query) }
        exploreSearchJob?.cancel()
        if (query.isBlank() || currentApiKey.isBlank()) {
            _exploreState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        exploreSearchJob = viewModelScope.launch {
            delay(350)
            _exploreState.update { it.copy(isSearching = true) }
            try {
                val results = api.searchMulti(query.trim()).results
                    .mapNotNull { it.toMediaItem() }
                _exploreState.update { it.copy(searchResults = results, isSearching = false) }
            } catch (_: Exception) {
                _exploreState.update { it.copy(isSearching = false) }
            }
        }
    }

    class Factory(private val repository: SettingsRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HomeViewModel(repository) as T
        }
    }
}
