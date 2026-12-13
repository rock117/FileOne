package com.example.fileone.data.received

import android.content.ContentUris
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.example.fileone.data.IoDispatcher
import com.example.fileone.domain.model.FileCategory
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.model.FileSourceKind
import com.example.fileone.domain.model.categoryOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** 来源推断结果：只做"来源"标注，不承诺"由谁发送"。 */
enum class ReceivedSource { WECHAT, QQ, BROWSER, CLOUD, OTHER }

data class ReceivedFile(
    val item: FileItem,
    val source: ReceivedSource,
)

@Singleton
class ReceivedFilesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    /**
     * 汇总"最近收到"的文件：媒体库下载集合 + 固定白名单目录。
     * 不读取 Android/data 私有目录（Android 11+ 系统禁止）。
     */
    suspend fun recent(limit: Int = MAX_ITEMS): List<ReceivedFile> = withContext(io) {
        val byPath = LinkedHashMap<String, ReceivedFile>()

        // 1) 媒体库下载集合：带 URI，能直接出缩略图
        queryDownloads(limit).forEach { file ->
            byPath[file.path] = ReceivedFile(file, inferSource(file.path, file.name))
        }

        // 2) 白名单目录扫描，补充未被媒体库索引的文档与压缩包
        whitelistDirs().forEach { dir ->
            scanDirectory(dir, byPath)
        }

        byPath.values
            .sortedByDescending { it.item.lastModified }
            .take(limit)
    }

    fun hasAnyReadableSource(): Boolean = whitelistDirs().any { it.isDirectory && it.canRead() }

    private fun whitelistDirs(): List<File> {
        val root = Environment.getExternalStorageDirectory()
        val dirs = mutableListOf(
            File(root, "Download"),
            File(root, "Documents"),
            File(root, "tencent"),
            File(root, "QQfile_recv"),
        )
        // Android/media 是允许跨应用读取的媒体区，按包名逐个收录
        File(root, "Android/media").listFiles()
            ?.filter { it.isDirectory }
            ?.forEach { dirs += it }
        return dirs
    }

    private fun scanDirectory(dir: File, into: MutableMap<String, ReceivedFile>) {
        if (!dir.isDirectory || !dir.canRead()) return
        dir.walkTopDown()
            .maxDepth(SCAN_DEPTH)
            .onEnter { it == dir || it.name != ".fileone_trash" }
            .take(SCAN_LIMIT)
            .forEach { file ->
                if (!file.isFile) return@forEach
                if (file.name.startsWith(".")) return@forEach
                if (file.length() == 0L) return@forEach
                if (isNoise(file.name)) return@forEach
                val item = file.toItem()
                into.putIfAbsent(item.path, ReceivedFile(item, inferSource(item.path, item.name)))
            }
    }

    private fun queryDownloads(limit: Int): List<FileItem> {
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.RELATIVE_PATH,
        )
        val root = Environment.getExternalStorageDirectory().absolutePath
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
                val relIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)

                while (cursor.moveToNext() && items.size < limit) {
                    val name = cursor.getString(nameIndex) ?: continue
                    val relative = cursor.getString(relIndex).orEmpty().trim('/')
                    items += FileItem(
                        name = name,
                        path = if (relative.isEmpty()) "$root/$name" else "$root/$relative/$name",
                        uri = ContentUris.withAppendedId(collection, cursor.getLong(idIndex)).toString(),
                        isDirectory = false,
                        size = cursor.getLong(sizeIndex),
                        lastModified = cursor.getLong(dateIndex) * 1000L,
                        mimeType = cursor.getString(mimeIndex),
                        source = FileSourceKind.MEDIA_STORE,
                    )
                }
            }
        }

        return items
    }

    /** 过滤 0 字节与系统/分享产生的临时文件，避免噪音。 */
    private fun isNoise(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".tmp") || lower.endsWith(".part") ||
            lower.startsWith("escheck") || lower.startsWith("oplusdrag_")
    }

    private fun File.toItem() = FileItem(
        name = name,
        path = absolutePath,
        isDirectory = false,
        size = length(),
        lastModified = lastModified(),
        mimeType = android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()),
        source = FileSourceKind.FILE,
    )

    private companion object {
        const val MAX_ITEMS = 300
        const val SCAN_LIMIT = 400
        const val SCAN_DEPTH = 2

    }
}

/** 按路径与文件名推断来源，识别不出时回退 OTHER。 */
fun inferSource(path: String, name: String): ReceivedSource {
    val lowerPath = path.lowercase()
    val lowerName = name.lowercase()
    return when {
        lowerPath.contains("com.tencent.mm") || lowerPath.contains("/tencent/") -> ReceivedSource.WECHAT
        lowerPath.contains("com.tencent.mobileqq") || lowerPath.contains("qqfile_recv") -> ReceivedSource.QQ
        lowerPath.contains("/android/media/") -> ReceivedSource.OTHER
        CLOUD_HINTS.any { lowerName.contains(it) || lowerPath.contains(it) } ->
            ReceivedSource.CLOUD

        lowerPath.contains("/download/") -> ReceivedSource.BROWSER
        else -> ReceivedSource.OTHER
    }
}

internal fun ReceivedSource.categoryOf(item: FileItem): FileCategory = categoryOf(item)

private val CLOUD_HINTS = listOf(
    "baidunetdisk", "baidu", "quark", "aliyundrive", "alipan", "115", "xunlei",
    "thunder", "weiyun", "onedrive", "dropbox",
)
