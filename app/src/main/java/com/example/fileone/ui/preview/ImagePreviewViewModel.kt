package com.example.fileone.ui.preview

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.repository.StorageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ImagePreviewState(
    val images: List<FileItem> = emptyList(),
    val initialIndex: Int = 0,
    val isLoading: Boolean = true,
    val error: String? = null,
)

@HiltViewModel
class ImagePreviewViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val storageRepository: StorageRepository,
) : ViewModel() {

    private val path: String = savedStateHandle.get<String>("path").orEmpty()

    private val _state = MutableStateFlow(ImagePreviewState())
    val state: StateFlow<ImagePreviewState> = _state.asStateFlow()

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            val parent = path.substringBeforeLast('/', "")
            val result = storageRepository.list(parent, includeHidden = false)

            result.fold(
                onSuccess = { items ->
                    val images = items.filter { it.mimeType?.startsWith("image/") == true }
                    val index = images.indexOfFirst { it.path == path }.coerceAtLeast(0)
                    _state.update {
                        it.copy(images = images, initialIndex = index, isLoading = false)
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(isLoading = false, error = storageRepository.messageFor(error))
                    }
                },
            )
        }
    }
}
