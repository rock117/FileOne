package com.example.fileone.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

@Entity(tableName = "analysis_category")
data class CategoryStatEntity(
    @PrimaryKey val category: String,
    val fileCount: Int,
    val totalBytes: Long,
)

@Entity(tableName = "analysis_large")
data class LargeFileEntity(
    @PrimaryKey val path: String,
    val name: String,
    val size: Long,
    val mimeType: String?,
    val lastModified: Long,
)

@Entity(tableName = "analysis_duplicate")
data class DuplicateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val groupId: Int,
    val path: String,
    val name: String,
    val size: Long,
    val hash: String,
)

@Entity(tableName = "analysis_meta")
data class AnalysisMetaEntity(
    @PrimaryKey val id: Int = 1,
    val completedAt: Long,
    val totalBytes: Long,
    val fileCount: Int,
)

@Dao
interface AnalysisDao {
    @Query("SELECT * FROM analysis_category ORDER BY totalBytes DESC")
    suspend fun categories(): List<CategoryStatEntity>

    @Query("SELECT * FROM analysis_large ORDER BY size DESC")
    suspend fun largeFiles(): List<LargeFileEntity>

    @Query("SELECT * FROM analysis_duplicate ORDER BY groupId, path")
    suspend fun duplicates(): List<DuplicateEntity>

    @Query("SELECT * FROM analysis_meta WHERE id = 1")
    suspend fun meta(): AnalysisMetaEntity?

    @Upsert
    suspend fun upsertCategories(items: List<CategoryStatEntity>)

    @Upsert
    suspend fun upsertLargeFiles(items: List<LargeFileEntity>)

    @Upsert
    suspend fun upsertDuplicates(items: List<DuplicateEntity>)

    @Upsert
    suspend fun upsertMeta(meta: AnalysisMetaEntity)

    @Query("DELETE FROM analysis_category")
    suspend fun clearCategories()

    @Query("DELETE FROM analysis_large")
    suspend fun clearLargeFiles()

    @Query("DELETE FROM analysis_duplicate")
    suspend fun clearDuplicates()

    @Transaction
    suspend fun replaceAll(
        categories: List<CategoryStatEntity>,
        largeFiles: List<LargeFileEntity>,
        duplicates: List<DuplicateEntity>,
        meta: AnalysisMetaEntity,
    ) {
        clearCategories()
        clearLargeFiles()
        clearDuplicates()
        upsertCategories(categories)
        upsertLargeFiles(largeFiles)
        upsertDuplicates(duplicates)
        upsertMeta(meta)
    }

    @Transaction
    suspend fun clearAll() {
        clearCategories()
        clearLargeFiles()
        clearDuplicates()
    }
}
