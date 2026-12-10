package com.emptysol.aeroplayer.domain.model

/**
 * Unified category taxonomy for the replaceable authorized catalog layer.
 */
enum class MediaCategory {
    MOVIE,
    TV,
    ANIME,
    DOCUMENTARY,
    MUSIC,
    BOOK,
    OTHER
}

/**
 * Explicit rights-verification status. Presence of a provider `licenseUrl` never
 * automatically grants `VERIFIED` status without passing a rights-verification policy.
 */
enum class LicenseStatus(val label: String) {
    VERIFIED("Verified"),
    UNVERIFIED("Unverified"),
    RESTRICTED("Restricted"),
    UNKNOWN("Unknown")
}

/**
 * Unified authorized catalog item that cleanly separates provider detail pages,
 * authorized HTTP downloads, playback streams, and optional authorized P2P references.
 */
data class CatalogItem(
    val id: String,
    val sourceId: String,
    val sourceItemId: String,
    val title: String,
    val description: String? = null,
    val creator: String? = null,
    val category: MediaCategory = MediaCategory.OTHER,
    val year: Int? = null,
    val thumbnailUrl: String? = null,
    val detailUrl: String? = null,
    val downloadUrl: String? = null,
    val streamUrl: String? = null,
    val magnetUri: String? = null,
    val torrentFileUrl: String? = null,
    val licenseUrl: String? = null,
    val licenseStatus: LicenseStatus = LicenseStatus.UNKNOWN,
    val isLicenseVerified: Boolean = false,
    val files: List<CatalogFile> = emptyList()
)

/**
 * Individual file exposed by an authorized catalog provider's metadata API.
 */
data class CatalogFile(
    val name: String,
    val sizeBytes: Long? = null,
    val format: String? = null,
    val downloadUrl: String? = null,
    val streamUrl: String? = null
) {
    val isPlayableVideo: Boolean
        get() {
            val lower = name.lowercase()
            return lower.endsWith(".mp4") ||
                lower.endsWith(".mkv") ||
                lower.endsWith(".webm") ||
                lower.endsWith(".ogv") ||
                lower.endsWith(".m3u8") ||
                lower.endsWith(".mov")
        }

    val isSubtitle: Boolean
        get() {
            val lower = name.lowercase()
            return lower.endsWith(".srt") ||
                lower.endsWith(".vtt") ||
                lower.endsWith(".ass")
        }
}
