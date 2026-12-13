package com.example.fileone.data.receive

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import com.example.fileone.data.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * 接收其他应用（微信/QQ 等）通过「用其他应用打开 / 分享」送来的文件：
 * 读取临时授权的 content:// URI，复制到公共目录 Download/FileOne/，使文件从此可见。
 */
@Singleton
class IncomingFileHandler @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    suspend fun handle(uri: Uri): Result<String> = withContext(io) {
        runCatching {
            val name = displayNameOf(uri) ?: "received_${System.currentTimeMillis()}"
            val dir = File(Environment.getExternalStorageDirectory(), TARGET_DIR).apply { mkdirs() }
            if (!dir.isDirectory) error("无法创建接收目录")

            val target = uniqueTarget(dir, name)
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: error("无法读取该文件")

            if (!target.exists() || target.length() == 0L) error("文件为空或读取失败")
            target.absolutePath
        }
    }

    private fun displayNameOf(uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun uniqueTarget(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var index = 1
        while (candidate.exists()) {
            val suffix = if (ext.isEmpty()) "$base ($index)" else "$base ($index).$ext"
            candidate = File(dir, suffix)
            index++
        }
        return candidate
    }

    companion object {
        const val TARGET_DIR = "Download/FileOne"
    }
}
