package com.example.smartfileexplorer.data.music

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.example.smartfileexplorer.core.database.dao.BpmAnalysisDao
import com.example.smartfileexplorer.core.database.dao.MusicTrackDao
import com.example.smartfileexplorer.core.database.entity.BpmAnalysisEntity
import com.example.smartfileexplorer.core.database.entity.MusicTrackEntity
import com.example.smartfileexplorer.core.permissions.PermissionManager
import com.example.smartfileexplorer.core.utils.FormatUtils
import com.example.smartfileexplorer.domain.model.BpmAnalysis
import com.example.smartfileexplorer.domain.model.BpmAnalysisStatus
import com.example.smartfileexplorer.domain.model.BpmCandidateInfo
import com.example.smartfileexplorer.domain.model.MusicTrack
import com.example.smartfileexplorer.domain.repository.MusicRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

class MusicRepositoryImpl(
    private val context: Context,
    private val musicTrackDao: MusicTrackDao,
    private val bpmAnalysisDao: BpmAnalysisDao,
    private val permissionManager: PermissionManager
) : MusicRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scope.launch { refreshMusicLibrary() }
        }
    }

    init {
        runCatching {
            context.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaObserver
            )
        }
    }

    override fun observeAllTracksWithBpm(): Flow<List<MusicTrack>> {
        return combine(
            musicTrackDao.observeAllTracks(),
            bpmAnalysisDao.observeAllAnalyses()
        ) { tracks, analyses ->
            val analysisByTrack = analyses.associateBy { it.trackId }
            tracks.map { entity ->
                entity.toDomain(analysisByTrack[entity.trackId]?.toDomain(entity))
            }
        }
    }

    override fun observeTrackWithBpm(trackId: String): Flow<MusicTrack?> {
        return combine(
            musicTrackDao.observeTrackById(trackId),
            bpmAnalysisDao.observeByTrackId(trackId)
        ) { entity, analysis ->
            entity?.toDomain(analysis?.toDomain(entity))
        }
    }

    override suspend fun refreshMusicLibrary(): Int = withContext(Dispatchers.IO) {
        val discovered = ArrayList<MusicTrackEntity>()

        if (permissionManager.hasAudioPermission()) {
            discovered.addAll(queryMediaStoreAudio())
        }

        // Also index audio files from user-authorized SAF trees and app-scoped storage
        permissionManager.getPersistedSafRoots().forEach { root ->
            DocumentFile.fromTreeUri(context, root.uri)?.let { doc ->
                scanSafAudio(doc, root.displayName, depth = 0, maxDepth = 4, discovered)
            }
        }

        context.getExternalFilesDirs(null).filterNotNull().forEach { dir ->
            scanLocalAudio(dir, depth = 0, maxDepth = 4, discovered)
        }
        scanLocalAudio(context.filesDir, depth = 0, maxDepth = 4, discovered)

        val uniqueById = discovered.distinctBy { it.trackId }
        musicTrackDao.syncMediaStoreTracks(
            freshTracks = uniqueById,
            pruneMissingMediaStore = permissionManager.hasAudioPermission()
        )
        uniqueById.size
    }

    override suspend fun importAudioUri(uri: Uri): MusicTrack? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val entity = extractMetadataFromUri(uri) ?: return@withContext null
        musicTrackDao.upsert(entity)
        val existingAnalysis = bpmAnalysisDao.getByTrackId(entity.trackId)
        entity.toDomain(existingAnalysis?.toDomain(entity))
    }

    override suspend fun setFavorite(trackId: String, isFavorite: Boolean) {
        musicTrackDao.setFavorite(trackId, isFavorite)
    }

    override suspend fun recordPlayback(trackId: String) {
        musicTrackDao.recordPlayback(trackId, System.currentTimeMillis())
    }

    override suspend fun getTrackById(trackId: String): MusicTrack? {
        val entity = musicTrackDao.getTrackById(trackId) ?: return null
        val analysis = bpmAnalysisDao.getByTrackId(trackId)
        return entity.toDomain(analysis?.toDomain(entity))
    }

    private fun queryMediaStoreAudio(): List<MusicTrackEntity> {
        val result = ArrayList<MusicTrackEntity>()
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.RELATIVE_PATH)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Audio.Media.BITRATE)
            }
        }.toTypedArray()

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} >= 5000"

        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
                val addCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val relCol = cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                val bitrateCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BITRATE)
                } else -1

                while (cursor.moveToNext()) {
                    val msId = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, msId)
                    val displayName = cursor.getString(nameCol) ?: "track_$msId"
                    val title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                        ?: displayName.substringBeforeLast('.')
                    val artist = cursor.getString(artistCol)
                        ?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Artist"
                    val album = cursor.getString(albumCol)
                        ?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Album"
                    val duration = cursor.getLong(durCol).coerceAtLeast(0L)
                    val bitrate = if (bitrateCol >= 0) cursor.getInt(bitrateCol) else 0
                    val folder = if (relCol >= 0) cursor.getString(relCol).orEmpty().trimEnd('/') else "Music"

                    result.add(
                        MusicTrackEntity(
                            trackId = "ms_$msId",
                            mediaStoreId = msId,
                            contentUri = uri.toString(),
                            displayName = displayName,
                            title = title,
                            artist = artist,
                            album = album,
                            albumId = cursor.getLong(albumIdCol),
                            durationMs = duration,
                            fileSizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L),
                            lastModifiedMs = cursor.getLong(modCol) * 1000L,
                            dateAddedMs = cursor.getLong(addCol) * 1000L,
                            mimeType = cursor.getString(mimeCol) ?: FormatUtils.inferMimeType(displayName, "audio/mpeg"),
                            bitrate = bitrate,
                            sampleRate = 0,
                            folderPath = folder.ifBlank { "Music" }
                        )
                    )
                }
            }
        }
        return result
    }

    private fun scanSafAudio(
        doc: DocumentFile,
        folderPath: String,
        depth: Int,
        maxDepth: Int,
        out: MutableList<MusicTrackEntity>
    ) {
        if (depth > maxDepth) return
        val children = runCatching { doc.listFiles() }.getOrDefault(emptyArray())
        for (child in children) {
            val name = child.name ?: continue
            if (child.isDirectory) {
                scanSafAudio(child, "$folderPath/$name", depth + 1, maxDepth, out)
            } else if (FormatUtils.isAudioFile(name, child.type)) {
                extractMetadataFromUri(child.uri, folderPath, name, child.length(), child.lastModified(), child.type)
                    ?.let { out.add(it) }
            }
        }
    }

    private fun scanLocalAudio(
        dir: File,
        depth: Int,
        maxDepth: Int,
        out: MutableList<MusicTrackEntity>
    ) {
        if (!dir.exists() || !dir.canRead() || depth > maxDepth) return
        val files = dir.listFiles() ?: return
        for (file in files) {
            if (file.isDirectory) {
                scanLocalAudio(file, depth + 1, maxDepth, out)
            } else if (FormatUtils.isAudioFile(file.name, null)) {
                val uri = Uri.fromFile(file)
                extractMetadataFromUri(
                    uri = uri,
                    folderOverride = file.parentFile?.name ?: "Local",
                    nameOverride = file.name,
                    sizeOverride = file.length(),
                    modifiedOverride = file.lastModified(),
                    mimeOverride = FormatUtils.inferMimeType(file.name, "audio/mpeg")
                )?.let { out.add(it) }
            }
        }
    }

    private fun extractMetadataFromUri(
        uri: Uri,
        folderOverride: String = "Imported",
        nameOverride: String? = null,
        sizeOverride: Long? = null,
        modifiedOverride: Long? = null,
        mimeOverride: String? = null
    ): MusicTrackEntity? {
        var displayName = nameOverride
        var size = sizeOverride ?: 0L
        if (displayName == null || size <= 0L) {
            runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (displayName == null && nameIdx >= 0) displayName = cursor.getString(nameIdx)
                        if (size <= 0L && sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        val safeName = displayName ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Audio Track"
        val retriever = MediaMetadataRetriever()
        var title = safeName.substringBeforeLast('.')
        var artist = "Unknown Artist"
        var album = "Unknown Album"
        var duration = 0L
        var bitrate = 0
        var sampleRate = 0
        var mime = mimeOverride ?: context.contentResolver.getType(uri) ?: FormatUtils.inferMimeType(safeName, "audio/mpeg")

        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() }?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.takeIf { it.isNotBlank() }?.let { album = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.let { duration = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toIntOrNull()?.let { bitrate = it }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                    ?.toIntOrNull()?.let { sampleRate = it }
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                ?.takeIf { it.isNotBlank() }?.let { mime = it }
        } catch (_: Exception) {
        } finally {
            runCatching { retriever.release() }
        }

        val uriStr = uri.toString()
        val stableId = "uri_${uriStr.hashCode().toUInt()}"
        val now = System.currentTimeMillis()
        return MusicTrackEntity(
            trackId = stableId,
            mediaStoreId = 0L,
            contentUri = uriStr,
            displayName = safeName,
            title = title,
            artist = artist,
            album = album,
            albumId = 0L,
            durationMs = duration,
            fileSizeBytes = size,
            lastModifiedMs = modifiedOverride ?: now,
            dateAddedMs = now,
            mimeType = mime,
            bitrate = bitrate,
            sampleRate = sampleRate,
            folderPath = folderOverride
        )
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

    private fun BpmAnalysisEntity.toDomain(track: MusicTrackEntity): BpmAnalysis {
        val candidates = runCatching {
            json.decodeFromString<List<BpmCandidateInfo>>(alternativeBpmsJson)
        }.getOrDefault(emptyList())
        val beats = runCatching {
            json.decodeFromString<List<Long>>(beatTimestampsJson)
        }.getOrDefault(emptyList())
        val peaks = runCatching {
            json.decodeFromString<List<Float>>(waveformPeaksJson)
        }.getOrDefault(emptyList())
        val curve = runCatching {
            json.decodeFromString<List<Float>>(tempoCurveJson)
        }.getOrDefault(emptyList())

        val parsedStatus = runCatching { BpmAnalysisStatus.valueOf(status) }.getOrDefault(BpmAnalysisStatus.COMPLETED)
        val isStale = track.lastModifiedMs != sourceLastModifiedMs || track.fileSizeBytes != sourceFileSizeBytes
        val effectiveStatus = if (isStale && parsedStatus != BpmAnalysisStatus.FAILED) {
            BpmAnalysisStatus.NEEDS_REANALYSIS
        } else {
            parsedStatus
        }

        return BpmAnalysis(
            analysisId = analysisId,
            trackId = trackId,
            primaryBpm = primaryBpm,
            alternativeCandidates = candidates,
            confidenceScore = confidenceScore,
            beatTimestampsMs = beats,
            waveformPeaks = peaks,
            tempoCurve = curve,
            tempoVariationBpm = tempoVariationBpm,
            beatIntervalMs = beatIntervalMs,
            beatCount = beatCount,
            analysisDateMs = analysisDateMs,
            algorithmVersion = algorithmVersion,
            status = effectiveStatus,
            errorMessage = errorMessage,
            sourceLastModifiedMs = sourceLastModifiedMs,
            sourceFileSizeBytes = sourceFileSizeBytes
        )
    }
}
