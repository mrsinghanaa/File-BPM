package com.example.smartfileexplorer.domain

import com.example.smartfileexplorer.domain.model.BatchAnalysisItem
import com.example.smartfileexplorer.domain.model.BatchItemStatus
import com.example.smartfileexplorer.domain.model.BatchQueueState
import com.example.smartfileexplorer.domain.model.MusicTrack
import com.example.smartfileexplorer.domain.model.TempoBracket
import com.example.smartfileexplorer.services.playback.PlaybackUiState
import com.example.smartfileexplorer.services.playback.RepeatModeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerAndTempoUnitTest {

    private fun sampleTrack(id: String, title: String) = MusicTrack(
        trackId = id,
        mediaStoreId = 1L,
        contentUri = "content://media/external/audio/media/$id",
        displayName = "$title.mp3",
        title = title,
        artist = "Studio Artist",
        album = "Studio Album",
        albumId = 10L,
        durationMs = 210_000L,
        fileSizeBytes = 5_000_000L,
        lastModifiedMs = 1_700_000_000_000L,
        dateAddedMs = 1_700_000_000_000L,
        mimeType = "audio/mpeg",
        bitrate = 320_000,
        sampleRate = 44_100,
        folderPath = "Music"
    )

    @Test
    fun `tempo brackets classify BPM values across 40-240 range`() {
        assertEquals(TempoBracket.SLOW, TempoBracket.forBpm(58f))
        assertEquals(TempoBracket.MODERATE, TempoBracket.forBpm(88f))
        assertEquals(TempoBracket.MEDIUM_FAST, TempoBracket.forBpm(120f))
        assertEquals(TempoBracket.FAST, TempoBracket.forBpm(142f))
        assertEquals(TempoBracket.VERY_FAST, TempoBracket.forBpm(176f))
        assertEquals(TempoBracket.EXTREMELY_FAST, TempoBracket.forBpm(212f))
    }

    @Test
    fun `playback ui state tracks queue, repeat, shuffle, and volume defaults`() {
        val t1 = sampleTrack("1", "Track One")
        val t2 = sampleTrack("2", "Track Two")
        val state = PlaybackUiState(
            currentTrack = t1,
            queue = listOf(t1, t2),
            currentIndex = 0,
            isPlaying = true,
            positionMs = 45_000L,
            durationMs = 210_000L,
            repeatMode = RepeatModeState.ALL,
            shuffleEnabled = true,
            volume = 0.8f
        )

        assertEquals(2, state.queue.size)
        assertTrue(state.isPlaying)
        assertEquals(RepeatModeState.ALL, state.repeatMode)
        assertTrue(state.shuffleEnabled)
        assertEquals(0.8f, state.volume, 0.001f)
    }

    @Test
    fun `batch queue state tracks completion and failure counts`() {
        val t1 = sampleTrack("1", "Track One")
        val t2 = sampleTrack("2", "Track Two")
        val items = listOf(
            BatchAnalysisItem(t1, 1, BatchItemStatus.COMPLETED, progress = 1f, detectedBpm = 128f),
            BatchAnalysisItem(t2, 2, BatchItemStatus.FAILED, progress = 0f, errorMessage = "No audio track")
        )
        val queue = BatchQueueState(
            items = items,
            isRunning = false,
            isPaused = false,
            totalProgress = 1f,
            completedCount = 1,
            failedCount = 1
        )
        assertFalse(queue.isRunning)
        assertEquals(1, queue.completedCount)
        assertEquals(1, queue.failedCount)
        assertEquals(128f, queue.items.first().detectedBpm!!, 0.01f)
    }
}
