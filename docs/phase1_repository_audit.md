# Phase 1 Deliverable: Repository Audit, Dependency Compatibility Report & Migration Plan

**Status:** Completed (No production code modified during Phase 1)
**Specification Reference:** `/plan.md`

---

## 1. Gradle, Kotlin, Compose & SDK Compatibility Report

| Component | Current Version / Setting | Source | Compatibility & Notes |
| --- | --- | --- | --- |
| **AGP** | `9.1.1` (built-in Kotlin support) | `gradle/libs.versions.toml` | Keep pinned; do not alter plugin versions. |
| **Kotlin** | `2.2.10` | `gradle/libs.versions.toml` | Compatible with KSP `2.3.5` and Compose plugin `2.2.10`. |
| **KSP** | `2.3.5` | `gradle/libs.versions.toml` | Active for `androidx.room:room-compiler` & `moshi-kotlin-codegen`. |
| **SDK Levels** | `compileSdk = 36 (minor 1)`, `targetSdk = 36`, `minSdk = 24`, Java `11` | `app/build.gradle.kts` | Keep unchanged. NDK ABI filter: `arm64-v8a`. |
| **Compose BOM** | `2024.09.00` (Material 3, UI, Icons Extended) | `gradle/libs.versions.toml` | Stable with `activity-compose 1.10.1`, `navigation-compose 2.8.9`. |
| **Room** | `2.7.0` (`room-runtime`, `room-ktx`, `room-compiler`) | `gradle/libs.versions.toml` | Supports `@Fts4`, `@Relation`, `@Transaction`, `@Index`, `@ForeignKey`. |
| **Media3** | `1.5.0` (`exoplayer`, `hls`, `dash`, `ui`, `session`) + `jellyfin-media3-ffmpeg-decoder 1.5.0+1` | `gradle/libs.versions.toml` | Full HTTP/HLS/DASH + FFmpeg audio renderer (`TrueHD`, `AC3`, `DTS`). |
| **libVLC** | `3.6.0-eap5` (`org.videolan.android:libvlc-all`) | `gradle/libs.versions.toml` | Native universal codec fallback (`libvlc.so`, `libvlcjni.so`). |
| **Networking & Images** | `OkHttp 4.10.0`, `Retrofit 2.12.0`, `Moshi 1.15.2`, `Coil Compose 2.7.0` | `gradle/libs.versions.toml` | Ready for TMDB/TVmaze/Archive/Torznab adapters + cached poster loading. |
| **Coroutines & Lifecycle** | `kotlinx-coroutines 1.10.2`, `lifecycle 2.8.7` | `gradle/libs.versions.toml` | Supports `StateFlow`, `collectAsStateWithLifecycle`, custom dispatchers. |
| **Testing** | `JUnit 4.13.2`, `Robolectric 4.16.1`, `coroutines-test 1.10.2`, `compose-ui-test-junit4` | `gradle/libs.versions.toml` | Fast local JVM & Robolectric Room/ViewModel tests (no emulator required). |
| **Secrets** | `secrets-gradle-plugin 2.0.1` (`.env` / `.env.example` → `BuildConfig`) | `app/build.gradle.kts` | `BuildConfig.TMDB_API_KEY` already supported safely without hardcoding. |

### Compatibility Constraints (Non-Negotiable)
- **Preserve signing configs:** Never alter `signingConfigs` (`release`, `debugConfig`) or `buildTypes` signing assignments in `app/build.gradle.kts`.
- **Single-app module (`:app`) with strict package boundaries:** All code lives in `:app` (`com.emptysol.aeroplayer.*`) to maintain fast incremental builds and preserve existing resources/manifest, while enforcing clean package-level module boundaries (`core/`, `domain/`, `data/`, `discovery/`, `matching/`, `torrent/`, `playback/`, `feature/`).
- **DI strategy:** Keep lightweight **constructor injection** + explicit interfaces (no heavy Hilt codegen migration required unless requested, avoiding KSP/AGP 9 conflicts).
- **Optional future dependency check:** If WorkManager (`androidx.work:work-runtime-ktx`) is added in Phase 5/8 for background catalog maintenance, validate version compatibility with `compileSdk 36` first.

---

## 2. Existing Media3 & libVLC Player Implementations

| Layer | Existing Files | Capabilities to Preserve | Phase 6 Integration Plan |
| --- | --- | --- | --- |
| **Media3 ExoPlayer** | `ui/viewmodel/MainViewModel.kt` (lines 207–295), `ui/screens/PlayerScreen.kt`, `service/MediaPlaybackService.kt` | Custom `DefaultRenderersFactory` with Jellyfin `FfmpegAudioRenderer`, HLS/DASH/progressive streams, `MediaSession`, background/PiP playback, per-video external subtitle URI persistence, episode queue (`setPlayingItemWithQueue`). | Wrap behind a clean `PlaybackController` + capability-based `PlaybackRouter` interface in `playback/` without modifying core playback features. |
| **libVLC Engine** | `player/VlcPlayerWrapper.kt`, `ui/components/VlcPlayerView.kt`, `ui/viewmodel/PlayerControlBridge.kt` | Universal container/codec playback (MKV, AVI, FLV, WMV, DTS, AC3), `ParcelFileDescriptor` & network stream support, audio/subtitle track selection, speed/volume controls, session-token safety. | Expose as the `VlcPlaybackBackend` inside `PlaybackRouter` for MKV/exotic codecs and torrent progressive streams when needed. |
| **Subtitles & Chapters** | `player/subtitle/*`, `ui/components/UnifiedSubtitleOverlay.kt` | External `.srt`/`.vtt`/`.ass` loading, styling, sync offset, chapter markers. | Preserve intact and pass Discover/Catalogue subtitle tracks directly through `PlaybackRouter`. |

---

## 3. Existing Room Database & Navigation Audit

### A. Room Database (`data/database/AppDatabase.kt`)
- **Database name:** `aero_player_main.db`
- **Current version:** `26` (`exportSchema = false`, `JournalMode.WRITE_AHEAD_LOGGING`)
- **Executors:** Already isolated on `LayerDispatchers.roomQueryExecutor` (4 threads) and `LayerDispatchers.roomTransactionExecutor` (2 threads).
- **Existing 5 Entities & DAOs:**
  1. `media_items` (`MediaEntity` / `MediaDao`) — Local MediaStore + custom stream URLs
  2. `playback_history` (`HistoryEntity` / `HistoryDao`) — Watch progress & resume positions
  3. `app_preferences` (`PreferenceEntity` / `PreferenceDao`) — Theme, player, and torrent preferences
  4. `torrent_tasks` (`TorrentTaskEntity` / `TorrentDao`) — Persisted torrent download state
  5. `rss_feeds` (`RssFeedEntity` / `RssFeedDao`) — Torrent RSS auto-downloader subscriptions
- **Gap vs. `/plan.md`:** Discover catalogue metadata, watchlist, and custom plugins currently live in `SharedPreferences` + JSON files (`DiscoverPersistenceManager.kt`) rather than relational Room tables with FTS search, foreign keys, and deduplicated `MediaItem`/`Series`/`Season`/`Episode`/`Release` entities.

### B. Navigation (`MainActivity.kt`)
- Currently uses top-level reactive state switching (`currentScreen`: `"Main"`, `"Discover"`, `"Player"`, `"Torrents"`, `"VpnManager"`, `"DownloadManager"`, `"Settings"`, `"Onboarding"`) with `previousScreen` tracking and `BackHandler` inside sub-screens.
- `DiscoverScreen` already runs as an isolated full-mode app switch with 4 internal tabs (`Home`, `Explore`, `Watchlist`, `Sources`) and callbacks into `MainViewModel` for playback, episode queues, HTTP download, and torrent streaming.
- **Preservation rule:** Keep `MainActivity` intent filters (`ACTION_VIEW` for video/audio/magnet/`.torrent`, `ACTION_SEND`, PiP, widgets, `CrashTracker`) intact while progressively backing the Discover/Details/Seasons/Library/Transfers screens with the new clean architecture.

---

## 4. Existing Torrent, Isolation & Discover Layers

- **Thread Isolation (`core/LayerDispatchers.kt`):** Already separates `torrentNetworkDispatcher` (24 bg threads), `torrentDiskDispatcher` (4 bg threads), `torrentControlDispatcher` (2 bg threads), `settingsDispatcher`, `playerIoDispatcher`, `discoverNetworkDispatcher`, and Room executors.
- **Existing Torrent Engine (`torrent/`):** Pure Kotlin BitTorrent engine (`TorrentEngineManager`, `MagnetParser`, `BencodeCodec`, `PeerWireSession`, `TrackerAndDhtClient`, `BandwidthThrottler`, `TorrentScheduler`, `IpFilterManager`, `NatAndListenerManager`, `RssAutoDownloader`, `RemoteAccessServer`, `FileSafetyScanner`, `TorrentDownloadService`).
  - **Phase 5 Plan:** Define a clean, playback- and Compose-independent `TorrentTransport` API in `torrent/api/` backed by our existing isolated `TorrentEngineManager` (with clean lifecycle, magnet metadata stage, file selection, piece prioritization/sequential streaming handle, pause/resume/cancel, and local progressive file access bridge for `PlaybackRouter`).
- **Existing Discover Layer (`discover/`):** `DiscoverModels`, `DiscoverCatalogSeeds`, `DiscoverDeduplicatorAndMatcher`, `DiscoverRepository`, `DiscoverPersistenceManager`.
  - **Phases 2–4 Plan:** Evolve into the clean layered architecture (`domain/model`, `data/normalization`, `domain/matching`, `data/sources`, `data/metadata`, `data/database/catalogue`) while keeping `DiscoverScreen` working smoothly at every phase!

---

## 5. Reusable Components & Design Tokens Map

| Component / Token | Location | Reuse Plan |
| --- | --- | --- |
| **Theme & Color Tokens** | `ui/theme/Color.kt`, `ui/theme/Theme.kt`, `ui/theme/Type.kt` | Icon-matched purplish default light/dark palette (`#7E22CE` / `#C084FC`), borderless tonal surfaces, optional Material You dynamic colors. |
| **Compact Ghost Buttons** | `ui/screens/Components.kt`, `ui/components/AeroSharedComponents.kt` | Borderless translucent pill `Button`, `FilledTonalButton`, `OutlinedButton`, `TextButton`, `OutlinedIconButton`. |
| **Discover UI Kit** | `ui/components/DiscoverReusableComponents.kt` | `DiscoverImageLoader` (browser UA + disk/memory cache), `DiscoverPosterImage`, `DiscoverShimmerSkeleton`, `DiscoverHeroCarousel`, `DiscoverMediaCard`, `DiscoverProviderBrandRow`, `DiscoverFloatingBottomBar`, `DiscoverPaginationFooter`. |
| **Shared Scaffolds & Cards** | `ui/components/AppScreenScaffold.kt`, `ui/components/AeroMediaExplorerComponents.kt`, `ui/components/AeroSharedComponents.kt` | Reusable section headers, switch rows, status badges, borderless explorer cards. |

---

## 6. Concrete Phase-by-Phase Execution Plan (Phases 2–8)

1. **Phase 2 — Domain Models, Normalization, Deduplication & Room Catalogue Database**
   - Add `domain/model/CatalogueModels.kt` (`MediaType`, `MediaItem`, `SeriesInfo`, `SeasonInfo`, `EpisodeInfo`, `MediaRelease`, `ReleaseItem`, `DiscoverySourceConfig`, `UserCollectionItem`, `MatchConfidence`).
   - Add `data/normalization/ReleaseFilenameParser.kt` (recognizes resolution `480p–2160p`, codec `H.264/H.265/AV1`, container `MKV/MP4/AVI`, audio `AAC/FLAC/Opus/DTS/AC3`, `SxxExx`, anime absolute numbering `[Group] Title - 12`, multi-episode `E01-E02`, season packs, editions `Director's Cut/Extended/Remastered`, HDR `HDR10/HDR10+/Dolby Vision`, plus raw filename + confidence score).
   - Add `domain/matching/CatalogueDeduplicator.kt` (4-level deduplication: Level 1 InfoHash, Level 2 Normalized Title+Year+Season+Episode, Level 3 Release similarity preserving distinct qualities/editions, Level 4 File fingerprint; never deletes alternative releases).
   - Add dedicated Room Catalogue entities + FTS4 virtual table + foreign keys + indexes + relations + DAOs (`data/database/catalogue/`): `CatalogueMediaEntity`, `CatalogueMediaFtsEntity`, `CatalogueSeasonEntity`, `CatalogueEpisodeEntity`, `CatalogueReleaseEntity`, `CatalogueSourceEntity`, `CatalogueCollectionEntity`, plus explicit migration `MIGRATION_26_27` in `AppDatabase` (bump to version 27) and `CatalogueRepository`.
   - Unit & Robolectric tests for filename parsing, 4-level deduplication, Room relations, FTS search, and migration 26→27.

2. **Phase 3 — Discovery Source Adapters & Concurrent Orchestrator**
   - Define `DiscoverySource` contract (`search`, `getDetails`, `healthCheck`), `SearchFilters`, `SourceResult`, `SourceHealth`.
   - Implement modular authorized adapters: `InternetArchiveSource`, `BlenderStudioSource`, `TorznabRssSource`, `LocalMediaStoreSource`, `UserMagnetImportSource`.
   - Build `DiscoverySourceRegistry` & `ConcurrentDiscoveryOrchestrator` with per-source enable/disable, timeouts, token-bucket rate limiting, retries with backoff, error isolation, health telemetry, and TTL response cache.
   - Unit tests for concurrency, timeout isolation, rate limits, and source attribution.

3. **Phase 4 — Metadata Intelligence Engine (TMDB, TVmaze, Jikan + Manual Matching)**
   - Build clean metadata providers (`TmdbMetadataProvider`, `TvMazeMetadataProvider`, `JikanMetadataProvider`) + `MetadataMatchingPipeline` (title normalization, similarity scoring, year/episode validation, automatic high-confidence accept vs. `AMBIGUOUS` candidate list for manual user selection).
   - Persist matched metadata, cast, genres, seasons, and per-episode stills/air-dates into the Room catalogue.
   - Unit tests for confidence gating, ambiguity detection, and malformed metadata resilience.

4. **Phase 5 — Independent Torrent Transport API & Authorized Magnet Lifecycle**
   - Create `torrent/api/TorrentTransport.kt` decoupled from Compose and playback, backed by `TorrentEngineManager` (`AuthorizedTorrentTransport`).
   - Formalize magnet URI parsing, two-stage metadata resolution vs. file transfer, selective file download, piece prioritization, pause/resume/cancel, SAF storage routing, and deterministic cleanup.
   - Unit tests for magnet parsing, lifecycle transitions, and transfer recovery.

5. **Phase 6 — Unified PlaybackController & Capability-Based PlaybackRouter**
   - Create `playback/api/PlaybackController.kt`, `playback/router/PlaybackRouter.kt`, `playback/media3/Media3PlaybackAdapter.kt`, `playback/vlc/VlcPlaybackAdapter.kt`, and `playback/torrent/TorrentStreamAccessBridge.kt` (controlled local file-access + buffering/seek readiness gate).
   - Route HTTP/HLS/DASH, local MediaStore, and authorized torrent files seamlessly to existing Media3 ExoPlayer and libVLC while preserving resume position, audio/subtitle tracks, and playback history.
   - Unit tests for capability-based routing and seek/buffer readiness.

6. **Phase 7 — Jetpack Compose Catalogue UI Upgrade**
   - Wire `DiscoverScreen`, `DiscoverDetailSheet`, Search (backed by Room FTS + live concurrent orchestrator), Season/Episode browser, Release selector (with technical badges: codec, HDR, audio, size, source attribution), Manual Match picker dialog, Library/Collections, Transfers, and Settings cleanly to ViewModel `StateFlow`s.
   - Ensure adaptive layouts, minimal clutter, compact ghost controls, smooth animations, and accessible 48dp touch targets.

7. **Phase 8 — QA, Resilience Testing & Optimization**
   - End-to-end tests: cross-source duplicates, malformed metadata, network loss/reconnection, process death & transfer recovery, ViewModel `StateFlow` tests, Compose UI tests, and memory/recomposition audit.
