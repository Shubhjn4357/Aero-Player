package com.emptysol.aeroplayer.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.emptysol.aeroplayer.domain.model.CatalogItem
import com.emptysol.aeroplayer.domain.repository.CatalogRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CatalogDiscoveryUiState(
    val query: String = "",
    val items: List<CatalogItem> = emptyList(),
    val selectedItemDetails: CatalogItem? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val loadingDetails: Boolean = false,
    val page: Int = 1,
    val hasMore: Boolean = false,
    val totalFound: Int = 0,
    val error: String? = null
)

/**
 * Production-ready authorized catalog discovery ViewModel:
 * - Cancels superseded search jobs to prevent out-of-order race conditions.
 * - Supports optional debounce, pagination, and full metadata/file inspection.
 * - Preserves CancellationException semantics on structured concurrency cancellation.
 */
class CatalogDiscoveryViewModel(
    private val repository: CatalogRepository,
    private val pageSize: Int = 30
) : ViewModel() {

    private val _state = MutableStateFlow(CatalogDiscoveryUiState())
    val state: StateFlow<CatalogDiscoveryUiState> = _state.asStateFlow()

    private var activeSearchJob: Job? = null
    private var activeDetailJob: Job? = null

    fun search(query: String, debounceMs: Long = 0L) {
        val trimmed = query.trim()
        activeSearchJob?.cancel()

        if (trimmed.isBlank()) {
            _state.update {
                it.copy(
                    query = "",
                    items = emptyList(),
                    loading = false,
                    loadingMore = false,
                    page = 1,
                    hasMore = false,
                    totalFound = 0,
                    error = null
                )
            }
            return
        }

        _state.update { it.copy(query = trimmed, loading = true, error = null, page = 1) }

        activeSearchJob = viewModelScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            try {
                val result = repository.search(query = trimmed, page = 1, pageSize = pageSize)
                _state.update {
                    it.copy(
                        items = result.items,
                        totalFound = result.totalFound,
                        page = result.page,
                        hasMore = result.hasMore,
                        loading = false,
                        error = null
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        error = e.message ?: "Catalog request failed"
                    )
                }
            }
        }
    }

    fun loadNextPage() {
        val current = _state.value
        if (current.loading || current.loadingMore || !current.hasMore || current.query.isBlank()) {
            return
        }
        val nextPage = current.page + 1
        _state.update { it.copy(loadingMore = true, error = null) }

        activeSearchJob = viewModelScope.launch {
            try {
                val result = repository.search(
                    query = current.query,
                    page = nextPage,
                    pageSize = pageSize
                )
                _state.update { prev ->
                    val merged = (prev.items + result.items).distinctBy { it.id }
                    prev.copy(
                        items = merged,
                        totalFound = result.totalFound,
                        page = result.page,
                        hasMore = result.hasMore,
                        loadingMore = false
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loadingMore = false,
                        error = e.message ?: "Failed to load next page"
                    )
                }
            }
        }
    }

    fun inspectDetails(item: CatalogItem) {
        activeDetailJob?.cancel()
        _state.update { it.copy(selectedItemDetails = item, loadingDetails = true, error = null) }

        activeDetailJob = viewModelScope.launch {
            try {
                val full = repository.getDetails(item.sourceItemId) ?: item
                _state.update { it.copy(selectedItemDetails = full, loadingDetails = false) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loadingDetails = false,
                        error = e.message ?: "Could not load item files"
                    )
                }
            }
        }
    }

    fun clearSelectedDetails() {
        activeDetailJob?.cancel()
        _state.update { it.copy(selectedItemDetails = null, loadingDetails = false) }
    }
}
