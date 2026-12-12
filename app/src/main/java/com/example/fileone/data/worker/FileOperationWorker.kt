package com.example.fileone.data.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.fileone.R
import com.example.fileone.data.ops.ConflictPolicy
import com.example.fileone.data.ops.FileOperationRepository
import com.example.fileone.domain.model.FileItem
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File

/**
 * 批量文件操作的后台执行者：进度写入 WorkManager progress 并同步到通知，
 * 用户取消时通过 isStopped 中断循环，已完成项不回滚。
 */
@HiltWorker
class FileOperationWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val operations: FileOperationRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val mode = inputData.getString(KEY_MODE) ?: return Result.failure()
        val paths = inputData.getStringArray(KEY_PATHS)?.toList().orEmpty()
        val targetDir = inputData.getString(KEY_TARGET).orEmpty()
        val policy = ConflictPolicy.entries
            .firstOrNull { it.name == inputData.getString(KEY_POLICY) }
            ?: ConflictPolicy.KEEP_BOTH

        val items = paths.mapNotNull { path ->
            File(path).takeIf { it.exists() }?.let { file ->
                FileItem(
                    name = file.name,
                    path = file.absolutePath,
                    isDirectory = file.isDirectory,
                    size = if (file.isDirectory) 0L else file.length(),
                    lastModified = file.lastModified(),
                )
            }
        }
        if (items.isEmpty()) {
            return Result.success(workDataOf(KEY_SUCCEEDED to 0, KEY_FAILED to 0))
        }

        setForeground(foregroundInfo(done = 0, total = items.size))

        val onProgress: (Int, Int) -> Unit = { done, total ->
            setProgressAsync(workDataOf(KEY_DONE to done, KEY_TOTAL to total))
            notifyProgress(done, total)
        }

        val outcome = when (mode) {
            MODE_COPY -> operations.copy(items, targetDir, policy, onProgress) { isStopped }
            MODE_MOVE -> operations.move(items, targetDir, policy, onProgress) { isStopped }
            MODE_TRASH -> operations.deleteToTrash(items)
            else -> operations.deletePermanently(items, onProgress) { isStopped }
        }

        return Result.success(
            workDataOf(
                KEY_SUCCEEDED to outcome.succeeded,
                KEY_FAILED to outcome.failed,
                KEY_CANCELLED to isStopped,
            ),
        )
    }

    private fun foregroundInfo(done: Int, total: Int): ForegroundInfo {
        ensureChannel()
        return ForegroundInfo(NOTIFICATION_ID, buildNotification(done, total), FOREGROUND_TYPE)
    }

    private fun notifyProgress(done: Int, total: Int) {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification(done, total))
    }

    private fun buildNotification(done: Int, total: Int) = NotificationCompat.Builder(
        applicationContext,
        CHANNEL_ID,
    )
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(applicationContext.getString(R.string.worker_ops_title))
        .setContentText(
            applicationContext.getString(R.string.worker_ops_progress, done, total),
        )
        .setProgress(total, done, total <= 0)
        .setOngoing(true)
        .setSilent(true)
        .addAction(
            0,
            applicationContext.getString(R.string.worker_ops_cancel),
            WorkManager.getInstance(applicationContext).createCancelPendingIntent(id),
        )
        .build()

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = applicationContext.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                applicationContext.getString(R.string.worker_ops_channel),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    companion object {
        const val KEY_MODE = "mode"
        const val KEY_PATHS = "paths"
        const val KEY_TARGET = "target"
        const val KEY_POLICY = "policy"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_SUCCEEDED = "succeeded"
        const val KEY_FAILED = "failed"
        const val KEY_CANCELLED = "cancelled"

        const val MODE_COPY = "COPY"
        const val MODE_MOVE = "MOVE"
        const val MODE_TRASH = "TRASH"
        const val MODE_DELETE = "DELETE"

        const val TAG = "file-operation"

        private const val CHANNEL_ID = "file_operations"
        private const val NOTIFICATION_ID = 4101
        private const val FOREGROUND_TYPE = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
    }
}
