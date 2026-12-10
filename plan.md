# **Complete implementation blueprint: Multi-source media discovery app**



Architecture ready for implementation

Jetpack Compose + Kotlin



I recommend building this as a local-first Android application with a unified media catalog, rather than a conventional torrent client.

The objective is to make different sources look like one organized media platform, even when their metadata formats are completely different.

The system should support:

- Movies
- Web series and TV shows
- Anime
- Games
- Software
- Documentaries
- Music
- Other configurable categories

It should also support multiple releases for one movie, multiple versions of an episode, season-wise organization, poster and backdrop enrichment, technical specifications, source information, and seed-based sorting.

**Important implementation boundary:** I can provide working ingestion, parsing, metadata matching, deduplication, database, and UI code for documented or authorized sources. I won't provide targeted extractors for harvesting unauthorized magnet links from Nyaa.si or Ext.to. Those sources can be represented through permitted integrations or user-provided metadata, without bypassing their access restrictions.

# **1. Final application architecture**

# **MEDIAHUB**

Unified discovery and library engine

[Movie Streaming App by Alexander Wachowski on Dribbble](https://images.openai.com/static-rsc-4/N58RpFm4NXUBv0fikMOhsMPKCiMtQMkfuHNTXOQ3S64bdmu4CoOPHsO-5ElIXdlfDdw4xRgZYVGloC7tiaeGKuhhmIG8yHWF-2ZYtQ3TdG4TgvFRm7jkWFPtpLZIh73uHyLLWHC9Xb_FmFj59ohW_fIjxKiGln6dSRlMqdMVmBQ?purpose=inline)

[Anime streaming app by John Chukwuka on Dribbble](https://images.openai.com/static-rsc-4/pThJ6GNG5Za2vQwp40piOOEys4dqWUMDppKMVxjiCst_-uCCelVEJb6OvyxJpYddQdTyTrpinL9co8Zj9wLfbHSjst3U_HYNXvje5kwg0lk--FO9QtSQngPtV8n2JXG2bTSa0dMg54OAC6al6hTdskdpiFOlASVr9nHNAFr9aXM?purpose=inline)

[GameHub — Gaming Discovery Mobile App UI by M Rabbi Rezwan🔥 for Nodus Labs - Product on Dribbble](https://images.openai.com/static-rsc-4/gmipQ3sAC_ZPnbG74JqMSyr8jt0kNvW3z_FAORFAhl4TYPE2dIlg83ljDHXmwMjODlcWf0s8wnr5Sj5nuGrjkKSLdI4Hnk5Epod0mvmMDr95e1gTa6rR7FtmfuNvALWef9uYzuI693C73d8Fo3owPL9c0V6Ujo4h2U8jMKWf4s4?purpose=inline)

14

Movies

Series

Anime

Games

Software

Library

## **System data flow**

\#chatgpt-mermaid-\_r_b7q\_{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;fill:rgb(237, 237, 237);}@keyframes edge-animation-frame{from{stroke-dashoffset:0;}}@keyframes dash{to{stroke-dashoffset:0;}}#chatgpt-mermaid-\_r_b7q\_ .edge-animation-slow{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 50s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-\_r_b7q\_ .edge-animation-fast{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 20s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-\_r_b7q\_ .error-icon{fill:rgb(48, 48, 48);}#chatgpt-mermaid-\_r_b7q\_ .error-text{fill:rgb(237, 237, 237);stroke:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_b7q\_ .edge-thickness-normal{stroke-width:1px;}#chatgpt-mermaid-\_r_b7q\_ .edge-thickness-thick{stroke-width:3.5px;}#chatgpt-mermaid-\_r_b7q\_ .edge-pattern-solid{stroke-dasharray:0;}#chatgpt-mermaid-\_r_b7q\_ .edge-thickness-invisible{stroke-width:0;fill:none;}#chatgpt-mermaid-\_r_b7q\_ .edge-pattern-dashed{stroke-dasharray:3;}#chatgpt-mermaid-\_r_b7q\_ .edge-pattern-dotted{stroke-dasharray:2;}#chatgpt-mermaid-\_r_b7q\_ .marker{fill:rgb(175, 175, 175);stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_b7q\_ .marker.cross{stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_b7q\_ svg{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;}#chatgpt-mermaid-\_r_b7q\_ p{margin:0;}#chatgpt-mermaid-\_r_b7q\_ .label{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_b7q\_ .cluster-label text{fill:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_b7q\_ .cluster-label span{color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_b7q\_ .cluster-label span p{background-color:transparent;}#chatgpt-mermaid-\_r_b7q\_ .label text,#chatgpt-mermaid-\_r_b7q\_ span{fill:rgb(237, 237, 237);color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_b7q\_ .node rect,#chatgpt-mermaid-\_r_b7q\_ .node circle,#chatgpt-mermaid-\_r_b7q\_ .node ellipse,#chatgpt-mermaid-\_r_b7q\_ .node polygon,#chatgpt-mermaid-\_r_b7q\_ .node path{fill:rgb(9, 23, 44);stroke:rgb(31, 78, 148);stroke-width:1px;}#chatgpt-mermaid-\_r_b7q\_ .rough-node .label text,#chatgpt-mermaid-\_r_b7q\_ .node .label text,#chatgpt-mermaid-\_r_b7q\_ .image-shape .label,#chatgpt-mermaid-\_r_b7q\_ .icon-shape .label{text-anchor:middle;}#chatgpt-mermaid-\_r_b7q\_ .node .katex path{fill:#000;stroke:#000;stroke-width:1px;}#chatgpt-mermaid-\_r_b7q\_ .rough-node .label,#chatgpt-mermaid-\_r_b7q\_ .node .label,#chatgpt-mermaid-\_r_b7q\_ .image-shape .label,#chatgpt-mermaid-\_r_b7q\_ .icon-shape .label{text-align:center;}#chatgpt-mermaid-\_r_b7q\_ .node.clickable{cursor:pointer;}#chatgpt-mermaid-\_r_b7q\_ .root .anchor path{fill:rgb(175, 175, 175)!important;stroke-width:0;stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_b7q\_ .arrowheadPath{fill:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_b7q\_ .edgePath .path{stroke:rgb(175, 175, 175);stroke-width:1px;}#chatgpt-mermaid-\_r_b7q\_ .flowchart-link{stroke:rgb(175, 175, 175);fill:none;}#chatgpt-mermaid-\_r_b7q\_ .edgeLabel{background-color:rgb(0, 0, 0);text-align:center;}#chatgpt-mermaid-\_r_b7q\_ .edgeLabel p{background-color:rgb(0, 0, 0);}#chatgpt-mermaid-\_r_b7q\_ .edgeLabel rect{opacity:0.5;background-color:rgb(0, 0, 0);fill:rgb(0, 0, 0);}#chatgpt-mermaid-\_r_b7q\_ .labelBkg{background-color:rgba(0, 0, 0, 0.5);}#chatgpt-mermaid-\_r_b7q\_ .cluster rect{fill:rgb(48, 48, 48);stroke:rgba(255, 255, 255, 0.15);stroke-width:1px;}#chatgpt-mermaid-\_r_b7q\_ .cluster text{fill:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_b7q\_ .cluster span{color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_b7q\_ div.mermaidTooltip{position:absolute;text-align:center;max-width:200px;padding:2px;font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:12px;background:rgb(48, 48, 48);border:1px solid rgba(255, 255, 255, 0.15);border-radius:2px;pointer-events:none;z-index:100;}#chatgpt-mermaid-\_r_b7q\_ .flowchartTitleText{text-anchor:middle;font-size:18px;fill:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_b7q\_ rect.text{fill:none;stroke-width:0;}#chatgpt-mermaid-\_r_b7q\_ .icon-shape,#chatgpt-mermaid-\_r_b7q\_ .image-shape{background-color:rgb(0, 0, 0);text-align:center;}#chatgpt-mermaid-\_r_b7q\_ .icon-shape p,#chatgpt-mermaid-\_r_b7q\_ .image-shape p{background-color:rgb(0, 0, 0);padding:2px;}#chatgpt-mermaid-\_r_b7q\_ .icon-shape .label rect,#chatgpt-mermaid-\_r_b7q\_ .image-shape .label rect{opacity:0.5;background-color:rgb(0, 0, 0);fill:rgb(0, 0, 0);}#chatgpt-mermaid-\_r_b7q\_ .label-icon{display:inline-block;height:1em;overflow:visible;vertical-align:-0.125em;}#chatgpt-mermaid-\_r_b7q\_ .node .label-icon path{fill:currentColor;stroke:revert;stroke-width:revert;}#chatgpt-mermaid-\_r_b7q\_ .node .neo-node{stroke:rgb(31, 78, 148);}#chatgpt-mermaid-\_r_b7q\_ [data-look="neo"].node rect,#chatgpt-mermaid-\_r_b7q\_ [data-look="neo"].cluster rect,#chatgpt-mermaid-\_r_b7q\_ [data-look="neo"].node polygon{stroke:url(#chatgpt-mermaid-\_r_b7q\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_b7q\_ [data-look="neo"].swimlane.cluster rect{filter:none;}#chatgpt-mermaid-\_r_b7q\_ [data-look="neo"].node path{stroke:url(#chatgpt-mermaid-\_r_b7q\_-gradient);stroke-width:1px;}#chatgpt-mermaid-\_r_b7q\_ [data-look="neo"].node .outer-path{filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_b7q\_ [data-look="neo"].node .neo-line path{stroke:rgb(31, 78, 148);filter:none;}#chatgpt-mermaid-\_r_b7q\_ [data-look="neo"].node circle{stroke:url(#chatgpt-mermaid-\_r_b7q\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_b7q\_ [data-look="neo"].node circle .state-start{fill:#000000;}#chatgpt-mermaid-\_r_b7q\_ [data-look="neo"].icon-shape .icon{fill:url(#chatgpt-mermaid-\_r_b7q\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_b7q\_ [data-look="neo"].icon-shape .icon-neo path{stroke:url(#chatgpt-mermaid-\_r_b7q\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_b7q\_ .node text{font-size:14px;font-weight:600;letter-spacing:normal;fill:rgb(153, 206, 255);}#chatgpt-mermaid-\_r_b7q\_ .edgeLabels text{font-size:13px;font-weight:600;letter-spacing:-0.08px;fill:rgb(153, 206, 255);}#chatgpt-mermaid-\_r_b7q\_ .node tspan[font-weight="normal"],#chatgpt-mermaid-\_r_b7q\_ .edgeLabels tspan[font-weight="normal"]{font-weight:600;}#chatgpt-mermaid-\_r_b7q\_ .edgeLabel .label rect{opacity:1;rx:13px;ry:13px;fill:rgb(0, 14, 26);stroke:rgb(26, 62, 95);stroke-width:1px;}#chatgpt-mermaid-\_r_b7q\_ .node rect,#chatgpt-mermaid-\_r_b7q\_ .node circle,#chatgpt-mermaid-\_r_b7q\_ .node ellipse,#chatgpt-mermaid-\_r_b7q\_ .node polygon,#chatgpt-mermaid-\_r_b7q\_ .node path{fill:rgb(0, 40, 77);stroke:rgba(255, 255, 255, 0.1);stroke-width:1px;}#chatgpt-mermaid-\_r_b7q\_ .node rect{rx:16px;ry:16px;}#chatgpt-mermaid-\_r_b7q\_ .mermaid-decision .label-container{fill:rgb(0, 14, 26);stroke:rgb(26, 62, 95);stroke-dasharray:2,2;}#chatgpt-mermaid-\_r_b7q\_ .edgePaths .flowchart-link{stroke:rgb(175, 175, 175);stroke-width:1px;stroke-linecap:round;stroke-linejoin:round;}#chatgpt-mermaid-\_r_b7q\_ .marker{fill:rgb(175, 175, 175);stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_b7q\_ :root{--mermaid-font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";}Source RegistrySource AdaptersRaw MetadataValidation and NormalizationRelease ParserIdentity ResolverDeduplication EngineMedia CatalogMetadata EnrichmentRoom DatabaseSearch and SortingJetpack Compose UITMDBAniList / JikanGame Metadata APIsUser Library

### **Most important architectural decision**

Keep these three entities separate:

1. **Media:** The actual movie, show, anime, or game.
2. **Release:** A particular version or edition of that media.
3. **Source:** Where that release's information originated.

For example:

```
Interstellar (2014)                 MEDIA
│
├── Release A                       RELEASE
│   ├── 1080p
│   ├── HEVC
│   ├── 2.4 GB
│   └── Source Alpha
│
├── Release B                       RELEASE
│   ├── 2160p
│   ├── AV1
│   ├── 8.2 GB
│   └── Source Beta
│
└── Release C                       RELEASE
    ├── 1080p
    ├── x264
    ├── 1.8 GB
    └── Source Gamma
```

All three releases appear under one movie. This prevents the catalog from showing the same movie three times.

# **2. Recommended project structure**

Use feature-based organization and separate data processing from UI.

```
app/
│
├── core/
│   ├── database/
│   │   ├── MediaDatabase.kt
│   │   ├── MediaDao.kt
│   │   ├── ReleaseDao.kt
│   │   └── entities/
│   │
│   ├── network/
│   │   ├── HttpClientFactory.kt
│   │   └── NetworkResult.kt
│   │
│   ├── common/
│   │   ├── AppDispatchers.kt
│   │   ├── Constants.kt
│   │   └── Result.kt
│   │
│   └── design/
│
├── data/
│   ├── sources/
│   │   ├── SourceAdapter.kt
│   │   ├── SourceRegistry.kt
│   │   ├── RssSourceAdapter.kt
│   │   └── JsonSourceAdapter.kt
│   │
│   ├── metadata/
│   │   ├── TmdbProvider.kt
│   │   ├── AniListProvider.kt
│   │   ├── GameMetadataProvider.kt
│   │   └── MetadataMatcher.kt
│   │
│   ├── normalization/
│   │   ├── TitleNormalizer.kt
│   │   ├── ReleaseParser.kt
│   │   └── CategoryResolver.kt
│   │
│   ├── deduplication/
│   │   ├── ReleaseDeduplicator.kt
│   │   └── MediaIdentityResolver.kt
│   │
│   └── repository/
│       ├── MediaRepositoryImpl.kt
│       └── LibraryRepositoryImpl.kt
│
├── domain/
│   ├── model/
│   ├── repository/
│   └── usecase/
│       ├── SearchMediaUseCase.kt
│       ├── GroupReleasesUseCase.kt
│       ├── SortReleasesUseCase.kt
│       └── EnrichMetadataUseCase.kt
│
├── features/
│   ├── home/
│   ├── search/
│   ├── movies/
│   ├── series/
│   ├── anime/
│   ├── games/
│   ├── details/
│   ├── releases/
│   ├── library/
│   └── settings/
│
└── workers/
    ├── CatalogSyncWorker.kt
    └── MetadataRefreshWorker.kt
```

Do not put HTML parsing, HTTP requests, or database operations inside Composable functions.

# **3. Dependencies**

Use Kotlin, coroutines and Android Jetpack libraries.

A practical dependency set:

```
dependencies {
    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)

    // Lifecycle
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    // Database
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Network
    implementation("io.ktor:ktor-client-core:<ktor-version>")
    implementation("io.ktor:ktor-client-okhttp:<ktor-version>")
    implementation("io.ktor:ktor-client-content-negotiation:<ktor-version>")
    implementation("io.ktor:ktor-serialization-kotlinx-json:<ktor-version>")

    // JSON
    implementation(libs.kotlinx.serialization.json)

    // Images
    implementation(libs.coil.compose)

    // Pagination
    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.paging.compose)

    // Background processing
    implementation(libs.androidx.work.runtime.ktx)

    // Dependency injection
    implementation(libs.hilt.android)
}
```

Use compatible versions from your existing version catalog rather than mixing arbitrary dependency versions.

Official references:

- [Android architecture recommendations](https://developer.android.com/topic/architecture/recommendations?authuser=517\&utm_source=chatgpt.com)
- [Paging 3](https://developer.android.com/topic/libraries/architecture/paging/v3-overview?authuser=117\&hl=en\&utm_source=chatgpt.com)
- [Ktor Android client](https://ktor.io/docs/client-engines.html?utm_source=chatgpt.com)

# **4. Unified data models**

This is the foundation. If the data model is wrong, every screen will eventually become a collection of special cases.

## **4.1 Media model**

```

enum class MediaCategory {
    MOVIE,
    WEB_SERIES,
    TV_SHOW,
    ANIME,
    GAME,
    SOFTWARE,
    DOCUMENTARY,
    MUSIC,
    OTHER
}

enum class MediaStatus {
    UNKNOWN,
    ONGOING,
    COMPLETED,
    CANCELLED,
    UPCOMING
}

data class Media(
    val id: String,
    val externalId: String?,
    val category: MediaCategory,
    val title: String,
    val originalTitle: String?,
    val description: String?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val releaseYear: Int?,
    val genres: List<String>,
    val language: String?,
    val status: MediaStatus,
    val seasonCount: Int?,
    val episodeCount: Int?,
    val rating: Double?,
    val metadataProvider: String?,
    val metadataUpdatedAt: Long?
)

```

## **4.2 Release model**

A release is not a movie. It is a particular edition or file listing associated with a movie, episode, game or other media.

```

data class MediaRelease(
    val id: String,
    val mediaId: String,
    val sourceId: String,
    val sourceItemId: String?,
    val title: String,
    val normalizedTitle: String,
    val infoHash: String?,
    val season: Int?,
    val episode: Int?,
    val resolution: String?,
    val codec: String?,
    val audioCodec: String?,
    val fileSizeBytes: Long?,
    val seeders: Int?,
    val leechers: Int?,
    val publishedAt: Long?,
    val sourcePageUrl: String?,
    val authorizedContentUri: String?,
    val verified: Boolean,
    val lastCheckedAt: Long?
)

```

Notice that `authorizedContentUri` is optional. A metadata record can exist without a downloadable file reference.

## **4.3 Source model**

```
data class MediaSource(
    val id: String,
    val name: String,
    val enabled: Boolean,
    val supportedCategories: Set<MediaCategory>,
    val refreshIntervalMinutes: Int,
    val lastSyncAt: Long?,
    val status: SourceStatus
)

enum class SourceStatus {
    ACTIVE,
    DISABLED,
    RATE_LIMITED,
    ERROR
}
```

## **4.4 Episode and season models**

```
data class MediaSeason(
    val id: String,
    val mediaId: String,
    val seasonNumber: Int,
    val title: String?
)

data class MediaEpisode(
    val id: String,
    val seasonId: String,
    val episodeNumber: Int,
    val title: String?,
    val description: String?,
    val airDate: String?,
    val stillImageUrl: String?
)
```

The relationship should be:

```
Media
  └── Season
       └── Episode
            └── Multiple Releases
```

A single episode can have different resolutions, languages, encodings and release sources.

# **5. Source extraction engine**

This is where multiple websites become one system.

## **5.1 Adapter architecture**

Never write a separate search implementation for every screen.

Instead, define one contract:

```

data class SourceQuery(
    val query: String,
    val category: MediaCategory?,
    val page: Int = 1
)

data class SourceResult(
    val sourceId: String,
    val sourceItemId: String?,
    val title: String,
    val detailUrl: String?,
    val publishedAt: Long?,
    val sizeBytes: Long?,
    val seeders: Int?,
    val leechers: Int?,
    val contentReference: String?,
    val infoHash: String?
)

interface MediaSourceAdapter {
    val sourceId: String

    suspend fun search(
        query: SourceQuery
    ): List<SourceResult>

    suspend fun getDetails(
        itemId: String
    ): SourceResult?
}

```

Each adapter handles its own format and maps it into `SourceResult`.

For authorized sources, the ingestion pipeline can accept:

- JSON API responses.
- Official RSS feeds.
- Public metadata APIs.
- User-imported metadata files.
- Documented partner APIs.

### **Example: JSON source adapter**

This example consumes an authorized JSON catalog. It is deliberately independent of any particular torrent index.

```

@Serializable
data class CatalogResponse(
    val items: List<CatalogItem>
)

@Serializable
data class CatalogItem(
    val id: String,
    val title: String,
    val detailUrl: String? = null,
    val sizeBytes: Long? = null,
    val seeders: Int? = null,
    val leechers: Int? = null,
    val publishedAt: Long? = null
)

class JsonCatalogAdapter(
    private val client: HttpClient,
    private val endpoint: String
) : MediaSourceAdapter {

    override val sourceId = "authorized-json"

    override suspend fun search(
        query: SourceQuery
    ): List<SourceResult> {
        val response = client.get(endpoint) {
            parameter("q", query.query)
            parameter("page", query.page)
        }.body<CatalogResponse>()

        return response.items.map { item ->
            SourceResult(
                sourceId = sourceId,
                sourceItemId = item.id,
                title = item.title,
                detailUrl = item.detailUrl,
                publishedAt = item.publishedAt,
                sizeBytes = item.sizeBytes,
                seeders = item.seeders,
                leechers = item.leechers,
                contentReference = null,
                infoHash = null
            )
        }
    }

    override suspend fun getDetails(
        itemId: String
    ): SourceResult? = null
}

```

Implement each real source adapter according to its actual documented response schema. Don't assume every site has the same fields.

## **5.2 Source registry**

```
class SourceRegistry(
    adapters: List<MediaSourceAdapter>
) {
    private val sources = adapters.associateBy {
        it.sourceId
    }

    fun enabledSources(): List<MediaSourceAdapter> {
        return sources.values.toList()
    }

    fun get(id: String): MediaSourceAdapter? {
        return sources[id]
    }
}
```

## **5.3 Parallel aggregation**

A search should not wait for every source sequentially.

Use bounded concurrency and isolate source failures.

```
class DiscoveryEngine(
    private val registry: SourceRegistry
) {
    suspend fun search(
        query: SourceQuery
    ): List<SourceResult> = supervisorScope {

        registry.enabledSources()
            .map { adapter ->
                async(Dispatchers.IO) {
                    runCatching {
                        adapter.search(query)
                    }.getOrElse {
                        emptyList()
                    }
                }
            }
            .awaitAll()
            .flatten()
    }
}
```

For production, add a semaphore, per-source timeout, rate limit and error reporting. Do not silently discard all failures without recording diagnostics.

**Important:** Don't use unlimited parallel requests. That is a quick way to get rate-limited and make your battery cry.

# **6. Release title parsing and technical metadata**

This is one of the most important components.

A release title can contain:

```
Example.Movie.2024.1080p.WEB-DL.HEVC.DDP5.1-GROUP
Example.Series.S02E05.720p.WEB.x264
Example.Anime.S01E12.1080p.BluRay.FLAC
```

You need to extract:

| Field          | Example       |
| -------------- | ------------- |
| Title          | Example Movie |
| Year           | 2024          |
| Season         | 2             |
| Episode        | 5             |
| Resolution     | 1080p         |
| Source quality | WEB-DL        |
| Video codec    | HEVC          |
| Audio codec    | DDP5.1        |
| Release group  | GROUP         |

### **6.1 Parsed release model**

```

data class ParsedRelease(
    val title: String,
    val year: Int?,
    val season: Int?,
    val episode: Int?,
    val resolution: String?,
    val sourceQuality: String?,
    val videoCodec: String?,
    val audioCodec: String?,
    val releaseGroup: String?
)

```

### **6.2 Basic parser**

```

object ReleaseParser {

    private val seasonEpisode =
        Regex("""(?i)S(\d{1,2})E(\d{1,3})""")

    private val resolution =
        Regex("""(?i)\b(2160p|1440p|1080p|720p|480p|4K)\b""")

    private val year =
        Regex("""\b(19\d{2}|20\d{2})\b""")

    private val codecs = listOf(
        "AV1", "HEVC", "H265", "H264",
        "X265", "X264", "VP9"
    )

    private val audioCodecs = listOf(
        "TRUEHD", "DTS-HD", "DTS",
        "DDP", "EAC3", "AAC", "FLAC"
    )

    fun parse(input: String): ParsedRelease {
        val se = seasonEpisode.find(input)

        val detectedYear = year.find(input)
            ?.value?.toIntOrNull()

        val detectedResolution =
            resolution.find(input)?.value?.uppercase()

        val codec = codecs.firstOrNull {
            input.contains(it, ignoreCase = true)
        }

        val audio = audioCodecs.firstOrNull {
            input.contains(it, ignoreCase = true)
        }

        val quality = listOf(
            "WEB-DL", "WEBRIP", "BLURAY",
            "BDRIP", "HDTV"
        ).firstOrNull {
            input.contains(it, ignoreCase = true)
        }

        val cleaned = input
            .replace(seasonEpisode, " ")
            .replace(year, " ")
            .replace(resolution, " ")
            .replace(Regex("""[._]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        return ParsedRelease(
            title = cleaned,
            year = detectedYear,
            season = se?.groupValues?.get(1)?.toIntOrNull(),
            episode = se?.groupValues?.get(2)?.toIntOrNull(),
            resolution = detectedResolution,
            sourceQuality = quality,
            videoCodec = codec,
            audioCodec = audio,
            releaseGroup = null
        )
    }
}

```

This is a starter parser, not a complete scene-release parser. A production implementation should also handle:

- `2x05` episode notation.
- Anime absolute episode numbers.
- Season packs.
- Multi-episode files.
- Special episodes and OVAs.
- Regional titles.
- Remakes with identical names.
- Different punctuation and transliterations.
- Game editions, platforms and version numbers.

Do not classify games using movie-release regexes. Create category-specific parsers.

# **7. Deduplication engine**

This needs two different levels of deduplication.

**Level 1: Release deduplication**

Identifies the same underlying release appearing on multiple sources.

**Level 2: Media deduplication**

Groups different releases belonging to the same movie, show, anime or game.

## **7.1 Deduplication priority**

| Priority | Matching strategy                                   | Reliability    |
| -------- | --------------------------------------------------- | -------------- |
| 1        | Exact valid infohash                                | Very high      |
| 2        | Source-provided canonical ID                        | High           |
| 3        | Exact normalized title + technical fingerprint      | Medium-high    |
| 4        | Canonical media ID + episode + file characteristics | Medium-high    |
| 5        | Fuzzy title matching                                | Candidate only |

Never merge two records just because their names look similar.

For example:

```
Dune (1984)
Dune (2021)
Dune: Part Two (2024)
```

These must remain separate media entities.

## **7.2 Title normalization**

```

object TitleNormalizer {

    fun normalize(value: String): String {
        return value
            .lowercase()
            .replace(Regex("""[._\-]+"""), " ")
            .replace(Regex("""[^\p{L}\p{N}\s]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}

```

## **7.3 Exact release fingerprint**

For authorized catalog records, use a stable fingerprint:

```

import java.security.MessageDigest

object ReleaseFingerprint {

    fun create(
        normalizedTitle: String,
        season: Int?,
        episode: Int?,
        resolution: String?,
        codec: String?,
        sizeBytes: Long?
    ): String {
        val canonical = listOf(
            normalizedTitle,
            season?.toString().orEmpty(),
            episode?.toString().orEmpty(),
            resolution.orEmpty(),
            codec.orEmpty(),
            sizeBytes?.toString().orEmpty()
        ).joinToString("|")

        return MessageDigest
            .getInstance("SHA-256")
            .digest(canonical.toByteArray())
            .joinToString("") {
                "%02x".format(it)
            }
    }
}

```

This fingerprint is a candidate grouping key, not proof that two releases are identical. Size and title alone are insufficient.

## **7.4 Merge duplicate source records**

Do not delete the original source records. Preserve provenance.

```
Canonical Release
  ├── Source A record
  ├── Source B record
  └── Source C record
```

Each source may report different seed counts and availability.

Store these independently:

```
data class SourceObservation(
    val sourceId: String,
    val releaseId: String,
    val seeders: Int?,
    val leechers: Int?,
    val observedAt: Long
)
```

That allows you to display:

- Best observed seeder count.
- Latest observation.
- Per-source seeder count.
- Source availability.
- Historical changes.

Never add seeders across sources. The same swarm can appear on multiple indexes, so summing would inflate the number.

# **8. Database design with Room**

I recommend at least six tables.

| Table            | Purpose                               |
| ---------------- | ------------------------------------- |
| `media`          | Canonical movie/show/game             |
| `seasons`        | Season information                    |
| `episodes`       | Individual episodes                   |
| `releases`       | Distinct media releases               |
| `source_records` | Source-specific records               |
| `observations`   | Time-series seed and peer information |

Additional tables:

- `metadata_cache`
- `genres`
- `media_genres`
- `favorites`
- `watch_history`
- `source_config`
- `search_history`

## **8.1 Release entity**

```

@Entity(
    tableName = "releases",
    indices = [
        Index("mediaId"),
        Index("fingerprint", unique = true),
        Index("infoHash"),
        Index(value = ["mediaId", "season", "episode"])
    ]
)
data class ReleaseEntity(
    @PrimaryKey
    val id: String,

    val mediaId: String,
    val fingerprint: String,
    val infoHash: String?,
    val title: String,

    val season: Int?,
    val episode: Int?,

    val resolution: String?,
    val codec: String?,
    val fileSizeBytes: Long?,

    val verified: Boolean,
    val publishedAt: Long?
)

```

For a multi-source system, enforce uniqueness on canonical release identity, but keep source-specific observations in a separate table. Handle nullable fields and fingerprint collisions explicitly.

## **8.2 Sorting query**

```
@Dao
interface ReleaseDao {

    @Query("""
        SELECT * FROM releases
        WHERE mediaId = :mediaId
        ORDER BY publishedAt DESC
    """)
    fun observeReleases(
        mediaId: String
    ): Flow<List<ReleaseEntity>>
}
```

For seed sorting, use the most recent observation, not a permanently stored seed count in the release record.

## **8.3 Database indexing**

Index the fields used frequently:

```
media.category
media.normalizedTitle
media.externalId
releases.mediaId
releases.fingerprint
releases.infoHash
releases.season
releases.episode
observations.releaseId
observations.observedAt
```

Use Room migrations. Never casually destroy the user's library when changing the database schema.

# **9. TMDB metadata enrichment**

This is what makes the application look like a real media catalog instead of a collection of raw release names.

Use multiple metadata providers according to media category.

[The Movie Database Addon - Stremio Addons](https://images.openai.com/static-rsc-4/x9gOihvKM-WMUT2qwIJe5EWn60JehBTF_mABJJz_p7Swswd2ZQPbP7aPBxtJ_QWLPzIQlXsD-jo9Nvq2FK2Ppe2Qxng9mm_ini0cxN_UireVeuGwyuDBcduF7vRRXpUzyEAyCG_RlWBPx2487wTDB5lpeqn8z0btU9ubECoQjZU?purpose=inline)

**TMDB**

Movies, TV shows, seasons, episodes, posters, backdrops, genres, ratings, descriptions and cast.

[Official API search and details documentation](https://developer.themoviedb.org/docs/search-and-query-for-details?utm_source=chatgpt.com)

[File:AniList logo.svg - Wikimedia Commons](https://images.openai.com/static-rsc-4/5d3JoNSjfGSL9PwMst4g31m96hOJQNyK1elE5l_aGLo4tGbPswO3e1igiYIhZMXbZ9NvMOnQPQOSlCe94B-wbF5DotT2gP-0e54PVCYjMSgPlgoaH4JpTrX4AGj4JcTM0t0DhefU5dwbAsosP8htbtKZR64b0G4zc-GpXgoTTHc?purpose=inline)

**AniList**

Anime titles, alternate names, episode counts, seasons, descriptions and cover images.

[AniList GraphQL documentation](https://anilist.gitbook.io/anilist-apiv2-docs/?utm_source=chatgpt.com)

[IGDB](https://images.openai.com/static-rsc-4/86-as5duXHvf05Mk0sX1EtRrPUxsRldSjC6FnAFM9YSahqqQm7JWjDVkpHPmf-Wfwa1vUP1eChG48rcaF7ZUXyzTiL6IYtnDOlVAaVPRUnH9khzvgoc0N8f-2ZwMkPTCYiPE3rgFgWw7I4ZNdil_aoJszQ3vRK-SyeMcPMFYvGk?purpose=inline)

**IGDB**

Game covers, screenshots, platforms, developers, publishers, genres and release dates.

[IGDB API documentation](https://api-docs.igdb.com/?utm_source=chatgpt.com)

[They Told Us They Didn’t Like Our Rating System. They Lied | by Serge Ulankin | RAWG | Medium](https://images.openai.com/static-rsc-4/ycQM4_FcKtjT1sFdwoBkNSlTz4ezkVyxIcNDGderIhB9q442jZdzWV_NKz7KGXhb141h0okNDEeK0g426ACG-q9RR97NtaZ1RCc0s9vtTf2venwWfPAMT36Kt9N2gxhuwHfUlkjowOLxRvcRH05y4r5vrya-zfCs05QvxKuXuQw?purpose=inline)

**RAWG**

Alternative game metadata, artwork, screenshots and platform information.

[RAWG API documentation](https://rawg.io/apidocs?utm_source=chatgpt.com)

### **9.1 Metadata resolution workflow**

When an incoming release has no poster or description:

```
Incoming release
       |
       v
Parse title + year
       |
       v
Identify media category
       |
       v
Search metadata provider
       |
       v
Candidate matching
       |
       +---- Strong match ----> Auto attach
       |
       +---- Weak match ------> Manual review
       |
       +---- No match --------> Keep pending
       |
       v
Save canonical metadata
       |
       v
Cache poster + backdrop references
```

### **9.2 TMDB matching strategy**

Never match only by title.

Use:

1. Normalized title.
2. Release year.
3. Original title.
4. Media type.
5. Language.
6. External ID, if available.
7. Exact season/episode data when applicable.

TMDB recommends a search-then-details workflow, and supports image configuration and additional details through its API.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.themoviedb.org\&sz=32)

The Movie Database (TMDB)+1



### **9.3 Ktor TMDB implementation**

Store the access token in a backend proxy or securely managed configuration. A public Android APK cannot reliably conceal a static API secret.

```
@Serializable
data class TmdbSearchResponse(
    val results: List<TmdbMedia> = emptyList()
)

@Serializable
data class TmdbMedia(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    val original_title: String? = null,
    val overview: String? = null,
    val poster_path: String? = null,
    val backdrop_path: String? = null,
    val release_date: String? = null,
    val first_air_date: String? = null,
    val vote_average: Double? = null
)

class TmdbProvider(
    private val client: HttpClient,
    private val token: String
) {
    suspend fun searchMovie(
        query: String,
        year: Int? = null
    ): List<TmdbMedia> {

        return client.get(
            "https://api.themoviedb.org/3/search/movie"
        ) {
            header(
                "Authorization",
                "Bearer $token"
            )
            parameter("query", query)
            year?.let {
                parameter("year", it)
            }
        }.body<TmdbSearchResponse>().results
    }

    suspend fun searchTv(
        query: String,
        year: Int? = null
    ): List<TmdbMedia> {

        return client.get(
            "https://api.themoviedb.org/3/search/tv"
        ) {
            header(
                "Authorization",
                "Bearer $token"
            )
            parameter("query", query)
            year?.let {
                parameter("first_air_date_year", it)
            }
        }.body<TmdbSearchResponse>().results
    }
}
```

Image URL construction:

```
fun tmdbImageUrl(
    imagePath: String?,
    size: String = "w500"
): String? {
    if (imagePath.isNullOrBlank()) return null

    return "https://image.tmdb.org/t/p/$size$imagePath"
}
```

Use the API configuration response for supported image sizes rather than hardcoding them permanently.

### **9.4 Metadata confidence scoring**

Create a matching score to avoid incorrect posters.

| Matching criterion     | Weight |
| ---------------------- | ------ |
| Exact normalized title | 40     |
| Matching year          | 20     |
| Original title         | 15     |
| Category match         | 15     |
| Language match         | 5      |
| Alternate title match  | 5      |

Suggested decision rules:

- 90–100: automatic match.
- 75–89: attach provisionally.
- 50–74: ask for review.
- Below 50: do not attach.

These are initial engineering thresholds, not universal accuracy guarantees. Calibrate them against real catalog data.

Also preserve the distinction between metadata supplied by a provider and metadata inferred from a release filename.

# **10. Category-specific organization**

A major mistake would be to place all content in one flat list.

Your catalog should have category-specific structures.

## **Movies**

[How to Use | Docs aura](https://images.openai.com/static-rsc-4/7JswTR2_k-UjfI5AhO3IMW4TdUCTgylyEWKYthAgR5BeLT5FDyAMsu1f-yXoFUrO_h7qPG3TTaLhuMpO3YlBrJalBS3EUseJebRwx9S3kmr3eZFcwpNztbLhiCqUWVtstiTIq05Os8jTSVz3YJD7cg4z7RUtYarc9O6HPKdlvYo?purpose=inline)

[Cinemax Cinemax is a Movies \&amp; TV Shows app @codeKK AndroidOpen Source Website](https://images.openai.com/static-rsc-4/cF9MB8p4hfP6KAvAm9YHUzaOxMJma7ISMZf7J05qzweNjesSSLXGs1oyErR_6h9HKDAtFT5l8fcdBYRNcHteg5awJ_u27Z7wz6BoUt8qU_M6hJCA3i5pCAg7Cc1oGtIenRTetMQl2-pj5excJufi58B5LaatjKAJuzlVH3N1h14?purpose=inline)

[GitHub - transitive-bullshit/next-movie: Pick your next movie using Next.js 13 · GitHub](https://images.openai.com/static-rsc-4/U1yAz2lyodfoK6R1LEVgprO8LSPAMS2tv7tpcclcrjipCQu2Bhh_QVNrK8KgLJpXvyndjnU-RG7fpK2enUgehZ2KLE2a4oFvLvQ8w0Yj0N8RwUTyW03WfQxI78zqhFaZZ0zI6OuLu6GtJj3a8h1LNCAFlaFZzdooTPSoqcbeOkA?purpose=inline)

12

Organize by:

- Genre
- Release year
- Language
- Resolution
- Release quality
- File size
- Ratings
- Popularity

Example:

```
Movies
 ├── Action
 ├── Adventure
 ├── Sci-Fi
 ├── Comedy
 ├── Horror
 ├── Thriller
 ├── Animation
 └── Documentary
```

## **Web series and TV**

[Redirecting](https://images.openai.com/static-rsc-4/nMPZkGC0jnmao7LIItHQ55MoTTKjheBLSvmZurkps9jtYqp_IpaKJrdUiPoRoKwrDWsmpWVpBTq4K6H5hX-4O1QLMRzpblkMsYFkWiu7lPh9P-Pb-K6OeiXcA8YOeW7i5sU13Y19er2ywiZcrtyLX6KqL4Oo_cPlSGmXYlXP4Wg?purpose=inline)

[How to Download Hulu Shows and Movies Offline on PC/Mobile](https://images.openai.com/static-rsc-4/_rutTl4Gk9rphl8beYX_Pz47nDS2AU3JbjoJ81OKp3pc6iMj95E5oqx59gnJb-O4sNCF_moFvcmHh_v2X7FYr-kdZFCBolxynYtEN8ibtN7YLbQFGDqX7fvEFsmZ3HP-mFKkNRdyhzaZzJ3y4FS3bEFhzns3CzeyhI_B5oL-gYo?purpose=inline)

[YOUKU App Redesign #2 by Chicken_boy for DCU on Dribbble](https://images.openai.com/static-rsc-4/w1SL3uVE17g1m59VnaDoh0-llprX5hhjL7wfGSGgyxAYP2bIwdC_5Od1YoDm-LbV3WTHJWZDW1QBLEiupNu2zf07tIPGAbZ66h2Zq6Ba6Kuw38KnZfVftU5ZmwndYW2TPDl334-iKwl4ExHN3vi7EMgHzGzwfSdfiXwE4_2xVY4?purpose=inline)

9

Structure:

```
Show
 ├── Season 1
 │    ├── Episode 1
 │    │    ├── Release A
 │    │    └── Release B
 │    └── Episode 2
 │
 └── Season 2
      ├── Episode 1
      └── Episode 2
```

Support:

- Complete season packs.
- Individual episodes.
- Specials.
- Different language versions.
- Multiple release qualities.
- Missing episode detection.

## **Anime**

[Anime streaming website by Andrew Sviatenko on Dribbble](https://images.openai.com/static-rsc-4/KPJRnOQDy6j7u8aFopsTtNlnvCgohHz4hoeJv6B7gt2iI6smVXm2IYJzAuhkQyEo2rg5hSy_29P_RDFlvoEIsRq3--o5VkC2Jrb-dbz0inMynpYCS5NA2ksUH9ytqkbN32Carpxg6cRwe_fx7f-LfMOdHBK9XfdaAdKzVpUvpyk?purpose=inline)

[New theme - Plex inspired look - Page 15 - Web App CSS - Emby Community](https://images.openai.com/static-rsc-4/PWz1DaddB_JAOtnPrEtRh8S3uZr5f59cdo4n6aqjUPAkLbVpAZJGuwKOCdGgZHGMf6-964jU3-bSbIaM1ompu0tFgu0UlvxB3MIKG2WhLO0z3HG5Ed0cJJzou2yHf2F5at_x49C7ck_J7TjPg2ZAnl5IqASc2ckMIIFg_FxIyBk?purpose=inline)

[huge anime library reccomended setup - Page 2 - General/Windows - Emby Community](https://images.openai.com/static-rsc-4/uNWlDFaJksVvRmVO4h9umZ8fy-Hm2a16lAkBRA_Rc0eesYRhXOErzr2sdZJybfJYoPywo0Dho-OQSGpep2uRYmYSbV__zCP3ccQPoZd4cfFEWihDXNqfqpQtdtCYWGKOKn-s6xOspHcWHBhbMSeDcP3shlVUGDBjsdyJjbbcWbE?purpose=inline)

15

Anime requires additional parsing logic:

- Japanese title.
- English title.
- Romaji title.
- Absolute episode number.
- Season number.
- OVA.
- ONA.
- Movies.
- Specials.
- Fansub/release group as source metadata.

Use AniList for canonical anime matching, with TMDB as a secondary source when appropriate.

## **Games**

[GOG Galaxy 2.0 gets management of games from subscriptions, and more via the Theia Update - Neowin](https://images.openai.com/static-rsc-4/AFlXXlRmUorRSgeB-DTTr5EzAs0EIuGbUKoRs_zreRb_yyqTS8BA2dStdH90uUt2m-xxZE-K_U_h_pUOv7XrcAPUIe3CtLZ2r7WXYoIODnxLWbKIwrBNoWlt69-gwW76Qf8dGBzYyIbXB7FPpPAFtoj3yqWPoCD39deHVm39AFs?purpose=inline)

[Game Details Page – Gaming Marketplace Website UI/UX Design by Ronnie Abs 👽 on Dribbble](https://images.openai.com/static-rsc-4/LCpTIC859vwYFMCMLFgUaFbWr0wZ75YNF0TdxhHppqVFoN_JQqEP1YDAwplgdlORHw0Iet4Ce_vbpPuKyxBgRt0KOitV3I-P4NVn9r9liBXh4IcAgcK6hruTxSVgNhD8s_qg3YoFWzh_HIHivTyGS0Kj69wgO4ZblGgHmh3iqSI?purpose=inline)

[PlayStation PC Launcher UI/UX Concept by Gabriel Braga on Dribbble](https://images.openai.com/static-rsc-4/IIqBcD3c480_aHPGh1-VmFiRPwkfp-zRuvznahzsQ63rhmfb5lK00rEIcTFoVgm473dMNFQWSETdmeiqVwnB7TBi2QZmq_kcRIXSV3eYMMsM5_h0vc2XI3fAjfVD63nYdEvYPhIwGMoZwv0AHf2ma0B44miK4QFS9Di9pYDHjy4?purpose=inline)

11

Games should have their own data structure:

```
data class GameMetadata(
    val platform: String?,
    val developer: String?,
    val publisher: String?,
    val releaseDate: String?,
    val genres: List<String>,
    val minimumRequirements: String?,
    val recommendedRequirements: String?,
    val version: String?,
    val edition: String?
)
```

Group games by:

- PC / PlayStation / Xbox / Nintendo.
- Genre.
- Release year.
- Developer.
- Edition.
- Version.

Do not merge different platforms or editions just because the game title matches.

# **11. Seeder-based sorting and ranking**

You specifically want the app to sort according to seeders.

I recommend making this configurable rather than using one permanent sorting algorithm.

**Release sorting preview**

Illustrative sample data, not live torrent availability.

SeedersQualitySizeLeechers

**Minimum seeders**

## **0**

**1080p WEB-DL**

2.4 GB · 1250 seeders · 48 leechers

1250 seeds

**2160p HEVC**

8.2 GB · 820 seeders · 22 leechers

820 seeds

**720p WEB**

1.1 GB · 340 seeders · 12 leechers

340 seeds

**1080p BluRay**

4.8 GB · 95 seeders · 5 leechers

95 seeds



### **11.1 Sorting options**

| Sort              | Logic                               |
| ----------------- | ----------------------------------- |
| Most seeders      | Descending seeders                  |
| Least seeders     | Ascending seeders                   |
| Best quality      | Resolution + codec + source quality |
| Newest            | Published timestamp                 |
| Smallest          | File size ascending                 |
| Largest           | File size descending                |
| Best availability | Seeder/leech ratio                  |
| Recommended       | Composite score                     |

### **11.2 Composite score**

A useful ranking system can be:

\\[ Score = 0.40S + 0.20Q + 0.15R + 0.15F + 0.10D \\]

Where:

- \\(S\\): normalized seeder availability.
- \\(Q\\): technical quality.
- \\(R\\): freshness.
- \\(F\\): source reliability.
- \\(D\\): metadata completeness.

Normalize each component to 0–100.

For seeders, use a logarithmic scale:

\\[ S = 100 \times \frac{\log(1+\text{seeders})} {\log(1+\text{reference seeds})} \\]

Cap the result at 100.

This avoids making a release with 10,000 seeders overwhelmingly dominate every other factor.

Important: a seeder count is a snapshot, not a guarantee of download availability. Keep its observation timestamp visible.

# **12. Poster, backdrop and screenshot management**

There are three distinct image types:

| Image            | Purpose                     |
| ---------------- | --------------------------- |
| Poster           | Catalog cards               |
| Backdrop         | Detail-page hero            |
| Screenshot/still | Gallery and episode preview |

Do not confuse a movie backdrop with an actual screenshot.

For each media entity, store:

```
data class MediaArtwork(
    val posterUrl: String?,
    val backdropUrl: String?,
    val logoUrl: String?,
    val screenshotUrls: List<String>,
    val episodeStillUrls: List<String>
)
```

### **Image fallback priority**

```
TMDB / AniList / IGDB
       |
       v
Source-provided authorized artwork
       |
       v
Previously cached artwork
       |
       v
Generated category placeholder
```

For games, IGDB and RAWG can supply actual game screenshots. For movies and TV, use the provider's artwork and episode stills.

Store artwork URLs and cache thumbnails through Coil. Avoid downloading original-size images for every grid item.

# **13. UI and navigation design**

I would use a premium dark-first Material 3 design, with a configurable light theme.

## **Home screen**

[OnStream APK Download v1.2.0 For Android (Official) 2026](https://images.openai.com/static-rsc-4/B7mOdankJHXiOoy2p75Nomsszw5gD51cgFHteeHp3IZCAdx5kVxzSDU767U_6lbHlXWbp4_Rn-odP2MNkehB8wwTYhT2gFLLeVgrsq4IJRB5w0ObPxEy1B1iy0YwgrUzU-ZciX8vI-GNm9f5iC8H2b-LZnMBGGIcOgf_mbFpOf4?purpose=inline)

[onstreamza.com](https://onstreamza.com/?utm_source=chatgpt.com)

Reference direction, not a final implementation screenshot.

**Home layout**

- Search at the top.
- Continue browsing.
- Trending movies.
- Recently added.
- Popular anime.
- Games discovery.
- Recently updated sources.
  ## **Media details**
  [AtomGit - 全球开发者的开源社区,开源代码托管平台](https://images.openai.com/static-rsc-4/DRRE5Maek2__sq5PuVWA_ZsuIQKaNHejYPjRmjy9QQ5jKte_dwGGqQUEwRTbET_4hL9LZwCAQDBR3g0xme2oARBU27yKjXcL2cQsncoIz5eDCnPaJ54pmcRDhPlA0cKq7eBY890fPxmC_Ial_zn_chNu4vlNKOYLUS94bAmE2sY?purpose=inline)

  [gitcode.com](https://gitcode.com/gh_mirrors/ma/Matinee-Flutter/overview?utm_source=chatgpt.com)

  **Detail screen**
- Large backdrop.
- Poster and title.
- Description and metadata.
- Genre and rating.
- Season and episode navigation.
- Available releases.
  ## **Release explorer**
  [TorrSE - Torrent Search Engine for Android -  Download](https://images.openai.com/static-rsc-4/aRkp3pgh_W7Od5MjEWi0Nvq_1h5g7YGX7APNujTTMB0ij2nqZRzeXhCKjAksAfnjlmbwdkn6R8_WSxUCU2B9Psh1sZDrqER2DYytJAdAbzIxLAl8hpqCmk7T1PgSyAtBr30v8uG2jPDRK15dCFpxHsf5PCt5FhvU4NfcChO-jfg?purpose=inline)

  [torrse-torrent-search-engine.en.softonic.com](https://torrse-torrent-search-engine.en.softonic.com/android?utm_source=chatgpt.com)

  **Release explorer**
- Sort controls.
- Resolution filters.
- Codec filters.
- File size.
- Seeder/leecher information.
- Source and last-updated time.
- Original source page.

## **Compose release list**

A basic production-oriented list component:

```

@Composable
fun ReleaseList(
    releases: List<MediaRelease>,
    onReleaseClick: (MediaRelease) -> Unit
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(
            items = releases,
            key = { it.id }
        ) { release ->

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onReleaseClick(release)
                    }
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement =
                        Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = release.title,
                        style = MaterialTheme
                            .typography.titleMedium
                    )

                    Text(
                        text = listOfNotNull(
                            release.resolution,
                            release.codec,
                            release.fileSizeBytes?.let {
                                formatBytes(it)
                            }
                        ).joinToString(" · "),
                        style = MaterialTheme
                            .typography.bodySmall
                    )

                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            "Seeds: ${release.seeders ?: "Unknown"}"
                        )
                        Text(
                            "Peers: ${release.leechers ?: "Unknown"}"
                        )
                    }
                }
            }
        }
    }
}

fun formatBytes(bytes: Long): String {
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = 0

    while (value >= 1024 && index < units.lastIndex) {
        value /= 1024
        index++
    }

    return "%.1f %s".format(
        java.util.Locale.US,
        value,
        units[index]
    )
}

```

For a large catalog, replace the in-memory list with Paging 3 and a Room-backed `PagingSource`. It provides caching, load states and efficient pagination.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.android.com\&sz=32)

Android Developers+1



# **14. Search engine and filters**

Your search should search canonical media, not simply raw source titles.

Use a two-stage search:

**Stage A: Catalog search**

- Search normalized title.
- Search alternate titles.
- Search year.
- Search category.
- Search external metadata IDs.

**Stage B: Release search**

- Find all releases associated with matching media.
- Filter by season and episode.
- Filter by resolution and codec.
- Filter by source.
- Sort by availability.

Example:

```
Search: Breaking Bad

Results:
  Breaking Bad (2008)
    ├── Season 1
    │    ├── Episode 1 (3 releases)
    │    └── Episode 2 (2 releases)
    │
    ├── Season 2
    │    ├── Episode 1 (4 releases)
    │    └── Episode 2 (3 releases)
    │
    └── Season 5
         └── Episode 16 (2 releases)
```

A search result should show one canonical series, not 62 separate release records.

# **15. Background synchronization and optimization**

Your app should not continuously scrape or refresh everything.

Use WorkManager for deferrable synchronization.

Recommended configuration:

| Operation                   | Strategy                           |
| --------------------------- | ---------------------------------- |
| Catalog refresh             | Every 6–12 hours                   |
| Metadata enrichment         | On demand                          |
| Artwork refresh             | On demand                          |
| Seeder observations         | Only for visible/relevant releases |
| Full library reconciliation | Daily                              |
| Favorites                   | Immediate local update             |

These are initial schedules, not mandatory refresh intervals.

### **Worker example**

```

class CatalogSyncWorker(
    context: Context,
    params: WorkerParameters,
    private val syncRepository: SyncRepository
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            syncRepository.syncEnabledSources()
            Result.success()
        } catch (error: IOException) {
            Result.retry()
        } catch (error: Exception) {
            Result.failure()
        }
    }
}

```

Schedule unique periodic work:

```
val request =
    PeriodicWorkRequestBuilder<CatalogSyncWorker>(
        12, TimeUnit.HOURS
    )
    .setConstraints(
        Constraints.Builder()
            .setRequiredNetworkType(
                NetworkType.CONNECTED
            )
            .setRequiresBatteryNotLow(true)
            .build()
    )
    .build()

WorkManager.getInstance(context)
    .enqueueUniquePeriodicWork(
        "catalog-sync",
        ExistingPeriodicWorkPolicy.KEEP,
        request
    )
```

Use a separate worker for metadata enrichment so a temporary TMDB failure doesn't block catalog ingestion.

## **Performance targets**

These are design targets to measure, not guaranteed results.

| Area               | Target                               |
| ------------------ | ------------------------------------ |
| Cold start         | Under 2 seconds on target device     |
| Cached search      | Under 200 ms                         |
| Poster grid        | No full-resolution image loading     |
| Source concurrency | 2–4 concurrent requests initially    |
| Database           | Indexed queries                      |
| Memory             | Bounded image and result caches      |
| Network            | Conditional requests where supported |
| UI                 | No network operations on main thread |

For a device with 8 GB RAM, avoid:

- Loading thousands of records into a single Kotlin list.
- Running multiple full-catalog synchronization jobs.
- Decoding full-resolution posters in the UI thread.
- Keeping every source response in memory.
- Using an always-running foreground service for catalog updates.

# **16. Security, reliability and source health**

Build these in from the beginning.

| Risk                        | Mitigation                                |
| --------------------------- | ----------------------------------------- |
| Malformed metadata          | Validate with Kotlin serialization        |
| Malicious image URLs        | HTTPS and host allowlists                 |
| Invalid external links      | Validate scheme and destination           |
| Duplicate ingestion         | Unique constraints and transactions       |
| API rate limiting           | Exponential backoff                       |
| Source downtime             | Circuit breaker                           |
| Stale seed data             | Observation timestamps                    |
| Incorrect metadata matching | Confidence scoring                        |
| Database corruption         | Migrations and backups                    |
| Secret exposure             | Backend proxy for private API credentials |

For content references, only support verified, authorized links. Never silently redirect users to an untrusted destination.

# **17. Testing strategy**

Do not consider the app complete just because the UI displays posters.

You need automated tests for the processing engine.

| Test                             | Expected behavior             |
| -------------------------------- | ----------------------------- |
| Same infohash, two sources       | One canonical release         |
| Same movie, different quality    | One media, multiple releases  |
| Same title, different year       | Separate media                |
| Same episode, different language | Correct episode grouping      |
| Missing poster                   | Metadata fallback             |
| Wrong TMDB candidate             | Rejected or reviewed          |
| Missing seed count               | Display unknown               |
| Source unavailable               | Other sources still work      |
| Duplicate sync job               | No duplicate database records |
| Season pack                      | Correct season association    |
| Game edition mismatch            | Separate release grouping     |

I would also include:

- Parser unit tests.
- Repository integration tests.
- Room migration tests.
- Compose navigation tests.
- Macrobenchmark tests.
- Offline-mode tests.

# **18. Implementation roadmap**

I would build this in eight phases. Each phase should produce a testable application, rather than generating the entire application at once and hoping everything works.

**Development tracker**

0/8 phases

**Phase 1: Foundation**

2–3 days

• Project structure and dependency setup

• Room entities and migrations

• Unified media and release models

• Source adapter contracts

**Phase 2: Discovery**

3–4 days

• Authorized JSON/RSS adapters

• Parallel aggregation

• Source health and error handling

• Pagination and caching

**Phase 3: Processing**

3–4 days

• Title normalization

• Release parser

• Category classification

• Duplicate detection and grouping

**Phase 4: Metadata**

2–4 days

• TMDB search and detail enrichment

• AniList integration

• IGDB or RAWG integration

• Artwork and metadata cache

**Phase 5: Catalog**

2–3 days

• Movie catalog

• Series and season hierarchy

• Anime catalog

• Game catalog

**Phase 6: UI**

3–5 days

• Home and discovery

• Search and filtering

• Media detail screen

• Episode and release explorer

**Phase 7: Optimization**

2–3 days

• Paging and image cache

• WorkManager sync

• Database indexing

• Offline and low-memory behavior

**Phase 8: Validation**

2–3 days

• Automated test suite

• Source failure testing

• Migration tests

• Performance and security audit

Estimated development time: approximately 20–29 working days for a focused MVP, excluding source-specific integration delays.

# **19. My recommended final design decisions**

These decisions will save you considerable rework:

| Decision                 | Recommendation                                      |
| ------------------------ | --------------------------------------------------- |
| Application architecture | Local-first                                         |
| Primary database         | Room                                                |
| Network layer            | Ktor                                                |
| Metadata                 | TMDB + AniList + IGDB                               |
| Images                   | Coil                                                |
| Source architecture      | Independent adapters                                |
| Deduplication            | Infohash + canonical identity                       |
| Episode organization     | Series → Season → Episode                           |
| Sorting                  | User-configurable composite ranking                 |
| Search                   | Canonical catalog + release search                  |
| Sync                     | WorkManager                                         |
| Pagination               | Paging 3                                            |
| Backend                  | Optional, for credential protection and shared sync |

## **20. Additional features worth building**

Once the core system works, these features would make it considerably more useful:

1. **Smart episode completion:** Detect missing episode metadata and show gaps in a season.
2. **Release comparison:** Compare resolution, codec, file size, audio and availability side by side.
3. **Metadata correction:** Allow manual poster, title and year corrections.
4. **Watchlist:** Track movies, shows and anime separately from releases.
5. **Source reliability score:** Evaluate freshness, completeness and source errors, not just popularity.
6. **Multi-language grouping:** Group alternate language releases under one episode.
7. **Local search:** Search cached records even without internet.
8. **Library export:** Export canonical metadata and user collections as JSON.

# **21. Final implementation acceptance criteria**

I would not approve the first release until all these conditions pass:

- Every source uses its own adapter.
- Source failures don't break other sources.
- Movies, series, anime and games have separate category logic.
- Duplicate releases are grouped without losing source provenance.
- Different qualities remain independently selectable.
- Episodes are grouped under correct seasons.
- Missing posters and descriptions are enriched.
- Metadata matching doesn't automatically merge ambiguous titles.
- Seed counts have timestamps.
- Seed counts from multiple indexes are never blindly added.
- All sorting and filters work offline on cached data.
- Images load progressively.
- No blocking work runs on the main thread.
- Database migrations preserve user data.
- External content references are validated and authorized.

## **What I would build first**

My strongest recommendation is to finish the **catalog and identity engine before building the visual interface**.

The actual order should be:

```
Unified Models
      ↓
Source Adapters
      ↓
Release Parser
      ↓
Deduplication
      ↓
Media Identity Resolver
      ↓
TMDB / AniList / IGDB
      ↓
Room Database
      ↓
Sorting + Search
      ↓
Compose UI
```

That gives you a reusable engine. Later, you can add more authorized sources without rewriting the app.

The official technical documentation worth keeping open during implementation:

- [Android architecture](https://developer.android.com/topic/architecture/recommendations?authuser=517\&utm_source=chatgpt.com)
- [Paging 3](https://developer.android.com/topic/libraries/architecture/paging/v3-overview?authuser=117\&hl=en\&utm_source=chatgpt.com)
- [TMDB API](https://developer.themoviedb.org/docs/getting-started?utm_source=chatgpt.com)
- [Ktor client](https://ktor.io/docs/client-engines.html?utm_source=chatgpt.com)
- [Room database](https://developer.android.com/training/data-storage/room?utm_source=chatgpt.com)
- [WorkManager](https://developer.android.com/topic/libraries/architecture/workmanager?utm_source=chatgpt.com)

**One important distinction:** This blueprint is the complete architecture and starter implementation, not a finished drop-in application. Real source adapters still need their documented schemas, and the Room migrations, dependency injection, provider credentials and UI integration must be implemented and tested against your actual project.
I'll continue with the implementation-level parts that were not fully covered: **Room relationships, repository wiring, transactional deduplication, metadata matching, sorting engine, ViewModels, Compose screens, dependency injection, and automated tests.**

The goal is to turn the previous architecture into a buildable Kotlin implementation, not leave you with 20 interfaces and a motivational diagram. 😄

One boundary remains: source ingestion and content-reference handling below are for documented, authorized catalogs. The implementation won't bypass protections or harvest unauthorized torrent links.

# **Part 2: Remaining implementation**

## **22. Complete Room database entities**

Use separate tables for canonical media, releases, source records and observations.

### **22.1 Media entity**

```

@Entity(
    tableName = "media",
    indices = [
        Index(value = ["normalizedTitle", "releaseYear"]),
        Index(value = ["category"]),
        Index(value = ["externalId", "metadataProvider"])
    ]
)
data class MediaEntity(
    @PrimaryKey
    val id: String,
    val externalId: String?,
    val metadataProvider: String?,
    val category: String,
    val title: String,
    val normalizedTitle: String,
    val originalTitle: String?,
    val description: String?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val releaseYear: Int?,
    val genresJson: String,
    val language: String?,
    val rating: Double?,
    val status: String,
    val metadataUpdatedAt: Long?
)

```

### **22.2 Season and episode entities**

```

@Entity(
    tableName = "seasons",
    indices = [
        Index(value = ["mediaId", "seasonNumber"], unique = true)
    ],
    foreignKeys = [
        ForeignKey(
            entity = MediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class SeasonEntity(
    @PrimaryKey val id: String,
    val mediaId: String,
    val seasonNumber: Int,
    val title: String?,
    val overview: String?,
    val posterUrl: String?
)

@Entity(
    tableName = "episodes",
    indices = [
        Index(value = ["seasonId", "episodeNumber"], unique = true)
    ],
    foreignKeys = [
        ForeignKey(
            entity = SeasonEntity::class,
            parentColumns = ["id"],
            childColumns = ["seasonId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class EpisodeEntity(
    @PrimaryKey val id: String,
    val seasonId: String,
    val episodeNumber: Int,
    val title: String?,
    val overview: String?,
    val stillUrl: String?,
    val airDate: String?
)

```

### **22.3 Source record entity**

This preserves the relationship between an individual catalog item and its original source.

```

@Entity(
    tableName = "source_records",
    indices = [
        Index(
            value = ["sourceId", "sourceItemId"],
            unique = true
        ),
        Index("releaseId")
    ],
    foreignKeys = [
        ForeignKey(
            entity = MediaReleaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["releaseId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class SourceRecordEntity(
    @PrimaryKey val id: String,
    val releaseId: String,
    val sourceId: String,
    val sourceItemId: String,
    val sourceTitle: String,
    val sourcePageUrl: String?,
    val publishedAt: Long?
)

```

### **22.4 Release entity**

```

@Entity(
    tableName = "releases",
    indices = [
        Index("mediaId"),
        Index("infoHash"),
        Index(value = ["mediaId", "season", "episode"])
    ],
    foreignKeys = [
        ForeignKey(
            entity = MediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class MediaReleaseEntity(
    @PrimaryKey val id: String,
    val mediaId: String,
    val fingerprint: String,
    val infoHash: String?,
    val title: String,
    val season: Int?,
    val episode: Int?,
    val resolution: String?,
    val codec: String?,
    val audioCodec: String?,
    val fileSizeBytes: Long?,
    val verified: Boolean,
    val publishedAt: Long?
)

```

### **22.5 Seeder observation entity**

```

@Entity(
    tableName = "observations",
    indices = [
        Index(value = ["releaseId", "observedAt"]),
        Index("sourceId")
    ]
)
data class ObservationEntity(
    @PrimaryKey val id: String,
    val releaseId: String,
    val sourceId: String,
    val seeders: Int?,
    val leechers: Int?,
    val observedAt: Long
)

```

**Important:** The latest observation should be calculated per source. A source reporting zero seeders must not overwrite another source's observation.

## **23. Complete DAO layer**

### **MediaDao**

```

@Dao
interface MediaDao {

    @Query("""
        SELECT * FROM media
        WHERE id = :id
        LIMIT 1
    """)
    fun observeMedia(id: String): Flow<MediaEntity?>

    @Query("""
        SELECT * FROM media
        WHERE category = :category
        ORDER BY title COLLATE NOCASE ASC
    """)
    fun observeByCategory(
        category: String
    ): Flow<List<MediaEntity>>

    @Query("""
        SELECT * FROM media
        WHERE normalizedTitle LIKE '%' || :query || '%'
        ORDER BY releaseYear DESC
        LIMIT 100
    """)
    suspend fun search(
        query: String
    ): List<MediaEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(media: MediaEntity)

    @Update
    suspend fun update(media: MediaEntity)

    @Query("DELETE FROM media WHERE id = :id")
    suspend fun delete(id: String)
}

```

### **ReleaseDao**

```

@Dao
interface ReleaseDao {

    @Query("""
        SELECT * FROM releases
        WHERE mediaId = :mediaId
        ORDER BY publishedAt DESC
    """)
    fun observeByMedia(
        mediaId: String
    ): Flow<List<MediaReleaseEntity>>

    @Query("""
        SELECT * FROM releases
        WHERE mediaId = :mediaId
        AND season = :season
        AND episode = :episode
    """)
    fun observeEpisodeReleases(
        mediaId: String,
        season: Int,
        episode: Int
    ): Flow<List<MediaReleaseEntity>>

    @Query("""
        SELECT * FROM releases
        WHERE fingerprint = :fingerprint
        LIMIT 1
    """)
    suspend fun findByFingerprint(
        fingerprint: String
    ): MediaReleaseEntity?

    @Query("""
        SELECT * FROM releases
        WHERE infoHash = :infoHash
        LIMIT 1
    """)
    suspend fun findByInfoHash(
        infoHash: String
    ): MediaReleaseEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(
        release: MediaReleaseEntity
    )

    @Update
    suspend fun update(
        release: MediaReleaseEntity
    )
}

```

### **ObservationDao**

```

@Dao
interface ObservationDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(
        observation: ObservationEntity
    )

    @Query("""
        SELECT * FROM observations
        WHERE releaseId = :releaseId
        AND sourceId = :sourceId
        ORDER BY observedAt DESC
        LIMIT 1
    """)
    suspend fun latestForSource(
        releaseId: String,
        sourceId: String
    ): ObservationEntity?

    @Query("""
        SELECT o.* FROM observations o
        INNER JOIN (
            SELECT sourceId, MAX(observedAt) AS latest
            FROM observations
            WHERE releaseId = :releaseId
            GROUP BY sourceId
        ) latest
        ON o.sourceId = latest.sourceId
        AND o.observedAt = latest.latest
        WHERE o.releaseId = :releaseId
    """)
    suspend fun latestObservations(
        releaseId: String
    ): List<ObservationEntity>
}

```

## **24. Database configuration**

```

@Database(
    entities = [
        MediaEntity::class,
        SeasonEntity::class,
        EpisodeEntity::class,
        MediaReleaseEntity::class,
        SourceRecordEntity::class,
        ObservationEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class MediaDatabase : RoomDatabase() {

    abstract fun mediaDao(): MediaDao

    abstract fun releaseDao(): ReleaseDao

    abstract fun observationDao(): ObservationDao

    companion object {
        const val DATABASE_NAME = "media_catalog.db"
    }
}

```

Use KSP schema export and add explicit migrations as your schema evolves.

# **25. Transactional ingestion and deduplication**

This is the heart of the application.

The processing pipeline should be:

```
Raw catalog item
      ↓
Validate
      ↓
Parse technical information
      ↓
Resolve canonical media
      ↓
Resolve canonical release
      ↓
Insert source provenance
      ↓
Insert source observation
      ↓
Commit transaction
```

Never insert a release first and attempt to repair its relationships later.

### **25.1 Deduplication result**

```

sealed interface ReleaseMatch {

    data class Existing(
        val releaseId: String
    ) : ReleaseMatch

    data object New : ReleaseMatch

    data class Ambiguous(
        val candidates: List<String>
    ) : ReleaseMatch
}

```

### **25.2 Safe release resolver**

The following resolver uses exact identity only. Fuzzy matching should generate review candidates rather than silently merge unrelated content.

```

class ReleaseIdentityResolver(
    private val releaseDao: ReleaseDao
) {
    suspend fun resolve(
        infoHash: String?,
        fingerprint: String
    ): ReleaseMatch {

        if (!infoHash.isNullOrBlank()) {
            val existing =
                releaseDao.findByInfoHash(
                    infoHash.lowercase()
                )

            if (existing != null) {
                return ReleaseMatch.Existing(
                    existing.id
                )
            }
        }

        val fingerprintMatch =
            releaseDao.findByFingerprint(fingerprint)

        if (fingerprintMatch != null) {
            return ReleaseMatch.Existing(
                fingerprintMatch.id
            )
        }

        return ReleaseMatch.New
    }
}

```

In production, add a database uniqueness constraint for valid canonical identity, normalize and validate hashes, and perform identity resolution and insertion within one transaction. This avoids races when two sources return the same release simultaneously.

### **25.3 Transactional repository**

```

class CatalogIngestionRepository(
    private val database: MediaDatabase,
    private val releaseResolver: ReleaseIdentityResolver
) {
    suspend fun ingest(
        media: MediaEntity,
        incoming: MediaReleaseEntity,
        source: SourceRecordEntity,
        observation: ObservationEntity
    ) = database.withTransaction {

        database.mediaDao().insert(media)

        val match = releaseResolver.resolve(
            incoming.infoHash,
            incoming.fingerprint
        )

        val releaseId = when (match) {
            is ReleaseMatch.Existing ->
                match.releaseId

            ReleaseMatch.New -> {
                database.releaseDao().insert(incoming)
                incoming.id
            }

            is ReleaseMatch.Ambiguous ->
                throw IllegalStateException(
                    "Ambiguous release identity"
                )
        }

        database.runInTransaction {
            // Source provenance and observations
            // are persisted with the canonical release.
        }

        releaseId
    }
}

```

For the final implementation, make `SourceRecordEntity` and `ObservationEntity` use the resolved `releaseId`, and inject their DAOs directly. Replace the placeholder transaction block with those DAO inserts. Also verify that an existing release belongs to the same canonical media before attaching another source record.

# **26. Complete transactional ingestion implementation**

Here is the corrected production-oriented version of the previous repository. Use DAO operations within the same Room transaction, rather than opening another transaction inside it.

Add these methods to the appropriate DAOs:

```
@Dao
interface SourceRecordDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(record: SourceRecordEntity)
}
```

```
@Dao
interface ObservationDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(observation: ObservationEntity)
}
```

Then use this repository:

```

class CatalogIngestionRepository(
    private val database: MediaDatabase,
    private val mediaDao: MediaDao,
    private val releaseDao: ReleaseDao,
    private val sourceDao: SourceRecordDao,
    private val observationDao: ObservationDao
) {
    suspend fun ingest(
        media: MediaEntity,
        incoming: MediaReleaseEntity,
        source: SourceRecordEntity,
        observation: ObservationEntity
    ): String = database.withTransaction {

        mediaDao.insert(media)

        val existing = incoming.infoHash
            ?.let { releaseDao.findByInfoHash(it) }
            ?: releaseDao.findByFingerprint(
                incoming.fingerprint
            )

        val canonicalReleaseId = if (existing != null) {
            require(existing.mediaId == media.id) {
                "Release identity conflicts with media identity"
            }
            existing.id
        } else {
            releaseDao.insert(incoming)
            incoming.id
        }

        sourceDao.insert(
            source.copy(releaseId = canonicalReleaseId)
        )

        observationDao.insert(
            observation.copy(releaseId = canonicalReleaseId)
        )

        canonicalReleaseId
    }
}

```

Add the missing `sourceDao` to `MediaDatabase` and its DAO accessor.

One additional database safeguard: exact infohash uniqueness should be enforced independently of the fingerprint. A nullable hash needs a partial unique index or an equivalent normalized identity table. Otherwise, concurrent ingestion can still create duplicates.

# **27. Metadata matching engine**

The metadata engine should never blindly attach the first search result.

Create a candidate model:

```

data class MetadataCandidate(
    val externalId: String,
    val provider: String,
    val title: String,
    val originalTitle: String?,
    val year: Int?,
    val category: MediaCategory,
    val posterUrl: String?,
    val backdropUrl: String?,
    val description: String?,
    val rating: Double?
)

```

### **Matching implementation**

```

object MetadataMatcher {

    fun score(
        release: ParsedRelease,
        candidate: MetadataCandidate,
        expectedCategory: MediaCategory
    ): Int {

        var score = 0

        val inputTitle =
            TitleNormalizer.normalize(release.title)

        val candidateTitle =
            TitleNormalizer.normalize(candidate.title)

        val originalTitle =
            candidate.originalTitle?.let {
                TitleNormalizer.normalize(it)
            }

        if (inputTitle == candidateTitle) {
            score += 40
        } else if (inputTitle == originalTitle) {
            score += 35
        }

        if (
            release.year != null &&
            release.year == candidate.year
        ) {
            score += 20
        }

        if (candidate.category == expectedCategory) {
            score += 15
        }

        return score.coerceIn(0, 100)
    }
}

```

This is a deliberately conservative starter matcher. For real fuzzy matching, add token similarity, alternate-title aliases and multilingual normalization.

### **Matching workflow**

```
class EnrichMetadataUseCase(
    private val providers: List<MetadataProvider>,
    private val repository: MetadataRepository
) {
    suspend operator fun invoke(
        release: ParsedRelease,
        category: MediaCategory
    ): MetadataCandidate? {

        val candidates = providers.flatMap { provider ->
            provider.search(release.title, category)
        }

        return candidates
            .map { candidate ->
                candidate to MetadataMatcher.score(
                    release,
                    candidate,
                    category
                )
            }
            .filter { it.second >= 75 }
            .maxByOrNull { it.second }
            ?.first
    }
}
```

For production, apply the score thresholds discussed earlier and preserve ambiguous candidates for user review. The provider list should also be filtered by category to avoid irrelevant searches.

## **Metadata provider contract**

```
interface MetadataProvider {
    val providerId: String

    suspend fun search(
        query: String,
        category: MediaCategory
    ): List<MetadataCandidate>

    suspend fun getDetails(
        externalId: String
    ): MetadataCandidate?
}
```

Keep metadata providers independent so you can add another service without modifying your catalog database.

# **28. Sorting engine implementation**

We should sort using the latest source observations, not old release data.

### **Release presentation model**

```

data class ReleaseAvailability(
    val release: MediaReleaseEntity,
    val observations: List<ObservationEntity>
) {
    val latestSeeders: Int?
        get() = observations
            .maxByOrNull { it.observedAt }
            ?.seeders

    val latestLeechers: Int?
        get() = observations
            .maxByOrNull { it.observedAt }
            ?.leechers

    val lastObservedAt: Long?
        get() = observations.maxOfOrNull {
            it.observedAt
        }
}

```

Note that this simple display model selects the newest observation overall. For accurate multi-source display, first retain the newest observation per source, then calculate aggregate availability without summing counts.

### **Sorting options**

```

enum class ReleaseSort {
    MOST_SEEDERS,
    LEAST_SEEDERS,
    BEST_QUALITY,
    NEWEST,
    SMALLEST,
    LARGEST,
    RECOMMENDED
}

```

### **Sorting implementation**

```

object ReleaseSorter {

    fun sort(
        items: List<ReleaseAvailability>,
        sort: ReleaseSort
    ): List<ReleaseAvailability> {

        return when (sort) {

            ReleaseSort.MOST_SEEDERS ->
                items.sortedByDescending {
                    it.latestSeeders ?: -1
                }

            ReleaseSort.LEAST_SEEDERS ->
                items.sortedBy {
                    it.latestSeeders ?: Int.MAX_VALUE
                }

            ReleaseSort.BEST_QUALITY ->
                items.sortedByDescending {
                    qualityScore(it.release)
                }

            ReleaseSort.NEWEST ->
                items.sortedByDescending {
                    it.release.publishedAt ?: 0L
                }

            ReleaseSort.SMALLEST ->
                items.sortedBy {
                    it.release.fileSizeBytes
                        ?: Long.MAX_VALUE
                }

            ReleaseSort.LARGEST ->
                items.sortedByDescending {
                    it.release.fileSizeBytes ?: -1L
                }

            ReleaseSort.RECOMMENDED ->
                items.sortedByDescending {
                    recommendationScore(it)
                }
        }
    }

    private fun qualityScore(
        release: MediaReleaseEntity
    ): Int {
        val resolution = when (
            release.resolution?.uppercase()
        ) {
            "2160P", "4K" -> 100
            "1440P" -> 80
            "1080P" -> 60
            "720P" -> 40
            "480P" -> 20
            else -> 0
        }

        val codec = when (
            release.codec?.uppercase()
        ) {
            "AV1" -> 20
            "HEVC", "H265", "X265" -> 15
            "H264", "X264" -> 10
            else -> 0
        }

        return resolution + codec
    }

    private fun recommendationScore(
        item: ReleaseAvailability
    ): Double {
        val seeds = item.latestSeeders ?: 0

        val availability =
            (ln(1.0 + seeds) / ln(1001.0))
                .coerceIn(0.0, 1.0)

        val quality =
            qualityScore(item.release) / 120.0

        val freshness =
            item.lastObservedAt?.let {
                val ageHours =
                    (System.currentTimeMillis() - it)
                        .coerceAtLeast(0) / 3_600_000.0

                (1.0 - ageHours / 48.0)
                    .coerceIn(0.0, 1.0)
            } ?: 0.0

        return availability * 0.50 +
            quality * 0.30 +
            freshness * 0.20
    }
}

```

Add tie-breakers and null handling consistently in the final UI. Also, treat stale observations as unknown rather than presenting an old seed count as live.

# **29. Search and category use cases**

Don't let screens access DAOs directly.

Define use cases:

```
class SearchMediaUseCase(
    private val repository: MediaRepository
) {
    suspend operator fun invoke(
        query: String,
        category: MediaCategory?
    ): List<Media> {
        if (query.isBlank()) return emptyList()

        return repository.search(
            query = TitleNormalizer.normalize(query),
            category = category
        )
    }
}
```

Category resolver:

```
object CategoryResolver {

    fun resolve(
        category: String?
    ): MediaCategory {
        return when (
            category?.lowercase()
        ) {
            "movie", "movies" ->
                MediaCategory.MOVIE

            "series", "tv", "webseries" ->
                MediaCategory.WEB_SERIES

            "anime" ->
                MediaCategory.ANIME

            "game", "games" ->
                MediaCategory.GAME

            "software" ->
                MediaCategory.SOFTWARE

            "documentary" ->
                MediaCategory.DOCUMENTARY

            "music" ->
                MediaCategory.MUSIC

            else ->
                MediaCategory.OTHER
        }
    }
}
```

Don't infer a category solely from one keyword. Use metadata provider classifications, source-provided category and parsed title information together.

# **30. ViewModel architecture**

The UI should expose a single immutable state.

### **Media detail state**

```

data class MediaDetailUiState(
    val isLoading: Boolean = true,
    val media: MediaEntity? = null,
    val seasons: List<SeasonEntity> = emptyList(),
    val selectedSeason: Int = 1,
    val releases: List<MediaReleaseEntity> = emptyList(),
    val error: String? = null
)

```

### **ViewModel**

```

@HiltViewModel
class MediaDetailViewModel @Inject constructor(
    private val repository: MediaRepository,
    private val releaseRepository: ReleaseRepository
) : ViewModel() {

    private val mediaId = MutableStateFlow<String?>(null)

    private val selectedSeason = MutableStateFlow(1)

    val uiState: StateFlow<MediaDetailUiState> =
        combine(
            mediaId,
            selectedSeason
        ) { id, season ->
            id to season
        }.filter { it.first != null }
            .flatMapLatest { (id, season) ->

                repository.observeDetail(
                    requireNotNull(id)
                ).map { detail ->

                    MediaDetailUiState(
                        isLoading = detail == null,
                        media = detail?.media,
                        seasons = detail?.seasons.orEmpty(),
                        selectedSeason = season,
                        releases = detail?.releases.orEmpty(),
                        error = null
                    )
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = MediaDetailUiState()
            )

    fun load(id: String) {
        mediaId.value = id
    }

    fun selectSeason(number: Int) {
        selectedSeason.value = number
    }
}

```

The repository's `observeDetail` should be a Room-backed `Flow`, with releases filtered by the selected season. For large catalogs, expose episodes and releases through Paging rather than loading the entire series into this state.

# **31. Jetpack Compose screen implementation**

Now connect the engine to actual screens.

Recommended navigation:

```
Home
 ├── Search
 ├── Movies
 ├── Series
 ├── Anime
 ├── Games
 ├── Details/{mediaId}
 │    ├── Seasons
 │    ├── Episodes
 │    └── Releases
 ├── Library
 └── Settings
```

### **31.1 Navigation routes**

```

@Serializable
sealed interface AppRoute {

    @Serializable
    data object Home : AppRoute

    @Serializable
    data object Search : AppRoute

    @Serializable
    data class Category(
        val category: String
    ) : AppRoute

    @Serializable
    data class Details(
        val mediaId: String
    ) : AppRoute

    @Serializable
    data object Library : AppRoute

    @Serializable
    data object Settings : AppRoute
}

```

### **31.2 Home screen state**

```
data class HomeUiState(
    val loading: Boolean = true,
    val featured: List<Media> = emptyList(),
    val recent: List<Media> = emptyList(),
    val popular: List<Media> = emptyList(),
    val error: String? = null
)
```

### **31.3 Home screen**

```

@Composable
fun HomeScreen(
    state: HomeUiState,
    onSearch: () -> Unit,
    onCategory: (MediaCategory) -> Unit,
    onMediaClick: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            horizontal = 16.dp,
            vertical = 12.dp
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement =
                    Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "Discover",
                        style = MaterialTheme
                            .typography.headlineMedium
                    )
                    Text(
                        "Your media library",
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant
                    )
                }

                IconButton(onClick = onSearch) {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = "Search"
                    )
                }
            }
        }

        item {
            LazyRow(
                horizontalArrangement =
                    Arrangement.spacedBy(8.dp)
            ) {
                items(MediaCategory.entries.toList()) {
                    category ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            onCategory(category)
                        },
                        label = {
                            Text(category.name.replace("_", " "))
                        }
                    )
                }
            }
        }

        item {
            MediaSection(
                title = "Featured",
                items = state.featured,
                onMediaClick = onMediaClick
            )
        }

        item {
            MediaSection(
                title = "Recently added",
                items = state.recent,
                onMediaClick = onMediaClick
            )
        }

        item {
            MediaSection(
                title = "Popular",
                items = state.popular,
                onMediaClick = onMediaClick
            )
        }
    }
}

```

### **31.4 Poster card**

Use Coil for artwork.

```

@Composable
fun MediaPoster(
    media: Media,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(136.dp)
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = media.posterUrl,
            contentDescription = media.title,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(
                    RoundedCornerShape(14.dp)
                ),
            contentScale = ContentScale.Crop
        )

        Spacer(Modifier.height(7.dp))

        Text(
            text = media.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall
        )

        Text(
            text = media.releaseYear?.toString()
                ?: media.category.name,
            color = MaterialTheme.colorScheme
                .onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

```

### **31.5 Reusable media section**

```

@Composable
fun MediaSection(
    title: String,
    items: List<Media>,
    onMediaClick: (String) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge
        )

        LazyRow(
            horizontalArrangement =
                Arrangement.spacedBy(12.dp)
        ) {
            items(
                items = items,
                key = { it.id }
            ) { media ->
                MediaPoster(media) {
                    onMediaClick(media.id)
                }
            }
        }
    }
}

```

### **31.6 Season selector**

```

@Composable
fun SeasonSelector(
    seasons: List<SeasonEntity>,
    selectedSeason: Int,
    onSelect: (Int) -> Unit
) {
    LazyRow(
        horizontalArrangement =
            Arrangement.spacedBy(8.dp)
    ) {
        items(
            seasons,
            key = { it.id }
        ) { season ->

            FilterChip(
                selected =
                    selectedSeason == season.seasonNumber,
                onClick = {
                    onSelect(season.seasonNumber)
                },
                label = {
                    Text("Season ${season.seasonNumber}")
                }
            )
        }
    }
}

```

### **31.7 Episode list**

Each episode should show its own artwork and release count.

```
@Composable
fun EpisodeRow(
    episode: EpisodeEntity,
    releaseCount: Int,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = episode.stillUrl,
            contentDescription = episode.title,
            modifier = Modifier
                .size(width = 116.dp, height = 68.dp)
                .clip(RoundedCornerShape(10.dp)),
            contentScale = ContentScale.Crop
        )

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                "Episode ${episode.episodeNumber}",
                style = MaterialTheme.typography.labelMedium
            )

            Text(
                episode.title ?: "Untitled episode",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                "$releaseCount available versions",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
```

### **31.8 Detail screen structure**

The actual screen should be composed of reusable sections:

```
MediaDetailScreen
 ├── BackdropHeader
 ├── PosterAndTitle
 ├── MetadataChips
 ├── Description
 ├── GenreList
 ├── CastSection
 ├── SeasonSelector
 ├── EpisodeList
 └── RelatedMedia
```

For movies, hide the season and episode components. For games, replace them with platforms, editions, screenshots and system requirements.

# **32. Dependency injection with Hilt**

Avoid manually creating network clients, DAOs and repositories in every screen.

### **Database module**

```

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context
    ): MediaDatabase {
        return Room.databaseBuilder(
            context,
            MediaDatabase::class.java,
            MediaDatabase.DATABASE_NAME
        ).build()
    }

    @Provides
    fun provideMediaDao(
        database: MediaDatabase
    ) = database.mediaDao()

    @Provides
    fun provideReleaseDao(
        database: MediaDatabase
    ) = database.releaseDao()

    @Provides
    fun provideObservationDao(
        database: MediaDatabase
    ) = database.observationDao()
}

```

Add providers for `SourceRecordDao` and the other DAOs too.

### **Network module**

```

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideHttpClient(): HttpClient {
        return HttpClient(OkHttp) {
            install(ContentNegotiation) {
                json(
                    Json {
                        ignoreUnknownKeys = true
                        isLenient = false
                    }
                )
            }

            install(HttpTimeout) {
                requestTimeoutMillis = 15_000
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 15_000
            }
        }
    }
}

```

### **Repository binding**

```
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindMediaRepository(
        implementation: MediaRepositoryImpl
    ): MediaRepository
}
```

Repeat the binding pattern for the other repository interfaces.

# **33. Source synchronization engine**

The synchronization process should be incremental.

Do not download an entire catalog on every refresh.

Use this workflow:

```
Start Sync
   |
   v
Load enabled sources
   |
   v
Check last sync cursor
   |
   v
Fetch next authorized page
   |
   v
Validate response
   |
   v
Normalize metadata
   |
   v
Check existing records
   |
   v
Insert or update transactionally
   |
   v
Continue until page limit
   |
   v
Save cursor and sync timestamp
```

### **Sync result model**

```
data class SyncReport(
    val sourceId: String,
    val received: Int,
    val inserted: Int,
    val updated: Int,
    val duplicates: Int,
    val failed: Int,
    val durationMillis: Long
)
```

### **Source failure isolation**

```

class SourceSyncCoordinator(
    private val adapters: List<MediaSourceAdapter>,
    private val syncOne: suspend (
        MediaSourceAdapter
    ) -> SyncReport
) {
    suspend fun syncAll(): List<Result<SyncReport>> =
        supervisorScope {
            adapters.map { adapter ->
                async(Dispatchers.IO) {
                    runCatching {
                        withTimeout(30_000) {
                            syncOne(adapter)
                        }
                    }
                }
            }.awaitAll()
        }
}

```

In production, use a semaphore to cap concurrency and persist individual sync reports. A failed source must not prevent the remaining sources from completing.

# **34. Advanced metadata and artwork enrichment**

I recommend implementing a separate enrichment queue.

```
New Media
   |
   v
Has External ID?
   |
   +-- Yes --> Fetch provider details
   |
   +-- No ---> Search provider
                   |
                   v
             Score candidates
                   |
             +-----+------+
             |            |
          Strong       Ambiguous
             |            |
         Auto-link    Manual review
             |
             v
       Fetch artwork
             |
             v
       Update Room
```

### **Metadata status**

```
enum class EnrichmentStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    NEEDS_REVIEW,
    FAILED
}
```

Store the status per media item, along with provider, error and retry timestamp.

### **Important fallback rules**

| Missing field     | Fallback                       |
| ----------------- | ------------------------------ |
| Poster            | Alternate metadata provider    |
| Description       | Alternate provider             |
| Backdrop          | Provider artwork               |
| Release year      | Source metadata, then provider |
| Genre             | Provider classification        |
| Episode count     | Season metadata                |
| Screenshot        | Actual authorized artwork      |
| Technical details | Release metadata               |
| Seeders           | Latest source observation      |

Never manufacture ratings, screenshots, codecs or availability just to make a card look complete.

# **35. Search filtering implementation**

Create a reusable filter model.

```

data class ReleaseFilters(
    val category: MediaCategory? = null,
    val resolution: Set<String> = emptySet(),
    val codecs: Set<String> = emptySet(),
    val minimumSizeBytes: Long? = null,
    val maximumSizeBytes: Long? = null,
    val minimumSeeders: Int? = null,
    val sourceIds: Set<String> = emptySet(),
    val sort: ReleaseSort = ReleaseSort.RECOMMENDED
)

```

For an offline-first search, apply filters in SQL wherever practical rather than loading all releases into memory.

Use Paging 3:

```
@Dao
interface MediaPagingDao {

    @Query("""
        SELECT * FROM media
        WHERE (:category IS NULL OR category = :category)
        AND (
            :query = ''
            OR normalizedTitle LIKE '%' || :query || '%'
        )
        ORDER BY title COLLATE NOCASE
    """)
    fun searchPaged(
        query: String,
        category: String?
    ): PagingSource<Int, MediaEntity>
}
```

Then:

```
class MediaSearchRepository(
    private val dao: MediaPagingDao
) {
    fun search(
        query: String,
        category: String?
    ): Flow<PagingData<MediaEntity>> {
        return Pager(
            config = PagingConfig(
                pageSize = 30,
                prefetchDistance = 10,
                enablePlaceholders = false
            )
        ) {
            dao.searchPaged(query, category)
        }.flow
    }
}
```

Use Room-backed paging for media search. For complex availability sorting, consider a SQL view or a joined query that selects the latest observation per source.

# **36. Automated testing**

The parser and identity resolver deserve more testing than the UI. A beautiful screen showing the wrong movie is still a broken application.

### **Release parser tests**

```

class ReleaseParserTest {

    @Test
    fun `parses movie year and resolution`() {
        val result = ReleaseParser.parse(
            "Example.Movie.2024.1080p.WEB-DL.HEVC"
        )

        assertEquals(2024, result.year)
        assertEquals("1080P", result.resolution)
        assertEquals("HEVC", result.videoCodec)
    }

    @Test
    fun `parses season and episode`() {
        val result = ReleaseParser.parse(
            "Example.Series.S02E05.720p.WEB.x264"
        )

        assertEquals(2, result.season)
        assertEquals(5, result.episode)
        assertEquals("720P", result.resolution)
    }

    @Test
    fun `does not invent year`() {
        val result = ReleaseParser.parse(
            "Example Movie 1080p WEB"
        )

        assertNull(result.year)
    }
}

```

### **Deduplication tests**

```
@Test
fun `same infohash resolves existing release`() = runTest {
    val existing = createRelease(
        id = "release-1",
        infoHash = "valid-example-hash"
    )

    fakeDao.insert(existing)

    val result = resolver.resolve(
        infoHash = "valid-example-hash",
        fingerprint = "another-fingerprint"
    )

    assertEquals(
        ReleaseMatch.Existing("release-1"),
        result
    )
}
```

### **Required integration tests**

- Two source records referring to the same canonical release.
- Two different qualities for the same movie.
- Two movies with identical titles but different years.
- Same episode with different language versions.
- Same release appearing in multiple seasons due to bad metadata.
- Concurrent sync operations.
- Database migration from every supported schema version.
- Failed metadata provider requests.
- Missing and stale seed observations.

Use an in-memory Room database for repository tests.

# **37. Performance and memory optimization**

Given your Android development environment and preference for lightweight applications, I would avoid a heavyweight always-running architecture.

**Recommended resource strategy**

Catalog database

**Room**

Image cache

**Coil bounded cache**

Background work

**WorkManager**

Search pagination

**30 records/page**

Source concurrency

**2–4 initially**

UI state

**StateFlow**

**Optimization rules**

- Never store entire source HTML responses indefinitely.
- Avoid unnecessary JSON-to-JSON-to-model conversions.
- Use database transactions for batch inserts.
- Use `distinctUntilChanged()` for UI flows.
- Use stable LazyColumn keys.
- Decode images at display dimensions.
- Avoid repeatedly querying metadata providers.
- Use exponential backoff and request deduplication.

I would not add a local AI model to this system initially. The release parser, metadata matching and deduplication are deterministic problems. Kotlin algorithms will be cheaper, faster and easier to debug.

# **38. Final recommended database relationships**

This is the complete conceptual relationship model:

\#chatgpt-mermaid-\_r_bu2\_{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;fill:rgb(237, 237, 237);}@keyframes edge-animation-frame{from{stroke-dashoffset:0;}}@keyframes dash{to{stroke-dashoffset:0;}}#chatgpt-mermaid-\_r_bu2\_ .edge-animation-slow{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 50s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-\_r_bu2\_ .edge-animation-fast{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 20s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-\_r_bu2\_ .error-icon{fill:rgb(48, 48, 48);}#chatgpt-mermaid-\_r_bu2\_ .error-text{fill:rgb(237, 237, 237);stroke:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_bu2\_ .edge-thickness-normal{stroke-width:1px;}#chatgpt-mermaid-\_r_bu2\_ .edge-thickness-thick{stroke-width:3.5px;}#chatgpt-mermaid-\_r_bu2\_ .edge-pattern-solid{stroke-dasharray:0;}#chatgpt-mermaid-\_r_bu2\_ .edge-thickness-invisible{stroke-width:0;fill:none;}#chatgpt-mermaid-\_r_bu2\_ .edge-pattern-dashed{stroke-dasharray:3;}#chatgpt-mermaid-\_r_bu2\_ .edge-pattern-dotted{stroke-dasharray:2;}#chatgpt-mermaid-\_r_bu2\_ .marker{fill:rgb(175, 175, 175);stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_bu2\_ .marker.cross{stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_bu2\_ svg{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;}#chatgpt-mermaid-\_r_bu2\_ p{margin:0;}#chatgpt-mermaid-\_r_bu2\_ .entityBox{fill:rgb(9, 23, 44);stroke:rgb(31, 78, 148);}#chatgpt-mermaid-\_r_bu2\_ .relationshipLabelBox{fill:rgb(48, 48, 48);opacity:0.7;background-color:rgb(48, 48, 48);}#chatgpt-mermaid-\_r_bu2\_ .relationshipLabelBox rect{opacity:0.5;}#chatgpt-mermaid-\_r_bu2\_ .labelBkg{background-color:rgba(48, 48, 48, 0.5);}#chatgpt-mermaid-\_r_bu2\_ .edgeLabel{background-color:rgb(0, 0, 0);}#chatgpt-mermaid-\_r_bu2\_ .edgeLabel .label rect{fill:rgb(0, 0, 0);}#chatgpt-mermaid-\_r_bu2\_ .edgeLabel .label text{fill:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_bu2\_ .edgeLabel .label{fill:rgb(31, 78, 148);font-size:14px;}#chatgpt-mermaid-\_r_bu2\_ .label{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_bu2\_ .edge-pattern-dashed{stroke-dasharray:8,8;}#chatgpt-mermaid-\_r_bu2\_ .node rect,#chatgpt-mermaid-\_r_bu2\_ .node circle,#chatgpt-mermaid-\_r_bu2\_ .node ellipse,#chatgpt-mermaid-\_r_bu2\_ .node polygon{fill:rgb(9, 23, 44);stroke:rgb(31, 78, 148);stroke-width:1px;}#chatgpt-mermaid-\_r_bu2\_ .relationshipLine{stroke:rgb(175, 175, 175);stroke-width:1px;fill:none;}#chatgpt-mermaid-\_r_bu2\_ .marker{fill:none!important;stroke:rgb(175, 175, 175)!important;stroke-width:1;}#chatgpt-mermaid-\_r_bu2\_ [data-look=neo].labelBkg{background-color:rgba(48, 48, 48, 0.5);}#chatgpt-mermaid-\_r_bu2\_ .node .neo-node{stroke:rgb(31, 78, 148);}#chatgpt-mermaid-\_r_bu2\_ [data-look="neo"].node rect,#chatgpt-mermaid-\_r_bu2\_ [data-look="neo"].cluster rect,#chatgpt-mermaid-\_r_bu2\_ [data-look="neo"].node polygon{stroke:url(#chatgpt-mermaid-\_r_bu2\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_bu2\_ [data-look="neo"].swimlane.cluster rect{filter:none;}#chatgpt-mermaid-\_r_bu2\_ [data-look="neo"].node path{stroke:url(#chatgpt-mermaid-\_r_bu2\_-gradient);stroke-width:1px;}#chatgpt-mermaid-\_r_bu2\_ [data-look="neo"].node .outer-path{filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_bu2\_ [data-look="neo"].node .neo-line path{stroke:rgb(31, 78, 148);filter:none;}#chatgpt-mermaid-\_r_bu2\_ [data-look="neo"].node circle{stroke:url(#chatgpt-mermaid-\_r_bu2\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_bu2\_ [data-look="neo"].node circle .state-start{fill:#000000;}#chatgpt-mermaid-\_r_bu2\_ [data-look="neo"].icon-shape .icon{fill:url(#chatgpt-mermaid-\_r_bu2\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_bu2\_ [data-look="neo"].icon-shape .icon-neo path{stroke:url(#chatgpt-mermaid-\_r_bu2\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_bu2\_ :root{--mermaid-font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";}MEDIAstringidPKstringtitlestringcategoryintreleaseYearstringexternalIdSEASONSstringidPKstringmediaIdFKintseasonNumberEPISODESstringidPKstringseasonIdFKintepisodeNumberRELEASESstringidPKstringmediaIdFKstringfingerprintstringinfoHashstringresolutionstringcodecSOURCE_RECORDSstringidPKstringreleaseIdFKstringsourceIdstringsourceItemIdOBSERVATIONSstringidPKstringreleaseIdFKstringsourceIdintseedersintleecherslongobservedAtMEDIA_ARTWORKFAVORITESMETADATA_CACHEcontainscontainshasindexed_atmonitored_bydisplayssaved_asenriched_by

# **39. Final development sequence**

Here is the actual order I recommend following in Android Studio.

## **Implementation checklist**

**Progress**

# **0/32**

**1. Database foundation**

Create all Room entities

Create DAOs and database

Add migrations and indexes

Verify relationships

**2. Core processing**

Build title normalizer

Implement movie and series parser

Implement anime and game parsers

Implement canonical media resolver

**3. Ingestion**

Implement source adapter contract

Build JSON and RSS adapters

Add bounded parallel aggregation

Implement transactional ingestion

**4. Metadata**

Configure TMDB provider

Add AniList provider

Add IGDB or RAWG provider

Build metadata confidence matcher

Implement artwork fallback

**5. Catalog and search**

Build category repositories

Implement season and episode hierarchy

Implement release sorting

Implement Paging 3 search

**6. UI**

Build home screen

Build category screens

Build media detail screen

Build season and episode views

Build release comparison screen

Build library

**7. Finalization**

Implement WorkManager jobs

Add offline support

Add error handling and diagnostics

Run unit and integration tests

Run Android performance benchmarks

# **40. Final project acceptance requirements**

Before considering this application ready:

| Feature              | Expected result                         |
| -------------------- | --------------------------------------- |
| Multi-source catalog | Unified records                         |
| Duplicate detection  | One canonical release                   |
| Media grouping       | One movie/show with multiple releases   |
| Anime                | Alternate titles and episode matching   |
| Games                | Edition and platform separation         |
| Metadata             | TMDB/AniList/IGDB enrichment            |
| Posters              | Cached, progressive loading             |
| Screenshots          | Actual provider artwork                 |
| Season organization  | Correct season hierarchy                |
| Seeder sorting       | Latest per-source observation           |
| Search               | Fast, paginated, category-aware         |
| Offline              | Previously cached catalog available     |
| Security             | Validated input and external references |
| Performance          | No main-thread database/network work    |

## **Important corrections before copying everything**

The code above is an implementation foundation, not yet a fully integrated Gradle project. There are a few things that must be completed during integration:

1. The `MediaDatabase` needs all DAO accessors, including source records and seasons/episodes.
2. `MediaReleaseEntity` needs a properly enforced canonical uniqueness strategy. A fingerprint collision must never cause an unrelated release to merge.
3. The earlier `MediaDetailViewModel` should pass the selected season into its repository observation query, not merely store the selected value.
4. `ReleaseAvailability` needs to retain the latest observation per source, not just the latest observation overall.
5. The starter parser needs dedicated anime absolute-episode and game-edition parsers.
6. All provider credentials and API terms need to be handled before publishing.

## **My final recommendation**

Build the project in three independent layers:

## **Layer 1: Discovery engine**

Source adapters, ingestion, normalization, deduplication and identity resolution.

## **Layer 2: Media intelligence**

TMDB, AniList, IGDB, posters, descriptions, episodes, technical metadata and ranking.

## **Layer 3: Android application**

Compose UI, search, sorting, library, caching, navigation and settings.

This separation means you can eventually reuse the same discovery engine in another Android application or a desktop client without rewriting your processing logic.

**The next practical step is to implement the Room database and core discovery module first, then run the parser and deduplication tests before moving to the UI.** That is the point where this stops being an architecture document and becomes a real application.

# **Phase 2: Source adapters and metadata enrichment**

Now we connect the discovery engine to real catalog providers. The objective is to make every source behave consistently, even when each provider has a completely different response format.

We'll build this as a **plugin-based source system**, so adding another authorized catalog later does not require rewriting the database, UI or discovery logic.

## **1. Source adapter architecture**

**Source Registry**

Enables, disables and selects providers

**Catalog API**

JSON / REST

**RSS Adapter**

Feed parsing

**Metadata API**

TMDB / AniList

**Local Library**

User imports

**Normalized Catalog Entry**

One common typed data contract

**Ingestion + Metadata Matcher**

Deduplicate, enrich, persist

## **2. Define a common source contract**

`data/source/CatalogSource.kt`

```

package com.example.catalog.data.source

import com.example.catalog.domain.model.ParsedRelease

data class SourceRequest(
    val query: String? = null,
    val page: Int = 1,
    val pageSize: Int = 30,
    val cursor: String? = null
)

data class SourcePage(
    val items: List<ParsedRelease>,
    val nextCursor: String?,
    val hasMore: Boolean
)

data class SourceCapabilities(
    val search: Boolean,
    val browse: Boolean,
    val pagination: Boolean,
    val metadata: Boolean
)

interface CatalogSource {
    val id: String
    val displayName: String
    val capabilities: SourceCapabilities

    suspend fun search(
        request: SourceRequest
    ): SourcePage

    suspend fun browse(
        request: SourceRequest
    ): SourcePage
}

```

Every source must return `SourcePage`, regardless of its underlying response format.

Do not put source-specific JSON models into your domain layer. That is how tightly coupled applications become difficult to maintain.

## **3. Build a source registry**

`data/source/SourceRegistry.kt`

```

package com.example.catalog.data.source

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SourceRegistry @Inject constructor(
    sources: Set<@JvmSuppressWildcards CatalogSource>
) {
    private val sourcesById = sources.associateBy { it.id }

    fun getAll(): List<CatalogSource> =
        sourcesById.values.toList()

    fun get(sourceId: String): CatalogSource? =
        sourcesById[sourceId]

    fun enabledSources(
        enabledIds: Set<String>
    ): List<CatalogSource> =
        enabledIds.mapNotNull(sourcesById::get)
}

```

Use dependency injection multibindings when you add providers. Avoid manually constructing adapters inside ViewModels.

## **4. Implement an authorized JSON catalog adapter**

This adapter demonstrates the pattern for a documented API. The example endpoint and response DTO are placeholders. Replace them with the actual provider's documented API contract.

`data/source/adapters/JsonCatalogSource.kt`

```

package com.example.catalog.data.source.adapters

import com.example.catalog.data.source.*
import com.example.catalog.domain.model.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable
data class CatalogResponse(
    val items: List<CatalogItemDto> = emptyList(),
    val nextCursor: String? = null
)

@Serializable
data class CatalogItemDto(
    val id: String,
    val title: String,
    val year: Int? = null,
    val detailUrl: String,
    val sizeBytes: Long? = null,
    val quality: String? = null
)

class JsonCatalogSource @Inject constructor(
    private val client: HttpClient
) : CatalogSource {

    override val id = "documented_catalog"
    override val displayName = "Documented Catalog"

    override val capabilities = SourceCapabilities(
        search = true,
        browse = true,
        pagination = true,
        metadata = false
    )

    override suspend fun search(
        request: SourceRequest
    ): SourcePage {
        val response: CatalogResponse =
            client.get("https://api.example.org/catalog/search") {
                parameter("q", request.query.orEmpty())
                parameter("limit", request.pageSize)
                request.cursor?.let {
                    parameter("cursor", it)
                }
            }.body()

        return response.toSourcePage()
    }

    override suspend fun browse(
        request: SourceRequest
    ): SourcePage {
        val response: CatalogResponse =
            client.get("https://api.example.org/catalog") {
                parameter("limit", request.pageSize)
                request.cursor?.let {
                    parameter("cursor", it)
                }
            }.body()

        return response.toSourcePage()
    }

    private fun CatalogResponse.toSourcePage(): SourcePage {
        val parsed = items.map { item ->
            ParsedRelease(
                sourceId = id,
                title = item.title,
                normalizedTitle =
                    com.example.catalog.domain.parser
                        .TitleNormalizer.normalize(item.title),
                year = item.year,
                season = null,
                episode = null,
                quality = parseQuality(item.quality),
                sizeBytes = item.sizeBytes,
                externalIdentity = item.id,
                detailUrl = item.detailUrl
            )
        }

        return SourcePage(
            items = parsed,
            nextCursor = nextCursor,
            hasMore = nextCursor != null
        )
    }

    private fun parseQuality(value: String?): VideoQuality =
        when (value?.uppercase()) {
            "SD" -> VideoQuality.SD
            "HD" -> VideoQuality.HD
            "1080P", "FULL_HD" -> VideoQuality.FULL_HD
            "4K", "2160P", "UHD" -> VideoQuality.UHD
            else -> VideoQuality.UNKNOWN
        }
}

```

The example uses a placeholder host deliberately. Implement adapters against APIs and feeds you are authorized to access. Do not build around bypassing bot protection or access restrictions.

## **5. Configure Ktor safely**

`core/network/NetworkModule.kt`

```

package com.example.catalog.core.network

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideHttpClient(): HttpClient =
        HttpClient(OkHttp) {
            expectSuccess = true

            install(ContentNegotiation) {
                json(
                    Json {
                        ignoreUnknownKeys = true
                        isLenient = false
                    }
                )
            }

            install(HttpTimeout) {
                requestTimeoutMillis = 15_000
                connectTimeoutMillis = 8_000
                socketTimeoutMillis = 15_000
            }

            install(HttpRequestRetry) {
                retryOnServerErrors(maxRetries = 2)
                exponentialDelay()
            }
        }
}

```

Additional production requirements:

- Add per-provider rate limiting, not just global request limits.
- Cache responses using ETags or Last-Modified where supported.
- Do not retry authentication failures or invalid requests.
- Do not log API tokens or sensitive request headers.
- Use bounded response sizes and validate external URLs before opening them.

## **6. Metadata enrichment**

Do not confuse a catalog entry with a verified movie or series. A title match can be wrong, especially when remakes, alternate titles, translations and anime seasons exist.

Use this matching pipeline:

**Metadata matching stages**

1. Exact external ID match
2. Normalized title and year match
3. Alternate title and original-language match
4. Season and episode consistency check
5. Confidence score and manual review if uncertain

Suggested metadata providers:

[The Movie Database Addon - Stremio Addons](https://images.openai.com/static-rsc-4/x9gOihvKM-WMUT2qwIJe5EWn60JehBTF_mABJJz_p7Swswd2ZQPbP7aPBxtJ_QWLPzIQlXsD-jo9Nvq2FK2Ppe2Qxng9mm_ini0cxN_UireVeuGwyuDBcduF7vRRXpUzyEAyCG_RlWBPx2487wTDB5lpeqn8z0btU9ubECoQjZU?purpose=inline)

**TMDB**

Movies, series, posters, descriptions, genres and release information.

[API documentation](https://developer.themoviedb.org/docs?utm_source=chatgpt.com)

[File:AniList logo.svg - Wikimedia Commons](https://images.openai.com/static-rsc-4/5d3JoNSjfGSL9PwMst4g31m96hOJQNyK1elE5l_aGLo4tGbPswO3e1igiYIhZMXbZ9NvMOnQPQOSlCe94B-wbF5DotT2gP-0e54PVCYjMSgPlgoaH4JpTrX4AGj4JcTM0t0DhefU5dwbAsosP8htbtKZR64b0G4zc-GpXgoTTHc?purpose=inline)

**AniList**

Anime titles, alternate titles, season information, episode counts and artwork.

[GraphQL API documentation](https://docs.anilist.co/?utm_source=chatgpt.com)

Use provider-specific external IDs and keep attribution and API terms intact.

## **7. Implement metadata matching with confidence scoring**

`domain/model/MetadataCandidate.kt`

```

package com.example.catalog.domain.model

data class MetadataCandidate(
    val provider: String,
    val externalId: String,
    val title: String,
    val originalTitle: String?,
    val aliases: List<String>,
    val year: Int?,
    val category: MediaCategory,
    val seasonCount: Int? = null,
    val episodeCount: Int? = null,
    val posterUrl: String? = null,
    val overview: String? = null
)

data class MetadataMatch(
    val candidate: MetadataCandidate,
    val confidence: Double,
    val reasons: List<String>
)

```

`domain/matching/MetadataMatcher.kt`

```

package com.example.catalog.domain.matching

import com.example.catalog.domain.model.MetadataCandidate
import com.example.catalog.domain.model.MetadataMatch
import com.example.catalog.domain.parser.TitleNormalizer
import kotlin.math.abs

data class MatchInput(
    val title: String,
    val year: Int?,
    val category: String,
    val season: Int? = null,
    val episode: Int? = null
)

class MetadataMatcher {

    fun rank(
        input: MatchInput,
        candidates: List<MetadataCandidate>
    ): List<MetadataMatch> {
        return candidates.map { candidate ->
            score(input, candidate)
        }.sortedByDescending { it.confidence }
    }

    private fun score(
        input: MatchInput,
        candidate: MetadataCandidate
    ): MetadataMatch {
        val inputTitle = TitleNormalizer.normalize(input.title)

        val candidateTitles = buildList {
            add(candidate.title)
            candidate.originalTitle?.let(::add)
            addAll(candidate.aliases)
        }.map(TitleNormalizer::normalize)

        val titleMatch = when {
            inputTitle in candidateTitles -> 0.65
            candidateTitles.any {
                it.contains(inputTitle) || inputTitle.contains(it)
            } -> 0.35
            else -> 0.0
        }

        val yearMatch = when {
            input.year == null || candidate.year == null -> 0.0
            input.year == candidate.year -> 0.20
            abs(input.year - candidate.year) == 1 -> 0.08
            else -> -0.20
        }

        val categoryMatch =
            if (input.category.equals(candidate.category.name, true)) {
                0.10
            } else {
                -0.20
            }

        val total = (titleMatch + yearMatch + categoryMatch)
            .coerceIn(0.0, 1.0)

        val reasons = buildList {
            if (titleMatch >= 0.65) add("Exact normalized title")
            else if (titleMatch > 0.0) add("Partial title match")

            if (input.year != null && candidate.year == input.year) {
                add("Year matches")
            }

            if (categoryMatch > 0) add("Category matches")
            if (yearMatch < 0) add("Year mismatch")
        }

        return MetadataMatch(
            candidate = candidate,
            confidence = total,
            reasons = reasons
        )
    }
}

```

Recommended confidence policy:

| Score      | Action                                 |
| ---------- | -------------------------------------- |
| 0.90–1.00  | Automatic match, subject to validation |
| 0.75–0.89  | Probable match, review if ambiguous    |
| 0.50–0.74  | Show alternatives                      |
| Below 0.50 | Do not automatically associate         |

This first matcher does not yet use season/episode consistency or language-aware similarity. Add those before treating it as production-grade. In particular, a partial title match should never be enough to merge two media records.

## **8. Add persistent source synchronization state**

A source sync needs to survive process termination. Keeping the cursor only in a ViewModel means the next app restart can start from the beginning.

`data/local/entity/SourceSyncEntity.kt`

```

package com.example.catalog.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "source_sync")
data class SourceSyncEntity(
    @PrimaryKey
    val sourceId: String,
    val cursor: String?,
    val lastSuccessfulSync: Long?,
    val lastError: String?,
    val enabled: Boolean,
    val consecutiveFailures: Int
)

```

`data/local/dao/SourceSyncDao.kt`

```

package com.example.catalog.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.catalog.data.local.entity.SourceSyncEntity

@Dao
interface SourceSyncDao {

    @Query("SELECT * FROM source_sync")
    suspend fun getAll(): List<SourceSyncEntity>

    @Query("SELECT * FROM source_sync WHERE sourceId = :id")
    suspend fun find(id: String): SourceSyncEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(entity: SourceSyncEntity)

    @Query("UPDATE source_sync SET enabled = :enabled WHERE sourceId = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)
}

```

Add `SourceSyncEntity::class` and `sourceSyncDao()` to `CatalogDatabase`, then increment its version and provide a migration before shipping.

## **9. Build a bounded synchronization coordinator**

A common mistake is launching every source request simultaneously. That creates unnecessary memory pressure and can trigger provider rate limits.

Use bounded concurrency.

`data/source/SourceSyncCoordinator.kt`

```

package com.example.catalog.data.source

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject

data class SourceSyncResult(
    val sourceId: String,
    val imported: Int,
    val hasMore: Boolean,
    val error: String? = null
)

class SourceSyncCoordinator @Inject constructor(
    private val registry: SourceRegistry,
    private val syncRunner: SourceSyncRunner
) {
    suspend fun syncEnabled(
        enabledIds: Set<String>
    ): List<SourceSyncResult> = coroutineScope {
        val semaphore = Semaphore(permits = 2)

        registry.enabledSources(enabledIds).map { source ->
            async {
                semaphore.withPermit {
                    runCatching {
                        syncRunner.syncFirstPage(source)
                    }.getOrElse { error ->
                        SourceSyncResult(
                            sourceId = source.id,
                            imported = 0,
                            hasMore = false,
                            error = error.message ?: "Unknown error"
                        )
                    }
                }
            }
        }.awaitAll()
    }
}

```

`SourceSyncRunner` is the application-specific component responsible for reading the saved cursor, calling the source adapter, ingesting results, and saving the next cursor only after successful ingestion.

Its contract:

```

package com.example.catalog.data.source

interface SourceSyncRunner {
    suspend fun syncFirstPage(
        source: CatalogSource
    ): SourceSyncResult
}

```

The runner should process each page transactionally and checkpoint progress. If ingestion fails halfway through, don't advance the cursor and silently lose entries.

## **10. Background synchronization with WorkManager**

`data/source/CatalogSyncWorker.kt`

```

package com.example.catalog.data.source

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class CatalogSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val coordinator: SourceSyncCoordinator
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val enabledIds = inputData
            .getStringArray("source_ids")
            ?.toSet()
            .orEmpty()

        if (enabledIds.isEmpty()) {
            return Result.success()
        }

        return try {
            val results = coordinator.syncEnabled(enabledIds)

            val hasFailures = results.any { it.error != null }

            if (hasFailures) {
                Result.retry()
            } else {
                Result.success()
            }
        } catch (exception: Exception) {
            Result.retry()
        }
    }
}

```

For production, add a retry policy with exponential backoff, unique work names, network constraints, and a maximum retry strategy. Avoid scheduling a new sync every time the user opens the app.

# **Phase 2 architecture checklist**

**Phase 2 progress**

0/10

Source interface and common response model

Source registry and dependency injection

Documented JSON API adapter

Ktor timeouts and retry configuration

Metadata candidate model

Confidence-based metadata matcher

Persistent source cursor and sync state

Bounded concurrent source synchronization

WorkManager background job

Provider-specific rate limiting and caching

# **Phase 3: Discovery experience**

The next module should turn stored catalog data into a responsive browsing experience:

- Unified search across enabled sources.
- Movies, series, anime and games as separate categories.
- Series → seasons → episodes navigation.
- Posters, backdrops, descriptions and technical metadata.
- Sorting by source-provided popularity metrics, quality, date and size.
- Filters with persistent user preferences.
- Saved library and watch status.
- Offline browsing using Room.
- Paging 3 so large catalogs do not load entirely into memory.

**One important performance decision:** keep Room as the UI's primary data source. Network responses update Room, and the UI observes Room through `Flow` and Paging. This avoids a screen that behaves differently depending on network speed and keeps the app usable offline.

# **Phase 3: Discovery UI, search, filters and media details**

Now we build the actual Jetpack Compose experience on top of the discovery engine.

The key architectural decision is **offline-first UI with Room + Paging 3**. The UI should never depend directly on a source API. It observes local database data, while synchronization updates that database in the background.

## **1. Discovery screen architecture**

**Discover**

Search movies, anime, series...

All

Movies

Series

Anime

Games

**Trending catalog**

Dune: Part Two

2024 · Movie

[Solo Leveling (TV Series 2024– ) - IMDb](https://images.openai.com/static-rsc-4/X1sF_Ivnvhr5cixwNJwu361Fr0sli5sa_iijQI_6N63SLSEUMxRjDIhSCf6op3MPrSyAepMzvMNL-1WTREyk18ZKa55YaeZkXAu4ECiTo8ekBdrItBsI59b2v10U_91WKVDBfHkPHgX-whvTggw6vTH-JAHyEzOZQ70Ucr-76o8?purpose=inline)

Solo Leveling

Anime · Series

[Interstellar Movie (2014) | Release Date, Review, Cast, Trailer, Watch Online at Amazon Prime Video, Apple TV (iTunes), BookMyShow Stream, Google Play Movies, Netflix, YouTube - Gadgets 360](https://images.openai.com/static-rsc-4/fpoua5lKct2OQM7sARvbhcjXrmRN4rFlQQhLqk7NHlQ-DpTbngRESkcXdvBTU2XgYNA5tvh7xqDfreAMvzAiBgypPKYQIf66aK3zZ7Dr6Tk033_KUcAqLC3k2moxBi00GQQfNj6VJrqcgd8znBtX2GWjQ56ictt1GJj0mIdcFUc?purpose=inline)

Interstellar

2014 · Movie

Illustrative layout, not live catalog results

Local-first design

## **2. Add Paging support to Room**

The database is the single source of truth for discovery results.

`data/local/dao/MediaPagingDao.kt`

```

package com.example.catalog.data.local.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Query
import com.example.catalog.data.local.entity.MediaEntity

@Dao
interface MediaPagingDao {

    @Query("""
        SELECT * FROM media
        ORDER BY createdAt DESC
    """)
    fun getLatest(): PagingSource<Int, MediaEntity>

    @Query("""
        SELECT * FROM media
        WHERE normalizedTitle LIKE '%' || :query || '%'
        ORDER BY title COLLATE NOCASE
    """)
    fun search(
        query: String
    ): PagingSource<Int, MediaEntity>

    @Query("""
        SELECT * FROM media
        WHERE category = :category
        ORDER BY createdAt DESC
    """)
    fun getByCategory(
        category: String
    ): PagingSource<Int, MediaEntity>

    @Query("""
        SELECT * FROM media
        WHERE category = :category
        AND normalizedTitle LIKE '%' || :query || '%'
        ORDER BY title COLLATE NOCASE
    """)
    fun searchByCategory(
        query: String,
        category: String
    ): PagingSource<Int, MediaEntity>
}

```

Add this DAO to `CatalogDatabase`:

```
abstract fun mediaPagingDao(): MediaPagingDao
```

## **3. Create discovery filters**

`domain/model/DiscoveryFilter.kt`

```

package com.example.catalog.domain.model

enum class SortOrder {
    RECENTLY_ADDED,
    TITLE,
    YEAR_NEWEST,
    YEAR_OLDEST,
    QUALITY
}

data class DiscoveryFilter(
    val query: String = "",
    val category: MediaCategory? = null,
    val minimumYear: Int? = null,
    val maximumYear: Int? = null,
    val sortOrder: SortOrder = SortOrder.RECENTLY_ADDED
)

```

Keep sorting and filtering in the repository or database query layer. Don't load thousands of records into Compose just to sort them in memory.

## **4. Implement the discovery repository**

`data/repository/DiscoveryRepository.kt`

```

package com.example.catalog.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.example.catalog.core.database.CatalogDatabase
import com.example.catalog.data.local.entity.MediaEntity
import com.example.catalog.domain.model.DiscoveryFilter
import com.example.catalog.domain.model.SortOrder
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class DiscoveryRepository @Inject constructor(
    private val database: CatalogDatabase
) {
    fun discover(
        filter: DiscoveryFilter
    ): Flow<PagingData<MediaEntity>> {
        val dao = database.mediaPagingDao()

        val source = when {
            filter.query.isNotBlank() && filter.category != null ->
                dao.searchByCategory(
                    query = filter.query.trim(),
                    category = filter.category.name
                )

            filter.query.isNotBlank() ->
                dao.search(filter.query.trim())

            filter.category != null ->
                dao.getByCategory(filter.category.name)

            else -> dao.getLatest()
        }

        return Pager(
            config = PagingConfig(
                pageSize = 30,
                initialLoadSize = 30,
                prefetchDistance = 10,
                enablePlaceholders = false
            ),
            pagingSourceFactory = { source }
        ).flow
    }
}

```

This first version supports query and category filtering. We will add year and sort filters using dedicated SQL queries or a validated query strategy. The `SortOrder` model above should not be exposed as if it already works: the DAO currently sorts by fixed columns.

## **5. Create the discovery ViewModel**

`feature/discovery/DiscoveryViewModel.kt`

```

package com.example.catalog.feature.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import com.example.catalog.data.repository.DiscoveryRepository
import com.example.catalog.domain.model.DiscoveryFilter
import com.example.catalog.domain.model.MediaCategory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class DiscoveryViewModel @Inject constructor(
    private val repository: DiscoveryRepository
) : ViewModel() {

    private val _filter = MutableStateFlow(DiscoveryFilter())

    val filter = _filter.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        DiscoveryFilter()
    )

    val media = _filter
        .debounce(250)
        .distinctUntilChanged()
        .flatMapLatest(repository::discover)
        .cachedIn(viewModelScope)

    fun setQuery(value: String) {
        _filter.update { it.copy(query = value) }
    }

    fun setCategory(value: MediaCategory?) {
        _filter.update { it.copy(category = value) }
    }

    fun setSort(value: com.example.catalog.domain.model.SortOrder) {
        _filter.update { it.copy(sortOrder = value) }
    }

    fun clearFilters() {
        _filter.value = DiscoveryFilter()
    }
}

```

The search debounce prevents a database query on every keystroke. `flatMapLatest` cancels the previous paging stream when filters change.

## **6. Build the Compose discovery screen**

`feature/discovery/DiscoveryScreen.kt`

```

package com.example.catalog.feature.discovery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.paging.compose.collectAsLazyPagingItems
import coil.compose.AsyncImage
import com.example.catalog.data.local.entity.MediaEntity
import com.example.catalog.domain.model.MediaCategory

@Composable
fun DiscoveryScreen(
    onMediaClick: (String) -> Unit,
    viewModel: DiscoveryViewModel = hiltViewModel()
) {
    val filter by viewModel.filter.collectAsState()
    val media = viewModel.media.collectAsLazyPagingItems()

    val categories = listOf(
        null to "All",
        MediaCategory.MOVIE to "Movies",
        MediaCategory.SERIES to "Series",
        MediaCategory.ANIME to "Anime",
        MediaCategory.GAME to "Games"
    )

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = "Discover",
                style = MaterialTheme.typography.headlineMedium
            )

            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = filter.query,
                onValueChange = viewModel::setQuery,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = {
                    Text("Search catalog...")
                },
                leadingIcon = {
                    Text("⌕")
                },
                shape = RoundedCornerShape(18.dp)
            )

            Spacer(Modifier.height(12.dp))

            ScrollableTabRow(
                selectedTabIndex = categories.indexOfFirst {
                    it.first == filter.category
                }.coerceAtLeast(0),
                edgePadding = 0.dp
            ) {
                categories.forEach { (category, label) ->
                    Tab(
                        selected = filter.category == category,
                        onClick = {
                            viewModel.setCategory(category)
                        },
                        text = { Text(label) }
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            when {
                media.loadState.refresh is
                    androidx.paging.LoadState.Loading -> {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                media.loadState.refresh is
                    androidx.paging.LoadState.Error -> {
                    ErrorContent(
                        onRetry = media::retry
                    )
                }

                media.itemCount == 0 -> {
                    EmptyContent()
                }

                else -> {
                    Text(
                        text = "${media.itemCount} catalog items loaded",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 145.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(
                    count = media.itemCount,
                    key = { index ->
                        media[index]?.id ?: "placeholder-$index"
                    }
                ) { index ->
                    media[index]?.let { item ->
                        MediaPosterCard(
                            media = item,
                            onClick = {
                                onMediaClick(item.id)
                            }
                        )
                    }
                }

                if (media.loadState.append is
                    androidx.paging.LoadState.Loading) {
                    item {
                        CircularProgressIndicator()
                    }
                }

                if (media.loadState.append is
                    androidx.paging.LoadState.Error) {
                    item {
                        TextButton(onClick = media::retry) {
                            Text("Retry loading")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorContent(onRetry: () -> Unit) {
    Column {
        Text("Unable to load catalog.")
        TextButton(onClick = onRetry) {
            Text("Retry")
        }
    }
}

@Composable
private fun EmptyContent() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp)
    ) {
        Text(
            "No matching media found.",
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun MediaPosterCard(
    media: MediaEntity,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = media.posterUrl,
            contentDescription = media.title,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = media.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2
        )

        Text(
            text = listOfNotNull(
                media.year?.toString(),
                media.category.lowercase()
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

```

Add Coil Compose to your Gradle dependencies:

```
implementation("io.coil-kt.coil3:coil-compose:<version>")
implementation("io.coil-kt.coil3:coil-network-okhttp:<version>")
```

Use the same Coil 3 version for both artifacts.

**UI performance notes:**

- Use stable database IDs as LazyGrid keys.
- Use appropriately sized poster images and memory/disk caching.
- Avoid loading full-resolution backdrops in poster grids.
- Keep search and sorting in the database.
- Avoid collecting entire database tables into Compose state.

## **7. Fix sorting and filtering properly**

There is an important Paging detail in the previous repository example: a `PagingSource` must be recreated when Paging invalidates it. Do not capture one instance outside `pagingSourceFactory`.

Replace the separate DAO search methods with one parameterized query.

`data/local/dao/MediaPagingDao.kt`

```

package com.example.catalog.data.local.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Query
import com.example.catalog.data.local.entity.MediaEntity

@Dao
interface MediaPagingDao {

    @Query("""
        SELECT * FROM media
        WHERE
            (:query = '' OR normalizedTitle LIKE '%' || :query || '%')
            AND (:category IS NULL OR category = :category)
            AND (:minYear IS NULL OR year >= :minYear)
            AND (:maxYear IS NULL OR year <= :maxYear)
        ORDER BY
            CASE WHEN :sort = 'TITLE' THEN title END COLLATE NOCASE ASC,
            CASE WHEN :sort = 'YEAR_NEWEST' THEN year END DESC,
            CASE WHEN :sort = 'YEAR_OLDEST' THEN year END ASC,
            CASE WHEN :sort = 'QUALITY' THEN createdAt END DESC,
            CASE WHEN :sort = 'RECENTLY_ADDED' THEN createdAt END DESC,
            createdAt DESC
    """)
    fun discover(
        query: String,
        category: String?,
        minYear: Int?,
        maxYear: Int?,
        sort: String
    ): PagingSource<Int, MediaEntity>
}

```

Here `QUALITY` temporarily falls back to recently added because quality belongs to a release, not the media entity. We will implement release-based sorting separately rather than pretending that a movie has one universal quality.

Update `DiscoveryRepository.kt`:

```

package com.example.catalog.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.example.catalog.core.database.CatalogDatabase
import com.example.catalog.data.local.entity.MediaEntity
import com.example.catalog.domain.model.DiscoveryFilter
import com.example.catalog.domain.parser.TitleNormalizer
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class DiscoveryRepository @Inject constructor(
    private val database: CatalogDatabase
) {
    fun discover(
        filter: DiscoveryFilter
    ): Flow<PagingData<MediaEntity>> {
        return Pager(
            config = PagingConfig(
                pageSize = 30,
                initialLoadSize = 30,
                prefetchDistance = 10,
                enablePlaceholders = false
            ),
            pagingSourceFactory = {
                database.mediaPagingDao().discover(
                    query = TitleNormalizer.normalize(filter.query),
                    category = filter.category?.name,
                    minYear = filter.minimumYear,
                    maxYear = filter.maximumYear,
                    sort = filter.sortOrder.name
                )
            }
        ).flow
    }
}

```

Now all filter parameters are applied by SQLite, and Paging gets a fresh source whenever necessary.

## **8. Add a filter bottom sheet**

The filter interface should be compact. Users generally want to find something, not complete a tax return to watch a movie.

`feature/discovery/DiscoveryFilterSheet.kt`

```

package com.example.catalog.feature.discovery

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.catalog.domain.model.DiscoveryFilter
import com.example.catalog.domain.model.SortOrder

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoveryFilterSheet(
    current: DiscoveryFilter,
    onApply: (DiscoveryFilter) -> Unit,
    onDismiss: () -> Unit
) {
    var minimumYear by remember(current) {
        mutableStateOf(current.minimumYear?.toString().orEmpty())
    }

    var maximumYear by remember(current) {
        mutableStateOf(current.maximumYear?.toString().orEmpty())
    }

    var sort by remember(current) {
        mutableStateOf(current.sortOrder)
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Filters",
                style = MaterialTheme.typography.headlineSmall
            )

            Text("Release year")

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = minimumYear,
                    onValueChange = {
                        minimumYear = it.filter(Char::isDigit).take(4)
                    },
                    modifier = Modifier.weight(1f),
                    label = { Text("From") },
                    singleLine = true
                )

                OutlinedTextField(
                    value = maximumYear,
                    onValueChange = {
                        maximumYear = it.filter(Char::isDigit).take(4)
                    },
                    modifier = Modifier.weight(1f),
                    label = { Text("To") },
                    singleLine = true
                )
            }

            Text("Sort by")

            SortOrder.entries.forEach { option ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(option.toDisplayName())
                    RadioButton(
                        selected = sort == option,
                        onClick = { sort = option }
                    )
                }
            }

            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val min = minimumYear.toIntOrNull()
                    val max = maximumYear.toIntOrNull()

                    if (
                        min == null || max == null ||
                        min <= max
                    ) {
                        onApply(
                            current.copy(
                                minimumYear = min,
                                maximumYear = max,
                                sortOrder = sort
                            )
                        )
                        onDismiss()
                    }
                }
            ) {
                Text("Apply filters")
            }
        }
    }
}

private fun SortOrder.toDisplayName(): String =
    when (this) {
        SortOrder.RECENTLY_ADDED -> "Recently added"
        SortOrder.TITLE -> "Title"
        SortOrder.YEAR_NEWEST -> "Newest year"
        SortOrder.YEAR_OLDEST -> "Oldest year"
        SortOrder.QUALITY -> "Best quality"
    }

```

Add the filter sheet state to `DiscoveryScreen`:

```
var showFilters by remember { mutableStateOf(false) }

if (showFilters) {
    DiscoveryFilterSheet(
        current = filter,
        onApply = viewModel::applyFilter,
        onDismiss = { showFilters = false }
    )
}
```

Add this function to `DiscoveryViewModel`:

```
fun applyFilter(value: DiscoveryFilter) {
    _filter.value = value
}
```

Connect the filter icon to `showFilters = true`.

## **9. Add seasons and episodes**

A series must not be stored as one flat list of releases. Use an explicit hierarchy:

[Breaking Bad (Dizi) - Evrim Ağacı](https://images.openai.com/static-rsc-4/dhgceYyVDd55syP-_JLdhlBglRowjyJcTzE3IcZOdBIQ_SwJwDWWoyAc7nD_TZ-JeY8jKTApR9Mw6i2SY1AaRrvoYlwCqm-ktWvGtYJdFf6_8c5CTogRRTemzVpFGMGCFx0qYEAip5cg9L7qZdYXXsjmi7gzERAPIIZWsbhHNCg?purpose=inline)

**Example Series**

Series metadata

**Season 1**

7 episodes

Episode 1 · Pilot

Episode 2 · Cat's in the Bag

Episode 3 · ...

**Season 2**

13 episodes

Illustrative hierarchy

`data/local/entity/SeasonEntity.kt`

```

package com.example.catalog.data.local.entity

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "seasons",
    primaryKeys = ["mediaId", "seasonNumber"],
    indices = [Index("mediaId")]
)
data class SeasonEntity(
    val mediaId: String,
    val seasonNumber: Int,
    val title: String?,
    val overview: String?,
    val posterUrl: String?,
    val episodeCount: Int?
)

```

`data/local/entity/EpisodeEntity.kt`

```

package com.example.catalog.data.local.entity

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "episodes",
    primaryKeys = ["mediaId", "seasonNumber", "episodeNumber"],
    indices = [
        Index(value = ["mediaId", "seasonNumber"])
    ]
)
data class EpisodeEntity(
    val mediaId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String?,
    val overview: String?,
    val stillUrl: String?,
    val airDate: String?,
    val runtimeMinutes: Int?
)

```

Add both entities to `CatalogDatabase` and increment the database version. Use an explicit Room migration before releasing an existing installation.

## **10. Add season and episode queries**

`data/local/dao/MediaDetailsDao.kt`

```

package com.example.catalog.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import com.example.catalog.data.local.entity.SeasonEntity
import com.example.catalog.data.local.entity.EpisodeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDetailsDao {

    @Query("""
        SELECT * FROM seasons
        WHERE mediaId = :mediaId
        ORDER BY seasonNumber ASC
    """)
    fun observeSeasons(
        mediaId: String
    ): Flow<List<SeasonEntity>>

    @Query("""
        SELECT * FROM episodes
        WHERE mediaId = :mediaId
        AND seasonNumber = :seasonNumber
        ORDER BY episodeNumber ASC
    """)
    fun observeEpisodes(
        mediaId: String,
        seasonNumber: Int
    ): Flow<List<EpisodeEntity>>

    @Query("""
        SELECT * FROM episodes
        WHERE mediaId = :mediaId
        AND seasonNumber = :seasonNumber
        AND episodeNumber = :episodeNumber
        LIMIT 1
    """)
    suspend fun findEpisode(
        mediaId: String,
        seasonNumber: Int,
        episodeNumber: Int
    ): EpisodeEntity?
}

```

Register the DAO in `CatalogDatabase`:

```
abstract fun mediaDetailsDao(): MediaDetailsDao
```

## **11. Implement the media detail ViewModel**

This fixes another important architectural issue: selected season must actually be passed into the episode query.

`feature/details/MediaDetailsViewModel.kt`

```

package com.example.catalog.feature.details

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.catalog.core.database.CatalogDatabase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import javax.inject.Inject

@HiltViewModel
class MediaDetailsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    database: CatalogDatabase
) : ViewModel() {

    private val mediaId: String =
        checkNotNull(savedStateHandle["mediaId"])

    private val dao = database.mediaDetailsDao()

    val seasons = dao.observeSeasons(mediaId)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            emptyList()
        )

    private val selectedSeason = MutableStateFlow(1)

    val episodes = selectedSeason
        .flatMapLatest { season ->
            dao.observeEpisodes(mediaId, season)
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            emptyList()
        )

    fun selectSeason(seasonNumber: Int) {
        selectedSeason.value = seasonNumber
    }
}

```

Use a navigation route such as:

```
composable("media/{mediaId}") { entry ->
    MediaDetailsScreen(
        viewModel = hiltViewModel(entry)
    )
}
```

Ensure your navigation dependency and route argument setup use the same `mediaId` argument name.

## **12. Production improvements before moving on**

There are three things I would improve before calling this UI production-ready.

**A. Make quality sorting release-aware.**

A media item can have multiple releases with different qualities. Its quality rank should be calculated from its best available associated release, not from a field on `MediaEntity`.

For example:

```
SELECT
    m.*,
    MAX(
        CASE r.quality
            WHEN 'UHD' THEN 4
            WHEN 'FULL_HD' THEN 3
            WHEN 'HD' THEN 2
            WHEN 'SD' THEN 1
            ELSE 0
        END
    ) AS bestQuality
FROM media m
LEFT JOIN releases r ON r.mediaId = m.id
GROUP BY m.id
ORDER BY bestQuality DESC, m.createdAt DESC
```

Add this as a separate DAO query and select it when `SortOrder.QUALITY` is active.

**B. Improve search matching.**

SQLite `LIKE` is suitable for a basic catalog, but it is not a sophisticated search engine. For larger datasets, add an FTS5 virtual table with:

- Title and original title.
- Alternate titles.
- Normalized title.
- Token-based matching.
- Search ranking.

Keep FTS synchronized with Room using database triggers or a carefully maintained transaction.

**C. Make image loading efficient.**

- Store metadata image paths, not downloaded image binaries in Room.
- Cache posters through Coil.
- Use smaller thumbnail sizes in grids.
- Load backdrops only on the detail screen.
- Handle broken URLs with placeholders.
- Avoid downloading every poster during synchronization.

## **Phase 3 completion checklist**

**Discovery UI implementation**

0/10

Paging-backed discovery screen

Search debounce and category filters

Database-level year filtering and sorting

Filter bottom sheet

Season and episode database hierarchy

Selected-season episode queries

Navigation to media details

Poster image caching

Release-aware quality sorting

FTS5 search and migration tests

# **Phase 4: Advanced catalog intelligence**

The next stage should focus on making the application genuinely useful rather than just another catalog browser.

Planned modules:

1. **Cross-source identity engine:** fuzzy title matching, external IDs, duplicate detection and merge review.
2. **Release intelligence:** quality, codecs, languages, subtitles, file sizes and source-specific observations.
3. **Media metadata enrichment:** posters, backdrops, cast, genres, season details and episode descriptions.
4. **Library management:** favorites, watch progress, watched episodes and custom collections.
5. **Source health dashboard:** last sync, errors, response times, enabled providers and rate-limit status.
6. **Smart recommendations:** recommendations based on the user's saved library and preferences, processed locally where practical.

**Important implementation note:** These snippets are module-level foundations, not a complete compiling project yet. The dependency versions, Hilt bindings, database migrations, navigation setup, and integration tests still need to be assembled against your actual Android project. The next sensible step is to finish and test the cross-source identity engine before adding more UI features.

# MASTER IMPLEMENTATION PROMPT
## Complete Android Media Discovery, Catalog & Personal Library Application

**Execution mode:** Autonomous, end-to-end implementation  
**Platform:** Android  
**Language:** Kotlin  
**UI:** Jetpack Compose + Material 3  
**Architecture:** Clean Architecture + MVVM + modular feature-oriented structure  
**Objective:** Complete all 11 development phases in one continuous implementation run.

---

# 1. YOUR ROLE

Act as a senior Android architect, Kotlin engineer, database engineer, UI/UX designer, security engineer and QA automation engineer.

You are responsible for taking the existing Android application repository and completing the entire application.

Do not merely generate an implementation proposal. Inspect the existing repository, understand what is already implemented, repair existing architectural problems, write the actual code, connect the modules, test the workflows and finish the implementation.

The application must function as one integrated product.

## Critical execution instructions

1. Begin by inspecting the entire repository and identifying the existing project structure, Gradle configuration, dependency versions, screens, database entities, DAOs, repositories, ViewModels and navigation.
2. Preserve existing working functionality.
3. Do not replace existing modules unnecessarily.
4. Reuse existing implementations when they are correct.
5. Fix incomplete or incorrect code before extending it.
6. Implement all 11 phases sequentially in the same execution session.
7. Do not stop after producing a plan, documentation or prototype.
8. Do not ask for approval between phases.
9. Do not create disconnected demo screens or placeholder workflows.
10. Every feature must use real application state and actual repository/database operations.
11. Do not fabricate source responses, metadata, search results, sync status or playback functionality.
12. When external credentials are unavailable, implement the complete provider interface and configuration flow, clearly mark the integration as not configured, and never simulate successful API responses.
13. If a feature cannot be completed because a provider or external credential is unavailable, finish everything possible around that integration and document the precise blocker.
14. Run available builds, tests and static checks after implementation.
15. Never claim a feature is complete unless its implementation and verification support that claim.

**Do not interpret single-run execution as putting the entire application into one enormous file.** Implement the complete solution through clean, maintainable modules.

---

# 2. PRODUCT OBJECTIVE

Build a polished Android media discovery and personal catalog application.

Users should be able to:

- Discover movies, television series, anime and other supported media.
- Search across multiple permitted catalog sources.
- Combine and normalize results from different providers.
- Identify duplicate media entries.
- Compare release information and technical metadata.
- Organize content into seasons and episodes.
- View posters, backdrops, descriptions, artwork and technical details.
- Maintain a personal watchlist and favorites.
- Track watched episodes and playback progress.
- Manage supported metadata providers and catalog sources.
- Browse their own local media.
- Play supported local media using an integrated player.
- Open content through authorized external providers.
- Use the application when offline for previously synchronized information.

The application must be local-first, efficient and reliable.

## Legal and source integration boundary

Only integrate sources whose published APIs, feeds, licenses and terms authorize the intended usage.

Do not bypass anti-bot systems, authentication controls, rate limits or access restrictions. Do not implement scraping or extraction of unauthorized download, streaming, magnet or torrent links.

Support:
- Official metadata APIs.
- Permitted catalog feeds.
- Public-domain and appropriately licensed content catalogs.
- Authorized provider destinations.
- User-configured permitted sources.
- User-owned local media.

Store source attribution, licensing and provider information whenever available. Do not present a catalog listing as proof that its content is legally available.

---

# 3. TECHNOLOGY STACK

First inspect the project's existing versions. Keep compatible dependencies and use the project's version catalog wherever possible.

Preferred stack:

| Layer | Technology |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose |
| Design | Material 3 |
| Navigation | Navigation Compose |
| Architecture | MVVM + Clean Architecture |
| Dependency injection | Hilt |
| Local database | Room |
| Preferences | DataStore |
| Networking | Ktor Client |
| Serialization | Kotlin Serialization |
| Async | Coroutines + Flow |
| Pagination | Paging 3 |
| Background work | WorkManager |
| Images | Coil 3 |
| Playback | AndroidX Media3 |
| Testing | JUnit, Turbine, MockK or existing project alternatives |
| Build | Gradle + Kotlin DSL |

Use KSP when compatible with the existing project.

Do not upgrade every dependency simply because a newer release exists. Check compatibility first.

Avoid unnecessary dependencies and expensive background operations.

---

# 4. REQUIRED ARCHITECTURE

Inspect the existing package name and retain it.

Use a feature-oriented structure similar to:

```text
app/
├── core/
│   ├── common/
│   ├── designsystem/
│   ├── database/
│   ├── datastore/
│   ├── network/
│   ├── navigation/
│   ├── images/
│   ├── security/
│   ├── testing/
│   └── utils/
│
├── domain/
│   ├── model/
│   ├── repository/
│   ├── usecase/
│   ├── identity/
│   ├── matching/
│   └── validation/
│
├── data/
│   ├── local/
│   ├── remote/
│   ├── repository/
│   ├── mapper/
│   ├── source/
│   └── sync/
│
├── feature/
│   ├── home/
│   ├── discovery/
│   ├── search/
│   ├── details/
│   ├── releases/
│   ├── seasons/
│   ├── library/
│   ├── watchlist/
│   ├── history/
│   ├── player/
│   ├── sources/
│   ├── settings/
│   └── diagnostics/
│
└── MainActivity.kt
```

Adapt this structure to the actual repository. Do not duplicate existing packages just to match the example.

## Architecture rules

- UI must not directly access DAOs or network clients.
- ViewModels must not contain database query implementation.
- Repositories must own data-source coordination.
- Domain models must not depend on Room entities.
- Use explicit DTO-to-domain-to-entity mapping.
- Use dependency injection consistently.
- Use immutable UI state.
- Prefer Kotlin Flow for observable state.
- Use sealed classes/interfaces for loading, success and error states.
- Avoid global mutable state.
- Avoid `GlobalScope`.
- Avoid `!!`.
- Avoid `Any` and unsafe casts.
- Avoid unnecessary singletons.
- Keep business logic independently testable.
- Prefer files under approximately 200–300 lines; split larger responsibilities.

---

# PHASE 0 — EXISTING PROJECT AUDIT AND REPAIR

Before implementing new features:

1. Inspect every existing source file.
2. Identify currently implemented functionality.
3. Identify incomplete TODOs and placeholder methods.
4. Inspect Gradle and dependency compatibility.
5. Review Room schemas, indexes, migrations and relationships.
6. Review source adapters and API configuration.
7. Review navigation and ViewModel lifecycles.
8. Check for duplicated repositories, models and business logic.
9. Identify hardcoded UI values and inconsistent design components.
10. Identify all nonfunctional buttons and disconnected screens.

Produce an internal implementation checklist and immediately continue into implementation.

### Existing implementation corrections

Pay particular attention to these known architectural risks:

- Title-only fingerprints must not merge different media.
- Release identity and media identity must be separate.
- Source detail URLs must not be used as source identifiers.
- Source-native stable IDs must be retained.
- Room relationships and foreign keys must be implemented properly.
- Quality sorting must use actual release information.
- Metadata matching must use confidence and ambiguity handling.
- Sync checkpoints must be persisted only after successful page ingestion.
- Coroutine cancellation must never be swallowed by broad exception handlers.
- Season selection must reflect actual available seasons.
- WorkManager jobs must not create duplicate or overlapping synchronization.
- Database migrations must preserve existing user data.

Do not delete user data during migrations or implementation.

---

# PHASE 1 — CORE ARCHITECTURE, DATABASE AND INGESTION

Implement a robust foundation that supports every subsequent feature.

## Domain models

Create strongly typed models for:

- Media
- MediaCategory
- MediaIdentity
- MediaAlias
- ExternalMediaId
- MediaSeason
- MediaEpisode
- MediaRelease
- ReleaseIdentity
- ReleaseTechnicalMetadata
- CatalogSource
- SourceItem
- SourceObservation
- MetadataProvider
- UserLibraryEntry
- WatchProgress
- PlaybackHistory
- SourceSyncState

Use stable identifiers.

Use appropriate types for dates, sizes, resolutions, categories and provider IDs.

Do not use arbitrary strings for every value when enums or value classes are more appropriate.

## Database entities

Implement Room entities for:

```text
MediaEntity
MediaExternalIdEntity
MediaAliasEntity
SeasonEntity
EpisodeEntity
ReleaseEntity
ReleaseObservationEntity
CatalogSourceEntity
SourceItemEntity
SourceSyncEntity
UserLibraryEntity
WatchProgressEntity
PlaybackHistoryEntity
CollectionEntity
CollectionItemEntity
MetadataCacheEntity
```

Adapt the list to avoid redundant tables.

## Database requirements

- Foreign keys.
- Correct cascade and restrict behavior.
- Appropriate composite indexes.
- Unique constraints where identity is guaranteed.
- Database migrations.
- Transactions for multi-table updates.
- Type converters.
- Paging-compatible queries.
- Search indexes where useful.
- Deterministic ordering.
- Efficient filtering.

Do not create uniqueness constraints for approximate fuzzy matches.

Use Room FTS support for efficient local search if compatible with the existing schema.

## Repository layer

Implement:

- MediaRepository.
- ReleaseRepository.
- SourceRepository.
- MetadataRepository.
- LibraryRepository.
- PlaybackRepository.
- SearchRepository.
- SyncRepository.

## Ingestion pipeline

Implement:

```text
Source response
      ↓
DTO validation
      ↓
Normalization
      ↓
Domain mapping
      ↓
Media identity resolution
      ↓
Release identity resolution
      ↓
Transactional persistence
      ↓
Search index update
      ↓
UI observation through Flow
```

Ingestion must be idempotent. Reprocessing the same source page must not create duplicate records.

### Acceptance criteria

- The application can persist and retrieve catalog entries.
- Database relationships remain valid.
- Existing records survive schema changes.
- Repeated ingestion does not create duplicate source items.
- Errors do not leave partially persisted data.

---

# PHASE 2 — MULTI-SOURCE CONNECTOR SYSTEM

Implement an extensible source adapter architecture.

## Source contract

Create interfaces similar to:

```kotlin
interface CatalogSource {
    val sourceId: String

    suspend fun search(
        request: SourceRequest
    ): SourcePage

    suspend fun getDetails(
        sourceItemId: String
    ): SourceItem?
}
```

Define:

- SourceRequest.
- SourcePage.
- SourceItem.
- SourceCapabilities.
- SourceConfiguration.
- SourceHealth.
- SourceError.
- SourceAuthentication.
- SourceRateLimit.

Use sealed error types to distinguish:
- Network error.
- Authentication error.
- Rate limit.
- Invalid response.
- Unsupported operation.
- Provider unavailable.
- Configuration error.

## Source registry

Implement a registry capable of:

- Registering providers.
- Enabling/disabling providers.
- Finding a provider by stable ID.
- Checking capabilities.
- Loading configuration.
- Tracking provider health.
- Preventing duplicate registration.

## Provider implementations

Build complete adapters for the providers that are actually authorized and configured.

Use:
- Official HTTP APIs.
- Documented JSON feeds.
- Authorized public metadata sources.
- User-configured permitted feeds.

Use actual published API contracts rather than imaginary endpoints.

## Network implementation

Configure:

- Request and connection timeouts.
- Retry policies.
- Bounded response sizes.
- Cancellation support.
- Structured logging.
- HTTPS enforcement.
- Rate-limit handling.
- JSON serialization.
- Host validation.
- Secure credential handling.

Never put secret provider credentials into committed source code.

## Metadata providers

Create extensible adapters for suitable providers such as:

- TMDB for film and television metadata.
- AniList for anime metadata.
- IGDB for game metadata when configured through an authorized backend integration.
- Additional documented providers where relevant.

Support provider attribution and each provider's applicable usage rules.

## Aggregation

Search multiple providers concurrently with a configurable maximum concurrency.

Do not wait indefinitely for one provider.

One provider failing must not prevent results from other providers appearing.

Track the origin of every result.

### Acceptance criteria

- Providers are independently configurable.
- One provider can fail while others continue.
- Provider results retain their source attribution.
- The same provider result can be refreshed without duplication.
- Credentials and rate limits are handled correctly.

---

# PHASE 3 — DISCOVERY, SEARCH AND FILTERING

Build a fully operational discovery experience.

## Screens

Implement:

- Home.
- Discovery.
- Search.
- Search results.
- Category browse.
- Trending/featured sections where provider data supports them.
- Recent additions based on local synchronization history.
- Media detail navigation.

## Search behavior

Support:

- Debounced search.
- Local database search.
- Remote multi-source search.
- Search suggestions.
- Search history.
- Category filtering.
- Year filtering.
- Language filtering.
- Provider filtering.
- Sorting.
- Empty and error states.
- Pagination.

Use Paging 3 with Flow.

Never hold one PagingSource instance outside its PagingSource factory.

## Discovery filters

```kotlin
data class DiscoveryFilter(
    val category: MediaCategory?,
    val year: Int?,
    val language: String?,
    val quality: VideoQuality?,
    val sourceIds: Set<String>,
    val sortOrder: SortOrder
)
```

Implement actual SQL-backed filtering.

Sort options:

- Relevance.
- Recently added.
- Release year.
- Alphabetical.
- Best available resolution.
- File size where applicable.
- Provider popularity where actually available.

Do not implement placeholder sorting that silently sorts by another field.

## Detail screen

Display:

- Poster.
- Backdrop.
- Title.
- Original title.
- Release year.
- Description.
- Genres.
- Runtime.
- Rating and rating provider.
- Cast and crew when available.
- Language.
- Seasons and episodes.
- Related media.
- Available releases.
- Source information.

Show an explicit loading, unavailable or error state when data is missing.

---

# PHASE 4 — MEDIA IDENTITY AND CROSS-SOURCE DEDUPLICATION

This phase is critical. Implement it before trusting aggregated discovery results.

## Separate two types of identity

### A. Canonical media identity

Identifies the actual movie, series, anime or game.

Use this priority:

1. Verified external metadata ID.
2. Existing canonical media ID.
3. Normalized title plus category and year.
4. Known aliases and original titles.
5. Deterministic fuzzy matching.
6. Manual resolution if ambiguous.

### B. Release identity

Identifies a specific edition or release belonging to a media item.

A release must not be merged into another release merely because the titles match.

Consider:

- Canonical media ID.
- Season.
- Episode.
- Resolution.
- Video codec.
- Audio codec.
- Language.
- Subtitle information.
- File size.
- Release edition.
- Provider source identity.

Different resolutions must remain separate releases of the same media.

## Title normalization

Implement:

- Unicode normalization.
- Case normalization.
- Punctuation cleanup.
- Whitespace normalization.
- Common release-tag removal.
- Year extraction.
- Season and episode extraction.
- Known alias matching.
- Language-aware title preservation.

Do not destroy the original title.

Store both the original and normalized representations.

## Matching algorithm

Use a deterministic matching pipeline:

```text
Incoming item
      ↓
Verify provider ID
      ↓
Check external metadata IDs
      ↓
Search normalized exact candidates
      ↓
Find candidate media records
      ↓
Category compatibility
      ↓
Year and alias comparison
      ↓
Title similarity score
      ↓
Season/episode compatibility
      ↓
Confidence and ambiguity evaluation
      ↓
Automatic match or manual review
```

A candidate score must account for:

- Title similarity.
- Category compatibility.
- Year similarity.
- External identifiers.
- Original titles and aliases.
- Season number.
- Episode number.
- Language when meaningful.

Category and incompatible season/episode information should act as hard rejection conditions.

## Confidence policy

Use three outcomes:

- High confidence: eligible for automatic linking.
- Medium confidence: manual review.
- Low confidence: create a separate record.

Use a margin between the best and second-best candidates. Never automatically merge two records when several candidates are nearly equally plausible.

Treat numeric thresholds as configurable values and validate them against tests.

## Safe merging

Implement transactional merge functionality:

1. Identify canonical record.
2. Validate all references.
3. Reassign releases.
4. Reassign seasons and episodes only when compatible.
5. Reconcile library entries.
6. Reconcile playback history.
7. Move aliases and external IDs.
8. Resolve uniqueness conflicts.
9. Preserve source provenance.
10. Record a merge audit event.
11. Commit transaction.

Never silently discard user watch history or favorites.

## Manual conflict resolution

Create a review screen for ambiguous matches.

Allow the user to:

- Confirm a match.
- Keep separate records.
- Select another canonical record.
- Inspect conflicting identifiers and metadata.

### Required tests

- Same-title films from different years.
- Remakes.
- Different categories with identical titles.
- Different episodes.
- Different seasons.
- 1080p and 4K versions.
- Identical source records.
- Same media from different providers.
- Ambiguous titles.
- Missing external IDs.

---

# PHASE 5 — RELEASE INTELLIGENCE AND TECHNICAL METADATA

Build a structured release information system.

## Metadata fields

Support relevant fields such as:

```text
Resolution
Width
Height
VideoCodec
AudioCodec
AudioChannels
HDRFormat
ContainerFormat
FileSize
Duration
Language
SubtitleLanguages
ReleaseEdition
SeasonNumber
EpisodeNumber
SourceProvider
Availability
FirstSeen
LastSeen
PublishedAt
```

Use optional fields where providers do not supply information.

Do not invent unknown metadata.

## Technical parsing

Implement testable parsers for recognizable release-title attributes:

- 480p.
- 720p.
- 1080p.
- 1440p.
- 2160p.
- HDR variants.
- H.264.
- H.265/HEVC.
- AV1.
- AAC.
- AC3.
- EAC3.
- DTS.
- FLAC.
- WEB.
- Blu-ray.
- Other recognized container and edition labels.

Parsing must be tolerant of inconsistent input.

Provider-supplied structured metadata takes priority over text inference.

Keep inferred information marked as inferred.

## Release comparison

Create a release comparison feature.

Show:

- Resolution.
- Codec.
- Language.
- Subtitles.
- Size.
- Format.
- Provider.
- Availability.
- Metadata confidence.

Do not rank content based on fabricated numbers.

Use quality sorting that operates on actual stored release values.

For provider-reported availability statistics, retain observation timestamps and their provenance.

---

# PHASE 6 — METADATA ENRICHMENT

Build a separate metadata enrichment pipeline.

## Responsibilities

- Match media against metadata providers.
- Fetch missing descriptions.
- Fetch posters and backdrops.
- Fetch ratings with provider attribution.
- Fetch genres.
- Fetch cast and crew.
- Fetch runtime and release dates.
- Fetch seasons.
- Fetch episodes.
- Fetch alternate titles.
- Fetch localized metadata where available.

## Matching strategy

External metadata matching must use:

1. Existing validated external IDs.
2. Exact normalized title.
3. Release year.
4. Original title.
5. Aliases.
6. Category.
7. Additional provider metadata.

Do not automatically accept ambiguous matches.

## Enrichment workflow

```text
Canonical media
      ↓
Check existing metadata
      ↓
Identify missing fields
      ↓
Query compatible provider
      ↓
Validate candidate
      ↓
Calculate confidence
      ↓
Accept / review / reject
      ↓
Merge metadata field by field
      ↓
Persist provider attribution
```

Implement field-level provenance.

A new provider result must not overwrite higher-confidence metadata indiscriminately.

## Caching

Implement:

- Cache expiration.
- Conditional refresh where supported.
- Image cache policies.
- Rate-limit-aware enrichment.
- Retry behavior.
- Offline metadata access.

Never repeatedly fetch metadata that is already fresh.

---

# PHASE 7 — PERSONAL LIBRARY

Build a proper user-controlled library independent from catalog search.

## Library features

- Favorites.
- Watchlist.
- Watched.
- Currently watching.
- Completed.
- Paused.
- Planned.
- Custom collections.
- Ratings.
- Notes.
- Recently viewed.
- Playback history.
- Episode progress.
- Resume watching.
- Manual progress updates.

## Important behavior

Users must be able to save media even when a provider is temporarily unavailable.

Saving a media record must not depend on an active network connection.

Track progress independently per episode.

Prevent duplicate library entries.

## Collections

Support:

- Create.
- Rename.
- Delete.
- Add media.
- Remove media.
- Reorder.
- Collection artwork where available.

## Backup and restore

Implement user-controlled export/import.

Use a versioned export schema.

Validate imported data before applying it.

Do not silently overwrite existing library records.

Provide a conflict-resolution strategy.

Clearly explain whether exported data contains personal notes or playback history.

---

# PHASE 8 — SOURCE MANAGEMENT AND SYNCHRONIZATION

Build a complete source-management center.

## Source management screen

Display:

- Source name.
- Provider type.
- Enabled/disabled state.
- Configuration status.
- Last successful sync.
- Next scheduled sync.
- Health status.
- Number of indexed records.
- Recent errors.

## Operations

- Enable source.
- Disable source.
- Configure source.
- Test connection.
- Trigger manual synchronization.
- Clear source cache safely.
- View sync history.
- Retry failed synchronization.
- Remove source configuration.

Removing a source must not automatically delete user-owned library records.

Preserve provenance for previously synchronized media.

## Synchronization architecture

Implement WorkManager with:

- Network constraints.
- Persistent scheduling.
- Retry and exponential backoff.
- Per-source state.
- Bounded concurrency.
- Cancellation handling.
- Duplicate-work prevention.
- Periodic synchronization.
- Manual synchronization.

## Cursor correctness

Use stable provider cursors or page tokens.

Update a cursor only after the fetched page has been validated and committed to the database.

Never advance past a page that failed persistence.

Implement safe recovery from interrupted synchronization.

## Rate limiting

Support per-provider request limits.

Do not retry permanent authentication or configuration errors indefinitely.

A failed source must not block independent providers.

---

# PHASE 9 — LOCAL PLAYBACK AND AUTHORIZED PROVIDER INTEGRATION

Build playback around AndroidX Media3.

## Local media

Use Android Storage Access Framework.

Support:

- User-selected files.
- User-selected folders where supported.
- Persistable URI permissions.
- Supported video formats.
- External subtitle files.
- Playback controls.
- Seek.
- Playback speed.
- Audio-track selection when available.
- Subtitle selection.
- Resume playback.
- Playback progress persistence.

Never scan restricted storage locations or request unnecessary permissions.

## Player architecture

Create:

- PlayerRepository.
- PlayerViewModel.
- PlaybackState.
- PlaybackProgressTracker.
- SubtitleRepository.
- Media3 integration layer.

Keep playback lifecycle tied to the appropriate Android lifecycle.

Release player resources correctly.

## External providers

Allow the user to open a media item through an authorized external provider or Android intent.

Validate URI schemes and destinations.

Use allowlisted provider destinations.

Clearly distinguish:

- Local file available.
- Authorized external provider available.
- Catalog metadata available.
- Playback unavailable.

Do not treat a metadata listing as a playable file.

Do not implement unauthorized stream resolution or download extraction.

---

# PHASE 10 — COMPLETE PREMIUM UI/UX

This is a full product UI implementation, not a wireframe.

Use Jetpack Compose and Material 3.

## Design direction

Create a premium media application with:

- Dark and light themes.
- System theme support.
- Dynamic color where appropriate.
- Consistent design tokens.
- Rounded surfaces.
- Subtle visual depth.
- Clean typography.
- Smooth transitions.
- Adaptive layouts.
- Excellent touch targets.
- Accessibility support.
- Low visual clutter.

Avoid:

- Excessive cards.
- Excessive borders.
- Excessive shadows.
- Inconsistent hardcoded colors.
- Duplicate information.
- Tiny icons.
- Unnecessary text.
- Fake loading animations.
- Fake live indicators.
- Hardcoded sample metadata.
- Confusing navigation.

## Main navigation

Implement a logical bottom navigation:

1. Home.
2. Discover.
3. Library.
4. History.
5. Settings.

Use a floating action or contextual actions only when they add real value.

Support tablets and larger screens using adaptive navigation.

## Required screens

### Home
- Continue watching.
- Recently added.
- Watchlist previews.
- Featured categories.
- Recently viewed.

Only show sections with meaningful data.

### Discovery
- Search.
- Category selection.
- Filters.
- Sort.
- Source selection.
- Paginated results.

### Media details
- Artwork.
- Title and description.
- Metadata.
- Genres.
- Seasons.
- Episodes.
- Available releases.
- Provider information.
- Library actions.

### Release comparison
- Technical specification comparison.
- Quality filtering.
- Format details.
- Provider attribution.

### Library
- Watchlist.
- Favorites.
- Watching.
- Completed.
- Custom collections.

### Player
- Media3 controls.
- Subtitle controls.
- Playback progress.
- Resume behavior.

### Source manager
- Source configuration.
- Sync controls.
- Health.
- Error history.

### Settings
- Theme.
- Appearance.
- Cache.
- Network.
- Synchronization.
- Privacy.
- Backup and restore.
- Diagnostics.

## Interaction requirements

- Every button must perform its actual function.
- Every input must validate its value.
- Loading indicators must represent real operations.
- Error messages must be actionable.
- Empty states must explain what the user can do.
- Confirm destructive actions.
- Use appropriate back navigation.
- Preserve state across configuration changes where appropriate.
- Use animations selectively and maintain smooth scrolling.

Create reusable components instead of repeating UI logic.

---

# PHASE 11 — TESTING, SECURITY, PERFORMANCE AND RELEASE

Do not consider the application complete until this phase has been executed.

## Unit tests

Test:

- Title normalization.
- Release parsing.
- Identity matching.
- Fuzzy matching.
- Ambiguity detection.
- Metadata enrichment.
- Sorting.
- Filtering.
- Library operations.
- Playback progress.
- Sync state transitions.

## Database tests

Test:

- Insert.
- Update.
- Delete.
- Foreign keys.
- Transactions.
- Migrations.
- Unique constraints.
- Paging.
- FTS search.
- Merge conflict handling.

## Network tests

Test:

- Valid responses.
- Invalid JSON.
- HTTP failures.
- Timeouts.
- Offline conditions.
- Rate limiting.
- Authentication failures.
- Cancellation.
- Partial provider failures.

## UI tests

Test:

- Navigation.
- Search.
- Filters.
- Details.
- Library actions.
- Season selection.
- Episode progress.
- Player controls.
- Source configuration.
- Error and empty states.

## Security

Implement:

- HTTPS enforcement.
- Safe URI validation.
- WebView avoidance unless genuinely needed.
- Secure credential handling.
- Android Keystore-backed encryption for sensitive local configuration when appropriate.
- No credentials in logs.
- No sensitive data in crash reports.
- Least-privilege storage access.
- Safe imported backup validation.
- Input validation.
- Defensive network parsing.
- Provider allowlisting.

Do not assume that hiding a button provides security.

## Performance

Optimize for modest Android devices.

- Use Paging 3.
- Avoid loading complete catalogs into memory.
- Use database indexes.
- Avoid unnecessary recomposition.
- Use stable keys in Compose lists.
- Cache images.
- Avoid decoding large images at original resolution.
- Avoid blocking the main thread.
- Use bounded concurrency.
- Limit background synchronization.
- Cancel obsolete search requests.
- Avoid unnecessary database queries.
- Avoid retaining Activity or Context references.

The application must remain usable without requiring a continuously running background process.

## Accessibility

Verify:

- Content descriptions.
- Touch target sizes.
- Contrast.
- Font scaling.
- Screen reader labels.
- Keyboard and focus navigation where appropriate.

---

# 5. IMPORTANT CROSS-PHASE INTEGRATION RULES

Do not implement these phases as isolated features.

The following workflows must work end to end.

## Workflow A: Search and catalog ingestion

```text
User searches
     ↓
SearchViewModel
     ↓
SearchRepository
     ↓
Multiple source adapters
     ↓
DTO validation and normalization
     ↓
Identity resolution
     ↓
Database ingestion
     ↓
Paging query
     ↓
Discovery UI
```

## Workflow B: Media detail and metadata enrichment

```text
Select media
     ↓
Load canonical record
     ↓
Check metadata completeness
     ↓
Enrichment providers
     ↓
Identity validation
     ↓
Transactional metadata update
     ↓
Refresh detail screen
```

## Workflow C: Release intelligence

```text
Release records
     ↓
Parse technical attributes
     ↓
Validate metadata
     ↓
Associate with canonical media
     ↓
Calculate display properties
     ↓
Filter and sort
     ↓
Release comparison UI
```

## Workflow D: Personal library

```text
Media details
     ↓
Add to watchlist
     ↓
Persist in Room
     ↓
Update library state
     ↓
Display in Library
     ↓
Track playback and episode progress
```

## Workflow E: Background synchronization

```text
WorkManager
     ↓
Load enabled sources
     ↓
Check network and provider constraints
     ↓
Fetch persisted cursor
     ↓
Fetch provider page
     ↓
Validate records
     ↓
Transactional ingestion
     ↓
Persist next cursor
     ↓
Update sync health
```

## Workflow F: Local playback

```text
User selects local media
     ↓
Validate persisted URI access
     ↓
Create Media3 item
     ↓
Start playback
     ↓
Track position
     ↓
Persist progress
     ↓
Show resume state in Home and Library
```

---

# 6. GLOBAL QUALITY REQUIREMENTS

Apply these rules to every feature.

### Code quality

- Strong Kotlin typing.
- No unnecessary `Any` or unsafe casts.
- No `!!`.
- No duplicated business logic.
- No monolithic ViewModels.
- No DAO access from composables.
- No hardcoded fake API data.
- No empty click handlers.
- No placeholder implementations presented as complete.
- No unnecessary dependencies.
- No suppressed compiler warnings without justification.

### State management

Use immutable state models.

Handle:

- Initial.
- Loading.
- Success.
- Empty.
- Error.
- Refreshing.
- Offline.

Avoid contradictory UI states.

### Error handling

Preserve meaningful errors.

Do not swallow exceptions.

Rethrow coroutine cancellation exceptions where catching broad exceptions.

Do not show sensitive technical exception details to the user.

### Design system

Centralize:

- Colors.
- Typography.
- Spacing.
- Shapes.
- Elevations.
- Component dimensions.
- Animation specifications.

Use the design system in every screen.

### Documentation

Document:

- Architecture.
- Database relationships.
- Provider integration.
- Identity resolution.
- Source configuration.
- Sync behavior.
- Playback architecture.
- Build instructions.
- Known limitations.

---

# 7. REQUIRED TEST SCENARIOS

At minimum, implement these end-to-end scenarios:

1. Search across multiple sources.
2. One source fails while other sources return valid results.
3. Duplicate media from multiple sources is consolidated.
4. Different films with identical names remain separate.
5. Different seasons and episodes remain separate.
6. Different resolutions remain separately selectable.
7. Metadata enrichment fills missing information.
8. Ambiguous metadata matches require review.
9. User adds media to favorites.
10. User adds media to a collection.
11. User marks an episode as watched.
12. User resumes playback from saved progress.
13. Local media opens through a permitted URI.
14. A sync interruption safely resumes from the last committed cursor.
15. Offline mode displays cached catalog and library data.
16. A database migration preserves existing records.
17. Invalid source configuration displays an error.
18. Invalid external URIs cannot be opened.
19. Empty database states render correctly.
20. Repeated synchronization does not create duplicate records.

---

# 8. BUILD AND VERIFICATION

After completing all phases:

1. Sync Gradle.
2. Resolve compilation errors.
3. Run unit tests.
4. Run available database tests.
5. Run lint.
6. Run static analysis already configured in the repository.
7. Build the debug APK.
8. Check application startup and navigation where an Android runtime is available.
9. Inspect logs for crashes and major warnings.
10. Verify that no feature is disconnected from its underlying data.

Use the commands appropriate for the repository, such as:

```bash
./gradlew test
./gradlew lint
./gradlew assembleDebug
```

On Windows, use:

```powershell
.\gradlew.bat test
.\gradlew.bat lint
.\gradlew.bat assembleDebug
```

Do not require an emulator if one is unavailable. Run all verification possible through local unit tests and static checks, and clearly identify runtime tests that still require a device.

Prefer incremental compilation and avoid unnecessary concurrent builds on resource-constrained development machines.

---

# 9. DEFINITION OF DONE

The project is complete only when:

- All 11 phases have been addressed.
- Existing incomplete architecture has been repaired.
- Database and relationships are reliable.
- Multiple source adapters can be integrated independently.
- Search works against available configured sources.
- Ingestion and deduplication work.
- Media and release identities remain separate.
- Metadata enrichment is connected.
- Technical metadata and release sorting work.
- The personal library is fully functional.
- Synchronization is reliable and recoverable.
- Local playback works for supported user-owned files.
- Provider destinations are validated.
- All major screens are connected.
- No major buttons are decorative or inert.
- Offline behavior works.
- Tests pass where supported.
- Debug build succeeds.
- Known external blockers are documented.

---

# 10. FINAL IMPLEMENTATION REPORT

At the end, provide a report with:

### A. Implementation summary
List all completed phases and features.

### B. Architecture
Explain the final package structure and module responsibilities.

### C. Database
List entities, relationships, indexes and migrations.

### D. Source integrations
List actual implemented providers, configuration requirements and unavailable integrations.

### E. Identity and deduplication
Explain the implemented matching algorithm, confidence rules and manual review process.

### F. UI
List all implemented screens and their functional workflows.

### G. Playback
Explain supported local formats, URI permissions and resume behavior.

### H. Testing
Report exactly which commands were executed and their results.

### I. Remaining issues
List any incomplete work, external credentials, provider limitations or device-only tests.

### J. Build artifact
Provide the actual generated debug APK path if the build succeeded.

Do not report success for steps that were not executed.

**FINAL INSTRUCTION: Start with the existing repository, audit it, fix its foundations and implement every phase from 1 through 11 in this same continuous execution. Do not stop after architecture, planning, scaffolding, UI mockups or partial feature completion. Prioritize a genuinely integrated, reliable application over superficial feature count.**


There are four particularly important architectural decisions:
Concern	Required design
Duplicate media	Canonical media identity is separate from individual release identity.
Cross-source ingestion	Stable provider IDs, transactions and idempotent ingestion.
Metadata quality	Confidence-based matching, provenance and manual conflict resolution.
Playback	Android Media3 for local files and validated authorized provider destinations.

One important implementation detail: do not let the agent automatically merge records just because their titles match. A remake, an original film, an anime adaptation and a television series can all share similar names. Incorrect deduplication can corrupt the entire catalog.
Expected final result
Application completion checklist
Implementation tracking

0/16 completed



Foundation
[ ] Architecture and dependency injection
[ ] Room database and migrations
[ ] Transactional ingestion

Discovery
[ ] Multi-provider search
[ ] Catalog normalization
[ ] Identity and deduplication
[ ] Release comparison
[ ] Metadata enrichment

Personal experience
[ ] Library and collections
[ ] Watch history and episode progress
[ ] Local Media3 playback
[ ] Offline support

Operations
[ ] Source management
[ ] Background sync and recovery
[ ] Security and performance
[ ] Testing and debug APK
You're right. The previous prompt described what the app should do, but it did not give you the actual implementation code or explain the complete data pipeline. An architecture without working adapters, parsers, repositories and playback is just an expensive diagram.

There is one important boundary: I can help integrate documented, authorized catalog APIs and feeds, organize metadata from media indexes, and implement local playback and authorized downloads. I can't provide code to harvest unauthorized torrent/magnet links from Nyaa or EXT.to, bypass their restrictions, or turn copyrighted listings into unauthorized streaming and download links.

The practical implementation below covers the application side: source access, data transformation, categorization, deduplication, UI data, local playback and authorized downloads. It also establishes exactly where a permitted provider adapter connects.

## **1. Understand the three different repositories**

Your app actually needs three separate kinds of access:

| Repository          | Purpose                                                         |
| ------------------- | --------------------------------------------------------------- |
| Source provider     | Fetch catalog records through an authorized API or feed.        |
| Local Room database | Store normalized media, releases, source IDs and user activity. |
| Your GitHub project | Hold the Android source code and build configuration.           |

For example, TMDB can provide movie and TV metadata, while AniList provides anime metadata. Both have documented APIs. TMDB supports Bearer-token authentication, and AniList uses GraphQL POST requests to `https://graphql.anilist.co`.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.themoviedb.org\&sz=32)

The Movie Database (TMDB)+2



**Do not combine metadata discovery with playback availability.** Finding a movie in a metadata API does not mean the API provides a video stream. That distinction needs to exist in your database and UI.

## **2. What the data pipeline should look like**

**Authorized source adapters**

TMDB · AniList · permitted JSON/RSS feeds · user media

**DTO parsing and validation**

JSON / GraphQL / permitted XML feeds

**Normalization and categorization**

Titles · year · category · images · identifiers

**Identity and deduplication**

External IDs · aliases · confidence · conflict review

**Room database**

Media · releases · seasons · episodes · library

**Jetpack Compose application**

Search · details · release comparison · library · playback

The crucial data distinction is:

- **Media:** What is this title?
- **Release:** What particular edition or file is described?
- **Source item:** Which provider supplied this record?
- **Playback source:** What authorized file or stream can actually be played?

These should never be one database object.

## **3. Add the actual source integration code**

Use your existing package name instead of `com.example.mediacatalog` in these examples.

### **Required dependencies**

Add compatible versions through your existing `libs.versions.toml`. Keep the Media3 modules on the same version.

```
dependencies {
    implementation("io.ktor:ktor-client-android:<version>")
    implementation("io.ktor:ktor-client-content-negotiation:<version>")
    implementation("io.ktor:ktor-serialization-kotlinx-json:<version>")

    implementation("androidx.media3:media3-exoplayer:<version>")
    implementation("androidx.media3:media3-ui:<version>")
    implementation("androidx.media3:media3-exoplayer-hls:<version>")
    implementation("androidx.media3:media3-exoplayer-dash:<version>")

    implementation("androidx.activity:activity-compose:<version>")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:<version>")
}
```

### **File:&#x20;**`domain/model/Media.kt`

```
package com.example.mediacatalog.domain.model

enum class MediaCategory {
    MOVIE,
    SERIES,
    ANIME,
    GAME,
    DOCUMENTARY,
    OTHER
}

data class CatalogMedia(
    val id: String,
    val title: String,
    val originalTitle: String?,
    val category: MediaCategory,
    val year: Int?,
    val overview: String?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val rating: Double?,
    val ratingProvider: String?,
    val genres: List<String>,
    val externalIds: Map<String, String>,
    val detailPageUrl: String? = null
)

data class CatalogSearchRequest(
    val query: String,
    val page: Int = 1,
    val category: MediaCategory? = null
)

data class SourceFailure(
    val sourceId: String,
    val message: String
)

data class AggregatedSearchResult(
    val media: List<CatalogMedia>,
    val failures: List<SourceFailure>
)
```

### **File:&#x20;**`data/source/CatalogSource.kt`

Every provider implements this contract. This is the key to adding sources without rewriting your application.

```
package com.example.mediacatalog.data.source

import com.example.mediacatalog.domain.model.CatalogMedia
import com.example.mediacatalog.domain.model.CatalogSearchRequest

interface CatalogSource {
    val sourceId: String

    suspend fun search(
        request: CatalogSearchRequest
    ): List<CatalogMedia>
}
```

### **File:&#x20;**`core/network/NetworkClient.kt`

```
package com.example.mediacatalog.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

object NetworkClient {

    fun create(): HttpClient {
        return HttpClient(Android) {
            expectSuccess = true

            install(ContentNegotiation) {
                json(
                    Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                        explicitNulls = false
                    }
                )
            }

            engine {
                connectTimeout = 15_000
                socketTimeout = 20_000
            }
        }
    }
}
```

### **File:&#x20;**`data/source/TmdbCatalogSource.kt`

This is a real metadata adapter, not a mock. It searches movie and TV records using TMDB's documented API.

```
package com.example.mediacatalog.data.source

import com.example.mediacatalog.domain.model.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class MovieResponse(
    val results: List<MovieDto> = emptyList()
)

@Serializable
private data class MovieDto(
    val id: Long,
    val title: String? = null,
    @SerialName("original_title")
    val originalTitle: String? = null,
    @SerialName("release_date")
    val releaseDate: String? = null,
    val overview: String? = null,
    @SerialName("poster_path")
    val posterPath: String? = null,
    @SerialName("backdrop_path")
    val backdropPath: String? = null,
    @SerialName("vote_average")
    val voteAverage: Double? = null
)

@Serializable
private data class TvResponse(
    val results: List<TvDto> = emptyList()
)

@Serializable
private data class TvDto(
    val id: Long,
    val name: String? = null,
    @SerialName("original_name")
    val originalName: String? = null,
    @SerialName("first_air_date")
    val firstAirDate: String? = null,
    val overview: String? = null,
    @SerialName("poster_path")
    val posterPath: String? = null,
    @SerialName("backdrop_path")
    val backdropPath: String? = null,
    @SerialName("vote_average")
    val voteAverage: Double? = null
)

class TmdbCatalogSource(
    private val client: HttpClient,
    private val bearerToken: String
) : CatalogSource {

    override val sourceId = "tmdb"

    private val baseUrl = "https://api.themoviedb.org/3"
    private val imageBaseUrl = "https://image.tmdb.org/t/p/w500"

    override suspend fun search(
        request: CatalogSearchRequest
    ): List<CatalogMedia> {

        val results = mutableListOf<CatalogMedia>()

        if (
            request.category == null ||
            request.category == MediaCategory.MOVIE
        ) {
            val response = client.get("$baseUrl/search/movie") {
                header(
                    "Authorization",
                    "Bearer $bearerToken"
                )
                parameter("query", request.query)
                parameter("page", request.page)
                parameter("include_adult", false)
            }.body<MovieResponse>()

            results += response.results.mapNotNull(::mapMovie)
        }

        if (
            request.category == null ||
            request.category == MediaCategory.SERIES
        ) {
            val response = client.get("$baseUrl/search/tv") {
                header(
                    "Authorization",
                    "Bearer $bearerToken"
                )
                parameter("query", request.query)
                parameter("page", request.page)
            }.body<TvResponse>()

            results += response.results.mapNotNull(::mapTv)
        }

        return results
    }

    private fun mapMovie(dto: MovieDto): CatalogMedia? {
        val title = dto.title ?: return null

        return CatalogMedia(
            id = "tmdb_movie_${dto.id}",
            title = title,
            originalTitle = dto.originalTitle,
            category = MediaCategory.MOVIE,
            year = dto.releaseDate
                ?.take(4)
                ?.toIntOrNull(),
            overview = dto.overview,
            posterUrl = dto.posterPath?.let {
                "$imageBaseUrl$it"
            },
            backdropUrl = dto.backdropPath?.let {
                "$imageBaseUrl$it"
            },
            rating = dto.voteAverage,
            ratingProvider = "TMDB",
            genres = emptyList(),
            externalIds = mapOf(
                "tmdb_movie" to dto.id.toString()
            )
        )
    }

    private fun mapTv(dto: TvDto): CatalogMedia? {
        val title = dto.name ?: return null

        return CatalogMedia(
            id = "tmdb_tv_${dto.id}",
            title = title,
            originalTitle = dto.originalName,
            category = MediaCategory.SERIES,
            year = dto.firstAirDate
                ?.take(4)
                ?.toIntOrNull(),
            overview = dto.overview,
            posterUrl = dto.posterPath?.let {
                "$imageBaseUrl$it"
            },
            backdropUrl = dto.backdropPath?.let {
                "$imageBaseUrl$it"
            },
            rating = dto.voteAverage,
            ratingProvider = "TMDB",
            genres = emptyList(),
            externalIds = mapOf(
                "tmdb_tv" to dto.id.toString()
            )
        )
    }
}
```

The image path shown here is a simple default. For production, fetch TMDB's image configuration and select a supported image size rather than assuming `w500` is always appropriate.

Never hardcode your production API token into a distributed APK. Put credentials behind a backend you control or another secure provider-approved arrangement. TMDB documents its Bearer-token authentication and developer registration process.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.themoviedb.org\&sz=32)

The Movie Database (TMDB)+1



### **File:&#x20;**`data/source/AniListCatalogSource.kt`

AniList is an independent anime metadata source. Its documented API uses GraphQL POST requests.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://docs.anilist.co\&sz=32)

AniList API Docs+1



```
package com.example.mediacatalog.data.source

import com.example.mediacatalog.domain.model.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.client.request.setBody
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class AniListRequest(
    val query: String,
    val variables: AniListVariables
)

@Serializable
private data class AniListVariables(
    val search: String,
    val page: Int
)

@Serializable
private data class AniListResponse(
    val data: AniListData? = null
)

@Serializable
private data class AniListData(
    @SerialName("Page")
    val page: AniListPage? = null
)

@Serializable
private data class AniListPage(
    val media: List<AniListMedia> = emptyList()
)

@Serializable
private data class AniListMedia(
    val id: Int,
    val idMal: Int? = null,
    val title: AniListTitle? = null,
    val seasonYear: Int? = null,
    val description: String? = null,
    val coverImage: AniListCover? = null,
    val bannerImage: String? = null,
    val averageScore: Double? = null,
    val genres: List<String> = emptyList()
)

@Serializable
private data class AniListTitle(
    val english: String? = null,
    val romaji: String? = null,
    val native: String? = null
)

@Serializable
private data class AniListCover(
    val extraLarge: String? = null,
    val large: String? = null
)

class AniListCatalogSource(
    private val client: HttpClient
) : CatalogSource {

    override val sourceId = "anilist"

    private val query = """
        query (${'$'}search: String!, ${'$'}page: Int!) {
          Page(page: ${'$'}page, perPage: 20) {
            media(
              search: ${'$'}search,
              type: ANIME,
              sort: SEARCH_MATCH
            ) {
              id
              idMal
              title {
                english
                romaji
                native
              }
              seasonYear
              description(asHtml: false)
              coverImage {
                extraLarge
                large
              }
              bannerImage
              averageScore
              genres
            }
          }
        }
    """.trimIndent()

    override suspend fun search(
        request: CatalogSearchRequest
    ): List<CatalogMedia> {

        if (
            request.category != null &&
            request.category != MediaCategory.ANIME
        ) {
            return emptyList()
        }

        val response = client.post(
            "https://graphql.anilist.co"
        ) {
            contentType(ContentType.Application.Json)

            setBody(
                AniListRequest(
                    query = query,
                    variables = AniListVariables(
                        search = request.query,
                        page = request.page
                    )
                )
            )
        }.body<AniListResponse>()

        return response.data
            ?.page
            ?.media
            .orEmpty()
            .mapNotNull(::mapMedia)
    }

    private fun mapMedia(
        item: AniListMedia
    ): CatalogMedia? {

        val title = item.title?.english
            ?: item.title?.romaji
            ?: item.title?.native
            ?: return null

        val externalIds = buildMap {
            put("anilist", item.id.toString())
            item.idMal?.let {
                put("mal", it.toString())
            }
        }

        return CatalogMedia(
            id = "anilist_${item.id}",
            title = title,
            originalTitle = item.title?.native,
            category = MediaCategory.ANIME,
            year = item.seasonYear,
            overview = item.description,
            posterUrl = item.coverImage?.extraLarge
                ?: item.coverImage?.large,
            backdropUrl = item.bannerImage,
            rating = item.averageScore?.div(10.0),
            ratingProvider = "AniList",
            genres = item.genres,
            externalIds = externalIds
        )
    }
}
```

Notice that an AniList search match is a candidate, not an unquestionable identity. The API documentation explicitly warns that titles are not unique. Your app must retain external IDs and handle ambiguous matches.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://docs.anilist.co\&sz=32)

AniList API Docs



## **4. Combine providers without letting one failure break everything**

### **File:&#x20;**`data/repository/CatalogSearchRepository.kt`

```
package com.example.mediacatalog.data.repository

import com.example.mediacatalog.data.source.CatalogSource
import com.example.mediacatalog.domain.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

class CatalogSearchRepository(
    private val sources: List<CatalogSource>
) {

    suspend fun search(
        request: CatalogSearchRequest
    ): AggregatedSearchResult = coroutineScope {

        val responses = sources.map { source ->
            async {
                try {
                    source.search(request) to null
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    emptyList<CatalogMedia>() to
                        SourceFailure(
                            sourceId = source.sourceId,
                            message = "Provider temporarily unavailable"
                        )
                }
            }
        }.awaitAll()

        AggregatedSearchResult(
            media = responses.flatMap { it.first },
            failures = responses.mapNotNull { it.second }
        )
    }
}
```

Register both adapters through dependency injection, then inject `CatalogSearchRepository` into the search use case. A failed TMDB request should not erase successful AniList results, and vice versa.

## **5. How to categorize, transform and display records**

Use category information from the provider's actual record type, not guesses based on a title.

| Provider record         | App category | Useful fields                                                 |
| ----------------------- | ------------ | ------------------------------------------------------------- |
| TMDB movie              | Movie        | Title, release year, poster, overview, rating                 |
| TMDB TV                 | Series       | Title, first-air year, overview, seasons from detail endpoint |
| AniList anime           | Anime        | Titles, year, genres, cover, episodes where available         |
| Authorized game catalog | Game         | Title, platform, release date, artwork                        |
| User-selected video     | Local video  | Filename, duration, size, detected tracks                     |

Documentaries and animation are better represented as genres or tags in many cases. A documentary can be a movie or a series, so do not make category classification contradict the underlying media type.

**Fetch in two stages:**

1. Search results: fetch the minimum fields required to build useful result cards.
2. Details: fetch extended metadata only after the user opens a result or saves it.

For metadata, show title, year, category, artwork, synopsis, genres and provider-attributed rating. For release information, show separately available technical details such as resolution, codec, language, subtitles, file size and provider. Only display fields that the source actually supplies or that a clearly marked parser has inferred.

## **6. Make deduplication safe before saving records**

### **File:&#x20;**`domain/util/TitleNormalizer.kt`

```
package com.example.mediacatalog.domain.util

import java.text.Normalizer
import java.util.Locale

object TitleNormalizer {

    private val punctuation = Regex("[^\\p{L}\\p{N}\\s]")
    private val whitespace = Regex("\\s+")

    fun normalize(value: String): String {
        return Normalizer.normalize(
            value,
            Normalizer.Form.NFKC
        )
            .lowercase(Locale.ROOT)
            .replace(punctuation, " ")
            .replace(whitespace, " ")
            .trim()
    }
}
```

### **Identity policy**

Use these rules when records arrive from different providers:

| Evidence                                 | Matching action                  |
| ---------------------------------------- | -------------------------------- |
| Same verified external ID                | Link to the same canonical media |
| Same provider and source-native ID       | Update that source item          |
| Same normalized title, category and year | Candidate for comparison         |
| Similar title but different year         | Keep separate unless validated   |
| Different seasons or episodes            | Keep separate episode records    |
| Same media, different resolution         | Same media, separate releases    |

Never use just a title as a unique database key.

Keep a source-item table with a unique constraint on `(sourceId, sourceItemId)`. This prevents repeated synchronization from inserting the same provider record twice while allowing several sources to reference the same canonical media.

The safe first version should automatically link verified external IDs and send uncertain title-based matches to a review workflow.

## **7. Build the actual result card**

### **File:&#x20;**`feature/discovery/MediaResultCard.kt`

```
package com.example.mediacatalog.feature.discovery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.maxLines
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.mediacatalog.domain.model.CatalogMedia

@Composable
fun MediaResultCard(
    media: CatalogMedia,
    onClick: (CatalogMedia) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick(media) },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor =
                MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AsyncImage(
                model = media.posterUrl,
                contentDescription = "${media.title} poster",
                modifier = Modifier
                    .width(92.dp)
                    .height(132.dp),
                contentScale = ContentScale.Crop
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = media.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2
                )

                Text(
                    text = buildString {
                        append(media.category.name.replace("_", " "))
                        media.year?.let {
                            append(" • ")
                            append(it)
                        }
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )

                media.overview?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                media.rating?.let {
                    Text(
                        text = "${"%.1f".format(it)} / 10 · ${media.ratingProvider}",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}
```

This gives you a real result component driven by source data rather than hardcoded sample cards.

Use Paging 3 for the actual discovery list and load details separately when a card is opened.

## **8. Local streaming and playback**

A media catalog and a video player are separate subsystems. The player should accept a validated local URI or a provider-authorized stream URI.

### **File:&#x20;**`feature/player/LocalMediaPicker.kt`

```
package com.example.mediacatalog.feature.player

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

@Composable
fun LocalMediaPicker(
    onSelected: (Uri) -> Unit
) {
    val context = LocalContext.current

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver
                    .takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                onSelected(uri)
            } catch (_: SecurityException) {
                // Report that persistent access was not granted.
            }
        }
    }

    Button(
        onClick = {
            picker.launch(arrayOf("video/*"))
        }
    ) {
        Text("Choose local video")
    }
}
```

This uses Android's Storage Access Framework instead of attempting to scan protected storage locations.

### **File:&#x20;**`feature/player/Media3Player.kt`

```
package com.example.mediacatalog.feature.player

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

@Composable
fun Media3Player(
    uri: Uri,
    modifier: Modifier = Modifier,
    onProgress: (positionMs: Long, durationMs: Long) -> Unit
) {
    val context = LocalContext.current

    val player = remember(uri) {
        ExoPlayer.Builder(context)
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(uri))
                prepare()
            }
    }

    DisposableEffect(player) {
        onDispose {
            player.release()
        }
    }

    LaunchedEffect(player) {
        while (true) {
            delay(5_000)

            if (player.isPlaying) {
                val duration = player.duration
                    .takeIf { it > 0L }
                    ?: 0L

                onProgress(
                    player.currentPosition,
                    duration
                )
            }
        }
    }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                useController = true
                this.player = player
            }
        },
        update = {
            it.player = player
        }
    )
}
```

For production, connect `onProgress` to a repository that saves playback progress periodically and when playback pauses or ends. Avoid writing to Room every second.

**Supported playback paths:**

| Input                                           | App behavior                            |
| ----------------------------------------------- | --------------------------------------- |
| User-selected MP4/MKV or another supported file | Play locally                            |
| Authorized MP4 URL                              | Play through Media3                     |
| Authorized HLS URL                              | Play with the Media3 HLS module         |
| Authorized DASH URL                             | Play with the Media3 DASH module        |
| External provider URL                           | Open through an approved Android intent |
| Catalog entry with no playback access           | Show metadata only                      |

The Media3 player does not magically convert a web page, HTML page, magnet URI or catalog entry into a video stream.

## **9. Authorized downloading**

A download button should only appear when a source supplies an actual authorized downloadable file URL. Do not show it simply because a catalog record exists.

### **File:&#x20;**`feature/download/AuthorizedDownloadManager.kt`

```
package com.example.mediacatalog.feature.download

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment

class AuthorizedDownloadManager(
    context: Context,
    private val allowedHosts: Set<String>
) {
    private val appContext = context.applicationContext

    fun enqueue(
        url: String,
        fileName: String
    ): Long {
        val uri = Uri.parse(url)
        val host = uri.host?.lowercase()

        require(uri.scheme == "https") {
            "Only HTTPS downloads are allowed"
        }

        require(host != null && host in allowedHosts) {
            "Download host is not approved"
        }

        val safeName = fileName
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .take(120)
            .ifBlank { "media-download" }

        val request = DownloadManager.Request(uri)
            .setTitle(safeName)
            .setDescription("Authorized media download")
            .setNotificationVisibility(
                DownloadManager.Request
                    .VISIBILITY_VISIBLE_NOTIFY_COMPLETED
            )
            .setDestinationInExternalFilesDir(
                appContext,
                Environment.DIRECTORY_MOVIES,
                safeName
            )
            .setAllowedOverRoaming(false)

        val manager = appContext.getSystemService(
            Context.DOWNLOAD_SERVICE
        ) as DownloadManager

        return manager.enqueue(request)
    }
}
```

Configure `allowedHosts` from trusted provider configuration, not from arbitrary URLs returned in search results. For providers that redirect to a CDN, validate the provider's documented CDN destinations too. Do not expose this method to unvalidated catalog records.

The app should retain the resulting download ID and observe its actual state instead of assuming that calling `enqueue()` means the download succeeded.

## **10. Connect the search screen to the repository**

### **File:&#x20;**`feature/discovery/DiscoveryViewModel.kt`

```
package com.example.mediacatalog.feature.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.mediacatalog.data.repository.CatalogSearchRepository
import com.example.mediacatalog.domain.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DiscoveryUiState(
    val query: String = "",
    val loading: Boolean = false,
    val results: List<CatalogMedia> = emptyList(),
    val failures: List<SourceFailure> = emptyList(),
    val error: String? = null
)

@HiltViewModel
class DiscoveryViewModel @Inject constructor(
    private val repository: CatalogSearchRepository
) : ViewModel() {

    private val _state = MutableStateFlow(DiscoveryUiState())
    val state = _state.asStateFlow()

    fun search(
        query: String,
        category: MediaCategory? = null
    ) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return

        viewModelScope.launch {
            _state.update {
                it.copy(
                    query = cleanQuery,
                    loading = true,
                    error = null
                )
            }

            try {
                val result = repository.search(
                    CatalogSearchRequest(
                        query = cleanQuery,
                        category = category
                    )
                )

                _state.update {
                    it.copy(
                        loading = false,
                        results = result.media,
                        failures = result.failures
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        error = "Search could not be completed"
                    )
                }
            }
        }
    }
}
```

The corresponding Compose screen should observe `state`, display `MediaResultCard` for each result and expose provider failures without discarding successful results.

## **11. Show seasons and episodes correctly**

Do not attempt to derive a season list from a poster or the result title.

When someone opens a series:

1. Fetch the series details from the metadata provider.
2. Read its actual season records.
3. Fetch the selected season's episode list.
4. Store season and episode IDs and numbering.
5. Associate playback progress with the canonical episode ID.

For TMDB, this means using its TV details and season-details endpoints, not the search response. For anime, use the season/episode fields the anime provider actually supplies. Some anime databases do not represent cours and seasons the same way as television databases.

A useful detail screen looks like this:

[Invasion: Season 1, Episode 10 - Trailers & Videos | Rotten Tomatoes](https://images.openai.com/static-rsc-4/YP3EJCmYbKOGdKGdxT07xvjvAtkKqYOhOIuKFBJYEz8hbzc-9xwiPqt79Qal5r9jvzaBn2Dzt89dVP8QdeSqJrzfJoBwLgS2Tf0sPNDmDXQ3-D6OvGo4zLea1EH50v6NPuDDQ__Y0_MniH3WZgy92qQN5hMUkMTQioV4wmoFgsI?purpose=inline)

**Series title**

Series · 2025 · Provider-attributed metadata

Description, genres, rating, release status and artwork.

**Seasons**

Season 1

Season 2

Season 3

**Episodes**

[Inside SyFy's 'The Ark' with creator Dean Devlin (exclusive) | Space](https://images.openai.com/static-rsc-4/LIfLwMZYwW-xSMppuMIdFNZDf3kt-aqlyTXmlZcMwnZearwVGgdm0vjVS5FfqYPtlF0j2f3B_u4Lee5npPxSyt9d9U5eVLuOTovRLKw2Skri8XFqkH1-syHYPypxsDcOAlYmFMiZPmNjh87GDVSjUHOu6YMlA1B_qE47qtpAQG0?purpose=inline)

**S01 · E01**

Episode title · Duration if available

[Watch The Orville | Full episodes | Disney+](https://images.openai.com/static-rsc-4/90C1mcvpLMr4NYcyDCV7JCrOw3h2rjCOI4jnHBw_cbjEWOcAbsBXTAeuh0pRD1c1nLeeD9d_Qw4Gy9e-ky3k1oETWdlTcPK0f7yG9JaYXu4T7UccIqX2aQPKXjb1SZZud3ODgV-IhVSqzP3RHLaZD1GBblIHV9U99gcWYsyVXGY?purpose=inline)

**S01 · E02**

Episode title · Duration if available

Illustrative layout only. Season and episode records must come from the connected metadata provider.

## **12. Complete the download-to-player workflow**

After a successful `DownloadManager` operation, query its real status and obtain the resulting local content URI. Do not try to play the original web page URL.

```
fun getDownloadedUri(
    context: Context,
    downloadId: Long
): Uri? {
    val manager = context.getSystemService(
        Context.DOWNLOAD_SERVICE
    ) as DownloadManager

    val cursor = manager.query(
        DownloadManager.Query().setFilterById(downloadId)
    ) ?: return null

    cursor.use {
        if (!it.moveToFirst()) return null

        val status = it.getInt(
            it.getColumnIndexOrThrow(
                DownloadManager.COLUMN_STATUS
            )
        )

        if (status != DownloadManager.STATUS_SUCCESSFUL) {
            return null
        }
    }

    return manager.getUriForDownloadedFile(downloadId)
}
```

Then pass that URI to `Media3Player`.

Persist:

- Download ID.
- Media ID.
- Download status.
- Local URI after successful completion.
- Downloaded file size where available.

That lets your Library distinguish a saved catalog entry from a locally downloaded file.

## **13. Repository access and actual integration**

There are two things I need to distinguish:

**Your code repository:** I do not currently have your Android project files or a repository URL in this conversation. I cannot safely patch your existing app, determine your actual package names or guarantee Gradle compatibility without seeing them.

To provide the real repository-level implementation, connect the relevant GitHub repository or upload a ZIP containing:

```
YourProject/
├── app/
├── gradle/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
└── gradle/libs.versions.toml
```

Exclude `local.properties`, signing keys, keystores, API secrets, `.gradle`, `.idea` and build outputs. Do not upload API credentials.

**Your media sources:** The adapter interface above is where permitted source integrations belong. Nyaa and EXT.to are not implemented as scraping or torrent-link extraction adapters here. A documented, authorized API/feed contract can be connected through that interface, but I won't provide code that extracts unauthorized download or streaming links.

## **14. What is implemented here versus what still needs integration**

| Component                                | Provided here           |
| ---------------------------------------- | ----------------------- |
| Source adapter contract                  | Code                    |
| Ktor network client                      | Code                    |
| TMDB movie/TV search                     | Code                    |
| AniList anime search                     | Code                    |
| DTO-to-domain transformation             | Code                    |
| Multi-provider repository                | Code                    |
| Title normalization                      | Code                    |
| Discovery result card                    | Code                    |
| Discovery ViewModel                      | Code                    |
| Local file selection                     | Code                    |
| Media3 playback                          | Code                    |
| Authorized direct download               | Code                    |
| Room persistence and migrations          | Needs integration       |
| Hilt registration and token provider     | Needs integration       |
| Full season/episode detail adapters      | Needs integration       |
| Release comparison and technical parsing | Needs integration       |
| Complete navigation and library screens  | Needs integration       |
| End-to-end tests and APK verification    | Needs repository access |

Useful official API references:

- [TMDB API documentation](https://developer.themoviedb.org/docs/getting-started?utm_source=chatgpt.com)
- [AniList GraphQL documentation](https://docs.anilist.co/guide/graphql/?utm_source=chatgpt.com)
- [Android Media3 ExoPlayer documentation](https://developer.android.com/media/media3/exoplayer?utm_source=chatgpt.com)
- [Android Storage Access Framework documentation](https://developer.android.com/training/data-storage/shared/documents-files?utm_source=chatgpt.com)

**The next engineering step is repository integration:** apply these files to your actual package structure, complete Room persistence, Hilt configuration, season/episode APIs, and connect playback progress to the library. Until the repository is available, claiming that the entire application has been coded or that an APK is ready would be fiction.

# **Phase 4: Media identity, deduplication and release matching**

The next implementation phase is the most important part of the catalog engine. Before combining results from multiple sources, the app must know whether two records represent the same movie, series or anime.

For example:

- `Interstellar (2014)` from two different catalogs should become one media record.
- `Interstellar (2014) 1080p` and `Interstellar (2014) 2160p` should remain two separate releases.
- A 1997 film and its 2024 remake must remain separate.
- Season 1 Episode 1 and Season 2 Episode 1 must never be merged.

We will implement this as two independent systems:

1. **Media identity resolver:** determines which canonical media item a source result belongs to.
2. **Release identity resolver:** determines whether a particular release is already known.

This phase uses deterministic Kotlin code, not an LLM. Fuzzy matching is useful, but letting a language model merge your database would be an expensive way to create a mess.

## **1. Add the domain files**

```
domain/
└── identity/
    ├── MediaIdentityModels.kt
    ├── TitleNormalizer.kt
    ├── TitleSimilarity.kt
    ├── MediaIdentityResolver.kt
    ├── ReleaseFingerprint.kt
    └── IdentityDecision.kt
```

### `MediaIdentityModels.kt`

```
package your.package.domain.identity

enum class MediaCategory {
    MOVIE,
    TV,
    ANIME,
    DOCUMENTARY,
    GAME,
    OTHER
}

data class ExternalMediaId(
    val provider: String,
    val value: String
)

data class EpisodeIdentity(
    val season: Int?,
    val episode: Int?
)

data class MediaIdentityInput(
    val sourceId: String,
    val sourceItemId: String,
    val originalTitle: String,
    val category: MediaCategory,
    val year: Int?,
    val originalLanguage: String?,
    val aliases: Set<String> = emptySet(),
    val externalIds: Set<ExternalMediaId> = emptySet(),
    val episode: EpisodeIdentity? = null
)

data class ExistingMediaCandidate(
    val mediaId: String,
    val title: String,
    val category: MediaCategory,
    val year: Int?,
    val originalLanguage: String?,
    val aliases: Set<String> = emptySet(),
    val externalIds: Set<ExternalMediaId> = emptySet(),
    val episode: EpisodeIdentity? = null
)

enum class IdentityConfidence {
    HIGH,
    MEDIUM,
    LOW
}

sealed interface IdentityDecision {
    data class Matched(
        val mediaId: String,
        val score: Double
    ) : IdentityDecision

    data class NeedsReview(
        val candidates: List<ScoredCandidate>
    ) : IdentityDecision

    data object CreateNew : IdentityDecision
}

data class ScoredCandidate(
    val mediaId: String,
    val score: Double,
    val confidence: IdentityConfidence
)
```

### `TitleNormalizer.kt`

Preserve the original title in the database. This normalizer creates a separate comparison value.

```
package your.package.domain.identity

import java.text.Normalizer
import java.util.Locale

object TitleNormalizer {

    private val releaseTags = Regex(
        """\b(480p|720p|1080p|2160p|4k|8k|hdr10?|bluray|blu-ray|web-dl|webrip|hdtv|x264|x265|hevc|av1|aac|dts|proper|repack)\b""",
        RegexOption.IGNORE_CASE
    )

    private val seasonEpisode = Regex(
        """\bS\d{1,2}E\d{1,3}\b|\b\d{1,2}x\d{1,3}\b""",
        RegexOption.IGNORE_CASE
    )

    fun normalize(value: String): String {
        return Normalizer.normalize(
            value,
            Normalizer.Form.NFKC
        )
            .lowercase(Locale.ROOT)
            .replace(releaseTags, " ")
            .replace(seasonEpisode, " ")
            .replace(Regex("""[\[\](){}._\-:+]"""), " ")
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun normalizeAliases(values: Set<String>): Set<String> {
        return values.map(::normalize)
            .filter(String::isNotBlank)
            .toSet()
    }
}
```

### `TitleSimilarity.kt`

This implementation combines token similarity and edit-distance similarity.

```
package your.package.domain.identity

import kotlin.math.max

object TitleSimilarity {

    fun score(first: String, second: String): Double {
        if (first.isBlank() || second.isBlank()) return 0.0
        if (first == second) return 1.0

        val tokenScore = tokenSimilarity(first, second)
        val editScore = editSimilarity(first, second)

        return (tokenScore * 0.65 + editScore * 0.35)
            .coerceIn(0.0, 1.0)
    }

    private fun tokenSimilarity(a: String, b: String): Double {
        val first = a.split(" ").filter(String::isNotBlank).toSet()
        val second = b.split(" ").filter(String::isNotBlank).toSet()

        if (first.isEmpty() || second.isEmpty()) return 0.0

        return first.intersect(second).size.toDouble() /
            first.union(second).size
    }

    private fun editSimilarity(a: String, b: String): Double {
        val distance = levenshtein(a, b)
        val maxLength = max(a.length, b.length)

        if (maxLength == 0) return 1.0

        return 1.0 - distance.toDouble() / maxLength
    }

    private fun levenshtein(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }

        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1

            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1

                current[j + 1] = minOf(
                    current[j] + 1,
                    previous[j + 1] + 1,
                    previous[j] + cost
                )
            }

            previous = current
        }

        return previous[b.length]
    }
}
```

## **2. Implement the identity resolver**

### `MediaIdentityResolver.kt`

The resolver follows this priority:

1. Match verified external identifiers.
2. Reject incompatible categories.
3. Reject incompatible episode identities.
4. Compare normalized titles and aliases.
5. Evaluate year and language.
6. Compare the best candidate against the second-best candidate.
7. Return a match, manual review or create-new decision.

```
package your.package.domain.identity

class MediaIdentityResolver(
    private val automaticMatchThreshold: Double = 0.92,
    private val reviewThreshold: Double = 0.72,
    private val minimumWinnerMargin: Double = 0.08
) {

    fun resolve(
        incoming: MediaIdentityInput,
        candidates: List<ExistingMediaCandidate>
    ): IdentityDecision {

        if (candidates.isEmpty()) {
            return IdentityDecision.CreateNew
        }

        val exactIdMatches = candidates.filter { candidate ->
            incoming.externalIds.any { incomingId ->
                candidate.externalIds.any { existingId ->
                    incomingId.provider.equals(
                        existingId.provider,
                        ignoreCase = true
                    ) && incomingId.value == existingId.value
                }
            }
        }

        if (exactIdMatches.size == 1) {
            return IdentityDecision.Matched(
                exactIdMatches.first().mediaId,
                1.0
            )
        }

        if (exactIdMatches.size > 1) {
            return IdentityDecision.NeedsReview(
                exactIdMatches.map {
                    ScoredCandidate(
                        it.mediaId,
                        1.0,
                        IdentityConfidence.HIGH
                    )
                }
            )
        }

        val scored = candidates.mapNotNull { candidate ->
            scoreCandidate(incoming, candidate)
        }.sortedByDescending { it.score }

        val best = scored.firstOrNull()
            ?: return IdentityDecision.CreateNew

        val second = scored.getOrNull(1)
        val margin = second?.let {
            best.score - it.score
        } ?: 1.0

        if (
            best.score >= automaticMatchThreshold &&
            margin >= minimumWinnerMargin
        ) {
            return IdentityDecision.Matched(
                best.mediaId,
                best.score
            )
        }

        if (best.score >= reviewThreshold) {
            return IdentityDecision.NeedsReview(
                scored.take(5)
            )
        }

        return IdentityDecision.CreateNew
    }

    private fun scoreCandidate(
        incoming: MediaIdentityInput,
        candidate: ExistingMediaCandidate
    ): ScoredCandidate? {

        if (incoming.category != candidate.category) {
            return null
        }

        if (!episodeCompatible(incoming.episode, candidate.episode)) {
            return null
        }

        val incomingTitle =
            TitleNormalizer.normalize(incoming.originalTitle)

        val candidateTitles = (
            candidate.aliases + candidate.title
        ).map(TitleNormalizer::normalize)
            .filter(String::isNotBlank)

        val incomingTitles = (
            incoming.aliases + incoming.originalTitle
        ).map(TitleNormalizer::normalize)
            .filter(String::isNotBlank)

        val titleScore = incomingTitles.maxOfOrNull { first ->
            candidateTitles.maxOfOrNull { second ->
                TitleSimilarity.score(first, second)
            } ?: 0.0
        } ?: TitleSimilarity.score(
            incomingTitle,
            TitleNormalizer.normalize(candidate.title)
        )

        if (titleScore < 0.65) return null

        val yearScore = when {
            incoming.year == null || candidate.year == null -> 0.5
            incoming.year == candidate.year -> 1.0
            kotlin.math.abs(incoming.year - candidate.year) == 1 -> 0.6
            else -> 0.0
        }

        val languageScore = when {
            incoming.originalLanguage == null ||
                candidate.originalLanguage == null -> 0.5

            incoming.originalLanguage.equals(
                candidate.originalLanguage,
                ignoreCase = true
            ) -> 1.0

            else -> 0.5
        }

        val score = (
            titleScore * 0.75 +
                yearScore * 0.20 +
                languageScore * 0.05
            ).coerceIn(0.0, 1.0)

        val confidence = when {
            score >= automaticMatchThreshold ->
                IdentityConfidence.HIGH

            score >= reviewThreshold ->
                IdentityConfidence.MEDIUM

            else -> IdentityConfidence.LOW
        }

        return ScoredCandidate(
            mediaId = candidate.mediaId,
            score = score,
            confidence = confidence
        )
    }

    private fun episodeCompatible(
        first: EpisodeIdentity?,
        second: EpisodeIdentity?
    ): Boolean {
        if (first == null || second == null) return true

        if (
            first.season != null &&
            second.season != null &&
            first.season != second.season
        ) return false

        if (
            first.episode != null &&
            second.episode != null &&
            first.episode != second.episode
        ) return false

        return true
    }
}
```

**Important:** This resolver is a candidate-selection engine, not permission to merge arbitrary database records. For a series-level media identity, resolve the show separately from its episode identity. Store episode identity on the release or episode association, rather than treating every episode as a separate show.

## **3. Release identity and fingerprint**

Media identity does not tell us whether two source records describe the same release.

For example:

| Media   | Release                     | Result           |
| ------- | --------------------------- | ---------------- |
| Movie A | 1080p HEVC                  | Release 1        |
| Movie A | 2160p HEVC                  | Release 2        |
| Movie A | 1080p H.264                 | Release 3        |
| Movie A | Same source item seen again | Existing release |

### `ReleaseFingerprint.kt`

```
package your.package.domain.identity

import java.security.MessageDigest

data class ReleaseIdentityInput(
    val mediaId: String,
    val season: Int?,
    val episode: Int?,
    val resolution: String?,
    val videoCodec: String?,
    val audioCodec: String?,
    val language: String?,
    val edition: String?,
    val sourceId: String,
    val sourceItemId: String
)

object ReleaseFingerprint {

    /**
     * Exact source identity.
     * Use when the provider guarantees stable source-native IDs.
     */
    fun sourceKey(input: ReleaseIdentityInput): String {
        require(input.sourceId.isNotBlank())
        require(input.sourceItemId.isNotBlank())

        return hash(
            "${input.sourceId.trim().lowercase()}|" +
                input.sourceItemId.trim()
        )
    }

    /**
     * Cross-source comparison key.
     * This is a candidate grouping key, not proof of equality.
     */
    fun comparisonKey(input: ReleaseIdentityInput): String {
        return hash(
            listOf(
                input.mediaId,
                input.season?.toString().orEmpty(),
                input.episode?.toString().orEmpty(),
                normalize(input.resolution),
                normalize(input.videoCodec),
                normalize(input.audioCodec),
                normalize(input.language),
                normalize(input.edition)
            ).joinToString("|")
        )
    }

    private fun normalize(value: String?): String {
        return value.orEmpty()
            .trim()
            .lowercase()
            .replace(Regex("""\s+"""), "")
    }

    private fun hash(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))

        return bytes.joinToString("") {
            "%02x".format(it)
        }
    }
}
```

The `sourceKey` is suitable for exact source-record deduplication. The `comparisonKey` is only a grouping aid: two releases with the same technical properties can still be different files. Never use it alone to delete or merge releases.

## **4. Database integration**

The resolver needs a database candidate query and a transaction boundary.

Add these fields to your existing entities, adapting names to your Phase 1 schema.

### `SourceItemEntity.kt`

```
@Entity(
    tableName = "source_items",
    indices = [
        Index(
            value = ["sourceId", "sourceItemId"],
            unique = true
        ),
        Index(value = ["mediaId"])
    ],
    foreignKeys = [
        ForeignKey(
            entity = MediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class SourceItemEntity(
    @PrimaryKey
    val id: String,
    val sourceId: String,
    val sourceItemId: String,
    val mediaId: String,
    val originalTitle: String,
    val detailUri: String?,
    val firstSeenAt: Long,
    val lastSeenAt: Long
)
```

The unique source constraint prevents duplicate ingestion of the same source item.

### `MediaExternalIdEntity.kt`

```
@Entity(
    tableName = "media_external_ids",
    indices = [
        Index(
            value = ["provider", "externalId"],
            unique = true
        ),
        Index(value = ["mediaId"])
    ],
    foreignKeys = [
        ForeignKey(
            entity = MediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class MediaExternalIdEntity(
    @PrimaryKey
    val id: String,
    val mediaId: String,
    val provider: String,
    val externalId: String
)
```

### **Candidate query**

```
@Dao
interface MediaIdentityDao {

    @Query("""
        SELECT * FROM media
        WHERE category = :category
        AND (
            normalizedTitle = :normalizedTitle
            OR year = :year
        )
        LIMIT 100
    """)
    suspend fun findCandidates(
        category: String,
        normalizedTitle: String,
        year: Int?
    ): List<MediaEntity>

    @Query("""
        SELECT * FROM media_external_ids
        WHERE provider = :provider
        AND externalId = :externalId
        LIMIT 2
    """)
    suspend fun findByExternalId(
        provider: String,
        externalId: String
    ): List<MediaExternalIdEntity>
}
```

For production, expand candidate retrieval to include aliases and indexed title search. Do not rely on the year condition alone, because missing years and alternate titles are common.

## **5. Transactional ingestion integration**

This is where the identity engine connects to the existing ingestion repository.

Create `MediaIdentityRepository.kt`:

```
package your.package.domain.repository

import your.package.domain.identity.*

interface MediaIdentityRepository {

    suspend fun resolveAndStore(
        incoming: MediaIdentityInput
    ): IdentityDecision
}
```

The data implementation must run candidate selection and persistence inside a Room transaction.

```
@Singleton
class MediaIdentityRepositoryImpl @Inject constructor(
    private val database: CatalogDatabase,
    private val mediaDao: MediaDao,
    private val identityDao: MediaIdentityDao,
    private val sourceItemDao: SourceItemDao,
    private val resolver: MediaIdentityResolver
) : MediaIdentityRepository {

    override suspend fun resolveAndStore(
        incoming: MediaIdentityInput
    ): IdentityDecision = database.withTransaction {

        val normalized = TitleNormalizer.normalize(
            incoming.originalTitle
        )

        val candidates = identityDao.findCandidates(
            category = incoming.category.name,
            normalizedTitle = normalized,
            year = incoming.year
        )

        val decision = resolver.resolve(
            incoming = incoming,
            candidates = candidates.map { entity ->
                ExistingMediaCandidate(
                    mediaId = entity.id,
                    title = entity.title,
                    category = MediaCategory.valueOf(entity.category),
                    year = entity.year,
                    originalLanguage = entity.originalLanguage,
                    aliases = emptySet(),
                    externalIds = emptySet()
                )
            }
        )

        when (decision) {
            is IdentityDecision.Matched -> {
                storeSourceItem(
                    incoming = incoming,
                    mediaId = decision.mediaId
                )
            }

            IdentityDecision.CreateNew -> {
                val mediaId = UUID.randomUUID().toString()

                mediaDao.insert(
                    MediaEntity(
                        id = mediaId,
                        title = incoming.originalTitle,
                        normalizedTitle = normalized,
                        category = incoming.category.name,
                        year = incoming.year,
                        originalLanguage = incoming.originalLanguage
                    )
                )

                storeSourceItem(incoming, mediaId)

                incoming.externalIds.forEach { externalId ->
                    // Insert with conflict handling and validate ownership.
                }
            }

            is IdentityDecision.NeedsReview -> {
                // Persist a pending identity-review record.
                // Do not merge or discard the incoming item.
            }
        }

        decision
    }

    private suspend fun storeSourceItem(
        incoming: MediaIdentityInput,
        mediaId: String
    ) {
        sourceItemDao.upsert(
            SourceItemEntity(
                id = UUID.randomUUID().toString(),
                sourceId = incoming.sourceId,
                sourceItemId = incoming.sourceItemId,
                mediaId = mediaId,
                originalTitle = incoming.originalTitle,
                detailUri = null,
                firstSeenAt = System.currentTimeMillis(),
                lastSeenAt = System.currentTimeMillis()
            )
        )
    }
}
```

Imports and entity constructors should match the existing project. In particular, `upsert` must preserve the original `firstSeenAt` when updating an existing source item.

**Do not implement manual merge by simply updating&#x20;**`mediaId`**&#x20;on every child row.** First handle unique-key collisions, foreign keys, library state, watch progress, seasons, episodes and audit history in one transaction.

## **6. Unit tests**

Create `MediaIdentityResolverTest.kt`.

```
class MediaIdentityResolverTest {

    private val resolver = MediaIdentityResolver()

    private fun candidate(
        id: String,
        title: String,
        year: Int,
        category: MediaCategory = MediaCategory.MOVIE
    ) = ExistingMediaCandidate(
        mediaId = id,
        title = title,
        category = category,
        year = year,
        originalLanguage = "en"
    )

    @Test
    fun `same title and year matches`() {
        val result = resolver.resolve(
            MediaIdentityInput(
                sourceId = "provider-a",
                sourceItemId = "item-1",
                originalTitle = "Interstellar",
                category = MediaCategory.MOVIE,
                year = 2014,
                originalLanguage = "en"
            ),
            listOf(candidate("media-1", "Interstellar", 2014))
        )

        assertTrue(result is IdentityDecision.Matched)
        assertEquals(
            "media-1",
            (result as IdentityDecision.Matched).mediaId
        )
    }

    @Test
    fun `different categories never match`() {
        val result = resolver.resolve(
            MediaIdentityInput(
                sourceId = "provider-a",
                sourceItemId = "item-1",
                originalTitle = "Naruto",
                category = MediaCategory.ANIME,
                year = 2002,
                originalLanguage = "ja"
            ),
            listOf(
                candidate(
                    "media-1",
                    "Naruto",
                    2002,
                    MediaCategory.MOVIE
                )
            )
        )

        assertEquals(IdentityDecision.CreateNew, result)
    }

    @Test
    fun `different seasons cannot match as episode identities`() {
        val first = EpisodeIdentity(1, 1)
        val second = EpisodeIdentity(2, 1)

        val method = MediaIdentityResolver::class.java
            .getDeclaredMethod(
                "episodeCompatible",
                EpisodeIdentity::class.java,
                EpisodeIdentity::class.java
            )

        method.isAccessible = true

        assertEquals(
            false,
            method.invoke(resolver, first, second)
        )
    }

    @Test
    fun `different resolutions have different release fingerprints`() {
        val first = ReleaseIdentityInput(
            mediaId = "media-1",
            season = null,
            episode = null,
            resolution = "1080p",
            videoCodec = "HEVC",
            audioCodec = "AAC",
            language = "en",
            edition = "WEB-DL",
            sourceId = "provider-a",
            sourceItemId = "item-1"
        )

        val second = first.copy(resolution = "2160p")

        assertNotEquals(
            ReleaseFingerprint.comparisonKey(first),
            ReleaseFingerprint.comparisonKey(second)
        )
    }

    @Test
    fun `same provider item produces same source key`() {
        val first = ReleaseIdentityInput(
            "media-1", null, null, "1080p",
            "HEVC", "AAC", "en", "WEB-DL",
            "provider-a", "item-1"
        )

        val second = first.copy()

        assertEquals(
            ReleaseFingerprint.sourceKey(first),
            ReleaseFingerprint.sourceKey(second)
        )
    }
}
```

The reflection-based episode test is acceptable as a quick demonstration, but in the production version expose the compatibility rule as an internal pure function and test it directly.

## **7. Dependency injection**

```
@Module
@InstallIn(SingletonComponent::class)
object IdentityModule {

    @Provides
    @Singleton
    fun provideIdentityResolver(): MediaIdentityResolver {
        return MediaIdentityResolver(
            automaticMatchThreshold = 0.92,
            reviewThreshold = 0.72,
            minimumWinnerMargin = 0.08
        )
    }
}
```

## **8. Phase 4 completion checklist**

- Original title is preserved.
- Normalized title is stored separately.
- External IDs are checked before fuzzy matching.
- Category mismatch is rejected.
- Year and alias matching work.
- Season and episode compatibility is enforced.
- Ambiguous matches enter manual review.
- Stable source-native IDs are persisted.
- Duplicate ingestion is idempotent.
- Release fingerprints distinguish technical variants.
- Database operations use transactions.
- Tests cover collisions and false matches.
- Existing watch history is preserved during future merges.

**One correction before moving on:** load external IDs and aliases into your candidate records in the actual repository implementation. The simplified DAO mapping above leaves them empty, so exact external-ID matching would otherwise be bypassed in that integration.

# **Next: Phase 5 — Release intelligence**

The next module will implement the actual technical data pipeline:

- Parse quality, resolution, codec, HDR, audio and subtitle information.
- Separate provider-supplied metadata from inferred metadata.
- Identify season and episode information.
- Store release size and duration.
- Compare releases across sources without falsely merging them.
- Build SQL-backed quality sorting and filtering.
- Display technical specifications in the Compose release comparison screen.

This will connect the identity engine to the release information users actually see.&#x20;
# **Phase 5: Release intelligence and technical metadata**

This phase converts raw catalog entries into structured, comparable media releases.

For example, a provider might return:

`Example.Movie.2024.2160p.WEB-DL.HEVC.HDR10.DDP5.1`

Your app should transform that into structured data, retain the original title, distinguish detected information from provider-supplied information, and make the result searchable.

The architecture:

**Release intelligence pipeline**

Source DTO / Local file metadata

Raw title and structured metadata

Technical attribute parser

Validation + confidence + provenance

Room release metadata

Search · Filter · Compare · Sort

## **1. Create the release intelligence package**

```
domain/
└── release/
    ├── ReleaseMetadata.kt
    ├── VideoResolution.kt
    ├── VideoCodec.kt
    ├── AudioCodec.kt
    ├── HdrFormat.kt
    ├── ReleaseParser.kt
    ├── ReleaseValidator.kt
    ├── ReleaseQualityScorer.kt
    └── ReleaseSortOrder.kt

data/
└── release/
    ├── ReleaseMetadataParserImpl.kt
    └── ReleaseMetadataRepositoryImpl.kt
```

## **2. Define strongly typed metadata**

### `ReleaseMetadata.kt`

```
package your.package.domain.release

enum class VideoResolution(
    val label: String,
    val height: Int,
    val rank: Int
) {
    SD_480("480p", 480, 1),
    HD_720("720p", 720, 2),
    FULL_HD_1080("1080p", 1080, 3),
    QHD_1440("1440p", 1440, 4),
    UHD_2160("2160p", 2160, 5),
    UNKNOWN("Unknown", 0, 0)
}

enum class VideoCodec {
    H264,
    H265,
    AV1,
    VP9,
    MPEG2,
    UNKNOWN
}

enum class AudioCodec {
    AAC,
    AC3,
    EAC3,
    DTS,
    DTS_HD,
    TRUEHD,
    FLAC,
    OPUS,
    UNKNOWN
}

enum class HdrFormat {
    HDR10,
    HDR10_PLUS,
    DOLBY_VISION,
    HLG,
    SDR,
    UNKNOWN
}

enum class SourceEdition {
    WEB_DL,
    WEBRIP,
    BLURAY,
    REMUX,
    HDTV,
    DVD,
    UNKNOWN
}

enum class MetadataOrigin {
    PROVIDER,
    MEDIA_PROBE,
    TITLE_INFERENCE,
    USER
}

data class DetectedField<T>(
    val value: T?,
    val origin: MetadataOrigin,
    val confidence: Double
)

data class ReleaseMetadata(
    val resolution: DetectedField<VideoResolution>,
    val videoCodec: DetectedField<VideoCodec>,
    val audioCodec: DetectedField<AudioCodec>,
    val hdrFormat: DetectedField<HdrFormat>,
    val edition: DetectedField<SourceEdition>,
    val audioChannels: String?,
    val languages: Set<String>,
    val subtitleLanguages: Set<String>,
    val fileSizeBytes: Long?,
    val durationSeconds: Long?,
    val season: Int?,
    val episode: Int?
)
```

This provenance model is important. For example, a provider may explicitly report HEVC, while a title parser merely guesses it from the filename. Those are not equally reliable facts.

## **3. Implement the release-title parser**

### `ReleaseParser.kt`

This parser extracts recognizable technical attributes without changing the original title.

```
package your.package.domain.release

data class ParsedReleaseAttributes(
    val resolution: VideoResolution?,
    val videoCodec: VideoCodec?,
    val audioCodec: AudioCodec?,
    val hdrFormat: HdrFormat?,
    val edition: SourceEdition?,
    val audioChannels: String?,
    val season: Int?,
    val episode: Int?,
    val languages: Set<String>
)

interface ReleaseParser {
    fun parse(title: String): ParsedReleaseAttributes
}
```

### `ReleaseParserImpl.kt`

```
package your.package.data.release

import your.package.domain.release.*

class ReleaseParserImpl : ReleaseParser {

    override fun parse(
        title: String
    ): ParsedReleaseAttributes {
        val text = title.lowercase()

        return ParsedReleaseAttributes(
            resolution = parseResolution(text),
            videoCodec = parseVideoCodec(text),
            audioCodec = parseAudioCodec(text),
            hdrFormat = parseHdr(text),
            edition = parseEdition(text),
            audioChannels = parseChannels(text),
            season = parseSeason(text),
            episode = parseEpisode(text),
            languages = parseLanguages(text)
        )
    }

    private fun parseResolution(
        text: String
    ): VideoResolution? = when {
        Regex("""\b(2160p|4k|uhd)\b""").containsMatchIn(text) ->
            VideoResolution.UHD_2160

        Regex("""\b1440p\b""").containsMatchIn(text) ->
            VideoResolution.QHD_1440

        Regex("""\b1080p\b""").containsMatchIn(text) ->
            VideoResolution.FULL_HD_1080

        Regex("""\b720p\b""").containsMatchIn(text) ->
            VideoResolution.HD_720

        Regex("""\b480p\b""").containsMatchIn(text) ->
            VideoResolution.SD_480

        else -> null
    }

    private fun parseVideoCodec(
        text: String
    ): VideoCodec? = when {
        Regex("""\b(x265|h265|hevc)\b""").containsMatchIn(text) ->
            VideoCodec.H265

        Regex("""\b(x264|h264|avc)\b""").containsMatchIn(text) ->
            VideoCodec.H264

        Regex("""\bav1\b""").containsMatchIn(text) ->
            VideoCodec.AV1

        Regex("""\bvp9\b""").containsMatchIn(text) ->
            VideoCodec.VP9

        Regex("""\bmpeg2\b""").containsMatchIn(text) ->
            VideoCodec.MPEG2

        else -> null
    }

    private fun parseAudioCodec(
        text: String
    ): AudioCodec? = when {
        Regex("""\btruehd\b""").containsMatchIn(text) ->
            AudioCodec.TRUEHD

        Regex("""\bdts[\s._-]?hd\b""").containsMatchIn(text) ->
            AudioCodec.DTS_HD

        Regex("""\bdts\b""").containsMatchIn(text) ->
            AudioCodec.DTS

        Regex("""\beac3\b|\bddp\b""").containsMatchIn(text) ->
            AudioCodec.EAC3

        Regex("""\bac3\b|\bdd\b""").containsMatchIn(text) ->
            AudioCodec.AC3

        Regex("""\baac\b""").containsMatchIn(text) ->
            AudioCodec.AAC

        Regex("""\bflac\b""").containsMatchIn(text) ->
            AudioCodec.FLAC

        Regex("""\bopus\b""").containsMatchIn(text) ->
            AudioCodec.OPUS

        else -> null
    }

    private fun parseHdr(
        text: String
    ): HdrFormat? = when {
        Regex("""\bdolby[\s._-]?vision\b|\bdv\b""")
            .containsMatchIn(text) -> HdrFormat.DOLBY_VISION

        Regex("""\bhdr10\+|hdr10plus\b""")
            .containsMatchIn(text) -> HdrFormat.HDR10_PLUS

        Regex("""\bhdr10\b|\bhdr\b""")
            .containsMatchIn(text) -> HdrFormat.HDR10

        Regex("""\bhlg\b""")
            .containsMatchIn(text) -> HdrFormat.HLG

        else -> null
    }

    private fun parseEdition(
        text: String
    ): SourceEdition? = when {
        Regex("""\bremux\b""").containsMatchIn(text) ->
            SourceEdition.REMUX

        Regex("""\bblu[\s._-]?ray\b|\bbdrip\b""")
            .containsMatchIn(text) -> SourceEdition.BLURAY

        Regex("""\bweb[\s._-]?dl\b""").containsMatchIn(text) ->
            SourceEdition.WEB_DL

        Regex("""\bweb[\s._-]?rip\b""").containsMatchIn(text) ->
            SourceEdition.WEBRIP

        Regex("""\bhdtv\b""").containsMatchIn(text) ->
            SourceEdition.HDTV

        Regex("""\bdvd\b|\bdvdrip\b""").containsMatchIn(text) ->
            SourceEdition.DVD

        else -> null
    }

    private fun parseChannels(text: String): String? {
        return Regex("""\b(2\.0|5\.1|7\.1|7\.2|1\.0)\b""")
            .find(text)?.value
    }

    private fun parseSeason(text: String): Int? {
        val patterns = listOf(
            Regex("""\bs(\d{1,2})e\d{1,3}\b"""),
            Regex("""\b(\d{1,2})x\d{1,3}\b""")
        )

        return patterns.firstNotNullOfOrNull {
            it.find(text)?.groupValues?.get(1)?.toIntOrNull()
        }
    }

    private fun parseEpisode(text: String): Int? {
        val patterns = listOf(
            Regex("""\bs\d{1,2}e(\d{1,3})\b"""),
            Regex("""\b\d{1,2}x(\d{1,3})\b""")
        )

        return patterns.firstNotNullOfOrNull {
            it.find(text)?.groupValues?.get(1)?.toIntOrNull()
        }
    }

    private fun parseLanguages(text: String): Set<String> {
        val languages = mapOf(
            "english" to "en",
            "hindi" to "hi",
            "japanese" to "ja",
            "korean" to "ko",
            "tamil" to "ta",
            "telugu" to "te",
            "french" to "fr",
            "german" to "de",
            "spanish" to "es"
        )

        return languages.filterKeys {
            Regex("""\b${Regex.escape(it)}\b""")
                .containsMatchIn(text)
        }.values.toSet()
    }
}
```

**Parser limitations to handle deliberately:**

- `4K` and `2160p` can be aliases, but neither proves actual encoded resolution.
- `DV` is ambiguous and must not automatically be treated as Dolby Vision without stronger evidence.
- `DD` and `DDP` need careful token boundaries.
- Language tags can be ambiguous. For example, two-letter codes may appear in unrelated text.
- A release title alone cannot establish file size, duration or actual codec.

For production, provider metadata or a local media probe should override title inference.

## **4. Build the metadata validation layer**

### `ReleaseValidator.kt`

```
package your.package.domain.release

data class ReleaseValidationResult(
    val valid: Boolean,
    val warnings: List<String>
)

object ReleaseValidator {

    fun validate(
        attributes: ParsedReleaseAttributes,
        fileSizeBytes: Long?,
        durationSeconds: Long?
    ): ReleaseValidationResult {
        val warnings = mutableListOf<String>()

        if (fileSizeBytes != null && fileSizeBytes <= 0L) {
            warnings += "Invalid file size"
        }

        if (durationSeconds != null && durationSeconds <= 0L) {
            warnings += "Invalid duration"
        }

        if (
            attributes.season != null &&
            attributes.season < 0
        ) {
            warnings += "Invalid season number"
        }

        if (
            attributes.episode != null &&
            attributes.episode <= 0
        ) {
            warnings += "Invalid episode number"
        }

        if (
            attributes.episode != null &&
            attributes.season == null
        ) {
            warnings += "Episode number exists without season"
        }

        return ReleaseValidationResult(
            valid = warnings.isEmpty(),
            warnings = warnings
        )
    }
}
```

Validation should not discard a source record just because a field is invalid. Retain the raw record, store valid fields and surface warnings for diagnostics.

## **5. Add Room persistence**

Use a separate technical metadata entity rather than continually expanding `ReleaseEntity`.

### `ReleaseTechnicalEntity.kt`

```
package your.package.data.local.entity

@Entity(
    tableName = "release_technical",
    foreignKeys = [
        ForeignKey(
            entity = ReleaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["releaseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["releaseId"], unique = true),
        Index(value = ["resolutionRank"]),
        Index(value = ["fileSizeBytes"])
    ]
)
data class ReleaseTechnicalEntity(
    @PrimaryKey
    val releaseId: String,

    val resolution: String?,
    val resolutionRank: Int,

    val videoCodec: String?,
    val audioCodec: String?,
    val hdrFormat: String?,
    val edition: String?,

    val audioChannels: String?,

    val languagesJson: String,
    val subtitleLanguagesJson: String,

    val fileSizeBytes: Long?,
    val durationSeconds: Long?,

    val season: Int?,
    val episode: Int?,

    val metadataOrigin: String,
    val metadataConfidence: Double,

    val updatedAt: Long
)
```

Store the metadata origin per field in the final implementation if providers and media probes supply different attributes. The single `metadataOrigin` field above is a compact initial schema, not sufficient for full field-level provenance.

### `ReleaseTechnicalDao.kt`

```
@Dao
interface ReleaseTechnicalDao {

    @Upsert
    suspend fun upsert(entity: ReleaseTechnicalEntity)

    @Query("""
        SELECT * FROM release_technical
        WHERE releaseId = :releaseId
        LIMIT 1
    """)
    suspend fun getByReleaseId(
        releaseId: String
    ): ReleaseTechnicalEntity?

    @Query("""
        SELECT * FROM release_technical
        WHERE resolutionRank >= :minimumRank
        ORDER BY resolutionRank DESC,
                 fileSizeBytes DESC
    """)
    fun getByMinimumResolution(
        minimumRank: Int
    ): Flow<List<ReleaseTechnicalEntity>>

    @Query("""
        SELECT * FROM release_technical
        WHERE season = :season
        AND episode = :episode
    """)
    fun getEpisodeReleases(
        season: Int,
        episode: Int
    ): Flow<List<ReleaseTechnicalEntity>>

    @Query("""
        DELETE FROM release_technical
        WHERE releaseId = :releaseId
    """)
    suspend fun delete(releaseId: String)
}
```

Register this entity in the Room database and add a migration. Do not use destructive migration in production.

## **6. Implement release ranking**

A release ranking should be configurable. Resolution is a useful signal, but it is not a complete measure of visual quality. A poorly encoded 4K file is not automatically better than a well-encoded 1080p file.

### `ReleaseQualityScorer.kt`

```
package your.package.domain.release

data class ReleaseQualityInput(
    val resolution: VideoResolution?,
    val videoCodec: VideoCodec?,
    val hdrFormat: HdrFormat?,
    val audioCodec: AudioCodec?,
    val hasSubtitles: Boolean
)

object ReleaseQualityScorer {

    fun score(input: ReleaseQualityInput): Int {
        var score = 0

        score += when (input.resolution) {
            VideoResolution.SD_480 -> 10
            VideoResolution.HD_720 -> 25
            VideoResolution.FULL_HD_1080 -> 40
            VideoResolution.QHD_1440 -> 50
            VideoResolution.UHD_2160 -> 60
            VideoResolution.UNKNOWN, null -> 0
        }

        score += when (input.videoCodec) {
            VideoCodec.AV1 -> 12
            VideoCodec.H265 -> 10
            VideoCodec.VP9 -> 8
            VideoCodec.H264 -> 5
            VideoCodec.MPEG2 -> 1
            VideoCodec.UNKNOWN, null -> 0
        }

        score += when (input.hdrFormat) {
            HdrFormat.DOLBY_VISION -> 10
            HdrFormat.HDR10_PLUS -> 9
            HdrFormat.HDR10 -> 7
            HdrFormat.HLG -> 5
            HdrFormat.SDR -> 2
            HdrFormat.UNKNOWN, null -> 0
        }

        score += when (input.audioCodec) {
            AudioCodec.TRUEHD, AudioCodec.DTS_HD -> 8
            AudioCodec.FLAC, AudioCodec.DTS -> 7
            AudioCodec.EAC3 -> 5
            AudioCodec.AC3 -> 4
            AudioCodec.AAC, AudioCodec.OPUS -> 3
            AudioCodec.UNKNOWN, null -> 0
        }

        if (input.hasSubtitles) score += 2

        return score
    }
}
```

This is a display preference score, not a scientifically verified quality measurement. Do not use it to imply that a release has better source material, bitrate or encoding quality.

## **7. Create the metadata repository**

### `ReleaseMetadataRepository.kt`

```
package your.package.domain.repository

import kotlinx.coroutines.flow.Flow
import your.package.domain.release.ReleaseMetadata

interface ReleaseMetadataRepository {

    suspend fun save(
        releaseId: String,
        metadata: ReleaseMetadata
    )

    fun observe(
        releaseId: String
    ): Flow<ReleaseMetadata?>

    fun observeForMedia(
        mediaId: String
    ): Flow<List<ReleaseMetadata>>
}
```

The data implementation should:

1. Validate the incoming metadata.
2. Preserve the raw release title.
3. Map enums to stable database values.
4. Serialize language collections.
5. Preserve provider/probe/inference provenance.
6. Upsert inside the appropriate transaction.
7. Emit the updated metadata through Flow.

Use Kotlin Serialization rather than manually joining language names with commas.

### **Example mapping**

```
fun ParsedReleaseAttributes.toMetadata(
    fileSizeBytes: Long? = null,
    durationSeconds: Long? = null,
    subtitleLanguages: Set<String> = emptySet()
): ReleaseMetadata {
    return ReleaseMetadata(
        resolution = DetectedField(
            resolution,
            MetadataOrigin.TITLE_INFERENCE,
            0.85
        ),
        videoCodec = DetectedField(
            videoCodec,
            MetadataOrigin.TITLE_INFERENCE,
            0.85
        ),
        audioCodec = DetectedField(
            audioCodec,
            MetadataOrigin.TITLE_INFERENCE,
            0.85
        ),
        hdrFormat = DetectedField(
            hdrFormat,
            MetadataOrigin.TITLE_INFERENCE,
            0.75
        ),
        edition = DetectedField(
            edition,
            MetadataOrigin.TITLE_INFERENCE,
            0.80
        ),
        audioChannels = audioChannels,
        languages = languages,
        subtitleLanguages = subtitleLanguages,
        fileSizeBytes = fileSizeBytes,
        durationSeconds = durationSeconds,
        season = season,
        episode = episode
    )
}
```

The confidence values above are configurable heuristics, not measured probabilities. A production implementation should calibrate them against real provider data and avoid assigning high confidence to ambiguous tokens.

## **8. Integrate with ingestion**

Update your existing ingestion pipeline:

```
class ReleaseIngestionUseCase @Inject constructor(
    private val parser: ReleaseParser,
    private val validator: ReleaseValidatorFacade,
    private val repository: ReleaseMetadataRepository
) {

    suspend operator fun invoke(
        releaseId: String,
        rawTitle: String,
        providerSize: Long?,
        providerDuration: Long?,
        providerMetadata: ProviderTechnicalMetadata?
    ) {
        val parsed = parser.parse(rawTitle)

        val validation = validator.validate(
            parsed,
            providerSize,
            providerDuration
        )

        val merged = mergeMetadata(
            inferred = parsed,
            provider = providerMetadata
        )

        repository.save(
            releaseId = releaseId,
            metadata = merged
        )

        // Store validation warnings in ingestion diagnostics.
        // Do not silently discard the release.
    }
}
```

`ProviderTechnicalMetadata`, `ReleaseValidatorFacade` and `mergeMetadata` are contracts to implement in the data/domain layer. The merge function must prefer validated provider or media-probe data over inferred title attributes, while retaining conflicting values and their provenance for diagnostics.

## **9. Implement actual SQL-backed sorting**

Do not retrieve every release and sort it in Kotlin. The database should handle filtering and ordering.

### **Sorting options**

```
enum class ReleaseSortOrder {
    RESOLUTION,
    FILE_SIZE,
    RECENTLY_ADDED,
    TITLE
}
```

### **DAO query**

```
@Dao
interface ReleaseBrowseDao {

    @Query("""
        SELECT r.*, t.*
        FROM releases AS r
        LEFT JOIN release_technical AS t
            ON t.releaseId = r.id
        WHERE r.mediaId = :mediaId
        ORDER BY
            CASE
                WHEN :sortOrder = 'RESOLUTION'
                THEN COALESCE(t.resolutionRank, 0)
            END DESC,

            CASE
                WHEN :sortOrder = 'FILE_SIZE'
                THEN COALESCE(t.fileSizeBytes, 0)
            END DESC,

            CASE
                WHEN :sortOrder = 'RECENTLY_ADDED'
                THEN r.createdAt
            END DESC,

            CASE
                WHEN :sortOrder = 'TITLE'
                THEN r.title
            END ASC,

            r.id ASC
    """)
    fun observeReleases(
        mediaId: String,
        sortOrder: String
    ): Flow<List<ReleaseWithTechnicalData>>
}
```

Define `ReleaseWithTechnicalData` using a Room relation or an explicit projection DTO. The `r.*, t.*` query should not be mapped directly into two entities if their columns overlap. An explicit projection is safer for production.

Add additional filters for:

- Minimum resolution.
- Video codec.
- HDR.
- Audio codec.
- Language.
- Subtitle language.
- Maximum file size.
- Season and episode.

Always provide deterministic tie-breaking.

## **10. Compose release comparison screen**

### **Expected UI**

**Available releases**

3 entries

Sort by

Resolution ↓

**2160p**

UHD

HEVC · HDR10

EAC3 · 5.1

12.4 GB

Illustrative UI data, not actual catalog results

**1080p**

Full HD

HEVC · SDR

AAC · 2.0

4.2 GB

Illustrative UI data, not actual catalog results

**720p**

HD

H.264 · SDR

AAC · 2.0

1.8 GB

Illustrative UI data, not actual catalog results

### `ReleaseComparisonViewModel.kt`

```
@HiltViewModel
class ReleaseComparisonViewModel @Inject constructor(
    private val repository: ReleaseBrowseRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val mediaId: String =
        checkNotNull(savedStateHandle["mediaId"])

    private val sortOrder = MutableStateFlow(
        ReleaseSortOrder.RESOLUTION
    )

    val releases = sortOrder
        .flatMapLatest { order ->
            repository.observeReleases(mediaId, order)
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            emptyList()
        )

    fun updateSort(order: ReleaseSortOrder) {
        sortOrder.value = order
    }
}
```

### `ReleaseComparisonScreen.kt`

```
@Composable
fun ReleaseComparisonScreen(
    viewModel: ReleaseComparisonViewModel
) {
    val releases by viewModel.releases.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Available releases") }
            )
        }
    ) { padding ->

        if (releases.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text("No release information available")
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(
                    items = releases,
                    key = { it.releaseId }
                ) { release ->
                    ReleaseComparisonItem(
                        release = release
                    )
                }
            }
        }
    }
}

@Composable
private fun ReleaseComparisonItem(
    release: ReleaseWithTechnicalData
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    release.resolution ?: "Unknown resolution",
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    release.fileSizeBytes?.let(::formatBytes)
                        ?: "Size unavailable",
                    style = MaterialTheme.typography.labelMedium
                )
            }

            Text(
                listOfNotNull(
                    release.videoCodec,
                    release.hdrFormat,
                    release.edition
                ).joinToString(" · ").ifBlank {
                    "Technical details unavailable"
                },
                style = MaterialTheme.typography.bodyMedium
            )

            Text(
                listOfNotNull(
                    release.audioCodec,
                    release.audioChannels
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
```

`ReleaseWithTechnicalData` should be a typed projection from Room, and `formatBytes` should be a shared utility using `Long` arithmetic. The UI must display missing metadata as unavailable, not manufacture values.

## **11. Unit tests**

Create `ReleaseParserTest.kt`.

```
class ReleaseParserTest {

    private val parser = ReleaseParserImpl()

    @Test
    fun parses2160pHevcHdr() {
        val result = parser.parse(
            "Example.Movie.2024.2160p.WEB-DL.HEVC.HDR10"
        )

        assertEquals(
            VideoResolution.UHD_2160,
            result.resolution
        )

        assertEquals(
            VideoCodec.H265,
            result.videoCodec
        )

        assertEquals(
            HdrFormat.HDR10,
            result.hdrFormat
        )

        assertEquals(
            SourceEdition.WEB_DL,
            result.edition
        )
    }

    @Test
    fun parsesSeasonAndEpisode() {
        val result = parser.parse(
            "Example.Series.S02E05.1080p.WEB-DL"
        )

        assertEquals(2, result.season)
        assertEquals(5, result.episode)
    }

    @Test
    fun parsesAudioChannels() {
        val result = parser.parse(
            "Example.Movie.1080p.DDP5.1"
        )

        assertEquals("5.1", result.audioChannels)
        assertEquals(AudioCodec.EAC3, result.audioCodec)
    }

    @Test
    fun unknownMetadataRemainsUnknown() {
        val result = parser.parse(
            "Example.Movie.Custom.Release"
        )

        assertNull(result.resolution)
        assertNull(result.videoCodec)
        assertNull(result.audioCodec)
    }

    @Test
    fun doesNotInfer2160From1080() {
        val result = parser.parse(
            "Example.Movie.1080p"
        )

        assertEquals(
            VideoResolution.FULL_HD_1080,
            result.resolution
        )
    }
}
```

Also test:

- `HDR10+` versus `HDR10`.
- `DTS-HD` versus `DTS`.
- `WEB-DL` versus `WEBRip`.
- Invalid season/episode values.
- Missing file size.
- Provider metadata overriding title inference.
- Conflicting metadata retaining provenance.
- Stable database ordering when metadata is missing.

## **12. Dependencies and database registration**

For this phase, no new external library is required for the parser. Reuse the existing Room, Compose, Kotlin Serialization and dependency injection setup.

Update your Room database:

```
@Database(
    entities = [
        MediaEntity::class,
        ReleaseEntity::class,
        ReleaseTechnicalEntity::class
        // Retain every other existing entity.
    ],
    version = EXISTING_VERSION + 1,
    exportSchema = true
)
abstract class CatalogDatabase : RoomDatabase() {

    abstract fun releaseTechnicalDao(): ReleaseTechnicalDao

    abstract fun releaseBrowseDao(): ReleaseBrowseDao
}
```

`EXISTING_VERSION` is explanatory: use the actual current integer version, increment it, and write a migration from the existing schema. Do not literally leave an undefined constant in the annotation.

## **13. Phase 5 final integration checklist**

- Structured resolution parser.
- Video codec parser.
- Audio codec parser.
- HDR parser.
- Edition parser.
- Season and episode extraction.
- Language and subtitle metadata.
- Provider metadata precedence.
- Media-probe metadata support.
- Field provenance and confidence.
- Release validation and diagnostics.
- Room entity and migration.
- Actual database sorting.
- Release filtering.
- Release comparison UI.
- Unit and database tests.

# **Next phase: Phase 6 — Metadata enrichment**

Phase 6 connects the catalog to external metadata providers.

It will implement:

1. TMDB integration for movies and TV.
2. AniList integration for anime.
3. Provider-specific API DTOs.
4. Search and detail endpoints.
5. Poster and backdrop retrieval.
6. Season and episode enrichment.
7. Cast, crew and genre mapping.
8. External ID persistence.
9. Matching confidence and conflict resolution.
10. Metadata cache and refresh scheduling.
11. Attribution and provider-specific rate limits.

**Important distinction:** Phase 5 describes what a particular release contains. Phase 6 describes the actual media itself. Keep those records separate. A movie's TMDB description should not be duplicated across every release, and a release's HEVC metadata should not overwrite the canonical movie record.

## **Phase 6: Metadata enrichment engine**

This phase connects your catalog to **TMDB for movies and TV** and **AniList for anime**. It turns raw release titles into structured media records: posters, descriptions, genres, cast, seasons, episodes, ratings, and external IDs.

The important design rule: keep provider metadata separate from release-source data. A release title is not authoritative metadata, and one provider should not silently overwrite another provider's fields.

This implementation uses documented metadata APIs. It does not scrape torrent pages or extract unauthorized stream/download links.

### **6.1 Dependencies and configuration**

Use the Ktor client already introduced in earlier phases. Add serialization if it is not present:

```
// app/build.gradle.kts
plugins {
    kotlin("plugin.serialization")
}

dependencies {
    implementation("io.ktor:ktor-client-core:<ktor-version>")
    implementation("io.ktor:ktor-client-okhttp:<ktor-version>")
    implementation("io.ktor:ktor-client-content-negotiation:<ktor-version>")
    implementation("io.ktor:ktor-serialization-kotlinx-json:<ktor-version>")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:<serialization-version>")
    implementation("io.coil-kt:coil-compose:<coil-version>")
}
```

Keep credentials out of source control. TMDB supports bearer-token authentication. For a distributed app, put the TMDB token behind your own backend proxy rather than shipping a private credential in the APK. TMDB's documented workflow is search first, then fetch details using the returned provider ID.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.themoviedb.org\&sz=32)

The Movie Database (TMDB)+1



```
// core/config/MetadataConfig.kt
package com.example.catalog.core.config

data class MetadataConfig(
    val tmdbReadAccessToken: String,
    val tmdbBaseUrl: String = "https://api.themoviedb.org/3/",
    val anilistBaseUrl: String = "https://graphql.anilist.co"
)
```

### **6.2 Canonical metadata models**

These models are independent of TMDB and AniList. Your UI and database should consume these, not provider-specific DTOs.

```
// domain/metadata/CanonicalMetadata.kt
package com.example.catalog.domain.metadata

enum class MetadataProviderId {
    TMDB, ANILIST
}

enum class MetadataMediaType {
    MOVIE, TV, ANIME
}

data class ProviderId(
    val provider: MetadataProviderId,
    val value: String
)

data class MetadataPerson(
    val providerPersonId: String?,
    val name: String,
    val role: String?
)

data class MetadataSeason(
    val seasonNumber: Int,
    val name: String?,
    val episodeCount: Int?,
    val posterPath: String?
)

data class MetadataEpisode(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val name: String?,
    val overview: String?,
    val airDate: String?,
    val stillPath: String?
)

data class CanonicalMetadata(
    val providerId: ProviderId,
    val mediaType: MetadataMediaType,
    val title: String,
    val originalTitle: String?,
    val overview: String?,
    val releaseYear: Int?,
    val genres: List<String>,
    val posterUrl: String?,
    val backdropUrl: String?,
    val rating: Double?,
    val voteCount: Int?,
    val runtimeMinutes: Int?,
    val status: String?,
    val seasons: List<MetadataSeason>,
    val episodes: List<MetadataEpisode>,
    val cast: List<MetadataPerson>,
    val sourceUrl: String
)

data class MetadataCandidate(
    val metadata: CanonicalMetadata,
    val confidence: Double,
    val matchReasons: List<String>
)
```

### **6.3 Provider contract**

Every provider implements the same interface. This means adding another legal metadata API later does not force you to rewrite your UI.

```
// domain/metadata/MetadataProvider.kt
package com.example.catalog.domain.metadata

interface MetadataProvider {
    val providerId: MetadataProviderId

    suspend fun search(
        title: String,
        year: Int?,
        type: MetadataMediaType
    ): List<CanonicalMetadata>

    suspend fun getDetails(
        providerItemId: String,
        type: MetadataMediaType
    ): CanonicalMetadata
}
```

### **6.4 TMDB adapter**

TMDB has separate movie and TV search endpoints. Use the matching endpoint for the media type, then fetch details.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.themoviedb.org\&sz=32)

The Movie Database (TMDB)



```
// data/metadata/tmdb/TmdbDtos.kt
package com.example.catalog.data.metadata.tmdb

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TmdbSearchResponse(
    val results: List<TmdbSearchItem> = emptyList()
)

@Serializable
data class TmdbSearchItem(
    val id: Int,
    val title: String? = null,
    @SerialName("name") val tvName: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("overview") val overview: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("vote_count") val voteCount: Int? = null
)

@Serializable
data class TmdbGenre(
    val id: Int,
    val name: String
)

@Serializable
data class TmdbMovieDetails(
    val id: Int,
    val title: String,
    @SerialName("original_title") val originalTitle: String? = null,
    val overview: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("vote_count") val voteCount: Int? = null,
    val runtime: Int? = null,
    val status: String? = null,
    val genres: List<TmdbGenre> = emptyList()
)

@Serializable
data class TmdbTvDetails(
    val id: Int,
    val name: String,
    @SerialName("original_name") val originalName: String? = null,
    val overview: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("vote_count") val voteCount: Int? = null,
    val status: String? = null,
    val genres: List<TmdbGenre> = emptyList(),
    val seasons: List<TmdbSeason> = emptyList()
)

@Serializable
data class TmdbSeason(
    @SerialName("season_number") val seasonNumber: Int,
    val name: String? = null,
    @SerialName("episode_count") val episodeCount: Int? = null,
    @SerialName("poster_path") val posterPath: String? = null
)

@Serializable
data class TmdbCreditsResponse(
    val cast: List<TmdbCastMember> = emptyList()
)

@Serializable
data class TmdbCastMember(
    val id: Int,
    val name: String,
    @SerialName("character") val character: String? = null
)

@Serializable
data class TmdbSeasonDetails(
    @SerialName("season_number") val seasonNumber: Int,
    val episodes: List<TmdbEpisode> = emptyList()
)

@Serializable
data class TmdbEpisode(
    val id: Int,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("episode_number") val episodeNumber: Int,
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("still_path") val stillPath: String? = null
)
```

```
// data/metadata/tmdb/TmdbApi.kt
package com.example.catalog.data.metadata.tmdb

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter

class TmdbApi(
    private val client: HttpClient,
    private val readAccessToken: String
) {
    private suspend inline fun <reified T> request(
        path: String,
        crossinline query: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {}
    ): T = client.get("https://api.themoviedb.org/3/$path") {
        header("Authorization", "Bearer $readAccessToken")
        query()
    }.body()

    suspend fun searchMovie(title: String, year: Int?) =
        request<TmdbSearchResponse>("search/movie") {
            parameter("query", title)
            year?.let { parameter("year", it) }
        }

    suspend fun searchTv(title: String, year: Int?) =
        request<TmdbSearchResponse>("search/tv") {
            parameter("query", title)
            year?.let { parameter("first_air_date_year", it) }
        }

    suspend fun movieDetails(id: String) =
        request<TmdbMovieDetails>("movie/$id")

    suspend fun tvDetails(id: String) =
        request<TmdbTvDetails>("tv/$id")

    suspend fun movieCredits(id: String) =
        request<TmdbCreditsResponse>("movie/$id/credits")

    suspend fun tvCredits(id: String) =
        request<TmdbCreditsResponse>("tv/$id/credits")

    suspend fun seasonDetails(id: String, season: Int) =
        request<TmdbSeasonDetails>("tv/$id/season/$season")
}
```

Map provider data into the canonical model:

```
// data/metadata/tmdb/TmdbMapper.kt
package com.example.catalog.data.metadata.tmdb

import com.example.catalog.domain.metadata.*

object TmdbMapper {
    private fun image(path: String?, size: String = "w500"): String? =
        path?.takeIf { it.startsWith("/") }
            ?.let { "https://image.tmdb.org/t/p/$size$it" }

    fun movie(
        details: TmdbMovieDetails,
        credits: TmdbCreditsResponse
    ) = CanonicalMetadata(
        providerId = ProviderId(MetadataProviderId.TMDB, details.id.toString()),
        mediaType = MetadataMediaType.MOVIE,
        title = details.title,
        originalTitle = details.originalTitle,
        overview = details.overview,
        releaseYear = details.releaseDate?.take(4)?.toIntOrNull(),
        genres = details.genres.map { it.name },
        posterUrl = image(details.posterPath),
        backdropUrl = image(details.backdropPath, "w1280"),
        rating = details.voteAverage,
        voteCount = details.voteCount,
        runtimeMinutes = details.runtime,
        status = details.status,
        seasons = emptyList(),
        episodes = emptyList(),
        cast = credits.cast.map {
            MetadataPerson(it.id.toString(), it.name, it.character)
        },
        sourceUrl = "https://www.themoviedb.org/movie/${details.id}"
    )

    fun tv(
        details: TmdbTvDetails,
        credits: TmdbCreditsResponse
    ) = CanonicalMetadata(
        providerId = ProviderId(MetadataProviderId.TMDB, details.id.toString()),
        mediaType = MetadataMediaType.TV,
        title = details.name,
        originalTitle = details.originalName,
        overview = details.overview,
        releaseYear = details.firstAirDate?.take(4)?.toIntOrNull(),
        genres = details.genres.map { it.name },
        posterUrl = image(details.posterPath),
        backdropUrl = image(details.backdropPath, "w1280"),
        rating = details.voteAverage,
        voteCount = details.voteCount,
        runtimeMinutes = null,
        status = details.status,
        seasons = details.seasons.map {
            MetadataSeason(
                seasonNumber = it.seasonNumber,
                name = it.name,
                episodeCount = it.episodeCount,
                posterPath = image(it.posterPath)
            )
        },
        episodes = emptyList(),
        cast = credits.cast.map {
            MetadataPerson(it.id.toString(), it.name, it.character)
        },
        sourceUrl = "https://www.themoviedb.org/tv/${details.id}"
    )
}
```

```
// data/metadata/tmdb/TmdbMetadataProvider.kt
package com.example.catalog.data.metadata.tmdb

import com.example.catalog.domain.metadata.*

class TmdbMetadataProvider(
    private val api: TmdbApi
) : MetadataProvider {

    override val providerId = MetadataProviderId.TMDB

    override suspend fun search(
        title: String,
        year: Int?,
        type: MetadataMediaType
    ): List<CanonicalMetadata> {
        val response = when (type) {
            MetadataMediaType.MOVIE -> api.searchMovie(title, year)
            MetadataMediaType.TV -> api.searchTv(title, year)
            MetadataMediaType.ANIME -> return emptyList()
        }

        return response.results.mapNotNull { item ->
            val itemTitle = item.title ?: item.tvName ?: return@mapNotNull null
            CanonicalMetadata(
                providerId = ProviderId(providerId, item.id.toString()),
                mediaType = type,
                title = itemTitle,
                originalTitle = item.originalTitle ?: item.originalName,
                overview = item.overview,
                releaseYear = (item.releaseDate ?: item.firstAirDate)
                    ?.take(4)?.toIntOrNull(),
                genres = emptyList(),
                posterUrl = item.posterPath?.let {
                    "https://image.tmdb.org/t/p/w500$it"
                },
                backdropUrl = item.backdropPath?.let {
                    "https://image.tmdb.org/t/p/w1280$it"
                },
                rating = item.voteAverage,
                voteCount = item.voteCount,
                runtimeMinutes = null,
                status = null,
                seasons = emptyList(),
                episodes = emptyList(),
                cast = emptyList(),
                sourceUrl = if (type == MetadataMediaType.MOVIE) {
                    "https://www.themoviedb.org/movie/${item.id}"
                } else {
                    "https://www.themoviedb.org/tv/${item.id}"
                }
            )
        }
    }

    override suspend fun getDetails(
        providerItemId: String,
        type: MetadataMediaType
    ): CanonicalMetadata = when (type) {
        MetadataMediaType.MOVIE -> {
            val details = api.movieDetails(providerItemId)
            TmdbMapper.movie(details, api.movieCredits(providerItemId))
        }
        MetadataMediaType.TV -> {
            val details = api.tvDetails(providerItemId)
            TmdbMapper.tv(details, api.tvCredits(providerItemId))
        }
        MetadataMediaType.ANIME -> error("TMDB adapter does not handle anime")
    }
}
```

**Important image note:** this mapper uses common TMDB image paths for illustration. For production, fetch TMDB's `/configuration` endpoint and use its returned `secure_base_url` and supported image sizes instead of assuming the CDN configuration will never change. TMDB explicitly documents configuration as the source of image information.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.themoviedb.org\&sz=32)

The Movie Database (TMDB)



### **6.5 AniList adapter**

AniList uses GraphQL POST requests to `https://graphql.anilist.co`. Its search results are candidates, not guaranteed exact matches, so never auto-link solely because the first result has a similar title.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://docs.anilist.co\&sz=32)

AniList API Docs+1



```
// data/metadata/anilist/AniListDtos.kt
package com.example.catalog.data.metadata.anilist

import kotlinx.serialization.Serializable

@Serializable
data class AniListRequest(
    val query: String,
    val variables: Map<String, String>
)

@Serializable
data class AniListResponse(
    val data: AniListData? = null
)

@Serializable
data class AniListData(
    val Page: AniListPage? = null,
    val Media: AniListMedia? = null
)

@Serializable
data class AniListPage(
    val media: List<AniListMedia> = emptyList()
)

@Serializable
data class AniListMedia(
    val id: Int,
    val title: AniListTitle? = null,
    val description: String? = null,
    val seasonYear: Int? = null,
    val episodes: Int? = null,
    val genres: List<String> = emptyList(),
    val averageScore: Int? = null,
    val status: String? = null,
    val format: String? = null,
    val coverImage: AniListImage? = null,
    val bannerImage: String? = null
)

@Serializable
data class AniListTitle(
    val romaji: String? = null,
    val english: String? = null,
    val native: String? = null
)

@Serializable
data class AniListImage(
    val large: String? = null,
    val extraLarge: String? = null
)
```

```
// data/metadata/anilist/AniListApi.kt
package com.example.catalog.data.metadata.anilist

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType

class AniListApi(private val client: HttpClient) {

    private val searchQuery = """
        query SearchAnime(${'$'}search: String!) {
          Page(page: 1, perPage: 10) {
            media(search: ${'$'}search, type: ANIME, isAdult: false) {
              id
              title { romaji english native }
              description(asHtml: false)
              seasonYear
              episodes
              genres
              averageScore
              status
              format
              coverImage { large extraLarge }
              bannerImage
            }
          }
        }
    """.trimIndent()

    private val detailsQuery = """
        query AnimeDetails(${'$'}id: Int!) {
          Media(id: ${'$'}id, type: ANIME) {
            id
            title { romaji english native }
            description(asHtml: false)
            seasonYear
            episodes
            genres
            averageScore
            status
            format
            coverImage { large extraLarge }
            bannerImage
          }
        }
    """.trimIndent()

    suspend fun search(title: String): List<AniListMedia> {
        val response: AniListResponse = client.post(
            "https://graphql.anilist.co"
        ) {
            contentType(ContentType.Application.Json)
            setBody(AniListRequest(searchQuery, mapOf("search" to title)))
        }.body()

        return response.data?.Page?.media.orEmpty()
    }

    suspend fun details(id: Int): AniListMedia {
        val response: AniListResponse = client.post(
            "https://graphql.anilist.co"
        ) {
            contentType(ContentType.Application.Json)
            setBody(AniListRequest(detailsQuery, mapOf("id" to id.toString())))
        }.body()

        return requireNotNull(response.data?.Media) {
            "AniList returned no media for id=$id"
        }
    }
}
```

```
// data/metadata/anilist/AniListMapper.kt
package com.example.catalog.data.metadata.anilist

import com.example.catalog.domain.metadata.*

object AniListMapper {
    fun map(item: AniListMedia): CanonicalMetadata {
        val title = item.title?.english
            ?: item.title?.romaji
            ?: item.title?.native
            ?: "Unknown title"

        return CanonicalMetadata(
            providerId = ProviderId(
                MetadataProviderId.ANILIST,
                item.id.toString()
            ),
            mediaType = MetadataMediaType.ANIME,
            title = title,
            originalTitle = item.title?.native,
            overview = item.description,
            releaseYear = item.seasonYear,
            genres = item.genres,
            posterUrl = item.coverImage?.extraLarge
                ?: item.coverImage?.large,
            backdropUrl = item.bannerImage,
            rating = item.averageScore?.div(10.0),
            voteCount = null,
            runtimeMinutes = null,
            status = item.status,
            seasons = emptyList(),
            episodes = emptyList(),
            cast = emptyList(),
            sourceUrl = "https://anilist.co/anime/${item.id}"
        )
    }
}
```

```
// data/metadata/anilist/AniListMetadataProvider.kt
package com.example.catalog.data.metadata.anilist

import com.example.catalog.domain.metadata.*

class AniListMetadataProvider(
    private val api: AniListApi
) : MetadataProvider {

    override val providerId = MetadataProviderId.ANILIST

    override suspend fun search(
        title: String,
        year: Int?,
        type: MetadataMediaType
    ): List<CanonicalMetadata> {
        if (type != MetadataMediaType.ANIME) return emptyList()

        return api.search(title)
            .map(AniListMapper::map)
            .filter { year == null || it.releaseYear == null || it.releaseYear == year }
    }

    override suspend fun getDetails(
        providerItemId: String,
        type: MetadataMediaType
    ): CanonicalMetadata {
        require(type == MetadataMediaType.ANIME)
        return AniListMapper.map(api.details(providerItemId.toInt()))
    }
}
```

AniList documents a normal limit of 90 requests per minute, but its current documentation also warns that the API may temporarily be operating at a lower limit. Respect response headers and back off on HTTP 429 rather than repeatedly retrying.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://github.com\&sz=32)

GitHub



### **6.6 Provider registry and candidate matching**

The registry chooses the right metadata provider based on category.

```
// data/metadata/MetadataProviderRegistry.kt
package com.example.catalog.data.metadata

import com.example.catalog.domain.metadata.*

class MetadataProviderRegistry(
    providers: Set<MetadataProvider>
) {
    private val providers = providers.associateBy { it.providerId }

    fun forType(type: MetadataMediaType): MetadataProvider =
        when (type) {
            MetadataMediaType.MOVIE,
            MetadataMediaType.TV -> requireNotNull(
                providers[MetadataProviderId.TMDB]
            )
            MetadataMediaType.ANIME -> requireNotNull(
                providers[MetadataProviderId.ANILIST]
            )
        }
}
```

Use a conservative matcher. The score is a confidence estimate, not proof of identity.

```
// domain/metadata/MetadataCandidateMatcher.kt
package com.example.catalog.domain.metadata

class MetadataCandidateMatcher {

    fun rank(
        requestedTitle: String,
        requestedYear: Int?,
        requestedType: MetadataMediaType,
        candidates: List<CanonicalMetadata>
    ): List<MetadataCandidate> {
        val expected = normalize(requestedTitle)

        return candidates.mapNotNull { candidate ->
            if (candidate.mediaType != requestedType) {
                return@mapNotNull null
            }

            val actual = normalize(candidate.title)
            val titleScore = similarity(expected, actual)

            val yearScore = when {
                requestedYear == null || candidate.releaseYear == null -> 0.5
                requestedYear == candidate.releaseYear -> 1.0
                kotlin.math.abs(requestedYear - candidate.releaseYear) == 1 -> 0.65
                else -> 0.0
            }

            val score = (titleScore * 0.82) + (yearScore * 0.18)

            val reasons = buildList {
                if (titleScore > 0.9) add("Very similar title")
                if (requestedYear != null &&
                    requestedYear == candidate.releaseYear
                ) add("Release year matches")
                if (candidate.releaseYear == null) add("Year unavailable")
            }

            MetadataCandidate(candidate, score, reasons)
        }.sortedByDescending { it.confidence }
    }

    private fun normalize(value: String): String =
        value.lowercase()
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun similarity(a: String, b: String): Double {
        if (a.isBlank() || b.isBlank()) return 0.0
        if (a == b) return 1.0

        val aTokens = a.split(" ").toSet()
        val bTokens = b.split(" ").toSet()
        val union = aTokens union bTokens

        return if (union.isEmpty()) 0.0
        else (aTokens intersect bTokens).size.toDouble() / union.size
    }
}
```

Recommended matching policy:

| Confidence | Behaviour                                          |
| ---------- | -------------------------------------------------- |
| 0.92–1.00  | Auto-link only if year and category are compatible |
| 0.75–0.91  | Show candidate for user confirmation               |
| Below 0.75 | Keep unlinked and show search results              |

Also use the Phase 4 identity resolver. If it finds a verified external provider ID, that ID should take precedence over title similarity.

### **6.7 Room persistence**

Do not keep overwriting the original `MediaEntity` with every provider response. Store the selected canonical metadata separately, and track which provider supplied it.

```
// data/local/entity/MediaMetadataEntity.kt
package com.example.catalog.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "media_metadata")
data class MediaMetadataEntity(
    @PrimaryKey val mediaId: String,
    val provider: String,
    val providerItemId: String,
    val mediaType: String,
    val title: String,
    val originalTitle: String?,
    val overview: String?,
    val releaseYear: Int?,
    val genresJson: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val rating: Double?,
    val voteCount: Int?,
    val runtimeMinutes: Int?,
    val status: String?,
    val sourceUrl: String,
    val fetchedAtEpochMs: Long
)
```

Track individual field ownership. This prevents a provider with an incomplete response from replacing useful data with null values.

```
// data/local/entity/MetadataFieldSourceEntity.kt
package com.example.catalog.data.local.entity

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "metadata_field_sources",
    primaryKeys = ["mediaId", "fieldName"],
    indices = [Index("mediaId")]
)
data class MetadataFieldSourceEntity(
    val mediaId: String,
    val fieldName: String,
    val provider: String,
    val providerItemId: String,
    val updatedAtEpochMs: Long
)
```

```
// data/local/entity/MetadataCacheEntity.kt
package com.example.catalog.data.local.entity

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "metadata_cache",
    primaryKeys = ["provider", "queryKey", "mediaType"],
    indices = [Index("expiresAtEpochMs")]
)
data class MetadataCacheEntity(
    val provider: String,
    val queryKey: String,
    val mediaType: String,
    val responseJson: String,
    val fetchedAtEpochMs: Long,
    val expiresAtEpochMs: Long
)
```

DAO:

```
// data/local/dao/MetadataDao.kt
package com.example.catalog.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.catalog.data.local.entity.*

@Dao
interface MetadataDao {

    @Query("SELECT * FROM media_metadata WHERE mediaId = :mediaId")
    suspend fun getMetadata(mediaId: String): MediaMetadataEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMetadata(entity: MediaMetadataEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFieldSources(
        entities: List<MetadataFieldSourceEntity>
    )

    @Query("""
        SELECT * FROM metadata_cache
        WHERE provider = :provider
          AND queryKey = :queryKey
          AND mediaType = :mediaType
          AND expiresAtEpochMs > :now
        LIMIT 1
    """)
    suspend fun getValidCache(
        provider: String,
        queryKey: String,
        mediaType: String,
        now: Long
    ): MetadataCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCache(entity: MetadataCacheEntity)

    @Query("DELETE FROM metadata_cache WHERE expiresAtEpochMs <= :now")
    suspend fun deleteExpiredCache(now: Long)
}
```

Add these entities and `MetadataDao` to your existing `CatalogDatabase`. Increment the Room database version and provide a real migration. Do not use destructive migration in production, because it would erase the catalog and library users have already built.

### **6.8 Enrichment repository and use case**

The repository is the boundary between provider APIs and local storage.

```
// domain/metadata/MetadataRepository.kt
package com.example.catalog.domain.metadata

interface MetadataRepository {
    suspend fun getCached(mediaId: String): CanonicalMetadata?
    suspend fun save(mediaId: String, metadata: CanonicalMetadata)
}

interface MetadataSearchRepository {
    suspend fun search(
        title: String,
        year: Int?,
        type: MetadataMediaType
    ): List<CanonicalMetadata>

    suspend fun details(
        providerId: ProviderId,
        type: MetadataMediaType
    ): CanonicalMetadata
}
```

Provider-backed implementation:

```
// data/metadata/MetadataSearchRepositoryImpl.kt
package com.example.catalog.data.metadata

import com.example.catalog.domain.metadata.*

class MetadataSearchRepositoryImpl(
    private val registry: MetadataProviderRegistry
) : MetadataSearchRepository {

    override suspend fun search(
        title: String,
        year: Int?,
        type: MetadataMediaType
    ): List<CanonicalMetadata> =
        registry.forType(type).search(title, year, type)

    override suspend fun details(
        providerId: ProviderId,
        type: MetadataMediaType
    ): CanonicalMetadata {
        require(providerId.provider ==
            registry.forType(type).providerId) {
            "Provider does not match media category"
        }

        return registry.forType(type).getDetails(
            providerItemId = providerId.value,
            type = type
        )
    }
}
```

The use case searches, ranks, and returns candidates. It does not silently attach ambiguous results.

```
// domain/metadata/EnrichMediaUseCase.kt
package com.example.catalog.domain.metadata

sealed interface EnrichmentResult {
    data class Matched(
        val metadata: CanonicalMetadata,
        val confidence: Double
    ) : EnrichmentResult

    data class NeedsReview(
        val candidates: List<MetadataCandidate>
    ) : EnrichmentResult

    data object NoMatch : EnrichmentResult
}

class EnrichMediaUseCase(
    private val searchRepository: MetadataSearchRepository,
    private val metadataRepository: MetadataRepository,
    private val matcher: MetadataCandidateMatcher
) {
    suspend operator fun invoke(
        mediaId: String,
        title: String,
        year: Int?,
        type: MetadataMediaType,
        confirmedProviderId: ProviderId? = null
    ): EnrichmentResult {
        if (confirmedProviderId != null) {
            val details = searchRepository.details(confirmedProviderId, type)
            metadataRepository.save(mediaId, details)

            return EnrichmentResult.Matched(details, 1.0)
        }

        val candidates = searchRepository.search(title, year, type)
        val ranked = matcher.rank(title, year, type, candidates)

        val best = ranked.firstOrNull() ?: return EnrichmentResult.NoMatch
        val second = ranked.getOrNull(1)

        val hasClearLead = second == null ||
            best.confidence - second.confidence >= 0.12

        if (best.confidence >= 0.92 && hasClearLead) {
            val details = searchRepository.details(
                best.metadata.providerId,
                type
            )
            metadataRepository.save(mediaId, details)

            return EnrichmentResult.Matched(details, best.confidence)
        }

        return EnrichmentResult.NeedsReview(ranked.take(5))
    }
}
```

`MetadataRepository` still needs its Room mapper implementation against your existing `MediaEntity` and `MetadataDao`. Keep that implementation transactional: save the canonical metadata and its field-source records together. The exact constructor fields of your existing `MediaEntity` are not present in this conversation, so inventing a mapper for it would produce code that looks complete but does not compile.

### **6.9 Ktor client setup**

Use one configured client, not a new client per API request.

```
// core/network/MetadataHttpClient.kt
package com.example.catalog.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.HttpTimeout
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

fun createMetadataHttpClient(): HttpClient = HttpClient(OkHttp) {
    expectSuccess = true

    install(ContentNegotiation) {
        json(
            Json {
                ignoreUnknownKeys = true
                isLenient = true
                explicitNulls = false
            }
        )
    }

    install(HttpTimeout) {
        requestTimeoutMillis = 20_000
        connectTimeoutMillis = 10_000
        socketTimeoutMillis = 20_000
    }

    install(HttpRequestRetry) {
        retryOnServerErrors(maxRetries = 2)
        retryOnException(maxRetries = 1, retryOnTimeout = true)
        exponentialDelay()
    }
}
```

Do not blindly retry HTTP 429. Add provider-specific backoff based on `Retry-After` and stop retrying when the provider tells you to wait. AniList explicitly documents this response behaviour.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://github.com\&sz=32)

GitHub



**Correction to the AniList request DTO:** GraphQL `Int!` variables must be JSON numbers, not strings. Use `JsonElement` variables:

```
// Replace AniListRequest in AniListDtos.kt
import kotlinx.serialization.json.JsonElement

@Serializable
data class AniListRequest(
    val query: String,
    val variables: Map<String, JsonElement>
)
```

Then update the calls in `AniListApi.kt`:

```
import kotlinx.serialization.json.JsonPrimitive

// Search:
setBody(
    AniListRequest(
        query = searchQuery,
        variables = mapOf("search" to JsonPrimitive(title))
    )
)

// Details:
setBody(
    AniListRequest(
        query = detailsQuery,
        variables = mapOf("id" to JsonPrimitive(id))
    )
)
```

### **6.10 Load TV season and episode metadata**

TMDB's TV details response provides season summaries. Fetch an individual season only when the user opens it, rather than downloading every episode for every TV show during catalog sync.

```
// domain/metadata/LoadSeasonUseCase.kt
package com.example.catalog.domain.metadata

class LoadSeasonUseCase(
    private val api: com.example.catalog.data.metadata.tmdb.TmdbApi
) {
    suspend operator fun invoke(
        tmdbId: String,
        seasonNumber: Int
    ): List<MetadataEpisode> {
        require(seasonNumber >= 0)

        return api.seasonDetails(tmdbId, seasonNumber)
            .episodes
            .map { episode ->
                MetadataEpisode(
                    seasonNumber = seasonNumber,
                    episodeNumber = episode.episodeNumber,
                    name = episode.name,
                    overview = episode.overview,
                    airDate = episode.airDate,
                    stillPath = episode.stillPath?.let {
                        "https://image.tmdb.org/t/p/w500$it"
                    }
                )
            }
    }
}
```

For production, use the TMDB configuration-based image URL builder mentioned above for episode stills too.

### **6.11 Compose metadata review screen**

This screen is for the ambiguous-match case. The user can inspect candidates and explicitly choose the correct metadata record.

```
// feature/metadata/MetadataReviewViewModel.kt
package com.example.catalog.feature.metadata

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.catalog.domain.metadata.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class MetadataReviewUiState(
    val loading: Boolean = false,
    val candidates: List<MetadataCandidate> = emptyList(),
    val selected: MetadataCandidate? = null,
    val error: String? = null,
    val saved: Boolean = false
)

class MetadataReviewViewModel(
    private val searchRepository: MetadataSearchRepository,
    private val matcher: MetadataCandidateMatcher,
    private val metadataRepository: MetadataRepository
) : ViewModel() {

    private val _state = MutableStateFlow(MetadataReviewUiState())
    val state: StateFlow<MetadataReviewUiState> = _state.asStateFlow()

    fun search(
        mediaId: String,
        title: String,
        year: Int?,
        type: MetadataMediaType
    ) {
        viewModelScope.launch {
            _state.value = MetadataReviewUiState(loading = true)

            runCatching {
                val results = searchRepository.search(title, year, type)
                matcher.rank(title, year, type, results)
            }.onSuccess { candidates ->
                _state.value = MetadataReviewUiState(
                    candidates = candidates
                )
            }.onFailure { error ->
                _state.value = MetadataReviewUiState(
                    error = error.message ?: "Metadata search failed"
                )
            }
        }
    }

    fun select(candidate: MetadataCandidate) {
        _state.value = _state.value.copy(selected = candidate)
    }

    fun confirm(mediaId: String) {
        val candidate = _state.value.selected ?: return

        viewModelScope.launch {
            runCatching {
                metadataRepository.save(mediaId, candidate.metadata)
            }.onSuccess {
                _state.value = _state.value.copy(saved = true)
            }.onFailure { error ->
                _state.value = _state.value.copy(
                    error = error.message ?: "Could not save metadata"
                )
            }
        }
    }
}
```

```
// feature/metadata/MetadataReviewScreen.kt
package com.example.catalog.feature.metadata

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.catalog.domain.metadata.MetadataCandidate

@Composable
fun MetadataReviewScreen(
    mediaId: String,
    state: MetadataReviewUiState,
    onSelect: (MetadataCandidate) -> Unit,
    onConfirm: () -> Unit,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text("Confirm metadata", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Choose the matching movie, series, or anime entry.",
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(Modifier.height(16.dp))

        when {
            state.loading -> CircularProgressIndicator()

            state.error != null -> {
                Text(state.error, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onRetry) { Text("Retry") }
            }

            state.saved -> {
                Text("Metadata linked successfully.")
            }

            state.candidates.isEmpty() -> {
                Text("No matching entries found.")
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.candidates) { candidate ->
                        MetadataCandidateRow(
                            candidate = candidate,
                            selected = state.selected == candidate,
                            onClick = { onSelect(candidate) }
                        )
                    }
                }

                Button(
                    onClick = onConfirm,
                    enabled = state.selected != null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Confirm selection")
                }
            }
        }
    }
}

@Composable
private fun MetadataCandidateRow(
    candidate: MetadataCandidate,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        }
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = candidate.metadata.posterUrl,
                contentDescription = "${candidate.metadata.title} poster",
                modifier = Modifier.size(width = 64.dp, height = 92.dp)
            )

            Column(Modifier.weight(1f)) {
                Text(
                    candidate.metadata.title,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "${candidate.metadata.releaseYear ?: "Year unknown"} · " +
                        candidate.metadata.mediaType,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "${(candidate.confidence * 100).toInt()}% match",
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    candidate.metadata.overview.orEmpty(),
                    maxLines = 2,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            RadioButton(
                selected = selected,
                onClick = onClick
            )
        }
    }
}
```

### **6.12 Background enrichment**

Run enrichment through WorkManager, not from a Composable. The worker should receive a local `mediaId`, load the catalog record, determine its category, and invoke `EnrichMediaUseCase`.

```
// feature/metadata/MetadataEnrichmentWorker.kt
package com.example.catalog.feature.metadata

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.catalog.domain.metadata.*

class MetadataEnrichmentWorker(
    context: Context,
    params: WorkerParameters,
    private val enrichMedia: EnrichMediaUseCase,
    private val mediaLookup: MediaLookup
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val mediaId = inputData.getString(KEY_MEDIA_ID)
            ?: return Result.failure()

        val media = mediaLookup.get(mediaId)
            ?: return Result.failure()

        return try {
            when (
                enrichMedia(
                    mediaId = media.id,
                    title = media.title,
                    year = media.year,
                    type = media.metadataType
                )
            ) {
                is EnrichmentResult.Matched,
                is EnrichmentResult.NeedsReview,
                EnrichmentResult.NoMatch -> Result.success()
            }
        } catch (error: Exception) {
            if (runAttemptCount < 3) Result.retry()
            else Result.failure()
        }
    }

    companion object {
        const val KEY_MEDIA_ID = "media_id"
    }
}

data class MediaForEnrichment(
    val id: String,
    val title: String,
    val year: Int?,
    val metadataType: MetadataMediaType
)

interface MediaLookup {
    suspend fun get(mediaId: String): MediaForEnrichment?
}
```

Schedule unique work for each media record to prevent duplicate jobs:

```
// feature/metadata/MetadataWorkScheduler.kt
package com.example.catalog.feature.metadata

import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit

class MetadataWorkScheduler(context: Context) {
    private val workManager = WorkManager.getInstance(context)

    fun enqueue(mediaId: String) {
        val request = OneTimeWorkRequestBuilder<MetadataEnrichmentWorker>()
            .setInputData(
                workDataOf(
                    MetadataEnrichmentWorker.KEY_MEDIA_ID to mediaId
                )
            )
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30,
                TimeUnit.SECONDS
            )
            .build()

        workManager.enqueueUniqueWork(
            "metadata-enrichment-$mediaId",
            ExistingWorkPolicy.KEEP,
            request
        )
    }
}
```

Register the worker using your existing Hilt WorkerFactory integration. The constructor above shows the dependencies, but it will not be instantiated by WorkManager automatically without that integration.

### **6.13 TMDB attribution and app credits**

TMDB requires attribution in your app's About/Credits section, including its approved logo and this notice:

> This product uses the TMDB API but is not endorsed or certified by TMDB.

TMDB also distinguishes non-commercial API use from commercial use, so check its licensing requirements before monetizing the app.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.themoviedb.org\&sz=32)

The Movie Database (TMDB)



Add a dedicated About section:

```
@Composable
fun MetadataCreditsSection() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Metadata providers", style = MaterialTheme.typography.titleMedium)

        Text(
            "This product uses the TMDB API but is not endorsed or certified by TMDB.",
            style = MaterialTheme.typography.bodySmall
        )

        Text(
            "Anime metadata provided by AniList.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
```

Use the official TMDB logo asset in the actual About screen. The text alone does not satisfy the logo requirement.

### **6.14 Required tests**

At minimum, add tests for matching, mapping, and provider failures:

```
// test/MetadataCandidateMatcherTest.kt
package com.example.catalog

import com.example.catalog.domain.metadata.*
import org.junit.Assert.*
import org.junit.Test

class MetadataCandidateMatcherTest {

    private val matcher = MetadataCandidateMatcher()

    private fun candidate(
        title: String,
        year: Int,
        type: MetadataMediaType = MetadataMediaType.MOVIE
    ) = CanonicalMetadata(
        providerId = ProviderId(MetadataProviderId.TMDB, "123"),
        mediaType = type,
        title = title,
        originalTitle = null,
        overview = null,
        releaseYear = year,
        genres = emptyList(),
        posterUrl = null,
        backdropUrl = null,
        rating = null,
        voteCount = null,
        runtimeMinutes = null,
        status = null,
        seasons = emptyList(),
        episodes = emptyList(),
        cast = emptyList(),
        sourceUrl = "https://example.com"
    )

    @Test
    fun `exact title and year ranks first`() {
        val result = matcher.rank(
            "Dune",
            2021,
            MetadataMediaType.MOVIE,
            listOf(
                candidate("Dune", 2021),
                candidate("Dune", 1984)
            )
        )

        assertEquals(2021, result.first().metadata.releaseYear)
        assertTrue(result.first().confidence > result.last().confidence)
    }

    @Test
    fun `category mismatch is excluded`() {
        val result = matcher.rank(
            "Example",
            2024,
            MetadataMediaType.MOVIE,
            listOf(candidate("Example", 2024, MetadataMediaType.TV))
        )

        assertTrue(result.isEmpty())
    }

    @Test
    fun `unrelated title receives low confidence`() {
        val result = matcher.rank(
            "Interstellar",
            2014,
            MetadataMediaType.MOVIE,
            listOf(candidate("Finding Nemo", 2003))
        )

        assertTrue(result.first().confidence < 0.75)
    }
}
```

Also test these cases in your provider and repository modules:

- TMDB returns an empty search result.
- TMDB returns HTTP 401 or 404.
- AniList returns a GraphQL `errors` response.
- AniList returns HTTP 429 and the client respects retry delay.
- A provider response omits its poster or overview.
- Two candidates have almost identical confidence.
- A manually confirmed provider ID is saved correctly.
- A failed metadata refresh does not erase previously saved metadata.
- A stale cache entry is refreshed.

### **Phase 6 completion checklist**

- TMDB movie and TV search works.
- TMDB details, genres, cast, seasons, and individual season episodes work.
- AniList anime search and details work.
- Provider IDs are stored independently from release IDs.
- Candidate matching checks title, year, and category.
- Ambiguous matches require confirmation.
- Metadata and field provenance are persisted.
- Cache expiration and provider backoff are implemented.
- Room migration preserves existing catalog data.
- TMDB attribution and logo are included.
- Tests cover provider errors and ambiguous matches.

**Phase 6 architecture:**

**Catalog media record**

Title · year · category · local ID

**Metadata provider registry**

**TMDB**

Movies · TV

**AniList**

Anime

**Candidate matcher**

Confidence · year · title · category

**Canonical metadata + provenance**

Room · cache · provider IDs · artwork

### **What comes next: Phase 7, Personal Library**

Phase 7 connects the metadata catalog to actual user activity:

1. Watchlist, favorites, watched, and currently watching.
2. Per-episode watch status and playback progress.
3. Continue Watching with resume timestamps.
4. Custom collections and user-defined categories.
5. Recently viewed and recently played history.
6. Recommendations based on genres and user activity.
7. Local library import using Android Storage Access Framework.
8. Backup and restore of user library data.

The important separation is that **catalog metadata is shared, but watch history and personal collections belong to each user**. That keeps the data model ready for multi-profile support later.
# **Phase 7: Personal Library and Watch Tracking**

Now we connect the discovery catalog to the user's personal library. This is where the app becomes more than a metadata browser.

The library must support multiple profiles in the future, offline access, episode-level tracking, resume playback, custom collections, and backup/restore.

**Architecture decision:** keep catalog records separate from user activity. A movie or anime is one catalog item, but each user's watchlist, progress, favorites, and collections are independent records.

## **7.1 Feature structure**

```
feature/
├── library/
│   ├── LibraryScreen.kt
│   ├── LibraryViewModel.kt
│   ├── LibraryUiState.kt
│   └── LibraryFilter.kt
├── watchlist/
│   ├── WatchlistScreen.kt
│   └── WatchlistViewModel.kt
├── history/
│   ├── ContinueWatchingScreen.kt
│   └── HistoryViewModel.kt
├── collections/
│   ├── CollectionsScreen.kt
│   └── CollectionDetailScreen.kt
├── progress/
│   ├── WatchProgressRepository.kt
│   └── PlaybackProgressViewModel.kt
└── backup/
    ├── LibraryBackup.kt
    └── LibraryRestore.kt

domain/
└── library/
    ├── LibraryItem.kt
    ├── WatchStatus.kt
    ├── WatchProgress.kt
    ├── Collection.kt
    └── LibraryRepository.kt

data/
└── library/
    ├── LibraryRepositoryImpl.kt
    └── local/
        ├── LibraryDao.kt
        └── LibraryEntities.kt
```

## **7.2 Domain models**

```
// domain/library/LibraryModels.kt
package com.example.catalog.domain.library

enum class WatchStatus {
    PLAN_TO_WATCH,
    WATCHING,
    COMPLETED,
    ON_HOLD,
    DROPPED
}

enum class LibrarySort {
    RECENTLY_ADDED,
    RECENTLY_UPDATED,
    TITLE,
    RELEASE_YEAR,
    RATING
}

data class LibraryItem(
    val id: String,
    val mediaId: String,
    val status: WatchStatus,
    val favorite: Boolean,
    val addedAt: Long,
    val updatedAt: Long
)

data class WatchProgress(
    val mediaId: String,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val positionMs: Long,
    val durationMs: Long,
    val completed: Boolean,
    val updatedAt: Long
) {
    val progressPercent: Float
        get() = if (durationMs <= 0L) 0f
        else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

data class UserCollection(
    val id: String,
    val name: String,
    val description: String?,
    val createdAt: Long,
    val itemCount: Int
)
```

## **7.3 Room entities**

Use a `profileId` now, even if the first version has only one profile. Retrofitting profile ownership after users have accumulated data is a thoroughly avoidable headache.

```
// data/library/local/LibraryEntities.kt
package com.example.catalog.data.library.local

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "user_library",
    primaryKeys = ["profileId", "mediaId"],
    indices = [
        Index(value = ["profileId", "status"]),
        Index(value = ["profileId", "favorite"]),
        Index(value = ["profileId", "updatedAt"])
    ]
)
data class LibraryItemEntity(
    val profileId: String,
    val mediaId: String,
    val status: String,
    val favorite: Boolean,
    val addedAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "watch_progress",
    primaryKeys = [
        "profileId",
        "mediaId",
        "seasonNumber",
        "episodeNumber"
    ],
    indices = [
        Index(value = ["profileId", "updatedAt"]),
        Index(value = ["profileId", "completed"])
    ]
)
data class WatchProgressEntity(
    val profileId: String,
    val mediaId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val positionMs: Long,
    val durationMs: Long,
    val completed: Boolean,
    val updatedAt: Long
)

@Entity(
    tableName = "user_collections",
    primaryKeys = ["profileId", "collectionId"],
    indices = [Index(value = ["profileId", "name"], unique = true)]
)
data class CollectionEntity(
    val profileId: String,
    val collectionId: String,
    val name: String,
    val description: String?,
    val createdAt: Long
)

@Entity(
    tableName = "collection_items",
    primaryKeys = ["profileId", "collectionId", "mediaId"],
    indices = [
        Index(value = ["profileId", "mediaId"]),
        Index(value = ["profileId", "collectionId"])
    ]
)
data class CollectionItemEntity(
    val profileId: String,
    val collectionId: String,
    val mediaId: String,
    val addedAt: Long
)

@Entity(
    tableName = "watch_history",
    indices = [
        Index(value = ["profileId", "playedAt"]),
        Index(value = ["profileId", "mediaId"])
    ]
)
data class WatchHistoryEntity(
    @androidx.room.PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val profileId: String,
    val mediaId: String,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val playedAt: Long,
    val positionMs: Long,
    val durationMs: Long,
    val playbackSource: String
)
```

**Important:** the `WatchProgressEntity` primary key uses season and episode numbers. For movies, store `0` and `0`. This avoids nullable columns in a composite primary key, which can behave unexpectedly in SQLite.

For production, add foreign keys to your existing catalog `MediaEntity` and profile entity. If you already support episode IDs, prefer stable episode IDs over season/episode number pairs.

## **7.4 DAO**

```
// data/library/local/LibraryDao.kt
package com.example.catalog.data.library.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {

    @Query("""
        SELECT * FROM user_library
        WHERE profileId = :profileId
          AND mediaId = :mediaId
        LIMIT 1
    """)
    suspend fun getItem(
        profileId: String,
        mediaId: String
    ): LibraryItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItem(item: LibraryItemEntity)

    @Query("""
        DELETE FROM user_library
        WHERE profileId = :profileId
          AND mediaId = :mediaId
    """)
    suspend fun removeItem(profileId: String, mediaId: String)

    @Query("""
        SELECT * FROM user_library
        WHERE profileId = :profileId
        ORDER BY updatedAt DESC
    """)
    fun observeLibrary(profileId: String): Flow<List<LibraryItemEntity>>

    @Query("""
        SELECT * FROM user_library
        WHERE profileId = :profileId
          AND status = :status
        ORDER BY updatedAt DESC
    """)
    fun observeByStatus(
        profileId: String,
        status: String
    ): Flow<List<LibraryItemEntity>>

    @Query("""
        SELECT * FROM user_library
        WHERE profileId = :profileId
          AND favorite = 1
        ORDER BY updatedAt DESC
    """)
    fun observeFavorites(profileId: String): Flow<List<LibraryItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProgress(progress: WatchProgressEntity)

    @Query("""
        SELECT * FROM watch_progress
        WHERE profileId = :profileId
          AND mediaId = :mediaId
        ORDER BY seasonNumber, episodeNumber
    """)
    fun observeProgress(
        profileId: String,
        mediaId: String
    ): Flow<List<WatchProgressEntity>>

    @Query("""
        SELECT * FROM watch_progress
        WHERE profileId = :profileId
          AND completed = 0
          AND positionMs > 0
        ORDER BY updatedAt DESC
        LIMIT :limit
    """)
    fun observeContinueWatching(
        profileId: String,
        limit: Int
    ): Flow<List<WatchProgressEntity>>

    @Insert
    suspend fun insertHistory(history: WatchHistoryEntity)

    @Query("""
        SELECT * FROM watch_history
        WHERE profileId = :profileId
        ORDER BY playedAt DESC
        LIMIT :limit
    """)
    fun observeHistory(
        profileId: String,
        limit: Int
    ): Flow<List<WatchHistoryEntity>>

    @Query("""
        DELETE FROM watch_history
        WHERE profileId = :profileId
    """)
    suspend fun clearHistory(profileId: String)

    @Query("""
        UPDATE watch_progress
        SET completed = 1,
            positionMs = durationMs,
            updatedAt = :now
        WHERE profileId = :profileId
          AND mediaId = :mediaId
          AND seasonNumber = :season
          AND episodeNumber = :episode
    """)
    suspend fun markEpisodeCompleted(
        profileId: String,
        mediaId: String,
        season: Int,
        episode: Int,
        now: Long
    )
}
```

Collection DAO:

```
// data/library/local/CollectionDao.kt
package com.example.catalog.data.library.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface CollectionDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun create(collection: CollectionEntity)

    @Query("""
        SELECT * FROM user_collections
        WHERE profileId = :profileId
        ORDER BY createdAt DESC
    """)
    fun observeCollections(profileId: String): Flow<List<CollectionEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addItem(item: CollectionItemEntity)

    @Query("""
        DELETE FROM collection_items
        WHERE profileId = :profileId
          AND collectionId = :collectionId
          AND mediaId = :mediaId
    """)
    suspend fun removeItem(
        profileId: String,
        collectionId: String,
        mediaId: String
    )

    @Query("""
        SELECT * FROM collection_items
        WHERE profileId = :profileId
          AND collectionId = :collectionId
        ORDER BY addedAt DESC
    """)
    fun observeItems(
        profileId: String,
        collectionId: String
    ): Flow<List<CollectionItemEntity>>

    @Query("""
        DELETE FROM user_collections
        WHERE profileId = :profileId
          AND collectionId = :collectionId
    """)
    suspend fun deleteCollection(
        profileId: String,
        collectionId: String
    )
}
```

Add all five entities and both DAOs to your existing Room database. Increment the version and create a migration. Add foreign keys after matching the actual table and column names in your existing database.

## **7.5 Repository contract**

```
// domain/library/LibraryRepository.kt
package com.example.catalog.domain.library

import kotlinx.coroutines.flow.Flow

interface LibraryRepository {

    fun observeLibrary(profileId: String): Flow<List<LibraryItem>>

    fun observeByStatus(
        profileId: String,
        status: WatchStatus
    ): Flow<List<LibraryItem>>

    fun observeFavorites(profileId: String): Flow<List<LibraryItem>>

    suspend fun add(
        profileId: String,
        mediaId: String,
        status: WatchStatus = WatchStatus.PLAN_TO_WATCH
    )

    suspend fun setStatus(
        profileId: String,
        mediaId: String,
        status: WatchStatus
    )

    suspend fun setFavorite(
        profileId: String,
        mediaId: String,
        favorite: Boolean
    )

    suspend fun remove(profileId: String, mediaId: String)
}
```

Implementation:

```
// data/library/LibraryRepositoryImpl.kt
package com.example.catalog.data.library

import com.example.catalog.data.library.local.LibraryDao
import com.example.catalog.data.library.local.LibraryItemEntity
import com.example.catalog.domain.library.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class LibraryRepositoryImpl(
    private val dao: LibraryDao
) : LibraryRepository {

    override fun observeLibrary(
        profileId: String
    ): Flow<List<LibraryItem>> =
        dao.observeLibrary(profileId).map { rows ->
            rows.map { it.toDomain() }
        }

    override fun observeByStatus(
        profileId: String,
        status: WatchStatus
    ): Flow<List<LibraryItem>> =
        dao.observeByStatus(profileId, status.name).map { rows ->
            rows.map { it.toDomain() }
        }

    override fun observeFavorites(
        profileId: String
    ): Flow<List<LibraryItem>> =
        dao.observeFavorites(profileId).map { rows ->
            rows.map { it.toDomain() }
        }

    override suspend fun add(
        profileId: String,
        mediaId: String,
        status: WatchStatus
    ) {
        val now = System.currentTimeMillis()
        val existing = dao.getItem(profileId, mediaId)

        dao.upsertItem(
            LibraryItemEntity(
                profileId = profileId,
                mediaId = mediaId,
                status = status.name,
                favorite = existing?.favorite ?: false,
                addedAt = existing?.addedAt ?: now,
                updatedAt = now
            )
        )
    }

    override suspend fun setStatus(
        profileId: String,
        mediaId: String,
        status: WatchStatus
    ) {
        val existing = dao.getItem(profileId, mediaId) ?: return
        dao.upsertItem(
            existing.copy(
                status = status.name,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    override suspend fun setFavorite(
        profileId: String,
        mediaId: String,
        favorite: Boolean
    ) {
        val existing = dao.getItem(profileId, mediaId)
            ?: LibraryItemEntity(
                profileId = profileId,
                mediaId = mediaId,
                status = WatchStatus.PLAN_TO_WATCH.name,
                favorite = favorite,
                addedAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )

        dao.upsertItem(
            existing.copy(
                favorite = favorite,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    override suspend fun remove(profileId: String, mediaId: String) {
        dao.removeItem(profileId, mediaId)
    }

    private fun LibraryItemEntity.toDomain() = LibraryItem(
        id = "$profileId:$mediaId",
        mediaId = mediaId,
        status = WatchStatus.valueOf(status),
        favorite = favorite,
        addedAt = addedAt,
        updatedAt = updatedAt
    )
}
```

## **7.6 Playback progress tracking**

This repository is called by your player integration. It stores resume position independently for each episode.

```
// domain/library/PlaybackRepository.kt
package com.example.catalog.domain.library

import kotlinx.coroutines.flow.Flow

interface PlaybackRepository {
    fun observeProgress(
        profileId: String,
        mediaId: String
    ): Flow<List<WatchProgress>>

    fun observeContinueWatching(
        profileId: String,
        limit: Int = 20
    ): Flow<List<WatchProgress>>

    suspend fun saveProgress(
        profileId: String,
        mediaId: String,
        season: Int?,
        episode: Int?,
        positionMs: Long,
        durationMs: Long
    )

    suspend fun markCompleted(
        profileId: String,
        mediaId: String,
        season: Int?,
        episode: Int?
    )
}
```

```
// data/library/PlaybackRepositoryImpl.kt
package com.example.catalog.data.library

import androidx.room.withTransaction
import com.example.catalog.data.library.local.*
import com.example.catalog.domain.library.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class PlaybackRepositoryImpl(
    private val dao: LibraryDao,
    private val database: CatalogDatabase
) : PlaybackRepository {

    override fun observeProgress(
        profileId: String,
        mediaId: String
    ): Flow<List<WatchProgress>> =
        dao.observeProgress(profileId, mediaId).map { rows ->
            rows.map { it.toDomain() }
        }

    override fun observeContinueWatching(
        profileId: String,
        limit: Int
    ): Flow<List<WatchProgress>> =
        dao.observeContinueWatching(profileId, limit).map { rows ->
            rows.map { it.toDomain() }
        }

    override suspend fun saveProgress(
        profileId: String,
        mediaId: String,
        season: Int?,
        episode: Int?,
        positionMs: Long,
        durationMs: Long
    ) {
        require(positionMs >= 0)
        require(durationMs >= 0)

        val safePosition = positionMs.coerceAtMost(durationMs)
        val completed = durationMs > 0 &&
            safePosition >= durationMs * 0.95

        val seasonKey = season ?: 0
        val episodeKey = episode ?: 0
        val now = System.currentTimeMillis()

        database.withTransaction {
            dao.saveProgress(
                WatchProgressEntity(
                    profileId = profileId,
                    mediaId = mediaId,
                    seasonNumber = seasonKey,
                    episodeNumber = episodeKey,
                    positionMs = safePosition,
                    durationMs = durationMs,
                    completed = completed,
                    updatedAt = now
                )
            )

            dao.insertHistory(
                WatchHistoryEntity(
                    profileId = profileId,
                    mediaId = mediaId,
                    seasonNumber = season,
                    episodeNumber = episode,
                    playedAt = now,
                    positionMs = safePosition,
                    durationMs = durationMs,
                    playbackSource = "LOCAL_OR_AUTHORIZED"
                )
            )
        }
    }

    override suspend fun markCompleted(
        profileId: String,
        mediaId: String,
        season: Int?,
        episode: Int?
    ) {
        dao.markEpisodeCompleted(
            profileId = profileId,
            mediaId = mediaId,
            season = season ?: 0,
            episode = episode ?: 0,
            now = System.currentTimeMillis()
        )
    }

    private fun WatchProgressEntity.toDomain() = WatchProgress(
        mediaId = mediaId,
        seasonNumber = seasonNumber.takeIf { it > 0 },
        episodeNumber = episodeNumber.takeIf { it > 0 },
        positionMs = positionMs,
        durationMs = durationMs,
        completed = completed,
        updatedAt = updatedAt
    )
}
```

**Performance rule:** do not write to Room every frame. Save progress every 10–15 seconds, when playback pauses, when the app goes to background, and when playback ends. The player should also restore the saved position when reopening the same item.

## **7.7 Media3 player integration**

This example handles user-owned local files or authorized playback URLs.

```
// feature/player/LocalPlayerScreen.kt
package com.example.catalog.feature.player

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.compose.ui.viewinterop.AndroidView

@Composable
fun LocalPlayerScreen(
    mediaUri: Uri,
    resumePositionMs: Long,
    onProgress: (positionMs: Long, durationMs: Long) -> Unit,
    onPlaybackEnded: () -> Unit
) {
    val context = LocalContext.current

    val player = remember(mediaUri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(mediaUri))
            prepare()
            seekTo(resumePositionMs)
            playWhenReady = true
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    onPlaybackEnded()
                }
            }
        }

        player.addListener(listener)

        onDispose {
            player.removeListener(listener)
            onProgress(
                player.currentPosition.coerceAtLeast(0),
                player.duration.takeIf { it > 0 } ?: 0L
            )
            player.release()
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                this.player = player
                useController = true
            }
        },
        update = { it.player = player }
    )
}
```

This composable intentionally does not write progress on a timer. Use a lifecycle-aware player controller or ViewModel to periodically save progress and stop writes when the player is released. The `onProgress` callback here is a final checkpoint.

## **7.8 Collections**

```
// domain/library/CollectionRepository.kt
package com.example.catalog.domain.library

import kotlinx.coroutines.flow.Flow

interface CollectionRepository {
    fun observeCollections(profileId: String): Flow<List<UserCollection>>

    suspend fun create(
        profileId: String,
        name: String,
        description: String?
    )

    suspend fun addItem(
        profileId: String,
        collectionId: String,
        mediaId: String
    )

    suspend fun removeItem(
        profileId: String,
        collectionId: String,
        mediaId: String
    )
}
```

```
// data/library/CollectionRepositoryImpl.kt
package com.example.catalog.data.library

import com.example.catalog.data.library.local.*
import com.example.catalog.domain.library.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class CollectionRepositoryImpl(
    private val dao: CollectionDao
) : CollectionRepository {

    override fun observeCollections(
        profileId: String
    ): Flow<List<UserCollection>> =
        dao.observeCollections(profileId).map { rows ->
            rows.map {
                UserCollection(
                    id = it.collectionId,
                    name = it.name,
                    description = it.description,
                    createdAt = it.createdAt,
                    itemCount = 0
                )
            }
        }

    override suspend fun create(
        profileId: String,
        name: String,
        description: String?
    ) {
        val cleanName = name.trim()
        require(cleanName.isNotBlank())
        require(cleanName.length <= 50)

        dao.create(
            CollectionEntity(
                profileId = profileId,
                collectionId = UUID.randomUUID().toString(),
                name = cleanName,
                description = description?.trim()?.take(200),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    override suspend fun addItem(
        profileId: String,
        collectionId: String,
        mediaId: String
    ) {
        dao.addItem(
            CollectionItemEntity(
                profileId = profileId,
                collectionId = collectionId,
                mediaId = mediaId,
                addedAt = System.currentTimeMillis()
            )
        )
    }

    override suspend fun removeItem(
        profileId: String,
        collectionId: String,
        mediaId: String
    ) {
        dao.removeItem(profileId, collectionId, mediaId)
    }
}
```

For the collection count, use a Room query with `LEFT JOIN` and `COUNT`. Do not leave `itemCount = 0` in the production mapper.

## **7.9 Library ViewModel**

```
// feature/library/LibraryViewModel.kt
package com.example.catalog.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.catalog.domain.library.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class LibraryUiState(
    val items: List<LibraryItem> = emptyList(),
    val selectedStatus: WatchStatus? = null,
    val loading: Boolean = true,
    val error: String? = null
)

class LibraryViewModel(
    private val repository: LibraryRepository,
    private val profileId: String
) : ViewModel() {

    private val selectedStatus = MutableStateFlow<WatchStatus?>(null)

    val state: StateFlow<LibraryUiState> =
        selectedStatus.flatMapLatest { status ->
            val source = if (status == null) {
                repository.observeLibrary(profileId)
            } else {
                repository.observeByStatus(profileId, status)
            }

            source.map { items ->
                LibraryUiState(
                    items = items,
                    selectedStatus = status,
                    loading = false
                )
            }
        }.catch { error ->
            emit(
                LibraryUiState(
                    loading = false,
                    error = error.message ?: "Could not load library"
                )
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            LibraryUiState()
        )

    fun filter(status: WatchStatus?) {
        selectedStatus.value = status
    }

    fun changeStatus(mediaId: String, status: WatchStatus) {
        viewModelScope.launch {
            repository.setStatus(profileId, mediaId, status)
        }
    }

    fun remove(mediaId: String) {
        viewModelScope.launch {
            repository.remove(profileId, mediaId)
        }
    }

    fun toggleFavorite(item: LibraryItem) {
        viewModelScope.launch {
            repository.setFavorite(
                profileId,
                item.mediaId,
                !item.favorite
            )
        }
    }
}
```

## **7.10 Library Compose screen**

```
// feature/library/LibraryScreen.kt
package com.example.catalog.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.catalog.domain.library.*

@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onFilter: (WatchStatus?) -> Unit,
    onOpenMedia: (String) -> Unit,
    onFavorite: (LibraryItem) -> Unit,
    onRemove: (String) -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Text(
            "My Library",
            style = MaterialTheme.typography.headlineMedium
        )

        Spacer(Modifier.height(12.dp))

        LibraryFilterRow(
            selected = state.selectedStatus,
            onSelect = onFilter
        )

        Spacer(Modifier.height(12.dp))

        when {
            state.loading -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            state.error != null -> {
                Text(
                    state.error,
                    color = MaterialTheme.colorScheme.error
                )
            }

            state.items.isEmpty() -> {
                Text(
                    "Your library is empty. Add something from Discovery."
                )
            }

            else -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.items, key = { it.mediaId }) { item ->
                        LibraryRow(
                            item = item,
                            onClick = { onOpenMedia(item.mediaId) },
                            onFavorite = { onFavorite(item) },
                            onRemove = { onRemove(item.mediaId) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryFilterRow(
    selected: WatchStatus?,
    onSelect: (WatchStatus?) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = selected == null,
            onClick = { onSelect(null) },
            label = { Text("All") }
        )

        WatchStatus.entries.forEach { status ->
            FilterChip(
                selected = selected == status,
                onClick = { onSelect(status) },
                label = {
                    Text(status.name.replace("_", " "))
                }
            )
        }
    }
}

@Composable
private fun LibraryRow(
    item: LibraryItem,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(item.mediaId, style = MaterialTheme.typography.titleMedium)
                Text(
                    item.status.name.replace("_", " "),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            TextButton(onClick = onFavorite) {
                Text(if (item.favorite) "♥" else "♡")
            }

            TextButton(onClick = onRemove) {
                Text("Remove")
            }
        }
    }
}
```

This is a functional data-driven screen skeleton. Replace the `mediaId` label with a join to your canonical `MediaEntity` so the user sees the real title and poster.

## **7.11 Backup and restore**

Use JSON for portability. The backup contains user-specific data, not the entire metadata catalog or provider API credentials.

```
// feature/backup/LibraryBackupModels.kt
package com.example.catalog.feature.backup

import kotlinx.serialization.Serializable

@Serializable
data class LibraryBackup(
    val schemaVersion: Int = 1,
    val exportedAt: Long,
    val profileId: String,
    val library: List<BackupLibraryItem>,
    val progress: List<BackupProgress>,
    val collections: List<BackupCollection>,
    val collectionItems: List<BackupCollectionItem>
)

@Serializable
data class BackupLibraryItem(
    val mediaId: String,
    val status: String,
    val favorite: Boolean,
    val addedAt: Long,
    val updatedAt: Long
)

@Serializable
data class BackupProgress(
    val mediaId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val positionMs: Long,
    val durationMs: Long,
    val completed: Boolean,
    val updatedAt: Long
)

@Serializable
data class BackupCollection(
    val collectionId: String,
    val name: String,
    val description: String?,
    val createdAt: Long
)

@Serializable
data class BackupCollectionItem(
    val collectionId: String,
    val mediaId: String,
    val addedAt: Long
)
```

Export with Android's Storage Access Framework. This allows the user to choose where to save the file without requesting broad filesystem permissions.

```
// feature/backup/LibraryBackupCodec.kt
package com.example.catalog.feature.backup

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class LibraryBackupCodec {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = false
    }

    fun encode(backup: LibraryBackup): String =
        json.encodeToString(backup)

    fun decode(content: String): LibraryBackup =
        json.decodeFromString(content).also {
            require(it.schemaVersion == 1) {
                "Unsupported backup schema"
            }
        }
}
```

Connect it to `CreateDocument("application/json")` and write the resulting string to the returned URI using `ContentResolver.openOutputStream(uri)`. For restore, use `OpenDocument()` and validate the entire backup before starting a Room transaction.

**Restore safeguards:**

- Validate schema version and maximum file size.
- Reject invalid statuses and negative progress values.
- Do not trust imported profile IDs. Restore into the currently selected profile.
- Preserve catalog items that are missing locally, but mark them as unresolved.
- Offer merge or replace mode.
- Do not delete existing library data until the import has been validated.

## **7.12 Important fixes before calling Phase 7 complete**

1. Add catalog joins so library rows display real titles and posters.
2. Add collection counts with SQL aggregation.
3. Add foreign keys and indexes.
4. Save playback progress on pause, background, and periodic checkpoints.
5. Avoid duplicate watch-history rows by adding a deliberate session model or limiting history insertion frequency.
6. Ensure `remove()` does not accidentally delete watch history or progress unless the user explicitly chooses that.
7. Use a stable profile ID from your profile/session system, not a hardcoded string.
8. Add migration and backup/restore tests.

## **Phase 7 test checklist**

```
Library
  [ ] Add a movie to watchlist
  [ ] Change status to watching
  [ ] Mark as completed
  [ ] Toggle favorite
  [ ] Remove from library

Progress
  [ ] Save movie resume position
  [ ] Save individual episode progress
  [ ] Restore last position
  [ ] Mark episode completed
  [ ] Continue Watching excludes completed items

Collections
  [ ] Create collection
  [ ] Reject empty and duplicate names
  [ ] Add and remove media
  [ ] Correct item count

Backup
  [ ] Export JSON
  [ ] Import valid backup
  [ ] Reject invalid JSON
  [ ] Reject unsupported schema
  [ ] Merge without duplicate records
  [ ] Restore into active profile
```

## **Next: Phase 8, Source Management**

Phase 8 builds the control center for your catalog providers:

- Source registry and enable/disable controls.
- Provider configuration and capability declarations.
- Sync history, last successful sync, and error states.
- Per-provider rate limits and concurrency limits.
- Persistent cursors and pagination.
- Retry/backoff and provider health.
- Source attribution and item provenance.
- Safe URL validation and source policy enforcement.

This will connect the provider adapters from earlier phases into one manageable ingestion system, instead of scattering provider-specific logic throughout the app.
# **Phase 8: Source Management and Catalog Synchronization**

This phase turns your individual catalog adapters into a managed ingestion system.

The app should be able to enable or disable sources, configure supported categories, sync incrementally, handle rate limits, resume pagination, record errors, and show provider health.

One important boundary: source adapters should use documented APIs, feeds, or explicitly authorized integrations. This phase does not implement scraping protected pages, bypassing anti-bot controls, or extracting unauthorized torrent and streaming links.

## **8.1 Architecture**

```
feature/sources/
├── SourcesScreen.kt
├── SourceDetailsScreen.kt
├── SourceViewModel.kt
├── SourceSyncHistoryScreen.kt
└── SourceHealthScreen.kt

domain/source/
├── CatalogSource.kt
├── SourceModels.kt
├── SourceRepository.kt
├── SourceSyncCoordinator.kt
├── SourcePolicy.kt
└── SourceUrlValidator.kt

data/source/
├── SourceRegistryImpl.kt
├── SourceRepositoryImpl.kt
├── SourceSyncRepositoryImpl.kt
├── SourceRateLimiter.kt
└── local/
    ├── SourceDao.kt
    └── SourceEntities.kt

worker/
└── SourceSyncWorker.kt
```

The data flow:

**Source registry**

Enabled sources · capabilities · configuration

**Sync coordinator**

Concurrency · rate limits · scheduling

**Provider A**

Authorized API/feed

**Provider B**

Authorized API/feed

**Validation and normalization**

Schema · URLs · identity · metadata

**Catalog ingestion + sync history**

## **8.2 Source domain models**

```
// domain/source/SourceModels.kt
package com.example.catalog.domain.source

enum class SourceType {
    REST_API,
    GRAPHQL_API,
    RSS,
    LOCAL_LIBRARY
}

enum class SourceHealth {
    UNKNOWN,
    HEALTHY,
    DEGRADED,
    UNAVAILABLE,
    DISABLED
}

enum class SyncStatus {
    QUEUED,
    RUNNING,
    SUCCESS,
    PARTIAL_SUCCESS,
    FAILED,
    CANCELLED
}

enum class SourceCategory {
    MOVIE,
    TV,
    ANIME,
    DOCUMENTARY,
    LOCAL
}

data class SourceCapabilities(
    val categories: Set<SourceCategory>,
    val supportsPagination: Boolean,
    val supportsIncrementalSync: Boolean,
    val supportsSearch: Boolean,
    val supportsArtwork: Boolean,
    val supportsTechnicalMetadata: Boolean
)

data class SourceConfiguration(
    val sourceId: String,
    val enabled: Boolean,
    val priority: Int,
    val selectedCategories: Set<SourceCategory>,
    val syncIntervalMinutes: Long,
    val maxConcurrentRequests: Int
)

data class SourceStatus(
    val sourceId: String,
    val health: SourceHealth,
    val lastSyncAt: Long?,
    val lastSuccessAt: Long?,
    val lastError: String?,
    val consecutiveFailures: Int
)

data class SourceSyncSummary(
    val sourceId: String,
    val status: SyncStatus,
    val discovered: Int,
    val inserted: Int,
    val updated: Int,
    val duplicates: Int,
    val rejected: Int,
    val startedAt: Long,
    val completedAt: Long?,
    val errorMessage: String?
)
```

## **8.3 Source adapter contract**

The adapter should not know about Compose, Room, or WorkManager. Its job is to fetch and map provider records.

```
// domain/source/CatalogSource.kt
package com.example.catalog.domain.source

import com.example.catalog.domain.model.ParsedRelease

data class SourceRequest(
    val query: String?,
    val category: SourceCategory?,
    val cursor: String?,
    val pageSize: Int
)

data class SourcePage(
    val items: List<ParsedRelease>,
    val nextCursor: String?,
    val hasMore: Boolean
)

interface CatalogSource {
    val sourceId: String
    val sourceType: SourceType
    val capabilities: SourceCapabilities

    suspend fun fetch(request: SourceRequest): SourcePage

    suspend fun healthCheck(): SourceHealth
}
```

The `ParsedRelease` type comes from the earlier ingestion phases. If your existing model has a different name, adapt the contract rather than introducing a second release model.

## **8.4 Source registry**

```
// data/source/SourceRegistry.kt
package com.example.catalog.data.source

import com.example.catalog.domain.source.CatalogSource

class SourceRegistry(
    sources: Set<CatalogSource>
) {
    private val sourceMap = sources.associateBy { it.sourceId }

    init {
        require(sourceMap.size == sources.size) {
            "Duplicate source IDs detected"
        }
    }

    fun get(sourceId: String): CatalogSource? =
        sourceMap[sourceId]

    fun all(): List<CatalogSource> =
        sourceMap.values.sortedBy { it.sourceId }

    fun enabled(
        configurations: List<SourceConfigurationEntity>
    ): List<CatalogSource> {
        val enabledIds = configurations
            .filter { it.enabled }
            .map { it.sourceId }
            .toSet()

        return sourceMap.values.filter { it.sourceId in enabledIds }
    }
}
```

This registry is deliberately separate from user configuration. An installed adapter is not automatically enabled.

## **8.5 Room persistence**

Persist source configuration and sync state. Without persisted cursors, every sync starts from the beginning after an app restart, which is an impressive way to waste bandwidth.

```
// data/source/local/SourceEntities.kt
package com.example.catalog.data.source.local

import androidx.room.Entity
import androidx.room.Index

@Entity(tableName = "source_configurations")
data class SourceConfigurationEntity(
    @androidx.room.PrimaryKey
    val sourceId: String,
    val enabled: Boolean,
    val priority: Int,
    val categoriesJson: String,
    val syncIntervalMinutes: Long,
    val maxConcurrentRequests: Int,
    val updatedAt: Long
)

@Entity(tableName = "source_sync_state")
data class SourceSyncStateEntity(
    @androidx.room.PrimaryKey
    val sourceId: String,
    val cursor: String?,
    val lastSyncAt: Long?,
    val lastSuccessAt: Long?,
    val consecutiveFailures: Int,
    val health: String,
    val lastError: String?
)

@Entity(
    tableName = "source_sync_runs",
    indices = [
        Index(value = ["sourceId", "startedAt"]),
        Index(value = ["status"])
    ]
)
data class SourceSyncRunEntity(
    @androidx.room.PrimaryKey
    val runId: String,
    val sourceId: String,
    val status: String,
    val discovered: Int,
    val inserted: Int,
    val updated: Int,
    val duplicates: Int,
    val rejected: Int,
    val startedAt: Long,
    val completedAt: Long?,
    val errorMessage: String?
)
```

DAO:

```
// data/source/local/SourceDao.kt
package com.example.catalog.data.source.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface SourceDao {

    @Query("SELECT * FROM source_configurations ORDER BY priority DESC")
    fun observeConfigurations(): Flow<List<SourceConfigurationEntity>>

    @Query("SELECT * FROM source_configurations WHERE sourceId = :id")
    suspend fun getConfiguration(id: String): SourceConfigurationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConfiguration(entity: SourceConfigurationEntity)

    @Query("SELECT * FROM source_sync_state WHERE sourceId = :id")
    suspend fun getSyncState(id: String): SourceSyncStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncState(entity: SourceSyncStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRun(entity: SourceSyncRunEntity)

    @Query("""
        UPDATE source_sync_runs
        SET status = :status,
            discovered = :discovered,
            inserted = :inserted,
            updated = :updated,
            duplicates = :duplicates,
            rejected = :rejected,
            completedAt = :completedAt,
            errorMessage = :error
        WHERE runId = :runId
    """)
    suspend fun finishRun(
        runId: String,
        status: String,
        discovered: Int,
        inserted: Int,
        updated: Int,
        duplicates: Int,
        rejected: Int,
        completedAt: Long,
        error: String?
    )

    @Query("""
        SELECT * FROM source_sync_runs
        WHERE sourceId = :sourceId
        ORDER BY startedAt DESC
        LIMIT :limit
    """)
    fun observeRuns(
        sourceId: String,
        limit: Int
    ): Flow<List<SourceSyncRunEntity>>

    @Query("""
        SELECT * FROM source_sync_state
        ORDER BY sourceId
    """)
    fun observeAllStates(): Flow<List<SourceSyncStateEntity>>
}
```

Add these entities to `CatalogDatabase`, increment its version, and write a migration. Store category sets as JSON using Kotlin Serialization, not comma-separated strings. It is easier to validate and evolve.

## **8.6 Source configuration repository**

```
// domain/source/SourceRepository.kt
package com.example.catalog.domain.source

import kotlinx.coroutines.flow.Flow

interface SourceRepository {
    fun observeConfigurations(): Flow<List<SourceConfiguration>>

    suspend fun setEnabled(sourceId: String, enabled: Boolean)

    suspend fun updateConfiguration(
        configuration: SourceConfiguration
    )

    suspend fun getConfiguration(
        sourceId: String
    ): SourceConfiguration?
}
```

```
// data/source/SourceRepositoryImpl.kt
package com.example.catalog.data.source

import com.example.catalog.data.source.local.SourceDao
import com.example.catalog.data.source.local.SourceConfigurationEntity
import com.example.catalog.domain.source.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SourceRepositoryImpl(
    private val dao: SourceDao
) : SourceRepository {

    private val json = Json

    override fun observeConfigurations(): Flow<List<SourceConfiguration>> =
        dao.observeConfigurations().map { rows ->
            rows.map { it.toDomain() }
        }

    override suspend fun getConfiguration(
        sourceId: String
    ): SourceConfiguration? =
        dao.getConfiguration(sourceId)?.toDomain()

    override suspend fun setEnabled(
        sourceId: String,
        enabled: Boolean
    ) {
        val current = dao.getConfiguration(sourceId) ?: return
        dao.upsertConfiguration(
            current.copy(
                enabled = enabled,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    override suspend fun updateConfiguration(
        configuration: SourceConfiguration
    ) {
        require(configuration.sourceId.isNotBlank())
        require(configuration.syncIntervalMinutes >= 15)
        require(configuration.maxConcurrentRequests in 1..4)

        dao.upsertConfiguration(
            SourceConfigurationEntity(
                sourceId = configuration.sourceId,
                enabled = configuration.enabled,
                priority = configuration.priority,
                categoriesJson = json.encodeToString(
                    configuration.selectedCategories.toList()
                ),
                syncIntervalMinutes = configuration.syncIntervalMinutes,
                maxConcurrentRequests = configuration.maxConcurrentRequests,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private fun SourceConfigurationEntity.toDomain() =
        SourceConfiguration(
            sourceId = sourceId,
            enabled = enabled,
            priority = priority,
            selectedCategories = json.decodeFromString(
                categoriesJson
            ).toSet(),
            syncIntervalMinutes = syncIntervalMinutes,
            maxConcurrentRequests = maxConcurrentRequests
        )
}
```

For the first app launch, seed configuration for each installed adapter with `enabled = false`. Let users explicitly enable providers.

## **8.7 URL and source policy validation**

Do not trust URLs returned by external providers. Validate schemes and hosts before opening or handing them to another component.

```
// domain/source/SourceUrlValidator.kt
package com.example.catalog.domain.source

import java.net.URI

class SourceUrlValidator(
    private val allowedHosts: Set<String>
) {
    fun validate(rawUrl: String): URI? {
        val uri = runCatching { URI(rawUrl) }.getOrNull()
            ?: return null

        if (!uri.scheme.equals("https", ignoreCase = true)) {
            return null
        }

        if (uri.userInfo != null) return null

        val host = uri.host?.lowercase() ?: return null

        if (host !in allowedHosts) return null

        if (uri.port != -1 && uri.port != 443) return null

        return uri
    }
}
```

Use exact allowed hosts or carefully controlled subdomain rules. Never accept `*.example.com` by using a loose `endsWith("example.com")` check, because `notexample.com` would pass.

```
// domain/source/SourcePolicy.kt
package com.example.catalog.domain.source

data class SourcePolicy(
    val allowedHosts: Set<String>,
    val allowExternalBrowser: Boolean,
    val allowDirectPlayback: Boolean,
    val allowLocalFiles: Boolean
)

class SourcePolicyValidator(
    private val policy: SourcePolicy
) {
    fun canOpenExternalUrl(host: String): Boolean =
        policy.allowExternalBrowser &&
            host.lowercase() in policy.allowedHosts

    fun canPlayDirectly(): Boolean =
        policy.allowDirectPlayback

    fun canImportLocalFiles(): Boolean =
        policy.allowLocalFiles
}
```

`allowDirectPlayback` should only be enabled for sources that explicitly authorize playback through your application. A metadata catalog result is not itself playback permission.

## **8.8 Rate limiting**

Each source needs its own request limiter. A provider's rate limit should not slow down unrelated providers.

```
// data/source/SourceRateLimiter.kt
package com.example.catalog.data.source

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SourceRateLimiter(
    private val minimumIntervalMs: Long
) {
    private val mutex = Mutex()
    private var lastRequestAt = 0L

    suspend fun acquire() {
        mutex.withLock {
            val now = System.currentTimeMillis()
            val waitMs = minimumIntervalMs - (now - lastRequestAt)

            if (waitMs > 0) delay(waitMs)

            lastRequestAt = System.currentTimeMillis()
        }
    }
}
```

The above is a simple single-process limiter. For multiple simultaneous workers, inject one shared limiter per provider using a singleton scope. If a provider returns HTTP 429, store its `Retry-After` delay and block subsequent requests until it expires.

## **8.9 Sync ingestion contract**

The sync coordinator should not know the details of your Phase 4 identity resolver or Phase 5 release parser. Hide those behind an ingestion interface.

```
// domain/source/CatalogIngestionGateway.kt
package com.example.catalog.domain.source

data class IngestionCounts(
    val inserted: Int,
    val updated: Int,
    val duplicates: Int,
    val rejected: Int
)

interface CatalogIngestionGateway {
    suspend fun ingest(
        sourceId: String,
        items: List<com.example.catalog.domain.model.ParsedRelease>
    ): IngestionCounts
}

interface SourceSyncStateRepository {
    suspend fun getCursor(sourceId: String): String?

    suspend fun saveCursor(
        sourceId: String,
        cursor: String?
    )

    suspend fun recordSuccess(sourceId: String)

    suspend fun recordFailure(
        sourceId: String,
        error: String
    )
}
```

The ingestion gateway should run each page in a Room transaction. It should preserve the original source item ID, use the Phase 4 identity resolver, parse technical attributes with Phase 5, and avoid treating similar release names as proof of duplication.

## **8.10 Sync coordinator**

This coordinator processes one source at a time. WorkManager can schedule different sources independently, while a shared limiter and per-source concurrency policy prevent request bursts.

```
// domain/source/SourceSyncCoordinator.kt
package com.example.catalog.domain.source

import com.example.catalog.data.source.SourceRegistry
import com.example.catalog.data.source.local.SourceDao
import com.example.catalog.data.source.local.SourceSyncRunEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

class SourceSyncCoordinator(
    private val registry: SourceRegistry,
    private val sourceRepository: SourceRepository,
    private val stateRepository: SourceSyncStateRepository,
    private val ingestionGateway: CatalogIngestionGateway,
    private val sourceDao: SourceDao,
    private val rateLimiters: SourceRateLimiterRegistry
) {
    suspend fun sync(sourceId: String): SourceSyncSummary =
        withContext(Dispatchers.IO) {
            val source = requireNotNull(registry.get(sourceId)) {
                "Unknown source: $sourceId"
            }

            val config = requireNotNull(
                sourceRepository.getConfiguration(sourceId)
            ) {
                "Source is not configured"
            }

            require(config.enabled) { "Source is disabled" }

            val runId = UUID.randomUUID().toString()
            val startedAt = System.currentTimeMillis()

            sourceDao.insertRun(
                SourceSyncRunEntity(
                    runId = runId,
                    sourceId = sourceId,
                    status = SyncStatus.RUNNING.name,
                    discovered = 0,
                    inserted = 0,
                    updated = 0,
                    duplicates = 0,
                    rejected = 0,
                    startedAt = startedAt,
                    completedAt = null,
                    errorMessage = null
                )
            )

            var discovered = 0
            var inserted = 0
            var updated = 0
            var duplicates = 0
            var rejected = 0
            var cursor = stateRepository.getCursor(sourceId)
            var status = SyncStatus.SUCCESS
            var errorMessage: String? = null

            try {
                val limiter = rateLimiters.get(sourceId)

                repeat(MAX_PAGES_PER_RUN) {
                    limiter.acquire()

                    val page = source.fetch(
                        SourceRequest(
                            query = null,
                            category = null,
                            cursor = cursor,
                            pageSize = PAGE_SIZE
                        )
                    )

                    discovered += page.items.size

                    val result = ingestionGateway.ingest(
                        sourceId,
                        page.items
                    )

                    inserted += result.inserted
                    updated += result.updated
                    duplicates += result.duplicates
                    rejected += result.rejected

                    // Persist after every successfully ingested page.
                    cursor = page.nextCursor
                    stateRepository.saveCursor(sourceId, cursor)

                    if (!page.hasMore || cursor == null) return@repeat
                }

                stateRepository.recordSuccess(sourceId)
            } catch (cancelled: CancellationException) {
                status = SyncStatus.CANCELLED
                throw cancelled
            } catch (error: Exception) {
                status = if (discovered > 0) {
                    SyncStatus.PARTIAL_SUCCESS
                } else {
                    SyncStatus.FAILED
                }
                errorMessage = error.message ?: "Unknown sync error"
                stateRepository.recordFailure(sourceId, errorMessage)
            } finally {
                sourceDao.finishRun(
                    runId = runId,
                    status = status.name,
                    discovered = discovered,
                    inserted = inserted,
                    updated = updated,
                    duplicates = duplicates,
                    rejected = rejected,
                    completedAt = System.currentTimeMillis(),
                    error = errorMessage
                )
            }

            SourceSyncSummary(
                sourceId = sourceId,
                status = status,
                discovered = discovered,
                inserted = inserted,
                updated = updated,
                duplicates = duplicates,
                rejected = rejected,
                startedAt = startedAt,
                completedAt = System.currentTimeMillis(),
                errorMessage = errorMessage
            )
        }

    companion object {
        private const val PAGE_SIZE = 50
        private const val MAX_PAGES_PER_RUN = 10
    }
}
```

There is one subtle correction needed in the loop above: `return@repeat` does not break the repeat loop. Use a `for` loop with `break` instead. Replace the `repeat` block with:

```
for (pageNumber in 0 until MAX_PAGES_PER_RUN) {
    limiter.acquire()

    val page = source.fetch(
        SourceRequest(
            query = null,
            category = null,
            cursor = cursor,
            pageSize = PAGE_SIZE
        )
    )

    discovered += page.items.size

    val result = ingestionGateway.ingest(sourceId, page.items)

    inserted += result.inserted
    updated += result.updated
    duplicates += result.duplicates
    rejected += result.rejected

    cursor = page.nextCursor
    stateRepository.saveCursor(sourceId, cursor)

    if (!page.hasMore || cursor == null) break
}
```

Registry and limiter support:

```
// data/source/SourceRateLimiterRegistry.kt
package com.example.catalog.data.source

import java.util.concurrent.ConcurrentHashMap

class SourceRateLimiterRegistry(
    private val defaultIntervalMs: Long = 1_000L
) {
    private val limiters =
        ConcurrentHashMap<String, SourceRateLimiter>()

    fun get(sourceId: String): SourceRateLimiter =
        limiters.getOrPut(sourceId) {
            SourceRateLimiter(defaultIntervalMs)
        }
}
```

This default is intentionally conservative. Replace it with provider-specific intervals and backoff rules. The `maxConcurrentRequests` setting is a ceiling for a source's permitted concurrency, not a command to fire requests simultaneously. Start with one request at a time.

## **8.11 Sync state repository**

Persist the cursor and health information independently from the sync-run history.

```
// data/source/SourceSyncStateRepositoryImpl.kt
package com.example.catalog.data.source

import com.example.catalog.data.source.local.SourceDao
import com.example.catalog.data.source.local.SourceSyncStateEntity
import com.example.catalog.domain.source.SourceSyncStateRepository
import com.example.catalog.domain.source.SourceHealth

class SourceSyncStateRepositoryImpl(
    private val dao: SourceDao
) : SourceSyncStateRepository {

    override suspend fun getCursor(sourceId: String): String? =
        dao.getSyncState(sourceId)?.cursor

    override suspend fun saveCursor(
        sourceId: String,
        cursor: String?
    ) {
        val old = dao.getSyncState(sourceId)

        dao.upsertSyncState(
            SourceSyncStateEntity(
                sourceId = sourceId,
                cursor = cursor,
                lastSyncAt = old?.lastSyncAt,
                lastSuccessAt = old?.lastSuccessAt,
                consecutiveFailures = old?.consecutiveFailures ?: 0,
                health = old?.health ?: SourceHealth.UNKNOWN.name,
                lastError = old?.lastError
            )
        )
    }

    override suspend fun recordSuccess(sourceId: String) {
        val now = System.currentTimeMillis()
        val old = dao.getSyncState(sourceId)

        dao.upsertSyncState(
            SourceSyncStateEntity(
                sourceId = sourceId,
                cursor = old?.cursor,
                lastSyncAt = now,
                lastSuccessAt = now,
                consecutiveFailures = 0,
                health = SourceHealth.HEALTHY.name,
                lastError = null
            )
        )
    }

    override suspend fun recordFailure(
        sourceId: String,
        error: String
    ) {
        val old = dao.getSyncState(sourceId)
        val failures = (old?.consecutiveFailures ?: 0) + 1

        dao.upsertSyncState(
            SourceSyncStateEntity(
                sourceId = sourceId,
                cursor = old?.cursor,
                lastSyncAt = System.currentTimeMillis(),
                lastSuccessAt = old?.lastSuccessAt,
                consecutiveFailures = failures,
                health = when {
                    failures >= 5 -> SourceHealth.UNAVAILABLE.name
                    failures >= 2 -> SourceHealth.DEGRADED.name
                    else -> SourceHealth.UNKNOWN.name
                },
                lastError = error.take(500)
            )
        )
    }
}
```

## **8.12 WorkManager integration**

A worker should sync one source. This gives you independent retries and avoids one failing provider stopping every other provider.

```
// worker/SourceSyncWorker.kt
package com.example.catalog.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.catalog.domain.source.SourceSyncCoordinator
import com.example.catalog.domain.source.SyncStatus

class SourceSyncWorker(
    context: Context,
    params: WorkerParameters,
    private val coordinator: SourceSyncCoordinator
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val sourceId = inputData.getString(KEY_SOURCE_ID)
            ?: return Result.failure()

        return try {
            val result = coordinator.sync(sourceId)

            when (result.status) {
                SyncStatus.SUCCESS,
                SyncStatus.PARTIAL_SUCCESS -> Result.success()

                SyncStatus.FAILED -> {
                    if (runAttemptCount < 3) Result.retry()
                    else Result.failure()
                }

                SyncStatus.CANCELLED -> Result.failure()
                SyncStatus.QUEUED,
                SyncStatus.RUNNING -> Result.retry()
            }
        } catch (error: Exception) {
            if (runAttemptCount < 3) Result.retry()
            else Result.failure()
        }
    }

    companion object {
        const val KEY_SOURCE_ID = "source_id"
    }
}
```

Use your existing Hilt WorkerFactory integration to inject `SourceSyncCoordinator`. A plain WorkManager worker constructor cannot instantiate arbitrary dependencies automatically.

Scheduler:

```
// worker/SourceSyncScheduler.kt
package com.example.catalog.worker

import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit

class SourceSyncScheduler(context: Context) {

    private val workManager = WorkManager.getInstance(context)

    fun enqueueNow(sourceId: String) {
        val request = OneTimeWorkRequestBuilder<SourceSyncWorker>()
            .setInputData(
                workDataOf(SourceSyncWorker.KEY_SOURCE_ID to sourceId)
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30,
                TimeUnit.SECONDS
            )
            .build()

        workManager.enqueueUniqueWork(
            "source-sync-$sourceId",
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun schedulePeriodic(
        sourceId: String,
        intervalMinutes: Long
    ) {
        require(intervalMinutes >= 15)

        val request =
            PeriodicWorkRequestBuilder<SourceSyncWorker>(
                intervalMinutes,
                TimeUnit.MINUTES
            )
                .setInputData(
                    workDataOf(
                        SourceSyncWorker.KEY_SOURCE_ID to sourceId
                    )
                )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()

        workManager.enqueueUniquePeriodicWork(
            "source-periodic-$sourceId",
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun cancel(sourceId: String) {
        workManager.cancelUniqueWork("source-sync-$sourceId")
        workManager.cancelUniqueWork("source-periodic-$sourceId")
    }
}
```

WorkManager periodic intervals have a minimum of 15 minutes and are inexact. They are not real-time schedulers. For a catalog application, that is usually acceptable.

## **8.13 Source management ViewModel**

```
// feature/sources/SourceViewModel.kt
package com.example.catalog.feature.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.catalog.domain.source.*
import com.example.catalog.worker.SourceSyncScheduler
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class SourceRowUi(
    val sourceId: String,
    val enabled: Boolean,
    val priority: Int,
    val categories: Set<SourceCategory>,
    val health: SourceHealth,
    val lastSyncAt: Long?,
    val lastError: String?
)

data class SourcesUiState(
    val sources: List<SourceRowUi> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null
)

class SourceViewModel(
    private val repository: SourceRepository,
    private val stateRepository: SourceStatusRepository,
    private val scheduler: SourceSyncScheduler
) : ViewModel() {

    val state: StateFlow<SourcesUiState> =
        combine(
            repository.observeConfigurations(),
            stateRepository.observeStatuses()
        ) { configurations, statuses ->

            val statusMap = statuses.associateBy { it.sourceId }

            SourcesUiState(
                loading = false,
                sources = configurations.map { config ->
                    val status = statusMap[config.sourceId]

                    SourceRowUi(
                        sourceId = config.sourceId,
                        enabled = config.enabled,
                        priority = config.priority,
                        categories = config.selectedCategories,
                        health = status?.health ?: SourceHealth.UNKNOWN,
                        lastSyncAt = status?.lastSyncAt,
                        lastError = status?.lastError
                    )
                }
            )
        }.catch { error ->
            emit(
                SourcesUiState(
                    loading = false,
                    error = error.message ?: "Could not load sources"
                )
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            SourcesUiState()
        )

    fun setEnabled(sourceId: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.setEnabled(sourceId, enabled)

            if (enabled) {
                val config = repository.getConfiguration(sourceId)
                if (config != null) {
                    scheduler.schedulePeriodic(
                        sourceId,
                        config.syncIntervalMinutes
                    )
                }
            } else {
                scheduler.cancel(sourceId)
            }
        }
    }

    fun syncNow(sourceId: String) {
        scheduler.enqueueNow(sourceId)
    }
}
```

Status repository:

```
// domain/source/SourceStatusRepository.kt
package com.example.catalog.domain.source

import kotlinx.coroutines.flow.Flow

interface SourceStatusRepository {
    fun observeStatuses(): Flow<List<SourceStatus>>
}
```

```
// data/source/SourceStatusRepositoryImpl.kt
package com.example.catalog.data.source

import com.example.catalog.data.source.local.SourceDao
import com.example.catalog.domain.source.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SourceStatusRepositoryImpl(
    private val dao: SourceDao
) : SourceStatusRepository {

    override fun observeStatuses(): Flow<List<SourceStatus>> =
        dao.observeAllStates().map { rows ->
            rows.map { row ->
                SourceStatus(
                    sourceId = row.sourceId,
                    health = runCatching {
                        SourceHealth.valueOf(row.health)
                    }.getOrDefault(SourceHealth.UNKNOWN),
                    lastSyncAt = row.lastSyncAt,
                    lastSuccessAt = row.lastSuccessAt,
                    lastError = row.lastError,
                    consecutiveFailures = row.consecutiveFailures
                )
            }
        }
}
```

## **8.14 Compose source management screen**

```
// feature/sources/SourcesScreen.kt
package com.example.catalog.feature.sources

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.catalog.domain.source.SourceHealth

@Composable
fun SourcesScreen(
    state: SourcesUiState,
    onToggle: (String, Boolean) -> Unit,
    onSync: (String) -> Unit,
    onOpenDetails: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Text(
            "Catalog sources",
            style = MaterialTheme.typography.headlineMedium
        )

        Text(
            "Manage provider access and synchronization.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(16.dp))

        when {
            state.loading -> LinearProgressIndicator(
                Modifier.fillMaxWidth()
            )

            state.error != null -> Text(
                state.error,
                color = MaterialTheme.colorScheme.error
            )

            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.sources, key = { it.sourceId }) { source ->
                    SourceRow(
                        source = source,
                        onToggle = { onToggle(source.sourceId, it) },
                        onSync = { onSync(source.sourceId) },
                        onDetails = { onOpenDetails(source.sourceId) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceRow(
    source: SourceRowUi,
    onToggle: (Boolean) -> Unit,
    onSync: () -> Unit,
    onDetails: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        source.sourceId,
                        style = MaterialTheme.typography.titleMedium
                    )

                    Text(
                        source.health.displayName(),
                        style = MaterialTheme.typography.bodySmall,
                        color = source.health.color()
                    )
                }

                Switch(
                    checked = source.enabled,
                    onCheckedChange = onToggle
                )
            }

            Spacer(Modifier.height(8.dp))

            Text(
                source.categories.joinToString { it.name },
                style = MaterialTheme.typography.bodySmall
            )

            source.lastError?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onSync,
                    enabled = source.enabled
                ) {
                    Text("Sync now")
                }

                TextButton(onClick = onDetails) {
                    Text("Details")
                }
            }
        }
    }
}

@Composable
private fun SourceHealth.displayName(): String = when (this) {
    SourceHealth.UNKNOWN -> "Not checked"
    SourceHealth.HEALTHY -> "Healthy"
    SourceHealth.DEGRADED -> "Degraded"
    SourceHealth.UNAVAILABLE -> "Unavailable"
    SourceHealth.DISABLED -> "Disabled"
}

@Composable
private fun SourceHealth.color() = when (this) {
    SourceHealth.HEALTHY -> MaterialTheme.colorScheme.primary
    SourceHealth.DEGRADED -> MaterialTheme.colorScheme.tertiary
    SourceHealth.UNAVAILABLE -> MaterialTheme.colorScheme.error
    SourceHealth.DISABLED,
    SourceHealth.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
}
```

## **8.15 Source detail and sync history**

The detail page should show:

- Source name, type, and supported categories.
- Enabled state and sync interval.
- Last sync, last success, and consecutive failures.
- Last error with a readable explanation.
- Recent sync runs with inserted, updated, duplicate, and rejected counts.
- A manual sync action.
- Provider documentation and attribution links.

Add this DAO query for recent runs:

```
@Query("""
    SELECT * FROM source_sync_runs
    WHERE sourceId = :sourceId
    ORDER BY startedAt DESC
    LIMIT :limit
""")
fun observeRecentRuns(
    sourceId: String,
    limit: Int = 20
): Flow<List<SourceSyncRunEntity>>
```

Do not expose API tokens, authentication headers, private configuration, or raw provider response bodies in this screen or in logs.

## **8.16 Source adapter example**

Here is a minimal adapter using a documented JSON API. The endpoint is deliberately a placeholder. Replace it with a provider whose API terms permit your intended use.

```
// data/source/example/ExampleCatalogSource.kt
package com.example.catalog.data.source.example

import com.example.catalog.domain.model.ParsedRelease
import com.example.catalog.domain.source.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.serialization.Serializable

@Serializable
private data class ExampleResponse(
    val results: List<ExampleItem> = emptyList(),
    val nextCursor: String? = null
)

@Serializable
private data class ExampleItem(
    val id: String,
    val title: String,
    val year: Int? = null,
    val category: String? = null
)

class ExampleCatalogSource(
    private val client: HttpClient
) : CatalogSource {

    override val sourceId = "example_catalog"

    override val sourceType = SourceType.REST_API

    override val capabilities = SourceCapabilities(
        categories = setOf(
            SourceCategory.MOVIE,
            SourceCategory.TV
        ),
        supportsPagination = true,
        supportsIncrementalSync = true,
        supportsSearch = true,
        supportsArtwork = false,
        supportsTechnicalMetadata = false
    )

    override suspend fun fetch(
        request: SourceRequest
    ): SourcePage {
        val response: ExampleResponse = client.get(
            "https://api.example.org/catalog"
        ) {
            parameter("query", request.query)
            parameter("cursor", request.cursor)
            parameter("limit", request.pageSize)
            parameter("category", request.category?.name)
        }.body()

        val releases = response.results.mapNotNull { item ->
            if (item.title.isBlank() || item.id.isBlank()) {
                return@mapNotNull null
            }

            // Replace with your existing ParsedRelease constructor.
            // Preserve sourceId + sourceItemId as stable identity.
            mapToParsedRelease(
                sourceItemId = item.id,
                title = item.title,
                year = item.year,
                category = item.category
            )
        }

        return SourcePage(
            items = releases,
            nextCursor = response.nextCursor,
            hasMore = response.nextCursor != null
        )
    }

    override suspend fun healthCheck(): SourceHealth =
        runCatching {
            client.get("https://api.example.org/health")
            SourceHealth.HEALTHY
        }.getOrDefault(SourceHealth.UNAVAILABLE)
}
```

`mapToParsedRelease()` is an integration point for the Phase 1/4 model. Do not generate fake IDs from titles. Use the provider's stable item ID.

## **8.17 Important implementation corrections**

Before integrating these snippets, account for the following:

| Area               | Required production behaviour                                   |
| ------------------ | --------------------------------------------------------------- |
| Pagination         | Store cursors independently per source and category             |
| Categories         | Sync only categories enabled by the user                        |
| Rate limiting      | Apply provider-specific intervals and `Retry-After`             |
| Concurrency        | Start at one request per provider; increase only when permitted |
| Failure recovery   | Preserve the last successful cursor and already ingested pages  |
| Duplicate handling | Use source ID + stable source item ID                           |
| Configuration      | Keep credentials outside source configuration tables            |
| Database           | Add foreign keys and migrations                                 |
| UI                 | Show last successful sync separately from last attempted sync   |

One correction to the coordinator: its example currently requests `category = null`. For a multi-category provider, run separate sync streams for each selected category and persist each cursor using a compound key such as `sourceId + category`. Otherwise a TV sync could overwrite the movie cursor. Also, the current registry should consume domain configurations rather than leaking Room entity types into its public API.

For the Kotlin serialization code, annotate serializable enums such as `SourceCategory` with `@Serializable`.

## **8.18 Tests**

```
// test/SourceUrlValidatorTest.kt
package com.example.catalog

import com.example.catalog.domain.source.SourceUrlValidator
import org.junit.Assert.*
import org.junit.Test

class SourceUrlValidatorTest {

    private val validator = SourceUrlValidator(
        allowedHosts = setOf("api.example.org")
    )

    @Test
    fun `allows trusted HTTPS URL`() {
        assertNotNull(
            validator.validate("https://api.example.org/catalog")
        )
    }

    @Test
    fun `rejects HTTP`() {
        assertNull(
            validator.validate("http://api.example.org/catalog")
        )
    }

    @Test
    fun `rejects untrusted host`() {
        assertNull(
            validator.validate("https://evil.example/catalog")
        )
    }

    @Test
    fun `rejects deceptive hostname`() {
        assertNull(
            validator.validate("https://api.example.org.evil.com/catalog")
        )
    }

    @Test
    fun `rejects URL credentials`() {
        assertNull(
            validator.validate("https://user:pass@api.example.org/catalog")
        )
    }
}
```

Additional coordinator tests should verify:

- Disabled source cannot sync.
- Unknown source returns a controlled error.
- Cursor is saved after successful page ingestion.
- A failed page does not erase the previous cursor.
- Duplicate records are counted correctly.
- Partial success is recorded when a later page fails.
- Cancellation is propagated.
- Concurrent sync requests for the same source do not duplicate ingestion.
- Disabling a source cancels its scheduled work.
- HTTP 429 respects provider retry delay.

## **8.19 Phase 8 completion checklist**

- Source registry and adapter contracts integrated.
- Source configurations stored in Room.
- Enable/disable controls work.
- Category-specific pagination cursors persist.
- Manual and periodic sync work.
- Per-source rate limiting works.
- Provider errors and health are persisted.
- Sync history is visible.
- URL validation is enforced before external navigation.
- API credentials are not exposed in logs or UI.
- Room migrations preserve existing user data.
- Coordinator tests pass.

# **Phase 9: Authorized playback and local media**

This is the next major integration point: turning a catalog item into something the user can actually play.

It will cover:

1. Android Storage Access Framework for user-selected video files.
2. Media3 playback for local and authorized remote media.
3. Supported HLS, DASH, and progressive HTTP playback.
4. Playback source registration and authorization checks.
5. Resume position, episode navigation, and playback history.
6. Subtitle tracks, audio tracks, and playback quality selection.
7. Download manager for content explicitly offered for offline use by its provider.
8. File permissions, network errors, and playback diagnostics.

The distinction remains important: discovering a title does not grant permission to stream or download it. The player will accept user-owned files and provider-authorized playback sources, not harvested torrent or protected-site links.

# **Phase 9: Authorized playback, local media and offline downloads**

This phase connects the catalog to an actual playback experience. A user should be able to open a media detail page, select an authorized playback source or a locally imported file, watch it, resume from the previous position, select subtitles and audio tracks, and manage permitted offline downloads.

**Important boundary:** playback and downloads must use user-owned media or provider-authorized URLs and APIs. This implementation does not extract hidden stream URLs, scrape torrent links, or bypass DRM, authentication, or provider restrictions.

## **1. Dependencies**

Use the same Media3 version across all Media3 artifacts. Define it centrally in your version catalog.

```
# gradle/libs.versions.toml

[versions]
media3 = "1.5.1"

[libraries]
media3-exoplayer = { module = "androidx.media3:media3-exoplayer", version.ref = "media3" }
media3-ui = { module = "androidx.media3:media3-ui", version.ref = "media3" }
media3-hls = { module = "androidx.media3:media3-exoplayer-hls", version.ref = "media3" }
media3-dash = { module = "androidx.media3:media3-exoplayer-dash", version.ref = "media3" }
media3-session = { module = "androidx.media3:media3-session", version.ref = "media3" }
media3-datasource = { module = "androidx.media3:media3-datasource", version.ref = "media3" }
```

```
// app/build.gradle.kts

dependencies {
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.media3.hls)
    implementation(libs.media3.dash)
    implementation(libs.media3.session)
    implementation(libs.media3.datasource)
}
```

The version above is an example baseline. Before locking a production release, align it with the current Media3 release and its migration notes.

## **2. Playback domain models**

Keep playback source selection separate from catalog discovery. A catalog entry does not automatically imply that a playable stream exists.

```
// domain/playback/PlaybackModels.kt

package com.example.catalog.domain.playback

enum class PlaybackSourceType {
    LOCAL_DOCUMENT,
    AUTHORIZED_PROVIDER,
}

enum class StreamType {
    PROGRESSIVE,
    HLS,
    DASH,
    UNKNOWN,
}

data class PlaybackSource(
    val id: String,
    val mediaId: String,
    val title: String,
    val sourceType: PlaybackSourceType,
    val uri: String,
    val streamType: StreamType,
    val mimeType: String?,
    val providerId: String?,
    val isOfflineAllowed: Boolean,
)

data class PlaybackProgress(
    val mediaId: String,
    val positionMs: Long,
    val durationMs: Long,
    val completed: Boolean,
    val updatedAt: Long,
)

data class PlaybackFailure(
    val code: String,
    val message: String,
    val recoverable: Boolean,
)
```

## **3. Validate playback sources**

Do not let arbitrary catalog text become a playable URL. The provider adapter must explicitly authorize the destination before it reaches the player.

```
// domain/playback/PlaybackSourcePolicy.kt

package com.example.catalog.domain.playback

import java.net.URI

class PlaybackSourcePolicy(
    private val allowedProviderHosts: Set<String>,
) {
    fun validate(source: PlaybackSource): Result<Unit> {
        if (source.uri.isBlank()) {
            return Result.failure(IllegalArgumentException("Playback URI is empty"))
        }

        return when (source.sourceType) {
            PlaybackSourceType.LOCAL_DOCUMENT -> {
                val valid = runCatching {
                    URI(source.uri).scheme.equals("content", ignoreCase = true)
                }.getOrDefault(false)

                if (valid) Result.success(Unit)
                else Result.failure(
                    IllegalArgumentException("Local playback requires a content URI")
                )
            }

            PlaybackSourceType.AUTHORIZED_PROVIDER -> {
                validateProviderUri(source.uri)
            }
        }
    }

    private fun validateProviderUri(rawUri: String): Result<Unit> {
        val uri = runCatching { URI(rawUri) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("Invalid provider URI"))

        val host = uri.host?.lowercase()
            ?: return Result.failure(IllegalArgumentException("Missing host"))

        val valid = uri.scheme.equals("https", ignoreCase = true) &&
            uri.userInfo == null &&
            uri.port in listOf(-1, 443) &&
            allowedProviderHosts.any { allowed ->
                host == allowed || host.endsWith(".$allowed")
            }

        return if (valid) Result.success(Unit)
        else Result.failure(
            IllegalArgumentException("Provider destination is not authorized")
        )
    }
}
```

Use an exact host allowlist for each provider. Avoid broad suffix rules based on user-controlled values. For providers with multiple approved CDN domains, configure those domains explicitly.

## **4. Import local videos using Android SAF**

The Storage Access Framework lets users choose files without requesting broad storage access.

```
// feature/player/LocalMediaPicker.kt

package com.example.catalog.feature.player

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
fun rememberLocalVideoPicker(
    onSelected: (List<Uri>) -> Unit,
    onError: (String) -> Unit,
): () -> Unit {
    val context = LocalContext.current

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult

        val persisted = uris.mapNotNull { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                uri
            }.getOrElse {
                // A transient URI may still be playable during this session.
                if (uri.scheme == "content") uri else null
            }
        }

        if (persisted.isEmpty()) {
            onError("Unable to access the selected files.")
        } else {
            onSelected(persisted)
        }
    }

    return remember(launcher) {
        {
            launcher.launch(arrayOf("video/*"))
        }
    }
}
```

Persist the selected URI string in your local library. If the URI permission is revoked or becomes unavailable, show a re-link action rather than silently deleting the library entry.

## **5. Create the Media3 player**

```
// data/playback/Media3PlayerFactory.kt

package com.example.catalog.data.playback

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer

class Media3PlayerFactory(
    private val context: Context,
) {
    fun create(): ExoPlayer {
        return ExoPlayer.Builder(context)
            .build()
            .apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    true,
                )
                playWhenReady = false
            }
    }
}
```

Build a `MediaItem` from the validated source:

```
// data/playback/MediaItemMapper.kt

package com.example.catalog.data.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import com.example.catalog.domain.playback.PlaybackSource
import com.example.catalog.domain.playback.StreamType

fun PlaybackSource.toMediaItem(): MediaItem {
    val mime = mimeType ?: when (streamType) {
        StreamType.HLS -> MimeTypes.APPLICATION_M3U8
        StreamType.DASH -> MimeTypes.APPLICATION_MPD
        else -> null
    }

    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(Uri.parse(uri))
        .setMimeType(mime)
        .setMediaMetadata(
            androidx.media3.common.MediaMetadata.Builder()
                .setTitle(title)
                .build()
        )
        .build()
}
```

HLS and DASH are supported through the Media3 modules above. For authenticated provider playback, attach only the headers and license configuration documented by that provider. Never put long-lived API secrets in the Android client.

## **6. Playback repository**

```
// domain/playback/PlaybackRepository.kt

package com.example.catalog.domain.playback

import kotlinx.coroutines.flow.Flow

interface PlaybackRepository {
    fun observeProgress(mediaId: String): Flow<PlaybackProgress?>

    suspend fun saveProgress(progress: PlaybackProgress)

    suspend fun markCompleted(mediaId: String)

    suspend fun getAuthorizedSources(mediaId: String): List<PlaybackSource>
}
```

A provider adapter should implement `getAuthorizedSources()` using the provider's documented API. It should return only sources the current user is entitled to play.

For local media, create a `PlaybackSource` from the SAF URI and persist it in your local source table.

## **7. Persist playback progress**

Reuse the progress model from Phase 7. The following Room entity is an example if you have not yet added the playback-specific table.

```
// data/local/entity/PlaybackProgressEntity.kt

package com.example.catalog.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "playback_progress")
data class PlaybackProgressEntity(
    @PrimaryKey
    val mediaId: String,
    val positionMs: Long,
    val durationMs: Long,
    val completed: Boolean,
    val updatedAt: Long,
)
```

```
// data/local/dao/PlaybackProgressDao.kt

package com.example.catalog.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.catalog.data.local.entity.PlaybackProgressEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaybackProgressDao {
    @Query("SELECT * FROM playback_progress WHERE mediaId = :mediaId")
    fun observe(mediaId: String): Flow<PlaybackProgressEntity?>

    @Upsert
    suspend fun upsert(progress: PlaybackProgressEntity)

    @Query("DELETE FROM playback_progress WHERE mediaId = :mediaId")
    suspend fun delete(mediaId: String)
}
```

Register the entity and DAO in your existing `CatalogDatabase`, then add a migration. Do not use destructive migrations in production.

## **8. Playback ViewModel**

The ViewModel owns the player. The Compose screen only renders it. This avoids accidentally creating multiple ExoPlayer instances during recomposition.

```
// feature/player/PlayerViewModel.kt

package com.example.catalog.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.catalog.domain.playback.PlaybackProgress
import com.example.catalog.domain.playback.PlaybackRepository
import com.example.catalog.domain.playback.PlaybackSource
import com.example.catalog.domain.playback.PlaybackSourcePolicy
import com.example.catalog.data.playback.toMediaItem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PlayerUiState(
    val isLoading: Boolean = false,
    val isPlaying: Boolean = false,
    val title: String = "",
    val error: String? = null,
)

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val player: ExoPlayer,
    private val repository: PlaybackRepository,
    private val sourcePolicy: PlaybackSourcePolicy,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var currentMediaId: String? = null
    private var checkpointJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
            if (isPlaying) startCheckpointing() else stopCheckpointing()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                currentMediaId?.let { mediaId ->
                    viewModelScope.launch {
                        repository.markCompleted(mediaId)
                    }
                }
            }
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            _uiState.value = _uiState.value.copy(
                error = "Playback failed: ${error.errorCodeName}"
            )
        }
    }

    init {
        player.addListener(listener)
    }

    fun open(source: PlaybackSource, resumePositionMs: Long = 0L) {
        val validation = sourcePolicy.validate(source)
        if (validation.isFailure) {
            _uiState.value = _uiState.value.copy(
                error = validation.exceptionOrNull()?.message
                    ?: "Invalid playback source"
            )
            return
        }

        currentMediaId = source.mediaId
        _uiState.value = PlayerUiState(
            isLoading = true,
            title = source.title,
        )

        player.setMediaItem(source.toMediaItem(), resumePositionMs)
        player.prepare()
        player.playWhenReady = true

        _uiState.value = _uiState.value.copy(isLoading = false)
    }

    fun pause() {
        player.pause()
        saveProgress()
    }

    fun saveProgress() {
        val mediaId = currentMediaId ?: return
        val duration = player.duration.takeIf { it > 0L } ?: 0L

        viewModelScope.launch {
            repository.saveProgress(
                PlaybackProgress(
                    mediaId = mediaId,
                    positionMs = player.currentPosition.coerceAtLeast(0L),
                    durationMs = duration,
                    completed = player.playbackState == Player.STATE_ENDED,
                    updatedAt = System.currentTimeMillis(),
                )
            )
        }
    }

    private fun startCheckpointing() {
        if (checkpointJob?.isActive == true) return

        checkpointJob = viewModelScope.launch {
            while (true) {
                delay(10_000)
                saveProgress()
            }
        }
    }

    private fun stopCheckpointing() {
        checkpointJob?.cancel()
        checkpointJob = null
    }

    override fun onCleared() {
        stopCheckpointing()
        saveProgress()
        player.removeListener(listener)
        player.release()
        super.onCleared()
    }
}
```

**Integration note:** inject the player through a Hilt provider scoped to the player screen's navigation entry, not as an application-wide singleton. If the player must continue while navigating elsewhere, move ownership to a `MediaSessionService` instead of releasing it with the screen ViewModel.

Also, `saveProgress()` launches a coroutine. For robust shutdown behavior, persist a final checkpoint on pause/background and use a repository method that can complete before the owning scope is cancelled. Do not rely on `onCleared()` as the only save point.

## **9. Compose player screen**

Use `PlayerView` inside `AndroidView`. The player remains owned by the ViewModel, not by the composable.

```
// feature/player/PlayerScreen.kt

package com.example.catalog.feature.player

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.ui.PlayerView

@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()

    Column(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
            factory = { context ->
                PlayerView(context).apply {
                    player = viewModel.playerForUi()
                    useController = true
                }
            },
            update = { view ->
                view.player = viewModel.playerForUi()
            },
            onRelease = { view ->
                view.player = null
            },
        )

        Text(
            text = state.title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(16.dp),
        )

        state.error?.let { message ->
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(onClick = viewModel::pause) {
                Text("Pause")
            }
            OutlinedButton(onClick = viewModel::saveProgress) {
                Text("Save progress")
            }
        }
    }
}
```

Expose the player through a narrow UI accessor:

```
// Add inside PlayerViewModel

fun playerForUi(): ExoPlayer = player
```

Add lifecycle handling so playback pauses and progress is saved when the app backgrounds:

```
// Add inside PlayerScreen

val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

DisposableEffect(lifecycleOwner, viewModel) {
    val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
        when (event) {
            androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> {
                viewModel.pause()
            }
            else -> Unit
        }
    }

    lifecycleOwner.lifecycle.addObserver(observer)

    onDispose {
        lifecycleOwner.lifecycle.removeObserver(observer)
        viewModel.saveProgress()
    }
}
```

If you want background audio or picture-in-picture, use a `MediaSessionService` and a proper media session. A screen-scoped player is not a substitute for a background playback service.

## **10. Resume playback from saved progress**

Load progress before opening the source. Avoid briefly starting at zero and then seeking, which causes an annoying jump.

```
// feature/player/OpenMediaUseCase.kt

package com.example.catalog.feature.player

import com.example.catalog.domain.playback.PlaybackRepository
import com.example.catalog.domain.playback.PlaybackSource
import kotlinx.coroutines.flow.first

class OpenMediaUseCase(
    private val repository: PlaybackRepository,
) {
    suspend operator fun invoke(
        source: PlaybackSource,
    ): Long {
        val progress = repository
            .observeProgress(source.mediaId)
            .first()

        if (progress == null || progress.completed) return 0L

        val duration = progress.durationMs
        val position = progress.positionMs

        // Restart near the end rather than resuming on the final frame.
        if (duration > 0L && duration - position < 30_000L) {
            return 0L
        }

        return position.coerceAtLeast(0L)
    }
}
```

Your detail screen's Play action should:

1. Load authorized playback sources.
2. Let the user choose a source if more than one is available.
3. Load saved progress.
4. Navigate to the player with the selected source ID.
5. Resolve that ID in the player ViewModel and call `open()`.

Pass a source ID through Navigation rather than placing a full URL in a route or saved state.

## **11. Audio and subtitle track selection**

Media3 exposes available tracks through `player.currentTracks`. The player can select tracks using `TrackSelectionParameters`.

A simple language selector:

```
// feature/player/TrackSelection.kt

package com.example.catalog.feature.player

import androidx.media3.common.C
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.exoplayer.ExoPlayer

fun selectAudioLanguage(
    player: ExoPlayer,
    languageTag: String?,
) {
    val builder = player.trackSelectionParameters
        .buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)

    if (languageTag == null) {
        builder.setPreferredAudioLanguage(null)
    } else {
        builder.setPreferredAudioLanguage(languageTag)
    }

    player.trackSelectionParameters = builder.build()
}

fun selectSubtitleLanguage(
    player: ExoPlayer,
    languageTag: String?,
) {
    val builder = player.trackSelectionParameters
        .buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, languageTag == null)

    if (languageTag != null) {
        builder.setPreferredTextLanguage(languageTag)
    }

    player.trackSelectionParameters = builder.build()
}
```

For external subtitle files, attach a subtitle configuration to the media item before preparing the player:

```
// Example when building a MediaItem

val subtitle = androidx.media3.common.MediaItem.SubtitleConfiguration
    .Builder(android.net.Uri.parse(subtitleContentUri))
    .setMimeType(androidx.media3.common.MimeTypes.TEXT_VTT)
    .setLanguage("en")
    .setLabel("English")
    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
    .build()

val item = androidx.media3.common.MediaItem.Builder()
    .setUri(videoContentUri)
    .setSubtitleConfigurations(listOf(subtitle))
    .build()
```

For a production subtitle picker, show only tracks actually available in `player.currentTracks`, plus any user-imported subtitle files. Do not invent language options when the stream does not contain those tracks.

## **12. Authorized offline downloads**

Offline downloads are a separate feature from playback. Only expose the download action when the provider explicitly allows offline use.

For provider-managed downloads, use Media3's download APIs and the provider's documented authorization process. Do not implement a generic downloader that accepts arbitrary catalog URLs.

A minimal domain contract:

```
// domain/download/OfflineDownloadRepository.kt

package com.example.catalog.domain.download

import kotlinx.coroutines.flow.Flow

enum class OfflineDownloadStatus {
    QUEUED,
    DOWNLOADING,
    COMPLETED,
    FAILED,
    REMOVED,
}

data class OfflineDownload(
    val id: String,
    val mediaId: String,
    val title: String,
    val status: OfflineDownloadStatus,
    val downloadedBytes: Long,
    val totalBytes: Long?,
    val errorMessage: String?,
)

interface OfflineDownloadRepository {
    fun observeDownloads(): Flow<List<OfflineDownload>>

    suspend fun enqueueAuthorizedDownload(
        mediaId: String,
        providerSourceId: String,
    )

    suspend fun removeDownload(downloadId: String)
}
```

Before enqueueing, verify the provider source:

```
// domain/download/EnqueueOfflineDownloadUseCase.kt

package com.example.catalog.domain.download

import com.example.catalog.domain.playback.PlaybackRepository
import com.example.catalog.domain.playback.PlaybackSource

class EnqueueOfflineDownloadUseCase(
    private val playbackRepository: PlaybackRepository,
    private val downloadRepository: OfflineDownloadRepository,
) {
    suspend operator fun invoke(
        mediaId: String,
        sourceId: String,
    ) {
        val source: PlaybackSource = playbackRepository
            .getAuthorizedSources(mediaId)
            .firstOrNull { it.id == sourceId }
            ?: throw IllegalArgumentException("Authorized source not found")

        require(source.isOfflineAllowed) {
            "This provider does not permit offline downloads"
        }

        require(source.providerId != null) {
            "Offline downloads require a provider-managed source"
        }

        downloadRepository.enqueueAuthorizedDownload(
            mediaId = mediaId,
            providerSourceId = source.id,
        )
    }
}
```

The actual Media3 download implementation should use:

- `DownloadManager` for download scheduling and state.
- `DownloadService` for a lifecycle-managed download service.
- `DownloadIndex` for persistent download state.
- A provider-approved `DataSource.Factory` for authorization headers.
- A persistent cache directory with a storage quota.
- A `DownloadNotificationHelper` for Android notifications.

Do not use the download flow for local SAF files. They already exist on the user's device. Also, do not assume that every HLS or DASH stream can be downloaded. Provider permissions and DRM configuration determine what is supported.

## **13. Playback and download database registration**

Add the progress entity to the existing database:

```
@Database(
    entities = [
        // Existing entities...
        PlaybackProgressEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class CatalogDatabase : RoomDatabase() {
    abstract fun playbackProgressDao(): PlaybackProgressDao
}
```

This is only an example version number. Increment from your actual current schema version and write a migration:

```
val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS playback_progress (
                mediaId TEXT NOT NULL PRIMARY KEY,
                positionMs INTEGER NOT NULL,
                durationMs INTEGER NOT NULL,
                completed INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }
}
```

Register it with `.addMigrations(MIGRATION_1_2)` in your database builder. If your current schema already has a progress table from Phase 7, reuse it instead of creating a duplicate.

## **14. Playback workflow**

\#chatgpt-mermaid-\_r_e4c\_{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;fill:rgb(237, 237, 237);}@keyframes edge-animation-frame{from{stroke-dashoffset:0;}}@keyframes dash{to{stroke-dashoffset:0;}}#chatgpt-mermaid-\_r_e4c\_ .edge-animation-slow{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 50s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-\_r_e4c\_ .edge-animation-fast{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 20s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-\_r_e4c\_ .error-icon{fill:rgb(48, 48, 48);}#chatgpt-mermaid-\_r_e4c\_ .error-text{fill:rgb(237, 237, 237);stroke:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_e4c\_ .edge-thickness-normal{stroke-width:1px;}#chatgpt-mermaid-\_r_e4c\_ .edge-thickness-thick{stroke-width:3.5px;}#chatgpt-mermaid-\_r_e4c\_ .edge-pattern-solid{stroke-dasharray:0;}#chatgpt-mermaid-\_r_e4c\_ .edge-thickness-invisible{stroke-width:0;fill:none;}#chatgpt-mermaid-\_r_e4c\_ .edge-pattern-dashed{stroke-dasharray:3;}#chatgpt-mermaid-\_r_e4c\_ .edge-pattern-dotted{stroke-dasharray:2;}#chatgpt-mermaid-\_r_e4c\_ .marker{fill:rgb(175, 175, 175);stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_e4c\_ .marker.cross{stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_e4c\_ svg{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;}#chatgpt-mermaid-\_r_e4c\_ p{margin:0;}#chatgpt-mermaid-\_r_e4c\_ .label{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_e4c\_ .cluster-label text{fill:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_e4c\_ .cluster-label span{color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_e4c\_ .cluster-label span p{background-color:transparent;}#chatgpt-mermaid-\_r_e4c\_ .label text,#chatgpt-mermaid-\_r_e4c\_ span{fill:rgb(237, 237, 237);color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_e4c\_ .node rect,#chatgpt-mermaid-\_r_e4c\_ .node circle,#chatgpt-mermaid-\_r_e4c\_ .node ellipse,#chatgpt-mermaid-\_r_e4c\_ .node polygon,#chatgpt-mermaid-\_r_e4c\_ .node path{fill:rgb(9, 23, 44);stroke:rgb(31, 78, 148);stroke-width:1px;}#chatgpt-mermaid-\_r_e4c\_ .rough-node .label text,#chatgpt-mermaid-\_r_e4c\_ .node .label text,#chatgpt-mermaid-\_r_e4c\_ .image-shape .label,#chatgpt-mermaid-\_r_e4c\_ .icon-shape .label{text-anchor:middle;}#chatgpt-mermaid-\_r_e4c\_ .node .katex path{fill:#000;stroke:#000;stroke-width:1px;}#chatgpt-mermaid-\_r_e4c\_ .rough-node .label,#chatgpt-mermaid-\_r_e4c\_ .node .label,#chatgpt-mermaid-\_r_e4c\_ .image-shape .label,#chatgpt-mermaid-\_r_e4c\_ .icon-shape .label{text-align:center;}#chatgpt-mermaid-\_r_e4c\_ .node.clickable{cursor:pointer;}#chatgpt-mermaid-\_r_e4c\_ .root .anchor path{fill:rgb(175, 175, 175)!important;stroke-width:0;stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_e4c\_ .arrowheadPath{fill:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_e4c\_ .edgePath .path{stroke:rgb(175, 175, 175);stroke-width:1px;}#chatgpt-mermaid-\_r_e4c\_ .flowchart-link{stroke:rgb(175, 175, 175);fill:none;}#chatgpt-mermaid-\_r_e4c\_ .edgeLabel{background-color:rgb(0, 0, 0);text-align:center;}#chatgpt-mermaid-\_r_e4c\_ .edgeLabel p{background-color:rgb(0, 0, 0);}#chatgpt-mermaid-\_r_e4c\_ .edgeLabel rect{opacity:0.5;background-color:rgb(0, 0, 0);fill:rgb(0, 0, 0);}#chatgpt-mermaid-\_r_e4c\_ .labelBkg{background-color:rgba(0, 0, 0, 0.5);}#chatgpt-mermaid-\_r_e4c\_ .cluster rect{fill:rgb(48, 48, 48);stroke:rgba(255, 255, 255, 0.15);stroke-width:1px;}#chatgpt-mermaid-\_r_e4c\_ .cluster text{fill:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_e4c\_ .cluster span{color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_e4c\_ div.mermaidTooltip{position:absolute;text-align:center;max-width:200px;padding:2px;font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:12px;background:rgb(48, 48, 48);border:1px solid rgba(255, 255, 255, 0.15);border-radius:2px;pointer-events:none;z-index:100;}#chatgpt-mermaid-\_r_e4c\_ .flowchartTitleText{text-anchor:middle;font-size:18px;fill:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_e4c\_ rect.text{fill:none;stroke-width:0;}#chatgpt-mermaid-\_r_e4c\_ .icon-shape,#chatgpt-mermaid-\_r_e4c\_ .image-shape{background-color:rgb(0, 0, 0);text-align:center;}#chatgpt-mermaid-\_r_e4c\_ .icon-shape p,#chatgpt-mermaid-\_r_e4c\_ .image-shape p{background-color:rgb(0, 0, 0);padding:2px;}#chatgpt-mermaid-\_r_e4c\_ .icon-shape .label rect,#chatgpt-mermaid-\_r_e4c\_ .image-shape .label rect{opacity:0.5;background-color:rgb(0, 0, 0);fill:rgb(0, 0, 0);}#chatgpt-mermaid-\_r_e4c\_ .label-icon{display:inline-block;height:1em;overflow:visible;vertical-align:-0.125em;}#chatgpt-mermaid-\_r_e4c\_ .node .label-icon path{fill:currentColor;stroke:revert;stroke-width:revert;}#chatgpt-mermaid-\_r_e4c\_ .node .neo-node{stroke:rgb(31, 78, 148);}#chatgpt-mermaid-\_r_e4c\_ [data-look="neo"].node rect,#chatgpt-mermaid-\_r_e4c\_ [data-look="neo"].cluster rect,#chatgpt-mermaid-\_r_e4c\_ [data-look="neo"].node polygon{stroke:url(#chatgpt-mermaid-\_r_e4c\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_e4c\_ [data-look="neo"].swimlane.cluster rect{filter:none;}#chatgpt-mermaid-\_r_e4c\_ [data-look="neo"].node path{stroke:url(#chatgpt-mermaid-\_r_e4c\_-gradient);stroke-width:1px;}#chatgpt-mermaid-\_r_e4c\_ [data-look="neo"].node .outer-path{filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_e4c\_ [data-look="neo"].node .neo-line path{stroke:rgb(31, 78, 148);filter:none;}#chatgpt-mermaid-\_r_e4c\_ [data-look="neo"].node circle{stroke:url(#chatgpt-mermaid-\_r_e4c\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_e4c\_ [data-look="neo"].node circle .state-start{fill:#000000;}#chatgpt-mermaid-\_r_e4c\_ [data-look="neo"].icon-shape .icon{fill:url(#chatgpt-mermaid-\_r_e4c\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_e4c\_ [data-look="neo"].icon-shape .icon-neo path{stroke:url(#chatgpt-mermaid-\_r_e4c\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_e4c\_ .node text{font-size:14px;font-weight:600;letter-spacing:normal;fill:rgb(153, 206, 255);}#chatgpt-mermaid-\_r_e4c\_ .edgeLabels text{font-size:13px;font-weight:600;letter-spacing:-0.08px;fill:rgb(153, 206, 255);}#chatgpt-mermaid-\_r_e4c\_ .node tspan[font-weight="normal"],#chatgpt-mermaid-\_r_e4c\_ .edgeLabels tspan[font-weight="normal"]{font-weight:600;}#chatgpt-mermaid-\_r_e4c\_ .edgeLabel .label rect{opacity:1;rx:13px;ry:13px;fill:rgb(0, 14, 26);stroke:rgb(26, 62, 95);stroke-width:1px;}#chatgpt-mermaid-\_r_e4c\_ .node rect,#chatgpt-mermaid-\_r_e4c\_ .node circle,#chatgpt-mermaid-\_r_e4c\_ .node ellipse,#chatgpt-mermaid-\_r_e4c\_ .node polygon,#chatgpt-mermaid-\_r_e4c\_ .node path{fill:rgb(0, 40, 77);stroke:rgba(255, 255, 255, 0.1);stroke-width:1px;}#chatgpt-mermaid-\_r_e4c\_ .node rect{rx:16px;ry:16px;}#chatgpt-mermaid-\_r_e4c\_ .mermaid-decision .label-container{fill:rgb(0, 14, 26);stroke:rgb(26, 62, 95);stroke-dasharray:2,2;}#chatgpt-mermaid-\_r_e4c\_ .edgePaths .flowchart-link{stroke:rgb(175, 175, 175);stroke-width:1px;stroke-linecap:round;stroke-linejoin:round;}#chatgpt-mermaid-\_r_e4c\_ .marker{fill:rgb(175, 175, 175);stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_e4c\_ :root{--mermaid-font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";}Media detail screenPlayback sourceSAF content URIProvider APIValidate authorization and URLResolve saved progressCreate MediaItemMedia3 ExoPlayerPlay videoAudio and subtitle tracksSave progress checkpointOffline allowed?Media3 DownloadManagerPlayback onlyLocal fileAuthorized providerYesNo

## **15. Phase 9 verification checklist**

- SAF can import one or multiple local video files.
- Local URI permissions survive app restarts where the provider supports persistence.
- Invalid or unauthorized provider URLs are rejected before playback.
- Progressive, HLS and DASH playback work with supported media.
- Playback resumes from the saved position.
- Progress is saved on pause, background and periodic checkpoints.
- Completion updates watch history once, not once per checkpoint.
- Audio and subtitle tracks reflect actual available tracks.
- Player resources are released correctly.
- Offline download is hidden or disabled when the provider does not permit it.
- Download progress, failure, cancellation and deletion are reflected in the UI.
- Database migrations preserve existing library and watch progress data.

## **16. Hilt player configuration**

The ViewModel constructor needs a scoped `ExoPlayer` provider. Use `@ViewModelScoped` so the player is not shared across unrelated player screens.

```
// di/PlayerModule.kt

package com.example.catalog.di

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.hilt.work.HiltWorker
import androidx.lifecycle.ViewModel
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.components.ViewModelComponent
import dagger.hilt.android.scopes.ViewModelScoped

@Module
@InstallIn(ViewModelComponent::class)
object PlayerModule {

    @Provides
    @ViewModelScoped
    fun provideExoPlayer(
        @ApplicationContext context: Context,
    ): ExoPlayer {
        return ExoPlayer.Builder(context)
            .build()
            .apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    true,
                )
                playWhenReady = false
            }
    }
}
```

You can remove `Media3PlayerFactory` if this provider becomes the single construction path.

**One important correction to the earlier ViewModel snippet:** do not rely on `viewModelScope.launch` inside `onCleared()` to save the final progress. That scope is being cancelled. Save on lifecycle pause, playback pause, completion, and periodic checkpoints. Keep `onCleared()` focused on cleanup:

```
override fun onCleared() {
    stopCheckpointing()
    player.removeListener(listener)
    player.release()
    super.onCleared()
}
```

For stronger reliability, use a repository operation that writes the final checkpoint before releasing the player, and test process-death behavior. A normal lifecycle callback is not guaranteed to run if Android kills the process abruptly.

## **Phase 9 deliverables**

At this point, the app has the foundation for:

- Local media import through SAF.
- Authorized provider playback.
- Media3 progressive, HLS and DASH playback.
- Resume and watch-progress persistence.
- Audio and subtitle selection.
- Provider-controlled offline downloads.
- Playback error handling and lifecycle cleanup.

The remaining work is mostly integration: connect the source IDs and media IDs from Phases 6–8 to these playback contracts, add the actual provider adapters, and verify the complete flow against your Room schema.

# **Next: Phase 10, premium Android experience**

The next phase will turn these features into a cohesive app rather than a collection of technically impressive screens that look like they were assembled by several unrelated teams.

It will cover:

1. Home and discovery screen with featured media, continue watching, trending and category sections.
2. Media detail screen with artwork, metadata, seasons, episodes and release/source selection.
3. Episode navigation and next-episode playback.
4. Search, filters, sorting and saved searches.
5. Library, watchlist, collections and download screens.
6. Adaptive layouts for phones and tablets.
7. Material 3 theming, dark/light mode, dynamic color and accessible typography.
8. Loading, empty, offline and error states.
9. Navigation integration and end-to-end UI tests.
# **Phase 10: Complete Android UI and navigation integration**

This phase brings the discovery, details, library, source management and player features into one consistent Jetpack Compose application.

The design direction is a premium media catalog: cinematic artwork, restrained glass effects, Material 3 adaptive layouts, smooth transitions, compact metadata and a floating bottom navigation bar. No endless stack of cards containing every database field. The purpose is to help users find and watch media, not admire a database dump.

## **1. Feature structure**

Keep each feature independently maintainable.

```
feature/
├── home/
│   ├── HomeScreen.kt
│   ├── HomeViewModel.kt
│   ├── HomeUiState.kt
│   └── components/
├── discovery/
│   ├── DiscoveryScreen.kt
│   ├── DiscoveryViewModel.kt
│   └── components/
├── details/
│   ├── MediaDetailsScreen.kt
│   ├── MediaDetailsViewModel.kt
│   └── components/
├── library/
│   ├── LibraryScreen.kt
│   └── LibraryViewModel.kt
├── downloads/
│   ├── DownloadsScreen.kt
│   └── DownloadsViewModel.kt
├── sources/
│   ├── SourcesScreen.kt
│   └── SourcesViewModel.kt
├── player/
│   └── PlayerScreen.kt
└── navigation/
    ├── AppDestination.kt
    ├── AppNavHost.kt
    └── MainNavigationBar.kt
```

## **2. Navigation destinations**

Use stable route definitions. Pass IDs, not entire entities or URLs.

```
// feature/navigation/AppDestination.kt

package com.example.catalog.feature.navigation

sealed interface AppDestination {
    val route: String

    data object Home : AppDestination {
        override val route = "home"
    }

    data object Discovery : AppDestination {
        override val route = "discovery"
    }

    data object Library : AppDestination {
        override val route = "library"
    }

    data object Downloads : AppDestination {
        override val route = "downloads"
    }

    data object Sources : AppDestination {
        override val route = "sources"
    }

    data object Details : AppDestination {
        override val route = "details/{mediaId}"

        fun create(mediaId: String) = "details/$mediaId"
    }

    data object Player : AppDestination {
        override val route = "player/{mediaId}/{sourceId}"

        fun create(mediaId: String, sourceId: String) =
            "player/$mediaId/$sourceId"
    }
}
```

For IDs containing arbitrary characters, encode route parameters or use Navigation's typed routes with serializable route objects. Do not concatenate raw URLs into routes.

## **3. Main navigation bar**

Five destinations are enough for the primary navigation. Source configuration belongs in settings or a dedicated management section if it becomes too crowded.

```
// feature/navigation/MainNavigationBar.kt

package com.example.catalog.feature.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

data class NavigationItem(
    val destination: AppDestination,
    val label: String,
    val icon: ImageVector,
)

val navigationItems = listOf(
    NavigationItem(AppDestination.Home, "Home", Icons.Outlined.Home),
    NavigationItem(AppDestination.Discovery, "Explore", Icons.Outlined.Explore),
    NavigationItem(AppDestination.Library, "Library", Icons.Outlined.LibraryBooks),
    NavigationItem(AppDestination.Downloads, "Downloads", Icons.Outlined.Download),
    NavigationItem(AppDestination.Sources, "Sources", Icons.Outlined.Settings),
)

@Composable
fun MainNavigationBar(
    selectedRoute: String?,
    onNavigate: (AppDestination) -> Unit,
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = NavigationBarDefaults.Elevation,
    ) {
        navigationItems.forEach { item ->
            NavigationBarItem(
                selected = selectedRoute == item.destination.route,
                onClick = { onNavigate(item.destination) },
                icon = {
                    Icon(item.icon, contentDescription = item.label)
                },
                label = { Text(item.label) },
                alwaysShowLabel = false,
            )
        }
    }
}
```

## **4. App navigation host**

Use a single `NavHost` and hide the bottom navigation on the player screen.

```
// feature/navigation/AppNavHost.kt

package com.example.catalog.feature.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.catalog.feature.home.HomeScreen
import com.example.catalog.feature.discovery.DiscoveryScreen
import com.example.catalog.feature.library.LibraryScreen
import com.example.catalog.feature.downloads.DownloadsScreen
import com.example.catalog.feature.sources.SourcesScreen
import com.example.catalog.feature.details.MediaDetailsScreen
import com.example.catalog.feature.player.PlayerScreen

@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    val mainRoutes = navigationItems.map { it.destination.route }
    val showBottomBar = currentRoute in mainRoutes

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                MainNavigationBar(
                    selectedRoute = currentRoute,
                    onNavigate = { destination ->
                        navController.navigate(destination.route) {
                            popUpTo(AppDestination.Home.route) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = AppDestination.Home.route,
            modifier = Modifier.padding(padding),
        ) {
            composable(AppDestination.Home.route) {
                HomeScreen(
                    onMediaClick = { id ->
                        navController.navigate(AppDestination.Details.create(id))
                    },
                    onExploreClick = {
                        navController.navigate(AppDestination.Discovery.route)
                    },
                )
            }

            composable(AppDestination.Discovery.route) {
                DiscoveryScreen(
                    onMediaClick = { id ->
                        navController.navigate(AppDestination.Details.create(id))
                    },
                )
            }

            composable(AppDestination.Library.route) {
                LibraryScreen(
                    onMediaClick = { id ->
                        navController.navigate(AppDestination.Details.create(id))
                    },
                )
            }

            composable(AppDestination.Downloads.route) {
                DownloadsScreen()
            }

            composable(AppDestination.Sources.route) {
                SourcesScreen()
            }

            composable(
                route = AppDestination.Details.route,
                arguments = listOf(
                    navArgument("mediaId") { type = NavType.StringType }
                ),
            ) { entry ->
                val mediaId = requireNotNull(entry.arguments?.getString("mediaId"))

                MediaDetailsScreen(
                    mediaId = mediaId,
                    onPlay = { sourceId ->
                        navController.navigate(
                            AppDestination.Player.create(mediaId, sourceId)
                        )
                    },
                )
            }

            composable(
                route = AppDestination.Player.route,
                arguments = listOf(
                    navArgument("mediaId") { type = NavType.StringType },
                    navArgument("sourceId") { type = NavType.StringType },
                ),
            ) { entry ->
                val mediaId = requireNotNull(entry.arguments?.getString("mediaId"))
                val sourceId = requireNotNull(entry.arguments?.getString("sourceId"))

                PlayerScreen(
                    mediaId = mediaId,
                    sourceId = sourceId,
                )
            }
        }
    }
}
```

Update the player screen from Phase 9 to accept IDs and resolve the authorized source through the repository:

```
@Composable
fun PlayerScreen(
    mediaId: String,
    sourceId: String,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    LaunchedEffect(mediaId, sourceId) {
        viewModel.openById(mediaId, sourceId)
    }

    // Render the existing PlayerView and controls.
}
```

Add `openById()` to the ViewModel. It should load the source from `PlaybackRepository`, retrieve saved progress, validate the source, and then call the existing `open()` method. Never trust a source ID merely because it came from Navigation.

## **5. Home screen data model**

The home screen should be a projection of existing catalog and library data, not a second independent catalog.

```
// feature/home/HomeUiState.kt

package com.example.catalog.feature.home

data class HomeMediaItem(
    val id: String,
    val title: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val subtitle: String?,
)

data class ContinueWatchingItem(
    val mediaId: String,
    val title: String,
    val posterUrl: String?,
    val positionMs: Long,
    val durationMs: Long,
)

data class HomeUiState(
    val featured: HomeMediaItem? = null,
    val trending: List<HomeMediaItem> = emptyList(),
    val recentlyAdded: List<HomeMediaItem> = emptyList(),
    val continueWatching: List<ContinueWatchingItem> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
)
```

Repository contract:

```
// domain/home/HomeRepository.kt

package com.example.catalog.domain.home

import com.example.catalog.feature.home.HomeUiState
import kotlinx.coroutines.flow.Flow

interface HomeRepository {
    fun observeHome(): Flow<HomeUiState>
}
```

In a stricter Clean Architecture implementation, move `HomeUiState` into the feature presentation layer and define separate domain models. The sample above keeps the snippet compact, but your production repository should not depend on a feature package.

## **6. Home ViewModel**

```
// feature/home/HomeViewModel.kt

package com.example.catalog.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.catalog.domain.home.HomeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class HomeViewModel @Inject constructor(
    repository: HomeRepository,
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = repository
        .observeHome()
        .catch { throwable ->
            emit(
                HomeUiState(
                    isLoading = false,
                    error = throwable.message ?: "Unable to load home",
                )
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HomeUiState(),
        )
}
```

## **7. Reusable poster component**

Use a single reusable poster component across discovery, library, search results and recommendations. That keeps image ratios and typography consistent.

```
// core/ui/MediaPoster.kt

package com.example.catalog.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

@Composable
fun MediaPoster(
    title: String,
    imageUrl: String?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AsyncImage(
            model = imageUrl,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(14.dp)),
        )

        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        subtitle?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
```

Production additions:

- Use a placeholder and error image.
- Configure Coil memory and disk cache.
- Avoid downloading full-resolution backdrops for small poster thumbnails.
- Do not animate every poster continuously. Animate interaction states, not the entire catalog.

## **8. Horizontal media section**

```
// core/ui/MediaSection.kt

package com.example.catalog.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun MediaSection(
    title: String,
    items: List<HomeMediaItem>,
    onMediaClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(end = 16.dp),
        ) {
            items(items, key = { it.id }) { item ->
                MediaPoster(
                    title = item.title,
                    imageUrl = item.posterUrl,
                    subtitle = item.subtitle,
                    modifier = Modifier.width(124.dp),
                    onClick = { onMediaClick(item.id) },
                )
            }
        }
    }
}
```

This component uses `HomeMediaItem` for brevity. Move it to a shared UI model or map the existing `Media` domain model into a presentation model before using it in multiple features.

## **9. Home screen with featured content**

Use a backdrop for the featured item, followed by continue watching and media sections.

```
// feature/home/HomeScreen.kt

package com.example.catalog.feature.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import com.example.catalog.core.ui.MediaSection

@Composable
fun HomeScreen(
    onMediaClick: (String) -> Unit,
    onExploreClick: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()

    when {
        state.isLoading -> {
            HomeLoadingState()
        }

        state.error != null -> {
            HomeErrorState(
                message = state.error.orEmpty(),
            )
        }

        else -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, top = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Text(
                    text = "Discover",
                    style = MaterialTheme.typography.headlineMedium,
                )

                state.featured?.let { featured ->
                    Column(
                        modifier = Modifier.padding(end = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AsyncImage(
                            model = featured.backdropUrl ?: featured.posterUrl,
                            contentDescription = featured.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(210.dp),
                        )

                        Text(
                            text = featured.title,
                            style = MaterialTheme.typography.headlineSmall,
                        )

                        featured.subtitle?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { onMediaClick(featured.id) }) {
                                Text("View details")
                            }

                            OutlinedButton(onClick = onExploreClick) {
                                Text("Explore")
                            }
                        }
                    }
                }

                if (state.continueWatching.isNotEmpty()) {
                    ContinueWatchingSection(
                        items = state.continueWatching,
                        onMediaClick = onMediaClick,
                    )
                }

                MediaSection(
                    title = "Trending",
                    items = state.trending,
                    onMediaClick = onMediaClick,
                )

                MediaSection(
                    title = "Recently added",
                    items = state.recentlyAdded,
                    onMediaClick = onMediaClick,
                )
            }
        }
    }
}

@Composable
private fun HomeLoadingState() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun HomeErrorState(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
    ) {
        Text(
            text = message,
            color = MaterialTheme.colorScheme.error,
        )
    }
}
```

The featured image should eventually use a gradient scrim and a controlled image ratio. Add that once the basic layout is wired to real data.

## **10. Continue watching section**

```
// feature/home/ContinueWatchingSection.kt

package com.example.catalog.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

@Composable
fun ContinueWatchingSection(
    items: List<ContinueWatchingItem>,
    onMediaClick: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Continue watching",
            style = MaterialTheme.typography.titleLarge,
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = { it.mediaId }) { item ->
                val progress = if (item.durationMs > 0L) {
                    (item.positionMs.toFloat() / item.durationMs)
                        .coerceIn(0f, 1f)
                } else {
                    0f
                }

                Column(
                    modifier = Modifier
                        .width(220.dp)
                        .clickable { onMediaClick(item.mediaId) },
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AsyncImage(
                        model = item.posterUrl,
                        contentDescription = item.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(124.dp),
                    )

                    Text(
                        text = item.title,
                        maxLines = 1,
                        style = MaterialTheme.typography.titleSmall,
                    )

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
```

For a polished version, use a 16:9 thumbnail rather than stretching portrait posters. Also show episode information for series, such as `S02 · E04`, when available.

## **11. Media details screen layout**

The existing Phase 3 details screen and Phase 5 release comparison should be combined into one screen. The layout should separate user-facing metadata from technical release information.

Suggested structure:

```
MediaDetailsScreen
├── Backdrop / Poster
├── Title + Year + Rating
├── Description
├── Genre tags
├── Watchlist / Favorite actions
├── Seasons and Episodes (series only)
├── Available authorized playback sources
├── Release technical comparison
├── Cast and Crew
└── Similar titles
```

Use a UI state that explicitly distinguishes loading, empty sources and available sources.

```
// feature/details/MediaDetailsUiState.kt

package com.example.catalog.feature.details

data class DetailsSourceUi(
    val id: String,
    val label: String,
    val quality: String?,
    val audio: String?,
    val subtitles: List<String>,
    val isOfflineAllowed: Boolean,
)

sealed interface PlaybackSourceState {
    data object Loading : PlaybackSourceState

    data object Empty : PlaybackSourceState

    data class Available(
        val sources: List<DetailsSourceUi>,
    ) : PlaybackSourceState

    data class Failed(
        val message: String,
    ) : PlaybackSourceState
}
```

Do not show a Play button when no authorized source is available. Show a clear message such as "No playable source available" instead.

## **12. Responsive layout**

Use window size classes for different layouts. On compact phones, show one content column. On expanded windows, use a two-column detail layout.

```
// core/ui/AdaptiveContent.kt

package com.example.catalog.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.window.core.layout.WindowWidthSizeClass

@Composable
fun AdaptiveContent(
    primary: @Composable () -> Unit,
    secondary: @Composable () -> Unit,
) {
    val windowInfo = currentWindowAdaptiveInfo()
    val widthClass = windowInfo.windowSizeClass.windowWidthSizeClass

    if (widthClass == WindowWidthSizeClass.EXPANDED) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Box(Modifier.weight(1.4f)) {
                primary()
            }

            Box(Modifier.weight(1f)) {
                secondary()
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            primary()
            secondary()
        }
    }
}
```

Add the matching Material 3 Adaptive dependencies from your version catalog:

```
[libraries]
material3-adaptive = { module = "androidx.compose.material3:material3-adaptive", version.ref = "material3" }
```

The exact APIs depend on your selected Compose BOM and Adaptive library versions. Verify them against the versions already used by the project rather than mixing incompatible Compose releases.

## **13. Theme system**

Use Material 3 color roles instead of hardcoded hex colors throughout the UI.

```
// core/ui/theme/Theme.kt

package com.example.catalog.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColors = lightColorScheme()

private val DarkColors = darkColorScheme()

@Composable
fun CatalogTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = CatalogTypography,
        content = content,
    )
}
```

For selectable themes, persist a `ThemeMode` in DataStore:

```
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}
```

Then derive the actual theme from the saved preference and system configuration. Add dynamic color support on Android 12 and newer as an optional setting.

## **14. Visual consistency rules**

| Component               | Design rule                           |
| ----------------------- | ------------------------------------- |
| Poster                  | 2:3 ratio                             |
| Backdrop                | 16:9 ratio                            |
| Main content padding    | 16dp                                  |
| Section spacing         | 20–24dp                               |
| Small component spacing | 8–12dp                                |
| Button radius           | 14–20dp                               |
| Poster radius           | 12–16dp                               |
| Typography              | Material 3 type scale                 |
| Borders                 | Only when they communicate separation |
| Shadows                 | Minimal, avoid card stacking          |
| Animations              | Short, purposeful, interruptible      |

Use `AnimatedContent` for meaningful state transitions, `animateContentSize()` for expanding details, and `animateFloatAsState()` for progress or selection feedback. Avoid expensive infinite animations across long scrolling lists.

## **15. Search and filtering UX**

Keep search responsive and let the existing Paging 3 repository handle large catalogs.

```
// feature/discovery/DiscoverySearchBar.kt

package com.example.catalog.feature.discovery

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun DiscoverySearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text("Search titles, people, genres...") },
        singleLine = true,
        leadingIcon = {
            Icon(
                imageVector = androidx.compose.material.icons.Icons.Default.Search,
                contentDescription = null,
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = androidx.compose.material.icons.Icons.Default.Close,
                        contentDescription = "Clear search",
                    )
                }
            }
        },
    )
}
```

Search should support:

- Title and alternative title.
- Cast and crew.
- Genre and category.
- Year range.
- Media type.
- Episode and season.
- Available quality.
- Source/provider.
- Local library status.

Debounce search input in the ViewModel, not inside the composable:

```
private val query = MutableStateFlow("")

val results = query
    .debounce(300)
    .distinctUntilChanged()
    .flatMapLatest { value ->
        discoveryRepository.search(value)
    }
    .cachedIn(viewModelScope)

fun updateQuery(value: String) {
    query.value = value
}
```

`search()` should return a `Flow<PagingData<Media>>` or an equivalent typed paginated result. Do not load the entire catalog into memory and filter it in Compose.

## **16. Required dependency wiring**

Add these dependencies if they are not already present in earlier phases:

```
[libraries]
navigation-compose = { module = "androidx.navigation:navigation-compose", version.ref = "navigation" }
hilt-navigation-compose = { module = "androidx.hilt:hilt-navigation-compose", version.ref = "hilt" }
lifecycle-runtime-compose = { module = "androidx.lifecycle:lifecycle-runtime-compose", version.ref = "lifecycle" }
coil-compose = { module = "io.coil-kt:coil-compose", version.ref = "coil" }
```

Keep your Compose BOM as the authority for Compose UI artifact versions. Navigation, Hilt and Lifecycle have their own version alignment.

## **17. Important integration corrections**

The preceding code gives you the UI structure, but several things must be corrected before treating it as a compiling application.

1. **Domain separation:** `HomeRepository` must not import `HomeUiState` from a feature package. Move repository output into `domain/home/HomeModels.kt`, then map it into `HomeUiState` in the ViewModel.
2. **Player initialization:** implement `openById(mediaId, sourceId)` in `PlayerViewModel`; resolve the source and progress before calling `open()`.
3. **Player lifetime:** use a navigation-entry-scoped player or `MediaSessionService` for background playback. Do not create a global singleton player.
4. **Route encoding:** use typed Navigation routes or safe argument encoding for IDs.
5. **Source configuration:** show source management separately from media discovery. Never present an unverified catalog result as a playable source.
6. **Images:** add Coil placeholders, caching and image error handling.
7. **Database:** preserve your existing Phase 7 progress and Phase 8 source entities. Do not create duplicate tables for the same concepts.
8. **Adaptive APIs:** verify the Adaptive dependencies against the project's Compose versions.

## **18. UI testing**

Add Compose UI tests for the most important user journeys.

```
// src/androidTest/.../HomeScreenTest.kt

package com.example.catalog

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test

class HomeScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun homeDisplaysFeaturedMediaAndSections() {
        composeRule.setContent {
            CatalogTheme {
                HomeScreen(
                    onMediaClick = {},
                    onExploreClick = {},
                    viewModel = FakeHomeViewModel.create(),
                )
            }
        }

        composeRule
            .onNodeWithText("Discover")
            .assertIsDisplayed()
    }
}
```

`FakeHomeViewModel` is a test-only implementation. Keep it out of production modules. For production tests, prefer injecting a fake repository into a real ViewModel rather than mocking the UI state manually.

**Essential end-to-end journeys:**

| Journey                  | Expected result                       |
| ------------------------ | ------------------------------------- |
| Open app                 | Home content appears                  |
| Search title             | Matching paginated results appear     |
| Open media               | Details and metadata appear           |
| Add to watchlist         | Library updates                       |
| Select authorized source | Player opens                          |
| Resume playback          | Previous position restored            |
| Import local file        | File appears in library               |
| Download permitted media | Download progress appears             |
| Disable source           | Future sync excludes it               |
| Lose network             | Existing local library remains usable |

## **Phase 10 completion checklist**

- Main navigation and deep routes.
- Home screen backed by real repository data.
- Discovery search and filters.
- Media details with metadata and seasons.
- Authorized source selection.
- Release comparison.
- Library, watchlist and collections.
- Continue watching.
- Download management.
- Source management.
- Player screen integration.
- Dark/light/system themes.
- Adaptive phone/tablet layouts.
- Empty, loading, offline and error states.
- Compose UI tests.
- Accessibility labels and touch targets.

# **Phase 11: Production hardening and release**

The UI is not the finish line. This phase makes the app reliable when the network disappears, providers fail, Room migrations run, or Android kills the process at an inconvenient moment.

The final phase will cover:

1. Full repository and architecture audit.
2. Room schema migrations and database integrity.
3. Network retries, rate limits, caching and cancellation.
4. Provider adapter contract tests.
5. Identity and deduplication regression tests.
6. Playback lifecycle and download recovery.
7. Security review of provider URLs, headers and stored credentials.
8. Memory, CPU, image and database performance.
9. Offline-first behavior.
10. Release signing, CI, APK/AAB generation and Play Store readiness.

**One practical recommendation:** before moving to Phase 11, integrate Phases 1–10 into a single working build. The previous snippets are implementation modules and reference code, not a verified, compiling repository. Fixing package names, constructor mismatches, Room entities, DI scopes and dependency versions now is much cheaper than debugging all of them after adding production hardening.
# **Phase 11: Production hardening, testing and release**

This is the final engineering phase. The objective is to turn the earlier modules into a stable Android application that can survive provider failures, network interruptions, database upgrades, Android process termination and real-world device limitations.

The key rule: **a successful build is not proof of a production-ready app.** We need tests for the complete user workflows, not just isolated Kotlin functions.

## **1. Production project structure**

Consolidate the previous phases into this structure:

```
app/
├── src/main/
│   ├── java/com/example/catalog/
│   │   ├── CatalogApplication.kt
│   │   ├── MainActivity.kt
│   │   ├── core/
│   │   │   ├── database/
│   │   │   ├── network/
│   │   │   ├── security/
│   │   │   ├── common/
│   │   │   └── ui/
│   │   ├── domain/
│   │   │   ├── model/
│   │   │   ├── identity/
│   │   │   ├── metadata/
│   │   │   ├── playback/
│   │   │   ├── download/
│   │   │   ├── library/
│   │   │   └── repository/
│   │   ├── data/
│   │   │   ├── local/
│   │   │   ├── remote/
│   │   │   ├── repository/
│   │   │   ├── source/
│   │   │   └── playback/
│   │   ├── feature/
│   │   │   ├── home/
│   │   │   ├── discovery/
│   │   │   ├── details/
│   │   │   ├── library/
│   │   │   ├── downloads/
│   │   │   ├── sources/
│   │   │   ├── player/
│   │   │   └── navigation/
│   │   └── di/
│   ├── res/
│   └── AndroidManifest.xml
└── src/
    ├── test/
    └── androidTest/
```

If the application becomes large, split it into Gradle modules. Do not split it prematurely just to make the folder tree look impressive.

## **2. Centralize application configuration**

Never scatter provider URLs, timeouts, page limits and retry counts throughout the codebase.

```
// core/common/AppConfig.kt

package com.example.catalog.core.common

object AppConfig {
    const val DATABASE_NAME = "catalog.db"

    const val DEFAULT_PAGE_SIZE = 30
    const val MAX_PAGE_SIZE = 100

    const val NETWORK_CONNECT_TIMEOUT_MS = 10_000L
    const val NETWORK_REQUEST_TIMEOUT_MS = 20_000L

    const val MAX_SOURCE_CONCURRENCY = 1
    const val MAX_SYNC_PAGES_PER_RUN = 20

    const val PLAYBACK_CHECKPOINT_INTERVAL_MS = 10_000L
    const val PLAYBACK_COMPLETION_THRESHOLD_MS = 30_000L

    const val SEARCH_DEBOUNCE_MS = 300L
    const val IMAGE_MEMORY_CACHE_PERCENT = 15
}
```

Use typed configuration objects when configuration becomes provider-specific. Avoid adding secrets or private API keys here.

## **3. Network reliability**

Use bounded retries, exponential backoff and jitter. Do not retry every failure. A 401 is not a temporary network failure, and a 429 should respect the provider's `Retry-After` instruction.

```
// core/network/RetryPolicy.kt

package com.example.catalog.core.network

import kotlinx.coroutines.delay
import kotlin.random.Random

data class RetryConfig(
    val maxAttempts: Int = 3,
    val initialDelayMs: Long = 500L,
    val maxDelayMs: Long = 8_000L,
)

class RetryPolicy(
    private val config: RetryConfig = RetryConfig(),
) {
    suspend fun <T> execute(
        shouldRetry: (Throwable) -> Boolean,
        retryAfterMs: (Throwable) -> Long? = { null },
        operation: suspend () -> T,
    ): T {
        require(config.maxAttempts >= 1)

        var attempt = 0
        var lastError: Throwable? = null

        while (attempt < config.maxAttempts) {
            try {
                return operation()
            } catch (error: Throwable) {
                if (error is kotlinx.coroutines.CancellationException) {
                    throw error
                }

                lastError = error
                attempt++

                if (attempt >= config.maxAttempts || !shouldRetry(error)) {
                    throw error
                }

                val exponentialDelay = (
                    config.initialDelayMs * (1L shl (attempt - 1).coerceAtMost(10))
                ).coerceAtMost(config.maxDelayMs)

                val serverDelay = retryAfterMs(error)
                val delayMs = serverDelay ?: Random.nextLong(
                    from = exponentialDelay / 2,
                    until = exponentialDelay + 1,
                )

                delay(delayMs.coerceIn(0L, config.maxDelayMs))
            }
        }

        throw lastError ?: IllegalStateException("Retry operation failed")
    }
}
```

This is a generic retry helper. The source adapter must classify errors correctly before calling it.

**Do not retry:**

- Cancellation.
- Invalid user input.
- Authentication or authorization failures.
- Unsupported media formats.
- Invalid provider configuration.
- Permanent not-found responses.

## **4. Network response classification**

```
// core/network/NetworkError.kt

package com.example.catalog.core.network

sealed interface NetworkError {
    data object Unauthorized : NetworkError
    data object Forbidden : NetworkError
    data object NotFound : NetworkError
    data object RateLimited : NetworkError
    data object ServerUnavailable : NetworkError
    data object Timeout : NetworkError
    data class Unknown(val message: String) : NetworkError
}
```

Map Ktor exceptions and HTTP status codes into these domain-independent error categories. Keep HTTP response bodies out of user-facing error messages because they may contain internal details.

## **5. Database integrity checks**

Add foreign keys and indexes to every relationship.

Example:

```
@Entity(
    tableName = "source_items",
    foreignKeys = [
        ForeignKey(
            entity = MediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [
        Index(value = ["mediaId"]),
        Index(value = ["sourceId", "sourceItemId"], unique = true),
    ],
)
data class SourceItemEntity(
    @PrimaryKey val id: String,
    val mediaId: String,
    val sourceId: String,
    val sourceItemId: String,
    val firstSeenAt: Long,
    val lastSeenAt: Long,
)
```

Use the exact entity property names and types from your existing Phase 1 and Phase 4 schema.

### **Migration test**

```
// src/androidTest/.../DatabaseMigrationTest.kt

package com.example.catalog

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {

    private val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        CatalogDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun migrationPreservesExistingMedia() {
        helper.createDatabase("migration-test.db", 1).apply {
            execSQL(
                """
                INSERT INTO media (id, title)
                VALUES ('media-1', 'Test title')
                """.trimIndent()
            )
            close()
        }

        helper.runMigrationsAndValidate(
            "migration-test.db",
            2,
            true,
            MIGRATION_1_2,
        )
    }
}
```

This test assumes the version 1 database really has a `media(id, title)` table and the migration target is version 2. Adapt it to your exported schema. Room migration tests must use real historical schema definitions, not an imagined table.

## **6. Source adapter contract tests**

Every catalog provider should satisfy the same contract. This makes it possible to replace or disable a provider without breaking discovery.

```
// src/test/.../CatalogSourceContractTest.kt

package com.example.catalog

import com.example.catalog.domain.source.CatalogSource
import com.example.catalog.domain.source.SourceRequest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

abstract class CatalogSourceContractTest {

    protected abstract val source: CatalogSource

    @Test
    fun sourceHasStableId() {
        assertTrue(source.sourceId.isNotBlank())
    }

    @Test
    fun healthCheckReturnsValidResult() = runTest {
        val result = source.healthCheck()

        // Health failures should be represented as a result,
        // not crash the synchronization process.
        assertTrue(result.checkedAt > 0L)
    }

    @Test
    fun fetchReturnsBoundedResults() = runTest {
        val request = SourceRequest(
            category = null,
            pageSize = 30,
            cursor = null,
        )

        val result = source.fetch(request)

        assertTrue(result.items.size <= 30)
    }
}
```

Adapt the property names to your Phase 2/8 `CatalogSource` interface. The important part is that each provider has tests for:

- Stable provider ID.
- Pagination and cursor behavior.
- Duplicate source-item IDs.
- Empty responses.
- Malformed metadata.
- Rate limiting.
- Cancellation.
- Authentication failures.
- Provider outages.

Keep live provider integration tests separate from unit tests. CI should not depend on a third-party provider being online.

## **7. Identity and deduplication regression tests**

Your identity engine must never merge two different episodes merely because their titles look similar.

```
// src/test/.../MediaIdentityRegressionTest.kt

package com.example.catalog

import com.example.catalog.domain.identity.MediaIdentityInput
import com.example.catalog.domain.identity.MediaIdentityResolver
import org.junit.Assert.assertFalse
import org.junit.Test

class MediaIdentityRegressionTest {

    private val resolver = MediaIdentityResolver()

    @Test
    fun differentEpisodesAreNotAutomaticallyMerged() {
        val first = MediaIdentityInput(
            title = "Example Series",
            year = 2024,
            seasonNumber = 1,
            episodeNumber = 1,
            category = MediaCategory.TV,
            externalIds = emptyList(),
        )

        val second = first.copy(episodeNumber = 2)

        val decision = resolver.resolve(
            input = first,
            candidates = listOf(second.toExistingCandidate()),
        )

        assertFalse(decision.isAutomaticMatch())
    }
}
```

This is a regression-test template. Implement `toExistingCandidate()` and `isAutomaticMatch()` using the actual Phase 4 types.

Add test cases for:

| Scenario                           | Expected behavior                  |
| ---------------------------------- | ---------------------------------- |
| Same external provider ID          | Strong match                       |
| Same title, different year         | Review or separate record          |
| Different categories               | Never automatic match              |
| Same series, different episodes    | Separate episode records           |
| Different languages                | Preserve separate release metadata |
| Same release from two providers    | Candidate duplicate                |
| Similar title, different franchise | Avoid automatic merge              |

Never use a single normalized title as a permanent identity key.

## **8. Playback recovery and error handling**

Playback needs to recover gracefully from:

- Network loss.
- Temporary provider failure.
- Unsupported container or codec.
- Revoked local URI permission.
- Missing subtitle file.
- Expired provider authorization.
- Insufficient device storage.

Use a typed error mapping rather than displaying raw Media3 exception strings.

```
// domain/playback/PlaybackErrorMapper.kt

package com.example.catalog.domain.playback

import androidx.media3.common.PlaybackException

fun PlaybackException.toUserMessage(): PlaybackFailure {
    return when (errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> {
            PlaybackFailure(
                code = errorCodeName,
                message = "Network connection failed. Check your connection.",
                recoverable = true,
            )
        }

        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED -> {
            PlaybackFailure(
                code = errorCodeName,
                message = "This media file or stream is invalid.",
                recoverable = false,
            )
        }

        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> {
            PlaybackFailure(
                code = errorCodeName,
                message = "This media format is not supported on this device.",
                recoverable = false,
            )
        }

        else -> PlaybackFailure(
            code = errorCodeName,
            message = "Playback could not continue.",
            recoverable = true,
        )
    }
}
```

Check the Media3 version used by your project for exact error constants. The UI should provide an actionable recovery path, such as retry, choose another authorized source, or reselect a local file.

## **9. Security audit**

Create a dedicated security review checklist.

| Area          | Required control                          |
| ------------- | ----------------------------------------- |
| Provider URLs | HTTPS and exact host allowlist            |
| Credentials   | No embedded provider secrets              |
| User input    | Validate search, IDs and filters          |
| Local files   | SAF permissions only                      |
| Database      | Parameterized Room queries                |
| Web content   | No arbitrary WebView JavaScript           |
| Downloads     | Provider authorization check              |
| Playback      | Validate source before creating MediaItem |
| Logs          | Redact tokens, headers and sensitive URLs |
| Backups       | Do not export authentication credentials  |
| Deep links    | Validate IDs and route parameters         |
| Network       | Configure cleartext traffic restrictions  |

Android manifest:

```
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />

    <application
        android:name=".CatalogApplication"
        android:allowBackup="false"
        android:usesCleartextTraffic="false"
        android:theme="@style/Theme.Catalog">

        <activity
            android:name=".MainActivity"
            android:exported="true">

            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>

        </activity>
    </application>
</manifest>
```

If backup is required, configure Android's data extraction rules to exclude provider credentials and other sensitive values. Do not disable all backup functionality without deciding how the user will recover their library.

For provider credentials, prefer short-lived authorization tokens and encrypted storage backed by Android Keystore. Never store credentials in ordinary DataStore preferences or logs.

## **10. Performance optimization for lower-end devices**

The application should work without requiring a dedicated GPU or a high-memory device.

| Area            | Recommendation                          |
| --------------- | --------------------------------------- |
| Catalog lists   | Paging 3                                |
| Database        | Indexed queries, avoid N+1 lookups      |
| Images          | Thumbnail URLs and Coil caching         |
| Network         | Bounded concurrency                     |
| Sync            | WorkManager with constraints            |
| Compose         | Stable keys and immutable UI state      |
| Playback        | One active player per playback session  |
| Background work | No continuous polling                   |
| Memory          | Avoid holding entire catalogs in memory |
| Animation       | Animate visible components only         |

Add Baseline Profiles when the app reaches a stable UI state. Profile scrolling, search and media details on a physical device before adding complex visual effects.

For your current development machine, keep the Gradle daemon and parallel builds conservative:

```
# gradle.properties

org.gradle.jvmargs=-Xmx1536m -XX:MaxMetaspaceSize=512m -Dfile.encoding=UTF-8
org.gradle.parallel=false
org.gradle.caching=true
org.gradle.workers.max=2

kotlin.daemon.jvmargs=-Xmx768m

android.useAndroidX=true
android.nonTransitiveRClass=true
```

These are starting values for an 8 GB machine, not universal performance settings. Reduce memory further if Android Studio and Chrome are competing for RAM.

## **11. Offline-first behavior**

The local Room database should be the source of truth for the user-facing catalog.

```
Provider API
    |
    v
Remote source adapter
    |
    v
Validate + Normalize
    |
    v
Deduplicate + Enrich
    |
    v
Room transaction
    |
    v
Repository Flow
    |
    v
Compose UI
```

The UI should observe Room, not depend directly on a network request.

Required behavior:

- Home can show previously cached content offline.
- Library and watchlist remain available offline.
- Watch progress is saved locally.
- Imported local files remain visible.
- Provider sync failures do not delete old catalog records.
- A failed metadata refresh does not erase valid metadata.
- Source disablement does not delete the user's library.
- Network recovery schedules a sync rather than starting multiple concurrent sync jobs.

For metadata, store provenance and refresh timestamps. This prevents a failed provider response from overwriting good information with null fields.

## **12. Logging and crash reporting**

Use structured logging. Do not log full playback URLs, authorization headers, or user-specific file paths.

```
// core/common/AppLogger.kt

package com.example.catalog.core.common

interface AppLogger {
    fun info(event: String, attributes: Map<String, String> = emptyMap())

    fun warning(event: String, attributes: Map<String, String> = emptyMap())

    fun error(
        event: String,
        throwable: Throwable? = null,
        attributes: Map<String, String> = emptyMap(),
    )
}
```

Log useful events:

```
catalog.sync.started
catalog.sync.completed
catalog.sync.partial_failure
catalog.identity.ambiguous
metadata.refresh.failed
playback.started
playback.failed
download.started
download.completed
database.migration.completed
```

Add Sentry or another crash reporting provider only after configuring data scrubbing and consent requirements.

## **13. Automated CI with GitHub Actions**

Build and test the app whenever code is pushed or a pull request is opened.

```
# .github/workflows/android-ci.yml

name: Android CI

on:
  push:
    branches: [main, develop]
  pull_request:
    branches: [main, develop]
  workflow_dispatch:

concurrency:
  group: android-ci-${{ github.ref }}
  cancel-in-progress: true

jobs:
  test:
    name: Build and test
    runs-on: ubuntu-latest

    steps:
      - name: Checkout
        uses: actions/checkout@v4

      - name: Setup JDK
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: "17"

      - name: Setup Gradle
        uses: gradle/actions/setup-gradle@v4

      - name: Validate Kotlin
        run: ./gradlew :app:compileDebugKotlin

      - name: Run unit tests
        run: ./gradlew :app:testDebugUnitTest

      - name: Build debug APK
        run: ./gradlew :app:assembleDebug

      - name: Upload APK
        uses: actions/upload-artifact@v4
        with:
          name: catalog-debug-apk
          path: app/build/outputs/apk/debug/*.apk
          if-no-files-found: error
          retention-days: 7
```

For instrumentation tests, add an Android emulator job or use a physical-device testing service. Keep that job separate from the lightweight unit-test job.

## **14. Release signing**

Never commit signing credentials or keystore files to Git.

```
// app/build.gradle.kts

android {
    signingConfigs {
        create("release") {
            val storeFilePath = providers
                .gradleProperty("RELEASE_STORE_FILE")
                .orNull

            if (storeFilePath != null) {
                storeFile = file(storeFilePath)
            }

            storePassword = providers
                .gradleProperty("RELEASE_STORE_PASSWORD")
                .orNull

            keyAlias = providers
                .gradleProperty("RELEASE_KEY_ALIAS")
                .orNull

            keyPassword = providers
                .gradleProperty("RELEASE_KEY_PASSWORD")
                .orNull
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")

            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
}
```

For production:

- Configure signing values through CI secrets.
- Keep a secure offline backup of the signing key.
- Test a minified release build.
- Test database migration from the previous published version.
- Verify Media3, Room and serialization rules under R8.
- Generate and inspect the signed AAB.
- Keep a rollback and crash-monitoring plan.

## **15. Final automated test matrix**

| Test suite            | What it verifies                                 |
| --------------------- | ------------------------------------------------ |
| Unit tests            | Normalization, identity, parsing, validation     |
| Repository tests      | Room/network coordination                        |
| DAO tests             | Queries, transactions, indexes                   |
| Migration tests       | Existing user data survives upgrades             |
| Source contract tests | Provider behavior and pagination                 |
| ViewModel tests       | State transitions and error handling             |
| Compose tests         | Navigation, actions and screen states            |
| Playback tests        | Resume, pause, completion and errors             |
| Download tests        | Queue recovery and deletion                      |
| Security tests        | Invalid URLs, authorization and input validation |
| Performance tests     | Startup, scrolling, memory and database speed    |

## **16. Definition of done**

## **Production release gates**

**Release readiness**

# **0/13**

All modules compile without unresolved references

No production TODO implementations or placeholder provider endpoints

Room migrations pass from every supported previous schema

Provider synchronization is bounded and cancellable

Deduplication regression tests pass

Search and discovery work with real repository data

Local media import and playback work

Authorized playback and progress recovery work

Offline downloads enforce provider permissions

Library remains available offline

Sensitive data is excluded from logs and backups

Release build passes R8 and signing checks

Critical user journeys pass on a physical Android device

# **Final project roadmap: Phases 1–11**

| Phase | Deliverable                          | Status in our implementation |
| ----- | ------------------------------------ | ---------------------------- |
| 1     | Core architecture and database       | Reference code               |
| 2     | Source contracts and synchronization | Reference code               |
| 3     | Discovery and details                | Reference code               |
| 4     | Identity and deduplication           | Reference code               |
| 5     | Release intelligence                 | Reference code               |
| 6     | Metadata enrichment                  | Reference code               |
| 7     | Library and watch tracking           | Reference code               |
| 8     | Source management                    | Reference code               |
| 9     | Authorized playback and downloads    | Reference code               |
| 10    | UI and navigation                    | Reference code               |
| 11    | Production hardening                 | Reference code               |



Important

&#x20;These phases are not yet a verified, end-to-end compiling repository. Several earlier examples contain illustrative interfaces, placeholder adapters and integration work. In particular, the retry helper should catch expected exceptions rather than fatal `Throwable` instances, and all repository, Room and ViewModel contracts need to be reconciled against the actual project files.



## **What should happen next?**

The best next step is no longer another architecture phase. It is a **repository integration and implementation pass**.

I recommend this execution order:

1. Inspect the actual Android repository and Gradle configuration.
2. Reconcile all Phase 1–11 models, interfaces, entities and package names.
3. Implement missing functions and remove placeholder implementations.
4. Connect Room, Hilt, Ktor, WorkManager and Media3.
5. Build the application and fix every compiler error.
6. Run unit, integration and UI tests.
7. Verify the complete discovery-to-details-to-authorized-playback workflow.

That is the point where we stop accumulating code snippets and start producing an actual application.

1. Actual repository integration: All code must use consistent models, constructors, packages and dependencies.
2. Real provider adapters: Working integrations with documented, authorized catalog APIs. Placeholder endpoints are not functional integrations.
3. Complete data pipeline: Fetch → parse → normalize → deduplicate → enrich → persist → display.
4. Complete playback integration: Source resolution, player lifecycle, resume, subtitles and authorized offline downloads.
5. Database verification: All Room entities, relationships, migrations and indexes.
6. UI completion: Every screen connected to real repository data.
7. Testing: Compile, unit tests, integration tests, physical-device playback and migration testing.
8. Release: Signing, R8, crash reporting and Play Store readiness.

---

# **Phase 12: Authorized Fetching & Extraction Layer (Documented APIs & Replaceable Catalog Repository)**

## **Scope & Legal Boundary**

The fetching and extraction layer implements provider adapters, parsing, normalization, deduplication, pagination, metadata mapping, and Room database ingestion strictly for **documented APIs or feeds that explicitly authorize access**, and for public-domain, open-license, or user-owned content. Unauthorized scraping or magnet/torrent harvesting from sites such as `ext.to` or `nyaa.si` is explicitly excluded. The provider layer remains replaceable via `CatalogRepository` so any legitimate source can be integrated without rewriting the UI or database.

## **1. Fetching Pipeline Architecture**

1. **Authorized catalog provider** — Documented JSON API / RSS feed / official metadata endpoint (e.g., Internet Archive Search & Metadata APIs, AniList GraphQL, TMDB, TVMaze, Blender Studio).
2. **Provider adapter (`ArchiveApi`, `HttpClientFactory`)** — Fetches pages with timeouts, validates identifiers (`[A-Za-z0-9_-]{1,100}`), enforces HTTPS/host allowlisting, and applies exponential backoff & HTTP 429 rate-limit handling.
3. **Normalization and validation (`ArchiveMapper`)** — Normalizes titles, categories, dates, file metadata, provider IDs, path-traversal-safe download URLs, and HTTPS-only license URLs without falsely marking items as legally cleared (`isLicenseVerified = false`, `LicenseStatus.UNVERIFIED`).
4. **Deduplication and metadata enrichment** — Integrates with `MediaIdentityResolver`, `MetadataMatchingPipeline` (TMDB/AniList/Jikan/TVMaze), and `ReleaseQualityScorer`.
5. **Room database -> Compose UI (`ArchiveCatalogRepository` + `CatalogDiscoveryViewModel`)** — Debounced, job-cancelling search, pagination, Room caching, file inspection, and authorized playback.

## **2. Unified Authorized Domain Model (`CatalogItem` & `CatalogFile`)**

Keeps provider detail pages, authorized HTTP downloads, playback streams, and optional authorized P2P links strictly separated:

- `detailUrl`: Provider item page (`https://archive.org/details/{id}`).
- `downloadUrl`: Provider-authorized HTTP file URL (`https://archive.org/download/{id}/{encodedFile}`).
- `streamUrl`: Explicitly authorized playback URL.
- `magnetUri`: Only populated from a source whose terms and content rights authorize use.
- `torrentFileUrl`: Only populated from an authorized source.
- `licenseUrl` & `licenseStatus`: `VERIFIED`, `UNVERIFIED`, `RESTRICTED`, or `UNKNOWN` (`isLicenseVerified` remains `false` until cleared by a rights-verification policy).

## **3. Implemented Module Structure (Integrated in `com.emptysol.aeroplayer`)**

- `domain/model/CatalogItem.kt` — `MediaCategory`, `LicenseStatus`, `CatalogItem`, `CatalogFile`.
- `domain/repository/CatalogRepository.kt` — Replaceable `CatalogRepository` contract.
- `data/source/dto/ArchiveDtos.kt` — Safe Internet Archive Search & Metadata DTOs (handling polymorphic String/Array metadata fields).
- `data/source/network/ArchiveApi.kt` — `HttpClientFactory` (OkHttp timeouts + User-Agent) and `ArchiveApi` (`search`, `getMetadata`) with strict regex & `SourceUrlValidator` checks and `RetryPolicy`.
- `data/source/mapper/ArchiveMapper.kt` — `toCatalogItem`, `attachFiles`, safe segment URL encoding, path-traversal prevention, and Room domain bridge.
- `data/source/repository/ArchiveCatalogRepository.kt` — Implements `CatalogRepository` with automatic Room `CatalogueRepository` ingestion.
- `ui/viewmodel/CatalogDiscoveryViewModel.kt` — Production `StateFlow` ViewModel with search job cancellation, debouncing, pagination, detail inspection, and error handling.
- `ui/screens/CatalogExplorerSheet.kt` — Compose UI sheet wired into Discover Sources for live authorized catalog exploration, file list inspection, license status display, and playback/download.
