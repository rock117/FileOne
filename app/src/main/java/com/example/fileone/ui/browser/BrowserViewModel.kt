package com.example.fileone.ui.browser

import android.content.IntentSender
import android.net.Uri
import android.provider.MediaStore
import androidx.core.net.toUri
import com.example.fileone.data.trash.MediaTrashHelper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import com.example.fileone.data.ops.ConflictPolicy
import com.example.fileone.data.ops.FileOperationRepository
import com.example.fileone.data.open.AppChoice
import com.example.fileone.data.open.FileOpener
import com.example.fileone.data.open.OpenOutcome
import com.example.fileone.data.ops.OpOutcome
import com.example.fileone.data.prefs.BrowserPrefsRepository
import com.example.fileone.data.prefs.toSortOrder
import com.example.fileone.data.prefs.toViewMode
import com.example.fileone.data.db.TrashEntity
import com.example.fileone.data.favorites.FavoriteRepository
import com.example.fileone.data.trash.TrashRepository
import com.example.fileone.data.zip.ZipTools
import com.example.fileone.data.settings.SettingsRepository
import com.example.fileone.data.storage.StorageAccessException
import com.example.fileone.data.worker.FileOperationScheduler
import com.example.fileone.data.worker.FileOperationWorker
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.model.SortField
import com.example.fileone.domain.model.SortOrder
import com.example.fileone.domain.model.ViewMode
import com.example.fileone.domain.repository.StorageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class TransferMode { COPY, MOVE }

data class Clipboard(val mode: TransferMode, val items: List<FileItem>)

sealed interface BrowserDialog {
    data class NewFolder(val parentPath: String, val existing: Set<String>) : BrowserDialog
    data class Rename(val item: FileItem, val existing: Set<String>) : BrowserDialog
    data class DeleteConfirm(val items: List<FileItem>) : BrowserDialog
    data class Conflict(
        val items: List<FileItem>,
        val targetDir: String,
        val mode: TransferMode,
    ) : BrowserDialog
    data class Properties(
        val item: FileItem,
        val size: Long,
        val childCount: Int,
        val loading: Boolean = false,
    ) : BrowserDialog
    data class MoveToPicker(val items: List<FileItem>, val mode: TransferMode) : BrowserDialog
    data class BatchRename(val items: List<FileItem>) : BrowserDialog
}

data class BrowserUiState(
    val path: String = "",
    val rootPath: String = "",
    val title: String = "",
    val items: List<FileItem> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
    val restrictedPath: String? = null,
    val sort: SortOrder = SortOrder(),
    val viewMode: ViewMode = ViewMode.LIST,
    val includeHidden: Boolean = false,
    val selection: Set<String> = emptySet(),
    val pendingScrollIndex: Int? = null,
    val canGoUp: Boolean = false,
    val clipboard: Clipboard? = null,
    val dialog: BrowserDialog? = null,
    val message: String? = null,
    val isBusy: Boolean = false,
    val progress: Float? = null,
    val highlightPath: String? = null,
    val favoritePaths: Set<String> = emptySet(),
    val undoTrash: List<TrashEntity> = emptyList(),
    val pendingSystemTrash: IntentSender? = null,
    val pendingTrashItems: List<FileItem> = emptyList(),
    val openOutcome: OpenOutcome? = null,
    val chooserItem: FileItem? = null,
) {
    val inSelectionMode: Boolean get() = selection.isNotEmpty()
    val selectedItems: List<FileItem> get() = items.filter { it.path in selection }
}

@HiltViewModel
class BrowserViewModel @Inject constructor(
    @ApplicationContext private val context: android.content.Context,
    private val storageRepository: StorageRepository,
    private val prefsRepository: BrowserPrefsRepository,
    private val operations: FileOperationRepository,
    private val scheduler: FileOperationScheduler,
    private val opener: FileOpener,
    private val settingsRepository: SettingsRepository,
    private val favorites: FavoriteRepository,
    private val trashRepository: TrashRepository,
    private val zipTools: ZipTools,
) : ViewModel() {

    private var activeWorkId: UUID? = null

    private val rootPath = storageRepository.defaultRoot()
    private val _state = MutableStateFlow(BrowserUiState(rootPath = rootPath))
    val state: StateFlow<BrowserUiState> = _state.asStateFlow()

    private val history = ArrayDeque<String>()
    private var lastScrollIndex = 0
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            val settings = settingsRepository.current()
            _state.update { it.copy(includeHidden = settings.showHidden) }
            load(rootPath, resetScroll = true)
        }
    }

    fun refreshFavorites() {
        viewModelScope.launch {
            _state.update { it.copy(favoritePaths = favorites.list().map { fav -> fav.path }.toSet()) }
        }
    }

    fun toggleFavorite(path: String) {
        viewModelScope.launch {
            if (path in _state.value.favoritePaths) favorites.remove(path) else favorites.add(path)
            refreshFavorites()
        }
    }

    fun openDirectory(path: String) {
        val current = _state.value.path
        if (path == current) return
        if (current.isNotEmpty()) {
            persistCurrentPrefs()
            history.addLast(current)
        }
        load(path, resetScroll = false)
    }

    fun navigateUp(): Boolean {
        if (_state.value.inSelectionMode) {
            clearSelection()
            return true
        }
        val previous = history.removeLastOrNull() ?: return false
        persistCurrentPrefs()
        load(previous, resetScroll = false)
        return true
    }

    fun refresh() = load(_state.value.path, resetScroll = true)

    /** 从搜索结果跳转到文件所在目录并高亮该文件。 */
    fun revealFile(filePath: String) {
        val parent = filePath.substringBeforeLast('/', "")
        if (parent.isEmpty()) return
        if (parent == _state.value.path) {
            _state.update { it.copy(highlightPath = filePath) }
        } else {
            if (_state.value.path.isNotEmpty()) {
                persistCurrentPrefs()
                history.addLast(_state.value.path)
            }
            load(parent, resetScroll = false, highlight = filePath)
        }
    }

    fun setSort(field: SortField) {
        val next = _state.value.sort.toggle(field)
        _state.update { it.copy(sort = next, items = next.apply(it.items)) }
        val snapshot = _state.value
        viewModelScope.launch {
            prefsRepository.save(snapshot.path, next, snapshot.viewMode, lastScrollIndex)
        }
    }

    fun setViewMode(mode: ViewMode) {
        if (_state.value.viewMode == mode) return
        _state.update { it.copy(viewMode = mode) }
        val snapshot = _state.value
        viewModelScope.launch {
            prefsRepository.save(snapshot.path, snapshot.sort, mode, lastScrollIndex)
        }
    }

    fun toggleHiddenFiles() {
        _state.update { it.copy(includeHidden = !it.includeHidden) }
        refresh()
    }

    fun toggleSelection(path: String) {
        _state.update {
            val next = if (path in it.selection) it.selection - path else it.selection + path
            it.copy(selection = next)
        }
    }

    fun selectAll() {
        _state.update { it.copy(selection = it.items.map { item -> item.path }.toSet()) }
    }

    fun selectOnly(path: String) {
        _state.update { it.copy(selection = setOf(path)) }
    }

    suspend fun listDirectories(path: String): List<FileItem> =
        storageRepository.list(path, includeHidden = false)
            .getOrDefault(emptyList())
            .filter { it.isDirectory }

    fun batchRename(renames: List<Pair<FileItem, String>>) {
        if (renames.isEmpty()) return
        _state.update { it.copy(dialog = null, isBusy = true, selection = emptySet()) }
        viewModelScope.launch {
            var succeeded = 0
            val failures = mutableListOf<String>()
            for ((item, newName) in renames) {
                operations.rename(item.path, newName)
                    .onSuccess { succeeded++ }
                    .onFailure { failures += "${item.name}：${it.message}" }
            }
            _state.update {
                it.copy(
                    isBusy = false,
                    message = if (failures.isEmpty()) {
                        "已重命名 $succeeded 项"
                    } else {
                        "成功 $succeeded 项，失败 ${failures.size} 项"
                    },
                )
            }
            refresh()
        }
    }

    fun clearSelection() {
        _state.update { it.copy(selection = emptySet()) }
    }

    fun onScroll(position: Int) {
        lastScrollIndex = position
    }

    fun onScrollRestored() {
        _state.update { it.copy(pendingScrollIndex = null) }
    }

    fun grantSafAccess(path: String, treeUri: Uri) {
        viewModelScope.launch {
            storageRepository.grantSaf(path, treeUri)
            load(path, resetScroll = true)
        }
    }

    fun dismissDialog() {
        _state.update { it.copy(dialog = null) }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    // ---- 打开文件 ----

    fun openFile(item: FileItem) {
        viewModelScope.launch {
            val outcome = opener.open(item)
            _state.update {
                it.copy(
                    openOutcome = outcome,
                    chooserItem = item.takeIf { outcome is OpenOutcome.Choose },
                )
            }
        }
    }

    fun consumeOpenOutcome() {
        _state.update { it.copy(openOutcome = null, chooserItem = null) }
    }

    fun chooseApp(choice: AppChoice) {
        val item = _state.value.chooserItem ?: return
        val outcome = _state.value.openOutcome as? OpenOutcome.Choose ?: return
        opener.launch(opener.launchChoice(item, outcome.mimeType, choice))
        viewModelScope.launch {
            opener.remember(outcome.mimeType, choice.packageName, choice.className)
        }
        consumeOpenOutcome()
    }

    // ---- 对话框入口 ----

    fun showNewFolder() {
        val snapshot = _state.value
        _state.update {
            it.copy(dialog = BrowserDialog.NewFolder(snapshot.path, operations.siblingNames(snapshot.path)))
        }
    }

    fun showRename(item: FileItem) {
        val parent = item.path.substringBeforeLast('/')
        _state.update {
            it.copy(dialog = BrowserDialog.Rename(item, operations.siblingNames(parent)))
        }
    }

    fun showDelete(items: List<FileItem>) {
        if (items.isEmpty()) return
        _state.update { it.copy(dialog = BrowserDialog.DeleteConfirm(items)) }
    }

    fun showProperties(item: FileItem) {
        _state.update { it.copy(dialog = BrowserDialog.Properties(item, 0L, 0, loading = true)) }
        viewModelScope.launch {
            val size = if (item.isDirectory) operations.recursiveSize(item.path) else item.size
            val children = if (item.isDirectory) operations.countChildren(item.path) else 0
            _state.update {
                val current = it.dialog
                if (current is BrowserDialog.Properties && current.item.path == item.path) {
                    it.copy(dialog = BrowserDialog.Properties(item, size, children, loading = false))
                } else {
                    it
                }
            }
        }
    }

    fun showMoveTo(items: List<FileItem>, mode: TransferMode) {
        if (items.isEmpty()) return
        _state.update { it.copy(dialog = BrowserDialog.MoveToPicker(items, mode)) }
    }

    fun showBatchRename(items: List<FileItem>) {
        if (items.isEmpty()) return
        _state.update { it.copy(dialog = BrowserDialog.BatchRename(items)) }
    }

    // ---- 剪贴板 ----

    fun copyToClipboard(items: List<FileItem>) {
        if (items.isEmpty()) return
        _state.update {
            it.copy(clipboard = Clipboard(TransferMode.COPY, items), selection = emptySet())
        }
    }

    fun cutToClipboard(items: List<FileItem>) {
        if (items.isEmpty()) return
        _state.update {
            it.copy(clipboard = Clipboard(TransferMode.MOVE, items), selection = emptySet())
        }
    }

    /** 把多选文件打成一个 zip，交给调用方分享。 */
    fun packItems(items: List<FileItem>, onReady: (FileItem) -> Unit) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            zipTools.pack(items, java.io.File(context.cacheDir, "share"), "FileOne_${System.currentTimeMillis()}.zip")
                .onSuccess { file ->
                    onReady(
                        FileItem(
                            name = file.name,
                            path = file.absolutePath,
                            isDirectory = false,
                            size = file.length(),
                            lastModified = file.lastModified(),
                            mimeType = "application/zip",
                        ),
                    )
                }
                .onFailure { _state.update { s -> s.copy(message = "打包失败") } }
        }
    }

    fun clearClipboard() {
        _state.update { it.copy(clipboard = null) }
    }

    /** 粘贴到当前目录；有同名冲突时先弹冲突对话框。 */
    fun paste() {
        val clipboard = _state.value.clipboard ?: return
        val target = _state.value.path
        if (clipboard.items.any { it.path.substringBeforeLast('/') == target }) {
            _state.update { it.copy(message = "已在当前目录") }
            return
        }
        if (operations.hasConflict(clipboard.items, target)) {
            _state.update {
                it.copy(dialog = BrowserDialog.Conflict(clipboard.items, target, clipboard.mode))
            }
            return
        }
        performTransfer(clipboard.items, target, clipboard.mode, ConflictPolicy.KEEP_BOTH)
    }

    fun resolveConflict(policy: ConflictPolicy) {
        val dialog = _state.value.dialog as? BrowserDialog.Conflict ?: return
        _state.update { it.copy(dialog = null) }
        performTransfer(dialog.items, dialog.targetDir, dialog.mode, policy)
    }

    // ---- 实际操作 ----

    fun createFolder(name: String) {
        val dialog = _state.value.dialog as? BrowserDialog.NewFolder ?: return
        _state.update { it.copy(dialog = null, isBusy = true) }
        viewModelScope.launch {
            operations.createFolder(dialog.parentPath, name)
                .onSuccess { path ->
                    _state.update { it.copy(isBusy = false, message = "已创建 ${path.substringAfterLast('/')}") }
                    refresh()
                }
                .onFailure { error ->
                    _state.update { it.copy(isBusy = false, message = error.message ?: "创建失败") }
                }
        }
    }

    fun renameTo(newName: String) {
        val dialog = _state.value.dialog as? BrowserDialog.Rename ?: return
        _state.update { it.copy(dialog = null, isBusy = true) }
        viewModelScope.launch {
            operations.rename(dialog.item.path, newName)
                .onSuccess {
                    _state.update { it.copy(isBusy = false, message = "已重命名为 $newName") }
                    refresh()
                }
                .onFailure { error ->
                    _state.update { it.copy(isBusy = false, message = error.message ?: "重命名失败") }
                }
        }
    }

    fun confirmDelete(items: List<FileItem>, permanent: Boolean) {
        if (items.isEmpty()) return
        _state.update { it.copy(dialog = null, isBusy = true, selection = emptySet(), progress = null) }
        if (!permanent && MediaTrashHelper.isSupported()) {
            val mediaUris = items
                .filter { it.source == com.example.fileone.domain.model.FileSourceKind.MEDIA_STORE && it.uri != null }
                .mapNotNull { it.uri?.toUri() }
            if (mediaUris.isNotEmpty() && mediaUris.size == items.size) {
                val sender = MediaTrashHelper.createTrashRequest(context.contentResolver, mediaUris)
                if (sender != null) {
                    _state.update {
                        it.copy(dialog = null, pendingSystemTrash = sender, pendingTrashItems = items)
                    }
                    return
                }
            }
        }

        if (permanent) {
            val workId = scheduler.enqueueDelete(items, permanent = true)
            observeWork(workId, permanent = true)
        } else {
            viewModelScope.launch {
                val moved = trashRepository.moveToTrashReturning(items)
                _state.update {
                    it.copy(
                        isBusy = false,
                        undoTrash = moved,
                        message = if (moved.isEmpty()) "删除失败" else "已移入回收站 ${moved.size} 项",
                    )
                }
                refresh()
            }
        }
    }

    /** 系统回收站确认结果：同意则已由系统处理，取消则回退到应用回收站。 */
    fun onSystemTrashResult(approved: Boolean) {
        val items = _state.value.pendingTrashItems
        _state.update { it.copy(pendingSystemTrash = null, pendingTrashItems = emptyList()) }
        if (approved) {
            _state.update { it.copy(message = "已移入系统回收站") }
            refresh()
        } else if (items.isNotEmpty()) {
            // 用户拒绝了系统回收站，回退到应用回收站（不再走系统确认）
            viewModelScope.launch {
                val moved = trashRepository.moveToTrashReturning(items)
                _state.update {
                    it.copy(
                        undoTrash = moved,
                        message = if (moved.isEmpty()) "删除失败" else "已移入回收站 ${moved.size} 项",
                    )
                }
                refresh()
            }
        }
    }

    fun undoDelete() {
        val entries = _state.value.undoTrash
        if (entries.isEmpty()) return
        viewModelScope.launch {
            var restored = 0
            for (entry in entries) {
                if (trashRepository.restore(entry).isSuccess) restored++
            }
            _state.update {
                it.copy(
                    undoTrash = emptyList(),
                    message = if (restored == entries.size) "已撤销" else "已恢复 $restored / ${entries.size} 项",
                )
            }
            refresh()
        }
    }

    fun performTransfer(
        items: List<FileItem>,
        targetDir: String,
        mode: TransferMode,
        policy: ConflictPolicy,
    ) {
        if (items.isEmpty()) return
        _state.update { it.copy(isBusy = true, selection = emptySet(), progress = null) }
        val workId = scheduler.enqueueTransfer(
            mode = if (mode == TransferMode.COPY) FileOperationWorker.MODE_COPY
            else FileOperationWorker.MODE_MOVE,
            items = items,
            targetDir = targetDir,
            policy = policy,
        )
        observeWork(workId, permanent = false)
    }

    fun cancelActiveWork() {
        activeWorkId?.let(scheduler::cancel)
    }

    private fun observeWork(workId: UUID, permanent: Boolean) {
        activeWorkId = workId
        viewModelScope.launch {
            scheduler.observe(workId).collect { info ->
                if (info == null) return@collect
                if (info.state.isFinished) {
                    val succeeded = info.outputData.getInt(FileOperationWorker.KEY_SUCCEEDED, 0)
                    val failed = info.outputData.getInt(FileOperationWorker.KEY_FAILED, 0)
                    val cancelled = info.state == WorkInfo.State.CANCELLED ||
                        info.outputData.getBoolean(FileOperationWorker.KEY_CANCELLED, false)
                    _state.update {
                        it.copy(
                            isBusy = false,
                            progress = null,
                            message = when {
                                cancelled -> "已取消，完成 $succeeded 项"
                                failed == 0 -> if (permanent) "已永久删除 $succeeded 项" else "完成 $succeeded 项"
                                succeeded == 0 -> "操作失败"
                                else -> "成功 $succeeded 项，失败 $failed 项"
                            },
                            clipboard = if (succeeded > 0 && failed == 0) null else it.clipboard,
                        )
                    }
                    activeWorkId = null
                    refresh()
                } else {
                    val done = info.progress.getInt(FileOperationWorker.KEY_DONE, 0)
                    val total = info.progress.getInt(FileOperationWorker.KEY_TOTAL, 0)
                    _state.update {
                        it.copy(progress = if (total > 0) done.toFloat() / total else null)
                    }
                }
            }
        }
    }

    private fun OpOutcome.toMessage(permanent: Boolean): String = when {
        total == 0 -> "没有可操作的项目"
        failed == 0 -> if (permanent) "已永久删除 $succeeded 项" else "完成 $succeeded 项"
        succeeded == 0 -> failures.firstOrNull() ?: "操作失败"
        else -> "成功 $succeeded 项，失败 $failed 项"
    }

    private fun persistCurrentPrefs() {
        val snapshot = _state.value
        if (snapshot.path.isEmpty()) return
        viewModelScope.launch {
            prefsRepository.save(snapshot.path, snapshot.sort, snapshot.viewMode, lastScrollIndex)
        }
    }

    private fun load(path: String, resetScroll: Boolean, highlight: String? = null) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val pref = prefsRepository.prefFor(path)
            val settings = settingsRepository.current()
            val sort = pref?.toSortOrder() ?: settings.defaultSort
            val viewMode = pref?.toViewMode() ?: settings.defaultViewMode
            val scrollIndex = if (resetScroll) 0 else pref?.scrollIndex ?: 0

            _state.update {
                it.copy(
                    path = path,
                    title = path.trimEnd('/').substringAfterLast('/').ifEmpty { path },
                    isLoading = true,
                    error = null,
                    restrictedPath = null,
                    sort = sort,
                    viewMode = viewMode,
                    selection = emptySet(),
                    pendingScrollIndex = null,
                    canGoUp = history.isNotEmpty() || path != rootPath,
                    highlightPath = highlight,
                )
            }

            storageRepository.list(path, _state.value.includeHidden).fold(
                onSuccess = { items ->
                    lastScrollIndex = scrollIndex
                    _state.update {
                        it.copy(
                            items = sort.apply(items),
                            isLoading = false,
                            pendingScrollIndex = scrollIndex.takeIf { index -> index > 0 },
                        )
                    }
                },
                onFailure = { error ->
                    val restricted = (error as? StorageAccessException)?.reason ==
                        StorageAccessException.Reason.RESTRICTED_PATH
                    _state.update {
                        it.copy(
                            items = emptyList(),
                            isLoading = false,
                            error = storageRepository.messageFor(error),
                            restrictedPath = if (restricted) path else null,
                        )
                    }
                },
            )
        }
    }
}
