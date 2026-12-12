package com.example.fileone.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

/** 搜索历史：关键字为主键，重复搜索只更新时间。 */
@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val keyword: String,
    val searchedAt: Long,
)

@Dao
interface SearchHistoryDao {
    @Upsert
    suspend fun upsert(entity: SearchHistoryEntity)

    @Query("SELECT keyword FROM search_history ORDER BY searchedAt DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<String>

    @Query(
        """
        DELETE FROM search_history
        WHERE keyword NOT IN (
            SELECT keyword FROM search_history ORDER BY searchedAt DESC LIMIT :keep
        )
        """,
    )
    suspend fun trimTo(keep: Int)

    @Query("DELETE FROM search_history WHERE keyword = :keyword")
    suspend fun delete(keyword: String)

    @Query("DELETE FROM search_history")
    suspend fun clear()
}
