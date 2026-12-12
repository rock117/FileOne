package com.example.fileone.domain.model

/** 存储访问方式，决定 FileItem 的能力与操作路径。 */
enum class FileSourceKind { FILE, MEDIA_STORE, SAF }

/** 统一文件项抽象，UI 层不感知底层是 File / MediaStore / SAF。 */
data class FileItem(
    val name: String,
    val path: String,
    val uri: String? = null,
    val isDirectory: Boolean,
    val size: Long = 0L,
    val lastModified: Long = 0L,
    val mimeType: String? = null,
    val isHidden: Boolean = false,
    val source: FileSourceKind = FileSourceKind.FILE,
) {
    val extension: String
        get() = name.substringAfterLast('.', "").lowercase()
}
