package com.emptysol.aeroplayer.data.library

import com.emptysol.aeroplayer.data.database.catalogue.CatalogueCustomCollectionEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueCustomCollectionItemEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueUserLibraryEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueWatchProgressEntity
import org.json.JSONArray
import org.json.JSONObject

enum class RestoreConflictStrategy {
    MERGE,
    REPLACE
}

data class BackupCollectionRecord(
    val id: String,
    val name: String,
    val description: String?,
    val mediaIds: List<String>,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

data class LibraryBackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val profileId: String = "default",
    val exportedAtMs: Long = System.currentTimeMillis(),
    val libraryEntries: List<CatalogueUserLibraryEntity> = emptyList(),
    val watchProgress: List<CatalogueWatchProgressEntity> = emptyList(),
    val customCollections: List<BackupCollectionRecord> = emptyList()
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 2
    }
}

class LibraryBackupValidationException(message: String) : IllegalArgumentException(message)

/**
 * Versioned JSON Backup & Restore codec with strict schema validation.
 */
object LibraryBackupCodec {

    private val ALLOWED_WATCH_STATUSES = setOf(
        "PLAN_TO_WATCH", "WATCHING", "COMPLETED", "ON_HOLD", "DROPPED"
    )

    fun encode(payload: LibraryBackupPayload): String {
        val root = JSONObject().apply {
            put("app", "AeroPlayer")
            put("schemaVersion", payload.schemaVersion)
            put("profileId", payload.profileId)
            put("exportedAtMs", payload.exportedAtMs)

            put("libraryEntries", JSONArray().apply {
                payload.libraryEntries.forEach { entry ->
                    put(JSONObject().apply {
                        put("id", entry.id)
                        put("profileId", entry.profileId)
                        put("mediaId", entry.mediaId)
                        put("watchStatus", entry.watchStatus)
                        put("isFavorite", entry.isFavorite)
                        put("inWatchlist", entry.inWatchlist)
                        if (entry.userRating != null) put("userRating", entry.userRating)
                        if (entry.notes != null) put("notes", entry.notes)
                        put("updatedAtMs", entry.updatedAtMs)
                    })
                }
            })

            put("watchProgress", JSONArray().apply {
                payload.watchProgress.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("profileId", p.profileId)
                        put("mediaId", p.mediaId)
                        put("seasonNumber", p.seasonNumber)
                        put("episodeNumber", p.episodeNumber)
                        put("positionMs", p.positionMs)
                        put("durationMs", p.durationMs)
                        put("completed", p.completed)
                        if (p.sourceUri != null) put("sourceUri", p.sourceUri)
                        if (p.episodeTitle != null) put("episodeTitle", p.episodeTitle)
                        put("updatedAtMs", p.updatedAtMs)
                    })
                }
            })

            put("customCollections", JSONArray().apply {
                payload.customCollections.forEach { col ->
                    put(JSONObject().apply {
                        put("id", col.id)
                        put("name", col.name)
                        if (col.description != null) put("description", col.description)
                        put("mediaIds", JSONArray(col.mediaIds))
                        put("createdAtMs", col.createdAtMs)
                        put("updatedAtMs", col.updatedAtMs)
                    })
                }
            })
        }
        return root.toString(2)
    }

    fun decodeAndValidate(rawJson: String): LibraryBackupPayload {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            throw LibraryBackupValidationException("Backup file is empty")
        }
        val root = try {
            JSONObject(trimmed)
        } catch (e: Exception) {
            throw LibraryBackupValidationException("Invalid JSON format: ${e.message}")
        }

        val version = root.optInt("schemaVersion", -1)
        if (version !in 1..LibraryBackupPayload.CURRENT_SCHEMA_VERSION) {
            throw LibraryBackupValidationException("Unsupported backup schemaVersion: $version")
        }

        val profileId = root.optString("profileId", "default").ifBlank { "default" }
        val exportedAtMs = root.optLong("exportedAtMs", System.currentTimeMillis())

        val libraryEntries = mutableListOf<CatalogueUserLibraryEntity>()
        root.optJSONArray("libraryEntries")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                    ?: throw LibraryBackupValidationException("Invalid library entry at index $i")
                val mediaId = obj.optString("mediaId").trim()
                if (mediaId.isBlank()) {
                    throw LibraryBackupValidationException("Missing mediaId in library entry at index $i")
                }
                val status = obj.optString("watchStatus", "PLAN_TO_WATCH").uppercase()
                if (status !in ALLOWED_WATCH_STATUSES) {
                    throw LibraryBackupValidationException("Invalid watchStatus '$status' at index $i")
                }
                val rating = if (obj.has("userRating") && !obj.isNull("userRating")) {
                    obj.optInt("userRating").coerceIn(1, 10)
                } else null
                libraryEntries += CatalogueUserLibraryEntity(
                    id = obj.optString("id").ifBlank { "${profileId}_$mediaId" },
                    profileId = obj.optString("profileId", profileId).ifBlank { profileId },
                    mediaId = mediaId,
                    watchStatus = status,
                    isFavorite = obj.optBoolean("isFavorite", false),
                    inWatchlist = obj.optBoolean("inWatchlist", true),
                    userRating = rating,
                    notes = obj.optString("notes").takeIf { it.isNotBlank() },
                    updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis())
                )
            }
        }

        val watchProgress = mutableListOf<CatalogueWatchProgressEntity>()
        root.optJSONArray("watchProgress")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                    ?: throw LibraryBackupValidationException("Invalid watchProgress entry at index $i")
                val mediaId = obj.optString("mediaId").trim()
                if (mediaId.isBlank()) {
                    throw LibraryBackupValidationException("Missing mediaId in watchProgress at index $i")
                }
                val pos = obj.optLong("positionMs", 0L)
                val dur = obj.optLong("durationMs", 0L)
                if (pos < 0L || dur < 0L) {
                    throw LibraryBackupValidationException("Negative playback timestamp in watchProgress at index $i")
                }
                val season = obj.optInt("seasonNumber", 0).coerceAtLeast(0)
                val episode = obj.optInt("episodeNumber", 0).coerceAtLeast(0)
                watchProgress += CatalogueWatchProgressEntity(
                    id = obj.optString("id").ifBlank { "${profileId}_${mediaId}_s${season}e${episode}" },
                    profileId = obj.optString("profileId", profileId).ifBlank { profileId },
                    mediaId = mediaId,
                    seasonNumber = season,
                    episodeNumber = episode,
                    positionMs = pos,
                    durationMs = dur,
                    completed = obj.optBoolean("completed", false),
                    sourceUri = obj.optString("sourceUri").takeIf { it.isNotBlank() },
                    episodeTitle = obj.optString("episodeTitle").takeIf { it.isNotBlank() },
                    updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis())
                )
            }
        }

        val collections = mutableListOf<BackupCollectionRecord>()
        root.optJSONArray("customCollections")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                    ?: throw LibraryBackupValidationException("Invalid customCollection at index $i")
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                if (id.isBlank() || name.isBlank()) {
                    throw LibraryBackupValidationException("Missing id or name in customCollection at index $i")
                }
                val mediaIds = mutableListOf<String>()
                obj.optJSONArray("mediaIds")?.let { mArr ->
                    for (j in 0 until mArr.length()) {
                        mArr.optString(j)?.trim()?.takeIf { it.isNotBlank() }?.let { mediaIds += it }
                    }
                }
                collections += BackupCollectionRecord(
                    id = id,
                    name = name,
                    description = obj.optString("description").takeIf { it.isNotBlank() },
                    mediaIds = mediaIds.distinct(),
                    createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                    updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis())
                )
            }
        }

        return LibraryBackupPayload(
            schemaVersion = version,
            profileId = profileId,
            exportedAtMs = exportedAtMs,
            libraryEntries = libraryEntries,
            watchProgress = watchProgress,
            customCollections = collections
        )
    }

    fun toCollectionEntities(
        record: BackupCollectionRecord,
        profileId: String
    ): Pair<CatalogueCustomCollectionEntity, List<CatalogueCustomCollectionItemEntity>> {
        val collectionEntity = CatalogueCustomCollectionEntity(
            id = record.id,
            profileId = profileId,
            name = record.name,
            description = record.description,
            createdAtMs = record.createdAtMs,
            updatedAtMs = record.updatedAtMs
        )
        val itemEntities = record.mediaIds.map { mediaId ->
            CatalogueCustomCollectionItemEntity(
                collectionId = record.id,
                mediaId = mediaId,
                addedAtMs = record.updatedAtMs
            )
        }
        return collectionEntity to itemEntities
    }
}
