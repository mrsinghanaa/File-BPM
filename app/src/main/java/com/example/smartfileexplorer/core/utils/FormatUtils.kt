package com.example.smartfileexplorer.core.utils

import android.content.ContentResolver
import android.net.Uri
import android.webkit.MimeTypeMap
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object FormatUtils {

    private val dateFormatter = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
    private val dateTimeFormatter = SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.getDefault())

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return if (digitGroups == 0) {
            "$bytes B"
        } else {
            String.format(Locale.US, "%.1f %s", value, units[digitGroups])
        }
    }

    fun formatDurationMs(durationMs: Long): String {
        val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatDate(timestampMs: Long): String {
        if (timestampMs <= 0L) return "Unknown"
        val normalized = if (timestampMs < 10_000_000_000L) timestampMs * 1000L else timestampMs
        return dateFormatter.format(Date(normalized))
    }

    fun formatDateTime(timestampMs: Long): String {
        if (timestampMs <= 0L) return "Unknown"
        val normalized = if (timestampMs < 10_000_000_000L) timestampMs * 1000L else timestampMs
        return dateTimeFormatter.format(Date(normalized))
    }

    fun formatBpm(bpm: Float): String {
        if (bpm <= 0f) return "--"
        return if (kotlin.math.abs(bpm - bpm.toInt()) < 0.05f) {
            bpm.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", bpm)
        }
    }

    fun inferExtension(name: String): String {
        val dotIndex = name.lastIndexOf('.')
        return if (dotIndex > 0 && dotIndex < name.length - 1) {
            name.substring(dotIndex + 1).lowercase(Locale.ROOT)
        } else {
            ""
        }
    }

    fun inferMimeType(name: String, fallback: String = "application/octet-stream"): String {
        val ext = inferExtension(name)
        if (ext.isEmpty()) return fallback
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "apk" -> "application/vnd.android.package-archive"
            "zip" -> "application/zip"
            "rar" -> "application/vnd.rar"
            "7z" -> "application/x-7z-compressed"
            "flac" -> "audio/flac"
            "opus" -> "audio/opus"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            "mp3" -> "audio/mpeg"
            else -> fallback
        }
    }

    fun isAudioFile(name: String, mimeType: String?): Boolean {
        if (mimeType?.startsWith("audio/") == true) return true
        val ext = inferExtension(name)
        return ext in setOf("mp3", "wav", "m4a", "aac", "flac", "ogg", "opus", "wma", "amr", "3gp", "mid")
    }

    fun computeSha256(file: File): String? {
        return runCatching {
            file.inputStream().use { input -> computeSha256FromStream(input) }
        }.getOrNull()
    }

    fun computeSha256(contentResolver: ContentResolver, uri: Uri): String? {
        return runCatching {
            contentResolver.openInputStream(uri)?.use { input -> computeSha256FromStream(input) }
        }.getOrNull()
    }

    fun computeSha256FromStream(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        var read = input.read(buffer)
        while (read != -1) {
            digest.update(buffer, 0, read)
            read = input.read(buffer)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
