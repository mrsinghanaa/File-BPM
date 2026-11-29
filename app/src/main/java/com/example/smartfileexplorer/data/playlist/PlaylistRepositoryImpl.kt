package com.example.smartfileexplorer.data.playlist

import com.example.smartfileexplorer.core.database.dao.BpmAnalysisDao
import com.example.smartfileexplorer.core.database.dao.PlaylistDao
import com.example.smartfileexplorer.core.database.entity.BpmAnalysisEntity
import com.example.smartfileexplorer.core.database.entity.MusicTrackEntity
import com.example.smartfileexplorer.core.database.entity.PlaylistEntity
import com.example.smartfileexplorer.domain.model.BpmAnalysis
import com.example.smartfileexplorer.domain.model.BpmAnalysisStatus
import com.example.smartfileexplorer.domain.model.BpmCandidateInfo
import com.example.smartfileexplorer.domain.model.MusicTrack
import com.example.smartfileexplorer.domain.model.Playlist
import com.example.smartfileexplorer.domain.repository.PlaylistRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

class PlaylistRepositoryImpl(
    private val playlistDao: PlaylistDao,
    private val bpmAnalysisDao: BpmAnalysisDao
) : PlaylistRepository {

    private val json = Json { ignoreUnknownKeys = true }

    override fun observePlaylists(): Flow<List<Playlist>> {
        return playlistDao.observePlaylistsWithCounts().map { list ->
            list.map { item ->
                Playlist(
                    playlistId = item.playlistId,
                    name = item.name,
                    createdAtMs = item.createdAtMs,
                    isBpmGenerated = item.isBpmGenerated,
                    minBpm = item.minBpm,
                    maxBpm = item.maxBpm,
                    trackCount = item.trackCount
                )
            }
        }
    }

    override fun observePlaylist(playlistId: Long): Flow<Playlist?> {
        return playlistDao.observePlaylist(playlistId).map { entity ->
            entity?.let {
                Playlist(
                    playlistId = it.playlistId,
                    name = it.name,
                    createdAtMs = it.createdAtMs,
                    isBpmGenerated = it.isBpmGenerated,
                    minBpm = it.minBpm,
                    maxBpm = it.maxBpm
                )
            }
        }
    }

    override fun observePlaylistTracks(playlistId: Long): Flow<List<MusicTrack>> {
        return combine(
            playlistDao.observePlaylistTracks(playlistId),
            bpmAnalysisDao.observeAllAnalyses()
        ) { tracks, analyses ->
            val byTrack = analyses.associateBy { it.trackId }
            tracks.map { t -> t.toDomain(byTrack[t.trackId]?.toDomain()) }
        }
    }

    override suspend fun createPlaylist(
        name: String,
        trackIds: List<String>,
        isBpmGenerated: Boolean,
        minBpm: Int?,
        maxBpm: Int?
    ): Long {
        val id = playlistDao.insertPlaylist(
            PlaylistEntity(
                name = name.trim(),
                createdAtMs = System.currentTimeMillis(),
                isBpmGenerated = isBpmGenerated,
                minBpm = minBpm,
                maxBpm = maxBpm
            )
        )
        if (trackIds.isNotEmpty()) {
            playlistDao.addTracksToPlaylist(id, trackIds)
        }
        return id
    }

    override suspend fun addTracksToPlaylist(playlistId: Long, trackIds: List<String>) {
        playlistDao.addTracksToPlaylist(playlistId, trackIds)
    }

    override suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        playlistDao.removeTrackFromPlaylist(playlistId, trackId)
    }

    override suspend fun deletePlaylist(playlistId: Long) {
        playlistDao.deletePlaylist(playlistId)
    }

    private fun MusicTrackEntity.toDomain(analysis: BpmAnalysis?): MusicTrack {
        return MusicTrack(
            trackId = trackId,
            mediaStoreId = mediaStoreId,
            contentUri = contentUri,
            displayName = displayName,
            title = title,
            artist = artist,
            album = album,
            albumId = albumId,
            durationMs = durationMs,
            fileSizeBytes = fileSizeBytes,
            lastModifiedMs = lastModifiedMs,
            dateAddedMs = dateAddedMs,
            mimeType = mimeType,
            bitrate = bitrate,
            sampleRate = sampleRate,
            folderPath = folderPath,
            isFavorite = isFavorite,
            playCount = playCount,
            lastPlayedMs = lastPlayedMs,
            bpmAnalysis = analysis
        )
    }

    private fun BpmAnalysisEntity.toDomain(): BpmAnalysis {
        return BpmAnalysis(
            analysisId = analysisId,
            trackId = trackId,
            primaryBpm = primaryBpm,
            alternativeCandidates = runCatching { json.decodeFromString<List<BpmCandidateInfo>>(alternativeBpmsJson) }.getOrDefault(emptyList()),
            confidenceScore = confidenceScore,
            beatTimestampsMs = runCatching { json.decodeFromString<List<Long>>(beatTimestampsJson) }.getOrDefault(emptyList()),
            waveformPeaks = runCatching { json.decodeFromString<List<Float>>(waveformPeaksJson) }.getOrDefault(emptyList()),
            tempoCurve = runCatching { json.decodeFromString<List<Float>>(tempoCurveJson) }.getOrDefault(emptyList()),
            tempoVariationBpm = tempoVariationBpm,
            beatIntervalMs = beatIntervalMs,
            beatCount = beatCount,
            analysisDateMs = analysisDateMs,
            algorithmVersion = algorithmVersion,
            status = runCatching { BpmAnalysisStatus.valueOf(status) }.getOrDefault(BpmAnalysisStatus.COMPLETED),
            errorMessage = errorMessage,
            sourceLastModifiedMs = sourceLastModifiedMs,
            sourceFileSizeBytes = sourceFileSizeBytes
        )
    }
}
