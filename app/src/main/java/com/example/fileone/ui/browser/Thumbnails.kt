package com.example.fileone.ui.browser

import android.content.Context
import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import coil.compose.AsyncImage
import com.example.fileone.domain.model.FileItem
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 视频与 APK 缩略图缓存：按条目路径做键，避免滚动时重复解码。 */
internal object ThumbnailCache {
    private val cache = object : LruCache<String, Bitmap>(MAX_ENTRIES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }

    private const val MAX_ENTRIES = 64 * 1024
}

/**
 * 文件图标/缩略图。enabled 为 false（快速滚动中）时只画占位图标，
 * 避免滚动过程中发起大量解码请求。
 */
@Composable
fun FileThumbnail(
    item: FileItem,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val context = LocalContext.current

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        when {
            item.isDirectory -> PlaceholderIcon(Icons.Filled.Folder)

            item.mimeType?.startsWith("image/") == true -> {
                if (enabled) {
                    AsyncImage(
                        model = imageModel(item),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(size),
                    )
                } else {
                    PlaceholderIcon(Icons.Outlined.Image)
                }
            }

            item.mimeType?.startsWith("video/") == true ->
                VideoThumbnail(context, item, enabled, size)

            item.extension == "apk" ->
                ApkThumbnail(context, item, enabled, size)

            else -> PlaceholderIcon(iconFor(item))
        }
    }
}

@Composable
private fun PlaceholderIcon(icon: ImageVector) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(28.dp),
    )
}

private fun imageModel(item: FileItem): Any =
    item.uri?.let(Uri::parse) ?: File(item.path)

@Composable
@Suppress("ProduceStateDoesNotAssignValue") // 未启用时有意不加载缩略图
private fun VideoThumbnail(
    context: Context,
    item: FileItem,
    enabled: Boolean,
    size: Dp,
) {
    val bitmap by produceState(initialValue = ThumbnailCache.get(item.path), item.path, enabled) {
        if (!enabled) {
            value = value
            return@produceState
        }
        value = ThumbnailCache.get(item.path) ?: withContext(Dispatchers.IO) {
            runCatching {
                ThumbnailUtils.createVideoThumbnail(File(item.path), Size(160, 160), null)
            }.getOrNull() ?: runCatching {
                val uri = item.uri?.let(Uri::parse) ?: Uri.fromFile(File(item.path))
                context.contentResolver.loadThumbnail(uri, Size(160, 160), null)
            }.getOrNull()?.also { ThumbnailCache.put(item.path, it) }
        }
    }

    val frame = bitmap
    if (frame != null) {
        androidx.compose.foundation.Image(
            bitmap = frame.asImageBitmap(),
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size),
        )
    } else {
        PlaceholderIcon(Icons.Outlined.Movie)
    }
}

@Composable
@Suppress("ProduceStateDoesNotAssignValue") // 未启用时有意不加载缩略图
private fun ApkThumbnail(
    context: Context,
    item: FileItem,
    enabled: Boolean,
    size: Dp,
) {
    val bitmap by produceState(initialValue = ThumbnailCache.get(item.path), item.path, enabled) {
        if (!enabled) {
            value = value
            return@produceState
        }
        value = ThumbnailCache.get(item.path) ?: withContext(Dispatchers.IO) {
            runCatching {
                val info = context.packageManager.getPackageArchiveInfo(item.path, 0)
                val appInfo = info?.applicationInfo ?: return@runCatching null
                appInfo.sourceDir = item.path
                appInfo.publicSourceDir = item.path
                appInfo.loadIcon(context.packageManager)
                    .toBitmap(width = 96, height = 96)
            }.getOrNull()?.also { ThumbnailCache.put(item.path, it) }
        }
    }

    val icon = bitmap
    if (icon != null) {
        androidx.compose.foundation.Image(
            bitmap = icon.asImageBitmap(),
            contentDescription = item.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(size),
        )
    } else {
        PlaceholderIcon(Icons.Outlined.Android)
    }
}

internal fun iconFor(item: FileItem): ImageVector {
    val mime = item.mimeType.orEmpty()
    return when {
        mime.startsWith("image/") -> Icons.Outlined.Image
        mime.startsWith("video/") -> Icons.Outlined.Movie
        mime.startsWith("audio/") -> Icons.Outlined.AudioFile
        mime.startsWith("text/") -> Icons.Outlined.Description
        item.extension in setOf("zip", "rar", "7z", "tar", "gz") -> Icons.Outlined.FolderZip
        item.extension == "apk" -> Icons.Outlined.Android
        else -> Icons.AutoMirrored.Outlined.InsertDriveFile
    }
}
