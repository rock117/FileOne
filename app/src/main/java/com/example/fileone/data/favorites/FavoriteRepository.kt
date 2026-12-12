package com.example.fileone.data.favorites

import com.example.fileone.data.IoDispatcher
import com.example.fileone.data.db.FavoriteDao
import com.example.fileone.data.db.FavoriteEntity
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

data class FavoriteItem(
    val path: String,
    val alias: String?,
    val sortIndex: Int,
    val exists: Boolean,
) {
    val displayName: String get() = alias?.takeIf { it.isNotBlank() } ?: path.substringAfterLast('/')
    val parentPath: String get() = path.substringBeforeLast('/', "")
}

@Singleton
class FavoriteRepository @Inject constructor(
    private val dao: FavoriteDao,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    suspend fun list(): List<FavoriteItem> = withContext(io) {
        dao.all().map { entity ->
            FavoriteItem(
                path = entity.path,
                alias = entity.alias,
                sortIndex = entity.sortIndex,
                exists = File(entity.path).let { it.exists() && it.isDirectory },
            )
        }
    }

    suspend fun isFavorite(path: String): Boolean = withContext(io) { dao.get(path) != null }

    suspend fun add(path: String): Boolean = withContext(io) {
        if (dao.get(path) != null) return@withContext false
        dao.upsert(
            FavoriteEntity(
                path = path,
                alias = null,
                sortIndex = dao.maxSortIndex() + 1,
                createdAt = System.currentTimeMillis(),
            ),
        )
        true
    }

    suspend fun remove(path: String) = withContext(io) { dao.delete(path) }

    suspend fun rename(path: String, alias: String?) = withContext(io) {
        dao.updateAlias(path, alias?.trim()?.takeIf { it.isNotEmpty() })
    }

    /** 按给定顺序重排，索引从 0 递增。 */
    suspend fun reorder(orderedPaths: List<String>) = withContext(io) {
        orderedPaths.forEachIndexed { index, path -> dao.updateSortIndex(path, index) }
    }

    suspend fun move(from: Int, to: Int): List<FavoriteItem> {
        val current = list().toMutableList()
        if (from !in current.indices || to !in current.indices) return current
        val item = current.removeAt(from)
        current.add(to, item)
        reorder(current.map { it.path })
        return list()
    }
}
