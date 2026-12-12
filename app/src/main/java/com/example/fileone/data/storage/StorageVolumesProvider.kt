package com.example.fileone.data.storage

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class StorageVolumeItem(
    val id: String,
    val label: String,
    val rootPath: String,
    val isRemovable: Boolean,
    val totalBytes: Long,
    val freeBytes: Long,
)

@Singleton
class StorageVolumesProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun volumes(): List<StorageVolumeItem> {
        val manager = context.getSystemService(StorageManager::class.java) ?: return emptyList()
        val primary = Environment.getExternalStorageDirectory()

        return manager.storageVolumes.mapNotNull { volume ->
            val root = volume.rootPath(primary) ?: return@mapNotNull null
            val stat = runCatching { android.os.StatFs(root.absolutePath) }.getOrNull()
            StorageVolumeItem(
                id = volume.uuid ?: "primary",
                label = volume.getDescription(context) ?: root.name,
                rootPath = root.absolutePath,
                isRemovable = volume.isRemovable,
                totalBytes = stat?.let { it.blockCountLong * it.blockSizeLong } ?: 0L,
                freeBytes = stat?.let { it.availableBlocksLong * it.blockSizeLong } ?: 0L,
            )
        }.sortedBy { it.isRemovable }
    }

    /**
     * StorageVolume.getDirectory() 仅 API 30+ 可用；API 29 只能确认主存储卷。
     * 非主存储卷在 29 上返回 null 由调用方跳过，避免给出不可用路径。
     */
    private fun StorageVolume.rootPath(primary: java.io.File): java.io.File? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return directory
        return if (isPrimary) primary else null
    }
}
