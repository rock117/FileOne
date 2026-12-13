package com.example.fileone.data.zip

import com.example.fileone.data.IoDispatcher
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.model.FileSourceKind
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** 压缩包相关的两件事：打包分享、只读浏览。 */
@Singleton
class ZipTools @Inject constructor(
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    /** 把多个文件/目录打成一个 zip，返回产物路径。 */
    suspend fun pack(items: List<FileItem>, targetDir: File, name: String): Result<File> =
        withContext(io) {
            runCatching {
                targetDir.mkdirs()
                val target = uniqueTarget(targetDir, name)
                ZipOutputStream(target.outputStream().buffered()).use { zip ->
                    items.forEach { item ->
                        val file = File(item.path)
                        if (file.isDirectory) {
                            file.walkTopDown().forEach { child ->
                                if (child.isFile) addEntry(zip, child, "${item.name}/${child.relativeTo(file).path}")
                            }
                        } else if (file.isFile) {
                            addEntry(zip, file, item.name)
                        }
                    }
                }
                target
            }
        }

    /** 列出压缩包内的条目，目录以 `/` 结尾聚合为 FileItem。 */
    suspend fun list(zipPath: String, innerDir: String = ""): Result<List<FileItem>> = withContext(io) {
        runCatching {
            ZipFile(File(zipPath)).use { zip ->
                val prefix = innerDir.trim('/').let { if (it.isEmpty()) "" else "$it/" }
                val dirs = linkedSetOf<String>()
                val files = mutableListOf<FileItem>()

                zip.entries().asSequence().forEach { entry ->
                    val name = entry.name
                    if (!name.startsWith(prefix)) return@forEach
                    val rest = name.removePrefix(prefix)
                    if (rest.isEmpty()) return@forEach
                    val firstSegment = rest.substringBefore('/')
                    if (rest.contains('/')) {
                        dirs += firstSegment
                    } else if (!entry.isDirectory) {
                        files += FileItem(
                            name = firstSegment,
                            path = "$zipPath!/$prefix$firstSegment",
                            isDirectory = false,
                            size = entry.size.coerceAtLeast(0),
                            lastModified = entry.time,
                            mimeType = android.webkit.MimeTypeMap.getSingleton()
                                .getMimeTypeFromExtension(firstSegment.substringAfterLast('.', "").lowercase()),
                            source = FileSourceKind.FILE,
                        )
                    }
                }

                val dirItems = dirs.sortedBy { it.lowercase() }.map { dir ->
                    FileItem(
                        name = dir,
                        path = "$zipPath!/$prefix$dir",
                        isDirectory = true,
                        source = FileSourceKind.FILE,
                    )
                }
                dirItems + files.sortedBy { it.name.lowercase() }
            }
        }
    }

    /** 解出单个条目到缓存目录，供预览或分发。 */
    suspend fun extract(zipPath: String, innerPath: String, cacheDir: File): Result<File> =
        withContext(io) {
            runCatching {
                val entryName = innerPath.substringAfter("!/", "").trim('/')
                require(entryName.isNotEmpty()) { "无效的条目路径" }
                cacheDir.mkdirs()
                val target = uniqueTarget(cacheDir, entryName.substringAfterLast('/'))
                ZipFile(File(zipPath)).use { zip ->
                    val entry = zip.getEntry(entryName) ?: error("压缩包内找不到该文件")
                    zip.getInputStream(entry).use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                target
            }
        }

    private fun addEntry(zip: ZipOutputStream, file: File, entryName: String) {
        zip.putNextEntry(ZipEntry(entryName))
        file.inputStream().use { it.copyTo(zip, 64 * 1024) }
        zip.closeEntry()
    }

    private fun uniqueTarget(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, if (ext.isEmpty()) "$base ($index)" else "$base ($index).$ext")
            index++
        }
        return candidate
    }
}

/** 可只读浏览的压缩格式。 */
val SUPPORTED_ZIP_EXTENSIONS = setOf("zip", "jar", "apk", "epub", "docx", "xlsx", "pptx")
