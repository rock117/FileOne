package com.example.fileone.data.trash

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

/**
 * Android 11+ 的系统回收站入口：媒体文件交给系统托管（30 天后自动清理），
 * 需要用户在弹出的系统确认框里同意。
 */
object MediaTrashHelper {

    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun createTrashRequest(contentResolver: ContentResolver, uris: List<Uri>): IntentSender? {
        if (!isSupported() || uris.isEmpty()) return null
        return runCatching {
            val pending: PendingIntent = MediaStore.createTrashRequest(contentResolver, uris, true)
            pending.intentSender
        }.getOrNull()
    }
}
