package com.example.fileone.data.prefs

import com.example.fileone.data.IoDispatcher
import com.example.fileone.data.db.DirPrefDao
import com.example.fileone.data.db.DirPrefEntity
import com.example.fileone.domain.model.SortDirection
import com.example.fileone.domain.model.SortField
import com.example.fileone.domain.model.SortOrder
import com.example.fileone.domain.model.ViewMode
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** 目录级浏览偏好的读写，内存 LRU 降低频繁进出的查询开销。 */
@Singleton
class BrowserPrefsRepository @Inject constructor(
    private val dao: DirPrefDao,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    private val cache = object : LinkedHashMap<String, DirPrefEntity>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DirPrefEntity>): Boolean =
            size > CACHE_SIZE
    }

    suspend fun prefFor(path: String): DirPrefEntity? = withContext(io) {
        cache[path] ?: dao.get(path)?.also { cache[path] = it }
    }

    suspend fun save(path: String, sort: SortOrder, viewMode: ViewMode, scrollIndex: Int) = withContext(io) {
        val entity = DirPrefEntity(
            path = path,
            sortField = sort.field.name,
            sortDirection = sort.direction.name,
            viewMode = viewMode.name,
            scrollIndex = scrollIndex,
            updatedAt = System.currentTimeMillis(),
        )
        dao.upsert(entity)
        cache[path] = entity
    }

    suspend fun clearAll() = withContext(io) {
        dao.clear()
        cache.clear()
    }

    private companion object {
        const val CACHE_SIZE = 64
    }
}

internal fun DirPrefEntity.toSortOrder(): SortOrder = SortOrder(
    field = runCatching { SortField.valueOf(sortField) }.getOrDefault(SortField.NAME),
    direction = runCatching { SortDirection.valueOf(sortDirection) }.getOrDefault(SortDirection.ASC),
)

internal fun DirPrefEntity.toViewMode(): ViewMode =
    runCatching { ViewMode.valueOf(viewMode) }.getOrDefault(ViewMode.LIST)
