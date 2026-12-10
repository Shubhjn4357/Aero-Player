package com.emptysol.aeroplayer.data.metadata

import com.emptysol.aeroplayer.data.normalization.ReleaseFilenameParser
import com.emptysol.aeroplayer.domain.matching.CatalogueDeduplicator
import com.emptysol.aeroplayer.domain.model.EpisodeItem
import com.emptysol.aeroplayer.domain.model.MediaCatalogueAggregate
import com.emptysol.aeroplayer.domain.model.MediaItem
import com.emptysol.aeroplayer.domain.model.MediaType
import com.emptysol.aeroplayer.domain.model.SeasonItem
import com.emptysol.aeroplayer.domain.model.SeriesDetail
import com.emptysol.aeroplayer.domain.repository.ICatalogueRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 9-Step Metadata Intelligence & Matching Pipeline (Specification Section 3.B):
 *  1. Extract clean title from release filename
 *  2. Normalize punctuation, accents, Roman numerals, and aliases
 *  3. Identify release year
 *  4. Search metadata provider(s)
 *  5. Compute title similarity score
 *  6. Compare year and episode count
 *  7. Rank candidate matches
 *  8. Accept high-confidence matches automatically (>= autoAcceptThreshold)
 *  9. Return candidate list when confidence is ambiguous, plus support manual user selection
 */
class MetadataMatchingPipeline(
    private val providers: List<MetadataProvider>,
    private val catalogueRepository: ICatalogueRepository? = null,
    private val autoAcceptThreshold: Float = 0.80f,
    private val minCandidateThreshold: Float = 0.42f,
    private val clearMarginDifference: Float = 0.08f,
    private val perProviderTimeoutMs: Long = 5_000L
) {

    /**
     * Executes Steps 1–9 for a raw release filename or media title.
     */
    suspend fun resolveForRelease(
        rawTitleOrFilename: String,
        hintedYear: Int? = null,
        hintedMediaType: MediaType? = null,
        expectedEpisodeCount: Int? = null,
        targetMediaIdToEnrich: String? = null
    ): MetadataMatchResult = coroutineScope {
        // Step 1: Extract clean title from release filename
        val parsed = ReleaseFilenameParser.parse(rawTitleOrFilename)
        val extractedTitle = parsed.title.ifBlank { rawTitleOrFilename.trim() }

        // Step 2: Normalize punctuation, accents, Roman numerals, and aliases
        val normalizedTitle = normalizeTitleForMatching(extractedTitle)

        // Step 3: Identify release year
        val extractedYear = hintedYear ?: parsed.year
        val inferredType = when {
            parsed.absoluteEpisode != null || parsed.isSpecialOrOva -> MediaType.ANIME
            parsed.season != null || parsed.episode != null || parsed.isSeasonPack -> MediaType.TV_SERIES
            else -> MediaType.MOVIE
        }
        val targetType = hintedMediaType ?: inferredType

        // Step 4: Search metadata provider(s) concurrently with timeout & error isolation
        val activeProviders = providers.filter { it.isAvailable() }
        val rawCandidates = activeProviders.map { provider ->
            async {
                runCatching {
                    withTimeoutOrNull(perProviderTimeoutMs) {
                        provider.searchCandidates(normalizedTitle, extractedYear, targetType)
                    }.orEmpty()
                }.getOrDefault(emptyList())
            }
        }.awaitAll().flatten()

        if (rawCandidates.isEmpty()) {
            return@coroutineScope MetadataMatchResult(
                status = MetadataMatchStatus.NO_MATCH,
                selectedCandidate = null,
                candidates = emptyList(),
                extractedTitle = extractedTitle,
                normalizedTitle = normalizedTitle,
                extractedYear = extractedYear
            )
        }

        // Steps 5 & 6: Compute title similarity score and compare year + episode count
        val scoredCandidates = rawCandidates
            .map { candidate ->
                scoreCandidate(
                    candidate = candidate,
                    normalizedQueryTitle = normalizedTitle,
                    extractedYear = extractedYear,
                    expectedEpisodeCount = expectedEpisodeCount ?: parsed.episode ?: parsed.absoluteEpisode
                )
            }
            .filter { it.finalConfidence >= minCandidateThreshold }
            // Step 7: Rank candidate matches (deduplicating identical externalId)
            .distinctBy { "${it.candidate.providerId}:${it.candidate.externalId}" }
            .sortedByDescending { it.finalConfidence }

        if (scoredCandidates.isEmpty()) {
            return@coroutineScope MetadataMatchResult(
                status = MetadataMatchStatus.NO_MATCH,
                selectedCandidate = null,
                candidates = emptyList(),
                extractedTitle = extractedTitle,
                normalizedTitle = normalizedTitle,
                extractedYear = extractedYear
            )
        }

        val top = scoredCandidates.first()
        val runnerUp = scoredCandidates.getOrNull(1)
        val hasClearLead = runnerUp == null ||
            (top.finalConfidence - runnerUp.finalConfidence) >= clearMarginDifference ||
            (top.similarityScore >= 0.96f && top.yearMatched)

        // Step 8 & 9: Auto-accept high-confidence matches; return candidate list when ambiguous
        val status = if (top.finalConfidence >= autoAcceptThreshold && hasClearLead) {
            MetadataMatchStatus.AUTO_ACCEPTED
        } else {
            MetadataMatchStatus.AMBIGUOUS_NEEDS_USER_SELECTION
        }

        val selected = if (status == MetadataMatchStatus.AUTO_ACCEPTED) top else null
        if (selected != null && targetMediaIdToEnrich != null) {
            applyCandidateToCatalogue(
                mediaId = targetMediaIdToEnrich,
                candidate = selected.candidate,
                confidence = selected.finalConfidence,
                isAmbiguous = false
            )
        } else if (status == MetadataMatchStatus.AMBIGUOUS_NEEDS_USER_SELECTION && targetMediaIdToEnrich != null) {
            markCatalogueAmbiguous(targetMediaIdToEnrich, top.finalConfidence)
        }

        MetadataMatchResult(
            status = status,
            selectedCandidate = selected,
            candidates = scoredCandidates,
            extractedTitle = extractedTitle,
            normalizedTitle = normalizedTitle,
            extractedYear = extractedYear
        )
    }

    /**
     * Allows manual user selection when confidence was ambiguous (Step 9).
     */
    suspend fun applyManualMatch(
        mediaId: String,
        candidate: MetadataCandidate
    ): MediaCatalogueAggregate? {
        val provider = providers.firstOrNull { it.providerId == candidate.providerId && it.isAvailable() }
        val enrichedCandidate = runCatching {
            provider?.fetchFullMetadata(candidate.externalId, candidate.mediaType)
        }.getOrNull() ?: candidate

        return applyCandidateToCatalogue(
            mediaId = mediaId,
            candidate = enrichedCandidate,
            confidence = 1.0f,
            isAmbiguous = false
        )
    }

    private suspend fun markCatalogueAmbiguous(mediaId: String, topConfidence: Float) {
        val repo = catalogueRepository ?: return
        val existing = repo.getMediaAggregate(mediaId) ?: return
        val updated = existing.media.copy(
            matchConfidence = topConfidence,
            isAmbiguousMatch = true,
            updatedAtMs = System.currentTimeMillis()
        )
        repo.upsertDiscoveredBatch(
            mediaItems = listOf(updated),
            releases = emptyList()
        )
    }

    private suspend fun applyCandidateToCatalogue(
        mediaId: String,
        candidate: MetadataCandidate,
        confidence: Float,
        isAmbiguous: Boolean
    ): MediaCatalogueAggregate? {
        val repo = catalogueRepository ?: return null
        val existing = repo.getMediaAggregate(mediaId)
        val baseMedia = existing?.media ?: MediaItem(
            id = mediaId,
            metadataId = candidate.externalId,
            metadataProvider = candidate.providerId,
            title = candidate.title,
            normalizedTitle = ReleaseFilenameParser.normalizeTitleForMatching(candidate.title),
            mediaType = candidate.mediaType,
            year = candidate.releaseYear,
            posterUrl = candidate.posterUrl.ifBlank { null },
            overview = candidate.synopsis.ifBlank { null }
        )

        val updatedMedia = baseMedia.copy(
            metadataId = candidate.externalId.ifBlank { baseMedia.metadataId },
            metadataProvider = candidate.providerId.ifBlank { baseMedia.metadataProvider },
            title = candidate.title.ifBlank { baseMedia.title },
            normalizedTitle = ReleaseFilenameParser.normalizeTitleForMatching(candidate.title.ifBlank { baseMedia.title }),
            mediaType = candidate.mediaType,
            year = candidate.releaseYear ?: baseMedia.year,
            posterUrl = candidate.posterUrl.ifBlank { baseMedia.posterUrl },
            backdropUrl = candidate.backdropUrl.ifBlank { baseMedia.backdropUrl },
            overview = candidate.synopsis.ifBlank { baseMedia.overview },
            genres = if (candidate.genres.isNotEmpty()) candidate.genres else baseMedia.genres,
            rating = if (candidate.rating > 0f) candidate.rating else baseMedia.rating,
            runtimeMinutes = if (candidate.runtimeMinutes > 0) candidate.runtimeMinutes else baseMedia.runtimeMinutes,
            matchConfidence = confidence,
            isAmbiguousMatch = isAmbiguous,
            updatedAtMs = System.currentTimeMillis()
        )

        val seasonsToUpsert = mutableListOf<SeasonItem>()
        val episodesToUpsert = mutableListOf<EpisodeItem>()

        candidate.seasons.forEach { s ->
            val seasonId = "${mediaId}_s${s.seasonNumber}"
            seasonsToUpsert += SeasonItem(
                id = seasonId,
                mediaId = mediaId,
                seasonNumber = s.seasonNumber,
                title = s.title,
                posterUrl = s.posterUrl.ifBlank { updatedMedia.posterUrl },
                episodeCount = max(s.episodeCount, s.episodes.size)
            )
            s.episodes.forEach { ep ->
                val epId = "${seasonId}_e${ep.episodeNumber}"
                episodesToUpsert += EpisodeItem(
                    id = epId,
                    mediaId = mediaId,
                    seasonId = seasonId,
                    seasonNumber = ep.seasonNumber,
                    episodeNumber = ep.episodeNumber,
                    title = ep.title,
                    overview = ep.overview.ifBlank { null },
                    stillUrl = ep.stillUrl.ifBlank { null },
                    airDate = ep.airDate.ifBlank { null },
                    runtimeMinutes = ep.runtimeMinutes.takeIf { it > 0 }
                )
            }
        }

        val seriesDetailsList = if (updatedMedia.mediaType == MediaType.TV_SERIES || updatedMedia.mediaType == MediaType.ANIME) {
            listOf(
                SeriesDetail(
                    mediaId = mediaId,
                    totalSeasons = max(seasonsToUpsert.size, existing?.seriesDetail?.totalSeasons ?: 1),
                    totalEpisodes = candidate.totalEpisodes
                        ?: seasonsToUpsert.sumOf { it.episodeCount }.takeIf { it > 0 }
                        ?: existing?.seriesDetail?.totalEpisodes ?: 0
                )
            )
        } else emptyList()

        repo.upsertDiscoveredBatch(
            mediaItems = listOf(updatedMedia),
            releases = emptyList(),
            seriesDetails = seriesDetailsList,
            seasons = seasonsToUpsert,
            episodes = episodesToUpsert
        )

        return repo.getMediaAggregate(mediaId)
    }

    companion object {
        private val ROMAN_NUMERALS = mapOf(
            "ii" to "2",
            "iii" to "3",
            "iv" to "4",
            "vi" to "6",
            "vii" to "7",
            "viii" to "8",
            "ix" to "9"
        )

        /**
         * Step 2: Normalizes accents, punctuation, Roman numerals, and common articles.
         */
        fun normalizeTitleForMatching(rawTitle: String): String {
            val deaccented = Normalizer.normalize(rawTitle, Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            val tokens = deaccented
                .lowercase()
                .replace("&", " and ")
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .trim()
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }
                .map { token -> ROMAN_NUMERALS[token] ?: token }
            return tokens.joinToString(" ")
        }

        /**
         * Steps 5 & 6: Computes title similarity score and combines year + episode count signals.
         */
        fun scoreCandidate(
            candidate: MetadataCandidate,
            normalizedQueryTitle: String,
            extractedYear: Int?,
            expectedEpisodeCount: Int?
        ): ScoredMetadataCandidate {
            val normPrimary = normalizeTitleForMatching(candidate.title)
            val normOriginal = normalizeTitleForMatching(candidate.originalTitle)

            val simPrimary = computeTitleSimilarity(normalizedQueryTitle, normPrimary)
            val simOriginal = computeTitleSimilarity(normalizedQueryTitle, normOriginal)
            val similarityScore = max(simPrimary, simOriginal)

            val yearDelta = if (extractedYear != null && candidate.releaseYear != null) {
                abs(extractedYear - candidate.releaseYear)
            } else null

            val yearMatched = yearDelta == 0
            val yearBonus = when {
                yearDelta == null -> 0.0f
                yearDelta == 0 -> 0.14f
                yearDelta == 1 -> 0.06f
                else -> -0.18f
            }

            val totalEps = candidate.totalEpisodes ?: candidate.seasons.sumOf { it.episodeCount }.takeIf { it > 0 }
            val episodeCountMatched = expectedEpisodeCount != null && totalEps != null && expectedEpisodeCount <= totalEps
            val episodeBonus = when {
                expectedEpisodeCount == null || totalEps == null -> 0.0f
                expectedEpisodeCount <= totalEps -> 0.06f
                else -> -0.10f
            }

            val finalConfidence = (similarityScore * 0.85f + yearBonus + episodeBonus).coerceIn(0.0f, 1.0f)

            return ScoredMetadataCandidate(
                candidate = candidate,
                similarityScore = similarityScore,
                yearMatched = yearMatched,
                episodeCountMatched = episodeCountMatched,
                finalConfidence = finalConfidence
            )
        }

        fun computeTitleSimilarity(a: String, b: String): Float {
            if (a.isBlank() || b.isBlank()) return 0f
            if (a == b) return 1.0f

            val tokensA = a.split(" ").filter { it.isNotBlank() }.toSet()
            val tokensB = b.split(" ").filter { it.isNotBlank() }.toSet()
            val intersection = tokensA.intersect(tokensB).size.toFloat()
            val union = tokensA.union(tokensB).size.toFloat().coerceAtLeast(1f)
            val jaccard = intersection / union

            val editDistance = levenshteinDistance(a, b)
            val maxLen = max(a.length, b.length).toFloat().coerceAtLeast(1f)
            val levenshteinSim = (1f - (editDistance / maxLen)).coerceIn(0f, 1f)

            val prefixBonus = if (b.startsWith(a) || a.startsWith(b)) 0.08f else 0f
            return ((jaccard * 0.55f) + (levenshteinSim * 0.45f) + prefixBonus).coerceIn(0f, 1f)
        }

        private fun levenshteinDistance(lhs: String, rhs: String): Int {
            if (lhs == rhs) return 0
            if (lhs.isEmpty()) return rhs.length
            if (rhs.isEmpty()) return lhs.length

            var cost = IntArray(rhs.length + 1) { it }
            var newCost = IntArray(rhs.length + 1)

            for (i in 1..lhs.length) {
                newCost[0] = i
                for (j in 1..rhs.length) {
                    val match = if (lhs[i - 1] == rhs[j - 1]) 0 else 1
                    val costReplace = cost[j - 1] + match
                    val costInsert = cost[j] + 1
                    val costDelete = newCost[j - 1] + 1
                    newCost[j] = min(min(costInsert, costDelete), costReplace)
                }
                val swap = cost
                cost = newCost
                newCost = swap
            }
            return cost[rhs.length]
        }
    }
}
