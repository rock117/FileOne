package com.example.fileone.ui.received

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fileone.data.received.ReceivedFile
import com.example.fileone.data.received.ReceivedFilesRepository
import com.example.fileone.domain.model.FileCategory
import com.example.fileone.domain.model.PinyinIndex
import com.example.fileone.domain.model.categoryOf
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReceivedUiState(
    val query: String = "",
    val category: FileCategory? = null,
    val all: List<ReceivedFile> = emptyList(),
    val visible: List<ReceivedFile> = emptyList(),
    val counts: Map<FileCategory, Int> = emptyMap(),
    val isLoading: Boolean = true,
    val noReadableSource: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class ReceivedViewModel @Inject constructor(
    private val repository: ReceivedFilesRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ReceivedUiState())
    val state: StateFlow<ReceivedUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            runCatching { repository.recent() }
                .onSuccess { items ->
                    val counts = items
                        .groupingBy { categoryOf(it.item) }
                        .eachCount()
                    _state.update {
                        it.copy(
                            all = items,
                            counts = counts,
                            isLoading = false,
                            noReadableSource = items.isEmpty() && !repository.hasAnyReadableSource(),
                        )
                    }
                    applyFilter()
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(isLoading = false, error = error.message ?: "读取失败")
                    }
                }
        }
    }

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        applyFilter()
    }

    fun setCategory(category: FileCategory?) {
        _state.update { it.copy(category = category) }
        applyFilter()
    }

    private fun applyFilter() {
        val snapshot = _state.value
        val keyword = snapshot.query.trim().lowercase()

        val visible = snapshot.all.filter { file ->
            if (snapshot.category != null && categoryOf(file.item) != snapshot.category) return@filter false
            if (keyword.isEmpty()) return@filter true
            matches(file.item.name, keyword)
        }

        _state.update { it.copy(visible = visible) }
    }

    /** 与全局搜索一致：原名包含 → 全拼包含 → 首字母包含。 */
    private fun matches(name: String, keyword: String): Boolean {
        if (name.lowercase().contains(keyword)) return true
        val forms = PinyinIndex.forms(name)
        return forms.full.contains(keyword) || forms.initials.contains(keyword)
    }
}
