package com.example.fileone.data.ops

import com.example.fileone.data.IoDispatcher
import com.example.fileone.data.trash.TrashRepository
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.model.NameError
import com.example.fileone.domain.model.validateName
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

enum class ConflictPolicy { OVERWRITE, KEEP_BOTH, SKIP }

data class OpOutcome(
    val succeeded: Int = 0,
    val failed: Int = 0,
    val failures: List<String> = emptyList(),
) {
    val total: Int get() = succeeded + failed
}

@Singleton
class FileOperationRepository @Inject constructor(
    private val trash: TrashRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    fun validateName(rawName: String, siblingNames: Collection<String>): NameError? =
        com.example.fileone.domain.model.validateName(rawName, siblingNames)

    fun siblingNames(parentPath: String): Set<String> =
        File(parentPath).list()?.toSet().orEmpty()

    suspend fun createFolder(parentPath: String, name: String): Result<String> = withContext(io) {
        val target = File(parentPath, name.trim())
        when {
            target.exists() -> Result.failure(IllegalStateException("名称已存在"))
            !target.mkdirs() -> Result.failure(IllegalStateException("创建失败，可能无写入权限"))
            else -> Result.success(target.absolutePath)
        }
    }

    suspend fun rename(path: String, newName: String): Result<String> = withContext(io) {
        val source = File(path)
        if (!source.exists()) return@withContext Result.failure(IllegalStateException("文件不存在"))
        val target = File(source.parentFile, newName.trim())
        if (target.exists()) return@withContext Result.failure(IllegalStateException("名称已存在"))

        val moved = source.renameTo(target) || runCatching {
            source.copyRecursively(target, overwrite = false) && source.deleteRecursively()
        }.getOrDefault(false)

        if (moved) Result.success(target.absolutePath)
        else Result.failure(IllegalStateException("重命名失败"))
    }

    fun hasConflict(items: List<FileItem>, targetDir: String): Boolean {
        val dir = File(targetDir)
        return items.any { File(dir, it.name).exists() }
    }

    suspend fun copy(
        items: List<FileItem>,
        targetDir: String,
        policy: ConflictPolicy,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
        isCancelled: () -> Boolean = { false },
    ): OpOutcome = withContext(io) {
        val dir = File(targetDir)
        if (!dir.isDirectory || !dir.canWrite()) {
            return@withContext OpOutcome(failed = items.size, failures = listOf("目标目录不可写"))
        }
        var ok = 0
        val failures = mutableListOf<String>()
        for ((index, item) in items.withIndex()) {
            if (isCancelled()) break
            val source = File(item.path)
            if (!source.exists()) {
                failures += "${item.name}：源文件不存在"
                onProgress?.invoke(index + 1, items.size)
                continue
            }
            val copied = runCatching { copyInto(source, dir, policy) }.getOrNull()
            if (copied != null) ok++ else if (policy != ConflictPolicy.SKIP) failures += "${item.name}：复制失败"
            onProgress?.invoke(index + 1, items.size)
        }
        OpOutcome(succeeded = ok, failed = items.size - ok, failures = failures)
    }

    suspend fun move(
        items: List<FileItem>,
        targetDir: String,
        policy: ConflictPolicy,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
        isCancelled: () -> Boolean = { false },
    ): OpOutcome = withContext(io) {
        val dir = File(targetDir)
        if (!dir.isDirectory || !dir.canWrite()) {
            return@withContext OpOutcome(failed = items.size, failures = listOf("目标目录不可写"))
        }
        var ok = 0
        val failures = mutableListOf<String>()
        for ((index, item) in items.withIndex()) {
            if (isCancelled()) break
            val source = File(item.path)
            if (!source.exists()) {
                failures += "${item.name}：源文件不存在"
                onProgress?.invoke(index + 1, items.size)
                continue
            }
            val moved = runCatching { moveInto(source, dir, policy) }.getOrDefault(false)
            if (moved) ok++ else failures += "${item.name}：移动失败"
            onProgress?.invoke(index + 1, items.size)
        }
        OpOutcome(succeeded = ok, failed = items.size - ok, failures = failures)
    }

    suspend fun deleteToTrash(items: List<FileItem>): OpOutcome = withContext(io) {
        val moved = trash.moveToTrash(items)
        OpOutcome(succeeded = moved, failed = items.size - moved)
    }

    suspend fun deletePermanently(
        items: List<FileItem>,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
        isCancelled: () -> Boolean = { false },
    ): OpOutcome = withContext(io) {
        var ok = 0
        val failures = mutableListOf<String>()
        for ((index, item) in items.withIndex()) {
            if (isCancelled()) break
            val file = File(item.path)
            val deleted = !file.exists() || runCatching { file.deleteRecursively() }.getOrDefault(false)
            if (deleted) ok++ else failures += "${item.name}：删除失败"
            onProgress?.invoke(index + 1, items.size)
        }
        OpOutcome(succeeded = ok, failed = items.size - ok, failures = failures)
    }

    suspend fun recursiveSize(path: String): Long = withContext(io) {
        val file = File(path)
        when {
            !file.exists() -> 0L
            file.isFile -> file.length()
            else -> file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
    }

    suspend fun countChildren(path: String): Int = withContext(io) {
        File(path).list()?.size ?: 0
    }

    private fun copyInto(source: File, targetDir: File, policy: ConflictPolicy): File? {
        var dest = File(targetDir, source.name)
        if (dest.exists()) {
            when (policy) {
                ConflictPolicy.SKIP -> return null
                ConflictPolicy.OVERWRITE -> dest.deleteRecursively()
                ConflictPolicy.KEEP_BOTH -> dest = uniqueTarget(targetDir, source.name)
            }
        }
        return if (source.isDirectory) {
            if (source.copyRecursively(dest, overwrite = true)) dest else null
        } else {
            runCatching { source.copyTo(dest, overwrite = true) }.getOrNull()
        }
    }

    private fun moveInto(source: File, targetDir: File, policy: ConflictPolicy): Boolean {
        var dest = File(targetDir, source.name)
        if (dest.exists()) {
            when (policy) {
                ConflictPolicy.SKIP -> return false
                ConflictPolicy.OVERWRITE -> dest.deleteRecursively()
                ConflictPolicy.KEEP_BOTH -> dest = uniqueTarget(targetDir, source.name)
            }
        }
        if (source.renameTo(dest)) return true
        return runCatching {
            if (source.isDirectory) source.copyRecursively(dest, overwrite = true) else source.copyTo(dest, overwrite = true)
            source.deleteRecursively()
        }.getOrDefault(false)
    }

    private fun uniqueTarget(dir: File, name: String): File {
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var index = 1
        var candidate = File(dir, name)
        while (candidate.exists()) {
            val suffix = if (ext.isEmpty()) "$base ($index)" else "$base ($index).$ext"
            candidate = File(dir, suffix)
            index++
        }
        return candidate
    }
}
