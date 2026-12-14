package com.emptysol.aeroplayer.data.database.catalogue

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Phase 2 Explicit Room Database Migration (v26 -> v27).
 * Preserves all existing user tables (`media_items`, `playback_history`, `app_preferences`,
 * `torrent_tasks`, `rss_feeds`) and creates the new Aero Discovery Catalogue schema,
 * foreign keys, indexes, and FTS4 virtual table + sync triggers.
 */
object CatalogueDatabaseMigrations {

    val MIGRATION_26_27 = object : Migration(26, 27) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // 1. catalogue_sources
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_sources` (
                    `sourceId` TEXT NOT NULL,
                    `displayName` TEXT NOT NULL,
                    `category` TEXT NOT NULL,
                    `endpointUrl` TEXT,
                    `enabled` INTEGER NOT NULL,
                    `timeoutMs` INTEGER NOT NULL,
                    `rateLimitPerMinute` INTEGER NOT NULL,
                    `isHealthy` INTEGER NOT NULL,
                    `lastLatencyMs` INTEGER NOT NULL,
                    `lastCheckedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`sourceId`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_sources_category` ON `catalogue_sources` (`category`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_sources_enabled` ON `catalogue_sources` (`enabled`)")

            // 2. catalogue_media_items
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_media_items` (
                    `id` TEXT NOT NULL,
                    `metadataId` TEXT,
                    `metadataProvider` TEXT,
                    `title` TEXT NOT NULL,
                    `normalizedTitle` TEXT NOT NULL,
                    `mediaType` TEXT NOT NULL,
                    `year` INTEGER,
                    `posterUrl` TEXT,
                    `backdropUrl` TEXT,
                    `overview` TEXT,
                    `genresCsv` TEXT NOT NULL,
                    `rating` REAL,
                    `runtimeMinutes` INTEGER,
                    `studioOrNetwork` TEXT,
                    `matchConfidence` REAL NOT NULL,
                    `isAmbiguousMatch` INTEGER NOT NULL,
                    `updatedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_media_items_normalizedTitle` ON `catalogue_media_items` (`normalizedTitle`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_media_items_mediaType` ON `catalogue_media_items` (`mediaType`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_media_items_metadataId` ON `catalogue_media_items` (`metadataId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_media_items_year` ON `catalogue_media_items` (`year`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_media_items_updatedAtMs` ON `catalogue_media_items` (`updatedAtMs`)")

            // 3. catalogue_media_fts (FTS4 content table + sync triggers)
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS `catalogue_media_fts`
                USING FTS4(
                    `title`,
                    `normalizedTitle`,
                    `overview`,
                    `genresCsv`,
                    `studioOrNetwork`,
                    content=`catalogue_media_items`
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_catalogue_media_fts_BEFORE_UPDATE
                BEFORE UPDATE ON `catalogue_media_items` BEGIN
                    DELETE FROM `catalogue_media_fts` WHERE `docid`=OLD.`rowid`;
                END
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_catalogue_media_fts_BEFORE_DELETE
                BEFORE DELETE ON `catalogue_media_items` BEGIN
                    DELETE FROM `catalogue_media_fts` WHERE `docid`=OLD.`rowid`;
                END
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_catalogue_media_fts_AFTER_UPDATE
                AFTER UPDATE ON `catalogue_media_items` BEGIN
                    INSERT INTO `catalogue_media_fts`(`docid`, `title`, `normalizedTitle`, `overview`, `genresCsv`, `studioOrNetwork`)
                    VALUES (NEW.`rowid`, NEW.`title`, NEW.`normalizedTitle`, NEW.`overview`, NEW.`genresCsv`, NEW.`studioOrNetwork`);
                END
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_catalogue_media_fts_AFTER_INSERT
                AFTER INSERT ON `catalogue_media_items` BEGIN
                    INSERT INTO `catalogue_media_fts`(`docid`, `title`, `normalizedTitle`, `overview`, `genresCsv`, `studioOrNetwork`)
                    VALUES (NEW.`rowid`, NEW.`title`, NEW.`normalizedTitle`, NEW.`overview`, NEW.`genresCsv`, NEW.`studioOrNetwork`);
                END
                """.trimIndent()
            )

            // 4. catalogue_series
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_series` (
                    `mediaId` TEXT NOT NULL,
                    `status` TEXT,
                    `totalSeasons` INTEGER NOT NULL,
                    `totalEpisodes` INTEGER NOT NULL,
                    `officialSite` TEXT,
                    `castCsv` TEXT NOT NULL,
                    PRIMARY KEY(`mediaId`),
                    FOREIGN KEY(`mediaId`) REFERENCES `catalogue_media_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_catalogue_series_mediaId` ON `catalogue_series` (`mediaId`)")

            // 5. catalogue_seasons
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_seasons` (
                    `id` TEXT NOT NULL,
                    `mediaId` TEXT NOT NULL,
                    `seasonNumber` INTEGER NOT NULL,
                    `title` TEXT NOT NULL,
                    `overview` TEXT,
                    `posterUrl` TEXT,
                    `episodeCount` INTEGER NOT NULL,
                    `airYear` INTEGER,
                    `isSpecialSeason` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`mediaId`) REFERENCES `catalogue_media_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_seasons_mediaId` ON `catalogue_seasons` (`mediaId`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_catalogue_seasons_mediaId_seasonNumber` ON `catalogue_seasons` (`mediaId`, `seasonNumber`)")

            // 6. catalogue_episodes
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_episodes` (
                    `id` TEXT NOT NULL,
                    `mediaId` TEXT NOT NULL,
                    `seasonId` TEXT NOT NULL,
                    `seasonNumber` INTEGER NOT NULL,
                    `episodeNumber` INTEGER NOT NULL,
                    `absoluteEpisodeNumber` INTEGER,
                    `title` TEXT NOT NULL,
                    `overview` TEXT,
                    `stillUrl` TEXT,
                    `airDate` TEXT,
                    `runtimeMinutes` INTEGER,
                    `isSpecialOrOva` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`mediaId`) REFERENCES `catalogue_media_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`seasonId`) REFERENCES `catalogue_seasons`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_episodes_mediaId` ON `catalogue_episodes` (`mediaId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_episodes_seasonId` ON `catalogue_episodes` (`seasonId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_episodes_mediaId_seasonNumber_episodeNumber` ON `catalogue_episodes` (`mediaId`, `seasonNumber`, `episodeNumber`)")

            // 7. catalogue_releases
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_releases` (
                    `id` TEXT NOT NULL,
                    `mediaId` TEXT NOT NULL,
                    `episodeId` TEXT,
                    `infoHash` TEXT,
                    `sourceId` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `rawFilename` TEXT NOT NULL,
                    `season` INTEGER,
                    `episode` INTEGER,
                    `additionalEpisodesCsv` TEXT NOT NULL,
                    `isSeasonPack` INTEGER NOT NULL,
                    `quality` TEXT,
                    `codec` TEXT,
                    `container` TEXT,
                    `audio` TEXT,
                    `hdrFormat` TEXT,
                    `edition` TEXT,
                    `releaseGroup` TEXT,
                    `fileSize` INTEGER,
                    `seeders` INTEGER,
                    `streamUrl` TEXT,
                    `magnetOrTorrentUrl` TEXT,
                    `subtitleUrl` TEXT,
                    `contentFingerprint` TEXT,
                    `extractionConfidence` REAL NOT NULL,
                    `authorized` INTEGER NOT NULL,
                    `discoveredAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`mediaId`) REFERENCES `catalogue_media_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_releases_mediaId` ON `catalogue_releases` (`mediaId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_releases_episodeId` ON `catalogue_releases` (`episodeId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_releases_infoHash` ON `catalogue_releases` (`infoHash`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_releases_sourceId` ON `catalogue_releases` (`sourceId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_releases_mediaId_season_episode` ON `catalogue_releases` (`mediaId`, `season`, `episode`)")

            // 8. catalogue_download_jobs
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_download_jobs` (
                    `jobId` TEXT NOT NULL,
                    `releaseId` TEXT NOT NULL,
                    `mediaId` TEXT NOT NULL,
                    `episodeId` TEXT,
                    `infoHash` TEXT,
                    `transportType` TEXT NOT NULL,
                    `status` TEXT NOT NULL,
                    `progress` REAL NOT NULL,
                    `downloadedBytes` INTEGER NOT NULL,
                    `totalBytes` INTEGER NOT NULL,
                    `saveUriOrPath` TEXT,
                    `createdAtMs` INTEGER NOT NULL,
                    `updatedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`jobId`),
                    FOREIGN KEY(`mediaId`) REFERENCES `catalogue_media_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_download_jobs_mediaId` ON `catalogue_download_jobs` (`mediaId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_download_jobs_releaseId` ON `catalogue_download_jobs` (`releaseId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_download_jobs_infoHash` ON `catalogue_download_jobs` (`infoHash`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_download_jobs_status` ON `catalogue_download_jobs` (`status`)")

            // 9. catalogue_user_collections
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_user_collections` (
                    `id` TEXT NOT NULL,
                    `mediaId` TEXT NOT NULL,
                    `collectionType` TEXT NOT NULL,
                    `userRating` INTEGER,
                    `notes` TEXT,
                    `addedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`mediaId`) REFERENCES `catalogue_media_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_user_collections_mediaId` ON `catalogue_user_collections` (`mediaId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_user_collections_collectionType` ON `catalogue_user_collections` (`collectionType`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_catalogue_user_collections_mediaId_collectionType` ON `catalogue_user_collections` (`mediaId`, `collectionType`)")

            // 10. App Mode Switcher & Default Launch Mode columns on app_preferences (idempotent)
            runCatching {
                db.execSQL("ALTER TABLE `app_preferences` ADD COLUMN `defaultLaunchMode` TEXT NOT NULL DEFAULT 'PLAYER'")
            }
            runCatching {
                db.execSQL("ALTER TABLE `app_preferences` ADD COLUMN `lastActiveAppMode` TEXT NOT NULL DEFAULT 'PLAYER'")
            }
        }
    }

    val MIGRATION_27_28 = object : Migration(27, 28) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_media_aliases` (
                    `id` TEXT NOT NULL,
                    `mediaId` TEXT NOT NULL,
                    `aliasTitle` TEXT NOT NULL,
                    `normalizedAlias` TEXT NOT NULL,
                    `language` TEXT,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`mediaId`) REFERENCES `catalogue_media_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_media_aliases_mediaId` ON `catalogue_media_aliases` (`mediaId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_media_aliases_normalizedAlias` ON `catalogue_media_aliases` (`normalizedAlias`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_media_external_ids` (
                    `id` TEXT NOT NULL,
                    `mediaId` TEXT NOT NULL,
                    `provider` TEXT NOT NULL,
                    `externalId` TEXT NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`mediaId`) REFERENCES `catalogue_media_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_media_external_ids_mediaId` ON `catalogue_media_external_ids` (`mediaId`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_catalogue_media_external_ids_provider_externalId` ON `catalogue_media_external_ids` (`provider`, `externalId`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_source_observations` (
                    `id` TEXT NOT NULL,
                    `releaseId` TEXT NOT NULL,
                    `sourceId` TEXT NOT NULL,
                    `seeders` INTEGER,
                    `leechers` INTEGER,
                    `observedAtMs` INTEGER NOT NULL,
                    `isAvailable` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`releaseId`) REFERENCES `catalogue_releases`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_source_observations_releaseId` ON `catalogue_source_observations` (`releaseId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_source_observations_sourceId` ON `catalogue_source_observations` (`sourceId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_source_observations_releaseId_sourceId_observedAtMs` ON `catalogue_source_observations` (`releaseId`, `sourceId`, `observedAtMs`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_pending_identity_reviews` (
                    `id` TEXT NOT NULL,
                    `incomingTitle` TEXT NOT NULL,
                    `incomingCategory` TEXT NOT NULL,
                    `incomingYear` INTEGER,
                    `sourceId` TEXT NOT NULL,
                    `candidateMediaIdsCsv` TEXT NOT NULL,
                    `topConfidence` REAL NOT NULL,
                    `status` TEXT NOT NULL,
                    `createdAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_pending_identity_reviews_status` ON `catalogue_pending_identity_reviews` (`status`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_pending_identity_reviews_createdAtMs` ON `catalogue_pending_identity_reviews` (`createdAtMs`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_metadata_provenance` (
                    `id` TEXT NOT NULL,
                    `mediaId` TEXT NOT NULL,
                    `fieldName` TEXT NOT NULL,
                    `providerId` TEXT NOT NULL,
                    `confidence` REAL NOT NULL,
                    `updatedAtMs` INTEGER NOT NULL,
                    `expiresAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`mediaId`) REFERENCES `catalogue_media_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_metadata_provenance_mediaId` ON `catalogue_metadata_provenance` (`mediaId`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_catalogue_metadata_provenance_mediaId_fieldName` ON `catalogue_metadata_provenance` (`mediaId`, `fieldName`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_user_library` (
                    `id` TEXT NOT NULL,
                    `profileId` TEXT NOT NULL,
                    `mediaId` TEXT NOT NULL,
                    `watchStatus` TEXT NOT NULL,
                    `isFavorite` INTEGER NOT NULL,
                    `inWatchlist` INTEGER NOT NULL,
                    `userRating` INTEGER,
                    `notes` TEXT,
                    `updatedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`mediaId`) REFERENCES `catalogue_media_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_user_library_mediaId` ON `catalogue_user_library` (`mediaId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_user_library_profileId_watchStatus` ON `catalogue_user_library` (`profileId`, `watchStatus`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_user_library_profileId_isFavorite` ON `catalogue_user_library` (`profileId`, `isFavorite`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_catalogue_user_library_profileId_mediaId` ON `catalogue_user_library` (`profileId`, `mediaId`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_watch_progress` (
                    `id` TEXT NOT NULL,
                    `profileId` TEXT NOT NULL,
                    `mediaId` TEXT NOT NULL,
                    `seasonNumber` INTEGER NOT NULL,
                    `episodeNumber` INTEGER NOT NULL,
                    `positionMs` INTEGER NOT NULL,
                    `durationMs` INTEGER NOT NULL,
                    `completed` INTEGER NOT NULL,
                    `sourceUri` TEXT,
                    `episodeTitle` TEXT,
                    `updatedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`mediaId`) REFERENCES `catalogue_media_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_watch_progress_mediaId` ON `catalogue_watch_progress` (`mediaId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_watch_progress_profileId_updatedAtMs` ON `catalogue_watch_progress` (`profileId`, `updatedAtMs`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_catalogue_watch_progress_profileId_mediaId_seasonNumber_episodeNumber` ON `catalogue_watch_progress` (`profileId`, `mediaId`, `seasonNumber`, `episodeNumber`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_custom_collections` (
                    `id` TEXT NOT NULL,
                    `profileId` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `description` TEXT,
                    `createdAtMs` INTEGER NOT NULL,
                    `updatedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_custom_collections_profileId` ON `catalogue_custom_collections` (`profileId`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_custom_collection_items` (
                    `collectionId` TEXT NOT NULL,
                    `mediaId` TEXT NOT NULL,
                    `addedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`collectionId`, `mediaId`),
                    FOREIGN KEY(`collectionId`) REFERENCES `catalogue_custom_collections`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`mediaId`) REFERENCES `catalogue_media_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_custom_collection_items_collectionId` ON `catalogue_custom_collection_items` (`collectionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_custom_collection_items_mediaId` ON `catalogue_custom_collection_items` (`mediaId`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_source_sync_states` (
                    `id` TEXT NOT NULL,
                    `sourceId` TEXT NOT NULL,
                    `categoryKey` TEXT NOT NULL,
                    `cursorToken` TEXT,
                    `lastSyncAtMs` INTEGER NOT NULL,
                    `lastSuccessAtMs` INTEGER NOT NULL,
                    `consecutiveFailures` INTEGER NOT NULL,
                    `backoffUntilMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_catalogue_source_sync_states_sourceId_categoryKey` ON `catalogue_source_sync_states` (`sourceId`, `categoryKey`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_source_sync_states_sourceId` ON `catalogue_source_sync_states` (`sourceId`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_source_sync_runs` (
                    `id` TEXT NOT NULL,
                    `sourceId` TEXT NOT NULL,
                    `startedAtMs` INTEGER NOT NULL,
                    `finishedAtMs` INTEGER NOT NULL,
                    `status` TEXT NOT NULL,
                    `itemsFetched` INTEGER NOT NULL,
                    `itemsIngested` INTEGER NOT NULL,
                    `errorMessage` TEXT,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_source_sync_runs_sourceId` ON `catalogue_source_sync_runs` (`sourceId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_source_sync_runs_startedAtMs` ON `catalogue_source_sync_runs` (`startedAtMs`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `catalogue_search_history` (
                    `id` TEXT NOT NULL,
                    `query` TEXT NOT NULL,
                    `normalizedQuery` TEXT NOT NULL,
                    `searchedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_catalogue_search_history_normalizedQuery` ON `catalogue_search_history` (`normalizedQuery`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalogue_search_history_searchedAtMs` ON `catalogue_search_history` (`searchedAtMs`)")
        }
    }

    val MIGRATION_28_29 = object : Migration(28, 29) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_items_isVideo_dateAdded` ON `media_items` (`isVideo`, `dateAdded`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_items_path` ON `media_items` (`path`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_history_lastPlayedTime` ON `playback_history` (`lastPlayedTime`)")
        }
    }

    val MIGRATION_29_30 = object : Migration(29, 30) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `seanime_continuity` (
                    `mediaId` INTEGER NOT NULL,
                    `title` TEXT NOT NULL,
                    `posterUrl` TEXT,
                    `episodeNumber` INTEGER NOT NULL,
                    `currentTimeSec` REAL NOT NULL,
                    `durationSec` REAL NOT NULL,
                    `filepath` TEXT NOT NULL,
                    `kind` TEXT NOT NULL,
                    `updatedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`mediaId`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_seanime_continuity_updatedAtMs` ON `seanime_continuity` (`updatedAtMs`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `seanime_playlists` (
                    `id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `createdAtMs` INTEGER NOT NULL,
                    `updatedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_seanime_playlists_updatedAtMs` ON `seanime_playlists` (`updatedAtMs`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `seanime_playlist_episodes` (
                    `id` TEXT NOT NULL,
                    `playlistId` TEXT NOT NULL,
                    `mediaId` INTEGER NOT NULL,
                    `episodeNumber` INTEGER NOT NULL,
                    `displayTitle` TEXT NOT NULL,
                    `episodeTitle` TEXT NOT NULL,
                    `streamOrLocalUri` TEXT NOT NULL,
                    `watchType` TEXT NOT NULL,
                    `isCompleted` INTEGER NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`playlistId`) REFERENCES `seanime_playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_seanime_playlist_episodes_playlistId` ON `seanime_playlist_episodes` (`playlistId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_seanime_playlist_episodes_playlistId_sortOrder` ON `seanime_playlist_episodes` (`playlistId`, `sortOrder`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `seanime_missed_sequels` (
                    `mediaId` INTEGER NOT NULL,
                    `title` TEXT NOT NULL,
                    `coverImage` TEXT,
                    `format` TEXT NOT NULL,
                    `episodes` INTEGER NOT NULL,
                    `parentMediaId` INTEGER NOT NULL,
                    `parentTitle` TEXT NOT NULL,
                    `updatedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`mediaId`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_seanime_missed_sequels_updatedAtMs` ON `seanime_missed_sequels` (`updatedAtMs`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `seanime_auto_download_rules` (
                    `id` TEXT NOT NULL,
                    `mediaId` INTEGER NOT NULL,
                    `queryTitle` TEXT NOT NULL,
                    `releaseGroup` TEXT NOT NULL,
                    `resolution` TEXT NOT NULL,
                    `excludeTerms` TEXT NOT NULL,
                    `episodeFilter` TEXT NOT NULL,
                    `feedUrl` TEXT NOT NULL,
                    `minSeeders` INTEGER NOT NULL,
                    `enabled` INTEGER NOT NULL,
                    `autoEnqueue` INTEGER NOT NULL,
                    `lastMatchedTitle` TEXT NOT NULL,
                    `lastMatchedInfoHash` TEXT NOT NULL,
                    `lastMatchedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_seanime_auto_download_rules_enabled` ON `seanime_auto_download_rules` (`enabled`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `seanime_local_library_items` (
                    `uriString` TEXT NOT NULL,
                    `displayName` TEXT NOT NULL,
                    `folderUri` TEXT NOT NULL,
                    `parsedTitle` TEXT NOT NULL,
                    `normalizedTitle` TEXT NOT NULL,
                    `episodeNumber` INTEGER,
                    `seasonNumber` INTEGER,
                    `resolution` TEXT NOT NULL,
                    `releaseGroup` TEXT NOT NULL,
                    `matchedMediaId` TEXT,
                    `matchedTitle` TEXT,
                    `matchConfidence` REAL NOT NULL,
                    `isMangaArchive` INTEGER NOT NULL,
                    `fileSizeBytes` INTEGER NOT NULL,
                    `scannedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`uriString`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_seanime_local_library_items_normalizedTitle` ON `seanime_local_library_items` (`normalizedTitle`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_seanime_local_library_items_matchedMediaId` ON `seanime_local_library_items` (`matchedMediaId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_seanime_local_library_items_scannedAtMs` ON `seanime_local_library_items` (`scannedAtMs`)")
        }
    }
}
