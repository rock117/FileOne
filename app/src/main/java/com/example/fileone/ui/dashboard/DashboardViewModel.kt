package com.example.fileone.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fileone.data.analysis.StorageAnalysisRepository
import com.example.fileone.data.dashboard.DashboardRepository
import com.example.fileone.data.dashboard.StorageSummary
import com.example.fileone.data.favorites.FavoriteItem
import com.example.fileone.data.favorites.FavoriteRepository
import com.example.fileone.data.storage.AccessLevel
import com.example.fileone.domain.model.FileCategory
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.repository.StorageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DashboardUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val summary: StorageSummary = StorageSummary(0, 0),
    val favorites: List<FavoriteItem> = emptyList(),
    val recent: List<FileItem> = emptyList(),
    val categoryCounts: Map<FileCategory, Int> = emptyMap(),
    val accessLevel: AccessLevel = AccessLevel.FULL,
    val error: String? = null,
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val repository: DashboardRepository,
    private val favorites: FavoriteRepository,
    private val analysisRepository: StorageAnalysisRepository,
    private val storageRepository: StorageRepository,
) : ViewModel() {

    private val rootPath = storageRepository.defaultRoot()
    private val _state = MutableStateFlow(DashboardUiState())
    val state: StateFlow<DashboardUiState> = _state.asStateFlow()

    init {
        refresh()
        observeChanges()
    }

    fun refresh(pull: Boolean = false) {
        viewModelScope.launch {
            _state.update { it.copy(isRefreshing = pull, error = null) }
            runCatching {
                val summary = repository.storageSummary(rootPath)
                val recent = repository.recentFiles(rootPath, limit = 20)
                val favoriteItems = favorites.list()
                val counts = analysisRepository.snapshot().categories
                    .mapNotNull { stat ->
                        runCatching { FileCategory.valueOf(stat.category) }.getOrNull()?.let { it to stat.fileCount }
                    }
                    .toMap()

                _state.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        summary = summary,
                        recent = recent,
                        favorites = favoriteItems,
                        categoryCounts = counts,
                        accessLevel = storageRepository.accessLevel(),
                    )
                }
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = storageRepository.messageFor(error),
                    )
                }
            }
        }
    }

    /** 媒体库变化后延迟合并刷新，避免连续回调导致重复查询。 */
    private fun observeChanges() {
        viewModelScope.launch {
            repository.observeChanges().collect {
                delay(DEBOUNCE_MS)
                refresh()
            }
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 600L
    }
}
