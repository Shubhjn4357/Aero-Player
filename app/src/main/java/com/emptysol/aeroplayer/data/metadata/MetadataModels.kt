package com.emptysol.aeroplayer.data.metadata

import com.emptysol.aeroplayer.domain.model.MediaType

data class MetadataEpisodeCandidate(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val overview: String = "",
    val runtimeMinutes: Int = 0,
    val stillUrl: String = "",
    val airDate: String = ""
)

data class MetadataSeasonCandidate(
    val seasonNumber: Int,
    val title: String,
    val episodeCount: Int,
    val posterUrl: String = "",
    val episodes: List<MetadataEpisodeCandidate> = emptyList()
)

data class MetadataCandidate(
    val externalId: String,
    val providerId: String,
    val title: String,
    val originalTitle: String = title,
    val releaseYear: Int? = null,
    val mediaType: MediaType = MediaType.MOVIE,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val synopsis: String = "",
    val rating: Float = 0f,
    val runtimeMinutes: Int = 0,
    val genres: List<String> = emptyList(),
    val totalEpisodes: Int? = null,
    val seasons: List<MetadataSeasonCandidate> = emptyList()
)

data class ScoredMetadataCandidate(
    val candidate: MetadataCandidate,
    val similarityScore: Float,
    val yearMatched: Boolean,
    val episodeCountMatched: Boolean,
    val finalConfidence: Float
)

enum class MetadataMatchStatus {
    AUTO_ACCEPTED,
    AMBIGUOUS_NEEDS_USER_SELECTION,
    NO_MATCH
}

data class MetadataMatchResult(
    val status: MetadataMatchStatus,
    val selectedCandidate: ScoredMetadataCandidate?,
    val candidates: List<ScoredMetadataCandidate>,
    val extractedTitle: String,
    val normalizedTitle: String,
    val extractedYear: Int?
)

interface MetadataProvider {
    val providerId: String
    val displayName: String

    fun isAvailable(): Boolean = true

    suspend fun searchCandidates(
        normalizedTitle: String,
        year: Int?,
        mediaType: MediaType
    ): List<MetadataCandidate>

    suspend fun fetchFullMetadata(
        externalId: String,
        mediaType: MediaType
    ): MetadataCandidate?
}
