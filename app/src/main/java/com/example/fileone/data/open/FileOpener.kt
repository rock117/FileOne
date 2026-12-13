package com.example.fileone.data.open

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import com.example.fileone.data.IoDispatcher
import com.example.fileone.data.zip.SUPPORTED_ZIP_EXTENSIONS
import com.example.fileone.domain.model.FileItem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

data class AppChoice(
    val packageName: String,
    val className: String,
    val label: String,
    val icon: Bitmap?,
)

sealed interface OpenOutcome {
    data class BuiltInText(val path: String) : OpenOutcome
    data class ZipArchive(val path: String) : OpenOutcome
    data class BuiltInImage(val path: String) : OpenOutcome
    data class Launch(val intent: Intent) : OpenOutcome
    data class Choose(val mimeType: String, val choices: List<AppChoice>) : OpenOutcome
    data class Message(val text: String) : OpenOutcome
}

/**
 * 打开文件的统一入口：文本与图片走内置查看器，其余按 MIME 分发；
 * 同一 MIME 只问一次，用户选定后记住，应用被卸载则自动回退。
 */
@Singleton
class FileOpener @Inject constructor(
    @ApplicationContext private val context: Context,
    private val openWith: OpenWithRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    suspend fun open(item: FileItem): OpenOutcome = withContext(io) {
        val file = File(item.path)
        if (!file.exists()) return@withContext OpenOutcome.Message("文件不存在或已被删除")

        val mime = item.mimeType ?: "application/octet-stream"
        if (mime.startsWith("text/") || item.extension in TEXT_EXTENSIONS) {
            return@withContext OpenOutcome.BuiltInText(item.path)
        }
        if (item.extension in SUPPORTED_ZIP_EXTENSIONS) {
            return@withContext OpenOutcome.ZipArchive(item.path)
        }
        if (item.extension == "apk") {
            // 安装包直接用系统安装器打开，避免把自己放进选择列表里
            return@withContext runCatching {
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file,
                )
                OpenOutcome.Launch(
                    Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                )
            }.getOrElse {
                OpenOutcome.Message("无法启动安装器，请允许 FileOne 安装未知应用")
            }
        }
        if (mime.startsWith("image/")) {
            return@withContext OpenOutcome.BuiltInImage(item.path)
        }

        val remembered = openWith.get(mime)
        if (remembered != null) {
            val intent = viewIntent(item, mime, remembered.packageName, remembered.className)
            if (canResolve(intent)) return@withContext OpenOutcome.Launch(intent)
            openWith.forget(mime)
        }

        val candidates = candidates(item, mime)
        when (candidates.size) {
            0 -> OpenOutcome.Message("未找到可打开此文件的应用")
            1 -> OpenOutcome.Launch(
                viewIntent(item, mime, candidates[0].packageName, candidates[0].className),
            )

            else -> OpenOutcome.Choose(mime, candidates)
        }
    }

    suspend fun remember(mimeType: String, packageName: String, className: String) =
        openWith.remember(mimeType, packageName, className)

    fun launch(intent: Intent) {
        runCatching { context.startActivity(intent) }
    }

    fun launchChoice(item: FileItem, mimeType: String, choice: AppChoice): Intent =
        viewIntent(item, mimeType, choice.packageName, choice.className)

    private fun viewIntent(item: FileItem, mime: String, pkg: String, cls: String): Intent {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            File(item.path),
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            setClassName(pkg, cls)
        }
    }

    private fun canResolve(intent: Intent): Boolean =
        runCatching { context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) }
            .getOrNull() != null

    private fun candidates(item: FileItem, mime: String): List<AppChoice> {
        val probe = Intent(Intent.ACTION_VIEW).apply { type = mime }
        val resolved = runCatching {
            context.packageManager.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrDefault(emptyList())

        return resolved
            .map { info ->
                val icon = runCatching {
                    info.loadIcon(context.packageManager).toBitmap(width = 96, height = 96)
                }.getOrNull()
                AppChoice(
                    packageName = info.activityInfo.packageName,
                    className = info.activityInfo.name,
                    label = info.loadLabel(context.packageManager).toString(),
                    icon = icon,
                )
            }
            .distinctBy { it.packageName to it.className }
            .sortedBy { it.label.lowercase() }
    }

    private companion object {
        val TEXT_EXTENSIONS = setOf(
            "txt", "md", "json", "xml", "log", "csv", "yml", "yaml",
            "kt", "java", "js", "ts", "py", "c", "cpp", "h", "gradle", "properties",
        )
    }
}
