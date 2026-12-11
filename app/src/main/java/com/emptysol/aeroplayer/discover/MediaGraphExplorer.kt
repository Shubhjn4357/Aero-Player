package com.emptysol.aeroplayer.discover

import com.emptysol.aeroplayer.core.LayerDispatchers
import com.emptysol.aeroplayer.domain.identity.TitleNormalizer
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class MediaRelationType(val label: String) {
    PREQUEL("Prequel"),
    SEQUEL("Sequel"),
    SIDE_STORY("Side Story"),
    SPIN_OFF("Spin-Off"),
    PARENT("Parent"),
    ADAPTATION("Adaptation"),
    SIMILAR("Similar")
}

data class MediaRelationNode(
    val id: String,
    val title: String,
    val relationType: MediaRelationType,
    val year: Int? = null,
    val formatLabel: String? = null,
    val posterUrl: String? = null,
    val rating: Float? = null
)

data class MediaCastCredit(
    val id: String,
    val characterName: String,
    val actorName: String,
    val roleLabel: String = "Main",
    val avatarUrl: String? = null
)

data class MediaGraphSnapshot(
    val queryTitle: String,
    val studios: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val relations: List<MediaRelationNode> = emptyList(),
    val recommendations: List<MediaRelationNode> = emptyList(),
    val cast: List<MediaCastCredit> = emptyList(),
    val providerName: String = "Catalog Graph"
) {
    val hasRichGraph: Boolean
        get() = studios.isNotEmpty() || relations.isNotEmpty() || recommendations.isNotEmpty() || cast.isNotEmpty()
}

/**
 * Fetches interactive franchise relations, cast/voice actors, studio credits, and similar
 * recommendations from keyless public APIs (AniList GraphQL & TVMaze) plus local catalog similarity.
 */
class MediaGraphRepository(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(9, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
    private val aniListPostOverride: (suspend (String) -> String)? = null,
    private val tvMazeGetOverride: (suspend (String) -> String)? = null
) {
    private val cache = ConcurrentHashMap<String, MediaGraphSnapshot>()

    suspend fun loadGraphForItem(
        item: DiscoverItem,
        catalogPool: List<DiscoverItem> = emptyList()
    ): MediaGraphSnapshot = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        val cacheKey = TitleNormalizer.normalize(item.title)
        cache[cacheKey]?.let { return@withContext it }

        val localSimilar = computeLocalSimilarRecommendations(item, catalogPool)
        val localStudios = inferStudiosFromItem(item)

        val remote = if (item.isAnime || item.category == DiscoverCategory.ANIME || item.category == DiscoverCategory.INDIE_ANIMATION) {
            runCatching { fetchAniListGraph(item.title) }.getOrNull()
                ?: runCatching { fetchTvMazeGraph(item.title) }.getOrNull()
        } else {
            runCatching { fetchTvMazeGraph(item.title) }.getOrNull()
                ?: runCatching { fetchAniListGraph(item.title) }.getOrNull()
        }

        val mergedRelations = (remote?.relations.orEmpty() + item.relatedFranchiseTitles.mapIndexed { idx, relTitle ->
            MediaRelationNode(
                id = "local_rel_$idx",
                title = relTitle,
                relationType = MediaRelationType.SIDE_STORY
            )
        }).distinctBy { TitleNormalizer.normalize(it.title) }

        val mergedRecs = (remote?.recommendations.orEmpty() + localSimilar)
            .filterNot { TitleNormalizer.normalize(it.title) == cacheKey }
            .distinctBy { TitleNormalizer.normalize(it.title) }
            .take(10)

        val mergedStudios = (remote?.studios.orEmpty() + localStudios)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        val mergedGenres = (remote?.genres.orEmpty() + item.genres)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        val snapshot = MediaGraphSnapshot(
            queryTitle = item.title,
            studios = mergedStudios,
            genres = mergedGenres,
            relations = mergedRelations,
            recommendations = mergedRecs,
            cast = remote?.cast.orEmpty(),
            providerName = remote?.providerName ?: "Catalog Graph"
        )
        cache[cacheKey] = snapshot
        snapshot
    }

    private suspend fun fetchAniListGraph(title: String): MediaGraphSnapshot? {
        val gql = """
            query (${'$'}search: String) {
              Media(search: ${'$'}search, sort: SEARCH_MATCH) {
                id
                title { english romaji }
                genres
                studios(isMain: true) { nodes { name } }
                relations {
                  edges {
                    relationType
                    node {
                      id
                      title { english romaji }
                      format
                      seasonYear
                      averageScore
                      coverImage { large }
                    }
                  }
                }
                recommendations(sort: RATING_DESC, perPage: 8) {
                  nodes {
                    mediaRecommendation {
                      id
                      title { english romaji }
                      format
                      seasonYear
                      averageScore
                      coverImage { large }
                    }
                  }
                }
                characters(sort: ROLE, perPage: 8) {
                  edges {
                    role
                    node {
                      id
                      name { full }
                      image { medium }
                    }
                    voiceActors(language: JAPANESE) {
                      name { full }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val payload = JSONObject().apply {
            put("query", gql)
            put("variables", JSONObject().apply { put("search", title) })
        }.toString()

        val body = if (aniListPostOverride != null) {
            aniListPostOverride.invoke(payload)
        } else {
            val req = Request.Builder()
                .url("https://graphql.anilist.co")
                .header("Accept", "application/json")
                .header("User-Agent", "AeroPlayer/${com.emptysol.aeroplayer.BuildConfig.VERSION_NAME}")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string().orEmpty()
            }
        }
        return parseAniListGraphResponse(title, body)
    }

    private suspend fun fetchTvMazeGraph(title: String): MediaGraphSnapshot? {
        val encoded = URLEncoder.encode(title, "UTF-8")
        val url = "https://api.tvmaze.com/singlesearch/shows?q=$encoded&embed=cast"
        val body = if (tvMazeGetOverride != null) {
            tvMazeGetOverride.invoke(url)
        } else {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "AeroPlayer/${com.emptysol.aeroplayer.BuildConfig.VERSION_NAME}")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string().orEmpty()
            }
        }
        return parseTvMazeShowCastResponse(title, body)
    }

    companion object {
        fun computeLocalSimilarRecommendations(
            target: DiscoverItem,
            pool: List<DiscoverItem>
        ): List<MediaRelationNode> {
            val targetGenres = target.genres.map { it.lowercase(Locale.ROOT) }.toSet()
            val targetNorm = TitleNormalizer.normalize(target.title)
            return pool
                .filter { TitleNormalizer.normalize(it.title) != targetNorm }
                .map { candidate ->
                    val overlap = candidate.genres.count { it.lowercase(Locale.ROOT) in targetGenres }
                    val sameCat = if (candidate.category == target.category) 2 else 0
                    val yearBonus = if (target.year != null && candidate.year != null && kotlin.math.abs(target.year - candidate.year) <= 4) 1 else 0
                    candidate to (overlap * 3 + sameCat + yearBonus)
                }
                .filter { it.second > 0 }
                .sortedByDescending { it.second }
                .take(6)
                .map { (cand, _) ->
                    MediaRelationNode(
                        id = "sim_${cand.id}",
                        title = cand.title,
                        relationType = MediaRelationType.SIMILAR,
                        year = cand.year,
                        formatLabel = cand.category.label,
                        posterUrl = cand.posterUrl,
                        rating = cand.rating
                    )
                }
        }

        private fun inferStudiosFromItem(item: DiscoverItem): List<String> = buildList {
            if (item.category == DiscoverCategory.BLENDER_4K || item.providerId == DiscoverProviderId.BLENDER_STUDIO) {
                add("Blender Studio")
            }
            if (item.providerId == DiscoverProviderId.INTERNET_ARCHIVE) {
                add("Internet Archive")
            }
        }

        fun parseAniListGraphResponse(queryTitle: String, json: String): MediaGraphSnapshot? {
            val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
            val media = root.optJSONObject("data")?.optJSONObject("Media") ?: return null

            val studios = buildList {
                val arr = media.optJSONObject("studios")?.optJSONArray("nodes")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val name = arr.optJSONObject(i)?.optString("name")
                        if (!name.isNullOrBlank() && name != "null") add(name)
                    }
                }
            }

            val genres = buildList {
                val arr = media.optJSONArray("genres")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val g = arr.optString(i)
                        if (g.isNotBlank()) add(g)
                    }
                }
            }

            val relations = buildList {
                val edges = media.optJSONObject("relations")?.optJSONArray("edges")
                if (edges != null) {
                    for (i in 0 until edges.length()) {
                        val edge = edges.optJSONObject(i) ?: continue
                        val node = edge.optJSONObject("node") ?: continue
                        val titleObj = node.optJSONObject("title")
                        val t = titleObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" }
                            ?: titleObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" }
                            ?: continue
                        val relType = mapAniListRelationType(edge.optString("relationType"))
                        val scoreInt = node.optInt("averageScore", 0)
                        add(
                            MediaRelationNode(
                                id = "al_rel_${node.optInt("id")}",
                                title = t,
                                relationType = relType,
                                year = node.optInt("seasonYear", 0).takeIf { it > 0 },
                                formatLabel = node.optString("format").takeIf { it.isNotBlank() && it != "null" },
                                posterUrl = node.optJSONObject("coverImage")?.optString("large")?.takeIf { it.isNotBlank() && it != "null" },
                                rating = if (scoreInt > 0) scoreInt / 10f else null
                            )
                        )
                    }
                }
            }

            val recommendations = buildList {
                val nodes = media.optJSONObject("recommendations")?.optJSONArray("nodes")
                if (nodes != null) {
                    for (i in 0 until nodes.length()) {
                        val rec = nodes.optJSONObject(i)?.optJSONObject("mediaRecommendation") ?: continue
                        val titleObj = rec.optJSONObject("title")
                        val t = titleObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" }
                            ?: titleObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" }
                            ?: continue
                        val scoreInt = rec.optInt("averageScore", 0)
                        add(
                            MediaRelationNode(
                                id = "al_rec_${rec.optInt("id")}",
                                title = t,
                                relationType = MediaRelationType.SIMILAR,
                                year = rec.optInt("seasonYear", 0).takeIf { it > 0 },
                                formatLabel = rec.optString("format").takeIf { it.isNotBlank() && it != "null" },
                                posterUrl = rec.optJSONObject("coverImage")?.optString("large")?.takeIf { it.isNotBlank() && it != "null" },
                                rating = if (scoreInt > 0) scoreInt / 10f else null
                            )
                        )
                    }
                }
            }

            val cast = buildList {
                val edges = media.optJSONObject("characters")?.optJSONArray("edges")
                if (edges != null) {
                    for (i in 0 until edges.length()) {
                        val edge = edges.optJSONObject(i) ?: continue
                        val charNode = edge.optJSONObject("node") ?: continue
                        val charName = charNode.optJSONObject("name")?.optString("full")
                            ?.takeIf { it.isNotBlank() && it != "null" } ?: continue
                        val vaName = edge.optJSONArray("voiceActors")
                            ?.optJSONObject(0)
                            ?.optJSONObject("name")
                            ?.optString("full")
                            ?.takeIf { it.isNotBlank() && it != "null" }
                            ?: "Voice Cast"
                        add(
                            MediaCastCredit(
                                id = "al_char_${charNode.optInt("id")}",
                                characterName = charName,
                                actorName = vaName,
                                roleLabel = edge.optString("role", "MAIN").lowercase(Locale.ROOT)
                                    .replaceFirstChar { it.uppercase() },
                                avatarUrl = charNode.optJSONObject("image")?.optString("medium")
                                    ?.takeIf { it.isNotBlank() && it != "null" }
                            )
                        )
                    }
                }
            }

            return MediaGraphSnapshot(
                queryTitle = queryTitle,
                studios = studios,
                genres = genres,
                relations = relations,
                recommendations = recommendations,
                cast = cast,
                providerName = "AniList Graph"
            )
        }

        fun parseTvMazeShowCastResponse(queryTitle: String, json: String): MediaGraphSnapshot? {
            val show = runCatching { JSONObject(json) }.getOrNull() ?: return null
            val studios = listOfNotNull(
                show.optJSONObject("network")?.optString("name")?.takeIf { it.isNotBlank() && it != "null" },
                show.optJSONObject("webChannel")?.optString("name")?.takeIf { it.isNotBlank() && it != "null" }
            )
            val genres = buildList {
                val arr = show.optJSONArray("genres")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val g = arr.optString(i)
                        if (g.isNotBlank()) add(g)
                    }
                }
            }
            val cast = buildList {
                val castArr = show.optJSONObject("_embedded")?.optJSONArray("cast")
                if (castArr != null) {
                    for (i in 0 until castArr.length().coerceAtMost(10)) {
                        val entry = castArr.optJSONObject(i) ?: continue
                        val person = entry.optJSONObject("person") ?: continue
                        val character = entry.optJSONObject("character")
                        val actorName = person.optString("name").takeIf { it.isNotBlank() } ?: continue
                        val charName = character?.optString("name")?.takeIf { it.isNotBlank() } ?: actorName
                        val img = character?.optJSONObject("image")?.optString("medium")?.takeIf { it.isNotBlank() && it != "null" }
                            ?: person.optJSONObject("image")?.optString("medium")?.takeIf { it.isNotBlank() && it != "null" }
                        add(
                            MediaCastCredit(
                                id = "tvm_cast_${person.optInt("id")}_$i",
                                characterName = charName,
                                actorName = actorName,
                                roleLabel = "Cast",
                                avatarUrl = img
                            )
                        )
                    }
                }
            }
            return MediaGraphSnapshot(
                queryTitle = queryTitle,
                studios = studios,
                genres = genres,
                cast = cast,
                providerName = "TVMaze Cast"
            )
        }

        private fun mapAniListRelationType(raw: String): MediaRelationType = when (raw.uppercase(Locale.ROOT)) {
            "PREQUEL" -> MediaRelationType.PREQUEL
            "SEQUEL" -> MediaRelationType.SEQUEL
            "SIDE_STORY" -> MediaRelationType.SIDE_STORY
            "SPIN_OFF" -> MediaRelationType.SPIN_OFF
            "PARENT" -> MediaRelationType.PARENT
            "ADAPTATION" -> MediaRelationType.ADAPTATION
            else -> MediaRelationType.SIMILAR
        }
    }
}
