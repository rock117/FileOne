package com.example.fileone.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

/** 打开方式记忆：按 MIME 记录用户选定的应用。 */
@Entity(tableName = "open_with")
data class OpenWithEntity(
    @PrimaryKey val mimeType: String,
    val packageName: String,
    val className: String,
    val updatedAt: Long,
)

@Dao
interface OpenWithDao {
    @Query("SELECT * FROM open_with WHERE mimeType = :mimeType")
    suspend fun get(mimeType: String): OpenWithEntity?

    @Upsert
    suspend fun upsert(entity: OpenWithEntity)

    @Query("SELECT * FROM open_with ORDER BY mimeType")
    suspend fun all(): List<OpenWithEntity>

    @Query("DELETE FROM open_with WHERE mimeType = :mimeType")
    suspend fun delete(mimeType: String)

    @Query("DELETE FROM open_with")
    suspend fun clear()
}
