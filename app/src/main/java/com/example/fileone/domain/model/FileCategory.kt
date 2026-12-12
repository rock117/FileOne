package com.example.fileone.domain.model

enum class FileCategory { IMAGE, VIDEO, AUDIO, DOCUMENT, APK, OTHER }

private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg")
private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "3gp", "ts")
private val AUDIO_EXTENSIONS = setOf("mp3", "wav", "flac", "aac", "ogg", "m4a", "amr", "wma")
private val DOCUMENT_EXTENSIONS = setOf(
    "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
    "txt", "md", "csv", "json", "xml", "html", "log", "epub", "rtf",
)

/** 优先用 MIME 判断，缺失时回退到扩展名（SAF 与部分 MediaStore 条目可能没有 MIME）。 */
fun categoryOf(item: FileItem): FileCategory {
    val mime = item.mimeType.orEmpty()
    val ext = item.extension
    return when {
        mime.startsWith("image/") || ext in IMAGE_EXTENSIONS -> FileCategory.IMAGE
        mime.startsWith("video/") || ext in VIDEO_EXTENSIONS -> FileCategory.VIDEO
        mime.startsWith("audio/") || ext in AUDIO_EXTENSIONS -> FileCategory.AUDIO
        mime == "application/vnd.android.package-archive" || ext == "apk" -> FileCategory.APK
        mime.startsWith("text/") || ext in DOCUMENT_EXTENSIONS -> FileCategory.DOCUMENT
        else -> FileCategory.OTHER
    }
}
