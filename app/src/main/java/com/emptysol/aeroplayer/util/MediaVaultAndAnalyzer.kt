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
