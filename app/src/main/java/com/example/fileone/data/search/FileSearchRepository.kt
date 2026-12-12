package com.example.fileone.data.search

import com.example.fileone.data.IoDispatcher
import com.example.fileone.data.db.SearchHistoryDao
import com.example.fileone.data.db.SearchHistoryEntity
import com.example.fileone.data.storage.AccessLevel
import com.example.fileone.domain.model.FileCategory
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.model.FileSourceKind
import com.example.fileone.domain.model.PinyinIndex
import com.example.fileone.domain.model.categoryOf
import com.example.fileone.domain.repository.StorageRepository
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

@Singleton
class FileSearchRepository @Inject constructor(
    private val storageRepository: StorageRepository,
    private val historyDao: SearchHistoryDao,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    /**
     * 递归搜索文件名，匹配优先级：原名包含 → 全拼包含 → 首字母包含。
     * 结果按优先级排序，同一项不会重复出现。
     */
    suspend fun search(
        query: String,
        rootPath: String,
        categories: Set<FileCategory>,
        includeHidden: Boolean = false,
        limit: Int = MAX_RESULTS,
        isCancelled: () -> Boolean = { false },
    ): Result<List<FileItem>> = withContext(io) {
        val keyword = query.trim().lowercase()
        if (keyword.isEmpty()) return@withContext Result.success(emptyList())

        if (storageRepository.accessLevel() != AccessLevel.FULL) {
            return@withContext Result.failure(
                IllegalStateException("搜索需要「所有文件访问」权限"),
            )
        }

        val root = File(rootPath)
        if (!root.exists() || !root.canRead()) {
            return@withContext Result.failure(IllegalStateException("无法读取该目录"))
        }

        runCatching {
            val matched = mutableListOf<Pair<Int, FileItem>>()
            val walk = root.walkTopDown().onEnter { dir ->
                dir == root || (!dir.name.startsWith(".") || includeHidden) && dir.name != TRASH_DIR
            }

            for (file in walk) {
                if (isCancelled() || matched.size >= limit) break
                if (file == root) continue
                if (!includeHidden && file.name.startsWith(".")) continue

                val item = file.toFileItem()
                val isDirectory = item.isDirectory
                if (isDirectory) {
                    // 类型过滤生效时不返回目录，避免与"只看图片"的语义冲突
                    if (categories.isNotEmpty()) continue
                } else if (categories.isNotEmpty() && categoryOf(item) !in categories) {
                    continue
                }

                val priority = matchPriority(file.name, keyword) ?: continue
                matched += priority to item
            }

            matched
                .sortedWith(compareBy({ it.first }, { it.second.name.lowercase() }))
                .map { it.second }
        }
    }

    suspend fun history(limit: Int = HISTORY_LIMIT): List<String> = withContext(io) {
        historyDao.recent(limit)
    }

    suspend fun recordHistory(keyword: String) = withContext(io) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return@withContext
        historyDao.upsert(SearchHistoryEntity(trimmed, System.currentTimeMillis()))
        historyDao.trimTo(HISTORY_LIMIT)
    }

    suspend fun deleteHistory(keyword: String) = withContext(io) {
        historyDao.delete(keyword)
    }

    suspend fun clearHistory() = withContext(io) {
        historyDao.clear()
    }

    private fun matchPriority(name: String, keyword: String): Int? {
        if (name.lowercase().contains(keyword)) return PRIORITY_NAME
        val forms = PinyinIndex.forms(name)
        if (forms.full.contains(keyword)) return PRIORITY_FULL_PINYIN
        if (forms.initials.contains(keyword)) return PRIORITY_INITIALS
        return null
    }

    private fun File.toFileItem() = FileItem(
        name = name,
        path = absolutePath,
        isDirectory = isDirectory,
        size = if (isDirectory) 0L else length(),
        lastModified = lastModified(),
        mimeType = if (isDirectory) null else mimeOf(name),
        isHidden = name.startsWith("."),
        source = FileSourceKind.FILE,
    )

    private fun mimeOf(name: String): String? {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext.isEmpty()) return null
        return android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
    }

    private companion object {
        const val MAX_RESULTS = 1000
        const val HISTORY_LIMIT = 10
        const val TRASH_DIR = ".fileone_trash"

        const val PRIORITY_NAME = 0
        const val PRIORITY_FULL_PINYIN = 1
        const val PRIORITY_INITIALS = 2
    }
}
