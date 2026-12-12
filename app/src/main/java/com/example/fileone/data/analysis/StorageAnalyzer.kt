package com.example.fileone.data.analysis

import android.webkit.MimeTypeMap
import com.example.fileone.data.IoDispatcher
import com.example.fileone.domain.model.FileCategory
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.model.categoryOf
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

data class CategoryStat(
    val category: FileCategory,
    val fileCount: Int,
    val totalBytes: Long,
)

data class DuplicateGroup(
    val groupId: Int,
    val size: Long,
    val files: List<FileItem>,
)

data class AnalysisResult(
    val categories: List<CategoryStat>,
    val largeFiles: List<FileItem>,
    val duplicateGroups: List<DuplicateGroup>,
    val totalBytes: Long,
    val fileCount: Int,
)

/**
 * 单次遍历同时算出三件事：分类统计、Top-N 大文件、重复文件。
 * 重复检测先用大小分组，只对同尺寸且超过阈值的文件算哈希，避免全量哈希。
 */
@Singleton
class StorageAnalyzer @Inject constructor(
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    suspend fun analyze(
        rootPath: String,
        isCancelled: () -> Boolean = { false },
    ): AnalysisResult = withContext(io) {
        val root = File(rootPath)
        require(root.exists() && root.canRead()) { "无法读取存储目录" }

        val counters = mutableMapOf<FileCategory, Pair<Int, Long>>()
        val largeFiles = mutableListOf<FileItem>()
        val sizeBuckets = mutableMapOf<Long, MutableList<File>>()
        var totalBytes = 0L
        var fileCount = 0

        val walk = root.walkTopDown().onEnter { dir ->
            dir == root || dir.name != TRASH_DIR
        }

        for (file in walk) {
            if (isCancelled() || fileCount >= MAX_FILES) break
            if (!file.isFile) continue

            val size = file.length()
            val item = file.toFileItem(size)
            totalBytes += size
            fileCount++

            val category = categoryOf(item)
            val current = counters[category] ?: (0 to 0L)
            counters[category] = (current.first + 1) to (current.second + size)

            if (size >= LARGE_FILE_BYTES) {
                largeFiles += item
            }
            if (size >= DUPLICATE_MIN_BYTES) {
                sizeBuckets.getOrPut(size) { mutableListOf() } += file
            }
        }

        val topLarge = largeFiles.sortedByDescending { it.size }.take(TOP_N)

        val duplicateGroups = mutableListOf<DuplicateGroup>()
        var groupId = 0
        for ((size, files) in sizeBuckets) {
            if (files.size < 2) continue
            val byHash = mutableMapOf<String, MutableList<File>>()
            for (file in files) {
                if (isCancelled()) break
                val hash = hashOf(file) ?: continue
                byHash.getOrPut(hash) { mutableListOf() } += file
            }
            for ((_, same) in byHash) {
                if (same.size < 2) continue
                duplicateGroups += DuplicateGroup(
                    groupId = groupId++,
                    size = size,
                    files = same.map { it.toFileItem(size) },
                )
            }
        }

        AnalysisResult(
            categories = counters.entries
                .map { CategoryStat(it.key, it.value.first, it.value.second) }
                .sortedByDescending { it.totalBytes },
            largeFiles = topLarge,
            duplicateGroups = duplicateGroups.sortedByDescending { it.size * (it.files.size - 1) },
            totalBytes = totalBytes,
            fileCount = fileCount,
        )
    }

    private fun hashOf(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    private fun File.toFileItem(size: Long) = FileItem(
        name = name,
        path = absolutePath,
        isDirectory = false,
        size = size,
        lastModified = lastModified(),
        mimeType = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()),
        isHidden = name.startsWith("."),
    )

    private companion object {
        const val TRASH_DIR = ".fileone_trash"
        const val MAX_FILES = 200_000
        const val TOP_N = 20
        const val LARGE_FILE_BYTES = 50L * 1024 * 1024
        const val DUPLICATE_MIN_BYTES = 1L * 1024 * 1024
    }
}
