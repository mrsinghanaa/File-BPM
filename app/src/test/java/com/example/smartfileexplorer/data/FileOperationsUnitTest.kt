package com.example.smartfileexplorer.data

import com.example.smartfileexplorer.core.datastore.FileSortOption
import com.example.smartfileexplorer.core.utils.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileOperationsUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `format utils formats sizes, durations, extensions, and audio types`() {
        assertEquals("0 B", FormatUtils.formatFileSize(0L))
        assertEquals("512 B", FormatUtils.formatFileSize(512L))
        assertEquals("1.5 KB", FormatUtils.formatFileSize(1536L))
        assertEquals("03:05", FormatUtils.formatDurationMs(185_000L))
        assertEquals("1:01:05", FormatUtils.formatDurationMs(3_665_000L))
        assertEquals("flac", FormatUtils.inferExtension("Master_Track.FLAC"))
        assertTrue(FormatUtils.isAudioFile("groove.mp3", null))
        assertTrue(FormatUtils.isAudioFile("track.unknown", "audio/wav"))
        assertFalse(FormatUtils.isAudioFile("notes.pdf", "application/pdf"))
    }

    @Test
    fun `sha256 detects identical duplicate files regardless of filename`() {
        val dir = tempFolder.newFolder("dupes")
        val file1 = File(dir, "mixdown_final.wav").apply { writeText("IDENTICAL_AUDIO_PAYLOAD_001") }
        val file2 = File(dir, "completely_other_name.wav").apply { writeText("IDENTICAL_AUDIO_PAYLOAD_001") }
        val file3 = File(dir, "same_length_diff.wav").apply { writeText("DIFFERENT_AUDIO_PAYLOAD_999") }

        val hash1 = FormatUtils.computeSha256(file1)
        val hash2 = FormatUtils.computeSha256(file2)
        val hash3 = FormatUtils.computeSha256(file3)

        assertEquals(file1.length(), file3.length())
        assertEquals(hash1, hash2)
        assertNotEquals(hash1, hash3)
    }

    @Test
    fun `folder creation, rename, copy, move, sort, and delete behave consistently`() {
        val root = tempFolder.newFolder("explorer")
        val sub = File(root, "SubFolder").apply { assertTrue(mkdirs()) }
        val alpha = File(root, "alpha.mp3").apply { writeText("aaa") }
        val beta = File(root, "beta.txt").apply { writeText("bbbbbb") }

        // Rename
        val renamed = File(root, "alpha_renamed.mp3")
        assertTrue(alpha.renameTo(renamed))
        assertFalse(alpha.exists())
        assertTrue(renamed.exists())

        // Copy into subfolder
        val copied = File(sub, renamed.name)
        renamed.copyTo(copied, overwrite = true)
        assertTrue(copied.exists())
        assertEquals("aaa", copied.readText())

        // Move beta into subfolder
        val moved = File(sub, beta.name)
        beta.copyTo(moved, overwrite = true)
        assertTrue(beta.delete())
        assertTrue(moved.exists() && !beta.exists())

        // Sort verification (folders first, then name asc)
        val entries = root.listFiles()!!.toList()
            .sortedWith(
                compareByDescending<File> { it.isDirectory }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            )
        assertEquals("SubFolder", entries[0].name)
        assertEquals("alpha_renamed.mp3", entries[1].name)

        // Sort option enum coverage
        assertEquals(5, FileSortOption.entries.size)
    }
}
