package com.example.fileone.ui.permission

import android.content.Intent
import android.os.Build
import androidx.lifecycle.ViewModel
import com.example.fileone.data.storage.AccessLevel
import com.example.fileone.data.storage.StoragePermissionState
import com.example.fileone.data.storage.StorageVolumeItem
import com.example.fileone.domain.repository.StorageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PermissionUiState(
    val level: AccessLevel = AccessLevel.NONE,
    val volumes: List<StorageVolumeItem> = emptyList(),
    val supportsAllFilesAccess: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
)

@HiltViewModel
class PermissionViewModel @Inject constructor(
    private val storageRepository: StorageRepository,
    private val permissionState: StoragePermissionState,
) : ViewModel() {

    private val _state = MutableStateFlow(PermissionUiState())
    val state: StateFlow<PermissionUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _state.value = _state.value.copy(
            level = storageRepository.accessLevel(),
            volumes = storageRepository.volumes(),
        )
    }

    fun requiredMediaPermissions(): Array<String> = permissionState.requiredMediaPermissions()

    /** 首次引导时一并申请：媒体权限 + 通知权限（后台操作进度需要）。 */
    fun startupPermissions(): Array<String> {
        val media = permissionState.requiredMediaPermissions()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            media + android.Manifest.permission.POST_NOTIFICATIONS
        } else {
            media
        }
    }

    fun allFilesAccessIntent(): Intent = permissionState.allFilesAccessIntent()
}
