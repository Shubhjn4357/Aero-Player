package com.emptysol.aeroplayer.data.source.dto

import org.json.JSONArray
import org.json.JSONObject

/**
 * Data Transfer Objects for Internet Archive's documented Search & Metadata APIs.
 * Uses resilient JSON parsing because Archive.org returns polymorphic String-or-Array values
 * for fields like `description`, `creator`, and `title`.
 */
data class ArchiveSearchResponse(
    val response: ArchiveSearchResults
)

data class ArchiveSearchResults(
    val numFound: Int = 0,
    val start: Int = 0,
    val docs: List<ArchiveDocument> = emptyList()
)

data class ArchiveDocument(
    val identifier: String,
    val title: String? = null,
    val description: String? = null,
    val creator: String? = null,
    val year: String? = null,
    val mediatype: String? = null,
    val licenseUrl: String? = null
)

data class ArchiveMetadataResponse(
    val metadata: ArchiveItemMetadata? = null,
    val files: List<ArchiveFileDto> = emptyList()
)

data class ArchiveItemMetadata(
    val identifier: String? = null,
    val title: String? = null,
    val description: String? = null,
    val creator: String? = null,
    val year: String? = null,
    val mediatype: String? = null,
    val licenseurl: String? = null
)

data class ArchiveFileDto(
    val name: String,
    val size: String? = null,
    val format: String? = null
)

object ArchiveDtoParser {

    fun parseSearchResponse(rawJson: String): ArchiveSearchResponse {
        val root = JSONObject(rawJson)
        val resp = root.optJSONObject("response") ?: return ArchiveSearchResponse(ArchiveSearchResults())
        val numFound = resp.optInt("numFound", 0)
        val start = resp.optInt("start", 0)
        val docsArr = resp.optJSONArray("docs") ?: JSONArray()
        val docs = buildList {
            for (i in 0 until docsArr.length()) {
                val obj = docsArr.optJSONObject(i) ?: continue
                val id = obj.optString("identifier").trim()
                if (id.isBlank()) continue
                add(
                    ArchiveDocument(
                        identifier = id,
                        title = readPolymorphicString(obj, "title"),
                        description = readPolymorphicString(obj, "description"),
                        creator = readPolymorphicString(obj, "creator"),
                        year = readPolymorphicString(obj, "year"),
                        mediatype = readPolymorphicString(obj, "mediatype"),
                        licenseUrl = readPolymorphicString(obj, "licenseurl")
                    )
                )
            }
        }
        return ArchiveSearchResponse(
            response = ArchiveSearchResults(
                numFound = numFound,
                start = start,
                docs = docs
            )
        )
    }

    fun parseMetadataResponse(rawJson: String): ArchiveMetadataResponse {
        val root = JSONObject(rawJson)
        val metaObj = root.optJSONObject("metadata")
        val metadata = metaObj?.let { obj ->
            ArchiveItemMetadata(
                identifier = readPolymorphicString(obj, "identifier"),
                title = readPolymorphicString(obj, "title"),
                description = readPolymorphicString(obj, "description"),
                creator = readPolymorphicString(obj, "creator"),
                year = readPolymorphicString(obj, "year"),
                mediatype = readPolymorphicString(obj, "mediatype"),
                licenseurl = readPolymorphicString(obj, "licenseurl")
            )
        }

        val filesArr = root.optJSONArray("files") ?: JSONArray()
        val files = buildList {
            for (i in 0 until filesArr.length()) {
                val obj = filesArr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                add(
                    ArchiveFileDto(
                        name = name,
                        size = obj.optString("size").takeIf { it.isNotBlank() && it != "null" },
                        format = obj.optString("format").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }
        }
        return ArchiveMetadataResponse(metadata = metadata, files = files)
    }

    private fun readPolymorphicString(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val value = obj.opt(key) ?: return null
        return when (value) {
            is String -> value.trim().takeIf { it.isNotBlank() && it != "null" }
            is JSONArray -> {
                val joined = (0 until value.length())
                    .mapNotNull { idx -> value.optString(idx)?.trim()?.takeIf { it.isNotBlank() && it != "null" } }
                    .joinToString(", ")
                joined.takeIf { it.isNotBlank() }
            }
            else -> value.toString().trim().takeIf { it.isNotBlank() && it != "null" }
        }
    }
}
