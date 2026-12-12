package com.example.fileone.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

/** 目录收藏：路径为主键，保证同一目录不会重复收藏。 */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val path: String,
    val alias: String?,
    val sortIndex: Int,
    val createdAt: Long,
)

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY sortIndex ASC, createdAt ASC")
    suspend fun all(): List<FavoriteEntity>

    @Query("SELECT * FROM favorites WHERE path = :path")
    suspend fun get(path: String): FavoriteEntity?

    @Upsert
    suspend fun upsert(entity: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE path = :path")
    suspend fun delete(path: String)

    @Query("UPDATE favorites SET alias = :alias WHERE path = :path")
    suspend fun updateAlias(path: String, alias: String?)

    @Query("UPDATE favorites SET sortIndex = :index WHERE path = :path")
    suspend fun updateSortIndex(path: String, index: Int)

    @Query("SELECT COALESCE(MAX(sortIndex), -1) FROM favorites")
    suspend fun maxSortIndex(): Int
}
