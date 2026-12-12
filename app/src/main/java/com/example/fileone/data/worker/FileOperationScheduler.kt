package com.example.fileone.data.worker

import android.content.Context
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.fileone.data.ops.ConflictPolicy
import com.example.fileone.domain.model.FileItem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/** 把批量文件操作投递到 WorkManager，并向 UI 暴露进度与取消能力。 */
@Singleton
class FileOperationScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun enqueueTransfer(
        mode: String,
        items: List<FileItem>,
        targetDir: String,
        policy: ConflictPolicy,
    ): UUID = enqueue(mode, items, targetDir, policy)

    fun enqueueDelete(items: List<FileItem>, permanent: Boolean): UUID =
        if (permanent) {
            enqueue(FileOperationWorker.MODE_DELETE, items, "", ConflictPolicy.KEEP_BOTH)
        } else {
            enqueue(FileOperationWorker.MODE_TRASH, items, "", ConflictPolicy.KEEP_BOTH)
        }

    fun observe(id: UUID): Flow<WorkInfo?> = WorkManager.getInstance(context).getWorkInfoByIdFlow(id)

    fun cancel(id: UUID) {
        WorkManager.getInstance(context).cancelWorkById(id)
    }

    private fun enqueue(
        mode: String,
        items: List<FileItem>,
        targetDir: String,
        policy: ConflictPolicy,
    ): UUID {
        val request = OneTimeWorkRequestBuilder<FileOperationWorker>()
            .setInputData(
                workDataOf(
                    FileOperationWorker.KEY_MODE to mode,
                    FileOperationWorker.KEY_PATHS to items.map { it.path }.toTypedArray(),
                    FileOperationWorker.KEY_TARGET to targetDir,
                    FileOperationWorker.KEY_POLICY to policy.name,
                ),
            )
            .addTag(FileOperationWorker.TAG)
            .build()
        WorkManager.getInstance(context).enqueue(request)
        return request.id
    }
}
