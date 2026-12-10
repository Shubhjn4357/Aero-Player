package com.emptysol.aeroplayer.domain.policy

import com.emptysol.aeroplayer.domain.model.CatalogItem
import com.emptysol.aeroplayer.domain.model.LicenseStatus
import java.net.URI
import java.util.Locale

data class RightsEvaluation(
    val status: LicenseStatus,
    val isLicenseVerified: Boolean,
    val playbackPermitted: Boolean,
    val downloadPermitted: Boolean,
    val reason: String
)

/**
 * Explicit Rights-Verification Policy (Plan Phase 12, Sections 8 & 12):
 * Decides whether a [CatalogItem] is cleared for playback or download rather than
 * blindly trusting the mere presence of a `licenseUrl` field.
 */
object RightsVerificationPolicy {

    private val VERIFIED_OPEN_LICENSE_HOSTS = setOf(
        "creativecommons.org",
        "www.creativecommons.org",
        "studio.blender.org",
        "www.blender.org"
    )

    private val VERIFIED_CC_PATH_PREFIXES = listOf(
        "/publicdomain/zero/",
        "/publicdomain/mark/",
        "/licenses/by/",
        "/licenses/by-sa/",
        "/licenses/by-nc/",
        "/licenses/by-nc-sa/"
    )

    private val TRUSTED_OPEN_SOURCES = setOf(
        "blender_studio",
        "public_domain_cinema",
        "local_saf_import"
    )

    fun evaluate(item: CatalogItem): RightsEvaluation {
        // 1. User-owned local SAF imports & curated open-license studio sources
        if (item.sourceId.lowercase(Locale.ROOT) in TRUSTED_OPEN_SOURCES) {
            return RightsEvaluation(
                status = LicenseStatus.VERIFIED,
                isLicenseVerified = true,
                playbackPermitted = true,
                downloadPermitted = true,
                reason = "Verified open-license or user-owned media source (${item.sourceId})"
            )
        }

        val rawLicense = item.licenseUrl?.trim()
        if (rawLicense.isNullOrBlank()) {
            return RightsEvaluation(
                status = LicenseStatus.UNKNOWN,
                isLicenseVerified = false,
                playbackPermitted = false,
                downloadPermitted = false,
                reason = "No license metadata provided; verify rights on the provider page before playback or download."
            )
        }

        val lowerLicense = rawLicense.lowercase(Locale.ROOT)
        if (lowerLicense.contains("restricted") || lowerLicense.contains("all-rights-reserved")) {
            return RightsEvaluation(
                status = LicenseStatus.RESTRICTED,
                isLicenseVerified = false,
                playbackPermitted = false,
                downloadPermitted = false,
                reason = "License indicates restricted rights."
            )
        }

        val uri = runCatching { URI(rawLicense) }.getOrNull()
        val scheme = uri?.scheme?.lowercase(Locale.ROOT)
        val host = uri?.host?.lowercase(Locale.ROOT)
        val path = uri?.path?.lowercase(Locale.ROOT).orEmpty()

        if (scheme == "https" && uri.userInfo == null && host != null && host in VERIFIED_OPEN_LICENSE_HOSTS) {
            val isVerifiedCc = if (host.contains("creativecommons.org")) {
                VERIFIED_CC_PATH_PREFIXES.any { path.startsWith(it) }
            } else {
                true
            }
            if (isVerifiedCc) {
                return RightsEvaluation(
                    status = LicenseStatus.VERIFIED,
                    isLicenseVerified = true,
                    playbackPermitted = true,
                    downloadPermitted = true,
                    reason = "Verified Creative Commons / Public Domain license URL"
                )
            }
        }

        return RightsEvaluation(
            status = LicenseStatus.UNVERIFIED,
            isLicenseVerified = false,
            playbackPermitted = false,
            downloadPermitted = false,
            reason = "License URL is present but not automatically verified by policy; review on provider page."
        )
    }

    fun applyPolicy(item: CatalogItem): CatalogItem {
        val eval = evaluate(item)
        return item.copy(
            licenseStatus = eval.status,
            isLicenseVerified = eval.isLicenseVerified
        )
    }
}
