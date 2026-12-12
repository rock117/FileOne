package com.example.fileone.ui.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fileone.data.ops.FileOperationRepository
import com.example.fileone.data.search.FileSearchRepository
import com.example.fileone.domain.model.FileCategory
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.model.categoryOf
import com.example.fileone.domain.repository.StorageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SearchScope { CURRENT_DIR, WHOLE_VOLUME }

data class SearchUiState(
    val query: String = "",
    val scope: SearchScope = SearchScope.CURRENT_DIR,
    val basePath: String = "",
    val volumeRoot: String = "",
    val categories: Set<FileCategory> = emptySet(),
    val results: List<FileItem> = emptyList(),
    val counts: Map<FileCategory, Int> = emptyMap(),
    val totalCount: Int = 0,
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    val error: String? = null,
    val history: List<String> = emptyList(),
    val renameTarget: FileItem? = null,
    val deleteTargets: List<FileItem>? = null,
    val message: String? = null,
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchRepository: FileSearchRepository,
    private val storageRepository: StorageRepository,
    private val operations: FileOperationRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val basePath: String = savedStateHandle.get<String>("path")
        ?: storageRepository.defaultRoot()

    private val _state = MutableStateFlow(
        SearchUiState(
            basePath = basePath,
            volumeRoot = storageRepository.defaultRoot(),
        ),
    )
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var searchJob: Job? = null
    private var allResults: List<FileItem> = emptyList()

    init {
        loadHistory()
    }

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        scheduleSearch(query, immediate = false)
    }

    fun submit() {
        val query = _state.value.query
        if (query.isBlank()) return
        viewModelScope.launch { searchRepository.recordHistory(query) }
        scheduleSearch(query, immediate = true)
    }

    fun setScope(scope: SearchScope) {
        if (_state.value.scope == scope) return
        _state.update { it.copy(scope = scope) }
        scheduleSearch(_state.value.query, immediate = true)
    }

    /** 类型过滤在本地进行，切换芯片无需重新遍历目录。 */
    fun toggleCategory(category: FileCategory) {
        _state.update {
            val next = if (category in it.categories) it.categories - category else it.categories + category
            it.copy(categories = next)
        }
        applyFilter()
    }

    fun clearCategories() {
        _state.update { it.copy(categories = emptySet()) }
        applyFilter()
    }

    fun retry() = scheduleSearch(_state.value.query, immediate = true)

    fun useHistory(keyword: String) {
        _state.update { it.copy(query = keyword) }
        submit()
    }

    fun deleteHistory(keyword: String) {
        viewModelScope.launch {
            searchRepository.deleteHistory(keyword)
            loadHistory()
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            searchRepository.clearHistory()
            loadHistory()
        }
    }

    fun cancelSearch() {
        searchJob?.cancel()
        _state.update { it.copy(isSearching = false) }
    }

    fun showRename(item: FileItem) {
        _state.update { it.copy(renameTarget = item) }
    }

    fun dismissRename() {
        _state.update { it.copy(renameTarget = null) }
    }

    fun renameTo(newName: String) {
        val target = _state.value.renameTarget ?: return
        _state.update { it.copy(renameTarget = null) }
        viewModelScope.launch {
            operations.rename(target.path, newName)
                .onSuccess {
                    _state.update { it.copy(message = "已重命名为 $newName") }
                    refreshResults()
                }
                .onFailure { error ->
                    _state.update { it.copy(message = error.message ?: "重命名失败") }
                }
        }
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
            refreshResults()
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun siblingNamesOf(item: FileItem): Set<String> = operations.siblingNames(item.path.substringBeforeLast('/'))

    private fun refreshResults() = scheduleSearch(_state.value.query, immediate = true)

    private fun loadHistory() {
        viewModelScope.launch {
            _state.update { it.copy(history = searchRepository.history()) }
        }
    }

    private fun scheduleSearch(query: String, immediate: Boolean) {
        searchJob?.cancel()
        if (query.isBlank()) {
            allResults = emptyList()
            _state.update {
                it.copy(
                    results = emptyList(),
                    counts = emptyMap(),
                    totalCount = 0,
                    isSearching = false,
                    hasSearched = false,
                    error = null,
                )
            }
            return
        }

        searchJob = viewModelScope.launch {
            if (!immediate) delay(DEBOUNCE_MS)
            _state.update { it.copy(isSearching = true, error = null) }

            val rootPath = when (_state.value.scope) {
                SearchScope.CURRENT_DIR -> _state.value.basePath
                SearchScope.WHOLE_VOLUME -> _state.value.volumeRoot
            }

            val result = searchRepository.search(
                query = query,
                rootPath = rootPath,
                categories = emptySet(),
                isCancelled = { !isActive },
            )

            result.fold(
                onSuccess = { items ->
                    allResults = items
                    _state.update { it.copy(isSearching = false, hasSearched = true) }
                    applyFilter()
                },
                onFailure = { error ->
                    allResults = emptyList()
                    _state.update {
                        it.copy(
                            isSearching = false,
                            hasSearched = true,
                            results = emptyList(),
                            counts = emptyMap(),
                            totalCount = 0,
                            error = storageRepository.messageFor(error),
                        )
                    }
                },
            )
        }
    }

    private fun applyFilter() {
        val categories = _state.value.categories
        val filtered = if (categories.isEmpty()) {
            allResults
        } else {
            allResults.filter { !it.isDirectory && categoryOf(it) in categories }
        }
        val counts = FileCategory.entries.associateWith { category ->
            allResults.count { !it.isDirectory && categoryOf(it) == category }
        }.filterValues { it > 0 }

        _state.update {
            it.copy(results = filtered, counts = counts, totalCount = allResults.size)
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 300L
    }
}
