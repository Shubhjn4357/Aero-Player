package com.emptysol.aeroplayer.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.emptysol.aeroplayer.data.database.AppDatabase
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSearchHistoryEntity
import com.emptysol.aeroplayer.data.database.catalogue.LibraryItemWithMedia
import com.emptysol.aeroplayer.data.database.seanime.SeanimeContinuityEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimeLocalLibraryItemEntity
import com.emptysol.aeroplayer.data.library.PersonalLibraryRepository
import com.emptysol.aeroplayer.data.library.WatchStatus
import com.emptysol.aeroplayer.discover.*
import com.emptysol.aeroplayer.resolver.seanime.MergedTorrentRelease
import com.emptysol.aeroplayer.resolver.seanime.SeanimeTitleNormalizer
import com.emptysol.aeroplayer.ui.components.media.FeaturedHeroData
import com.emptysol.aeroplayer.ui.components.media.MediaFilterCriteria
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class StreamingHomeUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val hero: FeaturedHeroData? = null,
    val heroItem: DiscoverItem? = null,
    val allItems: List<DiscoverItem> = emptyList(),
    val sections: List<HomeCollectionSection> = emptyList()
)

data class StreamingSearchUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val filter: MediaFilterCriteria = MediaFilterCriteria(),
    val results: List<DiscoverItem> = emptyList(),
    val mergedReleases: List<MergedTorrentRelease> = emptyList(),
    val errorMessage: String? = null
)

/**
 * Shared application-level ViewModel driving Home, Search, Details, and Personal Library
 * on top of real DiscoverRepository, PersonalLibraryRepository, and SeanimeOfflineDao backends.
 */
@OptIn(FlowPreview::class)
class StreamingHubViewModel(application: Application) : AndroidViewModel(application) {

    private val appDb = AppDatabase.getDatabase(application)
    private val libraryPrefs = application.getSharedPreferences("aero_streaming_library_prefs", android.content.Context.MODE_PRIVATE)
    val discoverRepository = DiscoverRepository()
    val personalLibraryRepo = PersonalLibraryRepository(appDb.catalogueDao(), appDb.mediaHubDao())
    private val seanimeDao = appDb.seanimeOfflineDao()

    private val _hiddenLocalUris = MutableStateFlow(
        libraryPrefs.getStringSet("hidden_local_uris", emptySet())?.toSet() ?: emptySet()
    )
    val hiddenLocalUris: StateFlow<Set<String>> = _hiddenLocalUris.asStateFlow()

    val watchedEpisodeKeys: StateFlow<Set<String>> = personalLibraryRepo.observeAllWatchProgress()
        .map { list ->
            list.filter { it.completed && it.episodeNumber > 0 }
                .map { "${it.mediaId}_s${it.seasonNumber}e${it.episodeNumber}" }
                .toSet()
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val episodeProgressMap: StateFlow<Map<String, Float>> = personalLibraryRepo.observeAllWatchProgress()
        .map { list ->
            list.filter { it.durationMs > 0L && it.episodeNumber > 0 }
                .associate {
                    val frac = (it.positionMs.toFloat() / it.durationMs.toFloat()).coerceIn(0f, 1f)
                    "${it.mediaId}_s${it.seasonNumber}e${it.episodeNumber}" to frac
                }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _homeState = MutableStateFlow(StreamingHomeUiState())
    val homeState: StateFlow<StreamingHomeUiState> = _homeState.asStateFlow()

    private val _searchState = MutableStateFlow(StreamingSearchUiState())
    val searchState: StateFlow<StreamingSearchUiState> = _searchState.asStateFlow()

    private val _selectedDetailItem = MutableStateFlow<DiscoverItem?>(null)
    val selectedDetailItem: StateFlow<DiscoverItem?> = _selectedDetailItem.asStateFlow()

    private val _isDetailLoading = MutableStateFlow(false)
    val isDetailLoading: StateFlow<Boolean> = _isDetailLoading.asStateFlow()

    private val _detailReleases = MutableStateFlow<List<MergedTorrentRelease>>(emptyList())
    val detailReleases: StateFlow<List<MergedTorrentRelease>> = _detailReleases.asStateFlow()

    private val _similarItems = MutableStateFlow<List<DiscoverItem>>(emptyList())
    val similarItems: StateFlow<List<DiscoverItem>> = _similarItems.asStateFlow()

    val libraryItems: StateFlow<List<LibraryItemWithMedia>> =
        personalLibraryRepo.observeLibrary().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val watchlistIds: StateFlow<Set<String>> = libraryItems
        .map { list -> list.filter { it.libraryEntry.inWatchlist }.map { it.media.id }.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val searchHistory: StateFlow<List<CatalogueSearchHistoryEntity>> =
        personalLibraryRepo.observeSearchHistory(15).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val continuityItems: StateFlow<List<SeanimeContinuityEntity>> =
        seanimeDao.observeContinuity(30).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val safMatchedLibrary: StateFlow<List<SeanimeLocalLibraryItemEntity>> =
        seanimeDao.observeLocalLibraryItems().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val queryFlow = MutableStateFlow("")

    init {
        refreshHomeFeed()
        observeDebouncedSearch()
    }

    /** Loads initial catalog items and constructs non-empty personalized Home carousels. */
    fun refreshHomeFeed(forceRefresh: Boolean = false) {
        if (!forceRefresh && _homeState.value.allItems.isNotEmpty()) return
        viewModelScope.launch {
            _homeState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                discoverRepository.loadFeed(
                    category = DiscoverCategory.ALL,
                    provider = DiscoverProviderId.ALL_SOURCES,
                    searchQuery = "",
                    page = 1,
                    forceRefresh = forceRefresh
                )
            }.onSuccess { feed ->
                val items = feed.items.distinctBy { it.id }
                val heroSource = items.firstOrNull { !it.backdropUrl.isNullOrBlank() || !it.posterUrl.isNullOrBlank() }
                val heroData = heroSource?.toFeaturedHero(inWatchlist = heroSource.id in watchlistIds.value)
                val sections = buildPersonalizedSections(items, libraryItems.value)
                _homeState.value = StreamingHomeUiState(
                    isLoading = false,
                    errorMessage = feed.errorMessage,
                    hero = heroData,
                    heroItem = heroSource,
                    allItems = items,
                    sections = sections
                )
            }.onFailure { err ->
                _homeState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Unable to reach online catalogs"
                    )
                }
            }
        }
    }

    private fun observeDebouncedSearch() {
        viewModelScope.launch {
            queryFlow
                .debounce(380)
                .distinctUntilChanged()
                .collect { q ->
                    if (q.isNotBlank()) executeSearch(q)
                }
        }
    }

    /** Updates live query text and triggers debounced multi-provider search. */
    fun updateSearchQuery(query: String) {
        _searchState.update { it.copy(query = query, errorMessage = null) }
        queryFlow.value = query
        if (query.isBlank()) {
            _searchState.update { it.copy(results = emptyList(), mergedReleases = emptyList(), isSearching = false) }
        }
    }

    /** Submits query immediately, saves search history, and merges metadata + release sources. */
    fun submitSearch(rawQuery: String = _searchState.value.query) {
        val cleaned = rawQuery.trim()
        if (cleaned.isBlank()) return
        _searchState.update { it.copy(query = cleaned) }
        viewModelScope.launch {
            runCatching { personalLibraryRepo.recordSearchQuery(cleaned) }
            executeSearch(cleaned)
        }
    }

    /** Updates active search filters and re-applies filtering/sorting. */
    fun updateSearchFilter(criteria: MediaFilterCriteria) {
        _searchState.update { it.copy(filter = criteria) }
    }

    /** Clears all persisted search history records. */
    fun clearSearchHistory() {
        viewModelScope.launch { personalLibraryRepo.clearSearchHistory() }
    }

    private suspend fun executeSearch(query: String) {
        _searchState.update { it.copy(isSearching = true, errorMessage = null) }
        runCatching {
            val feed = discoverRepository.loadFeed(
                category = DiscoverCategory.ALL,
                provider = DiscoverProviderId.ALL_SOURCES,
                searchQuery = query,
                page = 1
            )
            val merged = discoverRepository.searchMergedIndexerReleases(query)
            val combined = (feed.items + _homeState.value.allItems.filter {
                fuzzyMatchScore(query, it.title) >= 0.45 ||
                    it.genres.any { g -> g.contains(query, ignoreCase = true) } ||
                    it.year?.toString() == query
            }).distinctBy { it.id }
                .sortedByDescending { fuzzyMatchScore(query, it.title) }
            combined to merged
        }.onSuccess { (items, releases) ->
            _searchState.update {
                it.copy(
                    isSearching = false,
                    results = items,
                    mergedReleases = releases,
                    errorMessage = null
                )
            }
        }.onFailure { err ->
            _searchState.update {
                it.copy(
                    isSearching = false,
                    errorMessage = err.message ?: "Search failed"
                )
            }
        }
    }

    /** Opens an item in the immersive Details overlay and loads metadata, episodes, releases, and similar titles. */
    fun openDetails(item: DiscoverItem) {
        _selectedDetailItem.value = item
        _isDetailLoading.value = true
        _detailReleases.value = emptyList()
        _similarItems.value = computeSimilarItems(item, _homeState.value.allItems)

        viewModelScope.launch {
            val enriched = runCatching { discoverRepository.enrichItemDetails(item) }.getOrDefault(item)
            _selectedDetailItem.value = enriched
            _isDetailLoading.value = false
            _similarItems.value = computeSimilarItems(enriched, _homeState.value.allItems)

            val releases = runCatching { discoverRepository.searchMergedIndexerReleases(enriched.title) }
                .getOrDefault(emptyList())
            _detailReleases.value = releases
        }
    }

    /** Closes the Details overlay cleanly. */
    fun closeDetails() {
        _selectedDetailItem.value = null
    }

    /** Toggles Watchlist membership in Room PersonalLibraryRepository cleanly. */
    fun toggleWatchlist(item: DiscoverItem) {
        viewModelScope.launch {
            val domain = item.toDomainMediaItem()
            val alreadyIn = item.id in watchlistIds.value
            personalLibraryRepo.upsertLibraryStatus(
                media = domain,
                watchStatus = if (alreadyIn) WatchStatus.ON_HOLD else WatchStatus.PLAN_TO_WATCH,
                inWatchlist = !alreadyIn
            )
        }
    }

    /** Removes a Seanime continuity item by mediaId. */
    fun removeContinuity(mediaId: Int) {
        viewModelScope.launch { seanimeDao.deleteContinuity(mediaId) }
    }

    /** Updates status for a library entry in Room. */
    fun updateLibraryWatchStatus(item: DiscoverItem, status: WatchStatus) {
        viewModelScope.launch {
            personalLibraryRepo.upsertLibraryStatus(
                media = item.toDomainMediaItem(),
                watchStatus = status,
                inWatchlist = true
            )
        }
    }

    /** Persists non-destructive hide of local files from My Library. */
    fun hideLocalUris(uris: Set<String>) {
        val updated = _hiddenLocalUris.value + uris
        _hiddenLocalUris.value = updated
        libraryPrefs.edit().putStringSet("hidden_local_uris", updated).apply()
    }

    /** Removes a media entry from personal library Room storage. */
    fun removeFromPersonalLibrary(mediaId: String) {
        viewModelScope.launch {
            appDb.mediaHubDao().deleteLibraryEntry("default", mediaId)
        }
    }

    private fun DiscoverItem.toFeaturedHero(inWatchlist: Boolean): FeaturedHeroData =
        FeaturedHeroData(
            id = id,
            title = title,
            subtitle = listOfNotNull(
                year?.toString(),
                genres.take(2).joinToString(" / ").takeIf { it.isNotBlank() },
                durationLabel.takeIf { it.isNotBlank() }
            ).joinToString(" • "),
            synopsis = synopsis.orEmpty(),
            backdropUrl = backdropUrl,
            posterUrl = posterUrl,
            categoryLabel = category.label,
            qualityLabel = bestSource?.qualityLabel?.takeIf { it.isNotBlank() },
            isResumable = continuityItems.value.any {
                SeanimeTitleNormalizer.normalize(it.title).denoisedTitle ==
                    SeanimeTitleNormalizer.normalize(title).denoisedTitle
            },
            isInWatchlist = inWatchlist
        )

    private fun buildPersonalizedSections(
        items: List<DiscoverItem>,
        library: List<LibraryItemWithMedia>
    ): List<HomeCollectionSection> {
        val sections = mutableListOf<HomeCollectionSection>()
        fun addIfNotEmpty(id: String, title: String, cat: DiscoverCategory, list: List<DiscoverItem>) {
            val distinct = list.distinctBy { it.id }.take(18)
            if (distinct.isNotEmpty()) sections += HomeCollectionSection(id, title, cat, distinct)
        }

        addIfNotEmpty("trending", "Trending Now", DiscoverCategory.ALL, items)
        addIfNotEmpty("movies", "Popular Movies", DiscoverCategory.MOVIES, items.filter { it.category == DiscoverCategory.MOVIES })
        addIfNotEmpty("top_rated", "Top Rated", DiscoverCategory.ALL, items.sortedByDescending { it.rating ?: 0f })
        addIfNotEmpty("anime", "Anime", DiscoverCategory.ANIME, items.filter { it.category == DiscoverCategory.ANIME || it.isAnime })
        addIfNotEmpty("manga", "Manga", DiscoverCategory.MANGA, items.filter { it.category == DiscoverCategory.MANGA })
        addIfNotEmpty("series", "Web Series", DiscoverCategory.WEB_SERIES, items.filter { it.category == DiscoverCategory.WEB_SERIES })
        addIfNotEmpty("action", "Action & Adventure", DiscoverCategory.ALL, items.filter {
            it.genres.any { g -> g.contains("Action", true) || g.contains("Adventure", true) }
        })
        addIfNotEmpty("scifi", "Science Fiction", DiscoverCategory.SCIFI_NOIR, items.filter {
            it.category == DiscoverCategory.SCIFI_NOIR || it.genres.any { g -> g.contains("Sci", true) }
        })
        addIfNotEmpty("docs", "Documentaries", DiscoverCategory.ALL, items.filter {
            it.genres.any { g -> g.contains("Doc", true) }
        })
        val watchlistItems = library.filter { it.libraryEntry.inWatchlist }.map { it.toDiscoverItem() }
        addIfNotEmpty("watchlist", "Your Watchlist", DiscoverCategory.ALL, watchlistItems)
        val recommended = library.flatMap { lib ->
            val genres = lib.media.genresCsv.split(',').map { it.trim() }.filter { it.isNotBlank() }
            items.filter { cand -> cand.id != lib.media.id && cand.genres.any { g -> g in genres } }
        }
        addIfNotEmpty("recommended", "Recommended For You", DiscoverCategory.ALL, recommended)
        return sections
    }

    private fun computeSimilarItems(target: DiscoverItem, pool: List<DiscoverItem>): List<DiscoverItem> =
        pool.asSequence()
            .filter { it.id != target.id && (it.category == target.category || it.genres.any { g -> g in target.genres }) }
            .take(12)
            .toList()
}
