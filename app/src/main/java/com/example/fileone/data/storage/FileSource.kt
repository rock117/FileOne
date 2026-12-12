package com.example.fileone.data.storage

import android.webkit.MimeTypeMap
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.model.FileSourceKind

/** 统一的目录读取契约，UI 层只依赖它，不感知底层是 File / MediaStore / SAF。 */
interface FileSource {
    val kind: FileSourceKind
    suspend fun list(dirPath: String, includeHidden: Boolean): List<FileItem>
}

class StorageAccessException(
    message: String,
    val reason: Reason,
    cause: Throwable? = null,
) : Exception(message, cause) {
    enum class Reason { NOT_FOUND, PERMISSION_DENIED, RESTRICTED_PATH, IO_ERROR }
}

internal fun mimeTypeOf(name: String): String? {
    val ext = name.substringAfterLast('.', "").lowercase()
    if (ext.isEmpty()) return null
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
}
