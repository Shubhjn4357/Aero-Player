package com.emptysol.aeroplayer.resolver.seanime

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.emptysol.aeroplayer.data.database.MediaEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimeLocalLibraryItemEntity
import com.emptysol.aeroplayer.resolver.SeanimeAnimeFilenameParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class SafScannedFileDescriptor(
    val uriString: String,
    val displayName: String,
    val folderUri: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L
)

data class LocalSafScanReport(
    val items: List<SeanimeLocalLibraryItemEntity>,
    val summary: SeanimeScanSummary,
    val fileTree: SeanimeFileTreeNode
)

/**
 * On-device Local Library & SAF Folder Scanner powered by Seanime's
 * [SeanimeTitleNormalizer] + [SeanimeMediaMatcher] + [SeanimeAnimeFilenameParser].
 */
object LocalSafLibraryScanner {

    private val VIDEO_EXTENSIONS = setOf("mkv", "mp4", "webm", "avi", "mov", "m4v", "ts", "flv")
    private val MANGA_EXTENSIONS = setOf("cbz", "zip")

    suspend fun scanSafTreeUri(
        context: Context,
        treeUri: Uri,
        catalogCandidates: List<SeanimeMatchCandidate>
    ): LocalSafScanReport = withContext(Dispatchers.IO) {
        val descriptors = mutableListOf<SafScannedFileDescriptor>()
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        walkSafDirectory(
            context = context,
            treeUri = treeUri,
            parentDocId = rootDocId,
            folderUriString = treeUri.toString(),
            depth = 0,
            out = descriptors
        )
        scanDescriptors(
            descriptors = descriptors,
            rootLabel = treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { "Selected Folder" } ?: "Selected Folder",
            catalogCandidates = catalogCandidates
        )
    }

    fun scanMediaEntities(
        entities: List<MediaEntity>,
        catalogCandidates: List<SeanimeMatchCandidate>
    ): LocalSafScanReport {
        val descriptors = entities.mapNotNull { entity ->
            val name = entity.title.ifBlank { entity.path.substringAfterLast('/') }
            val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (!entity.isVideo && ext !in MANGA_EXTENSIONS) return@mapNotNull null
            SafScannedFileDescriptor(
                uriString = entity.uriString,
                displayName = name,
                folderUri = entity.path.substringBeforeLast('/', ""),
                mimeType = entity.mimeType.orEmpty(),
                sizeBytes = entity.size
            )
        }
        return scanDescriptors(descriptors, "Device Media Library", catalogCandidates)
    }

    fun scanDescriptors(
        descriptors: List<SafScannedFileDescriptor>,
        rootLabel: String,
        catalogCandidates: List<SeanimeMatchCandidate>
    ): LocalSafScanReport {
        val now = System.currentTimeMillis()
        val matchedEntities = mutableListOf<SeanimeLocalLibraryItemEntity>()
        val treeChildren = mutableMapOf<String, MutableList<SeanimeFileTreeNode>>()
        var matchedCount = 0

        descriptors.forEach { file ->
            val ext = file.displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val isManga = ext in MANGA_EXTENSIONS ||
                file.mimeType.equals("application/vnd.comicbook+zip", ignoreCase = true)
            val isVideo = ext in VIDEO_EXTENSIONS || file.mimeType.startsWith("video/", ignoreCase = true)
            if (!isManga && !isVideo) return@forEach

            val parsed = SeanimeAnimeFilenameParser.parse(file.displayName)
            val norm = SeanimeTitleNormalizer.normalize(parsed.animeTitle)
            val bestMatch = SeanimeMediaMatcher.findBestMatch(
                queryTitle = parsed.animeTitle,
                candidates = catalogCandidates
            )

            if (bestMatch != null) matchedCount++

            val entity = SeanimeLocalLibraryItemEntity(
                uriString = file.uriString,
                displayName = file.displayName,
                folderUri = file.folderUri,
                parsedTitle = parsed.animeTitle,
                normalizedTitle = norm.normalized.ifBlank { norm.cleanBaseTitle },
                episodeNumber = if (isManga) null else parsed.episodeNumber,
                seasonNumber = if (isManga) null else parsed.seasonNumber,
                resolution = parsed.resolution.orEmpty(),
                releaseGroup = parsed.releaseGroup.orEmpty(),
                matchedMediaId = bestMatch?.candidate?.id,
                matchedTitle = bestMatch?.candidate?.title,
                matchConfidence = bestMatch?.score ?: 0.0,
                isMangaArchive = isManga,
                fileSizeBytes = file.sizeBytes,
                scannedAtMs = now
            )
            matchedEntities += entity

            val groupKey = bestMatch?.candidate?.title
                ?: parsed.animeTitle.ifBlank { if (isManga) "Manga Archives" else "Unmatched Videos" }
            treeChildren.getOrPut(groupKey) { mutableListOf() }.add(
                SeanimeFileTreeNode(
                    name = file.displayName,
                    path = file.uriString,
                    isDirectory = false,
                    mediaId = bestMatch?.candidate?.id?.filter { it.isDigit() }?.toIntOrNull() ?: 0,
                    sizeBytes = file.sizeBytes
                )
            )
        }

        val folderNodes = treeChildren.entries
            .sortedBy { it.key }
            .map { (seriesTitle, children) ->
                SeanimeFileTreeNode(
                    name = seriesTitle,
                    path = "local://$seriesTitle",
                    isDirectory = true,
                    children = children.sortedBy { it.name }
                )
            }

        val summary = SeanimeScanSummary(
            id = "local_scan_$now",
            createdAt = "Just now",
            totalFiles = matchedEntities.size,
            matchedFiles = matchedCount,
            unmatchedFiles = (matchedEntities.size - matchedCount).coerceAtLeast(0),
            warningMessages = if (matchedEntities.isEmpty()) {
                listOf("No video or CBZ/ZIP files found in this folder.")
            } else {
                emptyList()
            }
        )

        return LocalSafScanReport(
            items = matchedEntities,
            summary = summary,
            fileTree = SeanimeFileTreeNode(
                name = rootLabel,
                path = rootLabel,
                isDirectory = true,
                children = folderNodes
            )
        )
    }

    private fun walkSafDirectory(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        folderUriString: String,
        depth: Int,
        out: MutableList<SafScannedFileDescriptor>
    ) {
        if (depth > 4 || out.size >= 400) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                while (cursor.moveToNext() && out.size < 400) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else docId
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        walkSafDirectory(context, treeUri, docId, folderUriString, depth + 1, out)
                    } else {
                        val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        out += SafScannedFileDescriptor(
                            uriString = fileUri.toString(),
                            displayName = name,
                            folderUri = folderUriString,
                            mimeType = mime,
                            sizeBytes = size
                        )
                    }
                }
            }
        }
    }
}
