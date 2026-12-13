package com.example.fileone.ui.dashboard

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fileone.data.dashboard.DashboardRepository
import com.example.fileone.data.open.AppChoice
import com.example.fileone.data.open.FileOpener
import com.example.fileone.data.open.OpenOutcome
import com.example.fileone.data.ops.FileOperationRepository
import com.example.fileone.domain.model.FileCategory
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.repository.StorageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CategoryListUiState(
    val key: String = "",
    val items: List<FileItem> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
    val message: String? = null,
    val deleteTargets: List<FileItem>? = null,
    val chooser: OpenOutcome.Choose? = null,
    val chooserItem: FileItem? = null,
)

@HiltViewModel
class CategoryListViewModel @Inject constructor(
    private val repository: DashboardRepository,
    private val storageRepository: StorageRepository,
    private val operations: FileOperationRepository,
    private val opener: FileOpener,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val key: String = savedStateHandle.get<String>("key").orEmpty()
    private val rootPath = storageRepository.defaultRoot()

    private val _state = MutableStateFlow(CategoryListUiState(key = key))
    val state: StateFlow<CategoryListUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            val result = runCatching {
                if (key == CATEGORY_RECENT) {
                    repository.recentFiles(rootPath, limit = 200)
                } else {
                    val category = FileCategory.entries.firstOrNull { it.name.lowercase() == key }
                        ?: return@runCatching emptyList()
                    repository.categoryFiles(category, rootPath)
                }
            }
            result.fold(
                onSuccess = { items -> _state.update { it.copy(items = items, isLoading = false) } },
                onFailure = { error ->
                    _state.update {
                        it.copy(isLoading = false, error = storageRepository.messageFor(error))
                    }
                },
            )
        }
    }

    fun open(item: FileItem) {
        viewModelScope.launch {
            when (val outcome = opener.open(item)) {
                is OpenOutcome.Launch -> opener.launch(outcome.intent)
                is OpenOutcome.Message -> _state.update { it.copy(message = outcome.text) }
                is OpenOutcome.Choose -> _state.update {
                    it.copy(chooser = outcome, chooserItem = item)
                }
                is OpenOutcome.BuiltInText -> _state.update { it.copy(message = "文本预览请从浏览页打开") }
                is OpenOutcome.BuiltInImage -> _state.update { it.copy(message = "图片预览请从浏览页打开") }
                is OpenOutcome.ZipArchive -> _state.update { it.copy(message = "压缩包请从浏览页打开") }
            }
        }
    }

    fun chooseApp(choice: AppChoice) {
        val item = _state.value.chooserItem ?: return
        val chooser = _state.value.chooser ?: return
        opener.launch(opener.launchChoice(item, chooser.mimeType, choice))
        viewModelScope.launch {
            opener.remember(chooser.mimeType, choice.packageName, choice.className)
        }
        _state.update { it.copy(chooser = null, chooserItem = null) }
    }

    fun dismissChooser() {
        _state.update { it.copy(chooser = null, chooserItem = null) }
    }

    fun showDelete(items: List<FileItem>) {
        if (items.isEmpty()) return
        _state.update { it.copy(deleteTargets = items) }
    }

    fun dismissDelete() {
        _state.update { it.copy(deleteTargets = null) }
    }

    fun confirmDelete(items: List<FileItem>, permanent: Boolean) {
        _state.update { it.copy(deleteTargets = null) }
        viewModelScope.launch {
            val outcome = if (permanent) {
                operations.deletePermanently(items)
            } else {
                operations.deleteToTrash(items)
            }
            _state.update {
                it.copy(
                    message = when {
                        outcome.failed == 0 -> "已处理 ${outcome.succeeded} 项"
                        outcome.succeeded == 0 -> outcome.failures.firstOrNull() ?: "操作失败"
                        else -> "成功 ${outcome.succeeded} 项，失败 ${outcome.failed} 项"
                    },
                )
            }
            refresh()
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }
}
