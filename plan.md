You can build this as a Torrent Discovery + Unified Media Library + Streaming Engine inside your Android application, using native Kotlin and Jetpack Compose.

The interesting engineering problem isn't simply fetching torrent results. It's building a system that combines multiple independent metadata sources, identifies duplicate releases, recognizes movies and TV episodes, resolves posters and technical information, and presents everything as one organized media catalogue.

I recommend building it as an independent feature module that can integrate with your existing Aero Player architecture.

One important boundary: Nyaa.si, EXT.to and The Pirate Bay contain or index unauthorized copyrighted material. I can design the source-adapter architecture, metadata aggregation, deduplication, magnet handling and playback for public-domain, open-licensed, or otherwise authorized content. I won't provide an implementation that aggregates unauthorized releases from those indexes or facilitates access to pirated streams.

## 1. Target architecture
AERO DISCOVERY
Unified Media Discovery Platform
Android Native · Kotlin

SOURCE DISCOVERY ENGINE

Authorized torrent feeds · Public catalogues · User imports · Metadata APIs

- Source Adapters: Independent connectors
- Metadata Resolver: Posters and technical details

NORMALIZATION + DEDUPLICATION

InfoHash · Title · Edition · Season · Episode · Quality

UNIFIED MEDIA DATABASE

Room · FTS Search · Relations · Cache

- Media Catalogue: Movies · Series · Anime
- Playback Router: Media3 · VLC · Authorized torrent engine

JETPACK COMPOSE UI

Discover · Details · Seasons · Downloads · Player

The most important architectural decision: discovery, metadata, torrent transport and playback must be independent modules.

That means adding another authorized source shouldn't require rewriting your player.

## 2. Source discovery system
Instead of hardcoding websites into ViewModels, create a source adapter interface.

For example:
```kotlin
interface DiscoverySource {
    val sourceId: String
    val displayName: String

    suspend fun search(
        query: String,
        filters: SearchFilters
    ): SourceResult

    suspend fun getDetails(
        itemId: String
    ): SourceItem?

    suspend fun healthCheck(): SourceHealth
}
```

Each connector implements the same contract.

### Recommended source categories
| Category | Purpose |
| --- | --- |
| Open-licensed torrent feeds | Discover authorized content |
| Public-domain catalogues | Movies and documentaries |
| Internet Archive | Publicly available media |
| User-imported magnet links | Import and organize user-provided sources |
| TMDB / TV metadata APIs | Posters, descriptions, cast, seasons |
| Local MediaStore | Existing device media |

The source registry should support:
- Enable/disable individual sources.
- Source-specific timeouts.
- Independent error handling.
- Concurrent searching.
- Rate limiting.
- Source health monitoring.
- Cached results.
- Source attribution.
Never allow one failed source to break the entire discovery screen.

## 3. Metadata intelligence engine
This is where the application becomes substantially more useful.

A torrent result generally contains different information from a proper movie or TV metadata record.

You need to combine both.

### A. Technical metadata extraction
Create a filename and metadata parser.

Example input:
`Example.Show.S02E04.1080p.WEB-DL.x265.mkv`

Expected normalized output:
```kotlin
data class MediaRelease(
    val title: String,
    val year: Int?,
    val season: Int?,
    val episode: Int?,
    val resolution: String?,
    val codec: String?,
    val container: String?,
    val audio: String?,
    val releaseGroup: String?
)
```

Recognize:
| Attribute | Examples |
| --- | --- |
| Resolution | 480p, 720p, 1080p, 2160p |
| Codec | H.264, H.265, AV1 |
| Container | MKV, MP4, AVI |
| Audio | AAC, FLAC, Opus |
| Season | S01, Season 1 |
| Episode | E01, Episode 01 |
| Edition | Director's Cut, Extended |
| HDR | HDR10, HDR10+, Dolby Vision |

Also recognize anime numbering, absolute episode numbering, multi-episode files and season packs.

Don't trust filename parsing alone. Store the original filename and extraction confidence.

### B. Metadata enrichment
Use external metadata providers to enrich normalized titles.

- **The Movie Database (TMDB)**: Movie posters, synopsis, genres, cast, release dates and seasons.
- **TVmaze**: TV shows, episode information, air dates and episode images.

The matching pipeline:
1. Extract title from filename.
2. Normalize punctuation and special characters.
3. Identify year, if available.
4. Search metadata provider.
5. Calculate title similarity.
6. Compare year and episode information.
7. Rank possible matches.
8. Automatically accept high-confidence matches.
9. Ask for manual selection when ambiguous.
Do not automatically attach the first poster returned by an API. That's how a documentary ends up wearing a superhero's face.

## 4. Deduplication engine
You need multiple levels of deduplication.

- **Level 1: Exact torrent identity (Highest confidence)**: Compare BitTorrent info hashes. Two records with the same normalized info hash represent the same torrent identity, regardless of which source discovered them.
- **Level 2: Metadata identity**: Compare normalized title, year, season and episode.
- **Level 3: Release similarity**: Compare resolution, codec, audio, file size and edition.
- **Level 4: Content identity**: Use file-level fingerprints where practical, without treating similar filenames as proof of identical content.

Important distinction:
- Same info hash = same torrent identity.
- Same title + episode = potentially the same media episode.
- Different quality = different release.
- Different edition = potentially different content.
Never delete alternative releases just because they belong to the same episode.

Suggested data model:
```kotlin
data class MediaItem(
    val id: String,
    val metadataId: String?,
    val title: String,
    val mediaType: MediaType,
    val year: Int?,
    val posterUrl: String?,
    val overview: String?
)

data class ReleaseItem(
    val id: String,
    val mediaId: String,
    val infoHash: String?,
    val sourceId: String,
    val title: String,
    val season: Int?,
    val episode: Int?,
    val quality: String?,
    val fileSize: Long?,
    val authorized: Boolean
)
```

Use separate Room tables for sources, media, releases, seasons, episodes, download jobs and playback history.

## 5. TV series and episode organization
This should be a first-class feature, not just a filter.

Recommended hierarchy:
```text
Media
 ├── Movies
 │    └── Movie
 │         └── Releases
 │
 ├── TV Shows
 │    └── Series
 │         └── Seasons
 │              └── Episodes
 │                   └── Releases
 │
 └── Anime
      └── Series
           └── Episodes
                └── Releases
```

Support special episodes, OVAs, specials, multi-episode releases and season packs.

## 6. Magnet and playback architecture
For authorized torrent content, separate torrent transport from the playback engine.

Your existing Aero Player already supports Media3 ExoPlayer and libVLC. Preserve both instead of introducing another competing playback system.

- **Playback Router / PlaybackController**: Unified playback API
  - **Media3**: HTTP · HLS · DASH · Local files
  - **libVLC**: Alternative playback backend
- **Authorized Torrent Transport**: Metadata · Piece selection · File access · Progress

For the torrent transport, investigate:
- libtorrent: native torrent protocol engine with magnet URI and metadata support.
- JNI bridge for Kotlin/native communication.
- SAF for user-selected storage destinations.
- Foreground service for active user-requested transfers.
- WorkManager for deferrable background metadata refresh and maintenance.

A magnet URI contains an info hash and optional metadata such as a display name and trackers. Metadata retrieval is a separate stage from downloading the actual media.

For streaming, expose an authorized torrent file through a controlled local file-access interface to your existing playback router. Implement piece prioritization, buffering and seek handling. Do not assume that a torrent is immediately seekable just because its magnet link has been resolved.

Media3 supports progressive and adaptive streaming, playlists, and background playback through MediaSessionService. Its DownloadService is intended for managed offline downloads of supported media formats, not a replacement for a BitTorrent transport.

## 7. Jetpack Compose UI design
I recommend a dark-first, premium media discovery interface with Material 3, dynamic colors, subtle transitions and minimal visual clutter.

- **Discover**: Posters, trending catalogue, categories and search.
- **Media Details**: Artwork, overview, cast, seasons and releases.
- **Transfers**: Progress, queue, speed and storage.
- **Player**: Resume, subtitles, gestures and playback settings.

Suggested bottom navigation:
- Discover
- Search
- Library
- Transfers
- Settings

Important interactions:
- Shared-element poster-to-details transition.
- Animated season selector.
- Lazy-loaded poster grids.
- Image caching with Coil.
- Debounced search.
- Shimmer only for genuinely loading data.
- Persistent mini-player.
- Swipe gestures for navigation.
- Adaptive layouts for tablets.
- Smooth list updates without rebuilding the entire screen.

## 8. Recommended project structure
Keep the implementation modular.
```text
app/
│
├── core/
│   ├── common/
│   ├── database/
│   ├── network/
│   ├── designsystem/
│   └── navigation/
│
├── feature/
│   ├── discovery/
│   ├── search/
│   ├── media-details/
│   ├── seasons/
│   ├── library/
│   ├── transfers/
│   └── settings/
│
├── data/
│   ├── sources/
│   ├── metadata/
│   ├── normalization/
│   ├── deduplication/
│   └── repository/
│
├── domain/
│   ├── model/
│   ├── usecase/
│   └── matching/
│
├── torrent/
│   ├── api/
│   ├── native/
│   ├── metadata/
│   └── transport/
│
└── playback/
    ├── api/
    ├── media3/
    ├── vlc/
    └── router/
```

Use Room, DataStore, Kotlin Coroutines, Flow, Hilt, Retrofit/OkHttp and WorkManager where appropriate.

Follow Android's recommended layered architecture, repository boundaries, unidirectional data flow and lifecycle-aware state collection.

## 9. Agentic implementation roadmap
Don't ask a coding agent to build all of this in one pass. It will produce a spectacular collection of tightly coupled bugs.

Use these implementation phases.
1. **Phase 1: Repository audit**
   - Inspect existing Gradle, Kotlin, Compose and SDK versions.
   - Inspect existing Aero Player Media3 and VLC implementations.
   - Identify existing Room database and navigation.
   - Map reusable components.
   - Create a dependency and compatibility report.
   - **Deliverable**: Architecture and migration plan.
2. **Phase 2: Domain and database**
   - Define Media, Series, Season, Episode and Release entities.
   - Build Room relations and migrations.
   - Add FTS search.
   - Implement normalization.
   - Implement info-hash and metadata deduplication.
   - **Deliverable**: Fully tested local catalogue.
3. **Phase 3: Discovery adapters**
   - Build the DiscoverySource interface.
   - Implement authorized source connectors.
   - Add concurrent search orchestration.
   - Implement rate limits, retries and timeouts.
   - Add source health reporting.
   - **Deliverable**: Unified search results.
4. **Phase 4: Metadata intelligence**
   - Integrate TMDB and TVmaze.
   - Parse release filenames.
   - Resolve series and episodes.
   - Fetch posters and descriptions.
   - Implement confidence scoring.
   - Add manual matching.
   - **Deliverable**: Enriched media catalogue.
5. **Phase 5: Torrent transport**
   - Integrate the native torrent engine.
   - Implement magnet URI parsing for authorized imports.
   - Retrieve torrent metadata.
   - Implement file selection and transfer management.
   - Build JNI lifecycle and resource management.
   - Add pause, resume and cancellation.
   - **Deliverable**: Reliable authorized torrent transfer.
6. **Phase 6: Playback integration**
   - Reuse existing Media3 and VLC players.
   - Implement the playback router.
   - Add authorized local torrent-file access.
   - Support buffering and seeking.
   - Preserve resume position and subtitles.
   - **Deliverable**: Unified playback experience.
7. **Phase 7: Compose interface (Immersive Reference UI/UX, Full App Mode Switcher & Onboarding)**
   - Build Discover, Search, Movie/Series Details, and Season/Episode Browser screens matching the uploaded reference designs (Ref 1 Onboarding, Ref 2 Animax OTT, Ref 3 Floating Glass Pill Nav & Search, Ref 4 Collapsible Hero + Bottom Drawer + Overlapping Watch Now Pill).
   - Implement full isolated app mode switching (**Player Mode** vs. **Discover Mode**) that transforms the entire app layout, plus a persistent **Default Launch Mode Selector** in Settings (`Player Mode` / `Discover Mode` / `Resume Last Mode`).
   - Build a collapsible bottom drawer / sheet system for menus, media options, release selectors, and player controls with zero visual bloat.
   - Redesign **Main Screen**, **More Screen**, **Settings Screen**, and **Video Player Mode** with non-cluttered, borderless, compact ghost-pill reusable composables.
   - Redesign **Onboarding Screen** matching Ref 1 ("Binge. Enjoy. Repeat", "Streaming. Cinema. Anywhere", "Unleash Mobile Movie Magic" with curved perspective grid, 3D-style media artwork, `Skip` / dot indicators / `Next` / pill `Get Started`, and default launch mode selection) styled in the app's default icon-matched purplish palette.
   - **Deliverable**: Complete, bloat-free, immersive native UI across Onboarding, Player Mode, Discover Mode, Video Player, and Settings.
8. **Phase 8: QA and optimization**
   - Test duplicate records across sources.
   - Test malformed metadata.
   - Test network loss and reconnection.
   - Test process death and transfer recovery.
   - Test storage permissions.
   - Profile memory, CPU and battery.
   - Add Macrobenchmark and automated UI tests.
   - **Deliverable**: Production-ready release candidate.

## 10. Master agentic implementation prompt
MASTER IMPLEMENTATION SPECIFICATION
Aero Discovery: Unified Media Discovery, Metadata & Playback Platform

### ROLE
Act as a Principal Android Architect, Kotlin Engineer, Media Systems Engineer, Database Architect and Senior Jetpack Compose UI Engineer.

Implement a production-quality media discovery and organization subsystem inside the existing Android application.

### 1. PRIMARY OBJECTIVE
Build a modular system capable of:
- Discovering media from authorized, public-domain and open-licensed sources.
- Importing user-provided magnet URIs.
- Normalizing metadata from different providers.
- Deduplicating torrent identities.
- Matching releases to movies and TV series.
- Organizing seasons, episodes and special content.
- Fetching posters, descriptions, genres, cast and technical information.
- Managing authorized transfers.
- Integrating with the existing playback engine.
- Providing a premium native Jetpack Compose interface.
Do not implement unauthorized scraping, indexing or distribution of copyrighted releases.

### 2. NON-NEGOTIABLE EXISTING PROJECT RULES
Before writing code:
1. Inspect the complete repository.
2. Identify existing Media3 and libVLC implementations.
3. Preserve all existing player functionality.
4. Reuse existing design tokens and theme systems.
5. Inspect Gradle and dependency compatibility.
6. Never replace existing architecture without justification.
7. Do not create fake repositories, fake production data or placeholder implementations.
8. No Kotlin Any or unsafe type casts.
9. Keep files ideally below 200–300 lines.
10. Use constructor injection and explicit interfaces.
11. No business logic inside Composables.
12. No network operations on the main thread.

### 3. REQUIRED MODULES
Implement:
- core: common, database, network, design system.
- domain: models, repositories, use cases.
- data: source adapters, metadata providers, normalization.
- discovery: search orchestration and source registry.
- matching: identity resolution and deduplication.
- torrent: authorized magnet import and native transport.
- playback: Media3/VLC routing and playback integration.
- feature: discovery, search, details, library, transfers and settings.

### 4. DISCOVERY ENGINE
Create a provider-independent DiscoverySource interface.

Requirements:
- Independent source configuration.
- Concurrent search.
- Per-source timeout.
- Retry and backoff.
- Rate limiting.
- Result normalization.
- Error isolation.
- Provider health monitoring.
- Source attribution.
- Cached search results.

### 5. METADATA ENGINE
Implement:
- Filename parsing.
- Movie and series identification.
- Season and episode extraction.
- Anime episode numbering.
- Multi-episode identification.
- Resolution and codec extraction.
- Audio and container extraction.
- Edition identification.
- External metadata matching.
- Confidence-based matching.
- Manual matching when ambiguous.

### 6. DEDUPLICATION ENGINE
Implement separate identity layers:
- InfoHash identity.
- Normalized title identity.
- Movie/year identity.
- Series/season/episode identity.
- Release/quality identity.
Preserve alternative releases.

Never merge different editions or quality variants without an explicit identity rule.

### 7. DATABASE
Use Room.

Create entities and relations for:
- MediaItem.
- Series.
- Season.
- Episode.
- Release.
- Source.
- DownloadJob.
- PlaybackHistory.
- UserCollection.
Add:
- Database indexes.
- Foreign-key constraints.
- Migration tests.
- FTS search.
- Transaction-safe upserts.
- Duplicate resolution.
- Stable IDs.

### 8. TORRENT TRANSPORT
Create an independent torrent transport API.

Support authorized user-provided magnet imports.

Requirements:
- Native engine lifecycle.
- JNI safety.
- Metadata retrieval.
- File selection.
- Transfer progress.
- Pause and resume.
- Cancellation.
- Storage management.
- Background execution.
- Resource cleanup.
- Error recovery.
Keep the torrent engine independent of Compose and playback implementation.

### 9. PLAYBACK
Reuse the existing Media3 and VLC implementations.

Build a unified PlaybackController and capability-based PlaybackRouter.

Support:
- Local playback.
- Supported HTTP streaming.
- Authorized torrent-backed media access.
- Seeking.
- Buffering.
- Subtitle selection.
- Audio selection.
- Resume position.
- Playback history.
- Background playback.
Do not create a second competing playback system.

### 10. COMPOSE UI
Create premium, dark-first Material 3 screens.

Screens:
- Discover.
- Search.
- Movie Details.
- Series Details.
- Season and Episode Browser.
- Release Selection.
- Library.
- Transfers.
- Settings.
Design requirements:
- Minimal visual clutter.
- Dynamic theme colors.
- Consistent typography.
- Rounded, compact controls.
- Smooth animations.
- Lazy loading.
- Poster caching.
- Responsive layouts.
- Proper empty, error and loading states.
- Accessible touch targets.

### 11. PERFORMANCE
Target efficient operation on devices with limited RAM.

Requirements:
- Avoid unnecessary native engine initialization.
- Lazy-load providers.
- Limit simultaneous requests.
- Paginate search results.
- Cache images and metadata.
- Use Room as the local source of truth.
- Avoid unnecessary recompositions.
- Close native resources deterministically.
- Profile memory and battery usage.

### 12. TESTING
Write:
- Unit tests for filename parsing.
- Unit tests for deduplication.
- Repository integration tests.
- Room migration tests.
- Provider adapter tests.
- Torrent lifecycle tests.
- Playback routing tests.
- ViewModel StateFlow tests.
- Compose UI navigation tests.
- Performance benchmarks.

### 13. EXECUTION STRATEGY
Work in sequential milestones.

For each milestone:
1. Inspect existing code.
2. Document dependencies and affected files.
3. Produce a concise implementation plan.
4. Implement real functionality.
5. Run compilation.
6. Run relevant tests.
7. Fix regressions.
8. Update architecture documentation.
9. Report completed work and remaining issues.
Never mark a feature complete if it only has UI without working data integration.

Do not rewrite the entire application in one pass.

Start with the repository audit and produce the implementation plan before changing code.

### FINAL ACCEPTANCE CRITERIA
The application must demonstrate:
- Multiple authorized discovery sources.
- Unified and deduplicated search results.
- Accurate metadata matching.
- Movie and TV episode organization.
- Persistent local library.
- User-imported magnet support.
- Reliable authorized transfer management.
- Existing Media3/VLC playback integration.
- Responsive native Compose UI.
- Successful build and automated tests.
Deliver actual implementation, not merely architectural documentation.

## 11. My recommended implementation priorities
There is one important architectural decision I would make before starting: don't combine metadata discovery and torrent downloading into one engine.

| Component | Priority | Recommendation |
| --- | --- | --- |
| Metadata resolver | Critical | Implement first |
| Deduplication | Critical | Implement first |
| Room catalogue | Critical | Implement first |
| Source adapters | Critical | Modular |
| Torrent engine | High | Native JNI module |
| Playback router | High | Reuse Aero Player |
| AI metadata matching | Medium | Optional, later |
| Recommendation engine | Medium | After catalogue works |

One hardware consideration: avoid running several native torrent sessions and metadata workers simultaneously. Keep discovery lightweight and initialize the native transport only when the user imports or opens an authorized torrent.

For your existing player, this approach lets you build a unified media platform without sacrificing the playback architecture you've already developed.

The strongest approach is to finish the metadata + deduplication + Room catalogue first, then connect transport and playback. That gives you a useful, testable product even before the native torrent engine is integrated.

## 12. Reference UI/UX Design & Full App Mode Switch Specification
To deliver a clean, bloat-free, non-cluttered, custom glass/ghost aesthetic inspired directly by the 4 attached design references:

1. **Theme-Matched Purplish Aesthetic & Non-Material Ghost Controls**
   - Default color scheme matches the purplish app icon (`#0E0819` deep obsidian violet background, `#C084FC` / `#A855F7` / `#7E22CE` vibrant purple accents, soft lavender containers) with zero heavy Material 3 outlines or borders.
   - All buttons, chips, and actions use compact, borderless, translucent ghost-pill reusable composables (`AeroGhostPillButton`, `AeroGlassIconButton`, `AeroFloatingBottomPillBar`, `AeroCollapsibleBottomDrawer`).

2. **Full Isolated App Mode Switch (`Player Mode` ↔ `Discover Mode`) & Default Mode Selector**
   - Tapping the mode switch transforms the entire application between two dedicated, isolated experiences:
     - **Player Mode**: Clean local video/audio library, folder browser, quick resume, and instant playback without clutter.
     - **Discover Mode**: Full OTT cinema/anime/series hub (Ref 2, Ref 3, Ref 4) with hero poster spotlight, overlapping `Watch Now` pill, category pills, top-ranked numbered cards (`1`, `2`, `3` with top-left rating badge), and floating glass bottom dock.
   - **Settings Default Mode Selector**: A dedicated top-level setting (`Default Launch Mode`: `Player Mode` / `Discover Mode` / `Last Used Mode`) persisted in `PreferenceEntity` so users choose which mode the app boots into.

3. **Collapsible Bottom Drawer & Immersive Video Player UI/UX**
   - **Ref 4 Collapsible Bottom Drawer**: Media details, playback preview, release quality selection, and quick actions use a smooth draggable/collapsible bottom drawer over full-bleed artwork or live video preview (`26:57 / -32:49` scrubbing pill + compact CC/mute/cast icons + bottom sheet handle).
   - **Video Player Mode**: Clean, uncluttered edge-to-edge HUD with auto-hiding translucent ghost pills, intuitive swipe gestures (brightness/volume/seek), and a single collapsible bottom drawer for tracks, speed, aspect ratio, and episodes.
   - **Main, More & Settings Screens**: Streamlined into scannable borderless tonal groups with collapsible bottom drawers for sorting/filtering/tools instead of bloated multi-row toolbars.

4. **Ref 1 Theme-Based Onboarding Screen**
   - 3-step interactive onboarding matching Ref 1 (`"Binge. Enjoy. Repeat"`, `"Streaming. Cinema. Anywhere"`, `"Unleash Mobile Movie Magic"`) with curved perspective globe grid lines, central 3D-inspired cinema artwork (popcorn bucket, clapperboard, glowing play trophy), `Skip` / animated pager dots / `Next` footer, full-width pill `Get Started` button, and initial mode choice (`Player Mode` vs. `Discover Mode`) styled in the app's purplish theme.

