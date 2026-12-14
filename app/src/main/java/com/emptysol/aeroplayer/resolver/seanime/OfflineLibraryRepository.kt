package com.emptysol.aeroplayer.resolver.seanime

import android.content.Context
import android.net.Uri
import com.emptysol.aeroplayer.data.database.AppDatabase
import com.emptysol.aeroplayer.data.database.seanime.SeanimeAutoDownloadRuleEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimeContinuityEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimeLocalLibraryItemEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimeMissedSequelEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimeOfflineDao
import com.emptysol.aeroplayer.data.database.seanime.SeanimePlaylistEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimePlaylistEpisodeEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimePlaylistWithItems
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

data class MatchedAutoRuleCandidate(
    val rule: SeanimeAutoDownloadRuleEntity,
    val scored: SeanimeScoredCandidate
)

/**
 * Offline standalone repository coordinating Room persistence ([SeanimeOfflineDao]),
 * [LocalSafLibraryScanner], and [SeanimeDirectAniListAndFillerService] with zero server dependency.
 */
class OfflineLibraryRepository(
    private val context: Context,
    private val dao: SeanimeOfflineDao = AppDatabase.getDatabase(context).seanimeOfflineDao(),
    private val directAniList: SeanimeDirectAniListAndFillerService = SeanimeDirectAniListAndFillerService()
) {
    fun observeContinuityItems(): Flow<List<SeanimeContinuityItem>> =
        dao.observeContinuity().map { rows ->
            rows.map { row ->
                SeanimeContinuityItem(
                    mediaId = row.mediaId,
                    kind = SeanimeContinuityKind.fromApi(row.kind),
                    filepath = row.filepath.ifBlank { row.title },
                    episodeNumber = row.episodeNumber,
                    currentTimeSec = row.currentTimeSec,
                    durationSec = row.durationSec,
                    timeUpdated = row.title
                )
            }
        }

    fun observePlaylists(): Flow<List<SeanimePlaylist>> =
        dao.observePlaylistsWithItems().map { rows ->
            rows.map { wrapper: SeanimePlaylistWithItems ->
                SeanimePlaylist(
                    dbId = wrapper.playlist.id.hashCode(),
                    name = wrapper.playlist.name,
                    episodes = wrapper.items.sortedBy { it.sortOrder }.map { ep ->
                        SeanimePlaylistEpisode(
                            mediaId = ep.mediaId,
                            mediaTitle = ep.displayTitle,
                            episodeNumber = ep.episodeNumber,
                            displayTitle = ep.displayTitle,
                            episodeTitle = ep.episodeTitle,
                            filePath = ep.streamOrLocalUri,
                            isCompleted = ep.isCompleted,
                            watchType = SeanimePlaylistWatchType.fromApi(ep.watchType)
                        )
                    }
                )
            }
        }

    fun observePlaylistsRaw(): Flow<List<SeanimePlaylistWithItems>> = dao.observePlaylistsWithItems()
    fun observeMissedSequels(): Flow<List<SeanimeMissedSequel>> =
        dao.observeMissedSequels().map { rows ->
            rows.map { r ->
                SeanimeMissedSequel(
                    mediaId = r.mediaId,
                    title = r.title,
                    format = r.format,
                    episodesCount = r.episodes.takeIf { it > 0 },
                    posterUrl = r.coverImage
                )
            }
        }

    fun observeAutoRules(): Flow<List<SeanimeAutoDownloadRuleEntity>> = dao.observeAutoRules()
    fun observeLocalLibraryItems(): Flow<List<SeanimeLocalLibraryItemEntity>> = dao.observeLocalLibraryItems()

    suspend fun recordContinuity(
        mediaId: Int,
        title: String,
        episodeNumber: Int,
        currentTimeSec: Double,
        durationSec: Double,
        streamOrPath: String,
        posterUrl: String? = null,
        kind: SeanimeContinuityKind = SeanimeContinuityKind.ONLINESTREAM
    ) {
        if (mediaId <= 0 && title.isBlank()) return
        val safeId = if (mediaId > 0) mediaId else title.lowercase().hashCode()
        dao.upsertContinuity(
            SeanimeContinuityEntity(
                mediaId = safeId,
                title = title,
                posterUrl = posterUrl,
                episodeNumber = episodeNumber.coerceAtLeast(1),
                currentTimeSec = currentTimeSec.coerceAtLeast(0.0),
                durationSec = durationSec.coerceAtLeast(0.0),
                filepath = streamOrPath,
                kind = kind.apiValue,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun createPlaylist(name: String, initialEpisodes: List<SeanimePlaylistEpisode> = emptyList()): String {
        val cleanName = name.trim().ifBlank { "My Playlist" }
        val playlistId = "pl_${UUID.randomUUID().toString().take(8)}"
        val now = System.currentTimeMillis()
        dao.upsertPlaylist(SeanimePlaylistEntity(id = playlistId, name = cleanName, createdAtMs = now, updatedAtMs = now))
        if (initialEpisodes.isNotEmpty()) {
            dao.upsertPlaylistEpisodes(
                initialEpisodes.mapIndexed { idx, ep ->
                    SeanimePlaylistEpisodeEntity(
                        id = "${playlistId}_$idx",
                        playlistId = playlistId,
                        mediaId = ep.mediaId,
                        episodeNumber = ep.episodeNumber,
                        displayTitle = ep.displayTitle,
                        episodeTitle = ep.episodeTitle,
                        streamOrLocalUri = ep.filePath,
                        watchType = ep.watchType.apiValue,
                        isCompleted = ep.isCompleted,
                        sortOrder = idx
                    )
                }
            )
        }
        return playlistId
    }

    suspend fun deletePlaylist(playlistId: String) {
        dao.deletePlaylist(playlistId)
    }

    suspend fun saveAutoRule(
        queryTitle: String,
        releaseGroup: String = "",
        resolution: String = "1080p",
        excludeTerms: String = "CAM,TS",
        minSeeders: Int = 2,
        feedUrl: String = ""
    ): SeanimeAutoDownloadRuleEntity {
        val rule = SeanimeAutoDownloadRuleEntity(
            id = "rule_${UUID.randomUUID().toString().take(8)}",
            queryTitle = queryTitle.trim(),
            releaseGroup = releaseGroup.trim(),
            resolution = resolution.trim(),
            excludeTerms = excludeTerms.trim(),
            feedUrl = feedUrl.trim(),
            minSeeders = minSeeders.coerceAtLeast(0),
            enabled = true,
            autoEnqueue = true
        )
        dao.upsertAutoRule(rule)
        return rule
    }

    suspend fun toggleAutoRule(ruleId: String, enabled: Boolean) = dao.setAutoRuleEnabled(ruleId, enabled)
    suspend fun deleteAutoRule(ruleId: String) = dao.deleteAutoRule(ruleId)

    suspend fun scanSafFolder(
        folderUri: Uri,
        catalogCandidates: List<SeanimeMatchCandidate>
    ): LocalSafScanReport {
        val report = LocalSafLibraryScanner.scanSafTreeUri(context, folderUri, catalogCandidates)
        dao.clearFolderItems(folderUri.toString())
        if (report.items.isNotEmpty()) {
            dao.upsertLocalLibraryItems(report.items)
        }
        return report
    }

    suspend fun syncDirectAniList(
        username: String,
        oauthToken: String = ""
    ): Result<DirectAniListSyncSnapshot> {
        SeanimeDirectAniListAndFillerService.saveCredentials(context, username, oauthToken)
        val result = directAniList.syncUserProfile(username, oauthToken)
        result.onSuccess { snapshot ->
            val entities = snapshot.missedSequels.map { seq ->
                SeanimeMissedSequelEntity(
                    mediaId = seq.mediaId,
                    title = seq.title,
                    coverImage = seq.posterUrl,
                    format = seq.format.ifBlank { "TV" },
                    episodes = seq.episodesCount ?: 0
                )
            }
            dao.clearMissedSequels()
            if (entities.isNotEmpty()) {
                dao.upsertMissedSequels(entities)
            }
        }
        return result
    }

    suspend fun fetchJikanFillerEpisodes(malId: Int, page: Int = 1): Result<List<SeanimeOnlineStreamEpisode>> =
        directAniList.fetchJikanFillerEpisodes(malId, page)

    suspend fun evaluateEnabledAutoRules(
        candidatesByQuery: Map<String, List<SeanimeTorrentCandidate>>
    ): List<MatchedAutoRuleCandidate> {
        val rules = dao.getEnabledAutoRules()
        val matches = mutableListOf<MatchedAutoRuleCandidate>()
        val now = System.currentTimeMillis()
        for (rule in rules) {
            val pool = candidatesByQuery[rule.queryTitle] ?: continue
            val profile = SeanimeAutoSelectProfile(
                resolutions = listOf(rule.resolution).filter { it.isNotBlank() },
                releaseGroups = rule.releaseGroup.split(',').map { it.trim() }.filter { it.isNotBlank() },
                excludeTerms = rule.excludeTerms.split(',').map { it.trim() }.filter { it.isNotBlank() },
                minSeeders = rule.minSeeders
            )
            val best = SeanimeAutoSelectEngine.pickBest(pool, profile) ?: continue
            if (best.candidate.infoHash.equals(rule.lastMatchedInfoHash, ignoreCase = true) &&
                best.candidate.infoHash.isNotBlank()
            ) {
                continue
            }
            dao.recordAutoRuleMatch(
                ruleId = rule.id,
                title = best.candidate.name,
                infoHash = best.candidate.infoHash,
                matchedAtMs = now
            )
            matches += MatchedAutoRuleCandidate(rule = rule, scored = best)
        }
        return matches
    }
}
