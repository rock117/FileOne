package com.example.fileone.ui.analysis

import android.os.StatFs
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import com.example.fileone.data.analysis.AnalysisSnapshot
import com.example.fileone.data.analysis.StorageAnalysisRepository
import com.example.fileone.data.worker.AnalysisScheduler
import com.example.fileone.domain.repository.StorageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AnalysisUiState(
    val isLoading: Boolean = true,
    val isRunning: Boolean = false,
    val snapshot: AnalysisSnapshot? = null,
    val deviceTotalBytes: Long = 0,
    val deviceUsedBytes: Long = 0,
    val message: String? = null,
)

@HiltViewModel
class AnalysisViewModel @Inject constructor(
    private val repository: StorageAnalysisRepository,
    private val scheduler: AnalysisScheduler,
    private val storageRepository: StorageRepository,
) : ViewModel() {

    private val rootPath = storageRepository.defaultRoot()
    private val _state = MutableStateFlow(AnalysisUiState())
    val state: StateFlow<AnalysisUiState> = _state.asStateFlow()

    private var workId: UUID? = null

    init {
        loadSnapshot(autoStart = true)
    }

    fun rescan() {
        if (_state.value.isRunning) return
        startAnalysis()
    }

    fun cancel() {
        workId?.let(scheduler::cancel)
        _state.update { it.copy(isRunning = false, message = "已取消扫描") }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun loadSnapshot(autoStart: Boolean) {
        viewModelScope.launch {
            val snapshot = repository.snapshot()
            val stat = runCatching { StatFs(rootPath) }.getOrNull()
            val total = stat?.let { it.blockCountLong * it.blockSizeLong } ?: 0L
            val available = stat?.let { it.availableBlocksLong * it.blockSizeLong } ?: 0L
            _state.update {
                it.copy(
                    isLoading = false,
                    snapshot = snapshot,
                    deviceTotalBytes = total,
                    deviceUsedBytes = (total - available).coerceAtLeast(0),
                )
            }
            if (autoStart && !snapshot.hasResult) startAnalysis()
        }
    }

    private fun startAnalysis() {
        val id = scheduler.enqueue(rootPath)
        workId = id
        _state.update { it.copy(isRunning = true, message = null) }

        viewModelScope.launch {
            scheduler.observe(id).collect { info ->
                if (info == null) return@collect
                if (info.state.isFinished) {
                    val cancelled = info.state == WorkInfo.State.CANCELLED
                    val failed = info.state == WorkInfo.State.FAILED
                    _state.update {
                        it.copy(
                            isRunning = false,
                            message = when {
                                cancelled -> "已取消扫描"
                                failed -> "扫描失败，可能缺少「所有文件访问」权限"
                                else -> "扫描完成"
                            },
                        )
                    }
                    workId = null
                    loadSnapshot(autoStart = false)
                }
            }
        }
    }
}

internal fun formatPercent(part: Long, total: Long): Int =
    if (total <= 0L) 0 else ((part * 100) / total).toInt()

internal fun File.pathLabel(): String = absolutePath
