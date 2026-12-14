package com.emptysol.aeroplayer.data.repository

import com.emptysol.aeroplayer.data.database.catalogue.*
import com.emptysol.aeroplayer.data.normalization.ReleaseFilenameParser
import com.emptysol.aeroplayer.domain.matching.CatalogueDeduplicator
import com.emptysol.aeroplayer.domain.model.*
import com.emptysol.aeroplayer.domain.repository.ICatalogueRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

/**
 * Phase 2 Room-Backed Catalogue Repository Implementation (`ICatalogueRepository`).
 *
 * Bridges raw discovery releases, filename normalization, 4-level deduplication,
 * FTS4 full-text search, TV Series/Seasons/Episodes hierarchy assembly, and user collections.
 */
class CatalogueRepository(
    private val catalogueDao: CatalogueDao
) : ICatalogueRepository {

    override fun observeCatalogueMedia(mediaType: MediaType?): Flow<List<MediaItem>> {
        val baseFlow = if (mediaType == null) {
            catalogueDao.observeAllMedia()
        } else {
            catalogueDao.observeMediaByType(mediaType.name)
        }
        return baseFlow.map { list -> list.map { it.toDomain() } }
    }

    override fun observeMediaAggregate(mediaId: String): Flow<MediaCatalogueAggregate?> {
        return catalogueDao.observeMediaWithRelations(mediaId).map { rel ->
            rel?.toDomainAggregate()
        }
    }

    override fun observeCollection(collectionType: CollectionType): Flow<List<MediaItem>> {
        return catalogueDao.observeCollectionMedia(collectionType.name).map { list ->
            list.map { it.toDomain() }
        }
    }

    override fun observeSources(): Flow<List<CatalogueSourceInfo>> {
        return catalogueDao.observeSources().map { list -> list.map { it.toDomain() } }
    }

    override fun observeDownloadJobs(): Flow<List<CatalogueDownloadJob>> {
        return catalogueDao.observeDownloadJobs().map { list -> list.map { it.toDomain() } }
    }

    override suspend fun searchCatalogueFts(
        query: String,
        mediaType: MediaType?,
        limit: Int
    ): List<MediaItem> {
        val sanitizedTokens = ReleaseFilenameParser.normalizeTitleForMatching(query)
            .split(' ')
            .filter { it.isNotBlank() }
        if (sanitizedTokens.isEmpty()) return emptyList()

        val ftsMatchExpression = sanitizedTokens.joinToString(" ") { "$it*" }
        val entities = if (mediaType == null) {
            catalogueDao.searchMediaFts(ftsMatchExpression, limit)
        } else {
            catalogueDao.searchMediaFtsByType(ftsMatchExpression, mediaType.name, limit)
        }
        return entities.map { it.toDomain() }
    }

    override suspend fun getMediaAggregate(mediaId: String): MediaCatalogueAggregate? {
        return catalogueDao.getMediaWithRelations(mediaId)?.toDomainAggregate()
    }

    override suspend fun findReleaseByInfoHash(infoHash: String): ReleaseItem? {
        val normalized = CatalogueDeduplicator.normalizeInfoHash(infoHash) ?: return null
        return catalogueDao.findReleaseByInfoHash(normalized)?.toDomain()
    }

    override suspend fun getReleasesForMedia(
        mediaId: String,
        season: Int?,
        episode: Int?
    ): List<ReleaseItem> {
        val entities = if (season != null && episode != null) {
            catalogueDao.getReleasesForEpisode(mediaId, season, episode)
        } else {
            catalogueDao.getReleasesForMedia(mediaId)
        }
        return CatalogueDeduplicator.deduplicateReleases(entities.map { it.toDomain() })
    }

    override suspend fun upsertDiscoveredBatch(
        mediaItems: List<MediaItem>,
        releases: List<ReleaseItem>,
        seriesDetails: List<SeriesDetail>,
        seasons: List<SeasonItem>,
        episodes: List<EpisodeItem>
    ) {
        val deduplicated = CatalogueDeduplicator.deduplicateCatalogueBatch(mediaItems, releases)

        // Merge with any pre-existing releases in Room for affected media IDs so alternative
        // qualities/editions already stored in Room are preserved and Level-1 infoHash duplicates merge.
        val allMergedReleases = mutableListOf<CatalogueReleaseEntity>()
        for (media in deduplicated.mediaItems) {
            val existingDbReleases = catalogueDao.getReleasesForMedia(media.id).map { it.toDomain() }
            val incomingForMedia = deduplicated.releasesByMediaId[media.id].orEmpty()
            val combinedReleases = CatalogueDeduplicator.deduplicateReleases(existingDbReleases + incomingForMedia)
            allMergedReleases.addAll(combinedReleases.map { it.toEntity() })
        }

        catalogueDao.upsertCatalogueBatchTransaction(
            mediaItems = deduplicated.mediaItems.map { it.toEntity() },
            seriesDetails = seriesDetails.map { it.toEntity() },
            seasons = seasons.map { it.toEntity() },
            episodes = episodes.map { it.toEntity() },
            releases = allMergedReleases
        )
    }

    override suspend fun ingestRawRelease(
        rawTitleOrFilename: String,
        sourceId: String,
        infoHash: String?,
        magnetOrTorrentUrl: String?,
        streamUrl: String?,
        fileSize: Long?,
        seeders: Int?,
        mediaTypeHint: MediaType?,
        authorized: Boolean
    ): Pair<MediaItem, ReleaseItem> {
        val parsed = ReleaseFilenameParser.parse(rawTitleOrFilename)
        val inferredType = mediaTypeHint ?: when {
            parsed.absoluteEpisode != null && parsed.releaseGroup != null -> MediaType.ANIME
            parsed.season != null || parsed.episode != null || parsed.isSeasonPack -> MediaType.TV_SERIES
            else -> MediaType.MOVIE
        }

        val mediaId = CatalogueDeduplicator.computeCanonicalMediaKey(
            title = parsed.title,
            year = parsed.year,
            mediaType = inferredType
        )
        val normHash = CatalogueDeduplicator.normalizeInfoHash(infoHash ?: magnetOrTorrentUrl)

        val seasonNumber = parsed.season ?: if (inferredType == MediaType.ANIME && parsed.episode != null) 1 else null
        val seasonId = seasonNumber?.let { "${mediaId}_s$it" }
        val episodeId = if (seasonId != null && parsed.episode != null && !parsed.isSeasonPack) {
            "${seasonId}_e${parsed.episode}"
        } else {
            null
        }

        val releaseId = when {
            normHash != null -> "rel_${normHash}_${seasonNumber ?: 0}_${parsed.episode ?: 0}"
            else -> "rel_${mediaId}_${sourceId}_${rawTitleOrFilename.hashCode().toUInt().toString(16)}"
        }

        val mediaItem = MediaItem(
            id = mediaId,
            metadataId = null,
            title = parsed.title,
            normalizedTitle = ReleaseFilenameParser.normalizeTitleForMatching(parsed.title),
            mediaType = inferredType,
            year = parsed.year,
            posterUrl = null,
            overview = null,
            matchConfidence = parsed.extractionConfidence
        )

        val releaseItem = ReleaseItem(
            id = releaseId,
            mediaId = mediaId,
            episodeId = episodeId,
            infoHash = normHash,
            sourceId = sourceId,
            title = parsed.title,
            rawFilename = parsed.originalFilename,
            season = seasonNumber,
            episode = parsed.episode,
            additionalEpisodes = parsed.additionalEpisodes,
            isSeasonPack = parsed.isSeasonPack,
            quality = parsed.resolution,
            codec = parsed.codec,
            container = parsed.container,
            audio = parsed.audio,
            hdrFormat = parsed.hdrFormat,
            edition = parsed.edition,
            releaseGroup = parsed.releaseGroup,
            fileSize = fileSize,
            seeders = seeders,
            streamUrl = streamUrl,
            magnetOrTorrentUrl = magnetOrTorrentUrl,
            extractionConfidence = parsed.extractionConfidence,
            authorized = authorized
        )

        val parsedEp = parsed.episode
        val autoSeasons = if (seasonNumber != null) {
            val sId = "${mediaId}_s$seasonNumber"
            listOf(
                SeasonItem(
                    id = sId,
                    mediaId = mediaId,
                    seasonNumber = seasonNumber,
                    title = if (seasonNumber == 0) "Specials" else "Season $seasonNumber",
                    isSpecialSeason = seasonNumber == 0 || parsed.isSpecialOrOva
                )
            )
        } else {
            emptyList()
        }

        val autoEpisodes = if (seasonNumber != null && parsedEp != null && !parsed.isSeasonPack) {
            val sId = "${mediaId}_s$seasonNumber"
            val allEpNumbers = listOf(parsedEp) + parsed.additionalEpisodes
            allEpNumbers.distinct().map { epNum ->
                val epKey = "${sId}_e$epNum"
                EpisodeItem(
                    id = epKey,
                    mediaId = mediaId,
                    seasonId = sId,
                    seasonNumber = seasonNumber,
                    episodeNumber = epNum,
                    absoluteEpisodeNumber = parsed.absoluteEpisode,
                    title = "Episode $epNum",
                    isSpecialOrOva = parsed.isSpecialOrOva
                )
            }
        } else {
            emptyList()
        }

        upsertDiscoveredBatch(
            mediaItems = listOf(mediaItem),
            releases = listOf(releaseItem),
            seasons = autoSeasons,
            episodes = autoEpisodes
        )

        return mediaItem to releaseItem
    }

    override suspend fun upsertSource(source: CatalogueSourceInfo) {
        catalogueDao.upsertSource(source.toEntity())
    }

    override suspend fun setSourceEnabled(sourceId: String, enabled: Boolean) {
        catalogueDao.setSourceEnabled(sourceId, enabled)
    }

    override suspend fun upsertDownloadJob(job: CatalogueDownloadJob) {
        catalogueDao.upsertDownloadJob(job.toEntity())
    }

    override suspend fun toggleCollectionEntry(
        mediaId: String,
        collectionType: CollectionType,
        userRating: Int?,
        notes: String?
    ) {
        val id = "${collectionType.name.lowercase(Locale.ROOT)}_$mediaId"
        catalogueDao.upsertCollectionEntry(
            CatalogueCollectionEntity(
                id = id,
                mediaId = mediaId,
                collectionType = collectionType.name,
                userRating = userRating,
                notes = notes
            )
        )
    }

    override suspend fun removeFromCollection(mediaId: String, collectionType: CollectionType) {
        catalogueDao.deleteCollectionEntry(mediaId, collectionType.name)
    }

    // -------------------------------------------------------------------------
    // Entity <-> Domain Mappers
    // -------------------------------------------------------------------------

    private fun CatalogueMediaEntity.toDomain(): MediaItem {
        val parsedType = runCatching { MediaType.valueOf(mediaType) }.getOrDefault(MediaType.MOVIE)
        return MediaItem(
            id = id,
            metadataId = metadataId,
            metadataProvider = metadataProvider,
            title = title,
            normalizedTitle = normalizedTitle,
            mediaType = parsedType,
            year = year,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            overview = overview,
            genres = genresCsv.split(',').map { it.trim() }.filter { it.isNotBlank() },
            rating = rating,
            runtimeMinutes = runtimeMinutes,
            studioOrNetwork = studioOrNetwork,
            matchConfidence = matchConfidence,
            isAmbiguousMatch = isAmbiguousMatch,
            updatedAtMs = updatedAtMs
        )
    }

    private fun MediaItem.toEntity(): CatalogueMediaEntity {
        return CatalogueMediaEntity(
            id = id,
            metadataId = metadataId,
            metadataProvider = metadataProvider,
            title = title,
            normalizedTitle = normalizedTitle.ifBlank { ReleaseFilenameParser.normalizeTitleForMatching(title) },
            mediaType = mediaType.name,
            year = year,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            overview = overview,
            genresCsv = genres.joinToString(","),
            rating = rating,
            runtimeMinutes = runtimeMinutes,
            studioOrNetwork = studioOrNetwork,
            matchConfidence = matchConfidence,
            isAmbiguousMatch = isAmbiguousMatch,
            updatedAtMs = updatedAtMs
        )
    }

    private fun SeriesDetail.toEntity(): CatalogueSeriesEntity {
        return CatalogueSeriesEntity(
            mediaId = mediaId,
            status = status,
            totalSeasons = totalSeasons,
            totalEpisodes = totalEpisodes,
            officialSite = officialSite,
            castCsv = castNames.joinToString(",")
        )
    }

    private fun CatalogueSeriesEntity.toDomain(): SeriesDetail {
        return SeriesDetail(
            mediaId = mediaId,
            status = status,
            totalSeasons = totalSeasons,
            totalEpisodes = totalEpisodes,
            officialSite = officialSite,
            castNames = castCsv.split(',').map { it.trim() }.filter { it.isNotBlank() }
        )
    }

    private fun SeasonItem.toEntity(): CatalogueSeasonEntity {
        return CatalogueSeasonEntity(
            id = id,
            mediaId = mediaId,
            seasonNumber = seasonNumber,
            title = title,
            overview = overview,
            posterUrl = posterUrl,
            episodeCount = episodeCount,
            airYear = airYear,
            isSpecialSeason = isSpecialSeason
        )
    }

    private fun CatalogueSeasonEntity.toDomain(): SeasonItem {
        return SeasonItem(
            id = id,
            mediaId = mediaId,
            seasonNumber = seasonNumber,
            title = title,
            overview = overview,
            posterUrl = posterUrl,
            episodeCount = episodeCount,
            airYear = airYear,
            isSpecialSeason = isSpecialSeason
        )
    }

    private fun EpisodeItem.toEntity(): CatalogueEpisodeEntity {
        return CatalogueEpisodeEntity(
            id = id,
            mediaId = mediaId,
            seasonId = seasonId,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            absoluteEpisodeNumber = absoluteEpisodeNumber,
            title = title,
            overview = overview,
            stillUrl = stillUrl,
            airDate = airDate,
            runtimeMinutes = runtimeMinutes,
            isSpecialOrOva = isSpecialOrOva
        )
    }

    private fun CatalogueEpisodeEntity.toDomain(): EpisodeItem {
        return EpisodeItem(
            id = id,
            mediaId = mediaId,
            seasonId = seasonId,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            absoluteEpisodeNumber = absoluteEpisodeNumber,
            title = title,
            overview = overview,
            stillUrl = stillUrl,
            airDate = airDate,
            runtimeMinutes = runtimeMinutes,
            isSpecialOrOva = isSpecialOrOva
        )
    }

    private fun ReleaseItem.toEntity(): CatalogueReleaseEntity {
        val normHash = CatalogueDeduplicator.normalizeInfoHash(infoHash ?: magnetOrTorrentUrl)
        return CatalogueReleaseEntity(
            id = id,
            mediaId = mediaId,
            episodeId = episodeId,
            infoHash = normHash,
            sourceId = sourceId,
            title = title,
            rawFilename = rawFilename,
            season = season,
            episode = episode,
            additionalEpisodesCsv = additionalEpisodes.joinToString(","),
            isSeasonPack = isSeasonPack,
            quality = quality,
            codec = codec,
            container = container,
            audio = audio,
            hdrFormat = hdrFormat,
            edition = edition,
            releaseGroup = releaseGroup,
            fileSize = fileSize,
            seeders = seeders,
            streamUrl = streamUrl,
            magnetOrTorrentUrl = magnetOrTorrentUrl,
            subtitleUrl = subtitleUrl,
            contentFingerprint = contentFingerprint,
            extractionConfidence = extractionConfidence,
            authorized = authorized,
            discoveredAtMs = discoveredAtMs
        )
    }

    private fun CatalogueReleaseEntity.toDomain(): ReleaseItem {
        return ReleaseItem(
            id = id,
            mediaId = mediaId,
            episodeId = episodeId,
            infoHash = infoHash,
            sourceId = sourceId,
            title = title,
            rawFilename = rawFilename,
            season = season,
            episode = episode,
            additionalEpisodes = additionalEpisodesCsv.split(',').mapNotNull { it.trim().toIntOrNull() },
            isSeasonPack = isSeasonPack,
            quality = quality,
            codec = codec,
            container = container,
            audio = audio,
            hdrFormat = hdrFormat,
            edition = edition,
            releaseGroup = releaseGroup,
            fileSize = fileSize,
            seeders = seeders,
            streamUrl = streamUrl,
            magnetOrTorrentUrl = magnetOrTorrentUrl,
            subtitleUrl = subtitleUrl,
            contentFingerprint = contentFingerprint,
            extractionConfidence = extractionConfidence,
            authorized = authorized,
            discoveredAtMs = discoveredAtMs
        )
    }

    private fun CatalogueSourceEntity.toDomain(): CatalogueSourceInfo {
        return CatalogueSourceInfo(
            sourceId = sourceId,
            displayName = displayName,
            category = category,
            endpointUrl = endpointUrl,
            enabled = enabled,
            timeoutMs = timeoutMs,
            rateLimitPerMinute = rateLimitPerMinute,
            isHealthy = isHealthy,
            lastLatencyMs = lastLatencyMs,
            lastCheckedAtMs = lastCheckedAtMs
        )
    }

    private fun CatalogueSourceInfo.toEntity(): CatalogueSourceEntity {
        return CatalogueSourceEntity(
            sourceId = sourceId,
            displayName = displayName,
            category = category,
            endpointUrl = endpointUrl,
            enabled = enabled,
            timeoutMs = timeoutMs,
            rateLimitPerMinute = rateLimitPerMinute,
            isHealthy = isHealthy,
            lastLatencyMs = lastLatencyMs,
            lastCheckedAtMs = lastCheckedAtMs
        )
    }

    private fun CatalogueDownloadJobEntity.toDomain(): CatalogueDownloadJob {
        return CatalogueDownloadJob(
            jobId = jobId,
            releaseId = releaseId,
            mediaId = mediaId,
            episodeId = episodeId,
            infoHash = infoHash,
            transportType = transportType,
            status = status,
            progress = progress,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            saveUriOrPath = saveUriOrPath,
            createdAtMs = createdAtMs,
            updatedAtMs = updatedAtMs
        )
    }

    private fun CatalogueDownloadJob.toEntity(): CatalogueDownloadJobEntity {
        return CatalogueDownloadJobEntity(
            jobId = jobId,
            releaseId = releaseId,
            mediaId = mediaId,
            episodeId = episodeId,
            infoHash = infoHash,
            transportType = transportType,
            status = status,
            progress = progress,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            saveUriOrPath = saveUriOrPath,
            createdAtMs = createdAtMs,
            updatedAtMs = updatedAtMs
        )
    }

    private fun CatalogueCollectionEntity.toDomain(): UserCollectionEntry {
        val parsedType = runCatching { CollectionType.valueOf(collectionType) }.getOrDefault(CollectionType.WATCHLIST)
        return UserCollectionEntry(
            id = id,
            mediaId = mediaId,
            collectionType = parsedType,
            userRating = userRating,
            notes = notes,
            addedAtMs = addedAtMs
        )
    }

    private fun CatalogueMediaWithRelations.toDomainAggregate(): MediaCatalogueAggregate {
        val domainMedia = media.toDomain()
        val allReleases = CatalogueDeduplicator.deduplicateReleases(releases.map { it.toDomain() })
        val domainSeasons = seasons.sortedBy { it.seasonNumber }.map { seasonEntity ->
            val domainSeason = seasonEntity.toDomain()
            val seasonEpisodes = episodes
                .filter { it.seasonId == seasonEntity.id || it.seasonNumber == seasonEntity.seasonNumber }
                .sortedBy { it.episodeNumber }
                .map { epEntity ->
                    val domainEp = epEntity.toDomain()
                    val epReleases = allReleases.filter { rel ->
                        rel.episodeId == domainEp.id ||
                            (rel.season == domainEp.seasonNumber &&
                                (rel.episode == domainEp.episodeNumber || rel.additionalEpisodes.contains(domainEp.episodeNumber)))
                    }
                    EpisodeWithReleases(
                        episode = domainEp,
                        releases = epReleases
                    )
                }
            val packReleases = allReleases.filter { rel ->
                rel.isSeasonPack && (rel.season == null || rel.season == domainSeason.seasonNumber)
            }
            SeasonWithEpisodesAndReleases(
                season = domainSeason,
                episodes = seasonEpisodes,
                seasonPackReleases = packReleases
            )
        }

        val directReleases = allReleases.filter { rel ->
            rel.season == null && rel.episode == null && !rel.isSeasonPack
        }

        return MediaCatalogueAggregate(
            media = domainMedia,
            seriesDetail = seriesDetail?.toDomain(),
            directReleases = if (directReleases.isNotEmpty() || domainSeasons.isNotEmpty()) directReleases else allReleases,
            seasons = domainSeasons,
            collections = collections.map { it.toDomain() }
        )
    }
}
