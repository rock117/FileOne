package com.example.fileone.data.trash

import android.content.Context
import android.os.Environment
import com.example.fileone.data.IoDispatcher
import com.example.fileone.data.db.TrashDao
import com.example.fileone.data.db.TrashEntity
import com.example.fileone.domain.model.FileItem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * 回收站：删除项按原卷移入 `.fileone_trash`（同卷 rename，O(1)），
 * 元数据落 Room 以便恢复与过期清理。
 */
@Singleton
class TrashRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: TrashDao,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    fun trashDir(): File = File(Environment.getExternalStorageDirectory(), TRASH_DIR_NAME)

    suspend fun moveToTrash(items: List<FileItem>): Int = moveToTrashReturning(items).size

    /** 返回本次实际移入回收站的条目，供撤销使用。 */
    suspend fun moveToTrashReturning(items: List<FileItem>): List<TrashEntity> = withContext(io) {
        val moved = mutableListOf<TrashEntity>()
        val dir = trashDir().apply { mkdirs() }
        for (item in items) {
            val source = File(item.path)
            if (!source.exists()) continue
            val target = uniqueTarget(dir, "${System.currentTimeMillis()}_${source.name}")
            val ok = if (source.renameTo(target)) {
                true
            } else {
                runCatching {
                    source.copyRecursively(target, overwrite = true)
                    source.deleteRecursively()
                }.isSuccess
            }
            if (!ok) continue

            val entity = TrashEntity(
                originalPath = item.path,
                trashPath = target.absolutePath,
                name = source.name,
                size = if (item.isDirectory) 0L else item.size,
                isDirectory = item.isDirectory,
                mimeType = item.mimeType,
                deletedAt = System.currentTimeMillis(),
            )
            dao.insert(entity)
            moved += entity
        }
        moved
    }

    /** 读取回收站并顺带清理实际文件已消失的孤儿元数据。 */
    suspend fun list(): List<TrashEntity> = withContext(io) {
        dao.all().filter { entity ->
            val exists = File(entity.trashPath).exists()
            if (!exists) dao.deleteById(entity.id)
            exists
        }
    }

    suspend fun restore(entity: TrashEntity): Result<String> = withContext(io) {
        val source = File(entity.trashPath)
        if (!source.exists()) {
            dao.deleteById(entity.id)
            return@withContext Result.failure(IllegalStateException("回收站中已不存在该文件"))
        }
        val original = File(entity.originalPath)
        val parent = original.parentFile
        if (parent == null || !parent.exists() || !parent.canWrite()) {
            return@withContext Result.failure(IllegalStateException("原目录不可用"))
        }
        val target = if (original.exists()) uniqueTarget(parent, original.name) else original
        val ok = if (source.renameTo(target)) {
            true
        } else {
            runCatching {
                source.copyRecursively(target, overwrite = true)
                source.deleteRecursively()
            }.isSuccess
        }
        if (!ok) return@withContext Result.failure(IllegalStateException("恢复失败"))
        dao.deleteById(entity.id)
        Result.success(target.absolutePath)
    }

    suspend fun purge(entity: TrashEntity): Boolean = withContext(io) {
        val file = File(entity.trashPath)
        val deleted = !file.exists() || file.deleteRecursively()
        if (deleted) dao.deleteById(entity.id)
        deleted
    }

    suspend fun empty(): Int = withContext(io) {
        val entries = dao.all()
        var removed = 0
        for (entry in entries) {
            val file = File(entry.trashPath)
            if (!file.exists() || file.deleteRecursively()) {
                dao.deleteById(entry.id)
                removed++
            }
        }
        removed
    }

    suspend fun cleanupExpired(retentionDays: Int): Int = withContext(io) {
        if (retentionDays <= 0) return@withContext 0
        val threshold = System.currentTimeMillis() - retentionDays * DAY_MILLIS
        var removed = 0
        for (entry in dao.olderThan(threshold)) {
            val file = File(entry.trashPath)
            if (!file.exists() || file.deleteRecursively()) {
                dao.deleteById(entry.id)
                removed++
            }
        }
        removed
    }

    suspend fun totalBytes(): Long = withContext(io) {
        dao.all().sumOf { entry ->
            val file = File(entry.trashPath)
            when {
                !file.exists() -> 0L
                file.isDirectory -> file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                else -> file.length()
            }
        }
    }

    suspend fun count(): Int = withContext(io) { dao.count() }

    private fun uniqueTarget(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var index = 1
        while (candidate.exists()) {
            val suffix = if (ext.isEmpty()) "$base ($index)" else "$base ($index).$ext"
            candidate = File(dir, suffix)
            index++
        }
        return candidate
    }

    private companion object {
        const val TRASH_DIR_NAME = ".fileone_trash"
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}
