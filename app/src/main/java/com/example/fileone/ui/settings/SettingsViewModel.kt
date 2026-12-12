package com.example.fileone.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fileone.data.db.OpenWithEntity
import com.example.fileone.data.open.OpenWithRepository
import com.example.fileone.data.prefs.BrowserPrefsRepository
import com.example.fileone.data.settings.AccentColor
import com.example.fileone.data.settings.AppSettings
import com.example.fileone.data.settings.SettingsRepository
import com.example.fileone.data.settings.ThemeMode
import com.example.fileone.data.storage.AccessLevel
import com.example.fileone.data.storage.StoragePermissionState
import com.example.fileone.data.trash.TrashRepository
import com.example.fileone.domain.repository.StorageRepository
import android.net.Uri
import java.io.File
import android.os.Environment
import com.example.fileone.domain.model.SortField
import com.example.fileone.domain.model.ViewMode
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val trashBytes: Long = 0,
    val trashCount: Int = 0,
    val openWith: List<OpenWithEntity> = emptyList(),
    val accessLevel: AccessLevel = AccessLevel.NONE,
    val supportsAllFiles: Boolean = false,
    val supportsDynamicColor: Boolean = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S,
    val message: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val prefsRepository: BrowserPrefsRepository,
    private val trashRepository: TrashRepository,
    private val openWithRepository: OpenWithRepository,
    private val permissionState: StoragePermissionState,
    private val storageRepository: StorageRepository,
) : ViewModel() {

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { _settings.value = it }
        }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    trashBytes = trashRepository.totalBytes(),
                    trashCount = trashRepository.count(),
                    openWith = openWithRepository.all(),
                    accessLevel = permissionState.level(),
                    supportsAllFiles = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R,
                )
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsRepository.setThemeMode(mode) }

    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setDynamicColor(enabled)
    }

    fun setAccent(accent: AccentColor) = viewModelScope.launch { settingsRepository.setAccent(accent) }

    fun setShowHidden(show: Boolean) = viewModelScope.launch { settingsRepository.setShowHidden(show) }

    fun setDefaultSort(field: SortField) = viewModelScope.launch {
        val current = _settings.value.defaultSort
        settingsRepository.setDefaultSort(current.toggle(field))
    }

    fun setDefaultViewMode(mode: ViewMode) = viewModelScope.launch {
        settingsRepository.setDefaultViewMode(mode)
    }

    fun setRetentionDays(days: Int) = viewModelScope.launch {
        settingsRepository.setTrashRetentionDays(days)
        _state.update { it.copy(message = "保留期已设为 ${if (days <= 0) "永不清理" else "$days 天"}") }
    }

    fun resetDirectoryPreferences() = viewModelScope.launch {
        prefsRepository.clearAll()
        _state.update { it.copy(message = "已重置目录浏览偏好") }
    }

    fun emptyTrash() = viewModelScope.launch {
        val removed = trashRepository.empty()
        refresh()
        _state.update { it.copy(message = "已清空回收站，移除 $removed 项") }
    }

    fun forgetOpenWith(mimeType: String) = viewModelScope.launch {
        openWithRepository.forget(mimeType)
        refresh()
    }

    fun clearOpenWith() = viewModelScope.launch {
        openWithRepository.clear()
        refresh()
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun allFilesIntent() = permissionState.allFilesAccessIntent()

    /** 授权 Android/data：系统限制目录只能通过 SAF 单独授权。 */
    fun grantAndroidData(uri: Uri) = viewModelScope.launch {
        val path = File(Environment.getExternalStorageDirectory(), "Android/data").absolutePath
        storageRepository.grantSaf(path, uri)
        _state.update { it.copy(message = "已授权 Android/data") }
    }
}
