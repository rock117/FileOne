package com.example.fileone.data.storage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** 当前可用的存储访问等级。 */
enum class AccessLevel {
    /** 已授予"所有文件访问"，可直读文件系统。 */
    FULL,

    /** 仅媒体权限，只能通过 MediaStore 访问媒体文件。 */
    MEDIA,

    /** 无任何存储权限。 */
    NONE,
}

@Singleton
class StoragePermissionState @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun level(): AccessLevel = when {
        hasAllFilesAccess() -> AccessLevel.FULL
        hasMediaAccess() -> AccessLevel.MEDIA
        else -> AccessLevel.NONE
    }

    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()

    fun hasMediaAccess(): Boolean {
        val permissions = requiredMediaPermissions()
        return permissions.any { isGranted(it) }
    }

    /** Android 13+ 用分类媒体权限，12L 及以下用 READ_EXTERNAL_STORAGE。 */
    fun requiredMediaPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** 跳转"所有文件访问"授权页；部分设备无该页面时回退到应用详情页。 */
    fun allFilesAccessIntent(): Intent {
        val perApp = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        )
        val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        return when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.R -> details
            perApp.resolveActivity(context.packageManager) != null -> perApp
            fallback.resolveActivity(context.packageManager) != null -> fallback
            else -> details
        }
    }
}
