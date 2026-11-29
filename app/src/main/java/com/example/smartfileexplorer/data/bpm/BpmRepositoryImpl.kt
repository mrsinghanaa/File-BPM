package com.example.smartfileexplorer.data.bpm

import android.net.Uri
import com.example.smartfileexplorer.audio.BpmEngine
import com.example.smartfileexplorer.audio.model.BpmAnalysisConfig
import com.example.smartfileexplorer.core.database.dao.BpmAnalysisDao
import com.example.smartfileexplorer.core.database.dao.MusicTrackDao
import com.example.smartfileexplorer.core.database.entity.BpmAnalysisEntity
import com.example.smartfileexplorer.core.datastore.SettingsDataStore
import com.example.smartfileexplorer.domain.model.BpmAnalysis
import com.example.smartfileexplorer.domain.model.BpmAnalysisStatus
import com.example.smartfileexplorer.domain.model.BpmCandidateInfo
import com.example.smartfileexplorer.domain.model.MusicTrack
import com.example.smartfileexplorer.domain.repository.BpmRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class BpmExportItem(
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String,
    val primaryBpm: Float,
    val confidence: Float,
    val beatIntervalMs: Float,
    val beatCount: Int,
    val status: String,
    val analysisDateMs: Long
)

class BpmRepositoryImpl(
    private val bpmAnalysisDao: BpmAnalysisDao,
    private val musicTrackDao: MusicTrackDao,
    private val bpmEngine: BpmEngine,
    private val settingsDataStore: SettingsDataStore
) : BpmRepository {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    override fun observeAllAnalyses(): Flow<List<BpmAnalysis>> {
        return bpmAnalysisDao.observeAllAnalyses().map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override fun observeAnalysisForTrack(trackId: String): Flow<BpmAnalysis?> {
        return bpmAnalysisDao.observeByTrackId(trackId).map { it?.toDomain() }
    }

    override suspend fun analyzeTrack(
        track: MusicTrack,
        forceReanalyze: Boolean,
        onProgress: (Float) -> Unit
    ): Result<BpmAnalysis> = withContext(Dispatchers.Default) {
        runCatching {
            val existing = bpmAnalysisDao.getByTrackId(track.trackId)
            val cacheValid = existing != null &&
                !forceReanalyze &&
                existing.status != BpmAnalysisStatus.FAILED.name &&
                existing.algorithmVersion == BpmEngine.ALGORITHM_VERSION &&
                existing.sourceLastModifiedMs == track.lastModifiedMs &&
                existing.sourceFileSizeBytes == track.fileSizeBytes

            if (cacheValid && existing != null) {
                onProgress(1f)
                return@runCatching existing.toDomain()
            }

            val settings = settingsDataStore.settingsFlow.first()
            val config = BpmAnalysisConfig(
                minBpm = settings.minBpmRange.toFloat(),
                maxBpm = settings.maxBpmRange.toFloat(),
                hopSize = settings.analysisQuality.hopSize,
                maxAnalysisDurationSec = settings.analysisQuality.maxSeconds
            )

            val detection = bpmEngine.analyzeUri(
                uri = Uri.parse(track.contentUri),
                config = config,
                onProgress = onProgress
            )

            val status = when {
                detection.primaryBpm <= 0f -> BpmAnalysisStatus.FAILED
                detection.isLowConfidence -> BpmAnalysisStatus.LOW_CONFIDENCE
                else -> BpmAnalysisStatus.COMPLETED
            }

            val candidates = detection.alternatives.map {
                BpmCandidateInfo(
                    bpm = it.bpm,
                    score = it.score,
                    relation = it.relation.name
                )
            }

            val analysis = BpmAnalysis(
                analysisId = existing?.analysisId ?: 0L,
                trackId = track.trackId,
                primaryBpm = detection.primaryBpm,
                alternativeCandidates = candidates,
                confidenceScore = detection.confidence,
                beatTimestampsMs = detection.beatTimestampsMs,
                waveformPeaks = detection.waveformPeaks,
                tempoCurve = detection.tempoCurve,
                tempoVariationBpm = detection.tempoVariationBpm,
                beatIntervalMs = detection.beatIntervalMs,
                beatCount = detection.beatTimestampsMs.size,
                analysisDateMs = System.currentTimeMillis(),
                algorithmVersion = BpmEngine.ALGORITHM_VERSION,
                status = status,
                errorMessage = detection.warningReason,
                sourceLastModifiedMs = track.lastModifiedMs,
                sourceFileSizeBytes = track.fileSizeBytes
            )

            saveAnalysis(analysis)
            analysis
        }
    }

    override suspend fun saveAnalysis(analysis: BpmAnalysis) {
        val entity = BpmAnalysisEntity(
            analysisId = analysis.analysisId,
            trackId = analysis.trackId,
            primaryBpm = analysis.primaryBpm,
            alternativeBpmsJson = json.encodeToString(analysis.alternativeCandidates),
            confidenceScore = analysis.confidenceScore,
            beatTimestampsJson = json.encodeToString(analysis.beatTimestampsMs),
            waveformPeaksJson = json.encodeToString(analysis.waveformPeaks),
            tempoCurveJson = json.encodeToString(analysis.tempoCurve),
            tempoVariationBpm = analysis.tempoVariationBpm,
            beatIntervalMs = analysis.beatIntervalMs,
            beatCount = analysis.beatCount,
            analysisDateMs = analysis.analysisDateMs,
            algorithmVersion = analysis.algorithmVersion,
            status = analysis.status.name,
            errorMessage = analysis.errorMessage,
            sourceLastModifiedMs = analysis.sourceLastModifiedMs,
            sourceFileSizeBytes = analysis.sourceFileSizeBytes
        )
        bpmAnalysisDao.upsert(entity)
    }

    override suspend fun deleteAnalysis(trackId: String) {
        bpmAnalysisDao.deleteByTrackId(trackId)
    }

    override suspend fun clearAllAnalyses() {
        bpmAnalysisDao.clearAll()
    }

    override suspend fun exportAnalysesAsJson(): String = withContext(Dispatchers.IO) {
        val tracks = musicTrackDao.getAllTracksOnce().associateBy { it.trackId }
        val items = bpmAnalysisDao.getAllOnce().map { a ->
            val track = tracks[a.trackId]
            BpmExportItem(
                trackId = a.trackId,
                title = track?.title ?: a.trackId,
                artist = track?.artist ?: "Unknown",
                album = track?.album ?: "Unknown",
                primaryBpm = a.primaryBpm,
                confidence = a.confidenceScore,
                beatIntervalMs = a.beatIntervalMs,
                beatCount = a.beatCount,
                status = a.status,
                analysisDateMs = a.analysisDateMs
            )
        }
        json.encodeToString(items)
    }

    override suspend fun exportAnalysesAsCsv(): String = withContext(Dispatchers.IO) {
        val tracks = musicTrackDao.getAllTracksOnce().associateBy { it.trackId }
        val sb = StringBuilder()
        sb.appendLine("track_id,title,artist,album,primary_bpm,confidence,beat_interval_ms,beat_count,status,analysis_date_ms")
        bpmAnalysisDao.getAllOnce().forEach { a ->
            val t = tracks[a.trackId]
            val title = (t?.title ?: a.trackId).replace("\"", "\"\"")
            val artist = (t?.artist ?: "Unknown").replace("\"", "\"\"")
            val album = (t?.album ?: "Unknown").replace("\"", "\"\"")
            sb.appendLine("\"${a.trackId}\",\"$title\",\"$artist\",\"$album\",${a.primaryBpm},${a.confidenceScore},${a.beatIntervalMs},${a.beatCount},${a.status},${a.analysisDateMs}")
        }
        sb.toString()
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
