package com.example.fileone.domain.repository

import android.net.Uri
import android.os.Environment
import com.example.fileone.data.storage.AccessLevel
import com.example.fileone.data.storage.FileSourceRouter
import com.example.fileone.data.storage.SafGrantStore
import com.example.fileone.data.storage.StorageAccessException
import com.example.fileone.data.storage.StoragePermissionState
import com.example.fileone.data.storage.StorageVolumeItem
import com.example.fileone.data.storage.StorageVolumesProvider
import com.example.fileone.domain.model.FileItem
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StorageRepository @Inject constructor(
    private val router: FileSourceRouter,
    private val volumesProvider: StorageVolumesProvider,
    private val permissionState: StoragePermissionState,
    private val grants: SafGrantStore,
) {

    fun accessLevel(): AccessLevel = permissionState.level()

    fun volumes(): List<StorageVolumeItem> = volumesProvider.volumes()

    fun defaultRoot(): String = Environment.getExternalStorageDirectory().absolutePath

    fun isRestrictedPath(path: String): Boolean = router.isRestrictedPath(path)

    suspend fun list(path: String, includeHidden: Boolean = false): Result<List<FileItem>> =
        runCatching { router.list(path, includeHidden) }

    suspend fun grantSaf(path: String, treeUri: Uri) = grants.save(path, treeUri)

    suspend fun hasSafGrant(path: String): Boolean = grants.uriFor(path) != null

    /** 把异常翻译成可直接展示的文案，避免 UI 层重复判断。 */
    fun messageFor(error: Throwable): String = when (error) {
        is StorageAccessException -> error.message ?: "无法访问该目录"
        else -> error.message ?: "读取失败"
    }
}
