package com.emptysol.aeroplayer.data.source.mapper

import com.emptysol.aeroplayer.data.normalization.ReleaseFilenameParser
import com.emptysol.aeroplayer.data.source.dto.ArchiveDocument
import com.emptysol.aeroplayer.data.source.dto.ArchiveMetadataResponse
import com.emptysol.aeroplayer.data.source.network.ArchiveApi
import com.emptysol.aeroplayer.domain.identity.TitleNormalizer
import com.emptysol.aeroplayer.domain.matching.CatalogueDeduplicator
import com.emptysol.aeroplayer.domain.model.CatalogFile
import com.emptysol.aeroplayer.domain.model.CatalogItem
import com.emptysol.aeroplayer.domain.model.LicenseStatus
import com.emptysol.aeroplayer.domain.model.MediaCategory
import com.emptysol.aeroplayer.domain.model.MediaItem
import com.emptysol.aeroplayer.domain.model.MediaType
import com.emptysol.aeroplayer.domain.model.ReleaseItem
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

/**
 * Maps Internet Archive API DTOs into normalized, security-validated [CatalogItem] models.
 * Deliberately keeps `isLicenseVerified = false` and `licenseStatus = UNVERIFIED/UNKNOWN`
 * because the presence of a `licenseurl` string does not prove per-file rights clearance.
 */
object ArchiveMapper {

    fun toCatalogItem(document: ArchiveDocument): CatalogItem {
        val cleanId = document.identifier.trim()
        val category = mapCategory(document.mediatype)
        val license = document.licenseUrl?.takeIf(::isHttpsUrl)
        val licenseStatus = if (license != null) LicenseStatus.UNVERIFIED else LicenseStatus.UNKNOWN

        return CatalogItem(
            id = "archive:$cleanId",
            sourceId = ArchiveApi.SOURCE_ID,
            sourceItemId = cleanId,
            title = document.title?.takeIf { it.isNotBlank() } ?: cleanId,
            description = document.description,
            creator = document.creator,
            category = category,
            year = parseYear(document.year),
            thumbnailUrl = if (ArchiveApi.IDENTIFIER_REGEX.matches(cleanId)) {
                "https://archive.org/services/img/$cleanId"
            } else null,
            detailUrl = if (ArchiveApi.IDENTIFIER_REGEX.matches(cleanId)) {
                "https://archive.org/details/$cleanId"
            } else null,
            licenseUrl = license,
            licenseStatus = licenseStatus,
            isLicenseVerified = false
        )
    }

    fun attachFiles(
        item: CatalogItem,
        metadata: ArchiveMetadataResponse
    ): CatalogItem {
        val license = metadata.metadata?.licenseurl?.takeIf(::isHttpsUrl) ?: item.licenseUrl
        val licenseStatus = if (license != null) LicenseStatus.UNVERIFIED else LicenseStatus.UNKNOWN

        val files = metadata.files
            .filter { file ->
                file.name.isNotBlank() && !file.name.startsWith(".")
            }
            .mapNotNull { file ->
                val safeDownloadUrl = buildDownloadUrl(item.sourceItemId, file.name) ?: return@mapNotNull null
                val size = file.size?.toLongOrNull()?.takeIf { it >= 0L }
                val playable = isPlayableFilename(file.name)
                CatalogFile(
                    name = file.name,
                    sizeBytes = size,
                    format = file.format,
                    downloadUrl = safeDownloadUrl,
                    streamUrl = if (playable) safeDownloadUrl else null
                )
            }

        val bestVideo = files.firstOrNull { it.isPlayableVideo }
        val officialTorrent = files.firstOrNull { it.name.lowercase(Locale.ROOT).endsWith(".torrent") }

        return item.copy(
            title = metadata.metadata?.title?.takeIf { it.isNotBlank() } ?: item.title,
            description = metadata.metadata?.description ?: item.description,
            creator = metadata.metadata?.creator ?: item.creator,
            year = parseYear(metadata.metadata?.year) ?: item.year,
            category = mapCategory(metadata.metadata?.mediatype).takeIf { it != MediaCategory.OTHER } ?: item.category,
            downloadUrl = bestVideo?.downloadUrl ?: item.downloadUrl,
            streamUrl = bestVideo?.streamUrl ?: item.streamUrl,
            torrentFileUrl = officialTorrent?.downloadUrl ?: item.torrentFileUrl,
            licenseUrl = license,
            licenseStatus = licenseStatus,
            // Presence of a license URL does not prove the specific file is cleared for use.
            isLicenseVerified = false,
            files = files
        )
    }

    fun buildDownloadUrl(identifier: String, filename: String): String? {
        if (!ArchiveApi.IDENTIFIER_REGEX.matches(identifier)) {
            return null
        }
        if (filename.isBlank() ||
            filename.contains("..") ||
            filename.startsWith("/") ||
            filename.contains("\\") ||
            filename.contains('\u0000')
        ) {
            return null
        }

        val encodedName = filename
            .split("/")
            .filter { it.isNotBlank() }
            .joinToString("/") { segment ->
                URLEncoder
                    .encode(segment, Charsets.UTF_8.name())
                    .replace("+", "%20")
            }

        if (encodedName.isBlank()) return null
        return "https://archive.org/download/$identifier/$encodedName"
    }

    fun isHttpsUrl(value: String): Boolean {
        return runCatching {
            val uri = URI(value.trim())
            uri.scheme?.equals("https", ignoreCase = true) == true &&
                !uri.host.isNullOrBlank() &&
                uri.userInfo == null
        }.getOrDefault(false)
    }

    /**
     * Bridges an authorized [CatalogItem] into Room [MediaItem] + [ReleaseItem] entities
     * for unified catalog ingestion and deduplication.
     */
    fun toDomainMediaAndReleases(item: CatalogItem): Pair<MediaItem, List<ReleaseItem>> {
        val mediaType = when (item.category) {
            MediaCategory.MOVIE -> MediaType.MOVIE
            MediaCategory.TV -> MediaType.TV_SERIES
            MediaCategory.ANIME -> MediaType.ANIME
            MediaCategory.DOCUMENTARY -> MediaType.DOCUMENTARY
            else -> MediaType.MOVIE
        }
        val mediaId = CatalogueDeduplicator.computeCanonicalMediaKey(
            title = item.title,
            year = item.year,
            mediaType = mediaType
        )
        val mediaItem = MediaItem(
            id = mediaId,
            metadataId = item.id,
            metadataProvider = item.sourceId,
            title = item.title,
            normalizedTitle = TitleNormalizer.normalize(item.title),
            mediaType = mediaType,
            year = item.year,
            posterUrl = item.thumbnailUrl,
            backdropUrl = item.thumbnailUrl,
            overview = item.description
        )

        val subtitleUrl = item.files.firstOrNull { it.isSubtitle }?.downloadUrl
        val playableFiles = item.files.filter { it.isPlayableVideo }

        val releases = playableFiles.mapIndexed { idx, file ->
            val parsed = ReleaseFilenameParser.parse(file.name)
            ReleaseItem(
                id = "rel_${item.sourceId}_${item.sourceItemId}_$idx",
                mediaId = mediaId,
                infoHash = null,
                sourceId = item.sourceId,
                title = file.name,
                rawFilename = file.name,
                season = parsed.season,
                episode = parsed.episode,
                isSeasonPack = parsed.isSeasonPack,
                quality = parsed.resolution ?: inferQualityFromFormat(file.format),
                codec = parsed.codec,
                container = parsed.container ?: file.name.substringAfterLast('.', "").uppercase(Locale.ROOT).takeIf { it.isNotBlank() },
                audio = parsed.audio,
                hdrFormat = parsed.hdrFormat,
                edition = parsed.edition,
                releaseGroup = parsed.releaseGroup,
                fileSize = file.sizeBytes,
                streamUrl = file.streamUrl,
                magnetOrTorrentUrl = item.torrentFileUrl,
                subtitleUrl = subtitleUrl,
                authorized = item.isLicenseVerified || item.licenseUrl != null
            )
        }

        return mediaItem to releases
    }

    private fun mapCategory(mediatype: String?): MediaCategory {
        return when (mediatype?.lowercase(Locale.ROOT)?.trim()) {
            "movies" -> MediaCategory.MOVIE
            "television", "tv" -> MediaCategory.TV
            "anime" -> MediaCategory.ANIME
            "documentary" -> MediaCategory.DOCUMENTARY
            "audio", "etree" -> MediaCategory.MUSIC
            "texts" -> MediaCategory.BOOK
            else -> MediaCategory.OTHER
        }
    }

    private fun parseYear(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val direct = raw.trim().toIntOrNull()
        if (direct != null && direct in 1880..2100) return direct
        val match = Regex("(19\\d{2}|20\\d{2})").find(raw)?.value?.toIntOrNull()
        return match
    }

    private fun isPlayableFilename(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".mp4") ||
            lower.endsWith(".mkv") ||
            lower.endsWith(".webm") ||
            lower.endsWith(".ogv") ||
            lower.endsWith(".m3u8") ||
            lower.endsWith(".mov")
    }

    private fun inferQualityFromFormat(format: String?): String? {
        if (format.isNullOrBlank()) return null
        val lower = format.lowercase(Locale.ROOT)
        return when {
            lower.contains("2160") || lower.contains("4k") -> "2160p"
            lower.contains("1080") -> "1080p"
            lower.contains("720") -> "720p"
            lower.contains("512kb") || lower.contains("mpeg4") || lower.contains("h.264") -> "480p"
            else -> null
        }
    }
}
