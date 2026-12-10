package com.emptysol.aeroplayer.domain.repository

import com.emptysol.aeroplayer.domain.model.CatalogItem

/**
 * Replaceable provider-agnostic contract for authorized catalog discovery and detail fetching.
 * Adding or swapping a documented, permitted provider requires no UI or database rewrite.
 */
interface CatalogRepository {

    suspend fun search(
        query: String,
        page: Int = 1,
        pageSize: Int = 30
    ): CatalogSearchPage

    suspend fun getDetails(
        sourceItemId: String
    ): CatalogItem?
}

data class CatalogSearchPage(
    val items: List<CatalogItem>,
    val totalFound: Int,
    val page: Int,
    val pageSize: Int
) {
    val hasMore: Boolean
        get() = items.isNotEmpty() && (page * pageSize) < totalFound
}
