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
}
