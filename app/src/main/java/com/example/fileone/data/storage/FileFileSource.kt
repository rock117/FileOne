package com.example.fileone.data.storage

import com.example.fileone.data.IoDispatcher
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.model.FileSourceKind
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** 直读文件系统，仅在拥有"所有文件访问"时使用（性能最好、支持递归）。 */
@Singleton
class FileFileSource @Inject constructor(
    @IoDispatcher private val io: CoroutineDispatcher,
) : FileSource {

    override val kind = FileSourceKind.FILE

    override suspend fun list(dirPath: String, includeHidden: Boolean): List<FileItem> = withContext(io) {
        val dir = File(dirPath)
        when {
            !dir.exists() -> throw StorageAccessException(
                "目录不存在：$dirPath",
                StorageAccessException.Reason.NOT_FOUND,
            )

            !dir.isDirectory -> throw StorageAccessException(
                "不是目录：$dirPath",
                StorageAccessException.Reason.IO_ERROR,
            )

            !dir.canRead() -> throw StorageAccessException(
                "无读取权限：$dirPath",
                StorageAccessException.Reason.PERMISSION_DENIED,
            )
        }

        dir.listFiles()
            ?.asSequence()
            ?.filter { it.name != TRASH_DIR_NAME }
            ?.filter { includeHidden || !it.name.startsWith(".") }
            ?.map { it.toFileItem() }
            ?.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
            ?.toList()
            ?: emptyList()
    }

    private fun File.toFileItem() = FileItem(
        name = name,
        path = absolutePath,
        isDirectory = isDirectory,
        size = if (isDirectory) 0L else length(),
        lastModified = lastModified(),
        mimeType = if (isDirectory) null else mimeTypeOf(name),
        isHidden = name.startsWith("."),
        source = FileSourceKind.FILE,
    )

    private companion object {
        /** 回收站目录即使在"显示隐藏文件"下也不出现在浏览列表。 */
        const val TRASH_DIR_NAME = ".fileone_trash"
    }
}
