package com.example.smartfileexplorer.services.analysis

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.smartfileexplorer.core.datastore.SettingsDataStore
import com.example.smartfileexplorer.domain.model.BatchAnalysisItem
import com.example.smartfileexplorer.domain.model.BatchItemStatus
import com.example.smartfileexplorer.domain.model.BatchQueueState
import com.example.smartfileexplorer.domain.model.MusicTrack
import com.example.smartfileexplorer.domain.repository.BpmRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Coordinates controlled-concurrency batch BPM analysis with pause, resume, cancel, retry,
 * and optional persistent WorkManager scheduling.
 */
class BatchAnalysisCoordinator(
    private val context: Context,
    private val bpmRepository: BpmRepository,
    private val settingsDataStore: SettingsDataStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _queueState = MutableStateFlow(BatchQueueState())
    val queueState: StateFlow<BatchQueueState> = _queueState.asStateFlow()

    private var activeJob: Job? = null

    fun enqueueTracks(tracks: List<MusicTrack>, forceReanalyze: Boolean = false) {
        if (tracks.isEmpty()) return
        val existingIds = _queueState.value.items.map { it.track.trackId }.toSet()
        val toAdd = tracks.filter { track ->
            track.trackId !in existingIds && (forceReanalyze || track.bpmAnalysis == null)
        }
        val baseIndex = _queueState.value.items.size
        val newItems = toAdd.mapIndexed { idx, track ->
            BatchAnalysisItem(
                track = track,
                queuePosition = baseIndex + idx + 1,
                status = BatchItemStatus.QUEUED
            )
        }
        if (newItems.isEmpty()) return

        _queueState.update { state ->
            recomputeAggregates(state.copy(items = state.items + newItems))
        }
        if (!_queueState.value.isRunning && !_queueState.value.isPaused) {
            startProcessing(forceReanalyze)
        }
    }

    fun startProcessing(forceReanalyze: Boolean = false) {
        if (activeJob?.isActive == true) return
        _queueState.update { it.copy(isRunning = true, isPaused = false) }
        activeJob = scope.launch {
            val concurrency = settingsDataStore.settingsFlow.first().analysisConcurrency.coerceIn(1, 3)
            val semaphore = Semaphore(concurrency)

            coroutineScope {
                val pending = _queueState.value.items.filter {
                    it.status == BatchItemStatus.QUEUED
                }
                pending.map { item ->
                    async {
                        if (_queueState.value.isPaused) return@async
                        semaphore.withPermit {
                            if (_queueState.value.isPaused) return@withPermit
                            updateItem(item.track.trackId) {
                                it.copy(status = BatchItemStatus.PROCESSING, progress = 0.02f, errorMessage = null)
                            }
                            val result = bpmRepository.analyzeTrack(
                                track = item.track,
                                forceReanalyze = forceReanalyze,
                                onProgress = { progress ->
                                    updateItem(item.track.trackId) {
                                        it.copy(progress = progress)
                                    }
                                }
                            )
                            result.onSuccess { analysis ->
                                updateItem(item.track.trackId) {
                                    it.copy(
                                        status = BatchItemStatus.COMPLETED,
                                        progress = 1f,
                                        detectedBpm = analysis.primaryBpm,
                                        confidence = analysis.confidenceScore,
                                        errorMessage = analysis.errorMessage
                                    )
                                }
                            }.onFailure { err ->
                                updateItem(item.track.trackId) {
                                    it.copy(
                                        status = BatchItemStatus.FAILED,
                                        progress = 0f,
                                        errorMessage = err.message ?: "Analysis failed"
                                    )
                                }
                            }
                        }
                    }
                }.awaitAll()
            }

            _queueState.update { state ->
                recomputeAggregates(state.copy(isRunning = false))
            }
        }
    }

    fun pauseQueue() {
        _queueState.update { it.copy(isPaused = true, isRunning = false) }
        activeJob?.cancel()
        activeJob = null
        // Reset any mid-flight PROCESSING items back to QUEUED so resume picks them up cleanly
        _queueState.update { state ->
            val reset = state.items.map { item ->
                if (item.status == BatchItemStatus.PROCESSING) {
                    item.copy(status = BatchItemStatus.QUEUED, progress = 0f)
                } else {
                    item
                }
            }
            recomputeAggregates(state.copy(items = reset))
        }
    }

    fun resumeQueue() {
        if (_queueState.value.items.any { it.status == BatchItemStatus.QUEUED }) {
            startProcessing()
        }
    }

    fun cancelQueue() {
        activeJob?.cancel()
        activeJob = null
        _queueState.update { state ->
            val updated = state.items.map { item ->
                if (item.status == BatchItemStatus.QUEUED || item.status == BatchItemStatus.PROCESSING) {
                    item.copy(status = BatchItemStatus.CANCELLED, progress = 0f)
                } else {
                    item
                }
            }
            recomputeAggregates(state.copy(items = updated, isRunning = false, isPaused = false))
        }
        WorkManager.getInstance(context).cancelUniqueWork(BatchBpmWorker.UNIQUE_WORK_NAME)
    }

    fun retryFailed() {
        _queueState.update { state ->
            val updated = state.items.map { item ->
                if (item.status == BatchItemStatus.FAILED || item.status == BatchItemStatus.CANCELLED) {
                    item.copy(status = BatchItemStatus.QUEUED, progress = 0f, errorMessage = null)
                } else {
                    item
                }
            }
            recomputeAggregates(state.copy(items = updated))
        }
        startProcessing(forceReanalyze = true)
    }

    fun clearCompleted() {
        _queueState.update { state ->
            val remaining = state.items.filter {
                it.status == BatchItemStatus.QUEUED || it.status == BatchItemStatus.PROCESSING
            }.mapIndexed { index, item -> item.copy(queuePosition = index + 1) }
            recomputeAggregates(state.copy(items = remaining))
        }
    }

    fun scheduleBackgroundWorker(tracks: List<MusicTrack>) {
        if (tracks.isEmpty()) return
        val ids = tracks.map { it.trackId }.toTypedArray()
        val data = workDataOf(BatchBpmWorker.KEY_TRACK_IDS to ids)
        val request = OneTimeWorkRequestBuilder<BatchBpmWorker>()
            .setInputData(data)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            BatchBpmWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }

    private fun updateItem(trackId: String, transform: (BatchAnalysisItem) -> BatchAnalysisItem) {
        _queueState.update { state ->
            val updated = state.items.map { item ->
                if (item.track.trackId == trackId) transform(item) else item
            }
            recomputeAggregates(state.copy(items = updated))
        }
    }

    private fun recomputeAggregates(state: BatchQueueState): BatchQueueState {
        val items = state.items
        if (items.isEmpty()) {
            return state.copy(totalProgress = 0f, completedCount = 0, failedCount = 0)
        }
        val completed = items.count { it.status == BatchItemStatus.COMPLETED }
        val failed = items.count { it.status == BatchItemStatus.FAILED }
        val progressSum = items.sumOf {
            when (it.status) {
                BatchItemStatus.COMPLETED, BatchItemStatus.FAILED, BatchItemStatus.CANCELLED -> 1.0
                BatchItemStatus.PROCESSING -> it.progress.toDouble()
                BatchItemStatus.QUEUED -> 0.0
            }
        }
        return state.copy(
            totalProgress = (progressSum / items.size).toFloat().coerceIn(0f, 1f),
            completedCount = completed,
            failedCount = failed
        )
    }
}
