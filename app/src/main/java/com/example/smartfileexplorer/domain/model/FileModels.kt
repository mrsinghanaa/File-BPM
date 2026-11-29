package com.example.smartfileexplorer.domain.model

enum class FileCategory(val displayName: String) {
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Documents"),
    DOWNLOADS("Downloads"),
    APKS("APK Files"),
    ARCHIVES("ZIP Archives"),
    LARGE_FILES("Large Files"),
    RECENT_FILES("Recent Files")
}

enum class FileSourceType {
    LOCAL_APP,
    SAF_TREE,
    MEDIA_STORE
}

data class FileItem(
    val id: String,
    val name: String,
    val uriString: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val createdMs: Long,
    val mimeType: String,
    val extension: String,
    val childCount: Int = 0,
    val sourceType: FileSourceType = FileSourceType.LOCAL_APP,
    val sha256: String? = null
)

data class CategoryStorageBreakdown(
    val category: FileCategory,
    val count: Int,
    val totalBytes: Long
)

data class StorageSummary(
    val totalBytes: Long,
    val usedBytes: Long,
    val freeBytes: Long,
    val usagePercentage: Float,
    val categoryBreakdowns: List<CategoryStorageBreakdown>,
    val recentFiles: List<FileItem>,
    val lastScannedMs: Long
)

data class DuplicateGroup(
    val sha256: String,
    val fileSizeBytes: Long,
    val files: List<FileItem>
) {
    val reclaimableBytes: Long get() = if (files.size > 1) fileSizeBytes * (files.size - 1) else 0L
}

data class StorageCleanupReport(
    val largeFiles: List<FileItem>,
    val duplicateGroups: List<DuplicateGroup>,
    val emptyFolders: List<FileItem>,
    val oldDownloads: List<FileItem>,
    val recentlyModified: List<FileItem>,
    val apkFiles: List<FileItem>,
    val archiveFiles: List<FileItem>,
    val imageBytes: Long,
    val videoBytes: Long,
    val audioBytes: Long,
    val documentBytes: Long,
    val otherBytes: Long,
    val totalReclaimableBytes: Long
)

data class FileSearchFilter(
    val query: String = "",
    val category: FileCategory? = null,
    val minSizeBytes: Long = 0L,
    val modifiedAfterMs: Long = 0L
)
