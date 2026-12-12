package com.example.fileone.data.dashboard

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.MediaStore
import com.example.fileone.data.IoDispatcher
import com.example.fileone.domain.model.FileCategory
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.model.FileSourceKind
import com.example.fileone.domain.model.categoryOf
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

data class StorageSummary(val totalBytes: Long, val freeBytes: Long) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0)
}

/**
 * 首页数据来源：最近文件与分类聚合都走 MediaStore（有索引、按修改时间倒序快），
 * 存储用量走 StatFs。内容变化通过 ContentObserver 通知刷新，避免轮询。
 */
@Singleton
class DashboardRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    fun storageSummary(rootPath: String): StorageSummary = runCatching {
        val stat = StatFs(rootPath)
        StorageSummary(
            totalBytes = stat.blockCountLong * stat.blockSizeLong,
            freeBytes = stat.availableBlocksLong * stat.blockSizeLong,
        )
    }.getOrDefault(StorageSummary(0, 0))

    suspend fun recentFiles(rootPath: String, limit: Int = 20): List<FileItem> =
        queryFiles(rootPath, limit = limit)

    suspend fun categoryFiles(
        category: FileCategory,
        rootPath: String,
        limit: Int = 200,
    ): List<FileItem> = withContext(io) {
        val all = queryFiles(rootPath, limit = SCAN_LIMIT)
        all.filter { !it.isDirectory && categoryOf(it) == category }.take(limit)
    }

    /** 监听媒体库变化，供首页在后台新增/删除文件后自动刷新。 */
    fun observeChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                trySend(Unit)
            }
        }
        val registered = runCatching {
            context.contentResolver.registerContentObserver(
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
                true,
                observer,
            )
        }.isSuccess

        awaitClose {
            if (registered) {
                runCatching { context.contentResolver.unregisterContentObserver(observer) }
            }
        }
    }

    private suspend fun queryFiles(rootPath: String, limit: Int): List<FileItem> = withContext(io) {
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.RELATIVE_PATH,
        )
        val items = mutableListOf<FileItem>()

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val pathIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)

                while (cursor.moveToNext() && items.size < limit) {
                    val name = cursor.getString(nameIndex) ?: continue
                    val mime = cursor.getString(mimeIndex)
                    val size = cursor.getLong(sizeIndex)
                    // MediaStore 会返回部分目录占位行（无 MIME、0 字节），跳过它们
                    if (mime == null && size == 0L) continue
                    val relative = cursor.getString(pathIndex).orEmpty()
                    items += FileItem(
                        name = name,
                        path = "${rootPath.trimEnd('/')}/${relative.trim('/')}/$name".replace("//", "/"),
                        uri = ContentUris.withAppendedId(collection, cursor.getLong(idIndex)).toString(),
                        isDirectory = false,
                        size = size,
                        lastModified = cursor.getLong(dateIndex) * 1000L,
                        mimeType = mime,
                        source = FileSourceKind.MEDIA_STORE,
                    )
                }
            }
        }

        items
    }

    private companion object {
        const val SCAN_LIMIT = 3000
    }
}
