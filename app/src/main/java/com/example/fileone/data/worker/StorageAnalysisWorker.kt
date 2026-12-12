package com.example.fileone.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.fileone.data.analysis.StorageAnalysisRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@HiltWorker
class StorageAnalysisWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: StorageAnalysisRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val root = inputData.getString(KEY_ROOT) ?: return Result.failure()
        return runCatching {
            val result = repository.runAnalysis(root) { isStopped }
            repository.persist(result)
            Result.success(
                workDataOf(
                    KEY_FILES to result.fileCount,
                    KEY_BYTES to result.totalBytes,
                ),
            )
        }.getOrElse { Result.failure() }
    }

    companion object {
        const val KEY_ROOT = "root"
        const val KEY_FILES = "files"
        const val KEY_BYTES = "bytes"
    }
}

@Singleton
class AnalysisScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun enqueue(rootPath: String): UUID {
        val request = OneTimeWorkRequestBuilder<StorageAnalysisWorker>()
            .setInputData(workDataOf(StorageAnalysisWorker.KEY_ROOT to rootPath))
            .build()
        WorkManager.getInstance(context).enqueue(request)
        return request.id
    }

    fun observe(id: UUID): Flow<WorkInfo?> = WorkManager.getInstance(context).getWorkInfoByIdFlow(id)

    fun cancel(id: UUID) {
        WorkManager.getInstance(context).cancelWorkById(id)
    }
}
