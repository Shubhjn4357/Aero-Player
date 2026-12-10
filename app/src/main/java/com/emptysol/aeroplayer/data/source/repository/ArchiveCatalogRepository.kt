package com.emptysol.aeroplayer.data.source.repository

import com.emptysol.aeroplayer.data.source.mapper.ArchiveMapper
import com.emptysol.aeroplayer.data.source.network.ArchiveApi
import com.emptysol.aeroplayer.domain.model.CatalogItem
import com.emptysol.aeroplayer.domain.model.LicenseStatus
import com.emptysol.aeroplayer.domain.repository.CatalogRepository
import com.emptysol.aeroplayer.domain.repository.CatalogSearchPage
import com.emptysol.aeroplayer.domain.repository.ICatalogueRepository

/**
 * Authorized Internet Archive implementation of [CatalogRepository].
 * Automatically normalizes, deduplicates, and persists discovered items into Room
 * when an [ICatalogueRepository] is provided.
 */
class ArchiveCatalogRepository(
    private val api: ArchiveApi = ArchiveApi(),
    private val catalogueRepository: ICatalogueRepository? = null
) : CatalogRepository {

    override suspend fun search(
        query: String,
        page: Int,
        pageSize: Int
    ): CatalogSearchPage {
        require(query.isNotBlank()) { "Search query cannot be blank" }
        require(page >= 1) { "Page must be >= 1" }

        val response = api.search(
            query = query,
            page = page,
            pageSize = pageSize
        )

        val mapped = response.response.docs.map(ArchiveMapper::toCatalogItem)

        // Persist discovered catalog records into local Room database for unified offline search
        catalogueRepository?.let { repo ->
            val mediaItems = mapped.map { ArchiveMapper.toDomainMediaAndReleases(it).first }
            if (mediaItems.isNotEmpty()) {
                runCatching {
                    repo.upsertDiscoveredBatch(
                        mediaItems = mediaItems,
                        releases = emptyList()
                    )
                }
            }
        }

        return CatalogSearchPage(
            items = mapped,
            totalFound = response.response.numFound,
            page = page,
            pageSize = pageSize
        )
    }

    override suspend fun getDetails(
        sourceItemId: String
    ): CatalogItem? {
        val metadata = api.getMetadata(sourceItemId)
        val itemMetadata = metadata.metadata ?: return null
        val safeLicense = itemMetadata.licenseurl?.takeIf(ArchiveMapper::isHttpsUrl)

        val base = CatalogItem(
            id = "archive:$sourceItemId",
            sourceId = ArchiveApi.SOURCE_ID,
            sourceItemId = sourceItemId,
            title = itemMetadata.title?.takeIf { it.isNotBlank() } ?: sourceItemId,
            description = itemMetadata.description,
            creator = itemMetadata.creator,
            year = itemMetadata.year?.toIntOrNull(),
            thumbnailUrl = "https://archive.org/services/img/$sourceItemId",
            detailUrl = "https://archive.org/details/$sourceItemId",
            licenseUrl = safeLicense,
            licenseStatus = if (safeLicense != null) LicenseStatus.UNVERIFIED else LicenseStatus.UNKNOWN,
            isLicenseVerified = false
        )

        val enriched = ArchiveMapper.attachFiles(base, metadata)

        // Persist full media + playable file releases into local Room catalog
        catalogueRepository?.let { repo ->
            val (media, releases) = ArchiveMapper.toDomainMediaAndReleases(enriched)
            runCatching {
                repo.upsertDiscoveredBatch(
                    mediaItems = listOf(media),
                    releases = releases
                )
            }
        }

        return enriched
    }
}
