package com.emptysol.aeroplayer.data.source.repository

import com.emptysol.aeroplayer.data.database.catalogue.CatalogueMetadataProvenanceEntity
import com.emptysol.aeroplayer.data.database.catalogue.MediaHubDao
import com.emptysol.aeroplayer.data.metadata.MetadataMatchingPipeline
import com.emptysol.aeroplayer.data.sources.DiscoverySource
import com.emptysol.aeroplayer.data.sources.SearchFilters
import com.emptysol.aeroplayer.data.sources.SourceItem
import com.emptysol.aeroplayer.domain.identity.IdentityCandidate
import com.emptysol.aeroplayer.domain.identity.IdentityDecision
import com.emptysol.aeroplayer.domain.identity.IncomingIdentityRequest
import com.emptysol.aeroplayer.domain.identity.MediaIdentityResolver
import com.emptysol.aeroplayer.domain.model.CatalogFile
import com.emptysol.aeroplayer.domain.model.CatalogItem
import com.emptysol.aeroplayer.domain.model.LicenseStatus
import com.emptysol.aeroplayer.domain.model.MediaCategory
import com.emptysol.aeroplayer.domain.model.MediaType
import com.emptysol.aeroplayer.domain.policy.RightsVerificationPolicy
import com.emptysol.aeroplayer.domain.repository.CatalogRepository
import com.emptysol.aeroplayer.domain.repository.CatalogSearchPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope

/**
 * Bridges any authorized [DiscoverySource] (Blender Studio, Public Domain Cinema, AniList, TMDB)
 * into the replaceable [CatalogRepository] interface.
 */
class DiscoverySourceCatalogAdapter(
    private val source: DiscoverySource
) : CatalogRepository {

    override suspend fun search(query: String, page: Int, pageSize: Int): CatalogSearchPage {
        val res = source.search(
            query = query,
            filters = SearchFilters(page = page, pageSize = pageSize)
        )
        val mapped = res.items.map(::mapSourceItem)
        return CatalogSearchPage(
            items = mapped,
            totalFound = res.totalFound.coerceAtLeast(mapped.size),
            page = page,
            pageSize = pageSize
        )
    }

    override suspend fun getDetails(sourceItemId: String): CatalogItem? {
        val item = source.getDetails(sourceItemId) ?: return null
        return mapSourceItem(item)
    }

    private fun mapSourceItem(src: SourceItem): CatalogItem {
        val category = when (src.mediaType) {
            MediaType.MOVIE, MediaType.SHORT_FILM -> MediaCategory.MOVIE
            MediaType.TV_SERIES -> MediaCategory.TV
            MediaType.ANIME -> MediaCategory.ANIME
            MediaType.DOCUMENTARY -> MediaCategory.DOCUMENTARY
        }
        val files = buildList {
            if (!src.streamUrl.isNullOrBlank()) {
                add(
                    CatalogFile(
                        name = src.rawReleaseFilename.ifBlank { "${src.title}.mp4" },
                        sizeBytes = src.fileSizeBytes,
                        format = src.quality ?: src.container,
                        downloadUrl = src.streamUrl,
                        streamUrl = src.streamUrl
                    )
                )
            }
            if (!src.subtitleUrl.isNullOrBlank()) {
                add(
                    CatalogFile(
                        name = "${src.title}.srt",
                        format = "SubRip",
                        downloadUrl = src.subtitleUrl,
                        streamUrl = null
                    )
                )
            }
        }

        val rawItem = CatalogItem(
            id = "${src.sourceId}:${src.itemId}",
            sourceId = src.sourceId,
            sourceItemId = src.itemId,
            title = src.title,
            description = src.overview,
            category = category,
            year = src.year,
            thumbnailUrl = src.posterUrl,
            detailUrl = null,
            downloadUrl = src.streamUrl,
            streamUrl = src.streamUrl,
            torrentFileUrl = src.magnetOrTorrentUrl?.takeIf { it.startsWith("https://") && it.endsWith(".torrent") },
            magnetUri = src.magnetOrTorrentUrl?.takeIf { it.startsWith("magnet:") && src.authorized },
            licenseUrl = if (src.sourceId == "blender_studio") "https://creativecommons.org/licenses/by/3.0/" else null,
            licenseStatus = if (src.authorized) LicenseStatus.VERIFIED else LicenseStatus.UNVERIFIED,
            isLicenseVerified = src.authorized,
            files = files
        )
        return RightsVerificationPolicy.applyPolicy(rawItem)
    }
}

/**
 * Phase 5, 6 & 12: Multi-Provider Catalog Registry + Parallel Aggregation + Deduplication + Metadata Enrichment.
 * - Queries all registered authorized [CatalogRepository] providers concurrently under `supervisorScope`
 *   so one provider failure never aborts others.
 * - Deduplicates cross-source duplicates via [MediaIdentityResolver] while merging files & best artwork.
 * - Applies [RightsVerificationPolicy] and optional TMDB/AniList/Jikan/TVMaze metadata enrichment.
 */
class MultiSourceCatalogRepository(
    private val providers: List<CatalogRepository>,
    private val identityResolver: MediaIdentityResolver = MediaIdentityResolver(),
    private val metadataPipeline: MetadataMatchingPipeline? = null,
    private val mediaHubDao: MediaHubDao? = null
) : CatalogRepository {

    override suspend fun search(
        query: String,
        page: Int,
        pageSize: Int
    ): CatalogSearchPage = supervisorScope {
        require(query.isNotBlank()) { "Search query cannot be blank" }
        require(page >= 1) { "Page must be >= 1" }

        val perProviderResults = providers.map { provider ->
            async {
                try {
                    provider.search(query = query, page = page, pageSize = pageSize)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    CatalogSearchPage(emptyList(), 0, page, pageSize)
                }
            }
        }.awaitAll()

        val allItems = perProviderResults.flatMap { it.items }
            .map(RightsVerificationPolicy::applyPolicy)

        val deduplicated = deduplicateCatalogItems(allItems)
        val totalFound = perProviderResults.sumOf { it.totalFound }.coerceAtLeast(deduplicated.size)

        CatalogSearchPage(
            items = deduplicated,
            totalFound = totalFound,
            page = page,
            pageSize = pageSize
        )
    }

    override suspend fun getDetails(sourceItemId: String): CatalogItem? {
        for (provider in providers) {
            val found = try {
                provider.getDetails(sourceItemId)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            }
            if (found != null) {
                val policyEvaluated = RightsVerificationPolicy.applyPolicy(found)
                return enrichWithMetadata(policyEvaluated)
            }
        }
        return null
    }

    /**
     * Enriches a [CatalogItem] using TMDB, AniList, Jikan, and TVMaze via [MetadataMatchingPipeline]
     * and persists field provenance to Room when available.
     */
    suspend fun enrichWithMetadata(item: CatalogItem): CatalogItem {
        val pipeline = metadataPipeline ?: return item
        val mediaType = when (item.category) {
            MediaCategory.ANIME -> MediaType.ANIME
            MediaCategory.TV -> MediaType.TV_SERIES
            MediaCategory.DOCUMENTARY -> MediaType.DOCUMENTARY
            else -> MediaType.MOVIE
        }

        val match = runCatching {
            pipeline.resolveForRelease(
                rawTitleOrFilename = item.title,
                hintedYear = item.year,
                hintedMediaType = mediaType
            )
        }.getOrNull() ?: return item

        val best = match.selectedCandidate ?: return item
        val cand = best.candidate

        // Record metadata provenance into Room (Phase 6)
        mediaHubDao?.let { dao ->
            val now = System.currentTimeMillis()
            val ttlMs = 7L * 24 * 60 * 60 * 1000L
            runCatching {
                dao.upsertMetadataProvenance(
                    listOf(
                        CatalogueMetadataProvenanceEntity(
                            id = "prov_${item.id}_metadata",
                            mediaId = item.id,
                            fieldName = "overview_poster",
                            providerId = cand.providerId,
                            confidence = best.finalConfidence,
                            updatedAtMs = now,
                            expiresAtMs = now + ttlMs
                        )
                    )
                )
            }
        }

        return item.copy(
            title = cand.title.ifBlank { item.title },
            description = cand.synopsis.ifBlank { item.description },
            year = cand.releaseYear ?: item.year,
            thumbnailUrl = cand.posterUrl.ifBlank { item.thumbnailUrl }
        )
    }

    private fun deduplicateCatalogItems(items: List<CatalogItem>): List<CatalogItem> {
        val canonicalList = mutableListOf<CatalogItem>()
        val identityCandidates = mutableListOf<IdentityCandidate>()

        for (item in items) {
            val mediaType = when (item.category) {
                MediaCategory.ANIME -> MediaType.ANIME
                MediaCategory.TV -> MediaType.TV_SERIES
                MediaCategory.DOCUMENTARY -> MediaType.DOCUMENTARY
                else -> MediaType.MOVIE
            }
            val decision = identityResolver.resolve(
                incoming = IncomingIdentityRequest(
                    title = item.title,
                    mediaType = mediaType,
                    year = item.year,
                    sourceId = item.sourceId
                ),
                existingCandidates = identityCandidates
            )

            val matchedMediaId = when (decision) {
                is IdentityDecision.ExactExternalMatch -> decision.mediaId
                is IdentityDecision.AutoMerge -> decision.mediaId
                else -> null
            }

            val existingIdx = matchedMediaId?.let { id -> canonicalList.indexOfFirst { it.id == id } } ?: -1
            if (existingIdx >= 0) {
                val existing = canonicalList[existingIdx]
                val mergedFiles = (existing.files + item.files).distinctBy { it.downloadUrl ?: it.name }
                canonicalList[existingIdx] = existing.copy(
                    description = existing.description ?: item.description,
                    thumbnailUrl = existing.thumbnailUrl ?: item.thumbnailUrl,
                    streamUrl = existing.streamUrl ?: item.streamUrl,
                    downloadUrl = existing.downloadUrl ?: item.downloadUrl,
                    licenseUrl = existing.licenseUrl ?: item.licenseUrl,
                    isLicenseVerified = existing.isLicenseVerified || item.isLicenseVerified,
                    licenseStatus = if (existing.isLicenseVerified || item.isLicenseVerified) {
                        LicenseStatus.VERIFIED
                    } else {
                        existing.licenseStatus
                    },
                    files = mergedFiles
                )
            } else {
                canonicalList += item
                identityCandidates += IdentityCandidate(
                    mediaId = item.id,
                    title = item.title,
                    mediaType = mediaType,
                    year = item.year
                )
            }
        }
        return canonicalList
    }
}
