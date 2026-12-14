package com.emptysol.aeroplayer.manga

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import com.emptysol.aeroplayer.core.security.SourceUrlValidator
import com.emptysol.aeroplayer.resolver.SelfHostedServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Native Aero Manga Reader domain models, Seanime /api/v1/manga/ JSON parsers,
 * and SAF-compliant on-device CBZ/ZIP comic archive reader (zero broad storage permissions).
 */

enum class AeroMangaSourceMode {
    LOCAL_CBZ,
    SERVER_MANGA
}

enum class AeroMangaReaderLayout(val label: String) {
    WEBTOON_VERTICAL("Webtoon"),
    PAGED_LTR("Pages LTR"),
    MANGA_RTL("Manga RTL")
}

data class AeroMangaEntry(
    val id: String,
    val mediaId: Int = 0,
    val title: String,
    val coverUrl: String? = null,
    val description: String = "",
    val statusLabel: String = "Reading",
    val chaptersCount: Int = 0,
    val progressChapter: Int = 0,
    val sourceMode: AeroMangaSourceMode = AeroMangaSourceMode.SERVER_MANGA,
    val localUriString: String? = null,
    val serverId: String? = null,
    val providerId: String? = null
)

data class AeroMangaChapter(
    val id: String,
    val numberLabel: String,
    val title: String,
    val chapterNumber: Float = 1f,
    val url: String = "",
    val providerId: String = "",
    val pageNames: List<String> = emptyList()
)

data class AeroMangaPage(
    val index: Int,
    val imageUrl: String? = null,
    val localArchiveUri: String? = null,
    val localZipEntryName: String? = null,
    val httpHeaders: Map<String, String> = emptyMap()
)

object SeanimeMangaParsers {

    fun parseMangaCollectionJson(
        config: SelfHostedServerConfig,
        rawJson: String
    ): List<AeroMangaEntry> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val dataObj = root.optJSONObject("data") ?: root
        val listsArr = dataObj.optJSONArray("lists") ?: return emptyList()
        val out = mutableListOf<AeroMangaEntry>()
        val seenIds = mutableSetOf<Int>()

        for (i in 0 until listsArr.length()) {
            val listObj = listsArr.optJSONObject(i) ?: continue
            val listStatus = listObj.optString("status", listObj.optString("type", "CURRENT"))
            val entries = listObj.optJSONArray("entries") ?: continue
            for (j in 0 until entries.length()) {
                val entry = entries.optJSONObject(j) ?: continue
                val media = entry.optJSONObject("media") ?: continue
                val mediaId = media.optInt("id", entry.optInt("mediaId", 0))
                if (mediaId <= 0 || !seenIds.add(mediaId)) continue

                val titleObj = media.optJSONObject("title")
                val title = titleObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: titleObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: titleObj?.optString("native")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: media.optString("title", "Manga #$mediaId")

                val coverUrl = media.optJSONObject("coverImage")?.let { c ->
                    c.optString("extraLarge").takeIf { it.isNotBlank() && it != "null" }
                        ?: c.optString("large").takeIf { it.isNotBlank() && it != "null" }
                        ?: c.optString("medium").takeIf { it.isNotBlank() && it != "null" }
                }?.takeIf { rawUrl ->
                    SourceUrlValidator.validateRemoteSourceUrl(rawUrl, requireHttps = false, requireStandardPort = false).isValid
                }

                val listData = entry.optJSONObject("listData")
                val progress = listData?.optInt("progress", 0) ?: 0
                val statusRaw = listData?.optString("status", listStatus).orEmpty().ifBlank { listStatus }
                val chaptersTotal = media.optInt("chapters", 0)
                val desc = media.optString("description", "")
                    .replace(Regex("<[^>]+>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()

                out += AeroMangaEntry(
                    id = "seanime_manga:${config.id}:$mediaId",
                    mediaId = mediaId,
                    title = title,
                    coverUrl = coverUrl,
                    description = desc,
                    statusLabel = statusRaw.lowercase().replaceFirstChar { it.uppercase() },
                    chaptersCount = chaptersTotal,
                    progressChapter = progress,
                    sourceMode = AeroMangaSourceMode.SERVER_MANGA,
                    serverId = config.id
                )
            }
        }
        return out
    }

    fun parseMangaChaptersJson(rawJson: String): List<AeroMangaChapter> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val dataObj = root.optJSONObject("data") ?: root
        val arr = dataObj.optJSONArray("chapters") ?: root.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<AeroMangaChapter>()

        for (i in 0 until arr.length()) {
            val ch = arr.optJSONObject(i) ?: continue
            val id = ch.optString("id", "ch_$i").ifBlank { "ch_$i" }
            val chStr = ch.optString("chapter", "${i + 1}").ifBlank { "${i + 1}" }
            val chNum = chStr.toFloatOrNull() ?: (i + 1).toFloat()
            val title = ch.optString("title", "").takeIf { it.isNotBlank() && it != "null" }
                ?: "Chapter $chStr"
            val url = ch.optString("url", "")
            val provider = ch.optString("provider", "")

            out += AeroMangaChapter(
                id = id,
                numberLabel = chStr,
                title = title,
                chapterNumber = chNum,
                url = url,
                providerId = provider
            )
        }
        return out.sortedBy { it.chapterNumber }
    }

    fun parseMangaPagesJson(
        rawJson: String,
        baseUrl: String,
        headers: Map<String, String> = emptyMap()
    ): List<AeroMangaPage> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val dataObj = root.optJSONObject("data") ?: root
        val arr = dataObj.optJSONArray("pages") ?: root.optJSONArray("data") ?: return emptyList()
        val cleanBase = baseUrl.trimEnd('/')
        val out = mutableListOf<AeroMangaPage>()

        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i)
            val rawUrl = if (item != null) item.optString("url", "") else arr.optString(i, "")
            if (rawUrl.isBlank()) continue
            val resolvedUrl = when {
                rawUrl.startsWith("http://", ignoreCase = true) ||
                    rawUrl.startsWith("https://", ignoreCase = true) -> rawUrl
                rawUrl.startsWith("/") -> "$cleanBase$rawUrl"
                else -> "$cleanBase/$rawUrl"
            }
            val index = item?.optInt("index", i) ?: i
            val extraHeaders = linkedMapOf<String, String>()
            extraHeaders.putAll(headers)
            item?.optJSONObject("headers")?.let { hObj ->
                val keys = hObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = hObj.optString(k, "")
                    if (v.isNotBlank() && !k.equals("Authorization", ignoreCase = true)) {
                        extraHeaders[k] = v
                    }
                }
            }

            out += AeroMangaPage(
                index = index,
                imageUrl = resolvedUrl,
                httpHeaders = extraHeaders
            )
        }
        return out.sortedBy { it.index }
    }
}

/**
 * SAF-compatible CBZ / ZIP Comic & Manga Reader Engine.
 * Reads streams strictly from user-selected Android Storage Access Framework URIs (zero broad storage permissions).
 * Protects against path traversal (zip-slip) and downsamples high-res pages safely.
 */
object LocalCbzReaderEngine {

    private val SUPPORTED_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

    // Bounded bitmap memory cache (~18 MB) to keep pager/scroll silky smooth without OOM
    private val bitmapCache = object : LruCache<String, Bitmap>(18 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun isSafeArchiveImageEntry(entryName: String): Boolean {
        val normalized = entryName.replace('\\', '/').trim()
        if (normalized.isBlank() || normalized.endsWith("/")) return false
        if (normalized.contains("..")) return false
        if (normalized.startsWith("__MACOSX/", ignoreCase = true)) return false
        val ext = normalized.substringAfterLast('.', "").lowercase()
        return ext in SUPPORTED_IMAGE_EXTENSIONS
    }

    fun listImageEntries(inputStream: InputStream): List<String> {
        val entries = mutableListOf<String>()
        ZipInputStream(inputStream).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (!entry.isDirectory && isSafeArchiveImageEntry(entry.name)) {
                    entries += entry.name
                }
                zis.closeEntry()
            }
        }
        return entries.sortedWith(::naturalCompare)
    }

    suspend fun inspectLocalCbz(
        context: Context,
        uri: Uri,
        displayTitle: String
    ): Result<Pair<AeroMangaEntry, List<AeroMangaPage>>> = withContext(Dispatchers.IO) {
        runCatching {
            val sortedNames = context.contentResolver.openInputStream(uri)?.use { stream ->
                listImageEntries(stream)
            } ?: error("Cannot open selected CBZ/ZIP archive")

            if (sortedNames.isEmpty()) {
                error("No readable manga image pages found inside this CBZ/ZIP file")
            }

            val cleanTitle = displayTitle
                .substringBeforeLast('.')
                .ifBlank { "Local Manga" }
            val uriStr = uri.toString()
            val entry = AeroMangaEntry(
                id = "local_cbz:${uriStr.hashCode()}",
                title = cleanTitle,
                statusLabel = "Local CBZ (${sortedNames.size} pages)",
                chaptersCount = 1,
                progressChapter = 0,
                sourceMode = AeroMangaSourceMode.LOCAL_CBZ,
                localUriString = uriStr
            )
            val pages = sortedNames.mapIndexed { idx, name ->
                AeroMangaPage(
                    index = idx,
                    localArchiveUri = uriStr,
                    localZipEntryName = name
                )
            }
            entry to pages
        }
    }

    suspend fun decodeLocalCbzPageBitmap(
        context: Context,
        uriString: String,
        entryName: String,
        maxWidthPx: Int = 1440
    ): Bitmap? = withContext(Dispatchers.IO) {
        val cacheKey = "${uriString.hashCode()}::$entryName::$maxWidthPx"
        bitmapCache.get(cacheKey)?.let { if (!it.isRecycled) return@withContext it }

        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext null
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                readZipEntryBytes(stream, entryName)
            }
        }.getOrNull() ?: return@withContext null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sampleSize = 1
        while (bounds.outWidth > maxWidthPx * sampleSize) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize.coerceAtLeast(1)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (decoded != null) {
            bitmapCache.put(cacheKey, decoded)
        }
        decoded
    }

    fun readZipEntryBytes(inputStream: InputStream, targetEntryName: String): ByteArray? {
        if (!isSafeArchiveImageEntry(targetEntryName)) return null
        ZipInputStream(inputStream).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (!entry.isDirectory && entry.name == targetEntryName) {
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val read = zis.read(buf)
                        if (read <= 0) break
                        total += read
                        // Cap single comic page extraction to 24 MB for memory safety
                        if (total > 24L * 1024L * 1024L) {
                            return null
                        }
                        out.write(buf, 0, read)
                    }
                    return out.toByteArray()
                }
                zis.closeEntry()
            }
        }
        return null
    }

    /**
     * Natural alphanumeric comparator so `page2.jpg` sorts before `page10.jpg`.
     */
    fun naturalCompare(a: String, b: String): Int {
        val tokenRegex = Regex("(\\d+|\\D+)")
        val aParts = tokenRegex.findAll(a.lowercase()).map { it.value }.toList()
        val bParts = tokenRegex.findAll(b.lowercase()).map { it.value }.toList()
        val count = minOf(aParts.size, bParts.size)
        for (i in 0 until count) {
            val pa = aParts[i]
            val pb = bParts[i]
            val na = pa.toLongOrNull()
            val nb = pb.toLongOrNull()
            val cmp = if (na != null && nb != null) {
                na.compareTo(nb)
            } else {
                pa.compareTo(pb)
            }
            if (cmp != 0) return cmp
        }
        return aParts.size.compareTo(bParts.size)
    }
}

/**
 * Private store keeping recently opened SAF CBZ archives and last-read page indices.
 */
class AeroMangaLocalHistoryStore(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _recentEntries = MutableStateFlow(loadEntries())
    val recentEntries: StateFlow<List<AeroMangaEntry>> = _recentEntries.asStateFlow()

    fun saveEntry(entry: AeroMangaEntry) {
        val updated = listOf(entry) + _recentEntries.value.filterNot { it.id == entry.id }
        val trimmed = updated.take(25)
        _recentEntries.value = trimmed
        persist(trimmed)
    }

    fun saveLastPage(mangaId: String, chapterId: String, pageIndex: Int) {
        prefs.edit().putInt("page_${mangaId.hashCode()}_${chapterId.hashCode()}", pageIndex.coerceAtLeast(0)).apply()
    }

    fun getLastPage(mangaId: String, chapterId: String): Int =
        prefs.getInt("page_${mangaId.hashCode()}_${chapterId.hashCode()}", 0)

    private fun loadEntries(): List<AeroMangaEntry> {
        val raw = prefs.getString(KEY_RECENT, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        AeroMangaEntry(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            statusLabel = o.optString("statusLabel", "Local CBZ"),
                            chaptersCount = o.optInt("chaptersCount", 1),
                            progressChapter = o.optInt("progressChapter", 0),
                            sourceMode = AeroMangaSourceMode.LOCAL_CBZ,
                            localUriString = o.optString("localUriString").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persist(list: List<AeroMangaEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("title", e.title)
                    .put("statusLabel", e.statusLabel)
                    .put("chaptersCount", e.chaptersCount)
                    .put("progressChapter", e.progressChapter)
                    .put("localUriString", e.localUriString.orEmpty())
            )
        }
        prefs.edit().putString(KEY_RECENT, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "aero_manga_reader_prefs"
        private const val KEY_RECENT = "recent_local_cbz"
    }
}
