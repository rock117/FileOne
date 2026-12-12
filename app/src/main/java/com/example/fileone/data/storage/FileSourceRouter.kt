package com.example.fileone.data.storage

import com.example.fileone.domain.model.FileItem
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 按权限状态与路径特征把目录读取路由到具体 FileSource。
 * 路由优先级：受限目录（需 SAF）> 全量权限（File）> 媒体权限（MediaStore / SAF）。
 */
@Singleton
class FileSourceRouter @Inject constructor(
    private val permissions: StoragePermissionState,
    private val fileSource: FileFileSource,
    private val mediaSource: MediaStoreFileSource,
    private val safSource: SafFileSource,
    private val grants: SafGrantStore,
) {

    suspend fun list(dirPath: String, includeHidden: Boolean): List<FileItem> {
        if (isRestrictedPath(dirPath)) {
            return if (grants.uriFor(dirPath) != null) {
                safSource.list(dirPath, includeHidden)
            } else {
                throw StorageAccessException(
                    "系统限制访问该目录，需要单独授权",
                    StorageAccessException.Reason.RESTRICTED_PATH,
                )
            }
        }

        return when (permissions.level()) {
            AccessLevel.FULL -> fileSource.list(dirPath, includeHidden)

            AccessLevel.MEDIA -> if (grants.uriFor(dirPath) != null) {
                safSource.list(dirPath, includeHidden)
            } else {
                mediaSource.list(dirPath, includeHidden)
            }

            AccessLevel.NONE -> throw StorageAccessException(
                "未授予存储权限",
                StorageAccessException.Reason.PERMISSION_DENIED,
            )
        }
    }

    /** Android 11+ 起 Android/data 与 Android/obb 对普通应用完全不可见，只能走 SAF。 */
    fun isRestrictedPath(path: String): Boolean {
        val normalized = path.replace('\\', '/')
        return normalized.contains("/Android/data") || normalized.contains("/Android/obb")
    }
}
