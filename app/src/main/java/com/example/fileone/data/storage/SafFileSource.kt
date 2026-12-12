package com.example.fileone.data.storage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.example.fileone.data.IoDispatcher
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.model.FileSourceKind
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** 通过 SAF 访问用户单独授权的目录（如 Android/data）。 */
@Singleton
class SafFileSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val grants: SafGrantStore,
    @IoDispatcher private val io: CoroutineDispatcher,
) : FileSource {

    override val kind = FileSourceKind.SAF

    override suspend fun list(dirPath: String, includeHidden: Boolean): List<FileItem> = withContext(io) {
        val grant = findGrant(dirPath) ?: throw StorageAccessException(
            "该目录需要单独授权：$dirPath",
            StorageAccessException.Reason.PERMISSION_DENIED,
        )
        val root = DocumentFile.fromTreeUri(context, Uri.parse(grant.second))
            ?: throw StorageAccessException(
                "授权已失效，请重新授权",
                StorageAccessException.Reason.PERMISSION_DENIED,
            )

        val node = descend(root, dirPath.removePrefix(grant.first).trim('/'))
            ?: throw StorageAccessException(
                "目录不存在：$dirPath",
                StorageAccessException.Reason.NOT_FOUND,
            )

        node.listFiles()
            .asSequence()
            .filter { includeHidden || !it.name.orEmpty().startsWith(".") }
            .map { it.toFileItem(dirPath) }
            .sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
            .toList()
    }

    /** 取覆盖该路径的最长授权前缀。 */
    private suspend fun findGrant(dirPath: String): Pair<String, String>? =
        grants.all().entries
            .filter { (path, _) -> dirPath == path || dirPath.startsWith(path.trimEnd('/') + "/") }
            .maxByOrNull { it.key.length }
            ?.let { it.key to it.value }

    private fun descend(root: DocumentFile, relative: String): DocumentFile? {
        if (relative.isEmpty()) return root
        var node: DocumentFile? = root
        for (segment in relative.split('/')) {
            node = node?.findFile(segment) ?: return null
        }
        return node
    }

    private fun DocumentFile.toFileItem(parentPath: String) = FileItem(
        name = name.orEmpty(),
        path = "$parentPath/${name.orEmpty()}",
        uri = uri.toString(),
        isDirectory = isDirectory,
        size = if (isDirectory) 0L else length(),
        lastModified = lastModified(),
        mimeType = if (isDirectory) null else type ?: mimeTypeOf(name.orEmpty()),
        isHidden = name.orEmpty().startsWith("."),
        source = FileSourceKind.SAF,
    )
}
