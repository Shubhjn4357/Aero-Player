package com.emptysol.aeroplayer.resolver.seanime

import android.content.Context
import com.emptysol.aeroplayer.core.security.SourceUrlValidator
import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.discover.DiscoverSeason
import com.emptysol.aeroplayer.discover.MetadataSourceType
import com.emptysol.aeroplayer.resolver.SelfHostedServerClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class DirectAniListSyncSnapshot(
    val username: String,
    val stats: SeanimeAniListStats?,
    val missedSequels: List<SeanimeMissedSequel>,
    val watchingItems: List<DiscoverItem>,
    val nextUpEpisodes: List<SeanimeUpcomingEpisode>
)

/**
 * Connects directly to AniList GraphQL (`https://graphql.anilist.co`) and Jikan v4
 * (`https://api.jikan.moe/v4/`) from Android without needing a Seanime Go server.
 */
class SeanimeDirectAniListAndFillerService(
    private val httpClient: OkHttpClient = SelfHostedServerClient.defaultHttpClient()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    companion object {
        private const val PREFS_NAME = "aero_anilist_direct_prefs"
        private const val KEY_USERNAME = "anilist_username"
        private const val KEY_TOKEN = "anilist_token"
        private const val ANILIST_ENDPOINT = "https://graphql.anilist.co"
        private val ALLOWED_ANILIST_HOSTS = setOf("graphql.anilist.co")
        private val ALLOWED_JIKAN_HOSTS = setOf("api.jikan.moe")

        private val USER_SYNC_QUERY = """
            query (${'$'}userName: String) {
              User(name: ${'$'}userName) {
                id
                name
                statistics {
                  anime {
                    count
                    minutesWatched
                    episodesWatched
                    meanScore
                    genres(limit: 8, sort: COUNT_DESC) {
                      genre
                      count
                      minutesWatched
                      meanScore
                    }
                  }
                  manga {
                    count
                    chaptersRead
                    volumesRead
                  }
                }
              }
              MediaListCollection(userName: ${'$'}userName, type: ANIME) {
                lists {
                  status
                  entries {
                    progress
                    status
                    media {
                      id
                      idMal
                      format
                      seasonYear
                      episodes
                      averageScore
                      title {
                        english
                        romaji
                        native
                      }
                      coverImage {
                        extraLarge
                        large
                      }
                      bannerImage
                      genres
                      description(asHtml: false)
                      nextAiringEpisode {
                        episode
                        airingAt
                        timeUntilAiring
                      }
                      relations {
                        edges {
                          relationType
                          node {
                            id
                            type
                            format
                            seasonYear
                            episodes
                            averageScore
                            status
                            title {
                              english
                              romaji
                              native
                            }
                            coverImage {
                              large
                            }
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        fun saveCredentials(context: Context, username: String, oauthToken: String) {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_USERNAME, username.trim())
                .putString(KEY_TOKEN, oauthToken.trim())
                .apply()
        }

        fun loadUsername(context: Context): String =
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_USERNAME, "")
                .orEmpty()

        fun loadToken(context: Context): String =
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_TOKEN, "")
                .orEmpty()

        fun parseUserSyncJson(username: String, rawJson: String): DirectAniListSyncSnapshot? {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            val data = root.optJSONObject("data") ?: return null
            val userObj = data.optJSONObject("User")
            val stats = parseStats(userObj?.optJSONObject("statistics"))

            val ownedMediaIds = mutableSetOf<Int>()
            val watchingItems = mutableListOf<DiscoverItem>()
            val nextUpEpisodes = mutableListOf<SeanimeUpcomingEpisode>()
            val sequelCandidates = mutableListOf<SeanimeMissedSequel>()

            val lists = data.optJSONObject("MediaListCollection")?.optJSONArray("lists")
            if (lists != null) {
                for (i in 0 until lists.length()) {
                    val listObj = lists.optJSONObject(i) ?: continue
                    val listStatus = listObj.optString("status", "")
                    val entries = listObj.optJSONArray("entries") ?: continue
                    for (j in 0 until entries.length()) {
                        val entry = entries.optJSONObject(j) ?: continue
                        val media = entry.optJSONObject("media") ?: continue
                        val mediaId = media.optInt("id", 0)
                        if (mediaId <= 0) continue
                        ownedMediaIds += mediaId

                        val entryStatus = entry.optString("status", listStatus)
                        val title = extractTitle(media.optJSONObject("title")) ?: "Anime #$mediaId"
                        val cover = media.optJSONObject("coverImage")?.let { c ->
                            c.optString("extraLarge").takeIf { it.isNotBlank() && it != "null" }
                                ?: c.optString("large").takeIf { it.isNotBlank() && it != "null" }
                        }

                        if (entryStatus == "CURRENT" || entryStatus == "REPEATING") {
                            val genres = buildList {
                                val gArr = media.optJSONArray("genres")
                                if (gArr != null) {
                                    for (g in 0 until gArr.length()) {
                                        gArr.optString(g).takeIf { it.isNotBlank() }?.let(::add)
                                    }
                                }
                            }
                            val totalEps = media.optInt("episodes", 0)
                            watchingItems += DiscoverItem(
                                id = "anilist_$mediaId",
                                canonicalKey = "anilist_$mediaId",
                                title = title,
                                year = media.optInt("seasonYear", 0).takeIf { it > 0 },
                                category = DiscoverCategory.ANIME,
                                isSeries = true,
                                isAnime = true,
                                posterUrl = cover,
                                backdropUrl = media.optString("bannerImage").takeIf { it.isNotBlank() && it != "null" },
                                synopsis = media.optString("description").takeIf { it.isNotBlank() && it != "null" },
                                genres = genres,
                                rating = media.optInt("averageScore", 0).takeIf { it > 0 }?.let { it / 10f },
                                durationLabel = if (totalEps > 0) "$totalEps eps" else "",
                                seasons = listOf(DiscoverSeason(1, "Season 1", emptyList())),
                                metadataSource = MetadataSourceType.JIKAN_MAL
                            )
                            media.optJSONObject("nextAiringEpisode")?.let { nextEp ->
                                val epNum = nextEp.optInt("episode", 0)
                                if (epNum > 0) {
                                    nextUpEpisodes += SeanimeUpcomingEpisode(
                                        mediaId = mediaId,
                                        seriesTitle = title,
                                        episodeNumber = epNum,
                                        airingAtEpochSec = nextEp.optLong("airingAt", 0L),
                                        timeUntilAiringSec = nextEp.optInt("timeUntilAiring", 0),
                                        posterUrl = cover
                                    )
                                }
                            }
                        }

                        if (entryStatus == "COMPLETED") {
                            val edges = media.optJSONObject("relations")?.optJSONArray("edges") ?: continue
                            for (e in 0 until edges.length()) {
                                val edge = edges.optJSONObject(e) ?: continue
                                if (edge.optString("relationType") != "SEQUEL") continue
                                val node = edge.optJSONObject("node") ?: continue
                                if (node.optString("type") != "ANIME") continue
                                val seqId = node.optInt("id", 0)
                                val seqStatus = node.optString("status")
                                if (seqId <= 0 || seqStatus == "NOT_YET_RELEASED") continue
                                val seqTitle = extractTitle(node.optJSONObject("title")) ?: continue
                                sequelCandidates += SeanimeMissedSequel(
                                    mediaId = seqId,
                                    title = seqTitle,
                                    format = node.optString("format", "TV"),
                                    seasonYear = node.optInt("seasonYear", 0).takeIf { it > 0 },
                                    episodesCount = node.optInt("episodes", 0).takeIf { it > 0 },
                                    averageScore = node.optInt("averageScore", 0).takeIf { it > 0 },
                                    posterUrl = node.optJSONObject("coverImage")?.optString("large")?.takeIf { it.isNotBlank() && it != "null" }
                                )
                            }
                        }
                    }
                }
            }

            val missed = sequelCandidates
                .filter { it.mediaId !in ownedMediaIds }
                .distinctBy { it.mediaId }

            return DirectAniListSyncSnapshot(
                username = userObj?.optString("name")?.ifBlank { username } ?: username,
                stats = stats,
                missedSequels = missed,
                watchingItems = watchingItems.distinctBy { it.id },
                nextUpEpisodes = nextUpEpisodes.sortedBy { it.timeUntilAiringSec }
            )
        }

        fun parseJikanEpisodesFillerJson(rawJson: String): List<SeanimeOnlineStreamEpisode> {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
            val arr = root.optJSONArray("data") ?: return emptyList()
            val out = mutableListOf<SeanimeOnlineStreamEpisode>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val num = obj.optInt("mal_id", i + 1)
                val title = obj.optString("title", "Episode $num").ifBlank { "Episode $num" }
                val isFiller = obj.optBoolean("filler", false) || obj.optBoolean("recap", false)
                out += SeanimeOnlineStreamEpisode(
                    number = num,
                    title = title,
                    url = obj.optString("url", ""),
                    isFiller = isFiller
                )
            }
            return out
        }

        private fun parseStats(statsObj: JSONObject?): SeanimeAniListStats? {
            if (statsObj == null) return null
            val anime = statsObj.optJSONObject("anime") ?: return null
            val manga = statsObj.optJSONObject("manga")
            val buckets = mutableListOf<SeanimeStatBucket>()
            val genres = anime.optJSONArray("genres")
            if (genres != null) {
                for (i in 0 until genres.length()) {
                    val g = genres.optJSONObject(i) ?: continue
                    val label = g.optString("genre", "").trim()
                    if (label.isNotBlank()) {
                        buckets += SeanimeStatBucket(
                            label = label,
                            count = g.optInt("count", 0),
                            minutesWatched = g.optInt("minutesWatched", 0),
                            meanScore = g.optDouble("meanScore", 0.0)
                        )
                    }
                }
            }
            return SeanimeAniListStats(
                animeCount = anime.optInt("count", 0),
                minutesWatched = anime.optInt("minutesWatched", 0),
                episodesWatched = anime.optInt("episodesWatched", 0),
                animeMeanScore = anime.optDouble("meanScore", 0.0),
                mangaCount = manga?.optInt("count", 0) ?: 0,
                chaptersRead = manga?.optInt("chaptersRead", 0) ?: 0,
                volumesRead = manga?.optInt("volumesRead", 0) ?: 0,
                topGenres = buckets
            )
        }

        private fun extractTitle(obj: JSONObject?): String? {
            if (obj == null) return null
            return obj.optString("english").takeIf { it.isNotBlank() && it != "null" }
                ?: obj.optString("romaji").takeIf { it.isNotBlank() && it != "null" }
                ?: obj.optString("native").takeIf { it.isNotBlank() && it != "null" }
        }
    }

    suspend fun syncUserProfile(
        username: String,
        oauthToken: String = ""
    ): Result<DirectAniListSyncSnapshot> = withContext(Dispatchers.IO) {
        val cleanName = username.trim()
        if (cleanName.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Enter an AniList username to sync"))
        }
        val valid = SourceUrlValidator.validateRemoteSourceUrl(ANILIST_ENDPOINT, ALLOWED_ANILIST_HOSTS)
        if (!valid.isValid || valid.normalizedUrl == null) {
            return@withContext Result.failure(IllegalStateException(valid.reason ?: "Blocked endpoint"))
        }
        val bodyJson = JSONObject()
            .put("query", USER_SYNC_QUERY)
            .put("variables", JSONObject().put("userName", cleanName))
        val builder = Request.Builder()
            .url(valid.normalizedUrl)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
        if (oauthToken.isNotBlank()) {
            builder.header("Authorization", "Bearer ${oauthToken.trim()}")
        }
        runCatching {
            httpClient.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) error("AniList sync failed (HTTP ${resp.code})")
                val raw = resp.body?.string().orEmpty()
                parseUserSyncJson(cleanName, raw) ?: error("Could not read AniList user data")
            }
        }
    }

    suspend fun fetchJikanFillerEpisodes(malId: Int, page: Int = 1): Result<List<SeanimeOnlineStreamEpisode>> =
        withContext(Dispatchers.IO) {
            if (malId <= 0) return@withContext Result.success(emptyList())
            val rawUrl = "https://api.jikan.moe/v4/anime/$malId/episodes?page=${page.coerceAtLeast(1)}"
            val valid = SourceUrlValidator.validateRemoteSourceUrl(rawUrl, ALLOWED_JIKAN_HOSTS)
            if (!valid.isValid || valid.normalizedUrl == null) {
                return@withContext Result.failure(IllegalStateException(valid.reason ?: "Blocked endpoint"))
            }
            val req = Request.Builder().url(valid.normalizedUrl).get().build()
            runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("Jikan lookup failed (HTTP ${resp.code})")
                    parseJikanEpisodesFillerJson(resp.body?.string().orEmpty())
                }
            }
        }
}
