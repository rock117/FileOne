package com.example.fileone.ui.favorites

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fileone.data.favorites.FavoriteItem
import com.example.fileone.data.favorites.FavoriteRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FavoritesUiState(
    val items: List<FavoriteItem> = emptyList(),
    val isLoading: Boolean = true,
    val renaming: FavoriteItem? = null,
    val message: String? = null,
)

@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val repository: FavoriteRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(FavoritesUiState())
    val state: StateFlow<FavoritesUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(items = repository.list(), isLoading = false) }
        }
    }

    fun move(from: Int, to: Int) {
        viewModelScope.launch {
            val updated = repository.move(from, to)
            _state.update { it.copy(items = updated) }
        }
    }

    fun showRename(item: FavoriteItem) {
        _state.update { it.copy(renaming = item) }
    }

    fun dismissRename() {
        _state.update { it.copy(renaming = null) }
    }

    fun renameTo(alias: String) {
        val item = _state.value.renaming ?: return
        _state.update { it.copy(renaming = null) }
        viewModelScope.launch {
            repository.rename(item.path, alias)
            refresh()
            _state.update { it.copy(message = "已更新别名") }
        }
    }

    fun remove(path: String) {
        viewModelScope.launch {
            repository.remove(path)
            refresh()
            _state.update { it.copy(message = "已移除收藏") }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }
}
