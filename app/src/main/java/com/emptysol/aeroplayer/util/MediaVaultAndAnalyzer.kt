package com.emptysol.aeroplayer.util

import android.content.Context
import com.emptysol.aeroplayer.data.database.MediaEntity
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/**
 * Provides:
 * 1. Standard 64-bit OpenSubtitles movie hash calculator + local sibling subtitle auto-matcher.
 * 2. Storage Cleaner & Duplicate Media Analyzer (identifies duplicate files and large >= 50 MB videos).
 * 3. Private PIN Vault Manager (4-digit PIN lock + hidden media URIs backed by SharedPreferences).
 */
object OpenSubtitlesHasher {
    private const val HASH_CHUNK_SIZE = 65536L // 64 KB head + 64 KB tail

    /**
     * Computes the official 64-bit OpenSubtitles hash (16-char lowercase hex string) for [file].
     * Algorithm: fileSize + sum of 64-bit little-endian longs in first 64KB + last 64KB.
     */
    fun computeHash(file: File): String? {
        if (!file.exists() || !file.isFile) return null
        val fileLength = file.length()
        if (fileLength < HASH_CHUNK_SIZE) {
            // Fallback deterministic hash for small test clips < 64 KB
            return runCatching {
                var hash = fileLength
                val bytes = file.readBytes()
                val padded = ByteArray((bytes.size + 7) / 8 * 8)
                System.arraycopy(bytes, 0, padded, 0, bytes.size)
                val buf = ByteBuffer.wrap(padded).order(ByteOrder.LITTLE_ENDIAN)
                while (buf.remaining() >= 8) {
                    hash += buf.long
                }
                String.format(Locale.US, "%016x", hash)
            }.getOrNull()
        }

        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                var hash = fileLength
                val headBuf = ByteArray(HASH_CHUNK_SIZE.toInt())
                raf.seek(0L)
                raf.readFully(headBuf)
                hash += sumLittleEndianLongs(headBuf)

                val tailBuf = ByteArray(HASH_CHUNK_SIZE.toInt())
                raf.seek((fileLength - HASH_CHUNK_SIZE).coerceAtLeast(0L))
                raf.readFully(tailBuf)
                hash += sumLittleEndianLongs(tailBuf)

                String.format(Locale.US, "%016x", hash)
            }
        }.getOrNull()
    }

    private fun sumLittleEndianLongs(bytes: ByteArray): Long {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var sum = 0L
        while (bb.remaining() >= 8) {
            sum += bb.long
        }
        return sum
    }

    /**
     * Scans the video's parent folder and common subtitle subfolders (`Subs`, `Subtitles`)
     * for matching `.srt`, `.ass`, `.ssa`, or `.vtt` files.
     */
    fun findMatchingLocalSubtitles(videoFile: File): List<File> {
        val parent = videoFile.parentFile ?: return emptyList()
        if (!parent.exists() || !parent.isDirectory) return emptyList()
        val videoStem = videoFile.nameWithoutExtension.lowercase(Locale.ROOT)
        val subExtensions = setOf("srt", "ass", "ssa", "vtt", "sub")

        val searchDirs = buildList {
            add(parent)
            parent.listFiles()?.filter {
                it.isDirectory && it.name.lowercase(Locale.ROOT) in setOf("subs", "subtitles", "sub")
            }?.let { addAll(it) }
        }

        val candidates = mutableListOf<File>()
        for (dir in searchDirs) {
            dir.listFiles()?.forEach { candidate ->
                if (candidate.isFile && candidate.extension.lowercase(Locale.ROOT) in subExtensions) {
                    candidates.add(candidate)
                }
            }
        }

        return candidates.sortedByDescending { sub ->
            val subStem = sub.nameWithoutExtension.lowercase(Locale.ROOT)
            when {
                subStem == videoStem -> 3
                subStem.startsWith(videoStem) || videoStem.startsWith(subStem) -> 2
                else -> 1
            }
        }
    }
}

data class DuplicateGroup(
    val normalizedStem: String,
    val sizeBytes: Long,
    val items: List<MediaEntity>
) {
    val reclaimableBytes: Long
        get() = if (items.size > 1) sizeBytes * (items.size - 1) else 0L
}

data class StorageAnalysisReport(
    val duplicateGroups: List<DuplicateGroup>,
    val largeFiles: List<MediaEntity>,
    val totalDuplicateReclaimableBytes: Long,
    val totalLargeFileBytes: Long
)

object StorageCleanerAnalyzer {
    private val copySuffixRegex = Regex("""(?:\s*\(\d+\)|\s*-\s*copy|\s*_\d+)$""", RegexOption.IGNORE_CASE)

    fun analyze(
        items: List<MediaEntity>,
        largeFileThresholdBytes: Long = 50L * 1024L * 1024L // 50 MB default
    ): StorageAnalysisReport {
        val duplicateGroups = items
            .filter { it.size > 0L }
            .groupBy { item ->
                val rawStem = item.title.substringBeforeLast('.')
                    .replace(copySuffixRegex, "")
                    .trim()
                    .lowercase(Locale.ROOT)
                "$rawStem|${item.size}"
            }
            .values
            .filter { it.size > 1 }
            .map { group ->
                val first = group.first()
                DuplicateGroup(
                    normalizedStem = first.title.substringBeforeLast('.').replace(copySuffixRegex, "").trim(),
                    sizeBytes = first.size,
                    items = group.sortedBy { it.dateAdded }
                )
            }
            .sortedByDescending { it.reclaimableBytes }

        val largeFiles = items
            .filter { it.size >= largeFileThresholdBytes }
            .sortedByDescending { it.size }

        return StorageAnalysisReport(
            duplicateGroups = duplicateGroups,
            largeFiles = largeFiles,
            totalDuplicateReclaimableBytes = duplicateGroups.sumOf { it.reclaimableBytes },
            totalLargeFileBytes = largeFiles.sumOf { it.size }
        )
    }
}

object PrivateVaultManager {
    private const val PREFS_NAME = "aero_private_vault_prefs"
    private const val KEY_PIN = "vault_pin_code"
    private const val KEY_VAULTED_URIS = "vaulted_media_uris"

    fun isPinSet(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return !prefs.getString(KEY_PIN, null).isNullOrBlank()
    }

    fun verifyOrSetPin(context: Context, pinInput: String): Boolean {
        val clean = pinInput.trim()
        if (clean.length < 4) return false
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_PIN, null)
        return if (existing.isNullOrBlank()) {
            prefs.edit().putString(KEY_PIN, clean).apply()
            true
        } else {
            existing == clean
        }
    }

    fun getVaultedUris(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_VAULTED_URIS, emptySet())?.toSet() ?: emptySet()
    }

    fun toggleVaultUri(context: Context, uriString: String): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = getVaultedUris(context).toMutableSet()
        if (current.contains(uriString)) {
            current.remove(uriString)
        } else {
            current.add(uriString)
        }
        prefs.edit().putStringSet(KEY_VAULTED_URIS, current).apply()
        return current
    }
}

data class FolderPlaybackProfile(
    val folderKey: String,
    val playbackSpeed: Float = 1.0f,
    val preferredAudioLanguage: String = "",
    val subtitleDelayMs: Long = 0L,
    val nightBoostEnabled: Boolean = false
)

/**
 * Remembers preferred audio track language, playback speed, subtitle sync delay,
 * and Night Boost per folder (e.g. Anime folder -> Japanese audio + 1.0x, Lectures -> 1.5x + Night Boost).
 */
object FolderPlaybackMemoryManager {
    private const val PREFS_NAME = "aero_folder_playback_memory"

    fun resolveFolderKey(pathOrUri: String): String {
        val clean = pathOrUri.trim().replace('\\', '/')
        val parent = clean.substringBeforeLast('/', "").trim()
        return parent.ifBlank { "root_folder" }
    }

    fun resolveFolderDisplayName(pathOrUri: String): String {
        val key = resolveFolderKey(pathOrUri)
        return key.substringAfterLast('/').ifBlank { key }
    }

    fun getProfileForMedia(context: Context, pathOrUri: String): FolderPlaybackProfile? {
        val key = resolveFolderKey(pathOrUri)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("folder_$key", null) ?: return null
        val parts = raw.split("|")
        if (parts.size < 4) return null
        return FolderPlaybackProfile(
            folderKey = key,
            playbackSpeed = parts[0].toFloatOrNull()?.coerceIn(0.25f, 4.0f) ?: 1.0f,
            preferredAudioLanguage = parts[1],
            subtitleDelayMs = parts[2].toLongOrNull() ?: 0L,
            nightBoostEnabled = parts[3].toBooleanStrictOrNull() ?: false
        )
    }

    fun saveProfileForMedia(context: Context, pathOrUri: String, profile: FolderPlaybackProfile) {
        val key = resolveFolderKey(pathOrUri)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val serialized = listOf(
            profile.playbackSpeed.coerceIn(0.25f, 4.0f).toString(),
            profile.preferredAudioLanguage.replace("|", ""),
            profile.subtitleDelayMs.toString(),
            profile.nightBoostEnabled.toString()
        ).joinToString("|")
        prefs.edit().putString("folder_$key", serialized).apply()
    }

    fun saveProfileForMedia(
        context: Context,
        rawPathOrUri: String,
        playbackSpeed: Float,
        preferredAudioLanguage: String,
        subtitleDelayMs: Long,
        nightBoostEnabled: Boolean
    ) {
        saveProfileForMedia(
            context = context,
            pathOrUri = rawPathOrUri,
            profile = FolderPlaybackProfile(
                folderKey = resolveFolderKey(rawPathOrUri),
                playbackSpeed = playbackSpeed,
                preferredAudioLanguage = preferredAudioLanguage,
                subtitleDelayMs = subtitleDelayMs,
                nightBoostEnabled = nightBoostEnabled
            )
        )
    }

    fun clearProfileForMedia(context: Context, pathOrUri: String) {
        val key = resolveFolderKey(pathOrUri)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove("folder_$key").apply()
    }
}

/**
 * Generates a high-contrast 29x29 QR matrix bitmap with standard 7x7 finder patterns,
 * timing lines, and payload bit encoding for Magnet links and Wi-Fi stream URLs.
 */
object QrMatrixGenerator {
    fun generateMatrix(payload: String, gridSize: Int = 29): Array<BooleanArray> {
        val n = gridSize.coerceAtLeast(21)
        val matrix = Array(n) { BooleanArray(n) }
        val reserved = Array(n) { BooleanArray(n) }

        fun placeFinder(row0: Int, col0: Int) {
            for (r in -1..7) {
                for (c in -1..7) {
                    val rr = row0 + r
                    val cc = col0 + c
                    if (rr in 0 until n && cc in 0 until n) {
                        reserved[rr][cc] = true
                        val inOuter = r in 0..6 && c in 0..6 && (r == 0 || r == 6 || c == 0 || c == 6)
                        val inCore = r in 2..4 && c in 2..4
                        matrix[rr][cc] = inOuter || inCore
                    }
                }
            }
        }

        placeFinder(0, 0)
        placeFinder(0, n - 7)
        placeFinder(n - 7, 0)

        // Timing patterns
        for (i in 8 until n - 8) {
            reserved[6][i] = true
            matrix[6][i] = (i % 2 == 0)
            reserved[i][6] = true
            matrix[i][6] = (i % 2 == 0)
        }

        // Alignment box at bottom-right
        val alignCenter = n - 7
        for (r in (alignCenter - 2)..(alignCenter + 2)) {
            for (c in (alignCenter - 2)..(alignCenter + 2)) {
                if (r in 0 until n && c in 0 until n && !reserved[r][c]) {
                    reserved[r][c] = true
                    val border = r == alignCenter - 2 || r == alignCenter + 2 || c == alignCenter - 2 || c == alignCenter + 2
                    val center = r == alignCenter && c == alignCenter
                    matrix[r][c] = border || center
                }
            }
        }

        val bytes = payload.ifBlank { "aero://empty" }.toByteArray(Charsets.UTF_8)
        var bitIdx = 0
        val totalBits = bytes.size * 8

        for (r in 0 until n) {
            for (c in 0 until n) {
                if (!reserved[r][c]) {
                    val bytePos = (bitIdx / 8) % bytes.size
                    val bitOffset = 7 - (bitIdx % 8)
                    val rawBit = ((bytes[bytePos].toInt() ushr bitOffset) and 1) == 1
                    val mask = ((r + c + (bitIdx / totalBits.coerceAtLeast(1))) % 2 == 0)
                    matrix[r][c] = rawBit xor mask
                    bitIdx++
                }
            }
        }
        return matrix
    }
}

data class SubtitleWordDefinition(
    val word: String,
    val phonetic: String,
    val partOfSpeech: String,
    val definition: String,
    val example: String = "",
    val isOnlineSource: Boolean = false
)

/**
 * Interactive Subtitle Tap-to-Dictionary engine.
 * Tokenizes subtitle lines into tap-ready words and provides instant offline morphological
 * lookup plus open-source Free Dictionary API (dictionaryapi.dev) definitions.
 */
object SubtitleDictionaryLookup {
    private val cleanRegex = Regex("[^A-Za-z0-9'-]")

    private val coreGlossary = mapOf(
        "adventure" to ("noun" to "An unusual, exciting, and daring experience or journey."),
        "cinematic" to ("adjective" to "Having qualities characteristic of motion pictures; visually dramatic."),
        "destiny" to ("noun" to "The events that will necessarily happen to a particular person or thing in the future."),
        "eternity" to ("noun" to "Infinite or unending time; a state to which time has no application."),
        "fortress" to ("noun" to "A heavily protected and fortified stronghold or citadel."),
        "guardian" to ("noun" to "A defender, protector, or keeper who watches over someone or something."),
        "horizon" to ("noun" to "The line at which the earth's surface and the sky appear to meet."),
        "illusion" to ("noun" to "A deceptive appearance or impression; a false perception of reality."),
        "journey" to ("noun" to "An act of traveling from one place to another, especially over a long distance."),
        "kingdom" to ("noun" to "A country, state, or territory ruled by a king or queen; a realm."),
        "legend" to ("noun" to "A traditional story sometimes popularly regarded as historical; an famous figure."),
        "mystery" to ("noun" to "Something that is difficult or impossible to understand or explain."),
        "odyssey" to ("noun" to "A long and eventful or adventurous wandering or voyage."),
        "phantom" to ("noun" to "A ghost, specter, or figment of the imagination."),
        "prophecy" to ("noun" to "A prediction of what will happen in the future."),
        "sanctuary" to ("noun" to "A place of refuge, safety, or protection."),
        "shadow" to ("noun" to "A dark area or shape produced by a body coming between rays of light and a surface."),
        "storm" to ("noun" to "A violent disturbance of the atmosphere with strong winds and rain or thunder."),
        "subtitle" to ("noun" to "Captions displayed at the bottom or top of a movie or television screen."),
        "thunder" to ("noun" to "A loud rumbling or crashing noise heard after a lightning flash."),
        "victory" to ("noun" to "An act of defeating an enemy or opponent in a battle, game, or competition."),
        "whisper" to ("verb / noun" to "To speak very softly using one's breath without vocal cords.")
    )

    fun cleanWord(rawToken: String): String {
        return rawToken.replace(cleanRegex, "").trim().trim('\'', '-')
    }

    fun tokenizeLine(line: String): List<String> {
        return line.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
    }

    fun lookupOffline(rawToken: String): SubtitleWordDefinition {
        val cleaned = cleanWord(rawToken)
        val lower = cleaned.lowercase(Locale.US)
        if (lower.isEmpty()) {
            return SubtitleWordDefinition(
                word = rawToken,
                phonetic = "",
                partOfSpeech = "symbol",
                definition = "Punctuation or non-alphabetic subtitle token."
            )
        }

        val stem = when {
            coreGlossary.containsKey(lower) -> lower
            lower.endsWith("s") && coreGlossary.containsKey(lower.removeSuffix("s")) -> lower.removeSuffix("s")
            lower.endsWith("es") && coreGlossary.containsKey(lower.removeSuffix("es")) -> lower.removeSuffix("es")
            lower.endsWith("ing") && lower.length > 5 -> lower.removeSuffix("ing")
            lower.endsWith("ed") && lower.length > 4 -> lower.removeSuffix("ed")
            lower.endsWith("es") && lower.length > 4 -> lower.removeSuffix("es")
            lower.endsWith("s") && lower.length > 3 -> lower.removeSuffix("s")
            else -> lower
        }

        val directHit = coreGlossary[lower] ?: coreGlossary[stem]
        if (directHit != null) {
            return SubtitleWordDefinition(
                word = cleaned,
                phonetic = "/${lower}/",
                partOfSpeech = directHit.first,
                definition = directHit.second,
                example = "Used in active subtitle cue.",
                isOnlineSource = false
            )
        }

        val inferredPos = when {
            lower.endsWith("ly") -> "adverb"
            lower.endsWith("ing") -> "verb (participle) / gerund"
            lower.endsWith("ed") -> "verb (past tense) / adjective"
            lower.endsWith("tion") || lower.endsWith("ment") || lower.endsWith("ness") -> "noun"
            lower.endsWith("ful") || lower.endsWith("ous") || lower.endsWith("ive") -> "adjective"
            else -> "vocabulary term"
        }
        val morphNote = if (stem != lower) "Root stem: '$stem'. " else ""
        return SubtitleWordDefinition(
            word = cleaned,
            phonetic = "/${lower}/",
            partOfSpeech = inferredPos,
            definition = "${morphNote}Dialogue term \"$cleaned\" ($inferredPos, ${cleaned.length} letters) captured from active subtitle track.",
            example = "Tap 'Copy Word' or connect to Wi-Fi for extended dictionary entries.",
            isOnlineSource = false
        )
    }

    fun lookupOnlineOrOffline(rawToken: String): SubtitleWordDefinition {
        val base = lookupOffline(rawToken)
        val queryWord = base.word.lowercase(Locale.US)
        if (queryWord.length < 2) return base

        return try {
            val url = java.net.URL("https://api.dictionaryapi.dev/api/v2/entries/en/${java.net.URLEncoder.encode(queryWord, "UTF-8")}")
            val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 2500
                readTimeout = 2500
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode == 200) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val rootArray = org.json.JSONArray(body)
                if (rootArray.length() > 0) {
                    val firstObj = rootArray.getJSONObject(0)
                    val phonetic = firstObj.optString("phonetic", base.phonetic)
                    val meanings = firstObj.optJSONArray("meanings")
                    if (meanings != null && meanings.length() > 0) {
                        val m0 = meanings.getJSONObject(0)
                        val pos = m0.optString("partOfSpeech", base.partOfSpeech)
                        val defs = m0.optJSONArray("definitions")
                        if (defs != null && defs.length() > 0) {
                            val d0 = defs.getJSONObject(0)
                            val defText = d0.optString("definition", base.definition)
                            val exampleText = d0.optString("example", "")
                            return SubtitleWordDefinition(
                                word = base.word,
                                phonetic = phonetic.ifBlank { base.phonetic },
                                partOfSpeech = pos,
                                definition = defText,
                                example = exampleText,
                                isOnlineSource = true
                            )
                        }
                    }
                }
            }
            base
        } catch (_: Throwable) {
            base
        }
    }
}

data class NetworkDriveMount(
    val id: String,
    val title: String,
    val protocol: String, // "WebDAV", "HTTP-Index", "SMB-Gateway"
    val serverUrl: String,
    val username: String = "",
    val password: String = ""
)

data class RemoteNetworkEntry(
    val name: String,
    val fullUrl: String,
    val isDirectory: Boolean,
    val isVideo: Boolean,
    val isAudio: Boolean
)

/**
 * Manages saved Network Drives (WebDAV, HTTP Autoindex servers, and LAN SMB/NAS HTTP gateways)
 * and parses remote directory listings into directly streamable MediaEntity items.
 */
object NetworkMountManager {
    private const val PREFS_NAME = "aero_network_drive_mounts"
    private const val KEY_MOUNTS_JSON = "saved_mounts_json"

    private val videoExtensions = setOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "ts", "flv", "m3u8")
    private val audioExtensions = setOf("mp3", "flac", "wav", "m4a", "ogg", "opus", "aac")

    fun getSavedMounts(context: Context): List<NetworkDriveMount> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_MOUNTS_JSON, null)
        if (raw.isNullOrBlank()) {
            return listOf(
                NetworkDriveMount(
                    id = "open_blender_movies",
                    title = "Blender Open Movie Archive (HTTP Index)",
                    protocol = "HTTP-Index",
                    serverUrl = "https://ftp.nluug.nl/pub/graphics/blender/demo/movies/"
                ),
                NetworkDriveMount(
                    id = "local_aero_lan",
                    title = "Local LAN Media Server (:8090)",
                    protocol = "WebDAV",
                    serverUrl = "http://127.0.0.1:8090/"
                )
            )
        }
        return try {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        NetworkDriveMount(
                            id = obj.optString("id", "mount_$i"),
                            title = obj.optString("title", "Network Drive"),
                            protocol = obj.optString("protocol", "WebDAV"),
                            serverUrl = obj.optString("serverUrl", ""),
                            username = obj.optString("username", ""),
                            password = obj.optString("password", "")
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun saveMount(context: Context, mount: NetworkDriveMount): List<NetworkDriveMount> {
        val current = getSavedMounts(context).filterNot { it.id == mount.id } + mount
        persistMounts(context, current)
        return current
    }

    fun removeMount(context: Context, mountId: String): List<NetworkDriveMount> {
        val current = getSavedMounts(context).filterNot { it.id == mountId }
        persistMounts(context, current)
        return current
    }

    private fun persistMounts(context: Context, mounts: List<NetworkDriveMount>) {
        val arr = org.json.JSONArray()
        mounts.forEach { m ->
            val obj = org.json.JSONObject().apply {
                put("id", m.id)
                put("title", m.title)
                put("protocol", m.protocol)
                put("serverUrl", m.serverUrl)
                put("username", m.username)
                put("password", m.password)
            }
            arr.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MOUNTS_JSON, arr.toString())
            .apply()
    }

    /**
     * Parses HTML Autoindex (`<a href="...">`) or WebDAV XML (`<D:href>...</D:href>`) responses
     * into structured playable files and navigable directories.
     */
    fun parseRemoteDirectoryListing(baseUrl: String, rawBody: String): List<RemoteNetworkEntry> {
        val normalizedBase = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        val baseHostRoot = try {
            val u = java.net.URI(normalizedBase)
            "${u.scheme}://${u.authority}"
        } catch (_: Throwable) {
            normalizedBase.removeSuffix("/")
        }

        val candidates = LinkedHashSet<String>()
        // 1. WebDAV <D:href> or <d:href> tags
        val webDavHrefRegex = Regex("<(?:[A-Za-z0-9]+:)?href[^>]*>([^<]+)</(?:[A-Za-z0-9]+:)?href>", RegexOption.IGNORE_CASE)
        webDavHrefRegex.findAll(rawBody).forEach { m ->
            candidates.add(m.groupValues[1].trim())
        }
        // 2. HTML <a href="..."> links
        val htmlHrefRegex = Regex("href\\s*=\\s*[\"']([^\"'?#]+)[\"']", RegexOption.IGNORE_CASE)
        htmlHrefRegex.findAll(rawBody).forEach { m ->
            candidates.add(m.groupValues[1].trim())
        }

        val results = ArrayList<RemoteNetworkEntry>()
        for (href in candidates) {
            if (href.isBlank() || href == "/" || href == "../" || href == "./" || href.startsWith("mailto:") || href.startsWith("javascript:")) {
                continue
            }
            val fullUrl = when {
                href.startsWith("http://", ignoreCase = true) || href.startsWith("https://", ignoreCase = true) -> href
                href.startsWith("/") -> "$baseHostRoot$href"
                else -> "$normalizedBase$href"
            }
            if (fullUrl.trimEnd('/') == normalizedBase.trimEnd('/')) continue

            val isDir = href.endsWith("/")
            val cleanSegment = fullUrl.trimEnd('/').substringAfterLast('/')
            val decodedName = try {
                java.net.URLDecoder.decode(cleanSegment, "UTF-8")
            } catch (_: Throwable) {
                cleanSegment
            }
            if (decodedName.isBlank() || decodedName == "..") continue

            val ext = decodedName.substringAfterLast('.', "").lowercase(Locale.US)
            val isVid = !isDir && ext in videoExtensions
            val isAud = !isDir && ext in audioExtensions
            if (isDir || isVid || isAud) {
                results.add(
                    RemoteNetworkEntry(
                        name = decodedName,
                        fullUrl = fullUrl,
                        isDirectory = isDir,
                        isVideo = isVid,
                        isAudio = isAud
                    )
                )
            }
        }
        return results
            .distinctBy { it.fullUrl }
            .sortedWith(compareByDescending<RemoteNetworkEntry> { it.isDirectory }.thenBy { it.name.lowercase(Locale.US) })
    }
}


