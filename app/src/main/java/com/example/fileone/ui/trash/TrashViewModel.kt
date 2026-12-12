package com.example.fileone.ui.trash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fileone.data.db.TrashEntity
import com.example.fileone.data.settings.SettingsRepository
import com.example.fileone.data.trash.TrashRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TrashUiState(
    val items: List<TrashEntity> = emptyList(),
    val totalBytes: Long = 0,
    val isLoading: Boolean = true,
    val retentionDays: Int = 30,
    val message: String? = null,
)

@HiltViewModel
class TrashViewModel @Inject constructor(
    private val repository: TrashRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(TrashUiState())
    val state: StateFlow<TrashUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    items = repository.list(),
                    totalBytes = repository.totalBytes(),
                    retentionDays = settingsRepository.current().trashRetentionDays,
                    isLoading = false,
                )
            }
        }
    }

    fun restore(entity: TrashEntity) {
        viewModelScope.launch {
            val result = repository.restore(entity)
            _state.update {
                it.copy(
                    message = result.fold(
                        onSuccess = { path -> "已恢复到 $path" },
                        onFailure = { error -> error.message ?: "恢复失败" },
                    ),
                )
            }
            refresh()
        }
    }

    fun purge(entity: TrashEntity) {
        viewModelScope.launch {
            repository.purge(entity)
            _state.update { it.copy(message = "已永久删除") }
            refresh()
        }
    }

    fun empty() {
        viewModelScope.launch {
            val removed = repository.empty()
            _state.update { it.copy(message = "已清空回收站，移除 $removed 项") }
            refresh()
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }
}
