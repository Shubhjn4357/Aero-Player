package com.emptysol.aeroplayer.resolver.seanime

import com.emptysol.aeroplayer.discover.CustomDiscoverSourcePlugin
import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverRepository
import com.emptysol.aeroplayer.resolver.DebridAccountConfig
import com.emptysol.aeroplayer.resolver.DebridCloudClient
import com.emptysol.aeroplayer.resolver.DebridCloudTorrentItem
import com.emptysol.aeroplayer.resolver.DebridProviderType
import com.emptysol.aeroplayer.resolver.SelfHostedServerClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

sealed class StandalonePlaybackTarget {
    data class DebridDirectStream(
        val title: String,
        val streamUrl: String,
        val candidate: SeanimeTorrentCandidate
    ) : StandalonePlaybackTarget()

    data class LocalTorrentStream(
        val title: String,
        val magnetOrTorrentUrl: String,
        val candidate: SeanimeTorrentCandidate
    ) : StandalonePlaybackTarget()
}

/**
 * Standalone pipeline connecting Discover / Nyaa.si / Ext.to / Torznab results
 * -> [TorrentLinkMergerEngine] -> [SeanimeAutoSelectEngine]
 * -> [DebridApiClient] (if enabled) or Aero-Player's built-in sequential Torrent player.
 */
class StandaloneTorrentDebridPipeline(
    private val discoverRepository: DiscoverRepository = DiscoverRepository(),
    private val debridCloudClient: DebridCloudClient = DebridCloudClient(),
    private val httpClient: OkHttpClient = SelfHostedServerClient.defaultHttpClient()
) {

    suspend fun searchAndRankStandalone(
        query: String,
        category: DiscoverCategory = DiscoverCategory.ANIME,
        customPlugins: List<CustomDiscoverSourcePlugin> = emptyList(),
        profile: SeanimeAutoSelectProfile = SeanimeAutoSelectProfile(),
        extMirrorOverride: String? = null
    ): List<MergedTorrentRelease> {
        return discoverRepository.searchMergedIndexerReleases(
            query = query,
            category = category,
            customPlugins = customPlugins,
            profile = profile,
            extMirrorOverride = extMirrorOverride
        )
    }

    suspend fun resolveBestPlaybackTarget(
        title: String,
        mergedReleases: List<MergedTorrentRelease>,
        profile: SeanimeAutoSelectProfile,
        debridAccounts: List<DebridAccountConfig>,
        cachedCloudTorrents: List<DebridCloudTorrentItem>
    ): Result<StandalonePlaybackTarget> = withContext(Dispatchers.IO) {
        if (mergedReleases.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("No matching torrents found across Nyaa.si, Ext.to, or RSS feeds"))
        }
        val candidates = mergedReleases.map { it.toSeanimeCandidate() }
        val bestScored = SeanimeAutoSelectEngine.pickBest(candidates, profile)
            ?: return@withContext Result.failure(IllegalStateException("No releases met your quality rules"))
        val bestCandidate = bestScored.candidate
        val matchingRelease = mergedReleases.firstOrNull { it.canonicalHash == bestCandidate.infoHash }
            ?: mergedReleases.first()

        // 1. Check already-cached Debrid files matching the infoHash
        val activeDebrid = debridAccounts.firstOrNull {
            it.enabled && it.providerType != DebridProviderType.SEANIME_DEBRID && it.apiToken.isNotBlank()
        }
        if (activeDebrid != null && matchingRelease.canonicalHash.isNotBlank()) {
            val cachedMatch = cachedCloudTorrents.firstOrNull {
                (it.filename.contains(matchingRelease.parsedTitle, ignoreCase = true) ||
                    it.id.contains(matchingRelease.canonicalHash, ignoreCase = true)) && it.files.isNotEmpty()
            }
            if (cachedMatch != null) {
                val videoFile = cachedMatch.files.maxByOrNull { it.sizeBytes }
                if (videoFile != null) {
                    val direct = debridCloudClient.resolveDirectStreamUrl(activeDebrid, videoFile).getOrNull()
                    if (!direct.isNullOrBlank()) {
                        return@withContext Result.success(
                            StandalonePlaybackTarget.DebridDirectStream(
                                title = title,
                                streamUrl = direct,
                                candidate = bestCandidate
                            )
                        )
                    }
                }
            }

            // 2. Push magnet to Real-Debrid / TorBox / AllDebrid cloud cache
            val uri = matchingRelease.mergedMagnetUri
            if (uri.startsWith("magnet:", ignoreCase = true)) {
                val cloudUrl = submitMagnetToDebridAndResolve(activeDebrid, uri)
                if (!cloudUrl.isNullOrBlank()) {
                    return@withContext Result.success(
                        StandalonePlaybackTarget.DebridDirectStream(
                            title = title,
                            streamUrl = cloudUrl,
                            candidate = bestCandidate
                        )
                    )
                }
            }
        }

        // 3. Fall back directly to Aero-Player's built-in sequential Torrent player
        val link = matchingRelease.mergedMagnetUri.ifBlank { matchingRelease.torrentMirrorUrls.firstOrNull().orEmpty() }
        if (link.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Selected release had no playable magnet or .torrent link"))
        }
        Result.success(
            StandalonePlaybackTarget.LocalTorrentStream(
                title = title,
                magnetOrTorrentUrl = link,
                candidate = bestCandidate
            )
        )
    }

    private suspend fun submitMagnetToDebridAndResolve(
        account: DebridAccountConfig,
        magnetUri: String
    ): String? = runCatching {
        when (account.providerType) {
            DebridProviderType.REAL_DEBRID -> {
                val addBody = FormBody.Builder().add("magnet", magnetUri).build()
                val addReq = Request.Builder()
                    .url("${account.providerType.baseApiUrl}/torrents/addMagnet")
                    .header("Authorization", "Bearer ${account.apiToken}")
                    .post(addBody)
                    .build()
                val torrentId = httpClient.newCall(addReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    JSONObject(resp.body?.string().orEmpty()).optString("id")
                }
                if (torrentId.isBlank()) return@runCatching null
                val selectReq = Request.Builder()
                    .url("${account.providerType.baseApiUrl}/torrents/selectFiles/$torrentId")
                    .header("Authorization", "Bearer ${account.apiToken}")
                    .post(FormBody.Builder().add("files", "all").build())
                    .build()
                httpClient.newCall(selectReq).execute().close()
                val refreshed = debridCloudClient.fetchCachedTorrents(account, null).getOrNull().orEmpty()
                val match = refreshed.firstOrNull { it.id == torrentId } ?: return@runCatching null
                val bestFile = match.files.maxByOrNull { it.sizeBytes } ?: return@runCatching null
                debridCloudClient.resolveDirectStreamUrl(account, bestFile).getOrNull()
            }
            DebridProviderType.TORBOX -> {
                val form = FormBody.Builder().add("magnet", magnetUri).build()
                val req = Request.Builder()
                    .url("${account.providerType.baseApiUrl}/torrents/createtorrent")
                    .header("Authorization", "Bearer ${account.apiToken}")
                    .post(form)
                    .build()
                httpClient.newCall(req).execute().close()
                null
            }
            DebridProviderType.ALLDEBRID -> {
                val url = "${account.providerType.baseApiUrl}/magnet/upload?agent=aeroplayer" +
                    "&apikey=${URLEncoder.encode(account.apiToken, "UTF-8")}" +
                    "&magnets[]=${URLEncoder.encode(magnetUri, "UTF-8")}"
                httpClient.newCall(Request.Builder().url(url).get().build()).execute().close()
                null
            }
            DebridProviderType.SEANIME_DEBRID -> null
        }
    }.getOrNull()
}
