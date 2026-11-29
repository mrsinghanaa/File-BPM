package com.example.smartfileexplorer.data.file

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.smartfileexplorer.core.datastore.FileSortOption
import com.example.smartfileexplorer.core.permissions.PermissionManager
import com.example.smartfileexplorer.core.utils.FormatUtils
import com.example.smartfileexplorer.domain.model.CategoryStorageBreakdown
import com.example.smartfileexplorer.domain.model.DuplicateGroup
import com.example.smartfileexplorer.domain.model.FileCategory
import com.example.smartfileexplorer.domain.model.FileItem
import com.example.smartfileexplorer.domain.model.FileSearchFilter
import com.example.smartfileexplorer.domain.model.FileSourceType
import com.example.smartfileexplorer.domain.model.StorageCleanupReport
import com.example.smartfileexplorer.domain.model.StorageSummary
import com.example.smartfileexplorer.domain.repository.BrowseLocation
import com.example.smartfileexplorer.domain.repository.FileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream

class FileRepositoryImpl(
    private val context: Context,
    private val permissionManager: PermissionManager
) : FileRepository {

    companion object {
        private const val LARGE_FILE_THRESHOLD_BYTES = 10L * 1024L * 1024L // 10 MB
        private const val OLD_DOWNLOAD_AGE_MS = 30L * 24L * 60L * 60L * 1000L
        private const val RECENT_WINDOW_MS = 7L * 24L * 60L * 60L * 1000L
    }

    override suspend fun getStorageSummary(): StorageSummary = withContext(Dispatchers.IO) {
        val stat = StatFs(Environment.getDataDirectory().absolutePath)
        val totalBytes = stat.totalBytes
        val freeBytes = stat.availableBytes
        val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
        val percentage = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()) else 0f

        val indexedFiles = collectAllAccessibleFiles()
        val categories = FileCategory.entries.map { cat ->
            val matching = filterByCategory(indexedFiles, cat)
            CategoryStorageBreakdown(
                category = cat,
                count = matching.size,
                totalBytes = matching.sumOf { it.sizeBytes }
            )
        }
        val recent = indexedFiles
            .filter { !it.isDirectory }
            .sortedByDescending { it.lastModifiedMs }
            .take(12)

        StorageSummary(
            totalBytes = totalBytes,
            usedBytes = usedBytes,
            freeBytes = freeBytes,
            usagePercentage = percentage,
            categoryBreakdowns = categories,
            recentFiles = recent,
            lastScannedMs = System.currentTimeMillis()
        )
    }

    override suspend fun getAccessibleRoots(): List<BrowseLocation> = withContext(Dispatchers.IO) {
        val roots = ArrayList<BrowseLocation>()

        // 1. User-authorized SAF folder trees (Internal shared storage, Downloads, SD cards)
        permissionManager.getPersistedSafRoots().forEach { saf ->
            roots.add(
                BrowseLocation(
                    id = "saf_${saf.uri}",
                    title = saf.displayName,
                    uriString = saf.uri.toString(),
                    path = saf.displayName,
                    isSafTree = true
                )
            )
        }

        // 2. App-scoped external & internal directories (always accessible without permissions)
        context.getExternalFilesDirs(null).forEachIndexed { index, dir ->
            if (dir != null && dir.exists()) {
                val label = if (index == 0) "App Shared Workspace" else "Removable Volume ${index}"
                roots.add(
                    BrowseLocation(
                        id = "ext_$index",
                        title = label,
                        uriString = Uri.fromFile(dir).toString(),
                        path = dir.absolutePath,
                        isSafTree = false
                    )
                )
            }
        }

        roots.add(
            BrowseLocation(
                id = "internal_app",
                title = "Internal App Storage",
                uriString = Uri.fromFile(context.filesDir).toString(),
                path = context.filesDir.absolutePath,
                isSafTree = false
            )
        )

        roots
    }

    override suspend fun listDirectory(
        location: BrowseLocation,
        sortOption: FileSortOption
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val items = if (location.isSafTree) {
            val uri = Uri.parse(location.uriString)
            val doc = DocumentFile.fromTreeUri(context, uri)
                ?: DocumentFile.fromSingleUri(context, uri)
            doc?.listFiles()?.mapNotNull { child ->
                documentFileToItem(child, "${location.path}/${child.name ?: "item"}")
            } ?: emptyList()
        } else {
            val dir = File(location.path)
            if (!dir.exists() || !dir.isDirectory || !dir.canRead()) {
                emptyList()
            } else {
                dir.listFiles()?.map { file -> fileToItem(file) } ?: emptyList()
            }
        }
        sortItems(items, sortOption)
    }

    override suspend fun searchFiles(
        filter: FileSearchFilter,
        sortOption: FileSortOption
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val all = collectAllAccessibleFiles()
        val queryLower = filter.query.trim().lowercase()
        val filtered = all.filter { item ->
            val matchesQuery = queryLower.isEmpty() || item.name.lowercase().contains(queryLower)
            val matchesCat = filter.category == null || matchesCategory(item, filter.category)
            val matchesSize = item.sizeBytes >= filter.minSizeBytes
            val matchesDate = filter.modifiedAfterMs <= 0L || item.lastModifiedMs >= filter.modifiedAfterMs
            matchesQuery && matchesCat && matchesSize && matchesDate
        }
        sortItems(filtered, sortOption)
    }

    override suspend fun getFilesByCategory(
        category: FileCategory,
        sortOption: FileSortOption
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val all = collectAllAccessibleFiles()
        sortItems(filterByCategory(all, category), sortOption)
    }

    override suspend fun analyzeStorageCleanup(): StorageCleanupReport = withContext(Dispatchers.IO) {
        val allItems = collectAllAccessibleFiles()
        val filesOnly = allItems.filter { !it.isDirectory }
        val now = System.currentTimeMillis()

        val largeFiles = filesOnly
            .filter { it.sizeBytes >= LARGE_FILE_THRESHOLD_BYTES }
            .sortedByDescending { it.sizeBytes }

        // Real duplicate detection: group by exact size (> 0), then hash via SHA-256
        val duplicateGroups = filesOnly
            .filter { it.sizeBytes > 0L }
            .groupBy { it.sizeBytes }
            .filter { (_, group) -> group.size > 1 }
            .flatMap { (size, sameSizeFiles) ->
                sameSizeFiles
                    .mapNotNull { item ->
                        val hash = computeHashForItem(item) ?: return@mapNotNull null
                        item.copy(sha256 = hash)
                    }
                    .groupBy { it.sha256!! }
                    .filter { (_, matched) -> matched.size > 1 }
                    .map { (hash, matched) ->
                        DuplicateGroup(
                            sha256 = hash,
                            fileSizeBytes = size,
                            files = matched
                        )
                    }
            }
            .sortedByDescending { it.reclaimableBytes }

        val emptyFolders = allItems.filter { it.isDirectory && it.childCount == 0 }
        val oldDownloads = filesOnly.filter {
            matchesCategory(it, FileCategory.DOWNLOADS) && (now - it.lastModifiedMs) > OLD_DOWNLOAD_AGE_MS
        }
        val recentlyModified = filesOnly
            .sortedByDescending { it.lastModifiedMs }
            .take(25)
        val apks = filesOnly.filter { matchesCategory(it, FileCategory.APKS) }
        val archives = filesOnly.filter { matchesCategory(it, FileCategory.ARCHIVES) }

        val imageBytes = filesOnly.filter { matchesCategory(it, FileCategory.IMAGES) }.sumOf { it.sizeBytes }
        val videoBytes = filesOnly.filter { matchesCategory(it, FileCategory.VIDEOS) }.sumOf { it.sizeBytes }
        val audioBytes = filesOnly.filter { matchesCategory(it, FileCategory.AUDIO) }.sumOf { it.sizeBytes }
        val documentBytes = filesOnly.filter { matchesCategory(it, FileCategory.DOCUMENTS) }.sumOf { it.sizeBytes }
        val totalAll = filesOnly.sumOf { it.sizeBytes }
        val otherBytes = (totalAll - imageBytes - videoBytes - audioBytes - documentBytes).coerceAtLeast(0L)

        val reclaimable = duplicateGroups.sumOf { it.reclaimableBytes } +
            apks.sumOf { it.sizeBytes } +
            oldDownloads.sumOf { it.sizeBytes }

        StorageCleanupReport(
            largeFiles = largeFiles,
            duplicateGroups = duplicateGroups,
            emptyFolders = emptyFolders,
            oldDownloads = oldDownloads,
            recentlyModified = recentlyModified,
            apkFiles = apks,
            archiveFiles = archives,
            imageBytes = imageBytes,
            videoBytes = videoBytes,
            audioBytes = audioBytes,
            documentBytes = documentBytes,
            otherBytes = otherBytes,
            totalReclaimableBytes = reclaimable
        )
    }

    override suspend fun createFolder(parent: BrowseLocation, folderName: String): Result<FileItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                val sanitized = folderName.trim()
                require(sanitized.isNotEmpty() && !sanitized.contains('/')) {
                    "Invalid folder name"
                }
                if (parent.isSafTree) {
                    val parentDoc = DocumentFile.fromTreeUri(context, Uri.parse(parent.uriString))
                        ?: error("Cannot access authorized folder")
                    val created = parentDoc.createDirectory(sanitized)
                        ?: error("System denied creating folder '$sanitized'")
                    documentFileToItem(created, "${parent.path}/$sanitized")
                        ?: error("Created folder could not be read")
                } else {
                    val dir = File(parent.path, sanitized)
                    if (!dir.exists() && !dir.mkdirs()) {
                        error("Unable to create folder in ${parent.path}")
                    }
                    fileToItem(dir)
                }
            }
        }

    override suspend fun renameItem(item: FileItem, newName: String): Result<FileItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                val sanitized = newName.trim()
                require(sanitized.isNotEmpty() && !sanitized.contains('/')) {
                    "Invalid name"
                }
                when (item.sourceType) {
                    FileSourceType.SAF_TREE -> {
                        val doc = DocumentFile.fromSingleUri(context, Uri.parse(item.uriString))
                            ?: DocumentFile.fromTreeUri(context, Uri.parse(item.uriString))
                            ?: error("Cannot resolve SAF document")
                        if (!doc.renameTo(sanitized)) {
                            error("Rename failed for ${item.name}")
                        }
                        val parentPath = item.path.substringBeforeLast('/', "")
                        val updatedPath = if (parentPath.isEmpty()) sanitized else "$parentPath/$sanitized"
                        documentFileToItem(doc, updatedPath) ?: item.copy(name = sanitized, path = updatedPath)
                    }
                    FileSourceType.LOCAL_APP -> {
                        val file = File(item.path)
                        val target = File(file.parentFile, sanitized)
                        if (!file.renameTo(target)) {
                            error("Unable to rename ${item.name}")
                        }
                        fileToItem(target)
                    }
                    FileSourceType.MEDIA_STORE -> {
                        error("Shared MediaStore entries require system gallery/media permission or SAF tree access to rename.")
                    }
                }
            }
        }

    override suspend fun copyItems(items: List<FileItem>, destination: BrowseLocation): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                var count = 0
                for (item in items) {
                    copySingleItem(item, destination)
                    count++
                }
                count
            }
        }

    override suspend fun moveItems(items: List<FileItem>, destination: BrowseLocation): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                var count = 0
                for (item in items) {
                    copySingleItem(item, destination)
                    deleteSingleItem(item)
                    count++
                }
                count
            }
        }

    override suspend fun deleteItems(items: List<FileItem>): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                var count = 0
                for (item in items) {
                    if (deleteSingleItem(item)) count++
                }
                if (count == 0 && items.isNotEmpty()) {
                    error("No selected items could be deleted (check folder write permissions)")
                }
                count
            }
        }

    override fun getShareUri(item: FileItem): Uri? {
        return when (item.sourceType) {
            FileSourceType.LOCAL_APP -> {
                runCatching {
                    val file = File(item.path)
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }.getOrNull()
            }
            FileSourceType.SAF_TREE, FileSourceType.MEDIA_STORE -> Uri.parse(item.uriString)
        }
    }

    private fun copySingleItem(item: FileItem, destination: BrowseLocation) {
        if (item.isDirectory) {
            val newDir = if (destination.isSafTree) {
                val destDoc = DocumentFile.fromTreeUri(context, Uri.parse(destination.uriString))
                    ?: error("Destination unavailable")
                val created = destDoc.createDirectory(item.name) ?: error("Could not create ${item.name}")
                BrowseLocation(
                    id = created.uri.toString(),
                    title = item.name,
                    uriString = created.uri.toString(),
                    path = "${destination.path}/${item.name}",
                    isSafTree = true
                )
            } else {
                val created = File(destination.path, item.name).apply { mkdirs() }
                BrowseLocation(
                    id = created.absolutePath,
                    title = item.name,
                    uriString = Uri.fromFile(created).toString(),
                    path = created.absolutePath,
                    isSafTree = false
                )
            }
            val children = if (item.sourceType == FileSourceType.SAF_TREE) {
                DocumentFile.fromTreeUri(context, Uri.parse(item.uriString))
                    ?.listFiles()
                    ?.mapNotNull { documentFileToItem(it, "${item.path}/${it.name}") }
                    ?: emptyList()
            } else {
                File(item.path).listFiles()?.map { fileToItem(it) } ?: emptyList()
            }
            children.forEach { copySingleItem(it, newDir) }
            return
        }

        openInputStream(item)?.use { input ->
            openOutputStream(destination, item.name, item.mimeType)?.use { output ->
                input.copyTo(output, bufferSize = 32 * 1024)
            } ?: error("Cannot open destination for ${item.name}")
        } ?: error("Cannot read source ${item.name}")
    }

    private fun deleteSingleItem(item: FileItem): Boolean {
        return when (item.sourceType) {
            FileSourceType.LOCAL_APP -> File(item.path).deleteRecursively()
            FileSourceType.SAF_TREE -> {
                val doc = DocumentFile.fromSingleUri(context, Uri.parse(item.uriString))
                    ?: DocumentFile.fromTreeUri(context, Uri.parse(item.uriString))
                doc?.delete() == true
            }
            FileSourceType.MEDIA_STORE -> {
                runCatching {
                    context.contentResolver.delete(Uri.parse(item.uriString), null, null) > 0
                }.getOrDefault(false)
            }
        }
    }

    private fun openInputStream(item: FileItem): InputStream? {
        return when (item.sourceType) {
            FileSourceType.LOCAL_APP -> File(item.path).inputStream()
            FileSourceType.SAF_TREE, FileSourceType.MEDIA_STORE ->
                context.contentResolver.openInputStream(Uri.parse(item.uriString))
        }
    }

    private fun openOutputStream(dest: BrowseLocation, fileName: String, mimeType: String): OutputStream? {
        return if (dest.isSafTree) {
            val dirDoc = DocumentFile.fromTreeUri(context, Uri.parse(dest.uriString)) ?: return null
            val targetDoc = dirDoc.createFile(mimeType, fileName) ?: return null
            context.contentResolver.openOutputStream(targetDoc.uri)
        } else {
            val target = uniqueFile(File(dest.path), fileName)
            target.outputStream()
        }
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    private fun computeHashForItem(item: FileItem): String? {
        return when (item.sourceType) {
            FileSourceType.LOCAL_APP -> FormatUtils.computeSha256(File(item.path))
            FileSourceType.SAF_TREE, FileSourceType.MEDIA_STORE ->
                FormatUtils.computeSha256(context.contentResolver, Uri.parse(item.uriString))
        }
    }

    private fun collectAllAccessibleFiles(): List<FileItem> {
        val collected = ArrayList<FileItem>()
        val seenUris = HashSet<String>()

        // 1. Persisted SAF trees (bounded depth 5 to keep scan responsive)
        permissionManager.getPersistedSafRoots().forEach { root ->
            DocumentFile.fromTreeUri(context, root.uri)?.let { doc ->
                walkDocumentTree(doc, root.displayName, depth = 0, maxDepth = 5, collected, seenUris)
            }
        }

        // 2. App-scoped directories
        val localRoots = buildList {
            context.getExternalFilesDirs(null).filterNotNull().forEach { add(it) }
            add(context.filesDir)
        }
        localRoots.forEach { root ->
            walkLocalDir(root, depth = 0, maxDepth = 5, collected, seenUris)
        }

        // 3. MediaStore Audio (if permission granted)
        if (permissionManager.hasAudioPermission()) {
            queryMediaStoreAudioFiles().forEach { item ->
                if (seenUris.add(item.uriString)) {
                    collected.add(item)
                }
            }
        }

        // 4. MediaStore Downloads (API 29+, app-visible downloads)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            queryMediaStoreDownloads().forEach { item ->
                if (seenUris.add(item.uriString)) {
                    collected.add(item)
                }
            }
        }

        return collected
    }

    private fun walkDocumentTree(
        doc: DocumentFile,
        currentPath: String,
        depth: Int,
        maxDepth: Int,
        out: MutableList<FileItem>,
        seen: MutableSet<String>
    ) {
        if (depth > maxDepth) return
        val children = runCatching { doc.listFiles() }.getOrDefault(emptyArray())
        for (child in children) {
            val name = child.name ?: continue
            val childPath = "$currentPath/$name"
            val item = documentFileToItem(child, childPath) ?: continue
            if (seen.add(item.uriString)) {
                out.add(item)
            }
            if (child.isDirectory && depth < maxDepth) {
                walkDocumentTree(child, childPath, depth + 1, maxDepth, out, seen)
            }
        }
    }

    private fun walkLocalDir(
        dir: File,
        depth: Int,
        maxDepth: Int,
        out: MutableList<FileItem>,
        seen: MutableSet<String>
    ) {
        if (!dir.exists() || !dir.canRead() || depth > maxDepth) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            val item = fileToItem(child)
            if (seen.add(item.uriString)) {
                out.add(item)
            }
            if (child.isDirectory && depth < maxDepth) {
                walkLocalDir(child, depth + 1, maxDepth, out, seen)
            }
        }
    }

    private fun queryMediaStoreAudioFiles(): List<FileItem> {
        val list = ArrayList<FileItem>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.RELATIVE_PATH
        )
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
                val addCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val relCol = cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: "audio_$id"
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    val relPath = if (relCol >= 0) cursor.getString(relCol).orEmpty() else "Music/"
                    list.add(
                        FileItem(
                            id = "ms_audio_$id",
                            name = name,
                            uriString = uri.toString(),
                            path = "$relPath$name",
                            isDirectory = false,
                            sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L),
                            lastModifiedMs = cursor.getLong(modCol) * 1000L,
                            createdMs = cursor.getLong(addCol) * 1000L,
                            mimeType = cursor.getString(mimeCol) ?: FormatUtils.inferMimeType(name, "audio/mpeg"),
                            extension = FormatUtils.inferExtension(name),
                            sourceType = FileSourceType.MEDIA_STORE
                        )
                    )
                }
            }
        }
        return list
    }

    private fun queryMediaStoreDownloads(): List<FileItem> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        val list = ArrayList<FileItem>()
        val projection = arrayOf(
            MediaStore.Downloads._ID,
            MediaStore.Downloads.DISPLAY_NAME,
            MediaStore.Downloads.SIZE,
            MediaStore.Downloads.DATE_MODIFIED,
            MediaStore.Downloads.DATE_ADDED,
            MediaStore.Downloads.MIME_TYPE,
            MediaStore.Downloads.RELATIVE_PATH
        )
        runCatching {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Downloads.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DATE_MODIFIED)
                val addCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DATE_ADDED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.MIME_TYPE)
                val relCol = cursor.getColumnIndex(MediaStore.Downloads.RELATIVE_PATH)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: "download_$id"
                    val uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                    val relPath = if (relCol >= 0) cursor.getString(relCol).orEmpty() else "Download/"
                    list.add(
                        FileItem(
                            id = "ms_dl_$id",
                            name = name,
                            uriString = uri.toString(),
                            path = "$relPath$name",
                            isDirectory = false,
                            sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L),
                            lastModifiedMs = cursor.getLong(modCol) * 1000L,
                            createdMs = cursor.getLong(addCol) * 1000L,
                            mimeType = cursor.getString(mimeCol) ?: FormatUtils.inferMimeType(name),
                            extension = FormatUtils.inferExtension(name),
                            sourceType = FileSourceType.MEDIA_STORE
                        )
                    )
                }
            }
        }
        return list
    }

    private fun documentFileToItem(doc: DocumentFile, path: String): FileItem? {
        val name = doc.name ?: return null
        val isDir = doc.isDirectory
        val childrenCount = if (isDir) runCatching { doc.listFiles().size }.getOrDefault(0) else 0
        return FileItem(
            id = doc.uri.toString(),
            name = name,
            uriString = doc.uri.toString(),
            path = path,
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else doc.length().coerceAtLeast(0L),
            lastModifiedMs = doc.lastModified(),
            createdMs = doc.lastModified(),
            mimeType = doc.type ?: if (isDir) "vnd.android.document/directory" else FormatUtils.inferMimeType(name),
            extension = if (isDir) "" else FormatUtils.inferExtension(name),
            childCount = childrenCount,
            sourceType = FileSourceType.SAF_TREE
        )
    }

    private fun fileToItem(file: File): FileItem {
        val isDir = file.isDirectory
        val children = if (isDir) file.listFiles() else null
        val size = if (isDir) {
            children?.filter { !it.isDirectory }?.sumOf { it.length() } ?: 0L
        } else {
            file.length()
        }
        return FileItem(
            id = file.absolutePath,
            name = file.name,
            uriString = Uri.fromFile(file).toString(),
            path = file.absolutePath,
            isDirectory = isDir,
            sizeBytes = size,
            lastModifiedMs = file.lastModified(),
            createdMs = file.lastModified(),
            mimeType = if (isDir) "inode/directory" else FormatUtils.inferMimeType(file.name),
            extension = if (isDir) "" else FormatUtils.inferExtension(file.name),
            childCount = children?.size ?: 0,
            sourceType = FileSourceType.LOCAL_APP
        )
    }

    private fun filterByCategory(items: List<FileItem>, category: FileCategory): List<FileItem> {
        return items.filter { !it.isDirectory && matchesCategory(it, category) }
    }

    private fun matchesCategory(item: FileItem, category: FileCategory): Boolean {
        if (item.isDirectory) return false
        val ext = item.extension
        val mime = item.mimeType
        return when (category) {
            FileCategory.IMAGES -> mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "bmp")
            FileCategory.VIDEOS -> mime.startsWith("video/") || ext in setOf("mp4", "mkv", "mov", "webm", "avi", "3gp")
            FileCategory.AUDIO -> FormatUtils.isAudioFile(item.name, mime)
            FileCategory.DOCUMENTS -> mime.startsWith("text/") || ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "json", "xml")
            FileCategory.DOWNLOADS -> item.path.contains("Download", ignoreCase = true)
            FileCategory.APKS -> ext == "apk" || mime == "application/vnd.android.package-archive"
            FileCategory.ARCHIVES -> ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2")
            FileCategory.LARGE_FILES -> item.sizeBytes >= LARGE_FILE_THRESHOLD_BYTES
            FileCategory.RECENT_FILES -> (System.currentTimeMillis() - item.lastModifiedMs) <= RECENT_WINDOW_MS
        }
    }

    private fun sortItems(items: List<FileItem>, sortOption: FileSortOption): List<FileItem> {
        return items.sortedWith(
            compareByDescending<FileItem> { it.isDirectory }.then(
                when (sortOption) {
                    FileSortOption.NAME_ASC -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                    FileSortOption.NAME_DESC -> compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.name }
                    FileSortOption.DATE_DESC -> compareByDescending { it.lastModifiedMs }
                    FileSortOption.SIZE_DESC -> compareByDescending { it.sizeBytes }
                    FileSortOption.TYPE_ASC -> compareBy<FileItem> { it.extension }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                }
            )
        )
    }
}
