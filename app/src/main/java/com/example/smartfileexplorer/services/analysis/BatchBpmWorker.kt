package com.example.smartfileexplorer.services.analysis

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.R
import com.example.smartfileexplorer.SmartFileExplorerApp
import kotlinx.coroutines.ensureActive

/**
 * WorkManager CoroutineWorker for persistent background batch BPM detection.
 */
class BatchBpmWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? SmartFileExplorerApp ?: return Result.failure()
        val trackIds = inputData.getStringArray(KEY_TRACK_IDS)?.toList() ?: return Result.success()
        if (trackIds.isEmpty()) return Result.success()

        ensureChannel()
        runCatching { setForeground(createForegroundInfo(0, trackIds.size)) }

        var successCount = 0
        trackIds.forEachIndexed { idx, trackId ->
            coroutineContext.ensureActive()
            val track = app.container.musicRepository.getTrackById(trackId)
            if (track != null) {
                val res = app.container.bpmRepository.analyzeTrack(track)
                if (res.isSuccess) successCount++
            }
            setProgress(workDataOf(KEY_PROGRESS to ((idx + 1).toFloat() / trackIds.size)))
            runCatching { setForeground(createForegroundInfo(idx + 1, trackIds.size)) }
        }

        return Result.success(workDataOf(KEY_COMPLETED_COUNT to successCount))
    }

    private fun createForegroundInfo(completed: Int, total: Int): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Analyzing Audio BPM")
            .setContentText("Processed $completed of $total tracks locally")
            .setProgress(total.coerceAtLeast(1), completed, false)
            .setOngoing(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel() {
        val nm = applicationContext.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                applicationContext.getString(R.string.analysis_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = applicationContext.getString(R.string.analysis_notification_channel_desc)
            }
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "smart_explorer_batch_bpm"
        const val KEY_TRACK_IDS = "track_ids"
        const val KEY_PROGRESS = "progress"
        const val KEY_COMPLETED_COUNT = "completed_count"
        private const val CHANNEL_ID = "smart_explorer_analysis_channel"
        private const val NOTIFICATION_ID = 4102
    }
}
