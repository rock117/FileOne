package com.example.fileone.data.storage

import android.content.ContentUris
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.example.fileone.data.IoDispatcher
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.model.FileSourceKind
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * 受限模式（仅媒体权限）下的目录读取：通过 MediaStore 查询指定相对路径下的媒体文件。
 * MediaStore 不提供目录项，因此受限模式下目录浏览退化为"按路径查看媒体文件"。
 */
@Singleton
class MediaStoreFileSource @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : FileSource {

    override val kind = FileSourceKind.MEDIA_STORE

    override suspend fun list(dirPath: String, includeHidden: Boolean): List<FileItem> = withContext(io) {
        val relative = relativePathOf(dirPath) ?: return@withContext emptyList()
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE,
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} = ?"
        val items = mutableListOf<FileItem>()

        context.contentResolver.query(collection, projection, selection, arrayOf(relative), null)?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val modifiedIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val mimeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)

            while (cursor.moveToNext()) {
                val name = cursor.getString(nameIndex) ?: continue
                if (!includeHidden && name.startsWith(".")) continue
                items += FileItem(
                    name = name,
                    path = "$dirPath/$name",
                    uri = ContentUris.withAppendedId(collection, cursor.getLong(idIndex)).toString(),
                    isDirectory = false,
                    size = cursor.getLong(sizeIndex),
                    lastModified = cursor.getLong(modifiedIndex) * 1000L,
                    mimeType = cursor.getString(mimeIndex),
                    isHidden = name.startsWith("."),
                    source = FileSourceKind.MEDIA_STORE,
                )
            }
        }

        items.sortedBy { it.name.lowercase() }
    }

    /** MediaStore 的 RELATIVE_PATH 以 `/` 结尾；根目录无法用相对路径表达，返回 null 交由调用方提示。 */
    private fun relativePathOf(dirPath: String): String? {
        val root = Environment.getExternalStorageDirectory().absolutePath
        if (!dirPath.startsWith(root)) return null
        val relative = dirPath.removePrefix(root).trim('/')
        return if (relative.isEmpty()) null else "$relative/"
    }
}
