package com.emptysol.aeroplayer.data.sources

import com.emptysol.aeroplayer.data.normalization.ReleaseFilenameParser
import com.emptysol.aeroplayer.discover.DiscoverCatalogSeeds
import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.discover.DiscoverRepository
import com.emptysol.aeroplayer.domain.matching.CatalogueDeduplicator
import com.emptysol.aeroplayer.domain.model.MediaItemDomain
import com.emptysol.aeroplayer.domain.model.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Phase 3 Built-In Authorized Discovery Source Connectors (Specification Section 2):
 * 1. `BlenderStudioDiscoverySource` — Open-licensed 4K/1080p Blender Studio films & official torrents.
 * 2. `PublicDomainCatalogDiscoverySource` — Classic public-domain feature films & vintage animation.
 * 3. `InternetArchiveDiscoverySource` — Live Internet Archive API search + metadata lookup.
 * 4. `TorznabRssDiscoverySource` — Standards-compliant open Torznab / RSS 2.0 XML torrent feed adapter.
 * 5. `UserMagnetImportDiscoverySource` — Organizes user-imported authorized magnet links & .torrent URIs.
 * 6. `LocalMediaStoreDiscoverySource` — Bridges existing on-device local media into unified discovery.
 */

class BlenderStudioDiscoverySource : DiscoverySource {
    override val sourceId: String = "blender_studio"
    override val displayName: String = "Blender Studio 4K Open Movies"
    override val category: SourceCategory = SourceCategory.OPEN_LICENSED_TORRENT_FEED

    private val catalog: List<SourceItem> by lazy {
        DiscoverCatalogSeeds.blenderStudioCatalog().map { it.toSourceItem(sourceId, displayName) }
    }

    override suspend fun search(query: String, filters: SearchFilters): SourceResult {
        val startMs = System.currentTimeMillis()
        val normQuery = ReleaseFilenameParser.normalizeTitleForMatching(query)
        val filtered = catalog.filter { item ->
            val matchesQuery = normQuery.isBlank() ||
                ReleaseFilenameParser.normalizeTitleForMatching(item.title).contains(normQuery) ||
                item.genres.any { g -> g.lowercase(Locale.ROOT).contains(normQuery) } ||
                (item.overview?.lowercase(Locale.ROOT)?.contains(normQuery) == true)
            val matchesType = filters.mediaType == null || item.mediaType == filters.mediaType
            val matchesYear = filters.year == null || item.year == filters.year
            matchesQuery && matchesType && matchesYear
        }
        return SourceResult(
            sourceId = sourceId,
            sourceDisplayName = displayName,
            items = filtered,
            totalFound = filtered.size,
            page = filters.page,
            hasMore = false,
            latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        )
    }

    override suspend fun getDetails(itemId: String): SourceItem? {
        return catalog.firstOrNull { it.itemId == itemId }
    }

    override suspend fun healthCheck(): SourceHealth {
        return SourceHealth(
            sourceId = sourceId,
            displayName = displayName,
            isHealthy = catalog.isNotEmpty(),
            latencyMs = 1L,
            statusMessage = "Ready (${catalog.size} 4K/HD open films)"
        )
    }
}

class PublicDomainCatalogDiscoverySource : DiscoverySource {
    override val sourceId: String = "public_domain_cinema"
    override val displayName: String = "Public-Domain Cinema & Archive Classics"
    override val category: SourceCategory = SourceCategory.PUBLIC_DOMAIN_CATALOGUE

    private val catalog: List<SourceItem> by lazy {
        DiscoverCatalogSeeds.openCommonsCinemaSeeds().map { it.toSourceItem(sourceId, displayName) }
    }

    override suspend fun search(query: String, filters: SearchFilters): SourceResult {
        val startMs = System.currentTimeMillis()
        val normQuery = ReleaseFilenameParser.normalizeTitleForMatching(query)
        val filtered = catalog.filter { item ->
            val matchesQuery = normQuery.isBlank() ||
                ReleaseFilenameParser.normalizeTitleForMatching(item.title).contains(normQuery) ||
                item.genres.any { g -> g.lowercase(Locale.ROOT).contains(normQuery) } ||
                (item.overview?.lowercase(Locale.ROOT)?.contains(normQuery) == true)
            val matchesType = filters.mediaType == null || item.mediaType == filters.mediaType
            val matchesYear = filters.year == null || item.year == filters.year
            matchesQuery && matchesType && matchesYear
        }
        return SourceResult(
            sourceId = sourceId,
            sourceDisplayName = displayName,
            items = filtered,
            totalFound = filtered.size,
            page = filters.page,
            hasMore = false,
            latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        )
    }

    override suspend fun getDetails(itemId: String): SourceItem? {
        return catalog.firstOrNull { it.itemId == itemId }
    }

    override suspend fun healthCheck(): SourceHealth {
        return SourceHealth(
            sourceId = sourceId,
            displayName = displayName,
            isHealthy = catalog.isNotEmpty(),
            latencyMs = 1L,
            statusMessage = "Ready (${catalog.size} public-domain classics)"
        )
    }
}

class InternetArchiveDiscoverySource(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) : DiscoverySource {
    override val sourceId: String = "internet_archive"
    override val displayName: String = "Internet Archive Official BitTorrent & Streams"
    override val category: SourceCategory = SourceCategory.INTERNET_ARCHIVE

    override suspend fun search(query: String, filters: SearchFilters): SourceResult {
        val startMs = System.currentTimeMillis()
        val collectionClause = when (filters.mediaType) {
            MediaType.TV_SERIES -> "collection:(classic_tv OR television)"
            MediaType.ANIME, MediaType.SHORT_FILM -> "collection:(animationandcartoons OR classic_cartoons)"
            else -> "collection:(feature_films OR scifi_horror OR film_noir OR animationandcartoons)"
        }
        val queryClause = if (query.isBlank()) {
            "$collectionClause AND mediatype:(movies)"
        } else {
            val safeQ = query.replace("\"", "").trim()
            "title:($safeQ) AND mediatype:(movies)"
        }
        val encodedQ = URLEncoder.encode(queryClause, "UTF-8")
        val rows = filters.pageSize.coerceIn(5, 40)
        val page = filters.page.coerceAtLeast(1)
        val url = "https://archive.org/advancedsearch.php?q=$encodedQ" +
            "&fl[]=identifier&fl[]=title&fl[]=year&fl[]=description&fl[]=downloads" +
            "&sort[]=downloads+desc&rows=$rows&page=$page&output=json"

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "AeroPlayer/${com.emptysol.aeroplayer.BuildConfig.VERSION_NAME} (OpenMediaDiscover)")
            .get()
            .build()

        val body = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Internet Archive HTTP ${resp.code}")
            }
            resp.body?.string().orEmpty()
        }

        val responseObj = JSONObject(body).optJSONObject("response")
        val numFound = responseObj?.optInt("numFound", 0) ?: 0
        val docs = responseObj?.optJSONArray("docs")
        val items = mutableListOf<SourceItem>()
        if (docs != null) {
            for (i in 0 until docs.length()) {
                val doc = docs.optJSONObject(i) ?: continue
                val identifier = doc.optString("identifier").trim()
                val rawTitle = doc.optString("title").trim()
                if (identifier.isBlank() || rawTitle.isBlank()) continue
                val parsed = ReleaseFilenameParser.parse(rawTitle)
                val year = doc.optString("year").toIntOrNull() ?: parsed.year
                val desc = doc.optString("description").replace(Regex("<[^>]*>"), " ").trim().takeIf { it.isNotBlank() }
                val torrentUrl = "https://archive.org/download/$identifier/${identifier}_archive.torrent"
                val posterUrl = "https://archive.org/services/img/$identifier"

                items.add(
                    SourceItem(
                        itemId = "ia_$identifier",
                        sourceId = sourceId,
                        sourceDisplayName = displayName,
                        title = parsed.title.ifBlank { rawTitle },
                        rawReleaseFilename = rawTitle,
                        mediaType = filters.mediaType ?: if (parsed.season != null || parsed.episode != null) MediaType.TV_SERIES else MediaType.MOVIE,
                        year = year,
                        season = parsed.season,
                        episode = parsed.episode,
                        isSeasonPack = parsed.isSeasonPack,
                        posterUrl = posterUrl,
                        backdropUrl = posterUrl,
                        overview = desc,
                        quality = parsed.resolution ?: "720p",
                        codec = parsed.codec,
                        container = parsed.container ?: "MP4",
                        audio = parsed.audio,
                        hdrFormat = parsed.hdrFormat,
                        edition = parsed.edition,
                        magnetOrTorrentUrl = torrentUrl,
                        seeders = (doc.optInt("downloads", 50) / 100).coerceIn(5, 500),
                        authorized = true
                    )
                )
            }
        }

        return SourceResult(
            sourceId = sourceId,
            sourceDisplayName = displayName,
            items = items,
            totalFound = numFound,
            page = page,
            hasMore = (page * rows) < numFound,
            latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        )
    }

    override suspend fun getDetails(itemId: String): SourceItem? {
        val identifier = itemId.removePrefix("ia_").trim()
        if (identifier.isBlank()) return null
        val url = "https://archive.org/metadata/$identifier"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "AeroPlayer/${com.emptysol.aeroplayer.BuildConfig.VERSION_NAME} (OpenMediaDiscover)")
            .get()
            .build()
        val body = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string() ?: return null
        }
        val root = JSONObject(body)
        val meta = root.optJSONObject("metadata") ?: return null
        val rawTitle = meta.optString("title", identifier)
        val parsed = ReleaseFilenameParser.parse(rawTitle)
        val files = root.optJSONArray("files")
        var directMp4: String? = null
        var subtitleUrl: String? = null
        var fileSize: Long? = null
        if (files != null) {
            for (i in 0 until files.length()) {
                val f = files.optJSONObject(i) ?: continue
                val name = f.optString("name")
                val lower = name.lowercase(Locale.ROOT)
                if (directMp4 == null && (lower.endsWith(".mp4") || lower.endsWith(".mkv")) && !lower.contains("sample")) {
                    directMp4 = "https://archive.org/download/$identifier/${URLEncoder.encode(name, "UTF-8").replace("+", "%20")}"
                    fileSize = f.optString("size").toLongOrNull()
                } else if (subtitleUrl == null && (lower.endsWith(".srt") || lower.endsWith(".vtt"))) {
                    subtitleUrl = "https://archive.org/download/$identifier/${URLEncoder.encode(name, "UTF-8").replace("+", "%20")}"
                }
            }
        }
        val posterUrl = "https://archive.org/services/img/$identifier"
        return SourceItem(
            itemId = "ia_$identifier",
            sourceId = sourceId,
            sourceDisplayName = displayName,
            title = parsed.title.ifBlank { rawTitle },
            rawReleaseFilename = rawTitle,
            year = meta.optString("year").toIntOrNull() ?: parsed.year,
            posterUrl = posterUrl,
            backdropUrl = posterUrl,
            overview = meta.optString("description").replace(Regex("<[^>]*>"), " ").trim(),
            quality = parsed.resolution ?: "720p",
            codec = parsed.codec,
            container = parsed.container ?: "MP4",
            streamUrl = directMp4,
            magnetOrTorrentUrl = "https://archive.org/download/$identifier/${identifier}_archive.torrent",
            subtitleUrl = subtitleUrl,
            fileSizeBytes = fileSize,
            authorized = true
        )
    }

    override suspend fun healthCheck(): SourceHealth {
        val startMs = System.currentTimeMillis()
        return try {
            val req = Request.Builder()
                .url("https://archive.org/advancedsearch.php?q=mediatype:movies&rows=1&output=json")
                .header("User-Agent", "AeroPlayer/${com.emptysol.aeroplayer.BuildConfig.VERSION_NAME} (OpenMediaDiscover)")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                SourceHealth(
                    sourceId = sourceId,
                    displayName = displayName,
                    isHealthy = resp.isSuccessful,
                    latencyMs = latency,
                    statusMessage = if (resp.isSuccessful) "Online (HTTP ${resp.code})" else "HTTP ${resp.code}"
                )
            }
        } catch (t: Throwable) {
            SourceHealth(
                sourceId = sourceId,
                displayName = displayName,
                isHealthy = false,
                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                statusMessage = t.message ?: "Unreachable"
            )
        }
    }
}

class TorznabRssDiscoverySource(
    override val sourceId: String,
    override val displayName: String,
    private val endpointUrl: String,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
    private val xmlFetcherOverride: (suspend (String) -> String)? = null
) : DiscoverySource {
    override val category: SourceCategory = SourceCategory.OPEN_LICENSED_TORRENT_FEED

    override suspend fun search(query: String, filters: SearchFilters): SourceResult {
        val startMs = System.currentTimeMillis()
        val resolvedUrl = if (endpointUrl.contains("{query}")) {
            endpointUrl.replace("{query}", URLEncoder.encode(query, "UTF-8"))
        } else {
            endpointUrl
        }

        val xml = if (xmlFetcherOverride != null) {
            xmlFetcherOverride.invoke(resolvedUrl)
        } else {
            val req = Request.Builder()
                .url(resolvedUrl)
                .header("User-Agent", "AeroPlayer/${com.emptysol.aeroplayer.BuildConfig.VERSION_NAME} (OpenMediaDiscover)")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("Torznab/RSS HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }
        }

        val startOffset = ((filters.page.coerceAtLeast(1) - 1) * filters.pageSize).coerceAtLeast(0)
        val parsedItems = DiscoverRepository.parseTorznabRssXml(
            xml = xml,
            pluginId = sourceId,
            pluginName = displayName,
            query = query,
            startOffset = startOffset,
            limit = filters.pageSize
        ).map { it.toSourceItem(sourceId, displayName) }

        return SourceResult(
            sourceId = sourceId,
            sourceDisplayName = displayName,
            items = parsedItems,
            totalFound = parsedItems.size,
            page = filters.page,
            hasMore = parsedItems.size >= filters.pageSize,
            latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        )
    }

    override suspend fun getDetails(itemId: String): SourceItem? = null

    override suspend fun healthCheck(): SourceHealth {
        val startMs = System.currentTimeMillis()
        return try {
            val res = search("", SearchFilters(pageSize = 1))
            SourceHealth(
                sourceId = sourceId,
                displayName = displayName,
                isHealthy = res.isSuccess,
                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                statusMessage = "Online (${res.items.size} sample items)"
            )
        } catch (t: Throwable) {
            SourceHealth(
                sourceId = sourceId,
                displayName = displayName,
                isHealthy = false,
                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                statusMessage = t.message ?: "Feed error"
            )
        }
    }
}

class UserMagnetImportDiscoverySource : DiscoverySource {
    override val sourceId: String = "user_imported_magnets"
    override val displayName: String = "User-Imported Magnet & Torrent Links"
    override val category: SourceCategory = SourceCategory.USER_IMPORTED_MAGNETS

    private val importedItems = ConcurrentHashMap<String, SourceItem>()

    fun importMagnetOrTorrent(
        magnetOrTorrentUri: String,
        displayNameOverride: String? = null,
        fileSizeBytes: Long? = null
    ): SourceItem {
        val infoHash = CatalogueDeduplicator.normalizeInfoHash(magnetOrTorrentUri)
        val dnParam = extractMagnetDisplayName(magnetOrTorrentUri)
        val rawName = displayNameOverride?.takeIf { it.isNotBlank() }
            ?: dnParam
            ?: infoHash
            ?: magnetOrTorrentUri.substringAfterLast('/')
        val parsed = ReleaseFilenameParser.parse(rawName)
        val inferredType = when {
            parsed.absoluteEpisode != null && parsed.releaseGroup != null -> MediaType.ANIME
            parsed.season != null || parsed.episode != null || parsed.isSeasonPack -> MediaType.TV_SERIES
            else -> MediaType.MOVIE
        }
        val id = "import_${infoHash ?: rawName.hashCode().toUInt().toString(16)}"
        val item = SourceItem(
            itemId = id,
            sourceId = sourceId,
            sourceDisplayName = displayName,
            title = parsed.title.ifBlank { rawName },
            rawReleaseFilename = rawName,
            mediaType = inferredType,
            year = parsed.year,
            season = parsed.season,
            episode = parsed.episode,
            isSeasonPack = parsed.isSeasonPack,
            quality = parsed.resolution,
            codec = parsed.codec,
            container = parsed.container,
            audio = parsed.audio,
            hdrFormat = parsed.hdrFormat,
            edition = parsed.edition,
            infoHash = infoHash,
            magnetOrTorrentUrl = magnetOrTorrentUri,
            fileSizeBytes = fileSizeBytes,
            authorized = true
        )
        importedItems[id] = item
        return item
    }

    override suspend fun search(query: String, filters: SearchFilters): SourceResult {
        val normQuery = ReleaseFilenameParser.normalizeTitleForMatching(query)
        val list = importedItems.values.filter { item ->
            val matchesQuery = normQuery.isBlank() ||
                ReleaseFilenameParser.normalizeTitleForMatching(item.title).contains(normQuery) ||
                item.rawReleaseFilename.lowercase(Locale.ROOT).contains(normQuery)
            val matchesType = filters.mediaType == null || item.mediaType == filters.mediaType
            matchesQuery && matchesType
        }
        return SourceResult(
            sourceId = sourceId,
            sourceDisplayName = displayName,
            items = list,
            totalFound = list.size,
            page = 1,
            hasMore = false,
            latencyMs = 1L
        )
    }

    override suspend fun getDetails(itemId: String): SourceItem? = importedItems[itemId]

    override suspend fun healthCheck(): SourceHealth {
        return SourceHealth(
            sourceId = sourceId,
            displayName = displayName,
            isHealthy = true,
            latencyMs = 1L,
            statusMessage = "Ready (${importedItems.size} user imports)"
        )
    }

    private fun extractMagnetDisplayName(uri: String): String? {
        val match = Regex("""[?&]dn=([^&]+)""", RegexOption.IGNORE_CASE).find(uri) ?: return null
        return runCatching {
            java.net.URLDecoder.decode(match.groupValues[1], "UTF-8")
        }.getOrNull()
    }
}

class LocalMediaStoreDiscoverySource(
    private val localMediaProvider: suspend () -> List<MediaItemDomain>
) : DiscoverySource {
    override val sourceId: String = "local_mediastore"
    override val displayName: String = "Local Device MediaStore"
    override val category: SourceCategory = SourceCategory.LOCAL_MEDIASTORE

    override suspend fun search(query: String, filters: SearchFilters): SourceResult {
        val startMs = System.currentTimeMillis()
        val normQuery = ReleaseFilenameParser.normalizeTitleForMatching(query)
        val allLocal = localMediaProvider().filter { it.isVideo }
        val mapped = allLocal.mapNotNull { local ->
            val parsed = ReleaseFilenameParser.parse(local.title)
            val matchesQuery = normQuery.isBlank() ||
                ReleaseFilenameParser.normalizeTitleForMatching(parsed.title).contains(normQuery) ||
                local.title.lowercase(Locale.ROOT).contains(normQuery)
            if (!matchesQuery) return@mapNotNull null

            val inferredType = if (parsed.season != null || parsed.episode != null) MediaType.TV_SERIES else MediaType.MOVIE
            if (filters.mediaType != null && filters.mediaType != inferredType) return@mapNotNull null

            SourceItem(
                itemId = "local_${local.uriString.hashCode().toUInt().toString(16)}",
                sourceId = sourceId,
                sourceDisplayName = displayName,
                title = parsed.title.ifBlank { local.title },
                rawReleaseFilename = local.title,
                mediaType = inferredType,
                year = parsed.year,
                season = parsed.season,
                episode = parsed.episode,
                quality = parsed.resolution,
                codec = parsed.codec,
                container = parsed.container,
                audio = parsed.audio,
                hdrFormat = parsed.hdrFormat,
                edition = parsed.edition,
                streamUrl = local.uriString,
                subtitleUrl = local.subtitleUri,
                fileSizeBytes = local.sizeBytes,
                authorized = true
            )
        }
        return SourceResult(
            sourceId = sourceId,
            sourceDisplayName = displayName,
            items = mapped,
            totalFound = mapped.size,
            page = 1,
            hasMore = false,
            latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        )
    }

    override suspend fun getDetails(itemId: String): SourceItem? {
        return search("", SearchFilters()).items.firstOrNull { it.itemId == itemId }
    }

    override suspend fun healthCheck(): SourceHealth {
        val count = runCatching { localMediaProvider().count { it.isVideo } }.getOrDefault(0)
        return SourceHealth(
            sourceId = sourceId,
            displayName = displayName,
            isHealthy = true,
            latencyMs = 1L,
            statusMessage = "Ready ($count local videos)"
        )
    }
}

private fun DiscoverItem.toSourceItem(sourceId: String, sourceDisplayName: String): SourceItem {
    val best = bestSource
    val parsed = ReleaseFilenameParser.parse(title)
    val mappedType = when {
        category == DiscoverCategory.ANIME -> MediaType.ANIME
        isSeries || category == DiscoverCategory.WEB_SERIES -> MediaType.TV_SERIES
        else -> MediaType.MOVIE
    }
    val rawUrl = best?.torrentOrMagnetUrl
    val infoHash = CatalogueDeduplicator.normalizeInfoHash(rawUrl)
    return SourceItem(
        itemId = id,
        sourceId = sourceId,
        sourceDisplayName = sourceDisplayName,
        title = parsed.title.ifBlank { title },
        rawReleaseFilename = best?.serverLabel ?: title,
        mediaType = mappedType,
        year = year ?: parsed.year,
        season = parsed.season,
        episode = parsed.episode,
        isSeasonPack = best?.isBatchPack == true || parsed.isSeasonPack,
        posterUrl = posterUrl,
        backdropUrl = backdropUrl,
        overview = synopsis,
        genres = genres,
        rating = rating,
        quality = best?.qualityLabel ?: parsed.resolution,
        codec = parsed.codec,
        container = parsed.container,
        audio = parsed.audio,
        hdrFormat = parsed.hdrFormat,
        edition = parsed.edition,
        infoHash = infoHash,
        magnetOrTorrentUrl = rawUrl,
        streamUrl = best?.streamUrl ?: bestStreamUrl,
        subtitleUrl = best?.subtitles?.firstOrNull()?.url,
        fileSizeBytes = best?.fileSizeBytes?.takeIf { it > 0L },
        seeders = best?.healthScore,
        authorized = true
    )
}
