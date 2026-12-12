package com.example.fileone.data.analysis

import com.example.fileone.data.IoDispatcher
import com.example.fileone.data.db.AnalysisDao
import com.example.fileone.data.db.AnalysisMetaEntity
import com.example.fileone.data.db.CategoryStatEntity
import com.example.fileone.data.db.DuplicateEntity
import com.example.fileone.data.db.LargeFileEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

data class AnalysisSnapshot(
    val categories: List<CategoryStatEntity>,
    val largeFiles: List<LargeFileEntity>,
    val duplicates: List<DuplicateEntity>,
    val completedAt: Long,
    val totalBytes: Long,
    val fileCount: Int,
) {
    val hasResult: Boolean get() = completedAt > 0
    val duplicateGroups: Int get() = duplicates.map { it.groupId }.distinct().size
    val reclaimableBytes: Long
        get() = duplicates
            .groupBy { it.groupId }
            .values
            .sumOf { group -> group.first().size * (group.size - 1) }
}

@Singleton
class StorageAnalysisRepository @Inject constructor(
    private val dao: AnalysisDao,
    private val analyzer: StorageAnalyzer,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    suspend fun snapshot(): AnalysisSnapshot = withContext(io) {
        val meta = dao.meta()
        AnalysisSnapshot(
            categories = dao.categories(),
            largeFiles = dao.largeFiles(),
            duplicates = dao.duplicates(),
            completedAt = meta?.completedAt ?: 0L,
            totalBytes = meta?.totalBytes ?: 0L,
            fileCount = meta?.fileCount ?: 0,
        )
    }

    suspend fun runAnalysis(rootPath: String, isCancelled: () -> Boolean = { false }): AnalysisResult =
        analyzer.analyze(rootPath, isCancelled)

    suspend fun persist(result: AnalysisResult) = withContext(io) {
        dao.replaceAll(
            categories = result.categories.map {
                CategoryStatEntity(it.category.name, it.fileCount, it.totalBytes)
            },
            largeFiles = result.largeFiles.map {
                LargeFileEntity(
                    path = it.path,
                    name = it.name,
                    size = it.size,
                    mimeType = it.mimeType,
                    lastModified = it.lastModified,
                )
            },
            duplicates = result.duplicateGroups.flatMap { group ->
                group.files.map { file ->
                    DuplicateEntity(
                        groupId = group.groupId,
                        path = file.path,
                        name = file.name,
                        size = file.size,
                        hash = "",
                    )
                }
            },
            meta = AnalysisMetaEntity(
                completedAt = System.currentTimeMillis(),
                totalBytes = result.totalBytes,
                fileCount = result.fileCount,
            ),
        )
    }

    suspend fun clear() = withContext(io) { dao.clearAll() }
}
