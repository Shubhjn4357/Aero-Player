package com.emptysol.aeroplayer.discover

/**
 * Verified open-license (CC-BY / Public Domain) catalog for Blender Studio Open Movies & Series
 * and curated Internet Archive public-domain classics & anime collections.
 * Uses 100% reliable CDN poster/backdrop endpoints (Google GTV Open Movie CDN + Archive.org Image Service).
 */
object DiscoverCatalogSeeds {

    fun blenderStudioCatalog(): List<DiscoverItem> = listOf(
        DiscoverItem(
            id = "blender_sintel",
            canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle("Sintel"),
            title = "Sintel",
            year = 2010,
            category = DiscoverCategory.BLENDER_4K,
            isSeries = false,
            isAnime = false,
            licenseLabel = "CC-BY 3.0 • Blender Studio",
            durationLabel = "14m 48s",
            rating = 8.8f,
            genres = listOf("Fantasy", "Animation", "Action"),
            synopsis = "A lonely young warrior named Sintel searches across frozen peaks and ancient desert ruins for a baby dragon she rescued and named Scales, uncovering a devastating truth at the end of her quest.",
            posterUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/Sintel.jpg",
            backdropUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/Sintel.jpg",
            screenshots = listOf(
                "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/Sintel.jpg",
                "https://archive.org/services/img/Sintel"
            ),
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 1.0f,
            archiveIdentifier = "Sintel",
            sources = listOf(
                DiscoverStreamSource(
                    id = "blender_sintel_1080",
                    provider = DiscoverProviderId.BLENDER_STUDIO,
                    serverLabel = "Blender CDN • 1080p MP4",
                    qualityLabel = "1080p HD",
                    resolutionRank = 1080,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
                    directDownloadUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/Sintel/Sintel_archive.torrent",
                    healthScore = 99
                ),
                DiscoverStreamSource(
                    id = "blender_sintel_archive_4k",
                    provider = DiscoverProviderId.INTERNET_ARCHIVE,
                    serverLabel = "Internet Archive • 4K Surround Master",
                    qualityLabel = "4K Master",
                    resolutionRank = 2160,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://archive.org/download/Sintel/sintel-2048-surround.mp4",
                    directDownloadUrl = "https://archive.org/download/Sintel/sintel-2048-surround.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/Sintel/Sintel_archive.torrent",
                    healthScore = 95,
                    isBatchPack = true
                )
            )
        ),
        DiscoverItem(
            id = "blender_tears_of_steel",
            canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle("Tears of Steel"),
            title = "Tears of Steel",
            year = 2012,
            category = DiscoverCategory.BLENDER_4K,
            isSeries = false,
            isAnime = false,
            licenseLabel = "CC-BY 3.0 • Blender Studio",
            durationLabel = "12m 14s",
            rating = 8.3f,
            genres = listOf("Sci-Fi", "Cyberpunk", "VFX"),
            synopsis = "In a war-torn future Amsterdam overrun by mechanized walkers, a team of fighters and scientists stage a desperate memory experiment inside the Oude Kerk to rewrite history.",
            posterUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/TearsOfSteel.jpg",
            backdropUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/TearsOfSteel.jpg",
            screenshots = listOf(
                "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/TearsOfSteel.jpg",
                "https://archive.org/services/img/TearsOfSteel"
            ),
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 1.0f,
            archiveIdentifier = "TearsOfSteel",
            sources = listOf(
                DiscoverStreamSource(
                    id = "blender_tos_1080",
                    provider = DiscoverProviderId.BLENDER_STUDIO,
                    serverLabel = "Blender CDN • 1080p MP4",
                    qualityLabel = "1080p HD",
                    resolutionRank = 1080,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
                    directDownloadUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/TearsOfSteel/TearsOfSteel_archive.torrent",
                    healthScore = 98
                )
            )
        ),
        DiscoverItem(
            id = "blender_big_buck_bunny",
            canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle("Big Buck Bunny"),
            title = "Big Buck Bunny",
            year = 2008,
            category = DiscoverCategory.BLENDER_4K,
            isSeries = false,
            isAnime = false,
            licenseLabel = "CC-BY 3.0 • Blender Studio",
            durationLabel = "9m 56s",
            rating = 8.5f,
            genres = listOf("Comedy", "Animation", "Family"),
            synopsis = "A gentle giant rabbit wakes up to a peaceful forest morning, until three mischievous rodents push his patience too far and trigger an elaborate slapstick counterattack.",
            posterUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/BigBuckBunny.jpg",
            backdropUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/BigBuckBunny.jpg",
            screenshots = listOf(
                "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/BigBuckBunny.jpg",
                "https://archive.org/services/img/BigBuckBunny_328"
            ),
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 1.0f,
            archiveIdentifier = "BigBuckBunny_328",
            sources = listOf(
                DiscoverStreamSource(
                    id = "blender_bbb_1080",
                    provider = DiscoverProviderId.BLENDER_STUDIO,
                    serverLabel = "Blender CDN • 1080p 60fps MP4",
                    qualityLabel = "1080p HD",
                    resolutionRank = 1080,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
                    directDownloadUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/BigBuckBunny_328/BigBuckBunny_328_archive.torrent",
                    healthScore = 99
                )
            )
        ),
        DiscoverItem(
            id = "blender_elephants_dream",
            canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle("Elephants Dream"),
            title = "Elephants Dream",
            year = 2006,
            category = DiscoverCategory.INDIE_ANIMATION,
            isSeries = false,
            isAnime = false,
            licenseLabel = "CC-BY 2.5 • Orange Open Movie",
            durationLabel = "10m 53s",
            rating = 7.9f,
            genres = listOf("Sci-Fi", "Surreal", "Animation"),
            synopsis = "Two travelers, Proog and Emo, navigate the surreal, ever-shifting biomechanical corridors of a colossal living machine where reality bends to imagination.",
            posterUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/ElephantsDream.jpg",
            backdropUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/ElephantsDream.jpg",
            screenshots = listOf(
                "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/ElephantsDream.jpg",
                "https://archive.org/services/img/ElephantsDream"
            ),
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 1.0f,
            archiveIdentifier = "ElephantsDream",
            sources = listOf(
                DiscoverStreamSource(
                    id = "blender_ed_1080",
                    provider = DiscoverProviderId.BLENDER_STUDIO,
                    serverLabel = "Open Movie Mirror • 1080p MP4",
                    qualityLabel = "1080p HD",
                    resolutionRank = 1080,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
                    directDownloadUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/ElephantsDream/ElephantsDream_archive.torrent",
                    healthScore = 97
                )
            )
        ),
        DiscoverItem(
            id = "blender_caminandes_series",
            canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle("Caminandes"),
            title = "Caminandes: Open Animation Series",
            year = 2016,
            category = DiscoverCategory.WEB_SERIES,
            isSeries = true,
            isAnime = false,
            licenseLabel = "CC-BY 4.0 • Blender Studio",
            durationLabel = "3 Episodes",
            rating = 8.6f,
            genres = listOf("Comedy", "Series", "Animation"),
            synopsis = "Follow Koro the stubborn Patagonian llama across three comedic animated misadventures involving treacherous highways, electric fences, and a rival penguin.",
            posterUrl = "https://archive.org/services/img/Caminandes3Llamigos",
            backdropUrl = "https://archive.org/services/img/CaminandesLlamaDrama",
            screenshots = listOf(
                "https://archive.org/services/img/CaminandesLlamaDrama",
                "https://archive.org/services/img/CaminandesGranDillama",
                "https://archive.org/services/img/Caminandes3Llamigos"
            ),
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 1.0f,
            archiveIdentifier = "Caminandes3Llamigos",
            sources = listOf(
                DiscoverStreamSource(
                    id = "blender_cam_s1_pack",
                    provider = DiscoverProviderId.BLENDER_STUDIO,
                    serverLabel = "Blender Series Mirror • 1080p MP4",
                    qualityLabel = "1080p Series",
                    resolutionRank = 1080,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://archive.org/download/CaminandesLlamaDrama/Caminandes-LlamaDrama-1080p.mp4",
                    directDownloadUrl = "https://archive.org/download/CaminandesLlamaDrama/Caminandes-LlamaDrama-1080p.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/CaminandesLlamaDrama/CaminandesLlamaDrama_archive.torrent",
                    healthScore = 95,
                    isBatchPack = true
                )
            ),
            seasons = listOf(
                DiscoverSeason(
                    seasonNumber = 1,
                    title = "Season 1 • Patagonia Shorts",
                    seasonPackTorrentUrl = "https://archive.org/download/CaminandesLlamaDrama/CaminandesLlamaDrama_archive.torrent",
                    episodes = listOf(
                        DiscoverEpisode(
                            episodeNumber = 1,
                            seasonNumber = 1,
                            title = "Llama Drama",
                            synopsis = "Koro tries to cross a desert highway in Patagonia against impossible odds.",
                            durationLabel = "1m 30s",
                            thumbnailUrl = "https://archive.org/services/img/CaminandesLlamaDrama",
                            streamUrl = "https://archive.org/download/CaminandesLlamaDrama/Caminandes-LlamaDrama-1080p.mp4",
                            directDownloadUrl = "https://archive.org/download/CaminandesLlamaDrama/Caminandes-LlamaDrama-1080p.mp4",
                            torrentOrMagnetUrl = "https://archive.org/download/CaminandesLlamaDrama/CaminandesLlamaDrama_archive.torrent"
                        ),
                        DiscoverEpisode(
                            episodeNumber = 2,
                            seasonNumber = 1,
                            title = "Gran Dillama",
                            synopsis = "Searching for greener grass on the other side of an electric fence.",
                            durationLabel = "2m 26s",
                            thumbnailUrl = "https://archive.org/services/img/CaminandesGranDillama",
                            streamUrl = "https://archive.org/download/CaminandesGranDillama/caminandes_2_gran_dillama_1080p.mp4",
                            directDownloadUrl = "https://archive.org/download/CaminandesGranDillama/caminandes_2_gran_dillama_1080p.mp4",
                            torrentOrMagnetUrl = "https://archive.org/download/CaminandesGranDillama/CaminandesGranDillama_archive.torrent"
                        ),
                        DiscoverEpisode(
                            episodeNumber = 3,
                            seasonNumber = 1,
                            title = "Llamigos",
                            synopsis = "It is winter in Patagonia, and Koro meets Oti, a resourceful penguin, in a battle over the last berries.",
                            durationLabel = "2m 30s",
                            thumbnailUrl = "https://archive.org/services/img/Caminandes3Llamigos",
                            streamUrl = "https://archive.org/download/Caminandes3Llamigos/caminandes_3_llamigos_1080p.mp4",
                            directDownloadUrl = "https://archive.org/download/Caminandes3Llamigos/caminandes_3_llamigos_1080p.mp4",
                            torrentOrMagnetUrl = "https://archive.org/download/Caminandes3Llamigos/Caminandes3Llamigos_archive.torrent"
                        )
                    )
                )
            )
        ),
        DiscoverItem(
            id = "blender_spring",
            canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle("Spring"),
            title = "Spring",
            year = 2019,
            category = DiscoverCategory.BLENDER_4K,
            isSeries = false,
            isAnime = false,
            licenseLabel = "CC-BY 4.0 • Blender Studio",
            durationLabel = "7m 44s",
            rating = 8.4f,
            genres = listOf("Fantasy", "Adventure", "Animation"),
            synopsis = "A shepherd girl and her dog confront ancient mountain spirits to reawaken the cycle of life and bring spring back to a mist-shrouded valley.",
            posterUrl = "https://archive.org/services/img/SpringBlenderOpenMovie",
            backdropUrl = "https://archive.org/services/img/SpringBlenderOpenMovie",
            screenshots = listOf("https://archive.org/services/img/SpringBlenderOpenMovie"),
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 1.0f,
            archiveIdentifier = "SpringBlenderOpenMovie",
            relatedFranchiseTitles = listOf("Charge", "Wing It!", "Coffee Run", "Sintel"),
            sources = listOf(
                DiscoverStreamSource(
                    id = "blender_spring_4k",
                    provider = DiscoverProviderId.BLENDER_STUDIO,
                    serverLabel = "Internet Archive Mirror • 4K/1080p",
                    qualityLabel = "4K Open Movie",
                    resolutionRank = 2160,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://archive.org/download/SpringBlenderOpenMovie/Spring%20-%20Blender%20Open%20Movie.mp4",
                    directDownloadUrl = "https://archive.org/download/SpringBlenderOpenMovie/Spring%20-%20Blender%20Open%20Movie.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/SpringBlenderOpenMovie/SpringBlenderOpenMovie_archive.torrent",
                    healthScore = 94
                )
            )
        ),
        DiscoverItem(
            id = "blender_charge",
            canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle("Charge"),
            title = "Charge",
            year = 2022,
            category = DiscoverCategory.BLENDER_4K,
            isSeries = false,
            isAnime = false,
            licenseLabel = "CC-BY 4.0 • Blender Studio",
            durationLabel = "4m 30s",
            rating = 8.6f,
            genres = listOf("Sci-Fi", "Action", "Animation"),
            synopsis = "In an energy-starved dystopian factory, an impoverished scavenger breaks into a heavily guarded power station and confronts a relentless robotic guardian.",
            posterUrl = "https://archive.org/services/img/charge-blender-open-movie",
            backdropUrl = "https://archive.org/services/img/charge-blender-open-movie",
            screenshots = listOf("https://archive.org/services/img/charge-blender-open-movie"),
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 1.0f,
            archiveIdentifier = "charge-blender-open-movie",
            relatedFranchiseTitles = listOf("Tears of Steel", "Spring", "Wing It!", "Agent 327"),
            sources = listOf(
                DiscoverStreamSource(
                    id = "blender_charge_4k",
                    provider = DiscoverProviderId.BLENDER_STUDIO,
                    serverLabel = "Blender Open Mirror • 4K/1080p",
                    qualityLabel = "4K HDR",
                    resolutionRank = 2160,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://archive.org/download/charge-blender-open-movie/CHARGE%20-%20Blender%20Open%20Movie.mp4",
                    directDownloadUrl = "https://archive.org/download/charge-blender-open-movie/CHARGE%20-%20Blender%20Open%20Movie.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/charge-blender-open-movie/charge-blender-open-movie_archive.torrent",
                    healthScore = 95
                )
            )
        ),
        DiscoverItem(
            id = "blender_wing_it",
            canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle("Wing It"),
            title = "Wing It!",
            year = 2023,
            category = DiscoverCategory.BLENDER_4K,
            isSeries = false,
            isAnime = false,
            licenseLabel = "CC-BY 4.0 • Blender Studio",
            durationLabel = "3m 10s",
            rating = 8.3f,
            genres = listOf("Comedy", "Animation", "Family"),
            synopsis = "A stubborn dog and an overly confident cat try to launch a homemade rocket into the sky, with slapstick chaos at every turn.",
            posterUrl = "https://archive.org/services/img/wing-it-blender-open-movie",
            backdropUrl = "https://archive.org/services/img/wing-it-blender-open-movie",
            screenshots = listOf("https://archive.org/services/img/wing-it-blender-open-movie"),
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 1.0f,
            archiveIdentifier = "wing-it-blender-open-movie",
            relatedFranchiseTitles = listOf("Caminandes Series", "Big Buck Bunny", "Coffee Run"),
            sources = listOf(
                DiscoverStreamSource(
                    id = "blender_wing_it_1080",
                    provider = DiscoverProviderId.BLENDER_STUDIO,
                    serverLabel = "Blender Open Mirror • 1080p",
                    qualityLabel = "1080p HD",
                    resolutionRank = 1080,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://archive.org/download/wing-it-blender-open-movie/Wing%20It%21%20-%20Blender%20Open%20Movie.mp4",
                    directDownloadUrl = "https://archive.org/download/wing-it-blender-open-movie/Wing%20It%21%20-%20Blender%20Open%20Movie.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/wing-it-blender-open-movie/wing-it-blender-open-movie_archive.torrent",
                    healthScore = 94
                )
            )
        ),
        DiscoverItem(
            id = "blender_coffee_run",
            canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle("Coffee Run"),
            title = "Coffee Run",
            year = 2020,
            category = DiscoverCategory.BLENDER_4K,
            isSeries = false,
            isAnime = false,
            licenseLabel = "CC-BY 4.0 • Blender Studio",
            durationLabel = "3m 14s",
            rating = 8.1f,
            genres = listOf("Drama", "Animation", "Short"),
            synopsis = "Fueled by caffeine, a young woman runs through the bittersweet memories of her past in a stylized one-shot animated journey.",
            posterUrl = "https://archive.org/services/img/CoffeeRunBlenderOpenMovie",
            backdropUrl = "https://archive.org/services/img/CoffeeRunBlenderOpenMovie",
            screenshots = listOf("https://archive.org/services/img/CoffeeRunBlenderOpenMovie"),
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 1.0f,
            archiveIdentifier = "CoffeeRunBlenderOpenMovie",
            relatedFranchiseTitles = listOf("Spring", "Sintel", "Wing It!"),
            sources = listOf(
                DiscoverStreamSource(
                    id = "blender_coffee_run_1080",
                    provider = DiscoverProviderId.BLENDER_STUDIO,
                    serverLabel = "Blender Open Mirror • 1080p",
                    qualityLabel = "1080p HD",
                    resolutionRank = 1080,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://archive.org/download/CoffeeRunBlenderOpenMovie/Coffee%20Run%20-%20Blender%20Open%20Movie.mp4",
                    directDownloadUrl = "https://archive.org/download/CoffeeRunBlenderOpenMovie/Coffee%20Run%20-%20Blender%20Open%20Movie.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/CoffeeRunBlenderOpenMovie/CoffeeRunBlenderOpenMovie_archive.torrent",
                    healthScore = 93
                )
            )
        ),
        DiscoverItem(
            id = "blender_agent_327",
            canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle("Agent 327 Operation Barbershop"),
            title = "Agent 327: Operation Barbershop",
            year = 2017,
            category = DiscoverCategory.BLENDER_4K,
            isSeries = false,
            isAnime = false,
            licenseLabel = "CC-BY 4.0 • Blender Studio",
            durationLabel = "3m 51s",
            rating = 8.5f,
            genres = listOf("Action", "Spy", "Comedy", "Animation"),
            synopsis = "Dutch secret agent Hendrik IJzerbroot visits an Amsterdam barbershop for a routine trim, only to uncover a trap laid by his nemesis Boris Kloris.",
            posterUrl = "https://archive.org/services/img/Agent327OperationBarbershop",
            backdropUrl = "https://archive.org/services/img/Agent327OperationBarbershop",
            screenshots = listOf("https://archive.org/services/img/Agent327OperationBarbershop"),
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 1.0f,
            archiveIdentifier = "Agent327OperationBarbershop",
            relatedFranchiseTitles = listOf("Charge", "Tears of Steel", "Sintel"),
            sources = listOf(
                DiscoverStreamSource(
                    id = "blender_agent_327_4k",
                    provider = DiscoverProviderId.BLENDER_STUDIO,
                    serverLabel = "Blender Open Mirror • 4K/1080p",
                    qualityLabel = "4K Master",
                    resolutionRank = 2160,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://archive.org/download/Agent327OperationBarbershop/Agent%20327%20Operation%20Barbershop.mp4",
                    directDownloadUrl = "https://archive.org/download/Agent327OperationBarbershop/Agent%20327%20Operation%20Barbershop.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/Agent327OperationBarbershop/Agent327OperationBarbershop_archive.torrent",
                    healthScore = 95
                )
            )
        )
    )

    fun openCommonsCinemaSeeds(): List<DiscoverItem> = listOf(
        DiscoverItem(
            id = "commons_night_of_living_dead",
            canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle("Night of the Living Dead"),
            title = "Night of the Living Dead",
            year = 1968,
            category = DiscoverCategory.SCIFI_NOIR,
            isSeries = false,
            isAnime = false,
            licenseLabel = "Public Domain • Classic Cinema",
            durationLabel = "1h 36m",
            rating = 7.9f,
            genres = listOf("Horror", "Sci-Fi", "Classic"),
            synopsis = "A group of strangers trapped in a rural Pennsylvania farmhouse fight to survive through the night as the newly dead rise around them.",
            posterUrl = "https://archive.org/services/img/night_of_the_living_dead",
            backdropUrl = "https://archive.org/services/img/night_of_the_living_dead",
            screenshots = listOf("https://archive.org/services/img/night_of_the_living_dead"),
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 0.98f,
            archiveIdentifier = "night_of_the_living_dead",
            sources = listOf(
                DiscoverStreamSource(
                    id = "ia_notld_mp4",
                    provider = DiscoverProviderId.INTERNET_ARCHIVE,
                    serverLabel = "Internet Archive • Direct MP4 + Torrent",
                    qualityLabel = "720p Restored",
                    resolutionRank = 720,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://archive.org/download/night_of_the_living_dead/night_of_the_living_dead_512kb.mp4",
                    directDownloadUrl = "https://archive.org/download/night_of_the_living_dead/night_of_the_living_dead_512kb.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/night_of_the_living_dead/night_of_the_living_dead_archive.torrent",
                    healthScore = 94
                )
            )
        ),
        DiscoverItem(
            id = "commons_charade_1963",
            canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle("Charade"),
            title = "Charade",
            year = 1963,
            category = DiscoverCategory.MOVIES,
            isSeries = false,
            isAnime = false,
            licenseLabel = "Public Domain • Classic Thriller",
            durationLabel = "1h 53m",
            rating = 8.0f,
            genres = listOf("Mystery", "Thriller", "Romance"),
            synopsis = "Romance and suspense collide in Paris as a young widow is pursued by ruthless men hunting a missing fortune her late husband left behind.",
            posterUrl = "https://archive.org/services/img/Charade1963_201507",
            backdropUrl = "https://archive.org/services/img/Charade1963_201507",
            screenshots = listOf("https://archive.org/services/img/Charade1963_201507"),
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 0.98f,
            archiveIdentifier = "Charade1963_201507",
            sources = listOf(
                DiscoverStreamSource(
                    id = "ia_charade_mp4",
                    provider = DiscoverProviderId.INTERNET_ARCHIVE,
                    serverLabel = "Open Cinema Archive • MP4 + Torrent",
                    qualityLabel = "720p HD",
                    resolutionRank = 720,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://archive.org/download/Charade1963_201507/Charade1963.mp4",
                    directDownloadUrl = "https://archive.org/download/Charade1963_201507/Charade1963.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/Charade1963_201507/Charade1963_201507_archive.torrent",
                    healthScore = 92
                )
            )
        ),
        DiscoverItem(
            id = "commons_his_girl_friday",
            canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle("His Girl Friday"),
            title = "His Girl Friday",
            year = 1940,
            category = DiscoverCategory.MOVIES,
            isSeries = false,
            isAnime = false,
            licenseLabel = "Public Domain • Classic Comedy",
            durationLabel = "1h 32m",
            rating = 7.9f,
            genres = listOf("Comedy", "Drama", "Romance"),
            synopsis = "A sharp-tongued newspaper editor pulls out every trick in the newsroom to keep his star reporter and ex-wife from remarrying and quitting journalism.",
            posterUrl = "https://archive.org/services/img/his_girl_friday",
            backdropUrl = "https://archive.org/services/img/his_girl_friday",
            screenshots = listOf("https://archive.org/services/img/his_girl_friday"),
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 0.98f,
            archiveIdentifier = "his_girl_friday",
            sources = listOf(
                DiscoverStreamSource(
                    id = "ia_hgf_mp4",
                    provider = DiscoverProviderId.INTERNET_ARCHIVE,
                    serverLabel = "Internet Archive • MP4 + Torrent",
                    qualityLabel = "480p Classic",
                    resolutionRank = 480,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://archive.org/download/his_girl_friday/his_girl_friday_512kb.mp4",
                    directDownloadUrl = "https://archive.org/download/his_girl_friday/his_girl_friday_512kb.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/his_girl_friday/his_girl_friday_archive.torrent",
                    healthScore = 91
                )
            )
        ),
        DiscoverItem(
            id = "commons_house_on_haunted_hill",
            canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle("House on Haunted Hill"),
            title = "House on Haunted Hill",
            year = 1959,
            category = DiscoverCategory.SCIFI_NOIR,
            isSeries = false,
            isAnime = false,
            licenseLabel = "Public Domain • Classic Mystery",
            durationLabel = "1h 15m",
            rating = 7.4f,
            genres = listOf("Horror", "Mystery", "Noir"),
            synopsis = "An eccentric millionaire offers five guests $10,000 each if they can survive a locked-in night inside a supposedly haunted mansion.",
            posterUrl = "https://archive.org/services/img/house_on_haunted_hill_ipod",
            backdropUrl = "https://archive.org/services/img/house_on_haunted_hill_ipod",
            screenshots = listOf("https://archive.org/services/img/house_on_haunted_hill_ipod"),
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 0.97f,
            archiveIdentifier = "house_on_haunted_hill_ipod",
            sources = listOf(
                DiscoverStreamSource(
                    id = "ia_hohh_mp4",
                    provider = DiscoverProviderId.INTERNET_ARCHIVE,
                    serverLabel = "Open Archive • Direct MP4 + Torrent",
                    qualityLabel = "720p HD",
                    resolutionRank = 720,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://archive.org/download/house_on_haunted_hill_ipod/house_on_haunted_hill_512kb.mp4",
                    directDownloadUrl = "https://archive.org/download/house_on_haunted_hill_ipod/house_on_haunted_hill_512kb.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/house_on_haunted_hill_ipod/house_on_haunted_hill_ipod_archive.torrent",
                    healthScore = 90
                )
            )
        ),
        DiscoverItem(
            id = "commons_gullivers_travels_anime",
            canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle("Gullivers Travels Animation"),
            title = "Gulliver's Travels (Classic Feature Animation)",
            year = 1939,
            category = DiscoverCategory.ANIME,
            isSeries = false,
            isAnime = true,
            licenseLabel = "Public Domain • Classic Feature Animation",
            durationLabel = "1h 16m",
            rating = 7.3f,
            genres = listOf("Animation", "Adventure", "Fantasy"),
            synopsis = "Shipwrecked explorer Lemuel Gulliver washes ashore on the tiny island kingdom of Lilliput, where two rival monarchs are on the brink of war.",
            posterUrl = "https://archive.org/services/img/gullivers_travels1939",
            backdropUrl = "https://archive.org/services/img/gullivers_travels1939",
            screenshots = listOf("https://archive.org/services/img/gullivers_travels1939"),
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 0.96f,
            archiveIdentifier = "gullivers_travels1939",
            sources = listOf(
                DiscoverStreamSource(
                    id = "ia_gulliver",
                    provider = DiscoverProviderId.INTERNET_ARCHIVE,
                    serverLabel = "Internet Archive • Animation Stream + Torrent",
                    qualityLabel = "720p Restored",
                    resolutionRank = 720,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://archive.org/download/gullivers_travels1939/gullivers_travels1939_512kb.mp4",
                    directDownloadUrl = "https://archive.org/download/gullivers_travels1939/gullivers_travels1939_512kb.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/gullivers_travels1939/gullivers_travels1939_archive.torrent",
                    healthScore = 91
                )
            )
        )
    )
}
