package com.example.fileone.data.open

import com.example.fileone.data.IoDispatcher
import com.example.fileone.data.db.OpenWithDao
import com.example.fileone.data.db.OpenWithEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

@Singleton
class OpenWithRepository @Inject constructor(
    private val dao: OpenWithDao,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    suspend fun get(mimeType: String): OpenWithEntity? = withContext(io) {
        dao.get(mimeType)
    }

    suspend fun remember(mimeType: String, packageName: String, className: String) = withContext(io) {
        dao.upsert(
            OpenWithEntity(
                mimeType = mimeType,
                packageName = packageName,
                className = className,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun all(): List<OpenWithEntity> = withContext(io) { dao.all() }

    suspend fun forget(mimeType: String) = withContext(io) { dao.delete(mimeType) }

    suspend fun clear() = withContext(io) { dao.clear() }
}
