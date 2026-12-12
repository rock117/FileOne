package com.example.fileone.ui.ops

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.fileone.domain.model.FileItem
import java.io.File

/** 通过 FileProvider 以安全 URI 分享一个或多个文件。 */
fun shareFiles(context: Context, items: List<FileItem>) {
    if (items.isEmpty()) return

    val uris = items.mapNotNull { item ->
        runCatching {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                File(item.path),
            )
        }.getOrNull()
    }
    if (uris.isEmpty()) return

    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_STREAM, uris.first())
            type = items.first().mimeType ?: "*/*"
        }
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            type = "*/*"
        }
    }
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(intent, null))
}
